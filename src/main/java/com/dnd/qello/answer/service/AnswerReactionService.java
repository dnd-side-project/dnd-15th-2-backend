package com.dnd.qello.answer.service;

import java.time.Instant;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.domain.AnswerReaction;
import com.dnd.qello.answer.error.AnswerErrorCode;
import com.dnd.qello.answer.error.AnswerException;
import com.dnd.qello.answer.repository.AnswerReactionRepository;
import com.dnd.qello.answer.repository.AnswerRepository;
import com.dnd.qello.direction.domain.PostRecipient;
import com.dnd.qello.direction.repository.PostRecipientRepository;
import com.dnd.qello.feed.service.PostAnswerQueryService;
import com.dnd.qello.notification.domain.OutboxAggregateType;
import com.dnd.qello.notification.domain.OutboxEvent;
import com.dnd.qello.notification.domain.OutboxEventType;
import com.dnd.qello.notification.repository.OutboxEventRepository;

import lombok.RequiredArgsConstructor;

/**
 * 답변 공감의 남김과 취소를 소유한다. 공감은 자기 답변이 아니고 판정 시점에 목록에서 볼 수 있는 답변에만 허용한다. 현재 가시성은
 * PostAnswerQueryService가 판정한다. 지연 트리거는 자기 답변 금지와 질문자·수신자 집합 소속만 커밋 시점에 검사한다.
 * <p>
 * react와 cancel을 분리하면 AnswerReactionRepository.react가 경고한 "같은 transaction 안에서
 * cancel 직후 같은 key로 react" 조합이 한 호출 안에서 만들어지지 않는다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AnswerReactionService {

	private final AnswerReactionRepository reactionRepository;
	private final AnswerRepository answerRepository;
	private final PostRecipientRepository recipientRepository;
	private final PostAnswerQueryService postAnswerQueryService;
	private final OutboxEventRepository outboxEventRepository;
	private final PlatformTransactionManager transactionManager;

	/**
	 * 이미 공감한 상태면 저장을 건너뛴다. 동시에 도착한 두 PUT이 함께 삽입을 시도해 PK 위반이 나면, 그 요청을 진 쪽으로 취급하지 않고
	 * 재조회해 이긴 쪽과 같은 결과로 수렴시킨다(둘 다 "공감함"으로 응답).
	 *
	 * @return 반영 후 그 답변의 공감 수
	 */
	public long react(long answerId, long reactorId, Instant at) {
		requireEligibleReactor(answerId, reactorId, at);
		// 동시 PUT의 PK 위반이나 지연 트리거 오류가 호출자의 트랜잭션을 깨지 않도록
		// 공감과 이벤트는 REQUIRES_NEW에서 함께 커밋한다. 실패하면 외부에서 다시 조회해
		// 다른 요청이 이미 저장한 경우만 성공으로 수렴시키고, 행이 없으면 원래 오류를 전파한다.
		TransactionTemplate newReactionAttempt = new TransactionTemplate(transactionManager);
		newReactionAttempt.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
		try {
			return newReactionAttempt.execute(status -> insertIfAbsent(answerId, reactorId, at));
		} catch (DataIntegrityViolationException race) {
			if (reactionRepository.findByAnswerIdAndReactorId(answerId, reactorId).isEmpty()) {
				throw race;
			}
			return reactionRepository.countByAnswerId(answerId);
		}
	}

	private long insertIfAbsent(long answerId, long reactorId, Instant at) {
		if (reactionRepository.findByAnswerIdAndReactorId(answerId, reactorId).isEmpty()) {
			AnswerReaction reaction = AnswerReaction.create(answerId, reactorId, at);
			reactionRepository.react(reaction);
			publishReactionEvent(reaction);
		}
		return reactionRepository.countByAnswerId(answerId);
	}

	/**
	 * 공감 자격을 검사하지 않는다. 삭제 조건이 (answerId, reactorId)라 남의 공감에는 닿지 않고, 질문글이 만료돼 자격을 잃은
	 * 뒤에도 자기가 남긴 공감은 거둘 수 있어야 한다. 공감이 없는 상태에서 호출해도 실패하지 않는다.
	 *
	 * @return 반영 후 그 답변의 공감 수
	 */
	@Transactional
	public long cancel(long answerId, long reactorId) {
		reactionRepository.cancel(answerId, reactorId);
		return reactionRepository.countByAnswerId(answerId);
	}

	/**
	 * 한 번의 호출이 현재 상태를 뒤집는다. HTTP로는 노출하지 않는다 — 재시도가 결과를 반대로 만들기 때문이다. 기존 호출자를 위해
	 * react·cancel과 같은 자격 검사·저장 연산으로 남기되, 공감 수까지 다시 세는 react·cancel을 그대로 호출하지 않는다 —
	 * toggle은 그 값을 쓰지 않으므로 매번 낭비되는 count 조회 하나를 더할 이유가 없다.
	 *
	 * @return true면 공감을 남긴 상태, false면 취소된 상태
	 */
	@Transactional
	public boolean toggle(long answerId, long reactorId, Instant at) {
		requireEligibleReactor(answerId, reactorId, at);
		if (reactionRepository.findByAnswerIdAndReactorId(answerId, reactorId).isPresent()) {
			reactionRepository.cancel(answerId, reactorId);
			return false;
		}
		AnswerReaction reaction = AnswerReaction.create(answerId, reactorId, at);
		reactionRepository.react(reaction);
		publishReactionEvent(reaction);
		return true;
	}

	private void publishReactionEvent(AnswerReaction reaction) {
		String dedupKey = answerReactedDedupKey(reaction);
		if (outboxEventRepository.findByDedupKey(dedupKey).isPresent())
			return;
		outboxEventRepository.save(OutboxEvent.pending(
				OutboxAggregateType.ANSWER, reaction.getAnswerId(), OutboxEventType.ANSWER_REACTED,
				dedupKey, answerReactedPayload(reaction), reaction.getCreatedAt()));
	}

	private static String answerReactedDedupKey(AnswerReaction reaction) {
		return "answer-reacted:" + reaction.getAnswerId() + ":"
				+ reaction.getReactorId() + ":" + reaction.getCreatedAt();
	}

	private static String answerReactedPayload(AnswerReaction reaction) {
		return "{\"answerId\":" + reaction.getAnswerId()
				+ ",\"reactorId\":" + reaction.getReactorId() + "}";
	}

	private void requireEligibleReactor(long answerId, long reactorId, Instant at) {
		Answer answer = answerRepository.findById(answerId)
				.orElseThrow(() -> new AnswerException(
						AnswerErrorCode.INVALID_ID, "answerId", "답변을 찾을 수 없습니다"));
		if (answer.getAuthorId() == reactorId) {
			throw new AnswerException(
					AnswerErrorCode.INELIGIBLE_REACTOR, "reactorId", "자기 답변에는 공감할 수 없습니다");
		}
		PostRecipient recipient = recipientRepository.findById(answer.getPostRecipientId())
				.orElseThrow(() -> new AnswerException(
						AnswerErrorCode.INVALID_ID, "postRecipientId", "수신 항목을 찾을 수 없습니다"));
		if (!postAnswerQueryService.canViewAnswer(reactorId, recipient.getPostId(), answerId, at)) {
			throw new AnswerException(AnswerErrorCode.INELIGIBLE_REACTOR, "reactorId",
					"그 질문글을 볼 수 있는 질문글 작성자 또는 수신 자격자만 답변에 공감할 수 있습니다");
		}
	}
}
