package com.dnd.qello.app.domain;

import java.time.Instant;

import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.auth.domain.DevicePlatform;

public record VersionPolicy(DevicePlatform platform, AppVersion minimumSupportedVersion, AppVersion latestVersion,
		String storeUrl, Instant updatedAt) {

	public VersionPolicy {
		if (minimumSupportedVersion.compareTo(latestVersion) > 0) {
			throw new AppException(AppErrorCode.INVALID_VERSION_POLICY, "minimumSupportedVersion",
					"최소 지원 버전은 최신 버전 이하여야 합니다.");
		}
		if (storeUrl == null || storeUrl.isBlank() || storeUrl.codePointCount(0, storeUrl.length()) > 2048) {
			throw new AppException(AppErrorCode.INVALID_VERSION_POLICY, "storeUrl",
					"스토어 주소는 비어 있지 않은 2048자 이하여야 합니다.");
		}
	}
}
