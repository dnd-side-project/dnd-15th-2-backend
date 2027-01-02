package com.dnd.qello.answer.repository.jpa;

import java.util.List;
import java.util.Optional;

import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.domain.AnswerStatus;
import com.dnd.qello.answer.repository.AnswerModerationRepository;

import lombok.RequiredArgsConstructor;

@Repository
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class JpaAnswerRepository implements AnswerModerationRepository {

	private final SpringDataAnswerRepository repository;

	@Override
	@Transactional
	public Answer save(Answer answer) {
		return AnswerJpaMapper.toDomain(repository.saveAndFlush(new AnswerJpaEntity(answer)));
	}

	@Override
	public Optional<Answer> findById(long id) {
		return repository.findById(id).map(AnswerJpaMapper::toDomain);
	}

	@Override
	public Optional<Answer> findByIdForUpdate(long id) {
		return repository.findByIdForUpdate(id).map(AnswerJpaMapper::toDomain);
	}

	@Override
	public Optional<Answer> findByAuthorAndIdempotencyKey(long authorId, String idempotencyKey) {
		return repository.findByAuthorIdAndIdempotencyKey(authorId, idempotencyKey)
				.map(AnswerJpaMapper::toDomain);
	}

	@Override
	public Optional<Answer> findByIdAndAuthorId(long id, long authorId) {
		return repository.findByIdAndAuthorId(id, authorId).map(AnswerJpaMapper::toDomain);
	}

	@Override
	public boolean hasPendingAnswerForPostRecipient(long postRecipientId) {
		return repository.existsByPostRecipientIdAndStatusIn(
				postRecipientId, List.of(AnswerStatus.SUBMITTED, AnswerStatus.SAFETY_CHECKING));
	}
}
