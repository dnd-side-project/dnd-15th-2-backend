/**
 * Created at: 2026-12-03T18:17:56Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-001 through INT-004
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.direction.domain.ActiveUserPresence;
import com.dnd.qello.direction.domain.PostAudience;
import com.dnd.qello.direction.repository.ActiveUserPresenceRepository;
import com.dnd.qello.direction.repository.CoordinatePurgeRepository;
import com.dnd.qello.direction.repository.PostAudienceRepository;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.BatchCommand;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.CoordinatePurgeResult;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class CoordinatePurgeSweepIntegrationTest extends PostgisContainerIntegrationTestSupport {

	static final Instant NOW = CoordinateEncryptionTestFixture.NOW;
	static final Instant AT = NOW.plusSeconds(7_200);
	private static final BigDecimal LATITUDE = new BigDecimal("37.5665123456789");
	private static final BigDecimal LONGITUDE = new BigDecimal("126.9780456789012");

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ActiveUserPresenceRepository presenceRepository;
	@Autowired
	private PostAudienceRepository audienceRepository;
	@Autowired
	private CoordinatePurgeRepository purgeRepository;
	@Autowired
	private CoordinatePurgeSweepWorker worker;

	@BeforeEach
	void reset() {
		resetCoordinateTables(jdbc);
	}

	@Test
	@DisplayName("INT-001: expires_at이 기준 시각 이하인 위치 행은 수신 허용과 무관하게 지우고 이후 행은 남긴다")
	void deletesExpiredPresencesRegardlessOfReceiveAllowed() {
		Map<Long, Instant> expiresByUser = new HashMap<>();
		for (boolean receiveAllowed : new boolean[]{true, false}) {
			for (long offset : new long[]{-1, 0, 1}) {
				long user = CoordinateEncryptionTestFixture.user(jdbc);
				Instant expiresAt = AT.plusSeconds(offset);
				presenceRepository.save(ActiveUserPresence.create(user, LATITUDE, LONGITUDE, null, "KR",
						BigDecimal.ONE, receiveAllowed, expiresAt.minusSeconds(86_400), expiresAt));
				expiresByUser.put(user, expiresAt);
			}
		}

		int deleted = purgeRepository.deleteExpiredPresences(AT, 500);

		assertThat(deleted).isEqualTo(4);
		List<Long> remaining = jdbc.queryForList("SELECT user_id FROM active_user_presence", Long.class);
		assertThat(remaining).hasSize(2)
				.allSatisfy(user -> assertThat(expiresByUser.get(user)).isAfter(AT));
		for (long user : remaining) {
			ActiveUserPresence presence = presenceRepository.findByUserId(user).orElseThrow();
			assertThat(presence.getLatitude()).isEqualByComparingTo(LATITUDE);
			assertThat(presence.getLongitude()).isEqualByComparingTo(LONGITUDE);
		}
	}

	@Test
	@DisplayName("INT-002: 만료된 질문글의 원점 암호문만 비우고 audience 메타데이터와 만료 전 원점은 보존한다")
	void clearsOnlyExpiredOriginsAndKeepsMetadata() {
		long sender = CoordinateEncryptionTestFixture.user(jdbc);
		Map<Long, Instant> expiresByPost = new HashMap<>();
		for (String status : List.of("MATCHING", "ACTIVE", "EXPIRED", "MATCH_FAILED")) {
			for (long offset : new long[]{-1, 0, 1}) {
				long post = CoordinateEncryptionTestFixture.post(jdbc, sender, status);
				Instant expiresAt = AT.plusSeconds(offset);
				jdbc.update("UPDATE direction_post SET expires_at = ? WHERE id = ?", Timestamp.from(expiresAt), post);
				audienceRepository.save(audience(post));
				expiresByPost.put(post, expiresAt);
			}
		}
		List<Map<String, Object>> metadataBefore = audienceMetadata(jdbc);

		int cleared = purgeRepository.clearExpiredPostOrigins(AT, 500);

		assertThat(cleared).isEqualTo(8);
		assertThat(audienceMetadata(jdbc)).isEqualTo(metadataBefore);
		for (Map.Entry<Long, Instant> entry : expiresByPost.entrySet()) {
			PostAudience audience = audienceRepository.findByPostId(entry.getKey()).orElseThrow();
			if (entry.getValue().isAfter(AT)) {
				assertThat(audience.getOriginLatitude()).isEqualByComparingTo(LATITUDE);
				assertThat(audience.getOriginLongitude()).isEqualByComparingTo(LONGITUDE);
			} else {
				assertThat(audience.getOriginLatitude()).isNull();
				assertThat(audience.getOriginLongitude()).isNull();
				assertThat(audience.getOriginCellId()).isEqualTo("cell-fixture");
			}
		}
	}

	@Test
	@DisplayName("INT-003: 한 번 실행에 backlog를 비우고 batch 상한에 걸리면 다음 실행이 나머지를 처리한다")
	void drainsBacklogAndContinuesAfterCap() {
		seedExpiredPresences(jdbc, 1_201, AT.minusSeconds(1));
		seedExpiredOrigins(jdbc, 1_201, AT.minusSeconds(1));

		CoordinatePurgeResult full = worker.processBatch(new BatchCommand(500, 20, AT));

		assertThat(full.presences().purged()).isEqualTo(1_201);
		assertThat(full.presences().batches()).isEqualTo(3);
		assertThat(full.presences().capped()).isFalse();
		assertThat(full.origins().purged()).isEqualTo(1_201);
		assertThat(full.origins().capped()).isFalse();
		assertThat(remainingPresences(jdbc)).isZero();
		assertThat(remainingOrigins(jdbc)).isZero();

		seedExpiredPresences(jdbc, 1_201, AT.minusSeconds(1));
		seedExpiredOrigins(jdbc, 1_201, AT.minusSeconds(1));

		CoordinatePurgeResult capped = worker.processBatch(new BatchCommand(500, 2, AT));
		CoordinatePurgeResult next = worker.processBatch(new BatchCommand(500, 2, AT));

		assertThat(capped.presences().purged()).isEqualTo(1_000);
		assertThat(capped.presences().capped()).isTrue();
		assertThat(capped.origins().purged()).isEqualTo(1_000);
		assertThat(capped.origins().capped()).isTrue();
		assertThat(next.presences().purged()).isEqualTo(201);
		assertThat(next.origins().purged()).isEqualTo(201);
		assertThat(remainingPresences(jdbc)).isZero();
		assertThat(remainingOrigins(jdbc)).isZero();
	}

	@Test
	@DisplayName("INT-004: 같은 기준 시각으로 다시 실행하면 아무것도 바꾸지 않는다")
	void rerunIsNoOp() {
		long user = CoordinateEncryptionTestFixture.user(jdbc);
		presenceRepository.save(ActiveUserPresence.create(user, LATITUDE, LONGITUDE, null, "KR", BigDecimal.ONE,
				true, AT.minusSeconds(86_400), AT.plusSeconds(1)));
		long post = CoordinateEncryptionTestFixture.post(jdbc, user, "MATCHING");
		jdbc.update("UPDATE direction_post SET expires_at = ? WHERE id = ?", Timestamp.from(AT.plusSeconds(1)), post);
		audienceRepository.save(audience(post));
		seedExpiredPresences(jdbc, 3, AT);
		seedExpiredOrigins(jdbc, 3, AT);

		CoordinatePurgeResult first = worker.processBatch(new BatchCommand(500, 20, AT));
		byte[] presenceCiphertext = jdbc.queryForObject(
				"SELECT position_ciphertext FROM active_user_presence WHERE user_id = ?", byte[].class, user);
		CoordinatePurgeResult second = worker.processBatch(new BatchCommand(500, 20, AT));

		assertThat(first.presences().purged()).isEqualTo(3);
		assertThat(first.origins().purged()).isEqualTo(3);
		assertThat(second.presences().purged()).isZero();
		assertThat(second.origins().purged()).isZero();
		assertThat(second.presences().failed()).isFalse();
		assertThat(second.origins().failed()).isFalse();
		assertThat(jdbc.queryForObject("SELECT position_ciphertext FROM active_user_presence WHERE user_id = ?",
				byte[].class, user)).isEqualTo(presenceCiphertext);
		assertThat(audienceRepository.findByPostId(post).orElseThrow().getOriginLatitude())
				.isEqualByComparingTo(LATITUDE);
	}

	private PostAudience audience(long post) {
		long scheme = jdbc.queryForObject(
				"SELECT id FROM direction_scheme WHERE code = 'OCTANT' AND status = 'ACTIVE'", Long.class);
		return PostAudience.create(post, scheme, "N", BigDecimal.ZERO, BigDecimal.valueOf(45), 0, 20_100_000,
				LATITUDE, LONGITUDE, "cell-fixture", NOW);
	}

	static void resetCoordinateTables(JdbcTemplate jdbc) {
		jdbc.update("DELETE FROM outbox_event");
		jdbc.update("DELETE FROM post_recipient");
		jdbc.update("DELETE FROM post_audience");
		jdbc.update("DELETE FROM direction_post");
		jdbc.update("DELETE FROM approved_question");
		jdbc.update("DELETE FROM active_user_presence");
	}

	static List<Map<String, Object>> audienceMetadata(JdbcTemplate jdbc) {
		return jdbc.queryForList("""
				SELECT post_id, direction_scheme_id, selected_segment_key, center_bearing_deg, angular_width_deg,
				       min_distance_m, max_distance_m, origin_cell_id, snapshotted_at
				FROM post_audience ORDER BY post_id
				""");
	}

	// 파기는 암호문을 복호화하지 않으므로 대량 fixture는 형식만 맞춘 합성 bytea를 쓴다.
	static List<Long> seedExpiredPresences(JdbcTemplate jdbc, int count, Instant expiresAt) {
		String prefix = "purge-" + UUID.randomUUID() + "-";
		List<Long> users = jdbc.queryForList("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				SELECT 'USER', 'KR', 'ACTIVE', 'KR', 'ko-KR', 'UTC', ? || g FROM generate_series(1, ?) g
				RETURNING id
				""", Long.class, prefix, count);
		List<Object[]> rows = new ArrayList<>();
		for (int index = 0; index < users.size(); index++) {
			rows.add(new Object[]{users.get(index), index % 2 == 0, Timestamp.from(expiresAt.minusSeconds(86_400)),
					Timestamp.from(expiresAt)});
		}
		jdbc.batchUpdate(
				"""
						INSERT INTO active_user_presence
							(user_id, position_ciphertext, coarse_region_code, accuracy_m, receive_allowed, location_at, expires_at)
						VALUES (?, '\\x01020304'::bytea, 'KR', 1, ?, ?, ?)
						""",
				rows);
		return users;
	}

	static void seedExpiredOrigins(JdbcTemplate jdbc, int count, Instant expiresAt) {
		long sender = CoordinateEncryptionTestFixture.user(jdbc);
		long question = jdbc.queryForObject(
				"""
						INSERT INTO approved_question
							(source_type, status, question_text, answer_format, active_from, active_until, approved_at, approved_by)
						VALUES ('OPERATOR', 'ACTIVE', 'purge fixture', 'TEXT', ?, ?, ?, ?) RETURNING id
						""",
				Long.class, Timestamp.from(NOW.minusSeconds(3_600)), Timestamp.from(NOW.plusSeconds(86_400)),
				Timestamp.from(NOW.minusSeconds(3_600)), sender);
		String prefix = "purge-" + UUID.randomUUID() + "-";
		jdbc.update("""
				INSERT INTO direction_post
					(sender_id, approved_question_id, status, idempotency_key, body_text, coarse_region_code,
					 moderation_status, submitted_at, expires_at)
				SELECT ?, ?, 'MATCH_FAILED', ? || g, 'purge fixture', 'KR', 'PASSED', ?, ?
				FROM generate_series(1, ?) g
				""", sender, question, prefix, Timestamp.from(expiresAt.minusSeconds(43_200)),
				Timestamp.from(expiresAt), count);
		jdbc.update("""
				INSERT INTO post_audience
					(post_id, direction_scheme_id, selected_segment_key, center_bearing_deg, angular_width_deg,
					 min_distance_m, max_distance_m, origin_position_ciphertext, origin_cell_id, snapshotted_at)
				SELECT post.id, scheme.id, 'N', 0, 45, 0, 20100000, '\\x01020304'::bytea, NULL, post.submitted_at
				FROM direction_post post
				CROSS JOIN direction_scheme scheme
				WHERE scheme.code = 'OCTANT' AND scheme.status = 'ACTIVE' AND post.idempotency_key LIKE ? || '%'
				""", prefix);
	}

	static int remainingPresences(JdbcTemplate jdbc) {
		return jdbc.queryForObject("SELECT count(*) FROM active_user_presence", Integer.class);
	}

	static int remainingOrigins(JdbcTemplate jdbc) {
		return jdbc.queryForObject(
				"SELECT count(*) FROM post_audience WHERE origin_position_ciphertext IS NOT NULL", Integer.class);
	}
}
