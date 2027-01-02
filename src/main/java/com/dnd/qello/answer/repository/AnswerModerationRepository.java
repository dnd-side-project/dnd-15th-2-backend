package com.dnd.qello.answer.repository;

import java.util.Optional;

import com.dnd.qello.answer.domain.Answer;

public interface AnswerModerationRepository extends AnswerRepository {

	/** 최초 거절과 그 이벤트 저장을 같은 쓰기 트랜잭션에서 직렬화한다. */
	Optional<Answer> findByIdForUpdate(long id);
}
