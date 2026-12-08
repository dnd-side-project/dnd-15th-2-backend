package com.dnd.qello.app.web;

import java.time.Instant;

import com.dnd.qello.app.domain.Notice.Category;
import com.dnd.qello.app.domain.Notice.Publication;
import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;

import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.media.Schema.RequiredMode;

public record NoticeRequest(
		@Schema(description = "공지 범주입니다.", allowableValues = {
				"POLICY", "GENERAL"}, requiredMode = RequiredMode.REQUIRED) String category,
		@Schema(description = "공백만 사용할 수 없는 공지 제목입니다.", maxLength = 200, requiredMode = RequiredMode.REQUIRED) String title,
		@Schema(description = "공백만 사용할 수 없는 공지 본문입니다.", requiredMode = RequiredMode.REQUIRED) String body,
		@Schema(description = "앱 스플래시에서 팝업으로 표시할지 나타냅니다.", requiredMode = RequiredMode.REQUIRED) Boolean showAsPopup,
		@Schema(description = "팝업 노출이 시작되는 시각입니다.", requiredMode = RequiredMode.REQUIRED) Instant startsAt,
		@Schema(description = "팝업 노출이 종료되는 시각입니다. 시작 시각 이후여야 합니다.", requiredMode = RequiredMode.REQUIRED) Instant endsAt,
		@Schema(description = "호스트가 있는 절대 HTTPS 주소입니다. 없으면 null입니다.", maxLength = 2048, nullable = true) String linkUrl,
		@Schema(description = "공지 활성화 여부입니다.", requiredMode = RequiredMode.REQUIRED) Boolean active){

	Publication publication() {
		return new Publication(Category.parse(category), title, body, requiredFlag(showAsPopup, "showAsPopup"),
				startsAt, endsAt, linkUrl, requiredFlag(active, "active"));
	}

	private static boolean requiredFlag(Boolean value, String field) {
		if (value == null) {
			throw new AppException(AppErrorCode.INVALID_NOTICE, field, "참 또는 거짓을 지정해야 합니다.");
		}
		return value;
	}
}
