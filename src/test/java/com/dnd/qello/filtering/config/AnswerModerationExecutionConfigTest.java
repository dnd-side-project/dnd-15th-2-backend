/**
 * Created at: 2026-09-07T10:05:00+09:00
 * Source scenario: TEST-PLAN-GH-204-ANSWER-MODERATION-PRODUCTION-WIRING-UNIT-001 through UNIT-005,
 * TEST-PLAN-GH-287-MODERATION-PLACEHOLDER-UNIT-015 (added 2026-10-01T17:10:00+09:00)
 * Extended at: 2026-12-24T04:39:05Z
 * Source scenario: TEST-PLAN-GH-439-DEV-MODERATION-UNIT-001 through UNIT-004
 */
package com.dnd.qello.filtering.config;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ExecutorService;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.PropertyPlaceholderAutoConfiguration;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.web.client.RestClient;

import com.dnd.qello.filtering.domain.FilterRelease;
import com.dnd.qello.filtering.domain.FilterReleaseStatus;
import com.dnd.qello.filtering.domain.FilterTargetType;
import com.dnd.qello.filtering.domain.FilterVerdict;
import com.dnd.qello.filtering.domain.ManualReviewPriorityPolicy;
import com.dnd.qello.filtering.domain.RetryGateConfig;
import com.dnd.qello.filtering.error.FilteringException;
import com.dnd.qello.filtering.gate.FilteringProductionGate;
import com.dnd.qello.filtering.moderation.AnswerModerationExecutionWorker;
import com.dnd.qello.filtering.moderation.AnswerModerationRetryPolicy;
import com.dnd.qello.filtering.moderation.ModerationLanguage;
import com.dnd.qello.filtering.moderation.ModerationPipelineRequest;
import com.dnd.qello.filtering.moderation.ModerationPipelineService;
import com.dnd.qello.filtering.moderation.NicknameModerationChecker;
import com.dnd.qello.filtering.moderation.NoOpNicknameModerationChecker;
import com.dnd.qello.filtering.moderation.ResourceLocalRuleEngine;
import com.dnd.qello.filtering.moderation.UnicodeTextNormalizer;
import com.dnd.qello.filtering.repository.FilterDecisionRepository;
import com.dnd.qello.filtering.repository.FilterJobRepository;
import com.dnd.qello.filtering.repository.FilterJobStatusHistoryRepository;
import com.dnd.qello.filtering.repository.FilterReleaseRepository;
import com.dnd.qello.filtering.repository.FilterReleaseRetryGateRepository;
import com.dnd.qello.filtering.repository.ManualReviewCaseRepository;
import com.dnd.qello.filtering.repository.ManualReviewPriorityEvaluationRepository;
import com.dnd.qello.notification.repository.NotificationEventRepository;
import com.dnd.qello.notification.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AnswerModerationExecutionConfigTest {

	private static final Instant NOW = Instant.parse("2026-09-07T00:00:00Z");
	private static final String DEV_ENABLED = "qello.filtering.dev-rule.enabled=true";
	private static final String[] CONFIRMATIONS = {
			"qello.filtering.production.data-processing-agreement=fixture-dpa",
			"qello.filtering.production.data-residency=fixture-residency",
			"qello.filtering.production.retention-policy=fixture-retention",
			"qello.filtering.production.content-safety-policy=fixture-safety",
			"qello.filtering.production.secret-handling=fixture-secrets"
	};

	// production.enabled가 켜졌을 때 answer 전용 배선이 요구하는 모든 값. 테스트
	// 전용 값이며 운영 권장값이 아니다.
	private static final String[] ALL_REQUIRED_VALUES = {
			"qello.filtering.production.enabled=true",
			"qello.filtering.answer-moderation.openai-api-key=example-key-for-unit-test",
			"qello.filtering.answer-moderation.retry-gate.degrade-threshold=3",
			"qello.filtering.answer-moderation.retry-gate.min-limit=1",
			"qello.filtering.answer-moderation.retry-gate.ramp-step=1",
			"qello.filtering.answer-moderation.retry-gate.recovery-streak=3",
			"qello.filtering.answer-moderation.retry-gate.healthy-limit=10",
			"qello.filtering.answer-moderation.retry-policy.fast-backoff-base=PT1S",
			"qello.filtering.answer-moderation.retry-policy.fast-backoff-max=PT30S",
			"qello.filtering.answer-moderation.retry-policy.slow-backoff-base=PT30S",
			"qello.filtering.answer-moderation.retry-policy.slow-backoff-max=PT10M",
			"qello.filtering.answer-moderation.retry-policy.max-attempts=5",
			"qello.filtering.answer-moderation.retry-policy.max-retry-lifetime=P1D",
			"qello.filtering.answer-moderation.manual-review-priority.high-band-report-signal-threshold=3",
			"qello.filtering.answer-moderation.manual-review-priority.aging-threshold=PT1H",
			"qello.filtering.answer-moderation.manual-review-priority.policy-version=test-v1"
	};

	// ApplicationContextRunner의 기본 ConversionService는 "PT3S" 같은 ISO-8601
	// Duration 문자열 변환기를 포함하지 않는다(NicknameModerationGateConfigTest와
	// 같은 이유).
	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withConfiguration(AutoConfigurations.of(PropertyPlaceholderAutoConfiguration.class))
			.withInitializer(context -> ((ConfigurableApplicationContext) context).getBeanFactory()
					.setConversionService(ApplicationConversionService.getSharedInstance()))
			.withUserConfiguration(AnswerModerationExecutionConfig.class, DevRuleModerationConfig.class)
			.withBean(FilterDecisionRepository.class, () -> mock(FilterDecisionRepository.class))
			.withBean(FilterJobRepository.class, () -> mock(FilterJobRepository.class))
			.withBean(FilterReleaseRepository.class, AnswerModerationExecutionConfigTest::promotedReleaseRepository)
			.withBean(FilterJobStatusHistoryRepository.class, () -> mock(FilterJobStatusHistoryRepository.class))
			.withBean(OutboxEventRepository.class, () -> mock(OutboxEventRepository.class))
			.withBean(FilterReleaseRetryGateRepository.class, () -> mock(FilterReleaseRetryGateRepository.class))
			.withBean(ManualReviewCaseRepository.class, () -> mock(ManualReviewCaseRepository.class))
			.withBean(ManualReviewPriorityEvaluationRepository.class,
					() -> mock(ManualReviewPriorityEvaluationRepository.class))
			.withBean(NotificationEventRepository.class, () -> mock(NotificationEventRepository.class))
			.withBean(ObjectMapper.class, ObjectMapper::new)
			.withBean(PlatformTransactionManager.class, () -> mock(PlatformTransactionManager.class))
			.withBean(Clock.class, () -> Clock.fixed(NOW, ZoneOffset.UTC));

	@Test
	@DisplayName("UNIT-001: production gate가 꺼져 있으면 answer 전용 배선 빈이 하나도 등록되지 않는다")
	void noBeansWhenProductionDisabled() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(ModerationPipelineService.class);
			assertThat(context).doesNotHaveBean(AnswerModerationExecutionWorker.class);
			assertThat(context).doesNotHaveBean(RetryGateConfig.class);
			assertThat(context).doesNotHaveBean(AnswerModerationRetryPolicy.class);
			assertThat(context).doesNotHaveBean(ManualReviewPriorityPolicy.class);
			assertThat(context.getBeansOfType(ExecutorService.class)).isEmpty();
			assertThat(context.getBeansOfType(RestClient.class)).isEmpty();
		});
	}

	@Test
	@DisplayName("UNIT-002: production gate가 켜지고 모든 값이 있으면 execution worker까지 전부 등록된다")
	void allBeansPresentWhenProductionEnabledWithAllValues() {
		runner.withPropertyValues(ALL_REQUIRED_VALUES).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(ModerationPipelineService.class);
			assertThat(context).hasSingleBean(AnswerModerationExecutionWorker.class);
			assertThat(context).hasSingleBean(RetryGateConfig.class);
			assertThat(context).hasSingleBean(AnswerModerationRetryPolicy.class);
			assertThat(context).hasSingleBean(ManualReviewPriorityPolicy.class);
		});
	}

	@Test
	@DisplayName("UNIT-003: production gate가 켜졌는데 answer 전용 API 키가 비어 있으면 기동이 실패한다")
	void contextFailsWhenApiKeyMissing() {
		String[] withoutApiKey = withoutProperty(ALL_REQUIRED_VALUES, "openai-api-key");
		runner.withPropertyValues(withoutApiKey).run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("UNIT-004: production gate가 켜졌는데 retry-policy 필수값이 없으면 기동이 실패한다")
	void contextFailsWhenRetryPolicyValueMissing() {
		String[] withoutMaxRetryLifetime = withoutProperty(ALL_REQUIRED_VALUES, "max-retry-lifetime");
		runner.withPropertyValues(withoutMaxRetryLifetime).run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("UNIT-005: answer 전용 실행 자원은 nickname 경로와 서로 다른 인스턴스다")
	void answerModerationResourcesAreIsolatedFromNickname() {
		runner.withUserConfiguration(AnswerModerationExecutionConfig.class, NicknameModerationGateConfig.class)
				.withPropertyValues(ALL_REQUIRED_VALUES)
				.withPropertyValues("qello.filtering.nickname-moderation.openai-api-key=example-key-for-unit-test")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context.getBeansOfType(ExecutorService.class)).hasSize(2);
					assertThat(context.getBeansOfType(RestClient.class)).hasSize(2);
					ExecutorService answerExecutor = context.getBean("answerModerationExecutor", ExecutorService.class);
					ExecutorService nicknameExecutor = context.getBean("nicknameModerationExecutor",
							ExecutorService.class);
					assertThat(answerExecutor).isNotSameAs(nicknameExecutor);
					RestClient answerRestClient = context.getBean("answerModerationOpenAiRestClient", RestClient.class);
					RestClient nicknameRestClient = context.getBean("nicknameModerationOpenAiRestClient",
							RestClient.class);
					assertThat(answerRestClient).isNotSameAs(nicknameRestClient);
				});
	}

	@Test
	@DisplayName("UNIT-015: answer pipeline은 UnicodeTextNormalizer와 ResourceLocalRuleEngine으로 조립된다")
	void answerPipelineUsesRealNormalizerAndRuleEngine() {
		runner.withPropertyValues(ALL_REQUIRED_VALUES).run(context -> {
			assertThat(context).hasNotFailed();
			ModerationPipelineService pipeline = context.getBean(ModerationPipelineService.class);
			assertThat(ReflectionTestUtils.getField(pipeline, "textNormalizer"))
					.isInstanceOf(UnicodeTextNormalizer.class);
			assertThat(ReflectionTestUtils.getField(pipeline, "localRuleEngine"))
					.isInstanceOf(ResourceLocalRuleEngine.class);
		});
	}

	@Test
	@DisplayName("GH-439 UNIT-001: dev 판정은 활성 dev 단독을 요구하고 기본 또는 혼합 프로필을 거절한다")
	void devModeRejectsEveryProfileExceptActiveDevAlone() {
		assertDevProfileRejected();
		for (String other : List.of("prod", "local", "test", "unknown")) {
			assertDevProfileRejected(other);
			assertDevProfileRejected("dev", other);
			assertDevProfileRejected(other, "dev");
		}
	}

	private void assertDevProfileRejected(String... profiles) {
		devRunner(profiles).run(context -> assertThat(context).hasFailed().getFailure()
				.hasStackTraceContaining("활성 프로필이 dev 단독"));
	}

	@Test
	@DisplayName("GH-439 UNIT-001: 운영 확인 항목과 키가 있어도 dev 판정과 동시 활성화할 수 없다")
	void devModeRejectsProductionEnabled() {
		runner.withUserConfiguration(FilteringProductionGate.class)
				.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
				.withPropertyValues(ALL_REQUIRED_VALUES).withPropertyValues(CONFIRMATIONS)
				.withPropertyValues(DEV_ENABLED)
				.run(context -> assertThat(context).hasFailed().getFailure()
						.hasStackTraceContaining("production.enabled=false"));
	}

	@Test
	@DisplayName("GH-439 UNIT-002: dev 판정은 실행 빈 하나를 사용하고 외부 클라이언트와 닉네임 판정을 켜지 않는다")
	void devModeUsesNoExternalClient() {
		devRunner("dev").withUserConfiguration(NicknameModerationGateConfig.class).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(ModerationPipelineService.class);
			assertThat(context).hasSingleBean(ExecutorService.class);
			assertThat(context).hasSingleBean(AnswerModerationExecutionWorker.class);
			assertThat(context).doesNotHaveBean(RestClient.class);
			assertThat(context.getBean(NicknameModerationChecker.class))
					.isInstanceOf(NoOpNicknameModerationChecker.class);
		});
	}

	@Test
	@DisplayName("GH-439 UNIT-002: 운영에서 다섯 확인 항목 중 어느 하나라도 빠지면 기동을 거절한다")
	void productionStillRequiresEveryConfirmation() {
		for (String setting : CONFIRMATIONS) {
			String key = setting.substring(0, setting.indexOf('='));
			runner.withUserConfiguration(FilteringProductionGate.class)
					.withPropertyValues(ALL_REQUIRED_VALUES)
					.withPropertyValues(withoutProperty(CONFIRMATIONS, key))
					.run(context -> assertThat(context).hasFailed().getFailure()
							.hasStackTraceContaining("필터링 production 활성화 확인 항목"));
		}
	}

	@Test
	@DisplayName("GH-439 UNIT-003: 정규화 후 연속한 차단 문구만 차단하고 실제 모델을 남긴다")
	void devPipelineMatchesOnlyTheNormalizedContinuousTerm() {
		devRunner("dev").run(context -> {
			assertThat(context).hasNotFailed();
			var pipeline = context.getBean(ModerationPipelineService.class);
			var release = release("normalization-v1", "dev-provider-rules-v1", "dev-flagged-v1", "dev-rule-model-v1");
			assertDevVerdict(pipeline, release, "앞차단시험뒤", FilterVerdict.BLOCK);
			assertDevVerdict(pipeline, release, "차단 시험", FilterVerdict.ALLOW);
			assertDevVerdict(pipeline, release, "일반 본문", FilterVerdict.ALLOW);
			assertDevVerdict(pipeline, release, "차단\u200B시험", FilterVerdict.BLOCK);
			assertThat(ResourceLocalRuleEngine.loadDefault().evaluate("차단시험", "local-rules-v1").blocked()).isFalse();
		});
	}

	@Test
	@DisplayName("GH-439 UNIT-003: 참조나 모델이 틀리면 본문에 관계없이 판정을 저장하지 않는다")
	void devPipelineRejectsEveryReleaseMismatchBeforePersisting() {
		devRunner("dev").run(context -> {
			assertThat(context).hasNotFailed();
			var pipeline = context.getBean(ModerationPipelineService.class);
			String[] approved = {"normalization-v1", "dev-provider-rules-v1", "dev-flagged-v1", "dev-rule-model-v1"};
			for (int index = 0; index < approved.length; index++) {
				String[] refs = approved.clone();
				refs[index] = "other-version";
				assertInvalidRelease(pipeline, release(refs[0], refs[1], refs[2], refs[3]));
			}
			assertInvalidRelease(pipeline, release("other-norm", "other-rules", "other-map", "other-model"));
			verifyNoInteractions(context.getBean(FilterDecisionRepository.class));
		});
	}

	@Test
	@DisplayName("GH-439 UNIT-004: dev 실행도 retry gate·policy·수동 검토 우선순위의 필수값을 요구한다")
	void devModeRequiresSettingsFromEachExecutionGroup() {
		for (String missing : List.of("retry-gate.healthy-limit", "retry-policy.max-retry-lifetime",
				"manual-review-priority.policy-version")) {
			runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("dev"))
					.withPropertyValues(withoutProperty(devSettings(), missing)).withPropertyValues(DEV_ENABLED)
					.run(context -> assertThat(context).hasFailed().getFailure().hasStackTraceContaining(missing));
		}
	}

	private ApplicationContextRunner devRunner(String... profiles) {
		return runner.withInitializer(context -> {
			context.getEnvironment().setDefaultProfiles("dev");
			context.getEnvironment().setActiveProfiles(profiles);
		}).withPropertyValues(devSettings()).withPropertyValues(DEV_ENABLED);
	}

	private static String[] devSettings() {
		return withoutProperty(withoutProperty(ALL_REQUIRED_VALUES, "production.enabled"), "openai-api-key");
	}

	private static void assertDevVerdict(ModerationPipelineService pipeline, FilterRelease release, String text,
			FilterVerdict expected) {
		var result = pipeline.execute(ModerationPipelineRequest.ephemeral(
				FilterTargetType.DIRECTION_POST, ModerationLanguage.KO, text, release));
		assertThat(result.verdict()).isEqualTo(expected);
		assertThat(result.actualModel()).isEqualTo("dev-rule-model-v1");
	}

	private static void assertInvalidRelease(ModerationPipelineService pipeline, FilterRelease release) {
		for (String text : List.of("일반 본문", "차단시험")) {
			var request = ModerationPipelineRequest.forJob(
					FilterTargetType.DIRECTION_POST, ModerationLanguage.KO, text, release, 10L, 1);
			assertThatThrownBy(() -> pipeline.execute(request)).isInstanceOf(FilteringException.class);
		}
	}

	private static FilterRelease release(String normalization, String ruleset, String mapping, String model) {
		return FilterRelease.restore(1L, normalization, ruleset, mapping, model, FilterReleaseStatus.PROMOTED, NOW,
				NOW);
	}

	private static String[] withoutProperty(String[] values, String keySuffix) {
		return java.util.Arrays.stream(values).filter(value -> !value.contains(keySuffix)).toArray(String[]::new);
	}

	// NicknameModerationGateConfig도 PROMOTED release를 요구하므로, 두 설정을
	// 함께 로드하는 UNIT-005에서도 실패하지 않도록 기본으로 채워 둔다.
	private static FilterReleaseRepository promotedReleaseRepository() {
		FilterRelease release = FilterRelease.restore(1L, "norm-v1", "ruleset-v1", "category-map-v1", "model-v1",
				FilterReleaseStatus.PROMOTED, NOW, NOW);
		FilterReleaseRepository repository = mock(FilterReleaseRepository.class);
		when(repository.findCurrentlyPromoted()).thenReturn(java.util.Optional.of(release));
		return repository;
	}
}
