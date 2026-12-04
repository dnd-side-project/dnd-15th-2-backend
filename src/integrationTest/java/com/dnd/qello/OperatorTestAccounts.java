/*
 * Created at: 2026-11-24T23:50:07+09:00
 * Source scenario: TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-INT-010 (seed helper)
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-INT-011 (OTP helper, added 2026-12-04T03:10:25+09:00)
 */
package com.dnd.qello;

import java.time.Clock;
import java.time.Instant;

import jakarta.servlet.http.Cookie;

import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;

import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.security.otp.TotpCodeVerifier;
import com.dnd.qello.auth.security.otp.TotpSecret;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

// #376: 시드한 운영자는 비밀번호를 바꿔야 하는 상태(password_change_required = TRUE)로 시작하고, 그 세션은 운영자
// API에서 403 AUT-APP-008을 받는다. 시드 직후 운영자 API를 호출하는 통합 테스트는 이 helper로 변경을 마친 상태로
// 바꾼다. 그 밖의 기대값은 바꾸지 않는다.
//
// #377: 운영자 로그인은 비밀번호 → OTP 두 단계다. 운영자 API를 쓰는 통합 테스트는 시드 직후 enrollOtp로 fixture
// secret을 등록하고, 로그인 뒤 otpCode로 만든 코드를 POST /admin/otp에 보낸다.
final class OperatorTestAccounts {

	// 테스트 전용 합성 Base32 secret(160비트). 운영자 secret이 아니고 RFC 6238 테스트 벡터와도 다르다.
	static final String OTP_SECRET = "JBSWY3DPEHPK3PXPJBSWY3DPEHPK3PXP";

	private OperatorTestAccounts() {
	}

	static void completePasswordChange(JdbcTemplate jdbcTemplate, String loginId) {
		int updated = jdbcTemplate.update(
				"UPDATE operator_credential SET password_change_required = FALSE WHERE login_id = ?",
				LoginId.of(loginId).value());
		if (updated != 1) {
			throw new IllegalStateException("시드한 운영자 자격증명이 없습니다");
		}
	}

	static void enrollOtp(OperatorOtpEnrollmentService enrollmentService, String loginId) {
		enrollmentService.enrollIfAbsent(LoginId.of(loginId), TotpSecret.fromBase32(OTP_SECRET));
	}

	// 같은 30초 안에 같은 운영자가 여러 번 OTP를 통과하는 테스트가 재사용 거부에 걸리지 않게 마지막 사용 step을 비우고
	// 컨텍스트 Clock의 현재 step 코드를 만든다. 재사용 방지를 검증하는 테스트에서는 쓰지 않는다.
	static String otpCode(JdbcTemplate jdbcTemplate, String loginId, Clock clock) {
		int updated = jdbcTemplate.update(
				"UPDATE operator_credential SET otp_last_used_step = NULL WHERE login_id = ?",
				LoginId.of(loginId).value());
		if (updated != 1) {
			throw new IllegalStateException("시드한 운영자 자격증명이 없습니다");
		}
		return codeAt(TotpCodeVerifier.stepAt(Instant.now(clock)));
	}

	static String codeAt(long step) {
		return TotpCodeVerifier.codeAt(TotpSecret.fromBase32(OTP_SECRET), step);
	}

	static String otpBody(String code) {
		return "{\"code\":\"%s\"}".formatted(code);
	}

	// 비밀번호만 통과한 세션으로 OTP를 통과시키고, 세션 ID가 바뀐 운영자 세션 쿠키를 돌려준다. 200이 아니면 실패시킨다.
	static Cookie passOtp(MockMvc mockMvc, Cookie pendingSession, String csrfHeaderName, String csrfToken,
			Cookie[] csrfCookies, JdbcTemplate jdbcTemplate, String loginId, Clock clock) throws Exception {
		var response = mockMvc.perform(post("/admin/otp")
				.header(csrfHeaderName, csrfToken)
				.cookie(csrfCookies)
				.cookie(pendingSession)
				.contentType(MediaType.APPLICATION_JSON)
				.content(otpBody(otpCode(jdbcTemplate, loginId, clock))))
				.andReturn()
				.getResponse();
		if (response.getStatus() != 200 || response.getCookie("SESSION") == null) {
			throw new IllegalStateException("OTP 검증이 실패했습니다: HTTP " + response.getStatus());
		}
		return response.getCookie("SESSION");
	}
}
