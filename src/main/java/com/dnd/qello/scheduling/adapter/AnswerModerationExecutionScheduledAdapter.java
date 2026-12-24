package com.dnd.qello.scheduling.adapter;

import java.time.Clock;
import java.time.Instant;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.dnd.qello.filtering.moderation.AnswerModerationExecutionWorker;
import com.dnd.qello.scheduling.WorkerInstanceIdentity;
import com.dnd.qello.scheduling.config.WorkerSchedulingProperties;
import com.dnd.qello.scheduling.observability.WorkerMetrics;
import com.dnd.qello.scheduling.observability.WorkerMetrics.Outcome;
import com.dnd.qello.scheduling.observability.WorkerMetrics.WorkerName;

// 전역 스케줄링이 켜져 있을 때 execution·deadline·verdict를 한 플래그로
// 함께 활성화한다(부분 활성화 금지, #204).
@Component
@ConditionalOnProperty(prefix = "qello.worker.scheduling", name = {"enabled",
		"answer-moderation.enabled"}, havingValue = "true")
public class AnswerModerationExecutionScheduledAdapter {
	private final AnswerModerationExecutionWorker worker;
	private final WorkerSchedulingProperties.ClaimSettings settings;
	private final WorkerInstanceIdentity identity;
	private final Clock clock;
	private final WorkerMetrics metrics;

	public AnswerModerationExecutionScheduledAdapter(AnswerModerationExecutionWorker worker,
			WorkerSchedulingProperties properties, WorkerInstanceIdentity identity, Clock clock,
			WorkerMetrics metrics) {
		this.worker = worker;
		this.settings = properties.answerModeration().execution();
		this.identity = identity;
		this.clock = clock;
		this.metrics = metrics;
	}

	@Scheduled(fixedDelayString = "${qello.worker.scheduling.answer-moderation.execution.fixed-delay}")
	void runOnce() {
		try {
			Instant at = clock.instant();
			var result = worker.processBatch(new AnswerModerationExecutionWorker.BatchCommand(
					settings.batchSize(), identity.owner(), at, at.plus(settings.leaseDuration())));
			metrics.recordClaimed(WorkerName.ANSWER_MODERATION_EXECUTION, result.claimed());
			result.outcomes()
					.forEach(outcome -> metrics.recordOutcome(WorkerName.ANSWER_MODERATION_EXECUTION, map(outcome), 1));
		} catch (RuntimeException failure) {
			metrics.recordOutcome(WorkerName.ANSWER_MODERATION_EXECUTION, Outcome.BATCH_FAILED, 1);
			throw failure;
		}
	}

	private Outcome map(AnswerModerationExecutionWorker.Outcome outcome) {
		return switch (outcome) {
			case RESOLVED -> Outcome.PROCESSED;
			case SKIPPED_NOT_ELIGIBLE -> Outcome.INELIGIBLE;
			case RETRY_SCHEDULED -> Outcome.RETRY_SCHEDULED;
			case RETRY_EXHAUSTED -> Outcome.DEAD;
			case RETRY_DEFERRED_BY_GATE -> Outcome.RETRYABLE;
			case JOB_NOT_FOUND -> Outcome.FAILED;
			case STALE_LEASE -> Outcome.STALE_LEASE;
		};
	}
}
