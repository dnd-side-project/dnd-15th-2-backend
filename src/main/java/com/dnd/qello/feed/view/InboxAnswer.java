package com.dnd.qello.feed.view;

import java.time.Instant;
import java.util.List;

import com.dnd.qello.answer.domain.AnswerStatus;

public record InboxAnswer(
		long answerId,
		String bodyText,
		List<MediaView> media,
		Instant submittedAt,
		AnswerStatus status) {
	public InboxAnswer {
		media = List.copyOf(media);
	}
}
