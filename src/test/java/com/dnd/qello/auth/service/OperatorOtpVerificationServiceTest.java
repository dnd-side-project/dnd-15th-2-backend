/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-009
 * Source scenario: TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-UNIT-009 (moved from OperatorLoginServiceTest)
 *
 * import 수가 많아 클래스 선언 위에 두면 정책 검사 범위(첫 30줄)를 벗어나므로 여기에 배치.
 */
package com.dnd.qello.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.auth.config.OperatorPasswordProperties;
import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.domain.OperatorAccessEvent;
import com.dnd.qello.auth.domain.OperatorAccessLogEntry;
import com.dnd.qello.auth.domain.OperatorAccessRequest;
import com.dnd.qello.auth.domain.OperatorCredential;
import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.repository.OperatorAccessLogRepository;
import com.dnd.qello.auth.repository.OperatorCredentialRepository;
import com.dnd.qello.auth.repository.OperatorOtpCredentialRepository;
import com.dnd.qello.auth.security.PasswordHash;
import com.dnd.qello.auth.security.otp.AesGcmOtpSecretProtector;
import com.dnd.qello.auth.security.otp.OtpSecretKeyRing;
import com.dnd.qello.auth.security.otp.OtpSecretProtector;
import com.dnd.qello.auth.security.otp.TotpCodeVerifier;
import com.dnd.qello.auth.security.otp.TotpSecret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class OperatorOtpVerificationServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-04T09:00:10Z");
	private static final long STEP = TotpCodeVerifier.stepAt(NOW);
	private static final long OPERATOR_ID = 1L;
	private static final Duration PASSWORD_MAX_AGE = Duration.ofDays(90);
	// 테스트 전용 합성 secret이다. 운영자 secret이 아니다.
	private static final TotpSecret SECRET = TotpSecret.fromBase32("JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP");
	private static final OperatorAccessRequest REQUEST = new OperatorAccessRequest("192.0.2.10", "POST",
			"/admin/otp");

	private FakeCredentialRepository credentialRepository;
	private FakeAccountRepository accountRepository;
	private FakeAccessLogRepository accessLogRepository;
	private CountingProtector protector;
	private OperatorOtpVerificationService service;

	@BeforeEach
	void setUp() {
		credentialRepository = new FakeCredentialRepository();
		accountRepository = new FakeAccountRepository();
		accessLogRepository = new FakeAccessLogRepository();
		byte[] key = new byte[32];
		Arrays.fill(key, (byte) 0x6F);
		protector = new CountingProtector(new AesGcmOtpSecretProtector(new OtpSecretKeyRing("k", Map.of("k", key))));
		service = new OperatorOtpVerificationService(credentialRepository, credentialRepository, accountRepository,
				protector, new OperatorAccessLogRecorder(accessLogRepository),
				new OperatorPasswordProperties(PASSWORD_MAX_AGE), Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	@DisplayName("UNIT-009: 잠긴 자격증명은 코드를 비교하지 않고 423·AUT-APP-002로 거절해 OTP_FAILED로 기록한다")
	void rejectsLockedCredentialWithoutComparingCode() {
		givenOperator(AccountStatus.ACTIVE);
		OperatorCredential locked = enrolled(passwordChanged());
		for (int attempt = 0; attempt < OperatorCredential.MAX_FAILED_ATTEMPTS; attempt++) {
			locked = locked.recordFailure(NOW);
		}
		credentialRepository.stored = locked;

		assertRejected(codeAt(STEP), AuthErrorCode.CREDENTIAL_LOCKED, 423);

		assertThat(protector.revealCalls).isZero();
		assertThat(credentialRepository.stored.getFailedAttemptCount())
				.isEqualTo(OperatorCredential.MAX_FAILED_ATTEMPTS);
	}

	@Test
	@DisplayName("UNIT-009: 틀린 코드는 400·AUT-APP-011이고 실패 횟수를 1 올린다")
	void countsWrongCodeAsFailure() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(passwordChanged()).recordFailure(NOW);

		assertRejected(wrongCode(), AuthErrorCode.OTP_MISMATCH, 400);

		assertThat(credentialRepository.stored.getFailedAttemptCount()).isEqualTo(2);
		assertThat(credentialRepository.stored.getOtpLastUsedStep()).isNull();
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@NullAndEmptySource
	@ValueSource(strings = {"12345", "1234567", "12a456", " 123456"})
	@DisplayName("UNIT-009: 형식이 틀린 코드도 400·AUT-APP-011이고 실패 횟수를 1 올린다")
	void countsMalformedCodeAsFailure(String code) {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(passwordChanged());

		assertRejected(code, AuthErrorCode.OTP_MISMATCH, 400);

		assertThat(credentialRepository.stored.getFailedAttemptCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("UNIT-009: 마지막으로 통과한 step 이하의 코드는 400·AUT-APP-011이고 실패 횟수를 1 올린다")
	void countsReusedStepAsFailure() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(passwordChanged()).recordOtpSuccess(STEP, NOW.minusSeconds(5));

		assertRejected(codeAt(STEP), AuthErrorCode.OTP_MISMATCH, 400);
		assertRejected(codeAt(STEP - 1), AuthErrorCode.OTP_MISMATCH, 400);

		assertThat(credentialRepository.stored.getFailedAttemptCount()).isEqualTo(2);
		assertThat(credentialRepository.otpSuccessUpdates).isZero();
	}

	@Test
	@DisplayName("UNIT-009: 조건부 갱신이 0행이면(먼저 통과한 요청이 있음) 400·AUT-APP-011이고 그 요청이 남긴 행에 실패를 더한다")
	void countsLostRaceAsFailureOnLatestState() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(passwordChanged()).recordFailure(NOW);
		// 같은 코드를 먼저 통과시킨 요청이 실패 기록을 지우고 step을 남긴 상태.
		credentialRepository.concurrentWinner = credentialRepository.stored.recordOtpSuccess(STEP, NOW);

		assertRejected(codeAt(STEP), AuthErrorCode.OTP_MISMATCH, 400);

		assertThat(credentialRepository.stored.getOtpLastUsedStep()).isEqualTo(STEP);
		assertThat(credentialRepository.stored.getLastLoginAt()).isEqualTo(NOW);
		assertThat(credentialRepository.stored.getFailedAttemptCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("UNIT-009: 올바른 코드는 OTP_SUCCEEDED로 기록하고 실패·잠금을 지우며 통과한 step과 로그인 시각을 남긴다")
	void recordsSuccessfulVerification() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(passwordChanged()).recordFailure(NOW).recordFailure(NOW);

		OperatorLoginResult result = service.verify(OPERATOR_ID, codeAt(STEP - 1), REQUEST);

		assertThat(result).isEqualTo(new OperatorLoginResult(OPERATOR_ID, false));
		assertThat(credentialRepository.stored.getFailedAttemptCount()).isZero();
		assertThat(credentialRepository.stored.getLockedUntil()).isNull();
		assertThat(credentialRepository.stored.getLastLoginAt()).isEqualTo(NOW);
		assertThat(credentialRepository.stored.getOtpLastUsedStep()).isEqualTo(STEP - 1);
		assertThat(accessLogRepository.entries).singleElement().satisfies(entry -> {
			assertThat(entry.eventType()).isEqualTo(OperatorAccessEvent.OTP_SUCCEEDED);
			assertThat(entry.operatorUserId()).isEqualTo(OPERATOR_ID);
			assertThat(entry.httpStatus()).isEqualTo(200);
			assertThat(entry.resultCode()).isNull();
			assertThat(entry.request()).isEqualTo(REQUEST);
		});
	}

	@Test
	@DisplayName("UNIT-009: 초기 비밀번호로 OTP까지 통과하면 변경이 필요하다는 결과를 돌려준다")
	void reportsChangeRequiredForInitialPassword() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(initialPassword());

		assertThat(service.verify(OPERATOR_ID, codeAt(STEP), REQUEST))
				.isEqualTo(new OperatorLoginResult(OPERATOR_ID, true));
	}

	@Test
	@DisplayName("UNIT-009: 주기 안에 직접 바꾼 비밀번호면 변경이 필요 없고, 주기가 지났으면 변경이 필요하다")
	void reportsChangeRequirementByPasswordAge() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(changedAt(NOW.minus(PASSWORD_MAX_AGE).plusSeconds(1)));
		OperatorLoginResult recent = service.verify(OPERATOR_ID, codeAt(STEP - 1), REQUEST);

		credentialRepository.stored = enrolled(changedAt(NOW.minus(PASSWORD_MAX_AGE)));
		OperatorLoginResult expired = service.verify(OPERATOR_ID, codeAt(STEP), REQUEST);

		assertThat(recent.passwordChangeRequired()).isFalse();
		assertThat(expired.passwordChangeRequired()).isTrue();
	}

	@Test
	@DisplayName("UNIT-009: 비활성 계정은 올바른 코드여도 403·AUT-APP-003으로 거절한다")
	void rejectsInactiveAccount() {
		givenOperator(AccountStatus.BLOCKED);
		credentialRepository.stored = enrolled(passwordChanged());

		assertRejected(codeAt(STEP), AuthErrorCode.ACCOUNT_NOT_ACTIVE, 403);

		assertThat(credentialRepository.stored.getOtpLastUsedStep()).isNull();
	}

	@Test
	@DisplayName("UNIT-009: secret이 없는 자격증명은 403·AUT-APP-013으로 거절하고 실패 횟수는 그대로다")
	void rejectsNotEnrolledCredential() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = passwordChanged();

		assertRejected(codeAt(STEP), AuthErrorCode.OTP_NOT_ENROLLED, 403);

		assertThat(credentialRepository.stored.getFailedAttemptCount()).isZero();
		assertThat(protector.revealCalls).isZero();
	}

	@Test
	@DisplayName("UNIT-009: 거절 예외와 접근 기록에 제출한 코드가 없다")
	void failureCarriesNoSubmittedCode() {
		givenOperator(AccountStatus.ACTIVE);
		credentialRepository.stored = enrolled(passwordChanged());
		String submitted = wrongCode();

		AuthException exception = catchThrowableOfType(AuthException.class,
				() -> service.verify(OPERATOR_ID, submitted, REQUEST));

		assertThat(exception.getField()).isNull();
		assertThat(exception.getMessage()).doesNotContain(submitted);
		assertThat(exception.getReason()).doesNotContain(submitted);
		assertThat(accessLogRepository.entries).singleElement()
				.satisfies(entry -> assertThat(entry.toString()).doesNotContain(submitted));
	}

	private void assertRejected(String code, AuthErrorCode errorCode, int httpStatus) {
		int before = accessLogRepository.entries.size();

		AuthException exception = catchThrowableOfType(AuthException.class,
				() -> service.verify(OPERATOR_ID, code, REQUEST));

		assertThat(exception.getErrorCode()).isEqualTo(errorCode);
		assertThat(accessLogRepository.entries).hasSize(before + 1);
		OperatorAccessLogEntry entry = accessLogRepository.entries.get(before);
		assertThat(entry.eventType()).isEqualTo(OperatorAccessEvent.OTP_FAILED);
		assertThat(entry.operatorUserId()).isEqualTo(OPERATOR_ID);
		assertThat(entry.httpStatus()).isEqualTo(httpStatus);
		assertThat(entry.resultCode()).isEqualTo(errorCode.code());
	}

	// 허용 창(현재 ±1 step) 밖의 코드. 창 안의 코드와 우연히 같으면 다음 step으로 넘긴다.
	private static String wrongCode() {
		for (long step = STEP + 10;; step++) {
			String candidate = codeAt(step);
			if (!candidate.equals(codeAt(STEP - 1)) && !candidate.equals(codeAt(STEP))
					&& !candidate.equals(codeAt(STEP + 1))) {
				return candidate;
			}
		}
	}

	private static String codeAt(long step) {
		return TotpCodeVerifier.codeAt(SECRET, step);
	}

	private void givenOperator(AccountStatus status) {
		accountRepository.accounts.put(OPERATOR_ID, Account.restore(
				OPERATOR_ID, AccountRole.OPERATOR, status, null, "KR-TEST", "ko-KR", "Asia/Seoul", "admin", null));
	}

	private OperatorCredential enrolled(OperatorCredential credential) {
		return credential.enrollOtp(protector.protect(SECRET, OPERATOR_ID));
	}

	private static OperatorCredential initialPassword() {
		return OperatorCredential.issue(OPERATOR_ID, new LoginId("qello-admin"), hash(), NOW.minusSeconds(60));
	}

	private static OperatorCredential passwordChanged() {
		return changedAt(NOW.minus(Duration.ofDays(1)));
	}

	private static OperatorCredential changedAt(Instant changedAt) {
		return OperatorCredential.restore(OPERATOR_ID, new LoginId("qello-admin"), hash(), 0, null, changedAt, false,
				null);
	}

	private static PasswordHash hash() {
		return new PasswordHash("$2a$10$hashed-value");
	}

	private static final class CountingProtector implements OtpSecretProtector {

		private final OtpSecretProtector delegate;
		private int revealCalls;

		CountingProtector(OtpSecretProtector delegate) {
			this.delegate = delegate;
		}

		@Override
		public byte[] protect(TotpSecret secret, long operatorUserId) {
			return delegate.protect(secret, operatorUserId);
		}

		@Override
		public TotpSecret reveal(byte[] envelope, long operatorUserId) {
			revealCalls++;
			return delegate.reveal(envelope, operatorUserId);
		}
	}

	private static final class FakeAccessLogRepository implements OperatorAccessLogRepository {

		private final List<OperatorAccessLogEntry> entries = new ArrayList<>();

		@Override
		public void append(OperatorAccessLogEntry entry) {
			entries.add(entry);
		}
	}

	// 조건부 갱신은 JPA 구현과 같이 마지막 step보다 클 때만 쓴다. concurrentWinner가 있으면 그 요청이 먼저 커밋한 것으로
	// 보고 갱신 직전에 저장 상태를 바꾼다.
	private static final class FakeCredentialRepository
			implements
				OperatorCredentialRepository,
				OperatorOtpCredentialRepository {

		private OperatorCredential stored;
		private OperatorCredential concurrentWinner;
		private int otpSuccessUpdates;

		@Override
		public boolean recordOtpSuccess(OperatorCredential credential) {
			if (concurrentWinner != null) {
				stored = concurrentWinner;
				concurrentWinner = null;
			}
			if (stored.isOtpStepUsed(credential.getOtpLastUsedStep())) {
				return false;
			}
			otpSuccessUpdates++;
			stored = credential;
			return true;
		}

		@Override
		public boolean enrollOtpSecretIfAbsent(long userId, byte[] secretCiphertext, Instant enrolledAt) {
			throw new UnsupportedOperationException("검증은 secret을 등록하지 않는다");
		}

		@Override
		public OperatorCredential save(OperatorCredential credential) {
			throw new UnsupportedOperationException();
		}

		@Override
		public OperatorCredential updateLoginState(OperatorCredential credential) {
			stored = credential;
			return credential;
		}

		@Override
		public OperatorCredential updatePassword(OperatorCredential credential) {
			throw new UnsupportedOperationException("검증은 비밀번호를 바꾸지 않는다");
		}

		@Override
		public Optional<OperatorCredential> findByLoginId(LoginId loginId) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<OperatorCredential> findByUserId(long userId) {
			return stored != null && stored.getUserId() == userId ? Optional.of(stored) : Optional.empty();
		}
	}

	private static final class FakeAccountRepository implements AccountRepository {

		private final Map<Long, Account> accounts = new HashMap<>();

		@Override
		public Account save(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateProfile(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateProfileImage(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateStatus(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateDeletion(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<Account> findById(long id) {
			return Optional.ofNullable(accounts.get(id));
		}

		@Override
		public boolean existsActiveNickname(String nickname) {
			throw new UnsupportedOperationException();
		}

		@Override
		public List<Long> findWithdrawalDueIds(Instant requestedAtOrBefore, int limit) {
			throw new UnsupportedOperationException();
		}
	}
}
