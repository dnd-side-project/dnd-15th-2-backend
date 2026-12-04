/**
 * Created at: 2026-12-03T18:14:02Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-UNIT-007
 */
package com.dnd.qello.direction.gate;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;

class CoordinatePurgeRequirementTest {

	private static final String TRACEABLE_REFERENCE = "LBS-REGISTRATION-FIXTURE-0001";

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(LocationCollectionGate.class, CoordinatePurgeRequirement.class)
			.withPropertyValues("qello.location.collection.lbs-registration-reference=" + TRACEABLE_REFERENCE);

	@Test
	@DisplayName("UNIT-007: 운영 프로필에서 수집을 켜고 전역 scheduling이나 파기 sweep이 꺼져 있으면 기동하지 않는다")
	void rejectsCollectionWithoutPurgeInProduction() {
		for (String[] flags : new String[][]{{"false", "true"}, {"true", "false"}, {"false", "false"}}) {
			runner.withPropertyValues("qello.location.collection.enabled=true",
					"qello.worker.scheduling.enabled=" + flags[0],
					"qello.worker.scheduling.coordinate-purge-sweep.enabled=" + flags[1])
					.run(context -> {
						assertThat(context).hasFailed();
						assertThat(context.getStartupFailure()).rootCause()
								.isInstanceOf(IllegalStateException.class)
								.hasMessageContaining("qello.worker.scheduling.enabled")
								.hasMessageContaining("qello.worker.scheduling.coordinate-purge-sweep.enabled")
								.hasMessageNotContaining(TRACEABLE_REFERENCE);
					});
		}
	}

	@Test
	@DisplayName("UNIT-007: 설정이 빠져 있으면 꺼진 것으로 보고 기동하지 않는다")
	void treatsMissingFlagsAsDisabled() {
		runner.withPropertyValues("qello.location.collection.enabled=true")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("UNIT-007: dev 프로필도 수집을 켜면 파기 sweep이 필요하다")
	void devProfileRequiresPurge() {
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
				.withPropertyValues("qello.location.collection.enabled=true", "qello.worker.scheduling.enabled=true")
				.run(context -> assertThat(context).hasFailed());
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
				.withPropertyValues("qello.location.collection.enabled=true", "qello.worker.scheduling.enabled=true",
						"qello.worker.scheduling.coordinate-purge-sweep.enabled=true")
				.run(context -> assertThat(context).hasNotFailed());
	}

	@Test
	@DisplayName("UNIT-007: 두 설정이 켜져 있거나 수집이 꺼져 있거나 local·test 프로필이면 기동한다")
	void startsWhenPurgeIsGuaranteedOrExempt() {
		runner.withPropertyValues("qello.location.collection.enabled=true", "qello.worker.scheduling.enabled=true",
				"qello.worker.scheduling.coordinate-purge-sweep.enabled=true")
				.run(context -> assertThat(context).hasNotFailed());
		runner.withPropertyValues("qello.location.collection.enabled=false")
				.run(context -> assertThat(context).hasNotFailed());
		for (String profile : new String[]{"local", "test"}) {
			runner.withInitializer(context -> context.getEnvironment().setActiveProfiles(profile))
					.withPropertyValues("qello.location.collection.enabled=true")
					.run(context -> assertThat(context).as(profile).hasNotFailed());
		}
	}
}
