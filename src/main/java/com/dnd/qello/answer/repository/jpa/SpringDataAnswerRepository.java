package com.dnd.qello.answer.repository.jpa;

import java.util.Collection;
import java.util.Optional;

import jakarta.persistence.LockModeType;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import com.dnd.qello.answer.domain.AnswerStatus;

interface SpringDataAnswerRepository extends JpaRepository<AnswerJpaEntity, Long> {

	@Lock(LockModeType.PESSIMISTIC_WRITE)
	@Query("SELECT a FROM AnswerJpaEntity a WHERE a.id = :id")
	Optional<AnswerJpaEntity> findByIdForUpdate(@Param("id") long id);

	Optional<AnswerJpaEntity> findByAuthorIdAndIdempotencyKey(long authorId, String idempotencyKey);

	Optional<AnswerJpaEntity> findByIdAndAuthorId(long id, long authorId);

	boolean existsByPostRecipientIdAndStatusIn(long postRecipientId, Collection<AnswerStatus> statuses);
}
