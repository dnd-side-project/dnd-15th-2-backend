package com.dnd.qello.auth.web;

import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.access.AccessDeniedHandler;
import org.springframework.security.web.csrf.CsrfException;
import org.springframework.stereotype.Component;

import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.common.error.CommonErrorCode;
import com.dnd.qello.common.error.ErrorCode;
import com.dnd.qello.common.web.ApiErrorResponseWriter;

import lombok.RequiredArgsConstructor;

// 필터 단계에서 끝나는 인증·인가 실패의 응답을 만든다.
//
// 이 실패들은 controller에 닿지 않으므로 GlobalExceptionHandler를 거치지 않는다.
// 여기서 같은 형식을 쓰지 않으면 401·403만 응답 계약을 벗어난다.
@Component
@RequiredArgsConstructor
public class AuthEntryPoints {

	private final ApiErrorResponseWriter errorWriter;

	public AuthenticationEntryPoint unauthorized() {
		return (request, response, exception) -> errorWriter.write(response, CommonErrorCode.UNAUTHORIZED, null, null);
	}

	// 제한된 운영자 세션의 권한 거부는 다음 단계를 알리는 코드로 응답한다. OTP 대기 세션은 AUT-APP-012(#377), 비밀번호를
	// 바꿔야 하는 세션은 AUT-APP-008(#376)이다. 프론트가 이 코드로 OTP·변경 화면을 띄운다. CSRF
	// 거부(CsrfException)는
	// 같은 핸들러로 오지만 원인이 다르므로 공통 403을 유지한다.
	public AccessDeniedHandler forbidden() {
		return (request, response, exception) -> errorWriter.write(response, forbiddenCode(exception), null, null);
	}

	private static ErrorCode forbiddenCode(Exception exception) {
		if (exception instanceof CsrfException) {
			return CommonErrorCode.FORBIDDEN;
		}
		if (OperatorAccessContext.isOtpPendingSession()) {
			return AuthErrorCode.OTP_VERIFICATION_REQUIRED;
		}
		if (OperatorAccessContext.isPasswordChangeSession()) {
			return AuthErrorCode.PASSWORD_CHANGE_REQUIRED;
		}
		return CommonErrorCode.FORBIDDEN;
	}

}
