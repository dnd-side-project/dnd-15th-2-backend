package com.dnd.qello.direction.gate;

import jakarta.annotation.PostConstruct;

import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;

/**
 * 위치를 수집하는 환경에서 정확 좌표 파기 sweep이 반드시 돌게 한다(#395, 위치기반서비스 점검표 C6).
 *
 * <p>
 * 파기는 {@code CoordinatePurgeSweepScheduledAdapter}의 주기 실행에만 의존하고, 이 adapter는 전역
 * worker scheduling과 파기 sweep 설정이 모두 켜져야 등록된다. 둘 중 하나라도 빠진 채 수집을 켜면 신고한 보관 기간을
 * 넘겨 좌표가 남으므로 기동을 거부한다. local·test 프로필은 개발과 자동 테스트용이라 검사하지 않는다.
 * </p>
 */
@Component
@RequiredArgsConstructor
public class CoordinatePurgeRequirement {

	private static final Profiles EXEMPT_PROFILES = Profiles.of("local", "test");
	static final String SCHEDULING_ENABLED = "qello.worker.scheduling.enabled";
	static final String PURGE_ENABLED = "qello.worker.scheduling.coordinate-purge-sweep.enabled";

	private final LocationCollectionGateProperties collectionProperties;
	private final Environment environment;

	@PostConstruct
	void verifyPurgeScheduled() {
		if (!collectionProperties.enabled() || environment.acceptsProfiles(EXEMPT_PROFILES)) {
			return;
		}
		// scheduling 패키지의 설정 bean은 전역 scheduling이 꺼지면 생기지 않으므로 Environment에서 직접 읽는다.
		boolean schedulingEnabled = environment.getProperty(SCHEDULING_ENABLED, Boolean.class, false);
		boolean purgeEnabled = environment.getProperty(PURGE_ENABLED, Boolean.class, false);
		if (!schedulingEnabled || !purgeEnabled) {
			throw new IllegalStateException("위치 수집을 켜려면 " + SCHEDULING_ENABLED + "와 " + PURGE_ENABLED
					+ "가 모두 true여야 합니다. 정확 좌표 파기(docs/location-collection-gate.md)가 이 주기 작업에 의존합니다.");
		}
	}
}
