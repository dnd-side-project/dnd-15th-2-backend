package com.dnd.qello.app.web;

import java.util.List;

import com.dnd.qello.app.service.BootstrapSnapshot;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record AppBootstrapResponse(
		@JsonInclude(JsonInclude.Include.ALWAYS) @Schema(description = "요청한 플랫폼의 버전 정책입니다. 설정하지 않았으면 null입니다.", requiredMode = RequiredMode.REQUIRED) VersionPolicyResponse versionPolicy,
		@Schema(description = "현재 활성화된 팝업 공지입니다. 시작 시각과 ID에 대해 내림차순이며, 없으면 빈 배열입니다.", requiredMode = RequiredMode.REQUIRED) List<NoticeResponse> notices,
		@Schema(description = "서비스·개인정보·위치 약관의 현재 버전입니다.", requiredMode = RequiredMode.REQUIRED) TermsVersionsResponse termsVersions) {

	static AppBootstrapResponse from(BootstrapSnapshot snapshot) {
		var policy = snapshot.versionPolicy();
		var terms = snapshot.termsVersions();
		return new AppBootstrapResponse(policy == null ? null : VersionPolicyResponse.from(policy),
				snapshot.notices().stream().map(NoticeResponse::from).toList(),
				new TermsVersionsResponse(terms.service(), terms.privacy(), terms.location()));
	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record TermsVersionsResponse(
			@JsonProperty("SERVICE") @Schema(description = "서비스 이용약관의 현재 버전입니다.", nullable = true, requiredMode = RequiredMode.REQUIRED) String service,
			@JsonProperty("PRIVACY") @Schema(description = "개인정보 약관의 현재 버전입니다.", nullable = true, requiredMode = RequiredMode.REQUIRED) String privacy,
			@JsonProperty("LOCATION") @Schema(description = "위치정보 이용약관의 현재 버전입니다.", nullable = true, requiredMode = RequiredMode.REQUIRED) String location) {
	}
}
