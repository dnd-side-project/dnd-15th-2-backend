/*
 * Created at: 2026-08-07T15:40:00+09:00
 * Source scenario: TEST-PLAN-GH-72-OPERATOR-CREDENTIAL-UNIT-001 through UNIT-005
 * Source scenario: TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-UNIT-006 through UNIT-007 (added 2026-11-24T23:50:07+09:00)
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-007 (added 2026-12-04T03:10:25+09:00)
 */
package com.dnd.qello.auth.domain;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.security.PasswordHash;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OperatorCredentialTest {

	private static final Instant NOW = Instant.parse("2026-08-07T09:00:00Z");
	private static final PasswordHash HASH = new PasswordHash("$2a$10$hashed-value");
	private static final byte[] CIPHERTEXT = {1, 2, 3, 4};
	private static final long STEP = 59_000_000L;

	@Test
	@DisplayName("발급 직후에는 실패 기록과 잠금이 없다")
	void issuesUnlockedCredential() {
		OperatorCredential credential = issued();

		assertThat(credential.getFailedAttemptCount()).isZero();
		assertThat(credential.getLockedUntil()).isNull();
		assertThat(credential.getLastLoginAt()).isNull();
		assertThat(credential.isLockedAt(NOW)).isFalse();
	}

	@Test
	@DisplayName("실패가 5회에 도달하면 15분 동안 잠긴다")
	void locksAfterFiveConsecutiveFailures() {
		OperatorCredential credential = issued();

		for (int attempt = 1; attempt < OperatorCredential.MAX_FAILED_ATTEMPTS; attempt++) {
			credential = credential.recordFailure(NOW);
			assertThat(credential.isLockedAt(NOW)).isFalse();
		}

		credential = credential.recordFailure(NOW);

		assertThat(credential.getFailedAttemptCount()).isEqualTo(OperatorCredential.MAX_FAILED_ATTEMPTS);
		assertThat(credential.isLockedAt(NOW)).isTrue();
		assertThat(credential.getLockedUntil()).isEqualTo(NOW.plus(Duration.ofMinutes(15)));
	}

	@Test
	@DisplayName("잠금은 해제 시각이 지나면 저절로 풀린다")
	void unlocksWhenLockDurationPasses() {
		OperatorCredential credential = issued();
		for (int attempt = 0; attempt < OperatorCredential.MAX_FAILED_ATTEMPTS; attempt++) {
			credential = credential.recordFailure(NOW);
		}

		assertThat(credential.isLockedAt(NOW.plus(Duration.ofMinutes(14)))).isTrue();
		assertThat(credential.isLockedAt(NOW.plus(Duration.ofMinutes(15)))).isFalse();
		assertThat(credential.isLockedAt(NOW.plus(Duration.ofMinutes(16)))).isFalse();
	}

	@Test
	@DisplayName("UNIT-007: OTP까지 통과하면 실패 기록과 잠금이 사라지고 마지막 로그인 시각과 통과한 step이 남는다")
	void clearsFailureStateOnOtpSuccess() {
		Instant loggedInAt = NOW.plus(Duration.ofMinutes(20));
		OperatorCredential credential = issued()
				.enrollOtp(CIPHERTEXT)
				.recordFailure(NOW)
				.recordFailure(NOW)
				.recordOtpSuccess(STEP, loggedInAt);

		assertThat(credential.getFailedAttemptCount()).isZero();
		assertThat(credential.getLockedUntil()).isNull();
		assertThat(credential.getLastLoginAt()).isEqualTo(loggedInAt);
		assertThat(credential.getOtpLastUsedStep()).isEqualTo(STEP);
	}

	@Test
	@DisplayName("UNIT-007: secret이 없는 자격증명에는 OTP를 등록하고, 이미 있으면 덮어쓰지 않고 거절한다")
	void enrollsOtpOnlyOnce() {
		OperatorCredential enrolled = issued().enrollOtp(CIPHERTEXT);

		assertThat(issued().hasOtpSecret()).isFalse();
		assertThat(enrolled.hasOtpSecret()).isTrue();
		assertThat(enrolled.getOtpSecretCiphertext()).isEqualTo(CIPHERTEXT);
		assertThatThrownBy(() -> enrolled.enrollOtp(new byte[]{9, 9, 9}))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_CREDENTIAL_STATE);
	}

	@Test
	@DisplayName("UNIT-007: 마지막으로 통과한 step 이하의 step은 사용한 것으로 판정한다")
	void judgesUsedStepsUpToLastUsed() {
		OperatorCredential credential = issued().enrollOtp(CIPHERTEXT).recordOtpSuccess(STEP, NOW);

		assertThat(issued().isOtpStepUsed(STEP)).isFalse();
		assertThat(credential.isOtpStepUsed(STEP - 1)).isTrue();
		assertThat(credential.isOtpStepUsed(STEP)).isTrue();
		assertThat(credential.isOtpStepUsed(STEP + 1)).isFalse();
		assertThatThrownBy(() -> credential.recordOtpSuccess(STEP, NOW))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_CREDENTIAL_STATE);
	}

	@Test
	@DisplayName("UNIT-007: 복원은 넘긴 OTP 암호문과 마지막 step을 보존하고, 실패·비밀번호 변경도 그 값을 유지한다")
	void restoreKeepsOtpState() {
		OperatorCredential restored = OperatorCredential.restore(
				1L, loginId(), HASH, 2, null, NOW, false, NOW, CIPHERTEXT, STEP);

		assertThat(restored.getOtpSecretCiphertext()).isEqualTo(CIPHERTEXT);
		assertThat(restored.getOtpLastUsedStep()).isEqualTo(STEP);
		assertThat(restored.recordFailure(NOW).getOtpSecretCiphertext()).isEqualTo(CIPHERTEXT);
		assertThat(restored.recordFailure(NOW).getOtpLastUsedStep()).isEqualTo(STEP);
		OperatorCredential changed = restored.changePassword(new PasswordHash("$2a$10$new-value"), NOW);
		assertThat(changed.getOtpSecretCiphertext()).isEqualTo(CIPHERTEXT);
		assertThat(changed.getOtpLastUsedStep()).isEqualTo(STEP);
	}

	@Test
	@DisplayName("UNIT-007: 빈 OTP 암호문과 음수 step은 복원 단계에서 거절한다")
	void rejectsInvalidOtpState() {
		assertThatThrownBy(() -> OperatorCredential.restore(
				1L, loginId(), HASH, 0, null, NOW, false, null, new byte[0], null))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_CREDENTIAL_STATE);
		assertThatThrownBy(() -> OperatorCredential.restore(
				1L, loginId(), HASH, 0, null, NOW, false, null, CIPHERTEXT, -1L))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_CREDENTIAL_STATE);
	}

	@Test
	@DisplayName("비밀번호를 바꾸면 잠금이 풀리고 변경 시각이 갱신된다")
	void changingPasswordResetsLockState() {
		Instant changedAt = NOW.plus(Duration.ofHours(1));
		PasswordHash newHash = new PasswordHash("$2a$10$new-value");
		OperatorCredential credential = issued();
		for (int attempt = 0; attempt < OperatorCredential.MAX_FAILED_ATTEMPTS; attempt++) {
			credential = credential.recordFailure(NOW);
		}

		OperatorCredential changed = credential.changePassword(newHash, changedAt);

		assertThat(changed.getPasswordHash()).isEqualTo(newHash);
		assertThat(changed.getFailedAttemptCount()).isZero();
		assertThat(changed.isLockedAt(NOW)).isFalse();
		assertThat(changed.getPasswordUpdatedAt()).isEqualTo(changedAt);
	}

	@Test
	@DisplayName("UNIT-006: 발급한 자격증명은 비밀번호 변경이 필요한 상태로 시작한다")
	void issuedCredentialRequiresPasswordChange() {
		assertThat(issued().isPasswordChangeRequired()).isTrue();
	}

	@Test
	@DisplayName("UNIT-006: 비밀번호를 바꾸면 변경 필요 상태·실패 횟수·잠금이 지워지고 변경 시각이 남는다")
	void changingPasswordClearsChangeRequirement() {
		Instant changedAt = NOW.plus(Duration.ofHours(1));
		OperatorCredential credential = issued();
		for (int attempt = 0; attempt < OperatorCredential.MAX_FAILED_ATTEMPTS; attempt++) {
			credential = credential.recordFailure(NOW);
		}
		assertThat(credential.getLockedUntil()).isNotNull();

		OperatorCredential changed = credential.changePassword(new PasswordHash("$2a$10$new-value"), changedAt);

		assertThat(changed.isPasswordChangeRequired()).isFalse();
		assertThat(changed.getFailedAttemptCount()).isZero();
		assertThat(changed.getLockedUntil()).isNull();
		assertThat(changed.getPasswordUpdatedAt()).isEqualTo(changedAt);
	}

	@Test
	@DisplayName("UNIT-006: 실패·성공 기록은 변경 필요 상태를 그대로 둔다")
	void loginStateKeepsChangeRequirement() {
		OperatorCredential initial = issued();
		OperatorCredential changed = initial.changePassword(new PasswordHash("$2a$10$new-value"), NOW);

		assertThat(initial.recordFailure(NOW).isPasswordChangeRequired()).isTrue();
		assertThat(initial.enrollOtp(CIPHERTEXT).recordOtpSuccess(STEP, NOW).isPasswordChangeRequired()).isTrue();
		assertThat(changed.recordFailure(NOW).isPasswordChangeRequired()).isFalse();
		assertThat(changed.enrollOtp(CIPHERTEXT).recordOtpSuccess(STEP, NOW).isPasswordChangeRequired()).isFalse();
	}

	@Test
	@DisplayName("UNIT-006: 복원은 넘긴 변경 필요 상태를 보존한다")
	void restoreKeepsChangeRequirement() {
		assertThat(OperatorCredential.restore(1L, loginId(), HASH, 0, null, NOW, true, null)
				.isPasswordChangeRequired()).isTrue();
		assertThat(OperatorCredential.restore(1L, loginId(), HASH, 0, null, NOW, false, null)
				.isPasswordChangeRequired()).isFalse();
	}

	@Test
	@DisplayName("UNIT-007: 변경 시각에서 주기 90일이 되는 순간부터 변경이 필요하다")
	void requiresChangeFromExactMaxAge() {
		Duration maxAge = Duration.ofDays(90);
		OperatorCredential credential = OperatorCredential.restore(1L, loginId(), HASH, 0, null, NOW, false, null);
		Instant expiresAt = NOW.plus(maxAge);

		assertThat(credential.requiresPasswordChangeAt(expiresAt.minusSeconds(1), maxAge)).isFalse();
		assertThat(credential.requiresPasswordChangeAt(expiresAt, maxAge)).isTrue();
		assertThat(credential.requiresPasswordChangeAt(expiresAt.plusSeconds(1), maxAge)).isTrue();
	}

	@Test
	@DisplayName("UNIT-007: 초기 비밀번호는 주기와 관계없이 변경이 필요하다")
	void initialPasswordAlwaysRequiresChange() {
		Duration maxAge = Duration.ofDays(90);
		OperatorCredential credential = OperatorCredential.restore(1L, loginId(), HASH, 0, null, NOW, true, null);

		assertThat(credential.requiresPasswordChangeAt(NOW, maxAge)).isTrue();
		assertThat(credential.requiresPasswordChangeAt(NOW.plus(maxAge).minusSeconds(1), maxAge)).isTrue();
	}

	@Test
	@DisplayName("음수 실패 횟수는 복원 단계에서 거절한다")
	void rejectsNegativeFailureCount() {
		assertThatThrownBy(() -> OperatorCredential.restore(1L, loginId(), HASH, -1, null, NOW, false, null))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_CREDENTIAL_STATE);
	}

	private OperatorCredential issued() {
		return OperatorCredential.issue(1L, loginId(), HASH, NOW);
	}

	private LoginId loginId() {
		return new LoginId("qello-admin");
	}
}
