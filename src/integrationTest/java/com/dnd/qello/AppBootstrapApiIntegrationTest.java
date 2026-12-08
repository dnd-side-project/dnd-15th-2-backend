/*
 * Created at: 2026-12-08T21:53:21+09:00
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-001
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-003
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-009
 */
package com.dnd.qello;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.PropertySource;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

import com.dnd.qello.app.repository.VersionPolicyRepository;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.auth.terms.TermsProperties;
import com.dnd.qello.direction.consent.LocationConsentProperties;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static com.dnd.qello.auth.domain.DevicePlatform.IOS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doAnswer;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
		"qello.terms.service-current-version=service-405",
		"qello.terms.privacy-current-version=privacy-405",
		"qello.location.consent.current-terms-version=location-405",
		"qello.location.collection.enabled=false"
})
@ActiveProfiles("test")
@Import(AppBootstrapApiIntegrationTest.ClockConfig.class)
class AppBootstrapApiIntegrationTest extends PostgisContainerIntegrationTestSupport {

	static final String PATH = "/api/v1/app/bootstrap";
	private static final Instant NOW = Instant.parse("2026-12-08T00:00:00Z");
	private static final Map<String, String> TERMS_KEYS = Map.of(
			"SERVICE", "qello.terms.service-current-version",
			"PRIVACY", "qello.terms.privacy-current-version",
			"LOCATION", "qello.location.consent.current-terms-version");
	private static final Map<String, String> EXPECTED_TERMS = Map.of(
			"SERVICE", "service-405", "PRIVACY", "privacy-405", "LOCATION", "location-405");

	@Autowired
	private TestRestTemplate http;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private AdjustableClock clock;
	@Autowired
	private BootstrapCache cache;
	@Autowired
	private ObjectMapper mapper;
	@MockitoSpyBean
	private VersionPolicyRepository versionPolicies;

	@Test
	@DisplayName("INT-005: 세 번 연속 무효화된 익명 조회는 503을 반환하고 다음 요청은 복구한다")
	void returnsRetryableErrorAfterRepeatedInvalidation() throws Exception {
		insertPolicy("IOS", 9, 10, "ios-store");
		var attempts = new AtomicInteger();
		doAnswer(call -> {
			var policy = call.callRealMethod();
			if (attempts.incrementAndGet() <= 3) {
				cache.invalidate();
			}
			return policy;
		}).when(versionPolicies).find(IOS);

		var request = HttpRequest.newBuilder(URI.create(http.getRootUri() + PATH + "?platform=IOS"))
				.timeout(Duration.ofSeconds(10)).GET().build();
		HttpResponse<String> response;
		try (var client = HttpClient.newHttpClient()) {
			response = client.send(request, HttpResponse.BodyHandlers.ofString());
		}
		assertThat(response.statusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE.value());
		var contentType = response.headers().firstValue("Content-Type");
		assertThat(contentType).hasValueSatisfying(value -> assertThat(value).startsWith("application/json"));
		var body = mapper.readTree(response.body());
		assertThat(body.at("/errorDetail/code").asText()).isEqualTo("APP-INFRA-001");
		assertThat(body.has("data")).isFalse();
		assertThat(attempts).hasValue(3);

		assertThat(bootstrap("IOS").at("/versionPolicy/storeUrl").asText()).isEqualTo("ios-store");
		assertThat(attempts).hasValue(4);
		System.out.printf("GET %s?platform=IOS -> %d%nContent-Type: %s%n%s%n", PATH, response.statusCode(),
				contentType.orElseThrow(), body);
	}

	@BeforeEach
	void reset() {
		jdbc.execute("TRUNCATE app_version_policy, notice RESTART IDENTITY");
		clock.set(NOW);
		cache.invalidate();
	}

	@Test
	@DisplayName("INT-001: 실제 익명 HTTP에서 두 플랫폼의 버전 정책을 올바르게 분리한다")
	void returnsPlatformSpecificPolicies() {
		insertPolicy("IOS", 9, 10, "ios-store");
		insertPolicy("ANDROID", 2, 3, "android-store");
		long popup = insertNotice(-10, 15, true, true);

		assertPolicy("IOS", "1.9.0", "1.10.0", "ios-store");
		assertPolicy("ANDROID", "1.2.0", "1.3.0", "android-store");
		var response = http.getForEntity(PATH + "?platform=IOS", JsonNode.class);
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType()).isNotNull();
		var body = response.getBody();
		assertThat(body.at("/data/versionPolicy/minimumSupportedVersion").textValue()).isEqualTo("1.9.0");
		assertThat(body.at("/data/notices/0/id").asLong()).isEqualTo(popup);
		assertTerms(body.at("/data/termsVersions"), null);
		System.out.printf("INT-001 GET %s?platform=IOS → %s%nContent-Type: %s%n%s%n", PATH, response.getStatusCode(),
				response.getHeaders().getContentType(), body);
	}

	@Test
	@DisplayName("INT-001: 행이 없으면 명시적인 null이며 플랫폼 누락·오입력은 400이다")
	void distinguishesMissingPolicyFromBadPlatform() {
		assertThat(bootstrap("IOS").path("versionPolicy").isNull()).isTrue();
		assertThat(http.getForEntity(PATH, String.class).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
		assertThat(http.getForEntity(PATH + "?platform=WEB", String.class).getStatusCode())
				.isEqualTo(HttpStatus.BAD_REQUEST);
	}

	@Test
	@DisplayName("INT-003: TTL 안에도 시작·종료 경계가 반영되고 활성 팝업만 시작과 ID 내림차순이다")
	void changesAtPopupBoundariesInsideTtl() {
		long first = insertNotice(-10, 15, true, true);
		long second = insertNotice(-10, 15, true, true);
		long future = insertNotice(5, 10, true, true);
		insertNotice(-20, 0, true, true);
		insertNotice(-5, 20, false, true);
		insertNotice(-5, 20, true, false);
		assertPopupIds(second, first);
		clock.set(NOW.plusSeconds(5).minusNanos(1));
		assertPopupIds(second, first);
		clock.set(NOW.plusSeconds(5));
		assertPopupIds(future, second, first);
		clock.set(NOW.plusSeconds(10));
		assertPopupIds(second, first);
		clock.set(NOW.plusSeconds(15));
		assertPopupIds();
	}

	@Test
	@DisplayName("INT-009: 세 약관 설정값을 서로 바꾸지 않고 그대로 보낸다")
	void publishesConfiguredTermsVersions(@Autowired TermsProperties terms,
			@Autowired LocationConsentProperties location) {
		assertThat(terms.serviceCurrentVersion()).isEqualTo("service-405");
		assertThat(terms.privacyCurrentVersion()).isEqualTo("privacy-405");
		assertThat(location.currentTermsVersion()).isEqualTo("location-405");
		assertTerms(bootstrap("IOS").path("termsVersions"), null);
	}

	@Test
	@DisplayName("INT-009: 기본 프로필의 실제 YAML은 세 약관 빈 버전을 모두 null로 바인딩한다")
	void bindsUnpublishedDefaults() {
		new ApplicationContextRunner()
				.withInitializer(new ConfigDataApplicationContextInitializer())
				.withPropertyValues("spring.profiles.active=default")
				.withUserConfiguration(DefaultTermsBinding.class)
				.run(context -> {
					var terms = context.getBean(TermsProperties.class);
					assertThat(terms.serviceCurrentVersion()).isNull();
					assertThat(terms.privacyCurrentVersion()).isNull();
					assertThat(context.getBean(LocationConsentProperties.class).currentTermsVersion()).isNull();
				});
	}

	@EnableConfigurationProperties({TermsProperties.class, LocationConsentProperties.class})
	static class DefaultTermsBinding {
	}

	@Nested
	@ContextConfiguration(initializers = WithoutService.class)
	class MissingServiceTerms {
		@Test
		@DisplayName("INT-009: 서비스 설정 없이 시작한 앱은 SERVICE만 null로 보낸다")
		void serviceIsNull(@Autowired TestRestTemplate client, @Autowired TermsProperties terms) {
			assertThat(terms.serviceCurrentVersion()).isNull();
			assertTerms(bootstrap(client, "IOS").path("termsVersions"), "SERVICE");
		}
	}

	@Nested
	@ContextConfiguration(initializers = WithoutPrivacy.class)
	class MissingPrivacyTerms {
		@Test
		@DisplayName("INT-009: 개인정보 설정 없이 시작한 앱은 PRIVACY만 null로 보낸다")
		void privacyIsNull(@Autowired TestRestTemplate client, @Autowired TermsProperties terms) {
			assertThat(terms.privacyCurrentVersion()).isNull();
			assertTerms(bootstrap(client, "IOS").path("termsVersions"), "PRIVACY");
		}
	}

	@Nested
	@ContextConfiguration(initializers = WithoutLocation.class)
	class MissingLocationTerms {
		@Test
		@DisplayName("INT-009: 위치 설정과 프로필 기본값 없이 시작한 앱은 LOCATION만 null로 보낸다")
		void locationIsNull(@Autowired TestRestTemplate client, @Autowired LocationConsentProperties location) {
			assertThat(location.currentTermsVersion()).isNull();
			assertTerms(bootstrap(client, "IOS").path("termsVersions"), "LOCATION");
		}
	}

	static class WithoutService extends OmitTermsVersion {
		WithoutService() {
			super("SERVICE");
		}
	}

	static class WithoutPrivacy extends OmitTermsVersion {
		WithoutPrivacy() {
			super("PRIVACY");
		}
	}

	static class WithoutLocation extends OmitTermsVersion {
		WithoutLocation() {
			super("LOCATION");
		}
	}

	private abstract static class OmitTermsVersion
			implements
				ApplicationContextInitializer<ConfigurableApplicationContext> {
		private final String property;

		OmitTermsVersion(String key) {
			this.property = TERMS_KEYS.get(key);
		}

		@Override
		public void initialize(ConfigurableApplicationContext context) {
			var sources = context.getEnvironment().getPropertySources();
			for (PropertySource<?> source : sources) {
				if (source instanceof MapPropertySource map && map.getSource().containsKey(property)) {
					var replacement = new LinkedHashMap<String, Object>();
					for (String key : map.getPropertyNames()) {
						if (!property.equals(key)) {
							replacement.put(key, map.getProperty(key));
						}
					}
					sources.replace(source.getName(), new MapPropertySource(source.getName(), replacement));
				}
			}
		}
	}

	private static void assertTerms(JsonNode result, String missingKey) {
		assertThat(result.size()).isEqualTo(3);
		EXPECTED_TERMS.forEach((key, value) -> {
			JsonNode node = result.path(key);
			if (key.equals(missingKey)) {
				assertThat(node.isNull()).as(key).isTrue();
			} else {
				assertThat(node.textValue()).as(key).isEqualTo(value);
			}
		});
	}

	private void assertPolicy(String platform, String minimum, String latest, String store) {
		JsonNode policy = bootstrap(platform).path("versionPolicy");
		assertThat(policy.path("platform").textValue()).isEqualTo(platform);
		assertThat(policy.path("minimumSupportedVersion").textValue()).isEqualTo(minimum);
		assertThat(policy.path("latestVersion").textValue()).isEqualTo(latest);
		assertThat(policy.path("storeUrl").textValue()).isEqualTo(store);
	}

	private void assertPopupIds(Long... expected) {
		JsonNode notices = bootstrap("IOS").path("notices");
		assertThat(notices.isArray()).isTrue();
		var ids = new ArrayList<Long>();
		notices.forEach(n -> ids.add(n.path("id").longValue()));
		assertThat(ids).containsExactly(expected);
	}

	private JsonNode bootstrap(String platform) {
		return bootstrap(http, platform);
	}

	private static JsonNode bootstrap(TestRestTemplate client, String platform) {
		var response = client.getForEntity(PATH + "?platform={platform}", JsonNode.class, platform);
		assertThat(response.getStatusCode()).isEqualTo(HttpStatus.OK);
		assertThat(response.getHeaders().getContentType()).isNotNull();
		assertThat(response.getBody()).isNotNull();
		return response.getBody().path("data");
	}

	private void insertPolicy(String platform, int minimum, int latest, String store) {
		jdbc.update("INSERT INTO app_version_policy VALUES (?, 1, ?, 0, 1, ?, 0, ?, now())", platform, minimum,
				latest, store);
	}

	private long insertNotice(long starts, long ends, boolean active, boolean popup) {
		return jdbc.queryForObject(
				"""
						INSERT INTO notice (category, title, body, show_as_popup, starts_at, ends_at, active, created_at, updated_at)
						VALUES ('GENERAL', '제목', '본문', ?, ?, ?, ?, now(), now()) RETURNING id
						""",
				Long.class, popup, OffsetDateTime.ofInstant(NOW.plusSeconds(starts), ZoneOffset.UTC),
				OffsetDateTime.ofInstant(NOW.plusSeconds(ends), ZoneOffset.UTC), active);
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockConfig {
		@Bean
		@Primary
		AdjustableClock appTestClock() {
			return new AdjustableClock();
		}
	}

	static final class AdjustableClock extends Clock {
		private final AtomicReference<Instant> current = new AtomicReference<>(Instant.now());

		void set(Instant value) {
			current.set(value);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return Clock.fixed(instant(), zone);
		}

		@Override
		public Instant instant() {
			return current.get();
		}
	}
}
