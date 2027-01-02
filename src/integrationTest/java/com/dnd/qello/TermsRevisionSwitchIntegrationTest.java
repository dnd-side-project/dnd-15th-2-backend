/**
 * Created at: 2026-12-24T18:18:41+09:00
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-001
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-002
 */
package com.dnd.qello;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TermsRevisionSwitchIntegrationTest.ClockConfig.class)
class TermsRevisionSwitchIntegrationTest extends PostgisContainerIntegrationTestSupport {

	// 실제 토큰을 검사하므로 테스트 시각은 현재와 가깝게 두고 약관 경계만 이동한다.
	private static final Instant V2_AT = Instant.now().truncatedTo(ChronoUnit.SECONDS).minusSeconds(30);
	private static final Instant BEFORE_V2 = V2_AT.minusSeconds(1);
	private static final Instant V3_AT = V2_AT.plusSeconds(10);
	private static final List<String> SIGNUP_TABLES = List.of("user_account", "device_credential",
			"terms_consent_history", "location_consent_history");

	@LocalServerPort
	private int port;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private AdjustableClock clock;

	@DynamicPropertySource
	static void schedule(DynamicPropertyRegistry registry) {
		for (String type : List.of("service", "privacy", "location")) {
			revision(registry, type, 0, "v1", V2_AT.minusSeconds(60));
			revision(registry, type, 1, "v2", V2_AT);
		}
		revision(registry, "location", 2, "v3", V3_AT);
		registry.add("qello.terms.location[2].requires-reconsent", () -> true);
	}

	private static void revision(DynamicPropertyRegistry registry, String type, int index, String version, Instant at) {
		String prefix = "qello.terms." + type + "[" + index + "].";
		registry.add(prefix + "version", () -> version);
		registry.add(prefix + "effective-at", at::toString);
	}

	@AfterEach
	void removeFixtures() {
		clock.set(BEFORE_V2);
		jdbc.update("DELETE FROM active_user_presence");
		for (String table : SIGNUP_TABLES.reversed()) {
			jdbc.update("DELETE FROM " + table);
		}
	}

	@ParameterizedTest
	@CsvSource({"-1,v1,201", "-1,v2,400", "0,v1,400", "0,v2,201"})
	@DisplayName("INT-001: 가입은 시행 1초 전과 정각의 현재 버전만 허용하며 실패는 어떤 행도 남기지 않는다")
	void switchesSignupAtEffectiveInstant(long secondsFromBoundary, String submittedVersion, int expectedStatus)
			throws Exception {
		clock.set(V2_AT.plusSeconds(secondsFromBoundary));
		try (HttpClient client = HttpClient.newHttpClient()) {
			var response = signup(client, submittedVersion);

			assertThat(response.statusCode()).isEqualTo(expectedStatus);
			if (expectedStatus == 400) {
				assertThat(body(response).at("/errorDetail/code").asText()).isEqualTo("AUT-APP-014");
				assertThat(signupCounts()).containsExactly(0, 0, 0, 0);
			} else {
				assertThat(signupCounts()).containsExactly(1, 1, 2, 1);
				assertThat(jdbc.queryForList("SELECT terms_version FROM terms_consent_history", String.class))
						.containsExactly(submittedVersion, submittedVersion);
				assertThat(locationHistory()).containsExactly(submittedVersion);
			}
		}
	}

	@Test
	@DisplayName("INT-002: 일반 개정은 기존 위치 동의를 유지하고 재동의 필요 개정 후에는 새 동의가 있어야 갱신된다")
	void keepsLocationAccessUntilRequiredRevision() throws Exception {
		clock.set(BEFORE_V2);
		try (HttpClient client = HttpClient.newHttpClient()) {
			var signup = signup(client, "v1");
			assertThat(signup.statusCode()).isEqualTo(201);
			String token = body(signup).at("/data/accessToken").asText();

			clock.set(V2_AT);
			assertPresenceApplied(updatePresence(client, token));
			assertThat(locationHistory()).containsExactly("v1");

			clock.set(V3_AT);
			var rejected = updatePresence(client, token);
			assertThat(rejected.statusCode()).isEqualTo(403);
			assertThat(body(rejected).at("/errorDetail/code").asText()).isEqualTo("DIR-APP-009");
			assertThat(locationHistory()).containsExactly("v1");

			var consent = client.send(request("/api/v1/location-consents").header("Authorization", "Bearer " + token)
					.POST(HttpRequest.BodyPublishers.ofString("{\"termsVersion\":\"v3\"}")).build(),
					HttpResponse.BodyHandlers.ofString());
			assertThat(consent.statusCode()).isEqualTo(200);
			assertThat(locationHistory()).containsExactly("v1", "v3");
			assertPresenceApplied(updatePresence(client, token));
		}
	}

	private List<String> locationHistory() {
		return jdbc.queryForList("SELECT terms_version FROM location_consent_history ORDER BY id", String.class);
	}

	private int[] signupCounts() {
		return SIGNUP_TABLES.stream()
				.mapToInt(table -> jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class)).toArray();
	}

	private HttpResponse<String> signup(HttpClient client, String version) throws Exception {
		String json = """
				{"installationId":"terms-switch-installation","platform":"IOS","countryCode":"KR",
				"locale":"ko-KR","timezone":"Asia/Seoul","ageOver14Confirmed":true,"agreements":[
				{"termsType":"SERVICE","termsVersion":"%s"},{"termsType":"PRIVACY","termsVersion":"%s"},
				{"termsType":"LOCATION","termsVersion":"%s"}]}
				""".formatted(version, version, version);
		return client.send(request("/api/v1/auth/devices").POST(HttpRequest.BodyPublishers.ofString(json)).build(),
				HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> updatePresence(HttpClient client, String token) throws Exception {
		String json = """
				{"latitude":37.5,"longitude":127.0,"accuracyMeters":5,"receiveAllowed":true,"observedAt":"%s"}
				""".formatted(clock.instant());
		return client.send(request("/api/v1/direction/presence").header("Authorization", "Bearer " + token)
				.PUT(HttpRequest.BodyPublishers.ofString(json)).build(), HttpResponse.BodyHandlers.ofString());
	}

	private void assertPresenceApplied(HttpResponse<String> response) throws Exception {
		assertThat(response.statusCode()).isEqualTo(200);
		assertThat(body(response).at("/data/applied").asBoolean()).isTrue();
	}

	private JsonNode body(HttpResponse<String> response) throws Exception {
		return mapper.readTree(response.body());
	}

	private HttpRequest.Builder request(String path) {
		return AppRequestHeaders.ios(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + path)))
				.timeout(Duration.ofSeconds(10)).header("Content-Type", "application/json");
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockConfig {
		@Bean
		@Primary
		AdjustableClock termsSwitchClock() {
			return new AdjustableClock();
		}
	}

	static final class AdjustableClock extends Clock {
		private final AtomicReference<Instant> now = new AtomicReference<>(BEFORE_V2);

		void set(Instant value) {
			now.set(value);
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
			return now.get();
		}
	}
}
