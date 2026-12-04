package com.dnd.qello.scheduling.adapter;

import java.time.Clock;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.CoordinatePurgeResult;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.TargetResult;
import com.dnd.qello.scheduling.config.CoordinatePurgeSweepProperties;
import com.dnd.qello.scheduling.observability.WorkerMetrics;
import com.dnd.qello.scheduling.observability.WorkerMetrics.Outcome;
import com.dnd.qello.scheduling.observability.WorkerMetrics.WorkerName;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "qello.worker.scheduling", name = {"enabled",
		"coordinate-purge-sweep.enabled"}, havingValue = "true")
public class CoordinatePurgeSweepScheduledAdapter {
	private final CoordinatePurgeSweepWorker worker;
	private final CoordinatePurgeSweepProperties properties;
	private final Clock clock;
	private final WorkerMetrics metrics;

	@Scheduled(fixedDelayString = "${qello.worker.scheduling.coordinate-purge-sweep.fixed-delay}")
	void runOnce() {
		try {
			CoordinatePurgeResult result = worker.processBatch(new CoordinatePurgeSweepWorker.BatchCommand(
					properties.batchSize(), properties.maxBatchesPerRun(), clock.instant()));
			record(WorkerName.COORDINATE_PURGE_PRESENCE, result.presences());
			record(WorkerName.COORDINATE_PURGE_ORIGIN, result.origins());
		} catch (RuntimeException failure) {
			metrics.recordOutcome(WorkerName.COORDINATE_PURGE_PRESENCE, Outcome.BATCH_FAILED, 1);
			metrics.recordOutcome(WorkerName.COORDINATE_PURGE_ORIGIN, Outcome.BATCH_FAILED, 1);
			throw failure;
		}
	}

	private void record(WorkerName worker, TargetResult result) {
		metrics.recordOutcome(worker, Outcome.PURGED, result.purged());
		metrics.recordOutcome(worker, Outcome.CAPPED, result.capped() ? 1 : 0);
		metrics.recordOutcome(worker, Outcome.FAILED, result.failed() ? 1 : 0);
	}
}
