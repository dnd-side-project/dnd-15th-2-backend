/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-010
 */
package com.dnd.qello.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.domain.OperatorCredential;
import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.repository.OperatorCredentialRepository;
import com.dnd.qello.auth.repository.OperatorOtpCredentialRepository;
import com.dnd.qello.auth.security.PasswordHash;
import com.dnd.qello.auth.security.otp.AesGcmOtpSecretProtector;
import com.dnd.qello.auth.security.otp.OtpSecretKeyRing;
import com.dnd.qello.auth.security.otp.TotpSecret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class OperatorOtpEnrollmentServiceTest {

	private static final Instant NOW = Instant.parse("2026-12-04T09:00:00Z");
	private static final long OPERATOR_ID = 3L;
	private static final LoginId LOGIN_ID = new LoginId("qello-admin");
	// 테스트 전용 합성 secret이다. 운영자 secret이 아니다.
	private static final TotpSecret SECRET = TotpSecret.fromBase32("JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP");

	private FakeCredentialRepository repository;
	private AesGcmOtpSecretProtector protector;
	private OperatorOtpEnrollmentService service;

	@BeforeEach
	void setUp() {
		repository = new FakeCredentialRepository();
		byte[] key = new byte[32];
		Arrays.fill(key, (byte) 0x3C);
		protector = new AesGcmOtpSecretProtector(new OtpSecretKeyRing("k", Map.of("k", key)));
		service = new OperatorOtpEnrollmentService(repository, repository, protector, Clock.fixed(NOW, ZoneOffset.UTC));
	}

	@Test
	@DisplayName("UNIT-010: secret이 없는 운영자에게는 운영자 id에 묶은 암호문을 등록하고 true다")
	void enrollsEncryptedSecret() {
		repository.stored = credential();

		boolean enrolled = service.enrollIfAbsent(LOGIN_ID, SECRET);

		assertThat(enrolled).isTrue();
		assertThat(repository.enrolledAt).isEqualTo(NOW);
		assertThat(repository.stored.hasOtpSecret()).isTrue();
		assertThat(protector.reveal(repository.stored.getOtpSecretCiphertext(), OPERATOR_ID).toString())
				.isEqualTo(SECRET.toString());
	}

	@Test
	@DisplayName("UNIT-010: 이미 등록된 운영자는 암호화·저장 없이 false이고 기존 암호문을 그대로 둔다")
	void skipsAlreadyEnrolledOperator() {
		byte[] existing = protector.protect(SECRET, OPERATOR_ID);
		repository.stored = credential().enrollOtp(existing);

		boolean enrolled = service.enrollIfAbsent(LOGIN_ID, SECRET);

		assertThat(enrolled).isFalse();
		assertThat(repository.enrollCalls).isZero();
		assertThat(repository.stored.getOtpSecretCiphertext()).isEqualTo(existing);
	}

	@Test
	@DisplayName("UNIT-010: 동시에 다른 인스턴스가 먼저 등록해 조건부 갱신이 0행이면 false다")
	void reportsLostEnrollmentRace() {
		repository.stored = credential();
		repository.concurrentlyEnrolled = true;

		assertThat(service.enrollIfAbsent(LOGIN_ID, SECRET)).isFalse();
	}

	@Test
	@DisplayName("UNIT-010: 자격증명이 없는 loginId는 AUT-APP-004다")
	void rejectsMissingCredential() {
		assertThatThrownBy(() -> service.enrollIfAbsent(LOGIN_ID, SECRET))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.CREDENTIAL_NOT_FOUND);
	}

	private static OperatorCredential credential() {
		return OperatorCredential.issue(OPERATOR_ID, LOGIN_ID, new PasswordHash("$2a$10$hashed-value"), NOW);
	}

	private static final class FakeCredentialRepository
			implements
				OperatorCredentialRepository,
				OperatorOtpCredentialRepository {

		private OperatorCredential stored;
		private boolean concurrentlyEnrolled;
		private int enrollCalls;
		private Instant enrolledAt;

		@Override
		public boolean enrollOtpSecretIfAbsent(long userId, byte[] secretCiphertext, Instant enrolledAt) {
			enrollCalls++;
			if (concurrentlyEnrolled || stored.hasOtpSecret()) {
				return false;
			}
			this.enrolledAt = enrolledAt;
			stored = stored.enrollOtp(secretCiphertext);
			return true;
		}

		@Override
		public boolean recordOtpSuccess(OperatorCredential credential) {
			throw new UnsupportedOperationException();
		}

		@Override
		public OperatorCredential save(OperatorCredential credential) {
			throw new UnsupportedOperationException();
		}

		@Override
		public OperatorCredential updateLoginState(OperatorCredential credential) {
			throw new UnsupportedOperationException();
		}

		@Override
		public OperatorCredential updatePassword(OperatorCredential credential) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<OperatorCredential> findByLoginId(LoginId loginId) {
			return stored != null && stored.getLoginId().equals(loginId) ? Optional.of(stored) : Optional.empty();
		}

		@Override
		public Optional<OperatorCredential> findByUserId(long userId) {
			throw new UnsupportedOperationException();
		}
	}
}
