package com.dnd.qello.auth.error;

import org.springframework.http.HttpStatus;

import com.dnd.qello.common.error.ErrorCategory;
import com.dnd.qello.common.error.ErrorCode;

// 인증·인가 기능의 오류 코드.
//
// 로그인 실패는 원인을 구분해 노출하지 않는다. 존재하지 않는 login_id와 잘못된 비밀번호가
// 다른 코드로 나가면 계정 열거에 쓰인다.
public enum AuthErrorCode implements ErrorCode {

	// login_id 형식 위반. 공백, 길이 초과, 소문자가 아닌 문자
	INVALID_LOGIN_ID(HttpStatus.BAD_REQUEST, "AUT-VAL-001", ErrorCategory.VAL, "로그인 식별자가 올바르지 않습니다."),

	// 자격증명 필수 값 누락
	REQUIRED_VALUE_MISSING(HttpStatus.BAD_REQUEST, "AUT-VAL-002", ErrorCategory.VAL, "인증 필수 값이 없습니다."),

	// installation_id 형식 위반. 공백, 64자 초과
	INVALID_INSTALLATION_ID(HttpStatus.BAD_REQUEST, "AUT-VAL-003", ErrorCategory.VAL, "기기 식별자가 올바르지 않습니다."),

	// 국가 코드 형식·지원 국가·기준 지역 계층이 등록 요청과 일치하지 않음
	INVALID_COUNTRY_CODE(HttpStatus.BAD_REQUEST, "AUT-VAL-004", ErrorCategory.VAL, "국가 코드가 올바르지 않습니다."),

	// 운영자 새 비밀번호가 작성 규칙(길이·문자 종류·허용 문자·login_id와 같은 값)을 어김(#376)
	PASSWORD_POLICY_VIOLATION(
			HttpStatus.BAD_REQUEST, "AUT-VAL-005", ErrorCategory.VAL, "비밀번호 작성 규칙에 맞지 않습니다."),

	// 시드 설정의 TOTP secret이 Base32가 아니거나 160비트보다 짧음(#377). 기동 시 검증이며 API 응답으로 나가지 않는다
	INVALID_TOTP_SECRET(HttpStatus.BAD_REQUEST, "AUT-VAL-006", ErrorCategory.VAL, "TOTP secret 형식이 올바르지 않습니다."),

	INVALID_SIGNUP_AGREEMENTS(
			HttpStatus.BAD_REQUEST, "AUT-VAL-007", ErrorCategory.VAL, "가입 약관 세 종류에 각각 한 번 동의해야 합니다."),

	INVALID_TERMS_VERSION(
			HttpStatus.BAD_REQUEST, "AUT-VAL-008", ErrorCategory.VAL, "약관 버전은 앞뒤 공백 없는 1~100자여야 합니다."),

	AGE_CONFIRMATION_REQUIRED(
			HttpStatus.BAD_REQUEST, "AUT-VAL-009", ErrorCategory.VAL, "만 14세 이상임을 확인해야 합니다."),

	// 잠금 상태와 잠금 해제 시각이 맞지 않는 등 자격증명 자체의 불변식 위반
	INVALID_CREDENTIAL_STATE(HttpStatus.BAD_REQUEST, "AUT-DOM-001", ErrorCategory.DOM, "자격증명 상태가 올바르지 않습니다."),

	// 로그인 실패. 계정 없음과 비밀번호 불일치를 같은 코드로 응답한다
	LOGIN_FAILED(HttpStatus.UNAUTHORIZED, "AUT-APP-001", ErrorCategory.APP, "로그인 정보가 올바르지 않습니다."),

	// 연속 실패로 잠긴 자격증명. 잠금이 풀리면 해소된다
	CREDENTIAL_LOCKED(HttpStatus.LOCKED, "AUT-APP-002", ErrorCategory.APP, "잠긴 계정입니다. 잠시 후 다시 시도해 주세요."),

	// 계정이 ACTIVE가 아니어서 로그인할 수 없음
	ACCOUNT_NOT_ACTIVE(HttpStatus.FORBIDDEN, "AUT-APP-003", ErrorCategory.APP, "사용할 수 없는 계정입니다."),

	// 자격증명을 찾을 수 없음. 로그인 경로가 아닌 관리 경로에서만 노출한다
	CREDENTIAL_NOT_FOUND(HttpStatus.NOT_FOUND, "AUT-APP-004", ErrorCategory.APP, "자격증명을 찾을 수 없습니다."),

	// ACTIVE 상태인 installation_id로 재등록 시도. 기기를 잃어버린 경우가 아니면 재등록이 아니라
	// 토큰 재발급(POST /api/v1/auth/token)을 호출해야 한다
	DEVICE_ALREADY_REGISTERED(HttpStatus.CONFLICT, "AUT-APP-005", ErrorCategory.APP, "이미 등록된 기기입니다."),

	// 토큰 재발급 시 device_secret이 일치하지 않거나 자격증명이 REVOKED 상태. 재등록이 필요하다
	DEVICE_CREDENTIAL_INVALID(HttpStatus.UNAUTHORIZED, "AUT-APP-006", ErrorCategory.APP, "기기 자격증명이 유효하지 않습니다."),

	// 기기 등록·토큰 재발급·운영자 로그인에서 클라이언트 IP 단위 요청 한도를 넘음(#315)
	RATE_LIMIT_EXCEEDED(
			HttpStatus.TOO_MANY_REQUESTS, "AUT-APP-007", ErrorCategory.APP, "요청이 너무 많습니다. 잠시 후 다시 시도해 주세요."),

	// 초기 비밀번호이거나 변경 주기가 지난 운영자 세션. 비밀번호 변경·로그아웃만 허용한다(#376)
	PASSWORD_CHANGE_REQUIRED(HttpStatus.FORBIDDEN, "AUT-APP-008", ErrorCategory.APP, "비밀번호를 변경해야 합니다."),

	// 비밀번호 변경 요청의 현재 비밀번호 불일치. 로그인과 같은 실패 카운터에 더한다(#376).
	// 로그인한 세션에서만 나오므로 AUT-APP-001과 달리 원인을 숨기지 않는다. 401을 쓰면 세션 만료로 오해한다
	CURRENT_PASSWORD_MISMATCH(
			HttpStatus.BAD_REQUEST, "AUT-APP-009", ErrorCategory.APP, "현재 비밀번호가 올바르지 않습니다."),

	// 새 비밀번호가 현재 비밀번호와 같음(#376)
	PASSWORD_NOT_CHANGED(
			HttpStatus.BAD_REQUEST, "AUT-APP-010", ErrorCategory.APP, "현재 비밀번호와 다른 비밀번호를 입력해 주세요."),

	// OTP 코드 불일치(#377). 틀린 코드, 6자리 숫자가 아닌 값, 이미 통과한 time step의 코드를 구분하지 않는다. 모두
	// 로그인과
	// 같은 실패 카운터에 더한다. 비밀번호를 통과한 세션에서만 나오므로 401을 쓰면 세션 만료로 오해한다
	OTP_MISMATCH(HttpStatus.BAD_REQUEST, "AUT-APP-011", ErrorCategory.APP, "인증 코드가 올바르지 않습니다."),

	// 비밀번호만 통과한 운영자 세션. OTP 검증·로그아웃만 허용한다(#377)
	OTP_VERIFICATION_REQUIRED(HttpStatus.FORBIDDEN, "AUT-APP-012", ErrorCategory.APP, "인증 코드를 확인해야 합니다."),

	// OTP secret이 등록되지 않은 운영자. 비밀번호가 맞을 때만 나가므로 계정 열거에 쓰이지 않는다(#377)
	OTP_NOT_ENROLLED(HttpStatus.FORBIDDEN, "AUT-APP-013", ErrorCategory.APP, "2차 인증이 등록되지 않은 계정입니다."),

	SIGNUP_TERMS_VERSION_MISMATCH(
			HttpStatus.BAD_REQUEST, "AUT-APP-014", ErrorCategory.APP, "현재 약관 버전으로 동의해야 합니다."),

	SIGNUP_TERMS_UNAVAILABLE(
			HttpStatus.SERVICE_UNAVAILABLE, "AUT-APP-015", ErrorCategory.APP, "현재 가입 약관을 사용할 수 없습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final ErrorCategory category;
	private final String message;

	AuthErrorCode(HttpStatus httpStatus, String code, ErrorCategory category, String message) {
		this.httpStatus = httpStatus;
		this.code = code;
		this.category = category;
		this.message = message;
	}

	@Override
	public HttpStatus httpStatus() {
		return httpStatus;
	}

	@Override
	public String code() {
		return code;
	}

	@Override
	public ErrorCategory category() {
		return category;
	}

	@Override
	public String message() {
		return message;
	}
}
