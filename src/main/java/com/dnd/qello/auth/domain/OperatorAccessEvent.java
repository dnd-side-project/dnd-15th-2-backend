package com.dnd.qello.auth.domain;

// 운영자 접근 기록의 이벤트 유형(#375). 값은 ck_operator_access_log_event_type(V34, V38에서 교체)과 같아야 한다.
//
// LOGIN_SUCCEEDED는 1차(비밀번호) 인증 성공이다. 운영자 API를 쓸 수 있는 세션은 OTP_SUCCEEDED 뒤에 생긴다(#377).
public enum OperatorAccessEvent {

	LOGIN_SUCCEEDED, LOGIN_FAILED, LOGOUT, API_CALL, OTP_SUCCEEDED, OTP_FAILED;

	// 운영자를 특정하지 못할 수 있는 것은 로그인 실패뿐이다(미존재 login_id, 요청 제한 거절). OTP는 비밀번호를 통과한
	// 세션에서만 오므로 항상 운영자가 있다.
	public boolean requiresOperator() {
		return this != LOGIN_FAILED;
	}
}
