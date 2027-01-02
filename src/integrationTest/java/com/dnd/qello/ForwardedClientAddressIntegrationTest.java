/**
 * Created at: 2026-12-04T03:58:58+09:00
 * Source scenario: TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-009 through INT-010
 */
package com.dnd.qello;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.TestPropertySource;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;

// dev 프로필은 Caddy 뒤에서 X-Forwarded-For를 클라이언트 주소로 받는다(D-7). 그 신뢰 경계는 Tomcat RemoteIpValve가
// 정하므로, valve를 거치지 않는 MockMvc가 아니라 내장 Tomcat에 실제 HTTP 연결로 확인한다.
//
// 연결은 언제나 127.0.0.1에서 온다. 그래서 같은 연결로 두 가지 신뢰 설정을 나눠 본다.
// - 루프백을 신뢰하는 설정(INT-009): 헤더가 한도 키와 접근 기록 주소가 되어야 한다. 이게 통과해야 아래 음성 결과가
//   "헤더를 아예 안 읽어서"가 아니라 "신뢰하지 않는 연결이라서"임을 말할 수 있다.
// - application-dev.yml의 실제 값(INT-010): Caddy 주소가 아닌 연결의 헤더는 버리고 연결 주소 하나로 센다.
//   값은 파일에서 읽는다. 하드코딩한 복사본은 dev 설정이 바뀌어도 그대로 통과한다.
//
// 두 설정은 서로 다른 Spring 컨텍스트라 @Nested로 나눈다. 바깥 클래스에는 Spring 설정을 두지 않는다. 두면 테스트 없는
// 세 번째 컨텍스트가 뜬다. 한도 카운터는 컨텍스트마다 하나라 시나리오끼리 문서용 주소(203.0.113.0/24)를 겹치지 않게 쓴다.
class ForwardedClientAddressIntegrationTest {

	private static final String COUNTRY_CODE = "KR";
	private static final String LOOPBACK = "127.0.0.1";
	private static final String RATE_LIMITED = "AUT-APP-007";
	private static final String UNKNOWN_LOGIN_ID = "qello-forwarded-nobody";

	@Nested
	@DisplayName("루프백을 신뢰 프록시로 둔 경우")
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
	@ActiveProfiles({"test", "account-persistence"})
	@TestPropertySource(properties = {
			"server.forward-headers-strategy=native",
			"server.tomcat.remoteip.internal-proxies=^127\\.0\\.0\\.1$",
			"qello.auth.rate-limit.device-registration.max-requests=2",
			"qello.auth.rate-limit.operator-login.max-requests=2"
	})
	class TrustedLoopbackProxy extends PostgisContainerIntegrationTestSupport {

		@LocalServerPort
		private int port;

		@Autowired
		private JdbcTemplate jdbcTemplate;

		@Autowired
		private ObjectMapper objectMapper;

		@BeforeEach
		void seedCountry() {
			insertCountry(jdbcTemplate);
		}

		@Test
		@DisplayName("TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-009: 신뢰 연결이 보낸 X-Forwarded-For가 기기 등록 한도의 키가 된다")
		void countsDeviceRegistrationByForwardedAddress() throws Exception {
			Http http = new Http(port, objectMapper);

			List<HttpResponse<String>> distinct = List.of(
					http.registerDevice("fwd-009-a1", "203.0.113.11"),
					http.registerDevice("fwd-009-a2", "203.0.113.12"),
					http.registerDevice("fwd-009-a3", "203.0.113.13"));
			List<HttpResponse<String>> same = List.of(
					http.registerDevice("fwd-009-b1", "203.0.113.14"),
					http.registerDevice("fwd-009-b2", "203.0.113.14"),
					http.registerDevice("fwd-009-b3", "203.0.113.14"));

			assertThat(distinct).extracting(HttpResponse::statusCode).containsExactly(201, 201, 201);
			assertThat(same).extracting(HttpResponse::statusCode).containsExactly(201, 201, 429);
			assertThat(http.errorCode(same.get(2))).isEqualTo(RATE_LIMITED);
		}

		@Test
		@DisplayName("TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-009: 신뢰 연결이 보낸 X-Forwarded-For가 운영자 접근 기록의 주소가 된다")
		void recordsForwardedAddressInOperatorAccessLog() throws Exception {
			Http http = new Http(port, objectMapper);
			String forwarded = "203.0.113.21";

			List<Integer> statuses = http.operatorLoginAttempts(List.of(forwarded, forwarded, forwarded));

			assertThat(statuses).containsExactly(401, 401, 429);
			assertThat(rateLimitedLoginAddresses(jdbcTemplate)).containsExactly(forwarded);
		}
	}

	@Nested
	@DisplayName("application-dev.yml의 신뢰 프록시 값을 쓴 경우")
	@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
	@ActiveProfiles({"test", "account-persistence"})
	@TestPropertySource(properties = {
			"qello.auth.rate-limit.device-registration.max-requests=2",
			"qello.auth.rate-limit.operator-login.max-requests=2"
	})
	class DevProfileProxyBoundary extends PostgisContainerIntegrationTestSupport {

		private static final String FORWARD_HEADERS_STRATEGY = "server.forward-headers-strategy";
		private static final String INTERNAL_PROXIES = "server.tomcat.remoteip.internal-proxies";

		@DynamicPropertySource
		static void devProxySettings(DynamicPropertyRegistry registry) throws IOException {
			Map<String, String> dev = devProfileValues();
			registry.add(FORWARD_HEADERS_STRATEGY, () -> dev.get(FORWARD_HEADERS_STRATEGY));
			registry.add(INTERNAL_PROXIES, () -> dev.get(INTERNAL_PROXIES));
		}

		// Spring이 dev 프로필을 켤 때와 같은 로더로 읽는다. 값이 빠지면 Spring 기본값(사설 대역과 루프백 전체 신뢰)이
		// 적용돼 이 시나리오가 다른 이유로 실패하므로, 여기서 먼저 멈춘다.
		private static Map<String, String> devProfileValues() throws IOException {
			List<PropertySource<?>> sources = new YamlPropertySourceLoader()
					.load("application-dev.yml", new ClassPathResource("application-dev.yml"));
			Map<String, String> values = new HashMap<>();
			for (String name : List.of(FORWARD_HEADERS_STRATEGY, INTERNAL_PROXIES)) {
				Object value = sources.stream().map(source -> source.getProperty(name))
						.filter(Objects::nonNull).findFirst().orElse(null);
				values.put(name, Objects.requireNonNull(value, "application-dev.yml에 " + name + "이 없다").toString());
			}
			return values;
		}

		@LocalServerPort
		private int port;

		@Autowired
		private JdbcTemplate jdbcTemplate;

		@Autowired
		private ObjectMapper objectMapper;

		@BeforeEach
		void seedCountry() {
			insertCountry(jdbcTemplate);
		}

		@Test
		@DisplayName("TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-010: Caddy가 아닌 연결의 위조 X-Forwarded-For는 버리고 연결 주소 하나로 세어 세 번째 등록이 429다")
		void ignoresForgedForwardedAddressFromUntrustedConnection() throws Exception {
			Http http = new Http(port, objectMapper);

			List<HttpResponse<String>> responses = List.of(
					http.registerDevice("fwd-010-a1", "203.0.113.31"),
					http.registerDevice("fwd-010-a2", "203.0.113.32"),
					http.registerDevice("fwd-010-a3", "203.0.113.33"));

			assertThat(responses).extracting(HttpResponse::statusCode).containsExactly(201, 201, 429);
			assertThat(http.errorCode(responses.get(2))).isEqualTo(RATE_LIMITED);
		}

		@Test
		@DisplayName("TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-010: Caddy가 아닌 연결의 운영자 접근 기록에는 위조 X-Forwarded-For가 아니라 연결 주소가 남는다")
		void recordsConnectionAddressInsteadOfForgedHeader() throws Exception {
			Http http = new Http(port, objectMapper);

			List<Integer> statuses = http
					.operatorLoginAttempts(List.of("203.0.113.41", "203.0.113.42", "203.0.113.43"));

			assertThat(statuses).containsExactly(401, 401, 429);
			assertThat(rateLimitedLoginAddresses(jdbcTemplate)).containsExactly(LOOPBACK);
			assertThat(jdbcTemplate.queryForList("SELECT client_address FROM operator_access_log", String.class))
					.isNotEmpty()
					.allMatch(LOOPBACK::equals);
		}
	}

	private static void insertCountry(JdbcTemplate jdbcTemplate) {
		jdbcTemplate.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES (?, NULL, 'Korea', 'COUNTRY')
				ON CONFLICT (code) DO NOTHING
				""", COUNTRY_CODE);
	}

	private static List<String> rateLimitedLoginAddresses(JdbcTemplate jdbcTemplate) {
		return jdbcTemplate.queryForList("""
				SELECT client_address FROM operator_access_log
				WHERE event_type = 'LOGIN_FAILED' AND result_code = ?
				ORDER BY id
				""", String.class, RATE_LIMITED);
	}

	// localhost 이름 해석에 따라 연결 주소가 ::1이 될 수 있어 127.0.0.1로 직접 연결한다. h2c 업그레이드 헤더가 섞이지
	// 않게 HTTP/1.1로 고정한다.
	private record Http(int port, ObjectMapper objectMapper, HttpClient client) {

		Http(int port, ObjectMapper objectMapper) {
			this(port, objectMapper, HttpClient.newBuilder()
					.version(HttpClient.Version.HTTP_1_1)
					.connectTimeout(Duration.ofSeconds(5))
					.build());
		}

		HttpResponse<String> registerDevice(String installationId, String forwardedFor) throws Exception {
			String body = """
					{
					  "installationId": "%s",
					  "platform": "IOS",
					  "countryCode": "%s",
					  "locale": "ko-KR",
					  "timezone": "Asia/Seoul",
					  "ageOver14Confirmed": true,
					  "agreements": %s
					}
					""".formatted(installationId, COUNTRY_CODE, TestTermsAgreements.JSON);
			return send(AppRequestHeaders.ios(request("/api/v1/auth/devices", forwardedFor))
					.header("Content-Type", "application/json")
					.POST(HttpRequest.BodyPublishers.ofString(body))
					.build());
		}

		// 실제 발급 흐름으로 CSRF 토큰을 받고, 없는 계정으로 로그인을 시도한다. 한도 안의 시도는 401, 넘으면 429이고
		// 429는 운영자 id 없이 접근 기록에 남는다.
		List<Integer> operatorLoginAttempts(List<String> forwardedFor) throws Exception {
			HttpResponse<String> issued = send(request("/admin/csrf", forwardedFor.get(0)).GET().build());
			assertThat(issued.statusCode()).isEqualTo(200);
			JsonNode csrf = objectMapper.readTree(issued.body()).get("data");
			String cookies = issued.headers().allValues("Set-Cookie").stream()
					.map(cookie -> cookie.split(";", 2)[0])
					.collect(Collectors.joining("; "));
			String body = "{\"loginId\":\"%s\",\"password\":\"example-wrong-password\"}".formatted(UNKNOWN_LOGIN_ID);
			List<Integer> statuses = new ArrayList<>();
			for (String address : forwardedFor) {
				statuses.add(send(request("/admin/login", address)
						.header(csrf.get("headerName").asText(), csrf.get("token").asText())
						.header("Cookie", cookies)
						.header("Content-Type", "application/json")
						.POST(HttpRequest.BodyPublishers.ofString(body))
						.build()).statusCode());
			}
			return statuses;
		}

		String errorCode(HttpResponse<String> response) throws IOException {
			return objectMapper.readTree(response.body()).path("errorDetail").path("code").asText();
		}

		private HttpRequest.Builder request(String path, String forwardedFor) {
			return HttpRequest.newBuilder(URI.create("http://" + LOOPBACK + ":" + port + path))
					.timeout(Duration.ofSeconds(10))
					.header("X-Forwarded-For", forwardedFor);
		}

		private HttpResponse<String> send(HttpRequest request) throws IOException, InterruptedException {
			return client.send(request, HttpResponse.BodyHandlers.ofString());
		}
	}
}
