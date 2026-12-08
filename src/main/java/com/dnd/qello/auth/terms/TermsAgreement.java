package com.dnd.qello.auth.terms;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "가입 시 동의한 약관의 종류와 게시 버전")
public record TermsAgreement(
		@Schema(description = "약관 종류", requiredMode = Schema.RequiredMode.REQUIRED) Type termsType,
		@Schema(description = "앞뒤 공백 없는 현재 약관 버전", minLength = 1, maxLength = 100, requiredMode = Schema.RequiredMode.REQUIRED) String termsVersion) {

	public enum Type {
		SERVICE, PRIVACY, LOCATION
	}
}
