/**
 * Created at: 2026-12-24T04:44:32Z
 * Source scenario: TEST-PLAN-GH-439-DEV-MODERATION-INT-005
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.net.URI;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.ResultMatcher;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dnd.qello.answer.service.port.ObjectStoragePort;
import com.dnd.qello.answer.service.port.PresignedView;
import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.security.RawPassword;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;
import com.dnd.qello.direction.service.DirectionPresenceService;
import com.dnd.qello.notification.push.fcm.FcmAccessTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DevModerationScheduledDeliveryIntegrationTest extends DevModerationIntegrationSupport {

	@Autowired
	private ApplicationContext applicationContext;

	@Test
	@DisplayName("GH-439 INT-005: 실제 dev 예약 작업이 질문 한 건을 판정하고 수신함에 전달한다")
	void realSchedulerDeliversOneQuestion() throws Exception {
		assertThat(applicationContext.containsBean("answerModerationOpenAiRestClient")).isFalse();
		assertThat(applicationContext.containsBean("fcmRestClient")).isFalse();
		assertThat(applicationContext.getBeansOfType(FcmAccessTokenProvider.class)).isEmpty();
		promote("dev-rule-model-v1");
		var users = seedDirection();
		long postId = send(users, "실제 예약으로 전달될 질문");

		long deadline = System.nanoTime() + Duration.ofMinutes(1).toNanos();
		JsonNode cards = inbox(users.recipient());
		while (cards.isEmpty() && System.nanoTime() < deadline) {
			TimeUnit.MILLISECONDS.sleep(200);
			cards = inbox(users.recipient());
		}

		assertThat(cards).as("1분 안에 조회된 수신함").hasSize(1);
		assertThat(cards.get(0).path("postId").longValue()).isEqualTo(postId);
	}
}

@ActiveProfiles("dev")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ContextConfiguration(initializers = DevProfileBootIntegrationTest.IsolatedEnvironment.class)
abstract class DevModerationIntegrationSupport extends PostgisContainerIntegrationTestSupport {

	static final String RELEASES = "/admin/filtering/releases";
	static final String REASON = """
			{"reasonCode":"TEST","reasonText":"합성 허용·차단 확인"}
			""";
	private static final String LOGIN = "dev-moderation-fixture";
	private static final String PASSWORD = "example-only-operator-password";

	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	MockMvc mvc;
	@Autowired
	Clock clock;
	@Autowired
	private ObjectMapper json;
	@Autowired
	private DirectionPresenceService presence;
	@Autowired
	private OperatorSeedService operators;
	@Autowired
	private OperatorOtpEnrollmentService otp;
	@MockitoBean(enforceOverride = true)
	private ObjectStoragePort storage;

	@DynamicPropertySource
	static void isolatedDevProperties(DynamicPropertyRegistry registry) {
		registry.add("qello.media.bucket", () -> "gh439-fixture");
		registry.add("qello.auth.access-token.secret", () -> "fixture-only-access-key-at-least-32-bytes");
		registry.add("qello.direction.coordinate-protection.current-key-id", () -> "gh439-coordinate");
		registry.add("qello.direction.coordinate-protection.current-key-base64", () -> key((byte) 71));
		registry.add("qello.auth.operator-otp.current-key-id", () -> "gh439-otp");
		registry.add("qello.auth.operator-otp.current-key-base64", () -> key((byte) 72));
		registry.add("qello.notification.push.provider", () -> "noop");
		registry.add("qello.notification.push.token-protection.current-key-id", () -> "gh439-push");
		registry.add("qello.notification.push.token-protection.current-encryption-key-base64", () -> key((byte) 73));
		registry.add("qello.notification.push.token-protection.fingerprint-key-base64", () -> key((byte) 74));
	}

	private static String key(byte value) {
		byte[] bytes = new byte[32];
		Arrays.fill(bytes, value);
		return Base64.getEncoder().encodeToString(bytes);
	}

	@BeforeEach
	void stubStorageReads() throws Exception {
		when(storage.issueGetUrl(anyString(), any(Duration.class))).thenAnswer(invocation ->
				new PresignedView(URI.create("https://media.invalid/fixture").toURL(), clock.instant().plusSeconds(60)));
	}

	OperatorSession loginOperator() throws Exception {
		operators.seedIfAbsent(LoginId.of(LOGIN), new RawPassword(PASSWORD),
				"moderation-fixture", "KR", "ko-KR", "Asia/Seoul");
		OperatorTestAccounts.completePasswordChange(jdbc, LOGIN);
		OperatorTestAccounts.enrollOtp(otp, LOGIN);
		var csrfExchange = mvc.perform(get("/admin/csrf")).andExpect(status().isOk()).andReturn();
		JsonNode csrf = data(csrfExchange);
		String header = csrf.path("headerName").asText();
		String token = csrf.path("token").asText();
		Cookie[] cookies = csrfExchange.getResponse().getCookies();
		var pending = mvc.perform(post("/admin/login").header(header, token).cookie(cookies)
				.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(
						Map.of("loginId", LOGIN, "password", PASSWORD))))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
		Cookie authenticated = OperatorTestAccounts.passOtp(mvc, pending, header, token, cookies, jdbc, LOGIN, clock);
		var renewed = mvc.perform(get("/admin/csrf").cookie(authenticated))
				.andExpect(status().isOk()).andReturn();
		JsonNode fresh = data(renewed);
		return new OperatorSession(authenticated, fresh.path("headerName").asText(), fresh.path("token").asText(),
				renewed.getResponse().getCookies());
	}

	long promote(String model) throws Exception {
		var operator = loginOperator();
		long releaseId = createCandidate(operator, model);
		promoteCandidate(operator, releaseId);
		return releaseId;
	}

	long createCandidate(OperatorSession operator, String model) throws Exception {
		return data(mvc.perform(operator.write(post(RELEASES), json.writeValueAsString(Map.of(
				"normalizationRef", "normalization-v1", "localRulesetRef", "dev-provider-rules-v1",
				"categoryMappingRef", "dev-flagged-v1", "modelSnapshot", model))))
				.andExpect(status().isCreated()).andExpect(jsonPath("$.data.status").value("CANDIDATE"))
				.andReturn()).path("id").longValue();
	}

	void promoteCandidate(OperatorSession operator, long releaseId) throws Exception {
		transition(operator, releaseId, "offline-evaluation")
				.andExpect(jsonPath("$.data.status").value("OFFLINE_EVALUATED"));
		transition(operator, releaseId, "shadow").andExpect(jsonPath("$.data.status").value("SHADOW"));
		transition(operator, releaseId, "canary").andExpect(jsonPath("$.data.status").value("CANARY"));
		transition(operator, releaseId, "promote").andExpect(jsonPath("$.data.status").value("PROMOTED"));
	}

	ResultActions transition(OperatorSession operator, long releaseId, String action) throws Exception {
		return mvc.perform(operator.write(post(RELEASES + "/{id}/{action}", releaseId, action), REASON))
				.andExpect(status().isOk());
	}

	DirectionUsers seedDirection() {
		long sender = user("gh439-sender");
		long recipient = user("gh439-recipient");
		for (long user : List.of(sender, recipient)) {
			jdbc.update("""
					INSERT INTO location_consent_history (user_id, terms_version, action, recorded_at)
					VALUES (?, 'dev-v1', 'CONSENT', ?)
					""", user, Timestamp.from(clock.instant()));
		}
		var users = new DirectionUsers(sender, recipient, question(sender), jdbc.queryForObject(
				"SELECT id FROM direction_scheme WHERE code = 'OCTANT' AND status = 'ACTIVE'", Long.class));
		refreshPresence(users);
		return users;
	}

	private long user(String nickname) {
		return jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, coarse_region_code, status, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'KR', 'ACTIVE', 'ko-KR', 'Asia/Seoul', ?) RETURNING id
				""", Long.class, nickname);
	}

	private long question(long sender) {
		return jdbc.queryForObject("""
				INSERT INTO approved_question (source_type, status, question_text, answer_format, active_from,
				    active_until, approved_at, approved_by)
				VALUES ('OPERATOR', 'ACTIVE', '합성 질문', 'TEXT', ?, ?, ?, ?) RETURNING id
				""", Long.class, Timestamp.from(clock.instant().minusSeconds(30)),
				Timestamp.from(clock.instant().plus(Duration.ofDays(2))), Timestamp.from(clock.instant()), sender);
	}

	void refreshPresence(DirectionUsers users) {
		updatePresence(users.sender(), "37.5000", false);
		updatePresence(users.recipient(), "37.5010", true);
	}

	private void updatePresence(long user, String latitude, boolean receive) {
		presence.update(user, new DirectionPresenceService.UpdateCommand(new BigDecimal(latitude),
				new BigDecimal("127.0000"), BigDecimal.ONE, receive, clock.instant()));
	}

	long send(DirectionUsers users, String body) throws Exception {
		return data(send(users, "post-" + System.nanoTime(), body, List.of())
				.andExpect(status().isAccepted()).andReturn()).path("postId").longValue();
	}

	ResultActions send(DirectionUsers users, String key, String body, List<Long> mediaIds) throws Exception {
		var payload = json.createObjectNode().put("approvedQuestionId", users.question())
				.put("schemeId", users.scheme()).put("segmentKey", "N").put("bodyText", body);
		payload.set("mediaIds", json.valueToTree(mediaIds));
		return api(post("/api/v1/direction/posts").header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload)), users.sender());
	}

	long answer(DirectionUsers users, long postRecipient, String body) throws Exception {
		return data(submitAnswer(users, postRecipient, body, List.of())
				.andExpect(status().isAccepted()).andReturn()).path("answerId").longValue();
	}

	ResultActions submitAnswer(DirectionUsers users, long postRecipient, String body, List<Long> mediaIds)
			throws Exception {
		var payload = json.createObjectNode().put("bodyText", body);
		payload.set("mediaIds", json.valueToTree(mediaIds));
		return api(post("/api/v1/direction/inbox/{id}/answers", postRecipient)
				.header("Idempotency-Key", "answer-" + System.nanoTime()).contentType(MediaType.APPLICATION_JSON)
				.content(json.writeValueAsString(payload)), users.recipient());
	}

	JsonNode inbox(long recipient) throws Exception {
		return response(get("/api/v1/direction/inbox"), recipient, status().isOk()).path("cards");
	}

	JsonNode response(MockHttpServletRequestBuilder request, long user, ResultMatcher result) throws Exception {
		return data(api(request, user).andExpect(result).andReturn());
	}

	ResultActions api(MockHttpServletRequestBuilder request, long user) throws Exception {
		return mvc.perform(request.with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(Long.toString(user)))));
	}

	JsonNode data(MvcResult result) throws Exception {
		return json.readTree(result.getResponse().getContentAsByteArray()).path("data");
	}

	record DirectionUsers(long sender, long recipient, long question, long scheme) {
	}

	record OperatorSession(Cookie session, String header, String token, Cookie[] csrfCookies) {

		MockHttpServletRequestBuilder write(MockHttpServletRequestBuilder request, String body) {
			return request.cookie(session).cookie(csrfCookies).header(header, token)
					.contentType(MediaType.APPLICATION_JSON).content(body);
		}
	}
}
