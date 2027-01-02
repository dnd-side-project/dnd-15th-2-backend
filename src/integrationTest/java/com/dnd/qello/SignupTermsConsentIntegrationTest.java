/**
 * Created at: 2026-12-08T21:42:12+09:00
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-001 through INT-004, INT-006
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-004
 * Source scenario: TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-002 (added 2026-12-24T21:03:58+09:00)
 * Source scenario: TEST-PLAN-GH-464-LINKS-INT-001 (added 2026-12-29T20:05:24+09:00)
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
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.core.env.EnumerablePropertySource;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.terms.TermsProperties;
import com.dnd.qello.terms.TermsRevision;
import com.dnd.qello.terms.TermsSchedule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.JsonNodeFactory;
import com.fasterxml.jackson.databind.node.ObjectNode;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(SignupTermsConsentIntegrationTest.FixedClock.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class SignupTermsConsentIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Instant NOW = Instant.now().truncatedTo(ChronoUnit.SECONDS);
	private static final AtomicInteger SEQUENCE = new AtomicInteger();
	private static final List<String> TABLES = List.of("user_account", "device_credential", "terms_consent_history",
			"location_consent_history");
	private static final List<String> TYPES = List.of("SERVICE", "PRIVACY", "LOCATION");
	private static final String REGISTER = "/api/v1/auth/devices";

	@LocalServerPort
	private int port;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private ObjectMapper mapper;

	@Autowired
	private AccessTokenIssuer tokenIssuer;

	@AfterEach
	void removeFixtures() {
		jdbc.update("DELETE FROM active_user_presence");
		for (String table : TABLES.reversed()) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	@Test
	@DisplayName("INT-001: 익명 가입 201은 신규 계정·기기·일반 동의 두 건·위치 동의 한 건을 기록한다")
	void anonymousSignupPersistsAllConsents() throws Exception {
		assertThat(counts()).containsExactly(0, 0, 0, 0);
		try (HttpClient client = HttpClient.newHttpClient()) {
			var response = register(client, signupBody());
			assertThat(response.statusCode()).isEqualTo(201);
			assertThat(response.headers().firstValue("content-type").orElse("")).startsWith("application/json");
			long user = data(response).path("userId").asLong();
			assertCommittedConsent(user);
		}
	}

	@ParameterizedTest
	@MethodSource("invalidBodies")
	@DisplayName("INT-002: 가입 동의 오류는 정확한 400 코드로 거부하고 네 테이블 모두 비어 있다")
	void rejectsInvalidAgreements(InvalidBody scenario) throws Exception {
		try (HttpClient client = HttpClient.newHttpClient()) {
			ObjectNode body = signupBody();
			if (scenario.agreements() == null) {
				body.remove("agreements");
			} else {
				body.set("agreements", scenario.agreements());
			}
			var response = register(client, body);
			assertError(response, 400, scenario.code());
			assertThat(counts()).containsExactly(0, 0, 0, 0);
		}
	}

	@ParameterizedTest
	@ValueSource(strings = {"missing", "null", "false"})
	@DisplayName("만 14세 이상 확인 필드가 누락·null·false이면 400이고 계정·자격증명·동의 이력을 남기지 않는다")
	void rejectsUnconfirmedAgeWithoutWrites(String value) throws Exception {
		ObjectNode body = signupBody();
		switch (value) {
			case "missing" -> body.remove("ageOver14Confirmed");
			case "null" -> body.putNull("ageOver14Confirmed");
			default -> body.put("ageOver14Confirmed", false);
		}

		try (HttpClient client = HttpClient.newHttpClient()) {
			var response = register(client, body);

			assertError(response, 400, "AUT-VAL-009");
			assertThat(mapper.readTree(response.body()).at("/errorDetail/field").asText())
					.isEqualTo("ageOver14Confirmed");
			assertThat(counts()).containsExactly(0, 0, 0, 0);
		}
	}

	@Test
	@DisplayName("INT-003: 발급 JWT로 위치를 갱신하고 기존 미동의 계정은 거부한다")
	void signupTokenPassesLocationConsentGate() throws Exception {
		try (HttpClient client = HttpClient.newHttpClient()) {
			var response = register(client, signupBody());
			assertThat(response.statusCode()).isEqualTo(201);
			JsonNode data = data(response);
			long user = data.path("userId").asLong();
			assertThat(updatePresence(client, data.path("accessToken").asText()).statusCode()).isBetween(200, 299);
			assertThat(jdbc.queryForList("SELECT user_id FROM active_user_presence", Long.class)).containsExactly(user);
			long control = jdbc.queryForObject("""
					INSERT INTO user_account (country_code, coarse_region_code, locale, timezone)
					VALUES ('KR', 'KR', 'ko-KR', 'UTC') RETURNING id
					""", Long.class);
			long credential = jdbc.queryForObject(
					"""
							INSERT INTO device_credential (user_id, installation_id, secret_hash, platform, credential_status, created_at)
							VALUES (?, 'terms-control', repeat('a', 64), 'IOS', 'ACTIVE', now()) RETURNING id
							""",
					Long.class, control);
			assertError(updatePresence(client, tokenIssuer.issue(control, AccountRole.USER, credential).value()),
					403, "DIR-APP-009");
			assertThat(jdbc.queryForList("SELECT user_id FROM active_user_presence", Long.class)).containsExactly(user);
		}
	}

	@Test
	@DisplayName("INT-004, GH464-INT001: dev만 세 문서 링크를 제공하며 프로필별 버전·시행일·재동의 조건을 유지한다")
	void profileFilesBindCurrentVersions() {
		Instant now = Instant.parse("2026-12-24T00:00:00Z");
		for (String profile : List.of("default", "dev", "local", "test")) {
			new ApplicationContextRunner().withInitializer(new ConfigDataApplicationContextInitializer())
					.withUserConfiguration(VersionBinding.class).withPropertyValues("spring.profiles.active=" + profile)
					.run(context -> {
						assertThat(context).hasNotFailed();
						var terms = context.getBean(TermsProperties.class);
						assertCurrentTerms(profile, terms.serviceSchedule(), "service", now);
						assertCurrentTerms(profile, terms.privacySchedule(), "privacy", now);
						assertCurrentTerms(profile, terms.locationSchedule(), "location", now);
					});
		}
	}

	private void assertCurrentTerms(String profile, TermsSchedule schedule, String document, Instant now) {
		if (profile.equals("default")) {
			assertThat(schedule.revisions()).isEmpty();
			return;
		}
		boolean test = profile.equals("test");
		String version = test ? "test-v1" : "dev-v1";
		Instant effectiveAt = Instant.parse(test ? "2000-01-01T00:00:00Z" : "2026-12-10T00:00:00+09:00");
		String url = profile.equals("dev") ? "https://qello.co.kr/policies/" + document + "/" : null;
		assertThat(schedule.currentAt(now)).as("%s %s", profile, document)
				.contains(new TermsRevision(version, effectiveAt, url, false));
	}

	@Test
	@DisplayName("INT-004: 위치 수집 OFF에서 default 및 각 약관 단독 결손은 기동하지만 가입을 거부한다")
	void missingCurrentVersionFailsClosedWithoutPreventingBoot() throws Exception {
		for (String missing : List.of("all", "service", "privacy", "location")) {
			try (var context = defaultSignupServer(missing); HttpClient client = HttpClient.newHttpClient()) {
				assertThat(context.getEnvironment().getActiveProfiles()).isEmpty();
				int isolatedPort = context.getWebServer().getPort();
				HttpRequest request = AppRequestHeaders.ios(
						HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + isolatedPort + REGISTER)))
						.timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json")
						.POST(HttpRequest.BodyPublishers.ofString(signupBody().toString())).build();
				assertError(client.send(request, HttpResponse.BodyHandlers.ofString()), 503, "AUT-APP-015");
				assertThat(counts()).containsExactly(0, 0, 0, 0);
			}
		}
	}

	private ServletWebServerApplicationContext defaultSignupServer(String missing) throws Exception {
		var source = (EnumerablePropertySource<?>) new YamlPropertySourceLoader().load("signup-fixture",
				new ClassPathResource("application-test.yml")).getFirst();
		var values = new java.util.HashMap<String, Object>();
		for (String key : source.getPropertyNames()) {
			if (!key.startsWith("qello.terms.") && !key.startsWith("qello.location.")) {
				values.put(key, source.getProperty(key));
			}
		}
		for (String type : List.of("service", "privacy", "location")) {
			if (!"all".equals(missing) && !type.equals(missing)) {
				String prefix = "qello.terms." + type + "[0].";
				for (String field : List.of("version", "effective-at")) {
					values.put(prefix + field, source.getProperty(prefix + field));
				}
			}
		}
		return (ServletWebServerApplicationContext) new SpringApplicationBuilder(QelloApplication.class)
				.web(WebApplicationType.SERVLET)
				.initializers(context -> context.getEnvironment().getPropertySources()
						.addFirst(new MapPropertySource("signup-fixture", values)))
				.run("--server.port=0", "--spring.datasource.url=" + postgres.getJdbcUrl(),
						"--spring.datasource.username=" + postgres.getUsername(),
						"--spring.datasource.password=" + postgres.getPassword(),
						"--qello.location.collection.enabled=false");
	}

	@Test
	@DisplayName("INT-006: 같은 설치의 동시 등록은 한 계정만 커밋하며 이후 재전송도 409다")
	void concurrentSignupAndReplayHaveOneWinner() throws Exception {
		CyclicBarrier barrier = new CyclicBarrier(2);
		ObjectNode body = signupBody();
		try (HttpClient client = HttpClient.newHttpClient(); var executor = Executors.newFixedThreadPool(2)) {
			var first = executor.submit(() -> {
				barrier.await(5, TimeUnit.SECONDS);
				return register(client, body);
			});
			var second = executor.submit(() -> {
				barrier.await(5, TimeUnit.SECONDS);
				return register(client, body);
			});
			var a = first.get(20, TimeUnit.SECONDS);
			var b = second.get(20, TimeUnit.SECONDS);
			assertThat(List.of(a.statusCode(), b.statusCode())).containsExactlyInAnyOrder(201, 409);
			assertError(a.statusCode() == 409 ? a : b, 409, "AUT-APP-005");
			assertError(register(client, body), 409, "AUT-APP-005");
			assertCommittedConsent(data(a.statusCode() == 201 ? a : b).path("userId").asLong());
		}
	}

	private void assertCommittedConsent(long user) {
		assertThat(counts()).containsExactly(1, 1, 2, 1);
		assertThat(jdbc.queryForObject("SELECT user_id FROM device_credential", Long.class)).isEqualTo(user);
		assertThat(jdbc.query("""
				SELECT user_id, terms_type, terms_version, recorded_at FROM terms_consent_history ORDER BY terms_type
				""", (row, number) -> consentRow(row.getLong(1), row.getString(2), row.getString(3),
				row.getObject(4, OffsetDateTime.class))))
				.containsExactly(new ConsentRow(user, "PRIVACY", "test-v1", NOW),
						new ConsentRow(user, "SERVICE", "test-v1", NOW));
		assertThat(jdbc.query("""
				SELECT user_id, action, terms_version, recorded_at FROM location_consent_history
				""", (row, number) -> consentRow(row.getLong(1), row.getString(2), row.getString(3),
				row.getObject(4, OffsetDateTime.class))))
				.containsExactly(new ConsentRow(user, "CONSENT", "test-v1", NOW));
	}

	private static ConsentRow consentRow(long user, String type, String version, OffsetDateTime at) {
		return new ConsentRow(user, type, version, at.toInstant());
	}

	private int[] counts() {
		return TABLES.stream().mapToInt(table -> jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class))
				.toArray();
	}

	private void assertError(HttpResponse<String> response, int status, String code) throws Exception {
		assertThat(response.statusCode()).isEqualTo(status);
		JsonNode error = mapper.readTree(response.body());
		assertThat(error.path("errorDetail").path("code").asText()).isEqualTo(code);
		assertThat(error.findValues("accessToken").isEmpty() && error.findValues("deviceSecret").isEmpty()).isTrue();
	}

	private JsonNode data(HttpResponse<String> response) throws Exception {
		return mapper.readTree(response.body()).path("data");
	}

	private HttpResponse<String> register(HttpClient client, ObjectNode body) throws Exception {
		return client.send(request(REGISTER).POST(HttpRequest.BodyPublishers.ofString(body.toString())).build(),
				HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> updatePresence(HttpClient client, String token) throws Exception {
		String body = """
				{"latitude":37.5,"longitude":127.0,"accuracyMeters":5,"receiveAllowed":true,"observedAt":"%s"}
				""".formatted(NOW);
		return client.send(request("/api/v1/direction/presence").header("Authorization", "Bearer " + token)
				.PUT(HttpRequest.BodyPublishers.ofString(body)).build(), HttpResponse.BodyHandlers.ofString());
	}

	private HttpRequest.Builder request(String path) {
		return AppRequestHeaders.ios(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)))
				.header("Content-Type", "application/json").timeout(Duration.ofSeconds(10));
	}

	static ObjectNode signupBody() {
		return JsonNodeFactory.instance.objectNode().put("installationId", "terms-http-" + SEQUENCE.incrementAndGet())
				.put("platform", "IOS").put("countryCode", "KR").put("locale", "ko-KR").put("timezone", "Asia/Seoul")
				.put("ageOver14Confirmed", true)
				.set("agreements", agreements());
	}

	private static ArrayNode agreements() {
		ArrayNode array = JsonNodeFactory.instance.arrayNode();
		for (String type : TYPES) {
			array.addObject().put("termsType", type).put("termsVersion", "test-v1");
		}
		return array;
	}

	private static Stream<InvalidBody> invalidBodies() {
		List<InvalidBody> cases = new ArrayList<>();
		cases.add(new InvalidBody(null, "AUT-VAL-007"));
		cases.add(new InvalidBody(JsonNodeFactory.instance.nullNode(), "AUT-VAL-007"));
		for (int mask = 0; mask < 7; mask++) {
			ArrayNode subset = JsonNodeFactory.instance.arrayNode();
			for (int i = 0; i < 3; i++) {
				if ((mask & (1 << i)) != 0) {
					subset.add(agreements().get(i));
				}
			}
			cases.add(new InvalidBody(subset, "AUT-VAL-007"));
		}
		ArrayNode replaced = agreements();
		replaced.set(1, replaced.get(0).deepCopy());
		cases.add(new InvalidBody(replaced, "AUT-VAL-007"));
		ArrayNode duplicate = agreements();
		duplicate.add(duplicate.get(0).deepCopy());
		cases.add(new InvalidBody(duplicate, "AUT-VAL-007"));
		ArrayNode unknown = agreements();
		((ObjectNode) unknown.get(0)).put("termsType", "UNKNOWN");
		cases.add(new InvalidBody(unknown, "CMN-VAL-001"));
		for (int i = 0; i < 3; i++) {
			for (String version : Arrays.asList("old", null, "", " ", "v".repeat(101), " v", "v\t")) {
				ArrayNode changed = agreements();
				((ObjectNode) changed.get(i)).put("termsVersion", version);
				cases.add(new InvalidBody(changed, "old".equals(version) ? "AUT-APP-014" : "AUT-VAL-008"));
			}
		}
		return cases.stream();
	}

	private record InvalidBody(JsonNode agreements, String code) {
	}

	private record ConsentRow(long user, String type, String version, Instant at) {
	}

	@EnableConfigurationProperties(TermsProperties.class)
	static class VersionBinding {
	}

	@TestConfiguration
	static class FixedClock {
		@Bean
		@Primary
		Clock signupClock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}
	}
}
