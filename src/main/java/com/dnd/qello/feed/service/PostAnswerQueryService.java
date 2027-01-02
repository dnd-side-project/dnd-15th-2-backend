package com.dnd.qello.feed.service;

import java.time.Instant;
import java.util.List;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.feed.repository.PostAnswerQueryRepository;
import com.dnd.qello.feed.repository.PostAnswerQueryRepository.AnswerCursor;
import com.dnd.qello.feed.view.AnswerCard;

import lombok.RequiredArgsConstructor;

/**
 * 답변 열람 자격 판정과 조회 진입점. 질문글 작성자와 그 질문글의 수신 자격자가 볼 수 있다 (2026-08-07 개정, ADR
 * 0002). 답변 공감은 목록과 같은 가시성 조건의 단건 판정을 사용한다.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PostAnswerQueryService {

	private final PostAnswerQueryRepository postAnswerQueryRepository;

	public boolean canView(long viewerId, long postId, Instant at) {
		return postAnswerQueryRepository.canViewAnswers(viewerId, postId, at);
	}

	public boolean canViewAnswer(long viewerId, long postId, long answerId, Instant at) {
		return postAnswerQueryRepository.canViewAnswer(viewerId, postId, answerId, at);
	}

	/** 자격이 없으면 빈 목록을 받는다. 권한 예외를 던지지 않는 이유는 질문글 존재 여부를 흘리지 않기 위함이다. */
	public List<AnswerCard> answers(long viewerId, long postId, AnswerCursor cursor, int limit, Instant at) {
		return postAnswerQueryRepository.findAnswers(viewerId, postId, cursor, limit, at);
	}
}
