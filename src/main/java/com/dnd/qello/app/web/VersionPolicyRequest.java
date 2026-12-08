package com.dnd.qello.app.web;

import com.dnd.qello.app.domain.AppVersion;
import com.fasterxml.jackson.databind.JsonNode;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record VersionPolicyRequest(
		@Schema(implementation = String.class, pattern = "^[0-9]+\\.[0-9]+\\.[0-9]+$", description = "최소 지원 버전입니다. 이보다 낮은 앱은 업데이트해야 합니다. 각 성분은 0..2147483647 범위의 정수이며, 선행 0 입력을 허용하고 제거하여 정규화합니다.", requiredMode = RequiredMode.REQUIRED) JsonNode minimumSupportedVersion,
		@Schema(implementation = String.class, pattern = "^[0-9]+\\.[0-9]+\\.[0-9]+$", description = "최신 버전입니다. 최소 지원 버전 이상이어야 합니다. 각 성분은 0..2147483647 범위의 정수이며, 선행 0 입력을 허용하고 제거하여 정규화합니다.", requiredMode = RequiredMode.REQUIRED) JsonNode latestVersion,
		@Schema(description = "해당 플랫폼의 앱 스토어 주소입니다.", maxLength = 2048, requiredMode = RequiredMode.REQUIRED) String storeUrl) {

	AppVersion minimum() {
		return AppVersion.parse(minimumSupportedVersion == null ? null : minimumSupportedVersion.textValue(),
				"minimumSupportedVersion");
	}

	AppVersion latest() {
		return AppVersion.parse(latestVersion == null ? null : latestVersion.textValue(), "latestVersion");
	}
}
