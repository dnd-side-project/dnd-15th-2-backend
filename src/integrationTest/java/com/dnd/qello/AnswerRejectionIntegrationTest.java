/**
 * Created at: 2027-01-02T21:49:03+09:00
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-006
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-007
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.BrokenBarrierException;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.support.TransactionTemplate;

import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.service.AnswerNotificationService;
import com.dnd.qello.notification.domain.OutboxRetryPolicy;
import com.dnd.qello.notification.domain.PushDevice;
import com.dnd.qello.notification.domain.PushDeviceStatus;
import com.dnd.qello.notification.domain.PushPlatform;
import com.dnd.qello.notification.fanout.NotificationFanOutWorker;
import com.dnd.qello.notification.fanout.NotificationFanOutWorker.Outcome;
import com.dnd.qello.notification.repository.NotificationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
@DirtiesContext
@Import({AnswerReviewDatabaseConfiguration.class, AnswerPublication125TestClockConfiguration.class})
class AnswerRejectionIntegrationTest {

	private static final Instant NOW = Instant.parse("2026-08-17T07:00:00.123456Z");

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private TransactionTemplate transactions;
	@Autowired
	private AnswerNotificationService answers;
	@Autowired
	private NotificationRepository notifications;
	@Autowired
	private NotificationFanOutWorker worker;

	private Answer125IntegrationFixtures fixtures;
	private long author;
	private long post;
	private long slot;
	private long answer;
	private long phone;
	private long tablet;

	@BeforeEach
	void submitAnswer() {
		fixtures = new Answer125IntegrationFixtures(jdbc, NOW);
		jdbc.update("DELETE FROM notification_delivery");
		jdbc.update("DELETE FROM notification");
		jdbc.update("DELETE FROM push_device");
		fixtures.reset();
		author = fixtures.account("author487");
		long sender = fixtures.account("sender487");
		// 질문과 답변의 시퀀스가 같은 값으로 시작해도 잘못된 대상 ID를 구별한다.
		fixtures.post(sender, "other", NOW.plusSeconds(3600), "ACTIVE", null);
		post = fixtures.post(sender, "rejection", NOW.plusSeconds(3600), "ACTIVE", null);
		slot = fixtures.available(post, author, NOW.minusSeconds(10), 0);
		fixtures.receiveState(author, 1);
		answer = answers.submit(Answer.submit(slot, author, "reject487", "테스트 답변", Answer125IntegrationFixtures.REGION,
				BigDecimal.valueOf(45), "NEAR", NOW, 5000L)).getId();
		phone = device("phone");
		tablet = device("tablet");
	}

	private long device(String name) {
		return notifications.saveDevice(new PushDevice(null, author, PushPlatform.ANDROID,
				new byte[]{1, 2, 3}, "gh487-" + name, PushDeviceStatus.ACTIVE, NOW, null)).id();
	}

	@Test
	@DisplayName("INT-006: 독립 트랜잭션의 동시 거절과 재시도·fan-out 재처리 후에도 작성자 알림과 기기별 전달은 한 건이다")
	void concurrentRejectAndReplayKeepOneNotificationAndOneDeliveryPerDevice() throws Exception {
		var barrier = new CyclicBarrier(2);
		var executor = Executors.newFixedThreadPool(2);
		try {
			var first = executor.submit(() -> competingReject(barrier));
			var second = executor.submit(() -> competingReject(barrier));
			boolean firstCommitted = first.get(15, TimeUnit.SECONDS);
			boolean secondCommitted = second.get(15, TimeUnit.SECONDS);
			assertThat(firstCommitted || secondCommitted).isTrue();
		} finally {
			executor.shutdownNow();
			assertThat(executor.awaitTermination(5, TimeUnit.SECONDS)).isTrue();
		}

		long event = assertRejection("PENDING");
		answers.reject(answer, NOW.plusSeconds(1));
		assertThat(assertRejection("PENDING")).isEqualTo(event);
		assertThat(fanOut(2)).containsExactly(Outcome.PROCESSED);
		long notification = assertFanOut(event);
		List<Long> deliveries = deliveryIds();

		assertThat(jdbc.update("""
				UPDATE outbox_event SET status = 'PENDING', processed_at = NULL, next_attempt_at = ?
				WHERE id = ? AND status = 'PROCESSED'
				""", Timestamp.from(NOW.plusSeconds(63)), event)).isOne();
		assertThat(fanOut(63)).containsExactly(Outcome.PROCESSED);
		assertThat(assertFanOut(event)).isEqualTo(notification);
		assertThat(deliveryIds()).isEqualTo(deliveries);
	}

	private boolean competingReject(CyclicBarrier barrier) {
		try {
			transactions.executeWithoutResult(status -> {
				jdbc.execute("SET LOCAL lock_timeout = '5s'");
				jdbc.execute("SET LOCAL statement_timeout = '8s'");
				assertThat(fixtures.answerStatus(answer)).isEqualTo("SUBMITTED");
				try {
					barrier.await(5, TimeUnit.SECONDS);
				} catch (InterruptedException interrupted) {
					Thread.currentThread().interrupt();
					throw new AssertionError(interrupted);
				} catch (BrokenBarrierException | TimeoutException failure) {
					throw new AssertionError(failure);
				}
				answers.reject(answer, NOW);
			});
			return true;
		} catch (DuplicateKeyException loser) {
			assertThat(loser.getMostSpecificCause()).hasMessageContaining("uq_outbox_event_dedup");
			return false;
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"answer", "outbox_event"})
	@DisplayName("INT-007: 답변 변경 또는 outbox 저장 실패 시 둘 다 롤백되고 재시도하면 거절 알림이 한 건 남는다")
	void rejectionWriteFailureRollsBackAndCanBeRetried(String table) {
		installFailure(table, table.equals("answer") ? "UPDATE" : "INSERT");
		try {
			assertThatThrownBy(() -> answers.reject(answer, NOW))
					.isInstanceOf(RuntimeException.class).hasStackTraceContaining("gh487 synthetic failure");
		} finally {
			removeFailure(table);
		}

		assertThat(jdbc.queryForMap("SELECT status, moderation_status FROM answer WHERE id = ?", answer))
				.containsEntry("status", "SUBMITTED").containsEntry("moderation_status", "PENDING");
		assertThat(jdbc.queryForList("SELECT id FROM outbox_event")).isEmpty();
		assertThat(fixtures.status(slot)).isEqualTo("AVAILABLE");
		assertThat(fixtures.activeCount(author)).isOne();

		answers.reject(answer, NOW.plusSeconds(1));
		long event = assertRejection("PENDING");
		assertThat(fanOut(2)).containsExactly(Outcome.PROCESSED);
		assertFanOut(event);
	}

	@Test
	@DisplayName("INT-007: 두 번째 기기 저장 실패 시 거절은 유지되고 알림·전달·완료는 롤백된 뒤 같은 이벤트로 복구된다")
	void transientDeliveryFailureRollsBackFanOutButKeepsRejection() {
		answers.reject(answer, NOW);
		long event = assertRejection("PENDING");
		installFailure("notification_delivery", "INSERT");
		try {
			assertThat(fanOut(1)).containsExactly(Outcome.RETRYABLE);
		} finally {
			removeFailure("notification_delivery");
		}

		assertThat(assertRejection("FAILED")).isEqualTo(event);
		assertThat(jdbc.queryForMap("SELECT processed_at, lease_owner, attempt_count FROM outbox_event WHERE id = ?",
				event))
				.containsEntry("processed_at", null).containsEntry("lease_owner", null)
				.containsEntry("attempt_count", 1);
		assertThat(jdbc.queryForList("SELECT id FROM notification")).isEmpty();
		assertThat(deliveryIds()).isEmpty();
		assertThat(fanOut(1)).isEmpty();
		assertThat(fanOut(2)).containsExactly(Outcome.PROCESSED);
		assertFanOut(event);
	}

	private void installFailure(String table, String operation) {
		jdbc.execute("""
				CREATE FUNCTION gh487_fail_write() RETURNS trigger LANGUAGE plpgsql AS $$
				BEGIN
					RAISE EXCEPTION 'gh487 synthetic failure' USING ERRCODE = '40001';
				END $$
				""");
		String condition = table.equals("notification_delivery") ? "WHEN (NEW.push_device_id = " + tablet + ")" : "";
		jdbc.execute("""
				CREATE TRIGGER gh487_failure AFTER %s ON %s FOR EACH ROW %s EXECUTE FUNCTION gh487_fail_write()
				""".formatted(operation, table, condition));
	}

	private void removeFailure(String table) {
		jdbc.execute("DROP TRIGGER gh487_failure ON " + table);
		jdbc.execute("DROP FUNCTION gh487_fail_write()");
	}

	private List<Outcome> fanOut(int seconds) {
		Instant at = NOW.plusSeconds(seconds);
		return worker.processBatch(new NotificationFanOutWorker.BatchCommand(10, "worker487", at, at.plusSeconds(60),
				new OutboxRetryPolicy(3, attempt -> Duration.ofSeconds(1)))).outcomes();
	}

	private long assertRejection(String status) {
		assertThat(fixtures.answerStatus(answer)).isEqualTo("REJECTED");
		assertThat(fixtures.status(slot)).isEqualTo("AVAILABLE");
		assertThat(fixtures.activeCount(author)).isOne();
		var events = jdbc.queryForList(
				"SELECT id, event_type, aggregate_type, aggregate_id, dedup_key, status FROM outbox_event");
		assertThat(events).as("ANSWER_REJECTED outbox").hasSize(1);
		var event = events.getFirst();
		assertThat(event).containsEntry("event_type", "ANSWER_REJECTED").containsEntry("aggregate_type", "ANSWER")
				.containsEntry("aggregate_id", answer).containsEntry("dedup_key", "answer-rejected:" + answer)
				.containsEntry("status", status);
		return (Long) event.get("id");
	}

	private long assertFanOut(long event) {
		assertThat(assertRejection("PROCESSED")).isEqualTo(event);
		var row = jdbc.queryForMap("SELECT * FROM notification");
		assertThat(row).containsEntry("recipient_id", author).containsEntry("outbox_event_id", event)
				.containsEntry("notification_type", "ANSWER_REJECTED").containsEntry("direction_post_id", post)
				.containsEntry("answer_id", null).containsEntry("status", "UNREAD");
		long id = (Long) row.get("id");
		assertThat(jdbc.queryForList("""
				SELECT push_device_id FROM notification_delivery WHERE notification_id = ? AND status = 'PENDING'
				""", Long.class, id)).containsExactlyInAnyOrder(phone, tablet);
		return id;
	}

	private List<Long> deliveryIds() {
		return jdbc.queryForList("SELECT id FROM notification_delivery ORDER BY id", Long.class);
	}
}
