/**
 * Created at: 2026-08-27T14:22:03+09:00
 * Extended at: 2026-09-07T10:20:00+09:00
 * Extended at: 2026-11-21T12:06:21.291Z
 * Source scenario: TEST-PLAN-GH-182-CORE-WORKER-SCHEDULING-UNIT-001 through UNIT-004,
 * TEST-PLAN-GH-204-ANSWER-MODERATION-PRODUCTION-WIRING-UNIT-006
 * Source scenario: TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-UNIT-025 (added 2026-10-09T18:14:46+09:00)
 * Source scenario: TEST-PLAN-GH-366-DEV-WORKER-FCM-UNIT-001
 * Extended at: 2026-12-24T04:39:05Z
 * Source scenario: TEST-PLAN-GH-439-DEV-MODERATION-UNIT-004
 */
package com.dnd.qello.scheduling.config;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.ConfigurationPropertiesAutoConfiguration;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.StandardEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WorkerSchedulingPropertiesTest {

	private static final String PREFIX = "qello.worker.scheduling";
	private static final String[] ENABLED_DIRECTION_MATCHING = {
			PREFIX + ".enabled=true",
			PREFIX + ".pool-size=3",
			PREFIX + ".direction-matching.enabled=true",
			PREFIX + ".direction-matching.fixed-delay=PT0.05S",
			PREFIX + ".direction-matching.batch-size=7",
			PREFIX + ".direction-matching.lease-duration=PT30S",
			PREFIX + ".direction-matching.retry.max-attempts=3",
			PREFIX + ".direction-matching.retry.base-delay=PT1S",
			PREFIX + ".direction-matching.retry.max-delay=PT30S"
	};

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(ConfigurationPropertiesAutoConfiguration.class))
			.withUserConfiguration(WorkerSchedulingPropertiesConfiguration.class);

	@Test
	@DisplayName("GH-366 UNIT-001 / GH-439 UNIT-004: 실제 dev 설정은 매칭·판정·sweep의 수치와 범위를 바인딩한다")
	void devConfigDataBindsApprovedWorkerSettingsAndExclusions() {
		runner.withInitializer(context -> {
			context.getEnvironment().getPropertySources()
					.remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);
			context.getEnvironment().getPropertySources()
					.remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
		})
				.withPropertyValues("spring.profiles.active=dev",
						"spring.config.location=classpath:/application.yml")
				.withInitializer(new ConfigDataApplicationContextInitializer())
				.run(context -> {
					assertThat(context).hasNotFailed();
					WorkerSchedulingProperties properties = context.getBean(WorkerSchedulingProperties.class);
					assertThat(properties.enabled()).isTrue();
					assertThat(properties.poolSize()).isEqualTo(5);
					assertThat(properties.directionMatching()).isEqualTo(
							new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(5), 20,
									Duration.ofMinutes(1), new WorkerSchedulingProperties.OutboxRetrySettings(
											10000, Duration.ofSeconds(5), Duration.ofMinutes(1))));
					List<WorkerSchedulingProperties.OutboxSettings> outboxes = List.of(
							properties.recipientNotificationFanOut(),
							properties.notificationFanOut(), properties.reportResolutionFanOut());
					assertThat(properties.poolSize()).isGreaterThanOrEqualTo(outboxes.size() + 2);
					assertThat(outboxes).allSatisfy(settings -> assertThat(settings).isEqualTo(
							new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(5), 20,
									Duration.ofMinutes(1), new WorkerSchedulingProperties.OutboxRetrySettings(
											5, Duration.ofSeconds(5), Duration.ofMinutes(5)))));
					assertThat(properties.pushDeliveryDispatch()).isEqualTo(
							new WorkerSchedulingProperties.PushSettings(true, Duration.ofSeconds(5), 10,
									Duration.ofMinutes(2), new WorkerSchedulingProperties.PushRetrySettings(
											5, Duration.ofSeconds(10), Duration.ofMinutes(10))));
					assertThat(properties.accountWithdrawalSweep() == null
							|| !properties.accountWithdrawalSweep().enabled())
							.as("account-withdrawal-sweep 제외").isTrue();
					assertDevModerationAndSweeps(properties);
				});
	}

	private static void assertDevModerationAndSweeps(WorkerSchedulingProperties properties) {
		var sweep = new WorkerSchedulingProperties.SweepSettings(true, Duration.ofSeconds(5), 20);
		assertThat(properties.recipientExpirationSweep()).isEqualTo(sweep);
		assertThat(properties.skipConfirmationSweep()).isEqualTo(sweep);
		var claim = new WorkerSchedulingProperties.ClaimSettings(Duration.ofSeconds(5), 3, Duration.ofMinutes(1));
		var scan = new WorkerSchedulingProperties.ScanSettings(Duration.ofSeconds(5), 10);
		assertThat(properties.answerModeration())
				.isEqualTo(new WorkerSchedulingProperties.AnswerModerationSettings(true, claim, scan, claim));
	}

	@Test
	@DisplayName("UNIT-001: global OFF는 worker 수치가 없어도 안전하게 binding된다")
	void disabledSchedulingDoesNotRequireOperationalValues() {
		runner.withPropertyValues(PREFIX + ".enabled=false")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context.getBean(WorkerSchedulingProperties.class).enabled()).isFalse();
				});
	}

	@Test
	@DisplayName("UNIT-002: global ON은 양수 pool size를 요구한다")
	void enabledSchedulingRejectsMissingPoolSize() {
		runner.withPropertyValues(PREFIX + ".enabled=true")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("UNIT-003: enabled Outbox worker는 delay·batch·lease·retry 전부를 요구한다")
	void enabledOutboxWorkerRejectsMissingLeaseAndRetry() {
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".direction-matching.enabled=true",
				PREFIX + ".direction-matching.fixed-delay=PT1S",
				PREFIX + ".direction-matching.batch-size=1")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("UNIT-004: 일곱 worker의 서로 다른 설정은 이름에 맞는 worker에 binding된다")
	void bindsDistinctSettingsWithoutExchangingWorkers() {
		runner.withPropertyValues(
				ENABLED_DIRECTION_MATCHING)
				.withPropertyValues(distinctWorkerSettings())
				.run(context -> {
					assertThat(context).hasNotFailed();
					WorkerSchedulingProperties properties = context.getBean(WorkerSchedulingProperties.class);

					assertOutboxWorkerSettings(properties);
					assertSweepAndPushWorkerSettings(properties);
				});
	}

	// UNIT-004의 입력. 메서드 길이 제한(QELLO-JAVA-SIZE-001) 때문에 binding 단언과 나눴다(#337).
	private static String[] distinctWorkerSettings() {
		return new String[]{
				PREFIX + ".recipient-notification-fan-out.enabled=true",
				PREFIX + ".recipient-notification-fan-out.fixed-delay=PT0.06S",
				PREFIX + ".recipient-notification-fan-out.batch-size=8",
				PREFIX + ".recipient-notification-fan-out.lease-duration=PT31S",
				PREFIX + ".recipient-notification-fan-out.retry.max-attempts=4",
				PREFIX + ".recipient-notification-fan-out.retry.base-delay=PT2S",
				PREFIX + ".recipient-notification-fan-out.retry.max-delay=PT31S",
				PREFIX + ".notification-fan-out.enabled=true",
				PREFIX + ".notification-fan-out.fixed-delay=PT0.07S",
				PREFIX + ".notification-fan-out.batch-size=9",
				PREFIX + ".notification-fan-out.lease-duration=PT32S",
				PREFIX + ".notification-fan-out.retry.max-attempts=5",
				PREFIX + ".notification-fan-out.retry.base-delay=PT3S",
				PREFIX + ".notification-fan-out.retry.max-delay=PT32S",
				PREFIX + ".report-resolution-fan-out.enabled=true",
				PREFIX + ".report-resolution-fan-out.fixed-delay=PT0.08S",
				PREFIX + ".report-resolution-fan-out.batch-size=10",
				PREFIX + ".report-resolution-fan-out.lease-duration=PT33S",
				PREFIX + ".report-resolution-fan-out.retry.max-attempts=6",
				PREFIX + ".report-resolution-fan-out.retry.base-delay=PT4S",
				PREFIX + ".report-resolution-fan-out.retry.max-delay=PT33S",
				PREFIX + ".recipient-expiration-sweep.enabled=true",
				PREFIX + ".recipient-expiration-sweep.fixed-delay=PT0.09S",
				PREFIX + ".recipient-expiration-sweep.batch-size=11",
				PREFIX + ".skip-confirmation-sweep.enabled=true",
				PREFIX + ".skip-confirmation-sweep.fixed-delay=PT0.1S",
				PREFIX + ".skip-confirmation-sweep.batch-size=12",
				PREFIX + ".push-delivery-dispatch.enabled=true",
				PREFIX + ".push-delivery-dispatch.fixed-delay=PT0.11S",
				PREFIX + ".push-delivery-dispatch.batch-size=13",
				PREFIX + ".push-delivery-dispatch.lease-duration=PT34S",
				PREFIX + ".push-delivery-dispatch.retry.max-attempts=7",
				PREFIX + ".push-delivery-dispatch.retry.base-backoff=PT5S",
				PREFIX + ".push-delivery-dispatch.retry.backoff-cap=PT34S"
		};
	}

	private static void assertOutboxWorkerSettings(WorkerSchedulingProperties properties) {
		assertThat(properties.poolSize()).isEqualTo(3);
		assertThat(properties.directionMatching().fixedDelay()).isEqualTo(Duration.ofMillis(50));
		assertThat(properties.directionMatching().batchSize()).isEqualTo(7);
		assertThat(properties.directionMatching().leaseDuration()).isEqualTo(Duration.ofSeconds(30));
		assertThat(properties.directionMatching().retry().maxAttempts()).isEqualTo(3);
		assertThat(properties.directionMatching().retry().baseDelay()).isEqualTo(Duration.ofSeconds(1));
		assertThat(properties.directionMatching().retry().maxDelay()).isEqualTo(Duration.ofSeconds(30));

		assertThat(properties.recipientNotificationFanOut().fixedDelay()).isEqualTo(Duration.ofMillis(60));
		assertThat(properties.recipientNotificationFanOut().batchSize()).isEqualTo(8);
		assertThat(properties.recipientNotificationFanOut().leaseDuration())
				.isEqualTo(Duration.ofSeconds(31));
		assertThat(properties.recipientNotificationFanOut().retry().maxAttempts()).isEqualTo(4);
		assertThat(properties.recipientNotificationFanOut().retry().baseDelay())
				.isEqualTo(Duration.ofSeconds(2));
		assertThat(properties.recipientNotificationFanOut().retry().maxDelay())
				.isEqualTo(Duration.ofSeconds(31));

		assertThat(properties.notificationFanOut().fixedDelay()).isEqualTo(Duration.ofMillis(70));
		assertThat(properties.notificationFanOut().batchSize()).isEqualTo(9);
		assertThat(properties.notificationFanOut().leaseDuration()).isEqualTo(Duration.ofSeconds(32));
		assertThat(properties.notificationFanOut().retry().maxAttempts()).isEqualTo(5);
		assertThat(properties.notificationFanOut().retry().baseDelay()).isEqualTo(Duration.ofSeconds(3));
		assertThat(properties.notificationFanOut().retry().maxDelay()).isEqualTo(Duration.ofSeconds(32));

		assertThat(properties.reportResolutionFanOut().fixedDelay()).isEqualTo(Duration.ofMillis(80));
		assertThat(properties.reportResolutionFanOut().batchSize()).isEqualTo(10);
		assertThat(properties.reportResolutionFanOut().leaseDuration()).isEqualTo(Duration.ofSeconds(33));
		assertThat(properties.reportResolutionFanOut().retry().maxAttempts()).isEqualTo(6);
		assertThat(properties.reportResolutionFanOut().retry().baseDelay())
				.isEqualTo(Duration.ofSeconds(4));
		assertThat(properties.reportResolutionFanOut().retry().maxDelay())
				.isEqualTo(Duration.ofSeconds(33));
	}

	private static void assertSweepAndPushWorkerSettings(WorkerSchedulingProperties properties) {
		assertThat(properties.recipientExpirationSweep().fixedDelay()).isEqualTo(Duration.ofMillis(90));
		assertThat(properties.recipientExpirationSweep().batchSize()).isEqualTo(11);
		assertThat(properties.skipConfirmationSweep().fixedDelay()).isEqualTo(Duration.ofMillis(100));
		assertThat(properties.skipConfirmationSweep().batchSize()).isEqualTo(12);

		assertThat(properties.pushDeliveryDispatch().fixedDelay()).isEqualTo(Duration.ofMillis(110));
		assertThat(properties.pushDeliveryDispatch().batchSize()).isEqualTo(13);
		assertThat(properties.pushDeliveryDispatch().leaseDuration()).isEqualTo(Duration.ofSeconds(34));
		assertThat(properties.pushDeliveryDispatch().retry().maxAttempts()).isEqualTo(7);
		assertThat(properties.pushDeliveryDispatch().retry().baseBackoff())
				.isEqualTo(Duration.ofSeconds(5));
		assertThat(properties.pushDeliveryDispatch().retry().backoffCap())
				.isEqualTo(Duration.ofSeconds(34));
	}

	@Test
	@DisplayName("UNIT-003: enabled worker는 0·음수 수치와 역전된 retry 범위를 거절한다")
	void enabledWorkersRejectInvalidOperationalValues() {
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ZERO, 1, Duration.ofSeconds(1), retry())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.fixedDelay: 양수인 기간이어야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(-1), 1, Duration.ofSeconds(1),
						retry())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.fixedDelay: 양수인 기간이어야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), 0, Duration.ofSeconds(1),
						retry())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.batchSize: 양수여야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), -1, Duration.ofSeconds(1),
						retry())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.batchSize: 양수여야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), 1, Duration.ZERO, retry())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.leaseDuration: 양수인 기간이어야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), 1, Duration.ofSeconds(-1),
						retry())))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.leaseDuration: 양수인 기간이어야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), 1, Duration.ofSeconds(1),
						new WorkerSchedulingProperties.OutboxRetrySettings(0, Duration.ofSeconds(1),
								Duration.ofSeconds(2)))))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.retry.maxAttempts: 양수여야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), 1, Duration.ofSeconds(1),
						new WorkerSchedulingProperties.OutboxRetrySettings(-1, Duration.ofSeconds(1),
								Duration.ofSeconds(2)))))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.retry.maxAttempts: 양수여야 합니다");
		assertThatThrownBy(() -> propertiesWith(
				new WorkerSchedulingProperties.OutboxSettings(true, Duration.ofSeconds(1), 1, Duration.ofSeconds(1),
						new WorkerSchedulingProperties.OutboxRetrySettings(1, Duration.ofSeconds(2),
								Duration.ofSeconds(1)))))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessage("qello.worker.scheduling.directionMatching.retry.maxDelay: baseDelay 이상이어야 합니다");
	}

	@Test
	@DisplayName("UNIT-006: answer moderation은 execution·deadline·verdict 세 블록을 하나의 enabled로만 묶는다")
	void enabledAnswerModerationBindsAllThreeBlocksTogether() {
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".answer-moderation.enabled=true",
				PREFIX + ".answer-moderation.execution.fixed-delay=PT5S",
				PREFIX + ".answer-moderation.execution.batch-size=10",
				PREFIX + ".answer-moderation.execution.lease-duration=PT30S",
				PREFIX + ".answer-moderation.deadline.fixed-delay=PT30S",
				PREFIX + ".answer-moderation.deadline.batch-size=50",
				PREFIX + ".answer-moderation.verdict.fixed-delay=PT5S",
				PREFIX + ".answer-moderation.verdict.batch-size=20",
				PREFIX + ".answer-moderation.verdict.lease-duration=PT30S")
				.run(context -> {
					assertThat(context).hasNotFailed();
					WorkerSchedulingProperties.AnswerModerationSettings settings = context
							.getBean(WorkerSchedulingProperties.class).answerModeration();
					assertThat(settings.enabled()).isTrue();
					assertThat(settings.execution().batchSize()).isEqualTo(10);
					assertThat(settings.deadline().batchSize()).isEqualTo(50);
					assertThat(settings.verdict().batchSize()).isEqualTo(20);
				});
	}

	@Test
	@DisplayName("UNIT-006: answer moderation이 켜졌는데 세 블록 중 하나라도 없으면 기동이 실패한다")
	void enabledAnswerModerationRejectsPartiallyConfiguredBlocks() {
		// execution·verdict만 채우고 deadline 블록 전체를 비운다 — 세 worker 중
		// 일부만 켜지는 구성을 property 자체로 표현할 수 없으므로(부분 활성화 금지,
		// GitHub #204), 이 조합은 "deadline 미설정"으로 실패해야 한다.
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".answer-moderation.enabled=true",
				PREFIX + ".answer-moderation.execution.fixed-delay=PT5S",
				PREFIX + ".answer-moderation.execution.batch-size=10",
				PREFIX + ".answer-moderation.execution.lease-duration=PT30S",
				PREFIX + ".answer-moderation.verdict.fixed-delay=PT5S",
				PREFIX + ".answer-moderation.verdict.batch-size=20",
				PREFIX + ".answer-moderation.verdict.lease-duration=PT30S")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-UNIT-025: 탈퇴 완료 sweep 블록은 이름에 맞는 설정으로 binding된다")
	void bindsAccountWithdrawalSweepSettings() {
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".skip-confirmation-sweep.enabled=true",
				PREFIX + ".skip-confirmation-sweep.fixed-delay=PT0.1S",
				PREFIX + ".skip-confirmation-sweep.batch-size=12",
				PREFIX + ".account-withdrawal-sweep.enabled=true",
				PREFIX + ".account-withdrawal-sweep.fixed-delay=PT1M",
				PREFIX + ".account-withdrawal-sweep.batch-size=14")
				.run(context -> {
					assertThat(context).hasNotFailed();
					WorkerSchedulingProperties properties = context.getBean(WorkerSchedulingProperties.class);

					assertThat(properties.accountWithdrawalSweep().enabled()).isTrue();
					assertThat(properties.accountWithdrawalSweep().fixedDelay()).isEqualTo(Duration.ofMinutes(1));
					assertThat(properties.accountWithdrawalSweep().batchSize()).isEqualTo(14);
					assertThat(properties.skipConfirmationSweep().fixedDelay()).isEqualTo(Duration.ofMillis(100));
					assertThat(properties.skipConfirmationSweep().batchSize()).isEqualTo(12);
				});
	}

	@Test
	@DisplayName("TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-UNIT-025: 켜진 탈퇴 완료 sweep은 양수 fixed-delay와 batch-size를 요구한다")
	void enabledAccountWithdrawalSweepRejectsInvalidValues() {
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".account-withdrawal-sweep.enabled=true",
				PREFIX + ".account-withdrawal-sweep.fixed-delay=PT1M")
				.run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".account-withdrawal-sweep.enabled=true",
				PREFIX + ".account-withdrawal-sweep.fixed-delay=PT0S",
				PREFIX + ".account-withdrawal-sweep.batch-size=10")
				.run(context -> assertThat(context).hasFailed());
		runner.withPropertyValues(
				PREFIX + ".enabled=true",
				PREFIX + ".pool-size=1",
				PREFIX + ".account-withdrawal-sweep.enabled=false")
				.run(context -> assertThat(context).hasNotFailed());
	}

	private WorkerSchedulingProperties propertiesWith(WorkerSchedulingProperties.OutboxSettings directionMatching) {
		return new WorkerSchedulingProperties(true, 1, directionMatching, null, null, null, null, null, null, null,
				null);
	}

	private WorkerSchedulingProperties.OutboxRetrySettings retry() {
		return new WorkerSchedulingProperties.OutboxRetrySettings(1, Duration.ofSeconds(1), Duration.ofSeconds(2));
	}

	@Configuration(proxyBeanMethods = false)
	@EnableConfigurationProperties(WorkerSchedulingProperties.class)
	static class WorkerSchedulingPropertiesConfiguration {
	}
}
