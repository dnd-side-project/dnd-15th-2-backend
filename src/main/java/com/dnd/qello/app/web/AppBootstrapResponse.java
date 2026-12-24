package com.dnd.qello.app.web;

import java.time.Instant;
import java.util.List;

import com.dnd.qello.app.service.BootstrapSnapshot;
import com.dnd.qello.terms.TermsRevision;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record AppBootstrapResponse(
		@JsonInclude(JsonInclude.Include.ALWAYS) @Schema(description = "요청한 플랫폼의 버전 정책입니다. 설정하지 않았으면 null입니다.", requiredMode = RequiredMode.REQUIRED) VersionPolicyResponse versionPolicy,
		@Schema(description = "현재 활성화된 팝업 공지입니다. 시작 시각과 ID에 대해 내림차순이며, 없으면 빈 배열입니다.", requiredMode = RequiredMode.REQUIRED) List<NoticeResponse> notices,
		@Schema(description = "서비스·개인정보·위치 약관의 현재 버전입니다.", requiredMode = RequiredMode.REQUIRED) TermsVersionsResponse termsVersions,
		@Schema(description = "서비스·개인정보·위치 약관의 현재 버전, 시행 시각, 본문 주소입니다.", requiredMode = RequiredMode.REQUIRED) TermsResponse terms) {

	static AppBootstrapResponse from(BootstrapSnapshot snapshot) {
		var policy = snapshot.versionPolicy();
		var current = snapshot.terms();
		var terms = new TermsResponse(TermRevisionResponse.from(current.service()),
				TermRevisionResponse.from(current.privacy()), TermRevisionResponse.from(current.location()));
		return new AppBootstrapResponse(policy == null ? null : VersionPolicyResponse.from(policy),
				snapshot.notices().stream().map(NoticeResponse::from).toList(),
				new TermsVersionsResponse(version(terms.service()), version(terms.privacy()),
						version(terms.location())),
				terms);
	}

	private static String version(TermRevisionResponse revision) {
		return revision == null ? null : revision.version();
	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record TermsVersionsResponse(
			@JsonProperty("SERVICE") @Schema(description = "서비스 이용약관의 현재 버전입니다.", nullable = true, requiredMode = RequiredMode.REQUIRED) String service,
			@JsonProperty("PRIVACY") @Schema(description = "개인정보 약관의 현재 버전입니다.", nullable = true, requiredMode = RequiredMode.REQUIRED) String privacy,
			@JsonProperty("LOCATION") @Schema(description = "위치정보 이용약관의 현재 버전입니다.", nullable = true, requiredMode = RequiredMode.REQUIRED) String location) {
	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	public record TermsResponse(
			@JsonProperty("SERVICE") @Schema(description = "현재 서비스 이용약관입니다. 시행 중인 약관이 없으면 null입니다.", requiredMode = RequiredMode.REQUIRED) TermRevisionResponse service,
			@JsonProperty("PRIVACY") @Schema(description = "현재 개인정보 약관입니다. 시행 중인 약관이 없으면 null입니다.", requiredMode = RequiredMode.REQUIRED) TermRevisionResponse privacy,
			@JsonProperty("LOCATION") @Schema(description = "현재 위치정보 이용약관입니다. 시행 중인 약관이 없으면 null입니다.", requiredMode = RequiredMode.REQUIRED) TermRevisionResponse location) {
	}

	@JsonInclude(JsonInclude.Include.ALWAYS)
	@Schema(types = {"object", "null"})
	public record TermRevisionResponse(
			@Schema(description = "약관 버전입니다.", requiredMode = RequiredMode.REQUIRED) String version,
			@Schema(description = "약관 시행 시각입니다. UTC로 반환합니다.", requiredMode = RequiredMode.REQUIRED) Instant effectiveAt,
			@Schema(description = "약관 본문 주소입니다. 설정하지 않았으면 null입니다.", types = {
					"string", "null"}, requiredMode = RequiredMode.REQUIRED) String url){

		static TermRevisionResponse from(TermsRevision revision) {
			return revision == null
					? null
					: new TermRevisionResponse(revision.version(), revision.effectiveAt(),
							revision.url());
		}
	}
}
