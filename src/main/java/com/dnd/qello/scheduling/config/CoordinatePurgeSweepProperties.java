package com.dnd.qello.scheduling.config;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 정확 좌표 파기 sweep 설정(#395).
 *
 * <p>
 * {@link WorkerSchedulingProperties}의 다른 sweep과 같은 접두사 아래 두지만, 실행당 batch 수 상한이
 * 더 있어 별도 record로 바인딩한다. 전역 {@code qello.worker.scheduling.enabled}와 이 블록의
 * enabled가 모두 true여야 adapter가 등록된다.
 * </p>
 */
@ConfigurationProperties(prefix = "qello.worker.scheduling.coordinate-purge-sweep")
public record CoordinatePurgeSweepProperties(boolean enabled, Duration fixedDelay, int batchSize,
		int maxBatchesPerRun) {

	public CoordinatePurgeSweepProperties {
		if (enabled) {
			if (fixedDelay == null || fixedDelay.isZero() || fixedDelay.isNegative()) {
				throw invalid("fixedDelay", "양수인 기간이어야 합니다");
			}
			if (batchSize <= 0) {
				throw invalid("batchSize", "양수여야 합니다");
			}
			if (maxBatchesPerRun <= 0) {
				throw invalid("maxBatchesPerRun", "양수여야 합니다");
			}
		}
	}

	private static IllegalArgumentException invalid(String field, String reason) {
		return new IllegalArgumentException("qello.worker.scheduling.coordinate-purge-sweep." + field + ": " + reason);
	}
}
