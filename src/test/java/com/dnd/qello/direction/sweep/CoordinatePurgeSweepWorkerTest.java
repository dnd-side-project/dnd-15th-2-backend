/**
 * Created at: 2026-12-03T18:14:02Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-UNIT-001 through UNIT-005
 */
package com.dnd.qello.direction.sweep;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;

import com.dnd.qello.direction.error.DirectionErrorCode;
import com.dnd.qello.direction.error.DirectionException;
import com.dnd.qello.direction.repository.CoordinatePurgeRepository;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.BatchCommand;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.CoordinatePurgeResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;

class CoordinatePurgeSweepWorkerTest {

	private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");
	private static final String COORDINATE_TEXT = "37.5665123,126.9780456";

	private Logger workerLogger;
	private ListAppender<ILoggingEvent> logAppender;

	@BeforeEach
	void attachLogAppender() {
		workerLogger = (Logger) LoggerFactory.getLogger(CoordinatePurgeSweepWorker.class);
		logAppender = new ListAppender<>();
		logAppender.start();
		workerLogger.addAppender(logAppender);
	}

	@AfterEach
	void detachLogAppender() {
		workerLogger.detachAppender(logAppender);
	}

	@Test
	@DisplayName("UNIT-001: batch가 가득 차면 다음 batch를 이어 처리하고 덜 찬 batch에서 멈춘다")
	void drainsUntilShortBatch() {
		StubRepository repository = new StubRepository(List.of(500, 500, 120), List.of(500, 3));

		CoordinatePurgeResult result = worker(repository).processBatch(new BatchCommand(500, 20, NOW));

		assertThat(repository.presenceCalls).containsExactly(NOW, NOW, NOW);
		assertThat(repository.originCalls).containsExactly(NOW, NOW);
		assertThat(repository.limits).containsOnly(500);
		assertThat(result.presences().purged()).isEqualTo(1_120);
		assertThat(result.presences().batches()).isEqualTo(3);
		assertThat(result.presences().capped()).isFalse();
		assertThat(result.origins().purged()).isEqualTo(503);
		assertThat(result.origins().capped()).isFalse();
		assertThat(logAppender.list).singleElement()
				.satisfies(event -> assertThat(event.getLevel()).isEqualTo(Level.INFO));
	}

	@Test
	@DisplayName("UNIT-002: 실행당 batch 수 상한에 걸리면 멈추고 capped를 WARN 요약 한 줄로 남긴다")
	void stopsAtBatchCap() {
		StubRepository repository = new StubRepository(List.of(500, 500, 500), List.of(500, 500, 500));

		CoordinatePurgeResult result = worker(repository).processBatch(new BatchCommand(500, 2, NOW));

		assertThat(repository.presenceCalls).hasSize(2);
		assertThat(repository.originCalls).hasSize(2);
		assertThat(result.presences().capped()).isTrue();
		assertThat(result.origins().capped()).isTrue();
		assertThat(result.presences().purged()).isEqualTo(1_000);
		assertThat(logAppender.list).singleElement()
				.satisfies(event -> assertThat(event.getLevel()).isEqualTo(Level.WARN));
	}

	@Test
	@DisplayName("UNIT-003: presence 파기가 실패해도 원점 파기는 계속하고 실패 유형만 결과에 남긴다")
	void isolatesTargetFailure() {
		StubRepository repository = new StubRepository(List.of(500), List.of(7));
		repository.presenceFailureAfter = 1;

		CoordinatePurgeResult result = worker(repository).processBatch(new BatchCommand(500, 20, NOW));

		assertThat(result.presences().failed()).isTrue();
		assertThat(result.presences().purged()).isEqualTo(500);
		assertThat(result.presences().failureType()).isEqualTo("DataIntegrityViolationException");
		assertThat(result.origins().failed()).isFalse();
		assertThat(result.origins().purged()).isEqualTo(7);
		assertThat(logAppender.list).singleElement()
				.satisfies(event -> assertThat(event.getLevel()).isEqualTo(Level.WARN));
	}

	@Test
	@DisplayName("UNIT-004: 예외 메시지에 좌표가 있어도 로그에는 좌표·예외 메시지·stack trace를 남기지 않는다")
	void keepsCoordinatesOutOfLogs() {
		StubRepository repository = new StubRepository(List.of(), List.of());
		repository.presenceFailureAfter = 0;
		repository.originFailureAfter = 0;

		worker(repository).processBatch(new BatchCommand(500, 20, NOW));

		assertThat(logAppender.list).singleElement().satisfies(event -> {
			assertThat(event.getFormattedMessage()).doesNotContain(COORDINATE_TEXT).doesNotContain("37.5665")
					.contains("presenceFailure=DataIntegrityViolationException");
			assertThat(event.getThrowableProxy()).isNull();
			assertThat(Arrays.toString(event.getArgumentArray())).doesNotContain(COORDINATE_TEXT);
		});
	}

	@Test
	@DisplayName("UNIT-005: 잘못된 명령은 거부하고 at이 없으면 Clock 시각 하나를 두 대상에 넘긴다")
	void validatesCommandAndResolvesClock() {
		assertThatThrownBy(() -> new BatchCommand(0, 20, NOW)).isInstanceOf(DirectionException.class)
				.extracting("errorCode").isEqualTo(DirectionErrorCode.INVALID_VALUE_RANGE);
		assertThatThrownBy(() -> new BatchCommand(500, 0, NOW)).isInstanceOf(DirectionException.class)
				.extracting("errorCode").isEqualTo(DirectionErrorCode.INVALID_VALUE_RANGE);
		StubRepository repository = new StubRepository(List.of(0), List.of(0));
		CoordinatePurgeSweepWorker worker = worker(repository);
		assertThatThrownBy(() -> worker.processBatch(null)).isInstanceOf(DirectionException.class)
				.extracting("errorCode").isEqualTo(DirectionErrorCode.REQUIRED_VALUE_MISSING);

		worker.processBatch(new BatchCommand(500, 20, null));

		assertThat(repository.presenceCalls).containsExactly(NOW);
		assertThat(repository.originCalls).containsExactly(NOW);
	}

	private static CoordinatePurgeSweepWorker worker(CoordinatePurgeRepository repository) {
		return new CoordinatePurgeSweepWorker(repository, Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private static final class StubRepository implements CoordinatePurgeRepository {
		private final Deque<Integer> presenceCounts;
		private final Deque<Integer> originCounts;
		private final List<Instant> presenceCalls = new ArrayList<>();
		private final List<Instant> originCalls = new ArrayList<>();
		private final List<Integer> limits = new ArrayList<>();
		private int presenceFailureAfter = -1;
		private int originFailureAfter = -1;

		private StubRepository(List<Integer> presenceCounts, List<Integer> originCounts) {
			this.presenceCounts = new ArrayDeque<>(presenceCounts);
			this.originCounts = new ArrayDeque<>(originCounts);
		}

		@Override
		public int deleteExpiredPresences(Instant at, int limit) {
			if (presenceCalls.size() == presenceFailureAfter) {
				throw new DataIntegrityViolationException("Failing row contains (" + COORDINATE_TEXT + ")");
			}
			presenceCalls.add(at);
			limits.add(limit);
			return presenceCounts.isEmpty() ? 0 : presenceCounts.pop();
		}

		@Override
		public int clearExpiredPostOrigins(Instant at, int limit) {
			if (originCalls.size() == originFailureAfter) {
				throw new DataIntegrityViolationException("Failing row contains (" + COORDINATE_TEXT + ")");
			}
			originCalls.add(at);
			limits.add(limit);
			return originCounts.isEmpty() ? 0 : originCounts.pop();
		}
	}
}
