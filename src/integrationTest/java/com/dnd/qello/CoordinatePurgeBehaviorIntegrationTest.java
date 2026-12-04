/**
 * Created at: 2026-12-03T18:17:56Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-005 through INT-007
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.direction.domain.ActiveUserPresence;
import com.dnd.qello.direction.domain.DirectionScheme;
import com.dnd.qello.direction.domain.DirectionSegment;
import com.dnd.qello.direction.error.DirectionErrorCode;
import com.dnd.qello.direction.error.DirectionException;
import com.dnd.qello.direction.matching.DirectionMatchingWorker;
import com.dnd.qello.direction.repository.ActiveUserPresenceRepository;
import com.dnd.qello.direction.repository.DirectionSchemeRepository;
import com.dnd.qello.direction.service.DirectionPostService;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.BatchCommand;
import com.dnd.qello.feed.repository.InboxQueryRepository;
import com.dnd.qello.feed.repository.PostAnswerQueryRepository;
import com.dnd.qello.feed.view.AnswerCard;
import com.dnd.qello.feed.view.InboxDetail;
import com.dnd.qello.filtering.service.FilterReleaseRegistryService;
import com.dnd.qello.notification.domain.OutboxRetryPolicy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class CoordinatePurgeBehaviorIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION = "TEST-COORDINATE-PURGE";
	private static final Instant NOW = Instant.parse("2026-12-01T09:00:00Z");
	private static final Instant EXPIRES_AT = NOW.plusSeconds(3_600);
	private static final String BODY = "purge body";

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private FilterReleaseRegistryService releaseRegistryService;
	@Autowired
	private ActiveUserPresenceRepository presenceRepository;
	@Autowired
	private DirectionSchemeRepository schemeRepository;
	@Autowired
	private DirectionPostService postService;
	@Autowired
	private DirectionMatchingWorker matchingWorker;
	@Autowired
	private CoordinatePurgeSweepWorker purgeWorker;
	@Autowired
	private InboxQueryRepository inboxQueryRepository;
	@Autowired
	private PostAnswerQueryRepository answerQueryRepository;

	@BeforeEach
	void reset() {
		jdbc.update("DELETE FROM notification_delivery");
		jdbc.update("DELETE FROM notification");
		jdbc.update("DELETE FROM answer");
		CoordinatePurgeSweepIntegrationTest.resetCoordinateTables(jdbc);
		jdbc.update("DELETE FROM recipient_receive_state");
		jdbc.update("DELETE FROM direction_segment WHERE scheme_id IN (SELECT id FROM direction_scheme WHERE code = ?)",
				REGION);
		jdbc.update("DELETE FROM direction_scheme WHERE code = ?", REGION);
		jdbc.update("DELETE FROM location_consent_history WHERE user_id IN "
				+ "(SELECT id FROM user_account WHERE coarse_region_code = ?)", REGION);
		jdbc.update("DELETE FROM user_account WHERE coarse_region_code = ?", REGION);
		jdbc.update("DELETE FROM region_code WHERE code = ?", REGION);
		jdbc.update("INSERT INTO region_code (code, parent_code, display_name, level) "
				+ "VALUES ('KR', NULL, 'Korea', 'COUNTRY') ON CONFLICT (code, level) DO NOTHING");
		jdbc.update("INSERT INTO region_code (code, parent_code, display_name, level) "
				+ "VALUES (?, 'KR', 'Coordinate Purge', 'REGION')", REGION);
		// 본문 있는 질문글 제출은 승격된 release가 있어야 moderation job 접수를 통과한다(#137).
		AnswerModerationReleaseTestFixture.promotedRelease(releaseRegistryService, 1L);
	}

	@Test
	@DisplayName("INT-005: 원점을 파기한 뒤에도 같은 멱등키 재요청은 기존 글을 재생하고 새 글·이벤트를 만들지 않는다")
	void replaysIdempotentRequestAfterOriginPurge() {
		Fixture fixture = fixture(1);
		long postId = send(fixture, "purge-replay");
		int outboxBefore = outboxCount();

		purge();
		assertThat(originCiphertextIsNull(postId)).isTrue();

		DirectionPostService.SendResult stored = replay(fixture, "purge-replay", BODY);
		jdbc.update("UPDATE direction_post SET request_fingerprint = NULL WHERE id = ?", postId);
		DirectionPostService.SendResult legacy = replay(fixture, "purge-replay", BODY);

		for (DirectionPostService.SendResult result : List.of(stored, legacy)) {
			assertThat(result.post().getId()).isEqualTo(postId);
			assertThat(result.audience().getOriginLatitude()).isNull();
			assertThat(result.audience().getMaxDistanceMeters()).isEqualTo(50_000);
		}
		assertThat(jdbc.queryForObject("SELECT request_fingerprint IS NOT NULL FROM direction_post WHERE id = ?",
				Boolean.class, postId)).isTrue();
		assertThatThrownBy(() -> replay(fixture, "purge-replay", "different body"))
				.isInstanceOf(DirectionException.class)
				.extracting("errorCode").isEqualTo(DirectionErrorCode.IDEMPOTENCY_KEY_REUSED);
		assertThat(jdbc.queryForObject("SELECT count(*) FROM direction_post", Integer.class)).isEqualTo(1);
		assertThat(outboxCount()).isEqualTo(outboxBefore);
	}

	@Test
	@DisplayName("INT-006: 원점 파기 전후로 수신함 상세와 답변 목록의 거리 표시가 같다")
	void distanceDisplayIsUnchangedAfterOriginPurge() {
		Fixture fixture = fixture(2);
		long postId = send(fixture, "purge-distance");
		jdbc.update("UPDATE direction_post SET moderation_status = 'PASSED' WHERE id = ?", postId);
		assertThat(matchingWorker.processBatch(matchingCommand(NOW)).outcomes())
				.containsExactly(DirectionMatchingWorker.Outcome.PROCESSED);
		List<Long> recipientRows = jdbc.queryForList(
				"SELECT id FROM post_recipient WHERE post_id = ? ORDER BY distance_m", Long.class, postId);
		assertThat(recipientRows).hasSize(2);
		publishAnswer(recipientRows.get(1), fixture.candidateIds().get(1));
		Instant queryAt = NOW.plusSeconds(10);
		List<InboxDetail> inboxBefore = inboxDetails(fixture, recipientRows, queryAt);
		List<AnswerCard> answersBefore = answerQueryRepository.findAnswers(fixture.senderId(), postId, null, 20,
				queryAt);

		purge();

		assertThat(originCiphertextIsNull(postId)).isTrue();
		assertThat(inboxBefore.get(0).card().distanceBand()).isNotNull();
		assertThat(inboxBefore.get(0).card().distanceM()).isNull();
		assertThat(inboxBefore.get(1).card().distanceBand()).isNull();
		assertThat(inboxBefore.get(1).card().distanceM()).isNotNull();
		assertThat(answersBefore).hasSize(1);
		assertThat(inboxDetails(fixture, recipientRows, queryAt)).isEqualTo(inboxBefore);
		assertThat(answerQueryRepository.findAnswers(fixture.senderId(), postId, null, 20, queryAt))
				.isEqualTo(answersBefore);
	}

	@Test
	@DisplayName("INT-007: 원점이 파기된 만료 글의 매칭 이벤트는 원점을 읽기 전에 만료로 닫힌다")
	void expiredPostEventClosesBeforeReadingPurgedOrigin() {
		Fixture fixture = fixture(1);
		long postId = send(fixture, "purge-expired-matching");
		jdbc.update("UPDATE direction_post SET moderation_status = 'PASSED' WHERE id = ?", postId);

		purge();

		DirectionMatchingWorker.BatchResult result = matchingWorker
				.processBatch(matchingCommand(EXPIRES_AT.plusSeconds(1)));
		assertThat(result.outcomes()).containsExactly(DirectionMatchingWorker.Outcome.PROCESSED);
		assertThat(jdbc.queryForObject("SELECT status FROM direction_post WHERE id = ?", String.class, postId))
				.isEqualTo("EXPIRED");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM post_recipient WHERE post_id = ?", Integer.class,
				postId)).isZero();
		assertThat(jdbc.queryForObject(
				"SELECT status FROM outbox_event WHERE aggregate_type = 'DIRECTION_POST' AND aggregate_id = ?",
				String.class, postId)).isNotEqualTo("DEAD");
	}

	private void purge() {
		purgeWorker.processBatch(new BatchCommand(500, 20, EXPIRES_AT));
	}

	private boolean originCiphertextIsNull(long postId) {
		return jdbc.queryForObject("SELECT origin_position_ciphertext IS NULL FROM post_audience WHERE post_id = ?",
				Boolean.class, postId);
	}

	private int outboxCount() {
		return jdbc.queryForObject("SELECT count(*) FROM outbox_event", Integer.class);
	}

	private DirectionPostService.SendResult replay(Fixture fixture, String key, String body) {
		return postService.replayIfExists(fixture.senderId(), key, fixture.questionId(), fixture.schemeId(), "S0",
				body, List.of()).orElseThrow();
	}

	private List<InboxDetail> inboxDetails(Fixture fixture, List<Long> recipientRows, Instant at) {
		return IntStream.range(0, recipientRows.size())
				.mapToObj(index -> inboxQueryRepository
						.findDetail(fixture.candidateIds().get(index), recipientRows.get(index), at).orElseThrow())
				.toList();
	}

	private void publishAnswer(long postRecipientId, long authorId) {
		jdbc.update("""
				INSERT INTO answer
					(post_recipient_id, author_id, status, idempotency_key, body_text, coarse_region_code,
					 bearing_from_sender_deg, distance_band, distance_m, moderation_status, submitted_at,
					 published_at, edit_count)
				SELECT id, ?, 'PUBLISHED', 'purge-answer', '답변', ?, matched_bearing_deg, distance_band, distance_m,
				       'PASSED', ?, ?, 0
				FROM post_recipient WHERE id = ?
				""", authorId, REGION, Timestamp.from(NOW), Timestamp.from(NOW), postRecipientId);
	}

	private long send(Fixture fixture, String key) {
		return postService.send(new DirectionPostService.SendCommand(fixture.senderId(), fixture.questionId(),
				fixture.schemeId(), "S0", 0, 50_000, REGION, key, BODY, NOW.minusSeconds(60), EXPIRES_AT))
				.post().getId();
	}

	private DirectionMatchingWorker.BatchCommand matchingCommand(Instant at) {
		return new DirectionMatchingWorker.BatchCommand(10, "coordinate-purge", at, at.plusSeconds(60),
				new OutboxRetryPolicy(3, attempt -> Duration.ofSeconds(1)));
	}

	// 후보 0은 약 111m 북쪽(근거리 표시), 후보 1은 약 22km 북쪽(정확 거리 표시)이다.
	private Fixture fixture(int candidateCount) {
		long sender = account("purge-sender");
		long question = jdbc.queryForObject(
				"""
						INSERT INTO approved_question
							(source_type, status, question_text, answer_format, active_from, active_until, approved_at, approved_by)
						VALUES ('OPERATOR', 'ACTIVE', 'purge question', 'TEXT', ?, ?, ?, ?) RETURNING id
						""",
				Long.class, Timestamp.from(NOW.minusSeconds(120)), Timestamp.from(NOW.plusSeconds(7_200)),
				Timestamp.from(NOW.minusSeconds(120)), sender);
		DirectionScheme scheme = schemeRepository.save(DirectionScheme.createEqual(REGION, 1, 8, BigDecimal.ZERO));
		IntStream.range(0, 8).forEach(index -> schemeRepository.saveSegment(DirectionSegment.create(scheme.getId(),
				"S" + index, "purge-segment-" + index, BigDecimal.valueOf(index * 45L + 22.5), BigDecimal.valueOf(45),
				index)));
		presence(sender, "37.5000", NOW.minusSeconds(120));
		List<String> latitudes = List.of("37.5010", "37.7000");
		List<Long> candidates = IntStream.range(0, candidateCount).mapToObj(index -> {
			long candidate = account("purge-candidate-" + index);
			presence(candidate, latitudes.get(index), NOW.minusSeconds(10));
			return candidate;
		}).toList();
		return new Fixture(sender, question, scheme.getId(), candidates);
	}

	private void presence(long user, String latitude, Instant locationAt) {
		presenceRepository.save(ActiveUserPresence.create(user, new BigDecimal(latitude), new BigDecimal("127.0000"),
				null, REGION, BigDecimal.ONE, true, locationAt, EXPIRES_AT));
	}

	private long account(String nickname) {
		return jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', ?, 'ko-KR', 'Asia/Seoul', ?) RETURNING id
				""", Long.class, REGION, nickname);
	}

	private record Fixture(long senderId, long questionId, long schemeId, List<Long> candidateIds) {
	}
}
