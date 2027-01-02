/**
 * Created at: 2027-01-02T12:49:48Z
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-013
 */
package com.dnd.qello;

import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles("test")
class AnswerRejectionMigrationIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final List<String> LEGACY_EVENTS = List.of(
			"RECIPIENT_MATCH_REQUESTED", "RECIPIENTS_CONFIRMED", "DIRECTION_POST_EXPIRED",
			"ANSWER_PUBLISHED", "ANSWER_REACTED", "SKIP_CONFIRMATION_DUE", "QUESTION_RECOMMENDED",
			"QUESTION_PROPOSAL_REVIEWED", "REPORT_RESOLVED", "MODERATION_EXECUTION_REQUESTED",
			"MODERATION_VERDICT_READY", "MODERATION_DEADLINE_ELAPSED", "MODERATION_APPEAL_RESOLVED");
	private static final List<String> LEGACY_TYPES = List.of(
			"ANSWER_RECEIVED", "ANSWER_REACTED", "DIRECTION_POST_RECEIVED", "REPORT_RESOLVED",
			"QUESTION_PROPOSAL_REVIEWED", "QUESTION_RECOMMENDED");

	@Test
	@DisplayName("빈 DB에 최신까지 적용하면 기존 유형과 답변 거절만 허용하며 알림 대상은 최대 하나다")
	void migratesEmptyDatabase() {
		try (var database = CoordinateEncryptionTestFixture.database()) {
			var flyway = database.flyway(null);
			assertThat(flyway.migrate().migrationsExecuted).isEqualTo(44);
			flyway.validate();
			var jdbc = database.jdbc();
			long recipient = insertLegacyRows(jdbc);
			assertRejectionContract(jdbc, recipient);
		}
	}

	@Test
	@DisplayName("V43에서 V44로 올리면 기존 이벤트·알림·설정·푸시 그룹 행을 보존하고 거절 유형을 추가한다")
	void upgradesPopulatedV43() {
		try (var database = CoordinateEncryptionTestFixture.database()) {
			database.flyway("43").migrate();
			var jdbc = database.jdbc();
			long recipient = insertLegacyRows(jdbc);
			var before = storedRows(jdbc);

			var flyway = database.flyway(null);
			assertThat(flyway.migrate().migrationsExecuted).isOne();
			assertThat(jdbc.queryForObject("""
					SELECT script FROM flyway_schema_history WHERE version = '44' AND success
					""", String.class)).isEqualTo("V44__add_answer_rejected_notification.sql");
			flyway.validate();
			assertThat(storedRows(jdbc)).isEqualTo(before);
			assertRejectionContract(jdbc, recipient);
		}
	}

	private static List<String> storedRows(JdbcTemplate jdbc) {
		return jdbc.queryForList("""
				SELECT to_jsonb(e)::text FROM outbox_event e
				UNION ALL SELECT to_jsonb(n)::text FROM notification n
				UNION ALL SELECT to_jsonb(p)::text FROM notification_preference p
				UNION ALL SELECT to_jsonb(g)::text FROM push_dispatch_group g
				ORDER BY 1
				""", String.class);
	}

	private static long insertLegacyRows(JdbcTemplate jdbc) {
		long recipient = CoordinateEncryptionTestFixture.user(jdbc);
		for (String event : LEGACY_EVENTS) {
			insertEvent(jdbc, event);
		}
		long eventId = jdbc.queryForObject(
				"SELECT id FROM outbox_event WHERE event_type = 'ANSWER_PUBLISHED'", Long.class);
		for (String type : LEGACY_TYPES) {
			insertNotificationRows(jdbc, recipient, eventId, type);
		}
		return recipient;
	}

	private static long insertEvent(JdbcTemplate jdbc, String type) {
		return jdbc.queryForObject("""
				INSERT INTO outbox_event (aggregate_type, aggregate_id, event_type, dedup_key)
				VALUES ('ANSWER', 1, ?, ?) RETURNING id
				""", Long.class, type, type);
	}

	private static void insertNotificationRows(JdbcTemplate jdbc, long recipient, long eventId, String type) {
		jdbc.update("""
				INSERT INTO notification (recipient_id, outbox_event_id, notification_type, dedup_key)
				VALUES (?, ?, ?, ?)
				""", recipient, eventId, type, type);
		jdbc.update("""
				INSERT INTO notification_preference (user_id, notification_type, enabled) VALUES (?, ?, false)
				""", recipient, type);
		jdbc.update("""
				INSERT INTO push_dispatch_group (recipient_id, notification_type, aggregation_key, status,
					window_started_at, collect_until, policy_expires_at, next_attempt_at)
				VALUES (?, ?, ?, 'PENDING', now(), now(), now() + interval '1 hour', now())
				""", recipient, type, type);
	}

	private static void assertRejectionContract(JdbcTemplate jdbc, long recipient) {
		long eventId = insertEvent(jdbc, "ANSWER_REJECTED");
		insertNotificationRows(jdbc, recipient, eventId, "ANSWER_REJECTED");
		assertCheck(jdbc, "UPDATE outbox_event SET event_type = 'UNKNOWN' WHERE event_type = 'ANSWER_REJECTED'",
				"ck_outbox_event_event_type");
		assertCheck(jdbc,
				"UPDATE notification SET notification_type = 'UNKNOWN' WHERE notification_type = 'ANSWER_REJECTED'",
				"ck_notification_type");
		assertCheck(jdbc,
				"""
						UPDATE notification_preference SET notification_type = 'UNKNOWN' WHERE notification_type = 'ANSWER_REJECTED'
						""",
				"ck_notification_preference_type");
		assertCheck(jdbc, """
				UPDATE push_dispatch_group SET notification_type = 'UNKNOWN' WHERE notification_type = 'ANSWER_REJECTED'
				""", "ck_push_dispatch_group_type");

		long sender = CoordinateEncryptionTestFixture.user(jdbc);
		long post = CoordinateEncryptionTestFixture.post(jdbc, sender, "ACTIVE");
		long delivery = jdbc.queryForObject("""
				INSERT INTO post_recipient (post_id, recipient_id, distance_band, matched_bearing_deg,
					matched_region_code, inbound_bearing_deg, distance_m)
				VALUES (?, ?, 'NEAR', 0, 'KR', 180, 10) RETURNING id
				""", Long.class, post, recipient);
		long answer = jdbc.queryForObject("""
				INSERT INTO answer (post_recipient_id, author_id, idempotency_key, body_text, coarse_region_code,
					bearing_from_sender_deg, distance_band, distance_m, status, moderation_status)
				VALUES (?, ?, 'rejection', 'answer', 'KR', 0, 'NEAR', 10, 'REJECTED', 'REJECTED') RETURNING id
				""", Long.class, delivery, recipient);
		assertThat(jdbc.update("UPDATE notification SET direction_post_id = ? WHERE outbox_event_id = ?",
				post, eventId)).isOne();
		assertThatThrownBy(() -> jdbc.update("UPDATE notification SET answer_id = ? WHERE outbox_event_id = ?",
				answer, eventId))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("ck_notification_target");
	}

	private static void assertCheck(JdbcTemplate jdbc, String sql, String constraint) {
		assertThatThrownBy(() -> jdbc.update(sql))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining(constraint);
	}
}
