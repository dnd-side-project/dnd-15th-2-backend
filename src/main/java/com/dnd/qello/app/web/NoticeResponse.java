package com.dnd.qello.app.web;

import java.time.Instant;

import com.dnd.qello.app.domain.Notice;
import com.dnd.qello.app.domain.Notice.Category;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

public record NoticeResponse(
		@Schema(description = "공지 식별자입니다.") long id,
		@Schema(description = "공지 범주입니다.") Category category,
		@Schema(description = "공지 제목입니다.") String title,
		@Schema(description = "공지 본문입니다.") String body,
		@Schema(description = "팝업 공지 여부입니다.") boolean showAsPopup,
		@Schema(description = "팝업 노출이 시작되는 시각입니다.") Instant startsAt,
		@Schema(description = "이 시각부터 팝업을 노출하지 않습니다.") Instant endsAt,
		@JsonInclude(JsonInclude.Include.ALWAYS) @Schema(description = "공지 링크입니다. 없으면 null입니다.", nullable = true) String linkUrl,
		@Schema(description = "공지 활성화 여부입니다.") boolean active,
		@Schema(description = "공지를 생성한 시각입니다.") Instant createdAt,
		@Schema(description = "공지를 마지막으로 수정한 시각입니다.") Instant updatedAt) {

	static NoticeResponse from(Notice notice) {
		var publication = notice.publication();
		return new NoticeResponse(notice.id(), publication.category(), publication.title(), publication.body(),
				publication.showAsPopup(), publication.startsAt(), publication.endsAt(), publication.linkUrl(),
				publication.active(), notice.createdAt(), notice.updatedAt());
	}
}
