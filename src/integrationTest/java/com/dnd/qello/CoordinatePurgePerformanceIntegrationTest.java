/**
 * Created at: 2026-12-03T18:17:56Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-PERF-001
 */
package com.dnd.qello;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.BatchCommand;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.CoordinatePurgeResult;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 운영 설정(batch 500, 실행당 20 batch)으로 한 번 실행할 때 걸리는 시간을 잰다. 판정 기준이 아니라 최대 잔존 시간
 * 계산의 참고값이다. {@code check}에 포함되지 않도록 {@code performanceTest} 태스크에서만 돈다.
 */
@Tag("performance")
@SpringBootTest
@ActiveProfiles("test")
class CoordinatePurgePerformanceIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Instant AT = CoordinatePurgeSweepIntegrationTest.AT;
	private static final int EXPIRED = 10_000;
	private static final int LIVE = 10_000;
	private static final int RUNS = 5;

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private CoordinatePurgeSweepWorker worker;

	@Test
	@DisplayName("PERF-001: 만료 10,000건과 만료 전 10,000건에서 운영 설정 1회 실행 시간을 잰다")
	void measuresSingleRun() {
		List<Long> elapsedMillis = new ArrayList<>();
		for (int run = 1; run <= RUNS; run++) {
			CoordinatePurgeSweepIntegrationTest.resetCoordinateTables(jdbc);
			CoordinatePurgeSweepIntegrationTest.seedExpiredPresences(jdbc, EXPIRED, AT.minusSeconds(1));
			CoordinatePurgeSweepIntegrationTest.seedExpiredPresences(jdbc, LIVE, AT.plusSeconds(3_600));
			CoordinatePurgeSweepIntegrationTest.seedExpiredOrigins(jdbc, EXPIRED, AT.minusSeconds(1));
			CoordinatePurgeSweepIntegrationTest.seedExpiredOrigins(jdbc, LIVE, AT.plusSeconds(3_600));
			jdbc.execute("ANALYZE active_user_presence");
			jdbc.execute("ANALYZE post_audience");
			jdbc.execute("ANALYZE direction_post");

			long started = System.nanoTime();
			CoordinatePurgeResult result = worker.processBatch(new BatchCommand(500, 20, AT));
			long elapsed = Duration.ofNanos(System.nanoTime() - started).toMillis();
			elapsedMillis.add(elapsed);

			assertThat(result.presences().purged()).isEqualTo(EXPIRED);
			assertThat(result.origins().purged()).isEqualTo(EXPIRED);
			assertThat(CoordinatePurgeSweepIntegrationTest.remainingPresences(jdbc)).isEqualTo(LIVE);
			assertThat(CoordinatePurgeSweepIntegrationTest.remainingOrigins(jdbc)).isEqualTo(LIVE);
			System.out.printf(
					"PERF-001 run=%d elapsedMs=%d presenceBatches=%d presenceCapped=%s originBatches=%d originCapped=%s%n",
					run, elapsed, result.presences().batches(), result.presences().capped(),
					result.origins().batches(), result.origins().capped());
		}
		List<Long> sorted = elapsedMillis.stream().sorted().toList();
		System.out.printf("PERF-001 summary runs=%d medianMs=%d maxMs=%d cpus=%d%n", RUNS, sorted.get(RUNS / 2),
				sorted.get(RUNS - 1), Runtime.getRuntime().availableProcessors());
	}
}
