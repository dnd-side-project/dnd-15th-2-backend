/*
 * Created at: 2026-12-04T15:07:53+09:00
 * Source scenario: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-008
 * Source scenario: TEST-PLAN-GH-436-SEED-OFF-UNIT-002 (added 2026-12-24T01:52:45+09:00)
 */
package com.dnd.qello.auth.config;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.DefaultApplicationArguments;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;

import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

// 배포 runtime이 쓰는 환경변수 이름이 qello.auth.operator-seed.*에 묶이는지 확인한다(SEC-D9-06).
// 실제 프로세스 환경을 바꾸지 않고, 이름이 systemEnvironment인 property source에 합성 map을 넣어
// Spring Boot가 운영 환경변수에 적용하는 이름 변환을 그대로 거치게 한다.
// 활성 binding 대조에는 "true"를 넣어 boolean 기본값 false가 binding 실패를 가리지 않게 한다.
class OperatorSeedEnvironmentBindingTest {

	private static final String EXPECTED_PREFIX = "qello.auth.operator-seed";
	private static final String ENABLED_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_ENABLED";
	private static final String LOGIN_ID_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_LOGIN_ID";
	private static final String PASSWORD_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_PASSWORD";
	private static final String NICKNAME_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_NICKNAME";
	private static final String COARSE_REGION_CODE_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_COARSE_REGION_CODE";
	private static final String LOCALE_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_LOCALE";
	private static final String TIMEZONE_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_TIMEZONE";
	private static final String TOTP_SECRET_VARIABLE = "QELLO_AUTH_OPERATOR_SEED_TOTP_SECRET";

	@Test
	@DisplayName("D9 UNIT008: 운영자 시드 환경변수 8개가 OperatorSeedProperties 각 필드에 binding된다")
	void bindsEveryOperatorSeedVariable() {
		OperatorSeedProperties properties = bind(environment());

		assertThat(prefix()).isEqualTo(EXPECTED_PREFIX);
		assertThat(properties.enabled()).isTrue();
		assertThat(properties.loginId()).isEqualTo("fixture.operator");
		assertThat(properties.password()).isEqualTo("Fixture-Pass1!");
		assertThat(properties.nickname()).isEqualTo("fixture-nickname");
		assertThat(properties.coarseRegionCode()).isEqualTo("KR");
		assertThat(properties.locale()).isEqualTo("ko-KR");
		assertThat(properties.timezone()).isEqualTo("Asia/Seoul");
		assertThat(properties.totpSecret()).isEqualTo("FIXTUREFIXTUREFIXTUREFIXTUREFIXT");
	}

	@ParameterizedTest(name = "{0}")
	@ValueSource(strings = {ENABLED_VARIABLE, LOGIN_ID_VARIABLE, PASSWORD_VARIABLE, NICKNAME_VARIABLE,
			COARSE_REGION_CODE_VARIABLE, LOCALE_VARIABLE, TIMEZONE_VARIABLE, TOTP_SECRET_VARIABLE})
	@DisplayName("D9 UNIT008: 환경변수 이름 하나를 틀리면 그 필드만 비고 나머지는 binding된다")
	void misspelledVariableLeavesOnlyThatFieldUnbound(String variable) {
		Map<String, Object> environment = environment();
		Object value = environment.remove(variable);
		environment.put(variable.replace("_OPERATOR_SEED_", "_OPERATOR_SEEDS_"), value);

		Map<String, Object> bound = fields(bind(environment));

		Map<String, Object> expected = new LinkedHashMap<>(environment());
		expected.put(ENABLED_VARIABLE, Boolean.TRUE);
		expected.put(variable, ENABLED_VARIABLE.equals(variable) ? Boolean.FALSE : null);
		assertThat(bound).containsExactlyEntriesOf(expected);
	}

	@Test
	@DisplayName("GH436-UNIT002: 환경변수 enabled=false만으로 context가 뜨고 시드 runner가 없으며 시드 서비스를 부르지 않는다")
	void disabledSeedStartsWithoutRunner() {
		OperatorSeedService seedService = mock(OperatorSeedService.class);
		OperatorOtpEnrollmentService enrollmentService = mock(OperatorOtpEnrollmentService.class);

		seedContext("false", seedService, enrollmentService).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(OperatorSeedRunner.class);
			assertThat(context.getBean(OperatorSeedProperties.class).loginId()).isNull();
			for (ApplicationRunner runner : context.getBeansOfType(ApplicationRunner.class).values()) {
				runner.run(new DefaultApplicationArguments());
			}
			verifyNoInteractions(seedService, enrollmentService);
		});
		seedContext("true", seedService, enrollmentService).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(OperatorSeedRunner.class);
		});
	}

	// 호스트의 실제 환경변수가 섞이지 않도록 systemEnvironment property source를 합성 값 하나로 바꾼다.
	private static ApplicationContextRunner seedContext(String enabled, OperatorSeedService seedService,
			OperatorOtpEnrollmentService enrollmentService) {
		return new ApplicationContextRunner()
				.withInitializer(context -> context.getEnvironment().getPropertySources()
						.addFirst(new SystemEnvironmentPropertySource(
								StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME,
								Map.of(ENABLED_VARIABLE, enabled))))
				.withBean(OperatorSeedService.class, () -> seedService)
				.withBean(OperatorOtpEnrollmentService.class, () -> enrollmentService)
				.withUserConfiguration(SeedPropertiesConfiguration.class, OperatorSeedRunner.class);
	}

	@EnableConfigurationProperties(OperatorSeedProperties.class)
	static class SeedPropertiesConfiguration {
	}

	private static Map<String, Object> environment() {
		Map<String, Object> environment = new LinkedHashMap<>();
		environment.put(ENABLED_VARIABLE, "true");
		environment.put(LOGIN_ID_VARIABLE, "fixture.operator");
		environment.put(PASSWORD_VARIABLE, "Fixture-Pass1!");
		environment.put(NICKNAME_VARIABLE, "fixture-nickname");
		environment.put(COARSE_REGION_CODE_VARIABLE, "KR");
		environment.put(LOCALE_VARIABLE, "ko-KR");
		environment.put(TIMEZONE_VARIABLE, "Asia/Seoul");
		environment.put(TOTP_SECRET_VARIABLE, "FIXTUREFIXTUREFIXTUREFIXTUREFIXT");
		return environment;
	}

	private static OperatorSeedProperties bind(Map<String, Object> environment) {
		MutablePropertySources sources = new MutablePropertySources();
		sources.addLast(new SystemEnvironmentPropertySource(
				StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME, environment));
		return new Binder(ConfigurationPropertySources.from(sources))
				.bindOrCreate(prefix(), OperatorSeedProperties.class);
	}

	// 운영 binding과 같은 경로를 쓰도록 record에 선언된 prefix로 묶는다.
	private static String prefix() {
		return OperatorSeedProperties.class.getAnnotation(ConfigurationProperties.class).prefix();
	}

	private static Map<String, Object> fields(OperatorSeedProperties properties) {
		Map<String, Object> fields = new LinkedHashMap<>();
		fields.put(ENABLED_VARIABLE, properties.enabled());
		fields.put(LOGIN_ID_VARIABLE, properties.loginId());
		fields.put(PASSWORD_VARIABLE, properties.password());
		fields.put(NICKNAME_VARIABLE, properties.nickname());
		fields.put(COARSE_REGION_CODE_VARIABLE, properties.coarseRegionCode());
		fields.put(LOCALE_VARIABLE, properties.locale());
		fields.put(TIMEZONE_VARIABLE, properties.timezone());
		fields.put(TOTP_SECRET_VARIABLE, properties.totpSecret());
		return fields;
	}
}
