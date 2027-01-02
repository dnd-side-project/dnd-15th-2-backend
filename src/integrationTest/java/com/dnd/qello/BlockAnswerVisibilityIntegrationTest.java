/**
 * Created at: 2027-01-02T18:28:31+09:00
 * Source scenario: TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY-INT-001 through INT-005
 */
package com.dnd.qello;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.feed.service.InboxQueryService;
import com.dnd.qello.feed.service.PostAnswerQueryService;
import com.dnd.qello.feed.service.SentPostQueryService;
import com.dnd.qello.feed.view.AnswerCard;
import com.dnd.qello.feed.view.InboxCard;
import com.dnd.qello.feed.view.InboxCategory;
import com.dnd.qello.feed.view.InboxDetail;
import com.dnd.qello.feed.view.SentPostCard;
import com.dnd.qello.feed.view.SentPostDetail;
import com.dnd.qello.feed.view.SentPostFilter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertAll;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class BlockAnswerVisibilityIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION = "TEST-GH482";
	private static final Instant MATCHED_AT = Instant.parse("2026-12-01T00:00:00Z");
	private static final Instant FIRST_ANSWER_AT = MATCHED_AT.plusSeconds(60);
	private static final Instant NEXT_ANSWER_AT = FIRST_ANSWER_AT.plusSeconds(1);
	private static final Instant BLOCKED_AT = MATCHED_AT.plusSeconds(120);
	private static final Instant RELEASED_AT = MATCHED_AT.plusSeconds(180);
	private static final Instant VIEWED_AT = MATCHED_AT.plusSeconds(240);
	private static final Instant EXPIRES_AT = MATCHED_AT.plusSeconds(3600);

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private PostAnswerQueryService answers;
	@Autowired
	private SentPostQueryService sent;
	@Autowired
	private InboxQueryService inbox;

	private long postId;
	private Viewer sender;
	private Viewer a;
	private Viewer b;
	private Viewer c;

	@BeforeEach
	void createQuestionWithThreeRecipients() {
		jdbc.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES (?, 'KR', 'GH482', 'REGION')
				""", REGION);
		long senderId = account("gh482-q");
		long questionId = jdbc.queryForObject("""
				INSERT INTO approved_question
					(source_type, status, question_text, answer_format, active_from, approved_at, approved_by)
				VALUES ('OPERATOR', 'ACTIVE', '차단 가시성 테스트 질문', 'TEXT', ?, ?, ?)
				RETURNING id
				""", Long.class, Timestamp.from(MATCHED_AT), Timestamp.from(MATCHED_AT), senderId);
		postId = jdbc.queryForObject("""
				INSERT INTO direction_post
					(sender_id, approved_question_id, status, idempotency_key, body_text,
					 coarse_region_code, moderation_status, submitted_at, published_at, expires_at)
				VALUES (?, ?, 'ACTIVE', 'gh482-post', '질문 본문', ?, 'PASSED', ?, ?, ?)
				RETURNING id
				""", Long.class, senderId, questionId, REGION, Timestamp.from(MATCHED_AT), Timestamp.from(MATCHED_AT),
				Timestamp.from(EXPIRES_AT));
		sender = new Viewer(senderId, null);
		a = recipient("gh482-a");
		b = recipient("gh482-b");
		c = recipient("gh482-c");
	}

	@ParameterizedTest(name = "작성자가 먼저 차단={0}")
	@ValueSource(booleans = {true, false})
	@DisplayName("INT-001: 보낸 질문은 어느 방향의 차단이든 상대 답변과 두 집계에서 함께 제외한다")
	void sentQuestionHidesBlockedAuthor(boolean authorBlocks) {
		var answerA = publish(a, "A의 답변", FIRST_ANSWER_AT);
		var answerC = publish(c, "C의 답변", FIRST_ANSWER_AT);
		Viewer blocker = authorBlocks ? a : sender;
		Viewer blocked = authorBlocks ? sender : a;

		assertVisibility("차단 전", sender, 2, answerA, answerC);
		assertVisibility("차단 전", b, 2, answerA, answerC);
		block(blocker, blocked);
		assertAll(
				() -> assertVisibility("차단 중", sender, 1, answerC),
				() -> assertVisibility("제3자 유지", b, 2, answerA, answerC));
		release(blocker, blocked);
		assertVisibility("해제 후", sender, 2, answerA, answerC);
		assertVisibility("해제 후", b, 2, answerA, answerC);
	}

	@ParameterizedTest(name = "A가 먼저 차단={0}")
	@ValueSource(booleans = {true, false})
	@DisplayName("INT-002: 수신자끼리 차단하면 서로의 답변만 숨기고 본인 및 제3자 답변은 유지한다")
	void inboxHidesOnlyOtherBlockedRecipient(boolean aBlocks) {
		var answerA = publish(a, "A의 답변", FIRST_ANSWER_AT);
		var answerB = publish(b, "B의 답변", FIRST_ANSWER_AT);
		var answerC = publish(c, "C의 답변", FIRST_ANSWER_AT);
		Viewer blocker = aBlocks ? a : b;
		Viewer blocked = aBlocks ? b : a;

		for (Viewer viewer : List.of(a, b, c)) {
			assertVisibility("차단 전", viewer, 2, answerA, answerB, answerC);
		}
		block(blocker, blocked);
		assertAll(
				() -> assertVisibility("차단 중 A", a, 1, answerA, answerC),
				() -> assertVisibility("차단 중 B", b, 1, answerB, answerC),
				() -> assertVisibility("제3자 유지", c, 2, answerA, answerB, answerC));
		release(blocker, blocked);
		for (Viewer viewer : List.of(a, b, c)) {
			assertVisibility("해제 후", viewer, 2, answerA, answerB, answerC);
		}
	}

	@ParameterizedTest(name = "질문자 조회={0}")
	@ValueSource(booleans = {true, false})
	@DisplayName("INT-003: 상호 차단은 마지막 활성 차단을 해제할 때만 답변과 집계를 복구한다")
	void mutualBlockRemainsUntilBothDirectionsAreReleased(boolean senderViews) {
		Viewer viewer = senderViews ? sender : b;
		var answerA = publish(a, "A의 답변", FIRST_ANSWER_AT);
		var answerC = publish(c, "C의 답변", FIRST_ANSWER_AT);
		block(a, viewer);
		block(viewer, a);
		assertVisibility("상호 차단", viewer, 1, answerC);

		release(viewer, a);
		assertVisibility("일부 해제", viewer, 1, answerC);
		release(a, viewer);
		assertVisibility("최종 해제", viewer, 2, answerA, answerC);
	}

	@ParameterizedTest(name = "질문자 조회={0}")
	@ValueSource(booleans = {true, false})
	@DisplayName("INT-004: 차단·해제는 읽음 경계와 원본 답변을 바꾸지 않는다")
	void blockAndReleasePreserveReadBoundary(boolean senderViews) {
		Viewer viewer = senderViews ? sender : b;
		var answerC = publish(c, "읽음 경계와 동시에 공개", FIRST_ANSWER_AT);
		var answerA = publish(a, "읽음 경계 이후에 공개", NEXT_ANSWER_AT);
		String readMarker = senderViews ? "direction_post" : "post_recipient";
		long markerId = senderViews ? postId : viewer.recipientId();
		jdbc.update("UPDATE " + readMarker + " SET answers_read_at = ? WHERE id = ?",
				Timestamp.from(FIRST_ANSWER_AT), markerId);
		assertVisibility("차단 전", viewer, 1, answerA, answerC);

		block(a, viewer);
		assertAll(
				() -> assertVisibility("차단 중", viewer, 0, answerC),
				() -> assertOriginalsUnchanged(readMarker, markerId, answerA, answerC));
		release(a, viewer);
		assertAll(
				() -> assertVisibility("해제 후", viewer, 1, answerA, answerC),
				() -> assertOriginalsUnchanged(readMarker, markerId, answerA, answerC));
	}

	@ParameterizedTest(name = "질문자 조회={0}")
	@ValueSource(booleans = {true, false})
	@DisplayName("INT-005: 차단을 해제해도 신고로 숨긴 답변은 다시 보이지 않는다")
	void releaseDoesNotRestoreReportedAnswer(boolean senderViews) {
		Viewer viewer = senderViews ? sender : b;
		var answerA = publish(a, "A의 답변", FIRST_ANSWER_AT);
		var answerC = publish(c, "C의 신고된 답변", FIRST_ANSWER_AT);
		jdbc.update("""
				INSERT INTO report (reporter_id, answer_id, reason_code, created_at)
				VALUES (?, ?, 'SPAM_OR_ADVERTISING', ?)
				""", viewer.userId(), answerC.id(), Timestamp.from(NEXT_ANSWER_AT));
		assertVisibility("차단 전", viewer, 1, answerA);

		block(a, viewer);
		assertVisibility("차단과 신고 동시 적용", viewer, 0);
		release(a, viewer);
		assertVisibility("해제 후에도 신고 숨김 유지", viewer, 1, answerA);
	}

	private void assertVisibility(String state, Viewer viewer, long unread, ExpectedAnswer... visible) {
		long userId = viewer.userId();
		assertAll(state,
				() -> assertThat(answers.canView(userId, postId, VIEWED_AT)).as("질문 열람 자격").isTrue(),
				() -> assertThat(answers.answers(userId, postId, null, 20, VIEWED_AT)).as("답변 ID와 본문")
						.extracting(AnswerCard::answerId, AnswerCard::bodyText)
						.containsExactlyInAnyOrderElementsOf(
								Arrays.stream(visible).map(v -> tuple(v.id(), v.body())).toList()),
				() -> {
					if (viewer.recipientId() == null) {
						assertSentCards(userId, visible.length, unread);
					} else {
						assertInboxCards(viewer, visible.length, unread);
					}
				});
	}

	private void assertSentCards(long userId, long total, long unread) {
		assertAll(
				() -> assertThat(sent.list(userId, SentPostFilter.ALL, null, 20, VIEWED_AT))
						.as("보낸 목록: 질문 ID, 전체, 미읽음")
						.extracting(SentPostCard::postId, SentPostCard::answerCount, SentPostCard::unreadAnswerCount)
						.containsExactly(tuple(postId, total, unread)),
				() -> assertThat(sent.detail(userId, postId).map(SentPostDetail::card))
						.as("보낸 상세: 질문 ID, 전체, 미읽음")
						.map(card -> tuple(card.postId(), card.answerCount(), card.unreadAnswerCount()))
						.contains(tuple(postId, total, unread)));
	}

	private void assertInboxCards(Viewer viewer, long total, long unread) {
		assertAll(
				() -> assertThat(inbox.list(viewer.userId(), InboxCategory.ALL, null, VIEWED_AT).cards())
						.as("수신 목록: 질문 ID, 전체, 미읽음")
						.extracting(InboxCard::postId, InboxCard::answerCount, InboxCard::unreadAnswerCount)
						.containsExactly(tuple(postId, total, unread)),
				() -> assertThat(inbox.detail(viewer.userId(), viewer.recipientId(), VIEWED_AT).map(InboxDetail::card))
						.as("수신 상세: 질문 ID, 전체, 미읽음")
						.map(card -> tuple(card.postId(), card.answerCount(), card.unreadAnswerCount()))
						.contains(tuple(postId, total, unread)));
	}

	private void assertOriginalsUnchanged(String readMarker, long markerId, ExpectedAnswer late, ExpectedAnswer early) {
		assertThat(jdbc.queryForObject("SELECT answers_read_at FROM " + readMarker + " WHERE id = ?",
				Timestamp.class, markerId)).isEqualTo(Timestamp.from(FIRST_ANSWER_AT));
		assertThat(jdbc.query("""
				SELECT id, body_text, published_at, status, deleted_at FROM answer WHERE id IN (?, ?)
				""", (rs, row) -> tuple(rs.getLong("id"), rs.getString("body_text"), rs.getTimestamp("published_at"),
				rs.getString("status"), rs.getTimestamp("deleted_at")), late.id(), early.id()))
				.containsExactlyInAnyOrder(
						tuple(late.id(), late.body(), Timestamp.from(NEXT_ANSWER_AT), "PUBLISHED", null),
						tuple(early.id(), early.body(), Timestamp.from(FIRST_ANSWER_AT), "PUBLISHED", null));
	}

	private long account(String nickname) {
		return jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', ?, 'ko-KR', 'Asia/Seoul', ?)
				RETURNING id
				""", Long.class, REGION, nickname);
	}

	private Viewer recipient(String nickname) {
		long userId = account(nickname);
		long recipientId = jdbc.queryForObject("""
				INSERT INTO post_recipient
					(post_id, recipient_id, status, distance_band, matched_bearing_deg, matched_region_code,
					 matched_at, inbound_bearing_deg, distance_m)
				VALUES (?, ?, 'AVAILABLE', 'NEAR', 45, ?, ?, 225, 5000)
				RETURNING id
				""", Long.class, postId, userId, REGION, Timestamp.from(MATCHED_AT));
		return new Viewer(userId, recipientId);
	}

	private ExpectedAnswer publish(Viewer author, String body, Instant publishedAt) {
		jdbc.update("""
				UPDATE post_recipient
				SET status = 'ANSWERED', discovered_at = matched_at, opened_at = matched_at, capacity_released_at = ?
				WHERE id = ?
				""", Timestamp.from(publishedAt), author.recipientId());
		long id = jdbc.queryForObject("""
				INSERT INTO answer
					(post_recipient_id, author_id, status, idempotency_key, body_text, coarse_region_code,
					 bearing_from_sender_deg, distance_band, distance_m, moderation_status, submitted_at, published_at)
				VALUES (?, ?, 'PUBLISHED', 'gh482-answer', ?, ?, 45, 'NEAR', 5000, 'PASSED', ?, ?)
				RETURNING id
				""", Long.class, author.recipientId(), author.userId(), body, REGION, Timestamp.from(publishedAt),
				Timestamp.from(publishedAt));
		return new ExpectedAnswer(id, body);
	}

	private void block(Viewer blocker, Viewer blocked) {
		jdbc.update("INSERT INTO user_block (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
				blocker.userId(), blocked.userId(), Timestamp.from(BLOCKED_AT));
	}

	private void release(Viewer blocker, Viewer blocked) {
		jdbc.update("UPDATE user_block SET released_at = ? WHERE blocker_id = ? AND blocked_id = ?",
				Timestamp.from(RELEASED_AT), blocker.userId(), blocked.userId());
	}

	private record Viewer(long userId, Long recipientId) {
	}

	private record ExpectedAnswer(long id, String body) {
	}
}
