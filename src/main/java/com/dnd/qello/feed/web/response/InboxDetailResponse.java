package com.dnd.qello.feed.web.response;

import java.time.Instant;
import java.util.List;

import com.dnd.qello.feed.view.InboxAnswer;
import com.dnd.qello.feed.view.InboxDetail;
import com.fasterxml.jackson.annotation.JsonInclude;

import io.swagger.v3.oas.annotations.media.Schema;

/** 수신함 카드, 열람·넘김 시각과 본인이 제출한 최신 답변을 반환한다. */
public record InboxDetailResponse(
		@Schema(description = "받은 질문 카드. list 응답의 카드와 같은 구조입니다") InboxListingResponse.Card card,
		@Schema(description = "이 항목을 처음 연 시각") Instant openedAt,
		@Schema(description = "넘김을 요청한 시각. 넘김을 요청하지 않았으면 null입니다") Instant skipRequestedAt,
		@JsonInclude(JsonInclude.Include.ALWAYS) @Schema(description = "내가 제출한 최신 답변입니다. 없거나 최신 답변이 숨김·삭제되었으면 null입니다", requiredMode = Schema.RequiredMode.REQUIRED) MyAnswer myAnswer) {
	public static InboxDetailResponse from(InboxDetail detail) {
		return new InboxDetailResponse(
				InboxListingResponse.Card.from(detail.card()), detail.openedAt(), detail.skipRequestedAt(),
				MyAnswer.from(detail.myAnswer()));
	}

	@Schema(name = "InboxMyAnswer", types = {"object", "null"})
	public record MyAnswer(
			@Schema(description = "내 답변 식별자") long answerId,
			@Schema(description = "내 답변 본문", nullable = true) String bodyText,
			@Schema(description = "조회할 수 있는 내 답변의 사진입니다. 없으면 빈 배열입니다") List<MediaResponse> media,
			@Schema(description = "내 답변이 접수된 시각") Instant submittedAt,
			@Schema(description = "내 답변의 검토 상태입니다. 운영자 검토 대기도 UNDER_REVIEW입니다") ReviewStatus status) {
		private static MyAnswer from(InboxAnswer answer) {
			if (answer == null) {
				return null;
			}
			ReviewStatus status = switch (answer.status()) {
				case SUBMITTED, SAFETY_CHECKING -> ReviewStatus.UNDER_REVIEW;
				case PUBLISHED -> ReviewStatus.PUBLISHED;
				case REJECTED -> ReviewStatus.REJECTED;
				case HIDDEN, DELETED -> null;
			};
			return status == null
					? null
					: new MyAnswer(answer.answerId(), answer.bodyText(),
							MediaResponse.from(answer.media()), answer.submittedAt(), status);
		}
	}

	public enum ReviewStatus {
		UNDER_REVIEW, PUBLISHED, REJECTED
	}
}
