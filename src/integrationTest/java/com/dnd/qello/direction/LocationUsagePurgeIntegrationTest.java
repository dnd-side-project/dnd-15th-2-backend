/**
 * Created at: 2026-12-23T23:12:29+09:00
 * Source scenario: TEST-PLAN-GH-435-LOCATION-USAGE-RECORD-INT-007 through INT-009
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-013 (latest migration count, added 2027-01-02T21:41:51+09:00)
 */
package com.dnd.qello;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.account.service.AccountWithdrawalCompletionService;
import com.dnd.qello.account.service.AccountWithdrawalService;
import com.dnd.qello.direction.domain.LocationUsageRecord;
import com.dnd.qello.direction.domain.LocationUsageRecord.Operation;
import com.dnd.qello.direction.repository.LocationUsageRecordRepository;
import com.dnd.qello.direction.sweep.LocationUsagePurgeSweepWorker;
import com.dnd.qello.direction.sweep.LocationUsagePurgeSweepWorker.BatchCommand;
import com.dnd.qello.direction.sweep.LocationUsagePurgeSweepWorker.BatchResult;

import static org.assertj.core.api.Assertions.assertThat;

// 패키지 전용 PostGIS 초기화와 격리 DB·좌표 픽스처를 공유한다.
@SpringBootTest(properties = "spring.datasource.hikari.connection-init-sql=SET lock_timeout = '5s'")
@ActiveProfiles("test")
class LocationUsagePurgeIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Instant NOW = Instant.parse("2026-12-23T00:00:00.123456Z");
	private static final Instant CUTOFF = NOW.minus(186, ChronoUnit.DAYS);

	private final JdbcTemplate observer = new JdbcTemplate(new DriverManagerDataSource(
			postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword()));

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedTime {

		@Bean
		@Primary
		Clock usageClock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}
	}

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private LocationUsageRecordRepository records;
	@Autowired
	private LocationUsagePurgeSweepWorker worker;

	@BeforeEach
	void resetLedger() {
		jdbc.execute("TRUNCATE location_usage_record");
	}

	@Test
	@DisplayName("INT-007: 탈퇴 완료·계정 물리 삭제 후에도 기록이 남고 186일 경계 1µs 전만 파기하며 좌표는 그대로다")
	void retainsUsageAfterPhysicalDeletionAndPurgesStrictlyBeforeCutoff(
			@Autowired AccountWithdrawalService withdrawal, @Autowired AccountWithdrawalCompletionService completion) {
		long subject = CoordinateEncryptionTestFixture.user(jdbc);
		Instant before = CUTOFF.minus(1, ChronoUnit.MICROS);
		Instant after = CUTOFF.plus(1, ChronoUnit.MICROS);
		append(subject, before);
		append(subject, CUTOFF);
		append(subject, after);
		Instant due = withdrawal.request(subject).scheduledDeletionAt();
		assertThat(completion.complete(subject, due)).isTrue();
		assertThat(jdbc.update("DELETE FROM user_account WHERE id = ? AND status = 'DELETED'", subject)).isOne();
		assertThat(usageTimes(subject)).containsExactly(before, CUTOFF, after);
		CoordinatePurgeSweepIntegrationTest.seedExpiredPresences(jdbc, 1, CUTOFF);
		CoordinatePurgeSweepIntegrationTest.seedExpiredOrigins(jdbc, 1, CUTOFF);
		List<String> coordinates = coordinateRows();
		assertThat(coordinates).hasSize(2);

		assertThat(worker.processBatch(new BatchCommand(10, 1))).isEqualTo(new BatchResult(1, 1, false, null));

		assertThat(usageTimes(subject)).containsExactly(CUTOFF, after);
		assertThat(coordinateRows()).isEqualTo(coordinates);
	}

	private void append(long subject, Instant at) {
		records.append(new LocationUsageRecord(subject, Operation.UPDATE, at));
	}

	private List<Instant> usageTimes(long subject) {
		String sql = "SELECT used_at FROM location_usage_record WHERE subject_user_id = ? ORDER BY used_at";
		return observer.queryForList(sql, OffsetDateTime.class, subject).stream()
				.map(OffsetDateTime::toInstant).toList();
	}

	private List<String> coordinateRows() {
		return observer.queryForList("""
				SELECT md5(row_to_json(p)::text) FROM active_user_presence p
				UNION ALL SELECT md5(row_to_json(a)::text) FROM post_audience a ORDER BY 1
				""", String.class);
	}

	@Test
	@DisplayName("INT-008: 시각·id 순으로 회차당 두 배치까지만 파기하고 다음 회차에서 나머지만 처리한다")
	void resumesOrderedBacklogAfterCap() {
		append(5, CUTOFF.minusSeconds(1));
		append(1, CUTOFF.minusSeconds(2));
		append(2, CUTOFF.minusSeconds(2));
		append(3, CUTOFF.minusSeconds(2));
		append(4, CUTOFF.minusSeconds(2));
		append(6, CUTOFF.minusSeconds(2));
		append(7, CUTOFF);
		BatchCommand command = new BatchCommand(2, 2);

		assertThat(worker.processBatch(command)).isEqualTo(new BatchResult(4, 2, true, null));
		assertThat(subjects()).containsExactly(5L, 6L, 7L);
		assertThat(worker.processBatch(command)).isEqualTo(new BatchResult(2, 2, false, null));
		assertThat(subjects()).containsExactly(7L);
	}

	@Test
	@DisplayName("INT-008: 잠긴 만료 행은 건너뛰고 잠금 해제 뒤 다음 회차에서 파기한다")
	void skipsLockedRowUntilNextSweep(@Autowired DataSource source) throws Exception {
		append(1, CUTOFF.minusSeconds(2));
		append(2, CUTOFF.minusSeconds(1));
		append(3, CUTOFF);
		BatchCommand command = new BatchCommand(2, 1);
		try (var connection = source.getConnection(); var lock = connection.createStatement()) {
			connection.setAutoCommit(false);
			String sql = "SELECT id FROM location_usage_record WHERE subject_user_id = 1 FOR UPDATE";
			try (var rows = lock.executeQuery(sql)) {
				assertThat(rows.next()).isTrue();
				assertThat(worker.processBatch(command)).isEqualTo(new BatchResult(1, 1, false, null));
				assertThat(subjects()).containsExactly(1L, 3L);
			} finally {
				connection.rollback();
			}
		}
		assertThat(worker.processBatch(command)).isEqualTo(new BatchResult(1, 1, false, null));
		assertThat(subjects()).containsExactly(3L);
	}

	private List<Long> subjects() {
		return observer.queryForList("SELECT subject_user_id FROM location_usage_record ORDER BY id", Long.class);
	}

	@Test
	@DisplayName("INT-008: 두 인스턴스가 한 배치씩 경쟁해도 만료 행 세 개를 중복 없이 파기한다")
	void competingWorkersShareExpiredRows(@Autowired Clock clock) throws Exception {
		seedBacklog(3);
		var other = new LocationUsagePurgeSweepWorker(records, clock);
		var start = new CyclicBarrier(2);
		var command = new BatchCommand(2, 1);
		try (var pool = Executors.newFixedThreadPool(2)) {
			var first = pool.submit(() -> {
				start.await(10, TimeUnit.SECONDS);
				return worker.processBatch(command);
			});
			var second = pool.submit(() -> {
				start.await(10, TimeUnit.SECONDS);
				return other.processBatch(command);
			});
			assertThat(List.of(first.get(15, TimeUnit.SECONDS), second.get(15, TimeUnit.SECONDS)))
					.containsExactlyInAnyOrder(new BatchResult(2, 1, true, null), new BatchResult(1, 1, false, null));
		}
		assertThat(subjects()).containsExactly(4L);
	}

	@Test
	@DisplayName("INT-008: 둘째 배치 삭제 실패 시 첫 커밋은 유지하고 실패 원인 제거 후 만료 행만 다시 파기한다")
	void preservesCommittedBatchAndRetriesRolledBackBatch() {
		seedBacklog(5);
		BatchCommand command = new BatchCommand(2, 3);
		jdbc.execute("CREATE TABLE purge_blocker (record_id bigint REFERENCES location_usage_record(id))");
		try {
			jdbc.update("INSERT INTO purge_blocker SELECT id FROM location_usage_record WHERE subject_user_id = 4");

			BatchResult failed = worker.processBatch(command);

			assertThat(failed.failed()).isTrue();
			assertThat(failed.purged()).isEqualTo(2);
			assertThat(failed.batches()).isOne();
			assertThat(failed.capped()).isFalse();
			assertThat(subjects()).containsExactly(3L, 4L, 5L, 6L);
		} finally {
			jdbc.execute("DROP TABLE purge_blocker");
		}
		assertThat(worker.processBatch(command)).isEqualTo(new BatchResult(3, 2, false, null));
		assertThat(subjects()).containsExactly(6L);
	}

	private void seedBacklog(int expired) {
		for (int subject = 1; subject <= expired; subject++) {
			append(subject, CUTOFF.minusSeconds(1));
		}
		append(expired + 1, CUTOFF);
	}

	@Test
	@DisplayName("INT-009: 빈 DB와 V41 업그레이드의 V42 구조가 같고 재실행 후에도 NULL과 신규 제공받는 자가 공존한다")
	void upgradesOnceWithSameContractAsFreshDatabase() {
		List<String> expected;
		try (var database = CoordinateEncryptionTestFixture.database()) {
			var fresh = database.flyway(null);
			assertThat(fresh.migrate().migrationsExecuted).isEqualTo(44);
			expected = catalog(database.jdbc());
			assertThat(expected).hasSize(15);
			assertThat(fresh.migrate().migrationsExecuted).isZero();
			assertThat(catalog(database.jdbc())).isEqualTo(expected);
		}
		try (var database = CoordinateEncryptionTestFixture.database()) {
			var upgraded = database.jdbc();
			assertThat(database.flyway("41").migrate().migrationsExecuted).isEqualTo(41);
			var latest = database.flyway(null);
			assertThat(latest.migrate().migrationsExecuted).isEqualTo(3);
			assertThat(catalog(upgraded)).isEqualTo(expected);
			upgraded.update("""
					INSERT INTO location_usage_record
						(subject_user_id, acquisition_source, service_name, operation_code, provided_to, used_at)
					VALUES (1, 'DEVICE', 'Qello 방향 글 전달', 'UPDATE', NULL, '2026-01-01'),
					       (2, 'DEVICE', 'Qello 방향 글 전달', 'MATCH', 'fixture', '2026-01-02')
					""");

			latest.validate();
			assertThat(latest.migrate().migrationsExecuted).isZero();
			assertThat(catalog(upgraded)).isEqualTo(expected);
			assertThat(upgraded.queryForList("SELECT provided_to FROM location_usage_record ORDER BY id", String.class))
					.containsExactly(null, "fixture");
		}
	}

	private List<String> catalog(JdbcTemplate database) {
		// 열 7개, PK와 CHECK 5개, PK 색인과 파기 색인.
		return database.queryForList("""
				SELECT concat_ws(':', attnum, attname, format_type(atttypid, atttypmod), attnotnull, attidentity)
				FROM pg_attribute WHERE attrelid = 'location_usage_record'::regclass AND attnum > 0 AND NOT attisdropped
				UNION ALL
				SELECT conname || ':' || pg_get_constraintdef(oid)
				FROM pg_constraint WHERE conrelid = 'location_usage_record'::regclass
				UNION ALL
				SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' AND tablename = 'location_usage_record'
				ORDER BY 1
				""", String.class);
	}
}
