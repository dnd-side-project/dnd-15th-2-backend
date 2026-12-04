package com.dnd.qello.auth.web;

import jakarta.validation.constraints.NotNull;

import io.swagger.v3.oas.annotations.media.Schema;

// 운영자 OTP 검증 요청 본문(#377).
//
// 형식(6자리 숫자)은 여기서 막지 않는다. 공통 검증 오류로 거절하면 실패 횟수에 더해지지 않아 대입 통로가 된다.
// 서비스가 형식 위반도 AUT-APP-011로 거절하고 실패로 센다. toString에서 코드를 가리고 @Schema에 example을 넣지 않는다.
@Schema(description = "운영자 OTP 검증 요청")
public record OperatorOtpRequest(
		@Schema(description = "인증 앱이 보여 주는 6자리 숫자 코드입니다. 30초마다 바뀌고, 한 번 통과한 코드는 다시 쓸 수 없습니다.") @NotNull(message = "code는 필수입니다") String code) {

	@Override
	public String toString() {
		return "OperatorOtpRequest[code=REDACTED]";
	}
}
