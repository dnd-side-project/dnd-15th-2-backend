package com.dnd.qello.filtering.config;

import java.time.Clock;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;

import com.dnd.qello.filtering.error.FilteringErrorCode;
import com.dnd.qello.filtering.error.FilteringException;
import com.dnd.qello.filtering.moderation.FlaggedCategoryPolicyEngine;
import com.dnd.qello.filtering.moderation.LocalRuleVerdict;
import com.dnd.qello.filtering.moderation.ModerationPipelineService;
import com.dnd.qello.filtering.moderation.ModerationProviderResult;
import com.dnd.qello.filtering.moderation.UnicodeTextNormalizer;
import com.dnd.qello.filtering.repository.FilterDecisionRepository;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "qello.filtering.dev-rule.enabled", havingValue = "true")
public class DevRuleModerationConfig {

	private static final String RULESET = "dev-provider-rules-v1";
	private static final String MAPPING = "dev-flagged-v1";
	private static final String MODEL = "dev-rule-model-v1";

	// 두 모드가 켜져도 운영 클라이언트나 실행 빈을 만들기 전에 실패해야 한다.
	@Bean
	static BeanFactoryPostProcessor devRuleModeGuard(Environment environment) {
		return beanFactory -> {
			if (!List.of(environment.getActiveProfiles()).equals(List.of("dev"))) {
				throw new IllegalStateException("dev 규칙 판정은 활성 프로필이 dev 단독일 때만 켤 수 있습니다.");
			}
			if (environment.getProperty("qello.filtering.production.enabled", Boolean.class, false)) {
				throw new IllegalStateException("dev 규칙 판정은 production.enabled=false일 때만 켤 수 있습니다.");
			}
		};
	}

	@Bean
	ModerationPipelineService devRuleModerationPipeline(
			FilterDecisionRepository filterDecisionRepository, Clock clock) {
		var policy = new FlaggedCategoryPolicyEngine();
		return new ModerationPipelineService(
				new UnicodeTextNormalizer(),
				(content, ruleset) -> {
					requireReleaseRef("localRulesetRef", RULESET, ruleset);
					return LocalRuleVerdict.noMatch();
				},
				DevRuleModerationConfig::moderate,
				(result, target, language, mapping) -> {
					requireReleaseRef("categoryMappingRef", MAPPING, mapping);
					return policy.decide(result, target, language, mapping);
				},
				filterDecisionRepository, clock);
	}

	private static ModerationProviderResult moderate(String content, String model) {
		requireReleaseRef("modelSnapshot", MODEL, model);
		return new ModerationProviderResult(content.contains("차단시험"), Map.of(), Map.of(), MODEL);
	}

	private static void requireReleaseRef(String field, String expected, String actual) {
		if (!expected.equals(actual)) {
			throw new FilteringException(FilteringErrorCode.INVALID_TEXT, field, "지원하지 않는 dev release 참조입니다");
		}
	}
}
