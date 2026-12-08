package com.dnd.qello.app.web;

import java.time.Instant;

import com.dnd.qello.app.domain.VersionPolicy;
import com.dnd.qello.auth.domain.DevicePlatform;

import io.swagger.v3.oas.annotations.media.Schema;

public record VersionPolicyResponse(
		@Schema(description = "이 정책이 적용되는 앱 플랫폼입니다.") DevicePlatform platform,
		@Schema(description = "최소 지원 버전입니다. 이보다 낮은 버전은 업데이트해야 합니다.") String minimumSupportedVersion,
		@Schema(description = "최신 버전입니다. 지원 범위 안에서 이보다 낮은 버전은 업데이트를 권장합니다.") String latestVersion,
		@Schema(description = "해당 플랫폼의 앱 스토어 주소입니다.") String storeUrl,
		@Schema(description = "정책을 마지막으로 수정한 시각입니다.") Instant updatedAt) {

	static VersionPolicyResponse from(VersionPolicy policy) {
		return new VersionPolicyResponse(policy.platform(), policy.minimumSupportedVersion().toString(),
				policy.latestVersion().toString(), policy.storeUrl(), policy.updatedAt());
	}
}
