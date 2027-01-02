package com.dnd.qello.notification.fanout;

import java.util.Set;

import org.springframework.stereotype.Component;

import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.repository.AnswerRepository;
import com.dnd.qello.direction.domain.PostRecipient;
import com.dnd.qello.direction.repository.PostRecipientRepository;
import com.dnd.qello.notification.domain.NotificationType;
import com.dnd.qello.notification.domain.OutboxAggregateType;
import com.dnd.qello.notification.domain.OutboxEvent;
import com.dnd.qello.notification.domain.OutboxEventType;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
final class AnswerRejectedNotificationResolver implements NotificationFanOutResolver {

	private final AnswerRepository answerRepository;
	private final PostRecipientRepository recipientRepository;
	private final ObjectMapper objectMapper;

	@Override
	public Set<OutboxEventType> eventTypes() {
		return Set.of(OutboxEventType.ANSWER_REJECTED);
	}

	@Override
	public FanOutInstruction resolve(OutboxEvent event) {
		var payload = NotificationFanOutPayloads.read(
				objectMapper, event.payload(), NotificationFanOutPayloads.AnswerRejected.class);
		NotificationFanOutPayloads.requireEvent(event, OutboxAggregateType.ANSWER,
				OutboxEventType.ANSWER_REJECTED, payload.answerId());
		Answer answer = answerRepository.findById(event.aggregateId())
				.orElseThrow(() -> NotificationFanOutPayloads.invalidPayload(null));
		PostRecipient recipient = recipientRepository.findById(answer.getPostRecipientId())
				.orElseThrow(() -> NotificationFanOutPayloads.invalidPayload(null));
		// 본인의 검토 결과이므로 질문자와의 관계는 기록 자격이 아닌 발송 자격에서만 확인한다.
		return FanOutInstruction.question(NotificationType.ANSWER_REJECTED, answer.getAuthorId(),
				recipient.getPostId(), "answer-rejected:" + answer.getId());
	}
}
