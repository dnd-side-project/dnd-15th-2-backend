/**
 * Created at: 2026-12-03T18:14:02Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-UNIT-006, UNIT-008
 */
package com.dnd.qello.scheduling.adapter;

import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.Scheduled;

import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.BatchCommand;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.CoordinatePurgeResult;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.TargetResult;
import com.dnd.qello.scheduling.config.CoordinatePurgeSweepProperties;
import com.dnd.qello.scheduling.observability.WorkerMetrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;

class CoordinatePurgeSweepScheduledAdapterTest {

	private static final Instant NOW = Instant.parse("2026-12-04T03:00:00Z");
	private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
	private static final CoordinatePurgeSweepProperties PROPERTIES = new CoordinatePurgeSweepProperties(true,
			Duration.ofMinutes(1), 500, 20);

	@Test
	@DisplayName("UNIT-006: 설정값과 현재 시각으로 실행하고 대상별 purged·capped·failed 지표를 기록한다")
	void runsConfiguredCommandAndRecordsMetrics() {
		CoordinatePurgeSweepWorker worker = mock(CoordinatePurgeSweepWorker.class);
		when(worker.processBatch(any())).thenReturn(new CoordinatePurgeResult(
				new TargetResult(1_000, 2, true, null), new TargetResult(3, 1, false, "DataAccessException")));
		SimpleMeterRegistry registry = new SimpleMeterRegistry();

		new CoordinatePurgeSweepScheduledAdapter(worker, PROPERTIES, CLOCK, new WorkerMetrics(registry)).runOnce();

		ArgumentCaptor<BatchCommand> command = ArgumentCaptor.forClass(BatchCommand.class);
		verify(worker).processBatch(command.capture());
		assertThat(command.getValue()).isEqualTo(new BatchCommand(500, 20, NOW));
		assertThat(outcome(registry, "coordinate_purge_presence", "PURGED")).isEqualTo(1_000.0);
		assertThat(outcome(registry, "coordinate_purge_presence", "CAPPED")).isEqualTo(1.0);
		assertThat(outcome(registry, "coordinate_purge_presence", "FAILED")).isZero();
		assertThat(outcome(registry, "coordinate_purge_origin", "PURGED")).isEqualTo(3.0);
		assertThat(outcome(registry, "coordinate_purge_origin", "CAPPED")).isZero();
		assertThat(outcome(registry, "coordinate_purge_origin", "FAILED")).isEqualTo(1.0);
	}

	@Test
	@DisplayName("UNIT-006: worker 예외는 두 대상의 BATCH_FAILED로 기록하고 그대로 던진다")
	void recordsBatchFailureAndRethrows() {
		CoordinatePurgeSweepWorker worker = mock(CoordinatePurgeSweepWorker.class);
		IllegalStateException failure = new IllegalStateException("boom");
		when(worker.processBatch(any())).thenThrow(failure);
		SimpleMeterRegistry registry = new SimpleMeterRegistry();
		var adapter = new CoordinatePurgeSweepScheduledAdapter(worker, PROPERTIES, CLOCK, new WorkerMetrics(registry));

		assertThatThrownBy(adapter::runOnce).isSameAs(failure);
		assertThat(outcome(registry, "coordinate_purge_presence", "BATCH_FAILED")).isEqualTo(1.0);
		assertThat(outcome(registry, "coordinate_purge_origin", "BATCH_FAILED")).isEqualTo(1.0);
	}

	@Test
	@DisplayName("UNIT-006: runOnce는 coordinate-purge-sweep.fixed-delay 설정으로 주기 실행된다")
	void scheduledWithConfiguredFixedDelay() throws NoSuchMethodException {
		Method runOnce = CoordinatePurgeSweepScheduledAdapter.class.getDeclaredMethod("runOnce");

		assertThat(runOnce.getAnnotation(Scheduled.class).fixedDelayString())
				.isEqualTo("${qello.worker.scheduling.coordinate-purge-sweep.fixed-delay}");
	}

	@Test
	@DisplayName("UNIT-008: 켜진 설정만 fixedDelay·batchSize·maxBatchesPerRun을 검증한다")
	void validatesOnlyEnabledSettings() {
		assertThatThrownBy(() -> new CoordinatePurgeSweepProperties(true, null, 500, 20))
				.hasMessageContaining("coordinate-purge-sweep.fixedDelay");
		assertThatThrownBy(() -> new CoordinatePurgeSweepProperties(true, Duration.ZERO, 500, 20))
				.hasMessageContaining("coordinate-purge-sweep.fixedDelay");
		assertThatThrownBy(() -> new CoordinatePurgeSweepProperties(true, Duration.ofMinutes(1), 0, 20))
				.hasMessageContaining("coordinate-purge-sweep.batchSize");
		assertThatThrownBy(() -> new CoordinatePurgeSweepProperties(true, Duration.ofMinutes(1), 500, 0))
				.hasMessageContaining("coordinate-purge-sweep.maxBatchesPerRun");
		assertThat(new CoordinatePurgeSweepProperties(false, null, 0, 0).enabled()).isFalse();
	}

	@Test
	@DisplayName("UNIT-008: 전역 scheduling과 coordinate-purge-sweep이 모두 켜져야 adapter bean이 생긴다")
	void registersAdapterOnlyWhenBothFlagsAreOn() {
		ApplicationContextRunner runner = new ApplicationContextRunner()
				.withUserConfiguration(AdapterTestConfiguration.class, CoordinatePurgeSweepScheduledAdapter.class)
				.withPropertyValues("qello.worker.scheduling.coordinate-purge-sweep.fixed-delay=PT1M",
						"qello.worker.scheduling.coordinate-purge-sweep.batch-size=500",
						"qello.worker.scheduling.coordinate-purge-sweep.max-batches-per-run=20");

		runner.withPropertyValues("qello.worker.scheduling.enabled=true",
				"qello.worker.scheduling.coordinate-purge-sweep.enabled=true")
				.run(context -> assertThat(context).hasSingleBean(CoordinatePurgeSweepScheduledAdapter.class));
		runner.withPropertyValues("qello.worker.scheduling.enabled=false",
				"qello.worker.scheduling.coordinate-purge-sweep.enabled=true")
				.run(context -> assertThat(context).doesNotHaveBean(CoordinatePurgeSweepScheduledAdapter.class));
		runner.withPropertyValues("qello.worker.scheduling.enabled=true",
				"qello.worker.scheduling.coordinate-purge-sweep.enabled=false")
				.run(context -> assertThat(context).doesNotHaveBean(CoordinatePurgeSweepScheduledAdapter.class));
	}

	private static double outcome(SimpleMeterRegistry registry, String worker, String outcome) {
		Counter counter = registry.find(WorkerMetrics.OUTCOME_TOTAL).tags("worker", worker, "outcome", outcome)
				.counter();
		return counter == null ? 0.0 : counter.count();
	}

	// @Configuration을 붙이지 않는다. scheduling 패키지를 component scan하는 다른 테스트에 이 bean이 섞이지
	// 않도록
	// withUserConfiguration으로만 등록하는 lite 설정으로 둔다.
	@EnableConfigurationProperties(CoordinatePurgeSweepProperties.class)
	static class AdapterTestConfiguration {
		@Bean
		CoordinatePurgeSweepWorker coordinatePurgeSweepWorker() {
			return mock(CoordinatePurgeSweepWorker.class);
		}

		@Bean
		Clock clock() {
			return CLOCK;
		}

		@Bean
		WorkerMetrics workerMetrics() {
			return new WorkerMetrics(new SimpleMeterRegistry());
		}
	}
}
