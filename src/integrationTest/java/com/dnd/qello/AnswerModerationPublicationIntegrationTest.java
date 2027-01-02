/**
 * Created at: 2026-08-17T19:00:00+09:00
 * Source scenario: TEST-PLAN-GH-125-ANSWER-SUBMISSION-PUBLICATION-API-INT-010 through INT-014,
 * INT-017, INT-018, INT-021
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-005 (added 2027-01-02T21:48:05+09:00)
 */
package com.dnd.qello;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.domain.AnswerStatus;
import com.dnd.qello.answer.service.AnswerSubmissionApplicationService;
import com.dnd.qello.filtering.domain.FilterTargetType;
import com.dnd.qello.filtering.domain.FilterVerdict;
import com.dnd.qello.filtering.domain.ManualReviewBand;
import com.dnd.qello.filtering.domain.ManualReviewCase;
import com.dnd.qello.filtering.domain.ManualReviewPriorityDecision;
import com.dnd.qello.filtering.domain.ManualReviewPriorityReasonCode;
import com.dnd.qello.filtering.domain.OperatorReason;
import com.dnd.qello.filtering.moderation.AnswerModerationEventPayloadsTestSupport;
import com.dnd.qello.filtering.moderation.AnswerModerationVerdictWorker;
import com.dnd.qello.filtering.moderation.ManualReviewDecisionService;
import com.dnd.qello.filtering.repository.FilterJobRepository;
import com.dnd.qello.filtering.repository.ManualReviewCaseRepository;
import com.dnd.qello.filtering.service.FilterReleaseRegistryService;
import com.dnd.qello.notification.domain.OutboxAggregateType;
import com.dnd.qello.notification.domain.OutboxEvent;
import com.dnd.qello.notification.domain.OutboxEventType;
import com.dnd.qello.notification.domain.OutboxRetryDecision;
import com.dnd.qello.notification.domain.OutboxRetryPolicy;
import com.dnd.qello.notification.fanout.NotificationFanOutWorker;
import com.dnd.qello.notification.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
@Import({AnswerPublication125TestClockConfiguration.class, AnswerPublication125FaultInjectionConfiguration.class,
		AnswerReviewDatabaseConfiguration.class})
class AnswerModerationPublicationIntegrationTest {

	private static final Instant NOW = Instant.parse("2026-08-17T07:00:00.123456Z");

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private AnswerSubmissionApplicationService submissionApplicationService;
	@Autowired
	private AnswerModerationVerdictWorker verdictWorker;
	@Autowired
	private NotificationFanOutWorker fanOut;
	@Autowired
	private FilterJobRepository jobs;
	@Autowired
	private ManualReviewCaseRepository reviews;
	@Autowired
	private ManualReviewDecisionService decisions;
	@Autowired
	private OutboxEventRepository outboxEventRepository;
	@Autowired
	private FilterReleaseRegistryService releaseRegistryService;
	@Autowired
	private ObjectMapper objectMapper;
	@Autowired
	private AnswerPublication125MutableClock clock;

	private Answer125IntegrationFixtures fixtures;
	private long senderId;
	private long recipientId;

	@BeforeEach
	void resetFixtures() {
		clock.setInstant(NOW);
		FaultInjectingOutboxEventRepository.reset();
		fixtures = new Answer125IntegrationFixtures(jdbc, NOW);
		jdbc.update("DELETE FROM notification WHERE notification_type = 'ANSWER_REJECTED'");
		fixtures.reset();
		senderId = fixtures.account("publication125-sender");
		recipientId = fixtures.account("publication125-recipient");
		promotedRelease();
	}

	@Test
	@DisplayName("INT-010 / INT-011: ALLOW verdict를 worker가 처리하면 Answer PUBLISHED, recipient ANSWERED, 슬롯 0, published Outbox 1건이 한 transaction으로 commit된다")
	void allowVerdictPublishesAnswerAndReleasesSlotAtomically() {
		long postId = fixtures.post(senderId, "int010", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int010-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 1L);

		AnswerModerationVerdictWorker.BatchResult result = verdictWorker.processBatch(workerCommand("worker-1", 1));

		assertThat(result.outcomes()).containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("PUBLISHED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("ANSWERED");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(0);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED' AND aggregate_id = ?",
				Integer.class, submitted.getId())).isEqualTo(1);
		assertThat(rejectedAnswers()).isEmpty();
	}

	@Test
	@DisplayName("INT-012: ANSWER_PUBLISHED outbox 저장이 강제로 실패하면 answer/recipient/count가 전부 원상태로 rollback된다")
	void rollsBackPublishTransactionWhenPublishedOutboxSaveFails() {
		long postId = fixtures.post(senderId, "int012", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int012-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 2L);
		FaultInjectingOutboxEventRepository.failNextSaveOfType(OutboxEventType.ANSWER_PUBLISHED);

		// publish()는 그 자체로 @Transactional이라 자신의 answer/recipient/slot/outbox 변경을
		// 하나의 물리 transaction으로 소유한다. ANSWER_PUBLISHED outbox 저장 실패로 이 transaction이
		// rollback되면 publish()가 던진 예외가 completeClaimOrThrow 호출 전에 processVerdictReady를
		// 벗어나 completeClaimOrThrow는 아예 실행되지 않는다. processClaimed가 이벤트별로 예외를
		// 격리하므로(GitHub #125에서 수정) processBatch 자체는 예외 없이 반환하며 이 이벤트의
		// outcome만 FAILED로 남는다.
		AnswerModerationVerdictWorker.BatchResult result = verdictWorker.processBatch(workerCommand("worker-1", 2));
		assertThat(result.outcomes()).containsExactly(AnswerModerationVerdictWorker.Outcome.FAILED);

		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("SUBMITTED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("AVAILABLE");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(1);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Integer.class)).isEqualTo(0);
	}

	@Test
	@DisplayName("INT-013: 두 worker가 같은 VERDICT_READY를 동시에 claim해도 한 worker만 처리하고 슬롯·Outbox는 1회만 변경된다")
	void concurrentWorkersClaimVerdictOnlyOnce() throws Exception {
		long postId = fixtures.post(senderId, "int013", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int013-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 3L);

		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			Future<AnswerModerationVerdictWorker.BatchResult> firstFuture = executor.submit(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				return verdictWorker.processBatch(workerCommand("worker-a", 1));
			});
			Future<AnswerModerationVerdictWorker.BatchResult> secondFuture = executor.submit(() -> {
				ready.countDown();
				start.await(5, TimeUnit.SECONDS);
				return verdictWorker.processBatch(workerCommand("worker-b", 1));
			});
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			AnswerModerationVerdictWorker.BatchResult first = firstFuture.get(15, TimeUnit.SECONDS);
			AnswerModerationVerdictWorker.BatchResult second = secondFuture.get(15, TimeUnit.SECONDS);

			int totalClaimed = first.claimed() + second.claimed();
			assertThat(totalClaimed).isEqualTo(1);
		} finally {
			executor.shutdownNow();
			assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
		}

		assertThat(fixtures.status(postRecipientId)).isEqualTo("ANSWERED");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(0);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Integer.class)).isEqualTo(1);
	}

	@Test
	@DisplayName("INT-014: 이미 PUBLISHED된 결과에 같은 이벤트를 재처리해도 PUBLISHED/outbox/slot count가 변하지 않는다")
	void replayingProcessedEventDoesNotDuplicateEffects() {
		long postId = fixtures.post(senderId, "int014", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int014-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 4L);
		verdictWorker.processBatch(workerCommand("worker-1", 1));
		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("PUBLISHED");

		// 같은 판정을 새 이벤트 id로 재전달(late-retry/재처리를 흉내)한다 — worker는 자체 중복
		// 방지 로직이 없고 AnswerNotificationService.publish()의 멱등성에 위임한다.
		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 5L);
		AnswerModerationVerdictWorker.BatchResult replay = verdictWorker.processBatch(workerCommand("worker-1", 1));

		assertThat(replay.outcomes()).containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("PUBLISHED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("ANSWERED");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(0);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Integer.class)).isEqualTo(1);
	}

	@Test
	@DisplayName("INT-017: BLOCK verdict는 answer를 REJECTED로 만들고 recipient/count/ANSWER_PUBLISHED는 건드리지 않으며 새 키 재제출이 가능하다")
	void blockVerdictRejectsAnswerWithoutTouchingSlot() {
		long postId = fixtures.post(senderId, "int017", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int017-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.BLOCK, 6L);

		verdictWorker.processBatch(workerCommand("worker-1", 1));

		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("REJECTED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("AVAILABLE");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(1);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Integer.class)).isEqualTo(0);

		Answer resubmitted = submissionApplicationService.submit(
				recipientId, "int017-key-2", postRecipientId, "다른 본문", List.of());
		assertThat(resubmitted.getId()).isNotEqualTo(submitted.getId());
		assertThat(rejectedAnswers()).containsExactly(submitted.getId());
	}

	@Test
	@DisplayName("INT-005: 같은 질문의 자동·운영자 BLOCK을 재전달해도 답변별 거절 이벤트만 하나씩 남고 슬롯은 유지된다")
	void automaticAndOperatorBlocksRemainDistinctAcrossRetries() {
		long postId = fixtures.post(senderId, "int005", NOW.plusSeconds(3600), "ACTIVE", null);
		long slot = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		long first = submissionApplicationService.submit(recipientId, "auto", slot, "첫 답변", List.of()).getId();
		applyBlock(first, 1);
		applyBlock(first, 2);

		long second = submissionApplicationService.submit(recipientId, "manual", slot, "새 답변", List.of()).getId();
		var job = jobs.save(jobs.findById(fixtures.filterJobIdFor(second)).orElseThrow()
				.exhaustRetries(NOW).openManualReview(NOW));
		var priority = new ManualReviewPriorityDecision(ManualReviewBand.STANDARD,
				ManualReviewPriorityReasonCode.DEFAULT);
		var review = reviews.save(ManualReviewCase.open(job.target(), job.filterReleaseId(), job.id(),
				priority, 0, "v1", NOW));
		decisions.decide(review.id(), FilterVerdict.BLOCK, fixtures.account("reviewer487"),
				new OperatorReason("TEST", "테스트 근거"));
		assertThat(verdictWorker.processBatch(workerCommand("operator", 1)).outcomes())
				.containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
		assertThat(fixtures.answerStatus(second)).isEqualTo("REJECTED");
		assertThat(rejectedAnswers()).containsExactlyInAnyOrder(first, second);
		applyBlock(second, 3);

		assertThat(rejectedAnswers()).containsExactlyInAnyOrder(first, second);
		assertThat(fixtures.status(slot)).isEqualTo("AVAILABLE");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(1);

		var batch = fanOut.processBatch(new NotificationFanOutWorker.BatchCommand(10, "fanout487", NOW.plusSeconds(31),
				NOW.plusSeconds(91), new OutboxRetryPolicy(3, attempt -> Duration.ofSeconds(1))));
		assertThat(batch.outcomes()).containsExactly(NotificationFanOutWorker.Outcome.PROCESSED,
				NotificationFanOutWorker.Outcome.PROCESSED);
		assertThat(jdbc.queryForList("""
				SELECT e.aggregate_id FROM notification n JOIN outbox_event e ON e.id = n.outbox_event_id
				WHERE n.notification_type = 'ANSWER_REJECTED' AND n.recipient_id = ? AND n.direction_post_id = ?
				""", Long.class, recipientId, postId)).containsExactlyInAnyOrder(first, second);
	}

	@Test
	@DisplayName("INT-005: 이벤트가 없는 과거 거절에 BLOCK을 재전달해도 소급 발행하지 않는다")
	void historicalRejectionIsNotBackfilled() {
		long postId = fixtures.post(senderId, "historical", NOW.plusSeconds(3600), "ACTIVE", null);
		long slot = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		long id = submissionApplicationService.submit(recipientId, "old", slot, "이전 답변", List.of()).getId();
		assertThat(
				jdbc.update("UPDATE answer SET status = 'REJECTED', moderation_status = 'REJECTED' WHERE id = ?", id))
				.isOne();

		applyBlock(id, 1);

		assertThat(rejectedAnswers()).isEmpty();
		assertThat(fixtures.status(slot)).isEqualTo("AVAILABLE");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(1);
	}

	private void applyBlock(long answerId, long suffix) {
		seedVerdictReady(fixtures.filterJobIdFor(answerId), answerId, FilterVerdict.BLOCK, suffix);
		assertThat(verdictWorker.processBatch(workerCommand("block", 1)).outcomes())
				.containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
		assertThat(fixtures.answerStatus(answerId)).isEqualTo("REJECTED");
	}

	private List<Long> rejectedAnswers() {
		return jdbc.queryForList("SELECT aggregate_id FROM outbox_event WHERE event_type = 'ANSWER_REJECTED'",
				Long.class);
	}

	@Test
	@DisplayName("INT-018: deadline elapsed만으로는 공개·슬롯 해제가 없고, 이후 도착한 ALLOW는 INT-011과 같은 단일 공개 결과를 만든다")
	void deadlineElapsedAloneDoesNotPublishButLateAllowStillDoes() {
		long postId = fixtures.post(senderId, "int018", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int018-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		seedDeadlineElapsed(filterJobId, submitted.getId(), 7L);

		verdictWorker.processBatch(workerCommand("worker-1", 1));

		// deadline elapsed는 답변을 전혀 건드리지 않는다(AnswerModerationVerdictWorker.
		// processDeadlineElapsed) — SAFETY_CHECKING 전이는 publish()/reject()가 호출될 때만
		// 일어나므로 이 시점 상태는 제출 직후의 SUBMITTED 그대로다.
		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("SUBMITTED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("AVAILABLE");

		seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 8L);
		verdictWorker.processBatch(workerCommand("worker-1", 1));

		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("PUBLISHED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("ANSWERED");
		assertThat(fixtures.activeCount(recipientId)).isEqualTo(0);
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Integer.class)).isEqualTo(1);
	}

	@Test
	@DisplayName("검사 중 recipient가 다른 전이(BLOCKED)로 먼저 선점된 뒤 도착한 ALLOW는 무한 재시도 없이 완료 처리되고 답변은 공개되지 않는다")
	void lateAllowForPreemptedRecipientCompletesWithoutRetryLoop() {
		long postId = fixtures.post(senderId, "int-preempt", NOW.plusSeconds(3600), "ACTIVE", null);
		long postRecipientId = fixtures.available(postId, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 1);
		Answer submitted = submissionApplicationService.submit(recipientId, "int-preempt-key", postRecipientId, "본문",
				List.of());
		long filterJobId = fixtures.filterJobIdFor(submitted.getId());
		long eventId = seedVerdictReady(filterJobId, submitted.getId(), FilterVerdict.ALLOW, 11L);

		// 검사 중(SUBMITTED) 답변이 있는 상태에서 다른 전이(차단)가 먼저 recipient를 선점한다.
		// AnswerNotificationService.releaseSlot()은 이 경우 isOpenForTransition()이 false라
		// 슬롯을
		// 확보하지 못하고 publish()가 INVALID_ANSWER_STATUS를 던진다 — applyAllow가 의도적으로
		// 흡수하는 "정책상 예상된 실패" 경로다(processVerdictReady 주석 참고).
		jdbc.update(
				"UPDATE post_recipient SET status = 'BLOCKED', blocked_at = ?, capacity_released_at = ? WHERE id = ?",
				java.sql.Timestamp.from(NOW), java.sql.Timestamp.from(NOW), postRecipientId);

		AnswerModerationVerdictWorker.BatchResult result = verdictWorker.processBatch(workerCommand("worker-1", 1));

		// publish()가 이 transaction 안에서 실패해도 completeClaimOrThrow는 별도 transaction이라
		// rollback-only로 오염되지 않는다 — 이벤트는 RESOLVED로 완료되고 lease 만료마다 재시도되지
		// 않는다. 답변은 REJECTED가 아니라 SUBMITTED로 남는다 — publish()의 실패는 콘텐츠 거부가
		// 아니라 수신 자격 상실이므로 answer 자체는 건드리지 않는다.
		assertThat(result.outcomes()).containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
		assertThat(fixtures.answerStatus(submitted.getId())).isEqualTo("SUBMITTED");
		assertThat(fixtures.status(postRecipientId)).isEqualTo("BLOCKED");
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Integer.class)).isEqualTo(0);
		assertThat(jdbc.queryForObject(
				"SELECT status FROM outbox_event WHERE id = ?", String.class, eventId))
				.isEqualTo("PROCESSED");
	}

	@Test
	@DisplayName("INT-021: 배치의 첫 이벤트 완료 처리가 예외로 실패해도 같은 호출에서 뒤 이벤트가 즉시 처리되고, 실패한 원본 이벤트는 lease 만료 후 재수집돼 중복 공개 없이 정확히 한 번만 공개된다")
	void batchIsolatesFailingEventFromLaterEventsInTheSameClaim() {
		long postA = fixtures.post(senderId, "int021-a", NOW.plusSeconds(3600), "ACTIVE", null);
		long recipientA = fixtures.available(postA, recipientId, NOW.minusSeconds(10), 0);
		long postB = fixtures.post(senderId, "int021-b", NOW.plusSeconds(3600), "ACTIVE", null);
		long recipientB = fixtures.available(postB, recipientId, NOW.minusSeconds(10), 0);
		fixtures.receiveState(recipientId, 2);
		Answer answerA = submissionApplicationService.submit(recipientId, "int021-a", recipientA, "본문 A", List.of());
		Answer answerB = submissionApplicationService.submit(recipientId, "int021-b", recipientB, "본문 B", List.of());
		long jobA = fixtures.filterJobIdFor(answerA.getId());
		long jobB = fixtures.filterJobIdFor(answerB.getId());
		long eventIdA = seedVerdictReady(jobA, answerA.getId(), FilterVerdict.ALLOW, 9L);
		seedVerdictReady(jobB, answerB.getId(), FilterVerdict.ALLOW, 10L);
		FaultInjectingOutboxEventRepository.failCompleteOnce(eventIdA);

		// processClaimed가 이벤트별로 예외를 격리하므로(GitHub #125에서 수정) A의 완료 처리 실패가
		// 예외를 던지지 않고 FAILED outcome으로 끝나며, 같은 stream().map() 호출 안에서 곧바로 B가
		// 시도된다 — B는 이번 첫 호출에서 이미 PUBLISHED여야 한다.
		AnswerModerationVerdictWorker.BatchResult firstBatch = verdictWorker.processBatch(workerCommand("worker-1", 2));
		assertThat(firstBatch.claimed()).isEqualTo(2);
		assertThat(firstBatch.outcomes()).containsExactlyInAnyOrder(
				AnswerModerationVerdictWorker.Outcome.FAILED, AnswerModerationVerdictWorker.Outcome.RESOLVED);
		assertThat(fixtures.answerStatus(answerB.getId())).isEqualTo("PUBLISHED");

		// A의 publish()는 completeClaimOrThrow와 별도 물리 transaction으로 실행되므로(rollback-only
		// 전파를 막기 위한 설계, AnswerModerationVerdictWorker.processVerdictReady 참고) 완료 처리
		// 실패와 무관하게 이미 커밋됐다 — A는 이 시점에 이미 PUBLISHED다. claimDue가 부여한 PROCESSING
		// lease(NOW+60s)는 실패한 completeClaimOrThrow transaction 밖에서 이미 커밋됐으므로 worker-1이
		// 그대로 들고 있다 — lease가 실제로 만료되는 시점(NOW+120s) 이후 재시도해야 reclaim 경로로
		// completeClaimOrThrow를 재시도해 이벤트를 완료 처리할 수 있다. publish()는 이미 PUBLISHED에
		// 조기 반환하는 멱등 동작이므로 재시도해도 중복 공개는 일어나지 않는다.
		assertThat(fixtures.answerStatus(answerA.getId())).isEqualTo("PUBLISHED");
		verdictWorker.processBatch(workerCommand("worker-1", 5, NOW.plusSeconds(120)));

		assertThat(fixtures.answerStatus(answerA.getId())).isEqualTo("PUBLISHED");
		assertThat(fixtures.answerStatus(answerB.getId())).isEqualTo("PUBLISHED");
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED' AND aggregate_id IN (?, ?)",
				Integer.class, answerA.getId(), answerB.getId())).isEqualTo(2);
	}

	private long seedVerdictReady(long filterJobId, long answerId, FilterVerdict verdict, long dedupSuffix) {
		OutboxEvent event = OutboxEvent.pending(OutboxAggregateType.FILTER_JOB, filterJobId,
				OutboxEventType.MODERATION_VERDICT_READY, "filter-job:" + filterJobId + ":VERDICT_READY:" + dedupSuffix,
				AnswerModerationEventPayloadsTestSupport.verdictReadyJson(objectMapper, filterJobId, answerId, verdict),
				NOW);
		return outboxEventRepository.save(event).id();
	}

	private long seedDeadlineElapsed(long filterJobId, long answerId, long dedupSuffix) {
		OutboxEvent event = OutboxEvent.pending(OutboxAggregateType.FILTER_JOB, filterJobId,
				OutboxEventType.MODERATION_DEADLINE_ELAPSED,
				"filter-job:" + filterJobId + ":DEADLINE_ELAPSED:" + dedupSuffix,
				AnswerModerationEventPayloadsTestSupport.deadlineElapsedJson(objectMapper, filterJobId, answerId), NOW);
		return outboxEventRepository.save(event).id();
	}

	private AnswerModerationVerdictWorker.BatchCommand workerCommand(String owner, int limit) {
		return new AnswerModerationVerdictWorker.BatchCommand(limit, owner, NOW.plusSeconds(30), NOW.plusSeconds(60));
	}

	private AnswerModerationVerdictWorker.BatchCommand workerCommand(String owner, int limit, Instant at) {
		return new AnswerModerationVerdictWorker.BatchCommand(limit, owner, at, at.plusSeconds(30));
	}

	private void promotedRelease() {
		AnswerModerationReleaseTestFixture.promotedRelease(releaseRegistryService, senderId);
	}
}

// C: 워커가 독립 커밋하므로 공유 DB 대신 컨텍스트 종료 시 폐기되는 전용 DB를 쓴다.
@TestConfiguration(proxyBeanMethods = false)
class AnswerReviewDatabaseConfiguration {

	@Bean(destroyMethod = "close")
	CoordinateEncryptionTestFixture.Database answerReviewDatabase() {
		return CoordinateEncryptionTestFixture.database();
	}

	@Bean
	DataSource dataSource(CoordinateEncryptionTestFixture.Database database) {
		return database.source();
	}
}

@TestConfiguration
class AnswerPublication125TestClockConfiguration {

	@Bean
	@Primary
	AnswerPublication125MutableClock answerPublication125MutableClock() {
		return new AnswerPublication125MutableClock(Instant.parse("2026-08-17T07:00:00.123456Z"), ZoneOffset.UTC);
	}
}

final class AnswerPublication125MutableClock extends Clock {

	private final AtomicReference<Instant> current;
	private final ZoneId zone;

	AnswerPublication125MutableClock(Instant initial, ZoneId zone) {
		this.current = new AtomicReference<>(initial);
		this.zone = zone;
	}

	void setInstant(Instant instant) {
		current.set(instant);
	}

	@Override
	public ZoneId getZone() {
		return zone;
	}

	@Override
	public Clock withZone(ZoneId newZone) {
		return new AnswerPublication125MutableClock(current.get(), newZone);
	}

	@Override
	public Instant instant() {
		return current.get();
	}
}

@TestConfiguration
class AnswerPublication125FaultInjectionConfiguration {

	@Bean
	@Primary
	OutboxEventRepository faultInjectingOutboxEventRepository(
			@Qualifier("jdbcNotificationRepository") OutboxEventRepository delegate) {
		return new FaultInjectingOutboxEventRepository(delegate);
	}
}

/**
 * 실제 {@code jdbcNotificationRepository} 빈에 모든 호출을 위임하되, 테스트가 지정한 조건에서만 강제로 예외를
 * 던진다(GitHub #125 INT-012, INT-021). 정적 상태를 쓰는 이유는 테스트 메서드가
 * {@code @TestConfiguration}이 만든 빈 인스턴스에 직접 접근할 방법이 없기 때문이다 — 각 테스트 시작 시
 * {@link #reset()}으로 초기화한다.
 */
final class FaultInjectingOutboxEventRepository implements OutboxEventRepository {

	private static final AtomicReference<OutboxEventType> failNextSaveOfType = new AtomicReference<>();
	private static final AtomicLong failCompleteOnceForEventId = new AtomicLong(-1);

	private final OutboxEventRepository delegate;

	FaultInjectingOutboxEventRepository(OutboxEventRepository delegate) {
		this.delegate = delegate;
	}

	static void reset() {
		failNextSaveOfType.set(null);
		failCompleteOnceForEventId.set(-1);
	}

	static void failNextSaveOfType(OutboxEventType type) {
		failNextSaveOfType.set(type);
	}

	static void failCompleteOnce(long eventId) {
		failCompleteOnceForEventId.set(eventId);
	}

	@Override
	public OutboxEvent save(OutboxEvent event) {
		if (event.eventType() == failNextSaveOfType.get()) {
			failNextSaveOfType.set(null);
			throw new RuntimeException("INT-012 강제 실패: " + event.eventType());
		}
		return delegate.save(event);
	}

	@Override
	public Optional<OutboxEvent> findEventById(long id) {
		return delegate.findEventById(id);
	}

	@Override
	public Optional<OutboxEvent> findByDedupKey(String dedupKey) {
		return delegate.findByDedupKey(dedupKey);
	}

	@Override
	public Optional<OutboxEvent> claim(long id, Instant at) {
		return delegate.claim(id, at);
	}

	@Override
	public Optional<OutboxEvent> claim(long id, String leaseOwner, Instant at, Instant leaseExpiresAt) {
		return delegate.claim(id, leaseOwner, at, leaseExpiresAt);
	}

	@Override
	public List<OutboxEvent> claimDue(Set<OutboxEventType> eventTypes, int limit, String leaseOwner,
			Instant at, Instant leaseExpiresAt) {
		return delegate.claimDue(eventTypes, limit, leaseOwner, at, leaseExpiresAt);
	}

	@Override
	public boolean complete(long id, String leaseOwner, long leaseGeneration, Instant processedAt) {
		if (failCompleteOnceForEventId.compareAndSet(id, -1)) {
			throw new RuntimeException("INT-021 강제 실패: complete(" + id + ")");
		}
		return delegate.complete(id, leaseOwner, leaseGeneration, processedAt);
	}

	@Override
	public boolean fail(long id, String leaseOwner, long leaseGeneration, Instant at,
			Instant nextAttemptAt, boolean dead) {
		return delegate.fail(id, leaseOwner, leaseGeneration, at, nextAttemptAt, dead);
	}

	@Override
	public boolean update(OutboxEvent event) {
		return delegate.update(event);
	}
}
