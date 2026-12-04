package com.dnd.qello.auth.web;

import io.swagger.v3.oas.annotations.media.Schema;

// 비밀번호 인증(1차) 성공 응답의 data(#377).
//
// 이 세션은 OTP 검증과 로그아웃만 할 수 있다. 운영자 권한과 비밀번호 변경 필요 여부는 OTP 검증 응답
// (OperatorSessionResponse)에서 알린다. otpRequired는 지금 항상 true다. 프론트가 응답만 보고 다음 화면을 정할 수
// 있게 명시한다.
@Schema(description = "비밀번호 인증 성공 응답입니다. 세션은 Set-Cookie로 전달되며, OTP를 검증해야 운영자 API를 쓸 수 있습니다.")
public record OperatorLoginResponse(
		@Schema(description = "로그인한 운영자의 계정 식별자") long userId,

		@Schema(description = "OTP 검증이 필요한지 여부입니다. true면 이 세션은 POST /admin/otp와 POST /admin/logout"
				+ "(그리고 인증 없이 열린 GET /admin/csrf, POST /admin/login)만 호출할 수 있습니다.") boolean otpRequired) {
}
