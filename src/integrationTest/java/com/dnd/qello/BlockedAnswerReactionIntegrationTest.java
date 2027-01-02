/**
 * Created at: 2027-01-02T19:17:01+09:00
 * Source scenario: TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION-INT-001 through INT-007
 */
package com.dnd.qello;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dnd.qello.answer.error.AnswerErrorCode;
import com.dnd.qello.answer.error.AnswerException;
import com.dnd.qello.answer.service.AnswerReactionService;
import com.dnd.qello.feed.service.PostAnswerQueryService;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.is;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(BlockedAnswerReactionIntegrationTest.TestClock.class)
class BlockedAnswerReactionIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REACTION = "/api/v1/direction/answers/{answerId}/reaction";
	private static final String ANSWERS = "/api/v1/direction/posts/{postId}/answers";
	private static final Instant NOW = Instant.parse("2026-12-01T00:05:00Z");
	private static final Timestamp MATCHED_AT = Timestamp.from(NOW.minusSeconds(300));
	private static final Timestamp PUBLISHED_AT = Timestamp.from(NOW.minusSeconds(240));
	private static final Timestamp BLOCKED_AT = Timestamp.from(NOW.minusSeconds(120));
	private static final Timestamp RELEASED_AT = Timestamp.from(NOW.minusSeconds(60));

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private MockMvc mvc;
	@Autowired
	private ObjectMapper json;
	@Autowired
	private Feed170MutableClock clock;
	@Autowired
	private PostAnswerQueryService answers;
	@Autowired
	private AnswerReactionService reactions;

	private final List<Long> accounts = new ArrayList<>();
	private long questionId;
	private long postId;
	private long answerId;
	private long sender;
	private long author;
	private long recipient;
	private long thirdParty;
	private long outsider;

	@BeforeEach
	void createCommittedFixtures() {
		clock.setInstant(NOW);
		String key = "gh500-" + UUID.randomUUID().toString().substring(0, 12);
		sender = account(key + "-q");
		author = account(key + "-a");
		recipient = account(key + "-b");
		thirdParty = account(key + "-c");
		outsider = account(key + "-x");
		questionId = jdbc.queryForObject("""
				INSERT INTO approved_question
					(source_type, status, question_text, answer_format, active_from, approved_at, approved_by)
				VALUES ('OPERATOR', 'ACTIVE', '공감 자격 테스트 질문', 'TEXT', ?, ?, ?)
				RETURNING id
				""", Long.class, MATCHED_AT, MATCHED_AT, sender);
		postId = jdbc.queryForObject("""
				INSERT INTO direction_post
					(sender_id, approved_question_id, status, idempotency_key, body_text,
					 coarse_region_code, moderation_status, submitted_at, published_at, expires_at)
				VALUES (?, ?, 'ACTIVE', ?, '질문 본문', 'KR', 'PASSED', ?, ?, ?)
				RETURNING id
				""", Long.class, sender, questionId, key, MATCHED_AT, MATCHED_AT,
				Timestamp.from(NOW.plusSeconds(3600)));
		long authorDelivery = deliver(author);
		deliver(recipient);
		deliver(thirdParty);
		jdbc.update("""
				UPDATE post_recipient
				SET status = 'ANSWERED', discovered_at = matched_at, opened_at = matched_at, capacity_released_at = ?
				WHERE id = ?
				""", PUBLISHED_AT, authorDelivery);
		answerId = jdbc.queryForObject("""
				INSERT INTO answer
					(post_recipient_id, author_id, status, idempotency_key, body_text, coarse_region_code,
					 bearing_from_sender_deg, distance_band, distance_m, moderation_status, submitted_at, published_at)
				VALUES (?, ?, 'PUBLISHED', ?, '공개 답변', 'KR', 45, 'NEAR', 5000, 'PASSED', ?, ?)
				RETURNING id
				""", Long.class, authorDelivery, author, key, PUBLISHED_AT, PUBLISHED_AT);
	}

	@AfterEach
	void deleteCommittedFixtures() {
		jdbc.update("DELETE FROM outbox_event WHERE aggregate_type = 'ANSWER' AND aggregate_id = ?", answerId);
		jdbc.update("DELETE FROM answer_reaction WHERE answer_id = ?", answerId);
		jdbc.update("DELETE FROM report WHERE answer_id = ?", answerId);
		jdbc.update("DELETE FROM user_block WHERE blocker_id = ? OR blocked_id = ?", author, author);
		jdbc.update("DELETE FROM answer WHERE id = ?", answerId);
		jdbc.update("DELETE FROM post_recipient WHERE post_id = ?", postId);
		jdbc.update("DELETE FROM direction_post WHERE id = ?", postId);
		jdbc.update("DELETE FROM approved_question WHERE id = ?", questionId);
		for (long id : accounts) {
			jdbc.update("DELETE FROM user_account WHERE id = ?", id);
		}
	}

	@ParameterizedTest(name = "질문자={0}, 작성자가 차단={1}")
	@CsvSource({"true, true", "true, false", "false, true", "false, false"})
	@DisplayName("INT-001/002/006: 양방향 차단은 질문자와 다른 수신자의 공감을 거절하고 차단을 드러내지 않는다")
	void rejectsPutInBothBlockDirections(boolean senderViews, boolean authorBlocks) throws Exception {
		long viewer = senderViews ? sender : recipient;
		block(authorBlocks ? author : viewer, authorBlocks ? viewer : author);
		assertAnswerHidden(viewer);

		var outsiderResponse = request(put(REACTION, answerId), outsider);
		var blockedResponse = request(put(REACTION, answerId), viewer);
		assertAll(
				() -> assertGenericRejection(outsiderResponse),
				() -> assertGenericRejection(blockedResponse),
				() -> assertThat(errorBody(blockedResponse)).isEqualTo(errorBody(outsiderResponse)),
				() -> assertStored(viewer, 0, 0),
				() -> assertStored(outsider, 0, 0));
	}

	@Test
	@DisplayName("INT-002: 내부 toggle도 차단된 수신자의 공감과 이벤트를 저장하지 않는다")
	void rejectsToggleForBlockedRecipient() {
		block(author, recipient);

		assertAll(
				() -> assertThatThrownBy(() -> reactions.toggle(answerId, recipient, NOW))
						.isInstanceOfSatisfying(AnswerException.class,
								e -> assertThat(e.getErrorCode()).isEqualTo(AnswerErrorCode.INELIGIBLE_REACTOR)),
				() -> assertStored(recipient, 0, 0));
	}

	@ParameterizedTest(name = "질문자={0}")
	@ValueSource(booleans = {true, false})
	@DisplayName("INT-003: 마지막 활성 차단을 해제해야 답변을 다시 보고 한 번만 공감할 수 있다")
	void restoresReactionOnlyAfterBothBlocksAreReleased(boolean senderViews) throws Exception {
		long viewer = senderViews ? sender : recipient;
		block(author, viewer);
		block(viewer, author);
		assertRejectedPut(viewer);
		release(viewer, author);
		assertRejectedPut(viewer);

		release(author, viewer);
		assertAnswerVisible(viewer, false, 0);
		assertReaction(request(put(REACTION, answerId), viewer), true, 1);
		assertStored(viewer, 1, 1);
		assertReaction(request(put(REACTION, answerId), viewer), true, 1);
		assertStored(viewer, 1, 1);
	}

	@Test
	@DisplayName("INT-004: 차단 후 PUT은 기존 공감과 시각을 보존하고 DELETE만 멱등하게 취소한다")
	void preservesExistingReactionUntilDelete() throws Exception {
		Timestamp original = createReactionThenBlock();
		assertAnswerHidden(recipient);
		assertAnswerVisible(thirdParty, false, 1);

		var retry = request(put(REACTION, answerId), recipient);
		assertAll(
				() -> assertGenericRejection(retry),
				() -> assertStored(recipient, 1, 1),
				() -> assertThat(reactionTime(recipient)).isEqualTo(original),
				() -> assertAnswerVisible(thirdParty, false, 1));

		assertReaction(request(delete(REACTION, answerId), recipient), false, 0);
		assertStored(recipient, 0, 1);
		assertReaction(request(delete(REACTION, answerId), recipient), false, 0);
		assertStored(recipient, 0, 1);
	}

	@Test
	@DisplayName("INT-005: 차단과 다른 수신자의 공감 취소는 제3자의 공감에 영향을 주지 않는다")
	void preservesThirdPartyReaction() throws Exception {
		createReactionThenBlock();

		assertReaction(request(put(REACTION, answerId), thirdParty), true, 2);
		assertStored(recipient, 1, 1);
		assertStored(thirdParty, 1, 1);
		assertReaction(request(delete(REACTION, answerId), recipient), false, 1);
		assertStored(recipient, 0, 1);
		assertStored(thirdParty, 1, 1);
	}

	@Test
	@DisplayName("INT-006: 없는 답변은 자격 거절과 달리 기존 400을 반환한다")
	void preservesMissingAnswerError() throws Exception {
		request(put(REACTION, Long.MAX_VALUE), recipient).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorDetail.code").value("ANS-VAL-001"))
				.andExpect(jsonPath("$.errorDetail.field").value("answerId"));
	}

	@ParameterizedTest(name = "{0}")
	@CsvSource({"DELETED, PASSED", "HIDDEN, PASSED", "SAFETY_CHECKING, REVIEW_HELD", "REJECTED, REJECTED"})
	@DisplayName("INT-007: 삭제·숨김·심사 중·반려 답변은 목록에도 없고 공감할 수 없다")
	void rejectsUnlistedAnswerStates(String answerStatus, String moderationStatus) throws Exception {
		jdbc.update("UPDATE answer SET status = ?, moderation_status = ?, deleted_at = ? WHERE id = ?",
				answerStatus, moderationStatus, "DELETED".equals(answerStatus) ? BLOCKED_AT : null, answerId);
		assertAnswerHidden(recipient);
		assertRejectedPut(recipient);
	}

	@Test
	@DisplayName("INT-007: 본인이 신고한 답변은 공감할 수 없고 타인 신고는 공감 자격에 영향이 없다")
	void suppressesOnlyReportersReaction() throws Exception {
		jdbc.update("""
				INSERT INTO report (reporter_id, answer_id, reason_code, created_at)
				VALUES (?, ?, 'SPAM_OR_ADVERTISING', ?)
				""", recipient, answerId, BLOCKED_AT);
		assertAnswerHidden(recipient);
		assertAnswerVisible(thirdParty, false, 0);

		assertReaction(request(put(REACTION, answerId), thirdParty), true, 1);
		assertStored(thirdParty, 1, 1);
		assertRejectedPut(recipient);
	}

	private Timestamp createReactionThenBlock() throws Exception {
		clock.setInstant(BLOCKED_AT.toInstant().minusSeconds(1));
		assertReaction(request(put(REACTION, answerId), recipient), true, 1);
		Timestamp original = reactionTime(recipient);
		block(author, recipient);
		clock.setInstant(NOW);
		return original;
	}

	private long account(String nickname) {
		long id = jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', 'KR', 'ko-KR', 'Asia/Seoul', ?)
				RETURNING id
				""", Long.class, nickname);
		accounts.add(id);
		return id;
	}

	private long deliver(long viewer) {
		return jdbc.queryForObject("""
				INSERT INTO post_recipient
					(post_id, recipient_id, status, distance_band, matched_bearing_deg, matched_region_code,
					 matched_at, inbound_bearing_deg, distance_m)
				VALUES (?, ?, 'AVAILABLE', 'NEAR', 45, 'KR', ?, 225, 5000)
				RETURNING id
				""", Long.class, postId, viewer, MATCHED_AT);
	}

	private void block(long blocker, long blocked) {
		jdbc.update("INSERT INTO user_block (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)",
				blocker, blocked, BLOCKED_AT);
	}

	private void release(long blocker, long blocked) {
		jdbc.update("UPDATE user_block SET released_at = ? WHERE blocker_id = ? AND blocked_id = ?",
				RELEASED_AT, blocker, blocked);
	}

	private ResultActions request(MockHttpServletRequestBuilder request, long viewer) throws Exception {
		return mvc.perform(request.with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(Long.toString(viewer)))));
	}

	private void assertAnswerHidden(long viewer) throws Exception {
		assertThat(answers.canView(viewer, postId, NOW)).as("질문 열람 자격").isTrue();
		request(get(ANSWERS, postId), viewer).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.answers").isEmpty());
	}

	private void assertAnswerVisible(long viewer, boolean reacted, int count) throws Exception {
		request(get(ANSWERS, postId), viewer).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.answers.length()").value(1))
				.andExpect(jsonPath("$.data.answers[0].answerId").value(is(answerId), Long.class))
				.andExpect(jsonPath("$.data.answers[0].reactedByMe").value(reacted))
				.andExpect(jsonPath("$.data.answers[0].reactionCount").value(count));
	}

	private void assertRejectedPut(long viewer) throws Exception {
		var response = request(put(REACTION, answerId), viewer);
		assertAll(() -> assertGenericRejection(response), () -> assertStored(viewer, 0, 0));
	}

	private static void assertGenericRejection(ResultActions response) throws Exception {
		response.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("ANS-DOM-004"))
				.andExpect(jsonPath("$.errorDetail.field").value("reactorId"))
				.andExpect(jsonPath("$.message").value("그 질문글을 볼 수 있는 사람만 답변에 공감할 수 있습니다."))
				.andExpect(jsonPath("$.errorDetail.reason")
						.value("그 질문글을 볼 수 있는 질문글 작성자 또는 수신 자격자만 답변에 공감할 수 있습니다"));
	}

	private ObjectNode errorBody(ResultActions response) throws Exception {
		ObjectNode body = (ObjectNode) json.readTree(response.andReturn().getResponse().getContentAsByteArray());
		body.remove("timestamp");
		return body;
	}

	private static void assertReaction(ResultActions response, boolean reacted, int count) throws Exception {
		response.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.reacted").value(reacted))
				.andExpect(jsonPath("$.data.reactionCount").value(count));
	}

	private void assertStored(long viewer, long reactionCount, long eventCount) {
		long storedReactions = jdbc.queryForObject("""
				SELECT count(*) FROM answer_reaction WHERE answer_id = ? AND reactor_id = ?
				""", Long.class, answerId, viewer);
		long storedEvents = jdbc.queryForObject("""
				SELECT count(*) FROM outbox_event
				WHERE aggregate_type = 'ANSWER' AND aggregate_id = ? AND event_type = 'ANSWER_REACTED'
				  AND payload ->> 'reactorId' = ?
				""", Long.class, answerId, Long.toString(viewer));
		assertAll(
				() -> assertThat(storedReactions).as("저장된 공감 수").isEqualTo(reactionCount),
				() -> assertThat(storedEvents).as("저장된 ANSWER_REACTED 수").isEqualTo(eventCount));
	}

	private Timestamp reactionTime(long viewer) {
		return jdbc.queryForObject("""
				SELECT created_at FROM answer_reaction WHERE answer_id = ? AND reactor_id = ?
				""", Timestamp.class, answerId, viewer);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestClock {

		@Bean
		@Primary
		Feed170MutableClock blockedAnswerReactionClock() {
			return new Feed170MutableClock(NOW, ZoneOffset.UTC);
		}
	}
}
