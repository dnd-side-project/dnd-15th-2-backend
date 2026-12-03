/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-010
 */
package com.dnd.qello.auth.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.DefaultApplicationArguments;

import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.security.otp.TotpSecret;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

class OperatorSeedRunnerTest {

	// 테스트 전용 합성 secret이다. 운영자 secret이 아니다.
	private static final String SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";
	private static final String PASSWORD = "example-operator-password";

	private final OperatorSeedService seedService = mock(OperatorSeedService.class);
	private final OperatorOtpEnrollmentService enrollmentService = mock(OperatorOtpEnrollmentService.class);

	@Test
	@DisplayName("UNIT-010: 시드가 켜져 있으면 운영자를 만든 뒤 같은 loginId로 TOTP secret을 등록한다")
	void seedsOperatorThenEnrollsSecret() {
		runner(SECRET).run(new DefaultApplicationArguments());

		verify(seedService).seedIfAbsent(eq(new LoginId("qello-admin")), any(), eq("admin"), eq("KR-TEST"),
				eq("ko-KR"), eq("Asia/Seoul"));
		verify(enrollmentService).enrollIfAbsent(eq(new LoginId("qello-admin")), any(TotpSecret.class));
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@NullAndEmptySource
	@ValueSource(strings = {"   ", "NOT-BASE32-SECRET!", "JBSWY3DPEHPK3PXP"})
	@DisplayName("UNIT-010: secret이 비었거나 형식이 틀리면 운영자를 만들기 전에 AUT-VAL-006으로 기동을 실패시킨다")
	void failsStartupBeforeSeedingOnInvalidSecret(String secret) {
		AuthException exception = catchThrowableOfType(AuthException.class,
				() -> runner(secret).run(new DefaultApplicationArguments()));

		assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_TOTP_SECRET);
		if (secret != null && !secret.isBlank()) {
			assertThat(exception.getMessage()).doesNotContain(secret);
		}
		verifyNoInteractions(seedService, enrollmentService);
	}

	@Test
	@DisplayName("UNIT-010: 시드 설정의 문자열 표현은 비밀번호와 TOTP secret을 가린다")
	void propertiesRedactSecrets() {
		assertThat(properties(SECRET).toString())
				.doesNotContain(SECRET, PASSWORD)
				.contains("password=REDACTED", "totpSecret=REDACTED");
	}

	private OperatorSeedRunner runner(String totpSecret) {
		return new OperatorSeedRunner(seedService, enrollmentService, properties(totpSecret));
	}

	private static OperatorSeedProperties properties(String totpSecret) {
		return new OperatorSeedProperties(true, "qello-admin", PASSWORD, "admin", "KR-TEST", "ko-KR", "Asia/Seoul",
				totpSecret);
	}
}
