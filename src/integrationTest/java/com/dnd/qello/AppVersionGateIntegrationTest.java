/**
 * Created at: 2027-01-02T14:51:14+09:00
 * Source scenario: TEST-PLAN-GH-479-APP-VERSION-GATE-INT-001 through INT-009, INT-011, INT-013
 */
package com.dnd.qello;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;

import jakarta.servlet.ServletContext;
import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.FilterChainProxy;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.filter.CorsFilter;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.OperatorAppService;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.security.RawPassword;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.auth.token.AccessTokenProperties;
import com.dnd.qello.filtering.service.FilterReleaseRegistryService;
import com.dnd.qello.notification.domain.Notification;
import com.dnd.qello.notification.domain.NotificationDelivery;
import com.dnd.qello.notification.domain.NotificationStatus;
import com.dnd.qello.notification.domain.NotificationType;
import com.dnd.qello.notification.domain.OutboxAggregateType;
import com.dnd.qello.notification.domain.OutboxEvent;
import com.dnd.qello.notification.domain.OutboxEventType;
import com.dnd.qello.notification.domain.PushDevice;
import com.dnd.qello.notification.domain.PushDeviceStatus;
import com.dnd.qello.notification.domain.PushPlatform;
import com.dnd.qello.notification.repository.NotificationRepository;
import com.dnd.qello.notification.repository.OutboxEventRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.head;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class AppVersionGateIntegrationTest extends PostgisContainerIntegrationTestSupport {

	static final String INBOX = "/api/v1/direction/inbox";
	static final String POSTS = "/api/v1/direction/posts";
	static final String PLATFORM = "X-App-Platform";
	static final String VERSION = "X-App-Version";
	static final String OLD = "1.0.0";
	static final String SUPPORTED = "1.0.1";
	private static final String BOOTSTRAP = "/api/v1/app/bootstrap";
	private static final String POLICIES = "/api/v1/operator/app/version-policies";
	private static final String SIGNUP = "/api/v1/auth/devices";
	private static final String REISSUE = "/api/v1/auth/token";
	private static final String WITHDRAWAL = "/api/v1/users/me/withdrawal";
	private static final String STORE = "android-store-fixture";
	private static final String LOGIN = "version-gate-fixture";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ObjectMapper json;
	@Autowired
	private Clock clock;
	@Autowired
	private AccessTokenIssuer tokens;
	@Autowired
	private BootstrapCache cache;
	@Autowired
	private OperatorAppService policies;
	@Autowired
	private OperatorSeedService seeder;
	@Autowired
	private OperatorOtpEnrollmentService enrollment;
	@Autowired
	private FilterReleaseRegistryService releases;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private AccessTokenProperties tokenProperties;
	@Autowired
	private JwtEncoder encoder;
	@Autowired
	private FilterChainProxy security;
	@Autowired
	private ServletContext servletContext;
	@Autowired
	private NotificationRepository notifications;
	@Autowired
	private OutboxEventRepository outbox;
	private final List<Long> registered = new ArrayList<>();
	private final List<Long> notificationEvents = new ArrayList<>();
	private long user;
	private String bearer;
	private String key;

	@BeforeEach
	void prepare() {
		cache.invalidate();
		user = createUser(jdbc);
		bearer = "Bearer " + tokens.issue(user, AccountRole.USER, 1L).value();
		key = UUID.randomUUID().toString();
	}

	static long createUser(JdbcTemplate jdbc) {
		return jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', 'KR', 'ko-KR', 'Asia/Seoul', 'version-gate') RETURNING id
				""", Long.class);
	}

	@AfterEach
	void cleanUp() {
		cleanUpQuestions(jdbc, user);
		for (long id : registered) {
			jdbc.update("""
					DELETE FROM notification_delivery WHERE notification_id IN
					(SELECT id FROM notification WHERE recipient_id = ?)
					""", id);
			jdbc.update("DELETE FROM notification WHERE recipient_id = ?", id);
			jdbc.update("DELETE FROM push_device WHERE user_id = ?", id);
			jdbc.update("DELETE FROM active_user_presence WHERE user_id = ?", id);
			jdbc.update("DELETE FROM terms_consent_history WHERE user_id = ?", id);
			jdbc.update("DELETE FROM location_consent_history WHERE user_id = ?", id);
			jdbc.update("DELETE FROM device_credential WHERE user_id = ?", id);
			jdbc.update("DELETE FROM user_account WHERE id = ?", id);
		}
		notificationEvents.forEach(id -> jdbc.update("DELETE FROM outbox_event WHERE id = ?", id));
		jdbc.update("""
				DELETE FROM spring_session WHERE principal_name IN
				(SELECT user_id::text FROM operator_credential WHERE login_id = ?)
				""", LOGIN);
		jdbc.update("DELETE FROM user_account WHERE id IN (SELECT user_id FROM operator_credential WHERE login_id = ?)",
				LOGIN);
		jdbc.update("DELETE FROM app_version_policy");
		cache.invalidate();
	}

	static void cleanUpQuestions(JdbcTemplate jdbc, long user) {
		for (long postId : jdbc.queryForList("SELECT id FROM direction_post WHERE sender_id = ?", Long.class, user)) {
			jdbc.update("""
					DELETE FROM filter_job_status_history WHERE filter_job_id IN
					(SELECT id FROM filter_job WHERE target_type = 'DIRECTION_POST' AND target_id = ?)
					""", postId);
			jdbc.update("DELETE FROM filter_job WHERE target_type = 'DIRECTION_POST' AND target_id = ?", postId);
			jdbc.update("DELETE FROM outbox_event WHERE aggregate_type = 'DIRECTION_POST' AND aggregate_id = ?",
					postId);
			jdbc.update("DELETE FROM post_recipient WHERE post_id = ?", postId);
			jdbc.update("DELETE FROM post_audience WHERE post_id = ?", postId);
			jdbc.update("DELETE FROM direction_post WHERE id = ?", postId);
		}
		jdbc.update("DELETE FROM approved_question WHERE approved_by = ?", user);
		jdbc.update("DELETE FROM active_user_presence WHERE user_id = ?", user);
		jdbc.update("DELETE FROM location_consent_history WHERE user_id = ?", user);
		jdbc.update("DELETE FROM user_account WHERE id = ?", user);
	}

	@Test
	@DisplayName("INT-001: 유효한 같은 토큰도 최소 미만이면 받은·보낸 질문을 볼 수 없다")
	void blocksBothListsBelowMinimum() throws Exception {
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		assertListsOk(SUPPORTED);
		assertAll(
				() -> upgradeRequired(mvc.perform(app(get(INBOX), OLD))),
				() -> upgradeRequired(mvc.perform(app(get(POSTS), OLD))));
	}

	@Test
	@DisplayName("INT-002: 구버전 제출은 행을 남기거나 멱등 키를 소비하지 않는다")
	void blocksQuestionWithoutConsumingItsKey() throws Exception {
		var question = prepareQuestion();
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		assertBlockedSubmission(question);
		assertSubmissionAccepted(question, SUPPORTED);
	}

	@Test
	@DisplayName("INT-007: 운영자 정책 커밋 직후 예열된 같은 세션의 목록과 쓰기를 차단한다")
	void appliesCommittedPolicyToExistingSession() throws Exception {
		var question = prepareQuestion();
		var operator = loginOperator();
		setPolicy(DevicePlatform.ANDROID, OLD);
		assertListsOk(OLD);
		assertBootstrap(OLD);
		new TransactionTemplate(transactions).executeWithoutResult(tx -> {
			setPolicy(DevicePlatform.ANDROID, SUPPORTED);
			tx.setRollbackOnly();
		});
		assertListsOk(OLD);
		assertBootstrap(OLD);
		changeMinimum(operator, SUPPORTED);
		assertAll(
				() -> upgradeRequired(mvc.perform(app(get(INBOX), OLD))),
				() -> upgradeRequired(mvc.perform(app(get(POSTS), OLD))),
				() -> assertBlockedSubmission(question),
				() -> assertBootstrap(SUPPORTED));
		changeMinimum(operator, OLD);
		assertListsOk(OLD);
		assertSubmissionAccepted(question, OLD);
	}

	@Test
	@DisplayName("INT-002 양성 대조: 지원 버전의 유효한 질문은 실제로 저장된다")
	void supportedQuestionControlsTheReproduction() throws Exception {
		var question = prepareQuestion();
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		assertSubmissionAccepted(question, SUPPORTED);
	}

	@Test
	@DisplayName("INT-003: 구버전 판정은 만료·무토큰·잘못된 역할보다 먼저 실행된다")
	void evaluatesVersionBeforeBearerAuthentication() throws Exception {
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		String expired = expiredBearer();
		String operator = "Bearer " + tokens.issue(user, AccountRole.OPERATOR, 1L).value();
		for (String authorization : List.of(expired, "", operator)) {
			upgradeRequired(mvc.perform(list("ANDROID", OLD, authorization)));
		}
		mvc.perform(list("ANDROID", SUPPORTED, expired)).andExpect(status().isUnauthorized());
		mvc.perform(list("ANDROID", SUPPORTED, "")).andExpect(status().isUnauthorized());
		mvc.perform(list("ANDROID", SUPPORTED, operator)).andExpect(status().isForbidden());
		invalidHeader(get(INBOX).header(HttpHeaders.AUTHORIZATION, expired), PLATFORM, "APP-VAL-004");
	}

	@Test
	@DisplayName("INT-004: 구버전 가입은 계정·기기·약관을 만들지 않고 동일 입력은 지원 버전에서 성공한다")
	void blocksSignupBeforeAnyWrites() throws Exception {
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		String installation = UUID.randomUUID().toString();
		var before = registrationRows();
		upgradeRequired(mvc.perform(headers(signup(installation), "ANDROID", OLD)));
		assertThat(registrationRows()).isEqualTo(before);
		register(installation);
		assertThat(count("user_account")).isEqualTo(before.getFirst() + 1);
	}

	@Test
	@DisplayName("INT-005: 구버전 재발급은 기존 기기 자격 행을 건드리지 않는다")
	void preservesDeviceCredentialOnBlockedReissue() throws Exception {
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		var device = register(UUID.randomUUID().toString());
		String sql = "SELECT to_jsonb(t)::text FROM device_credential t WHERE user_id = ?";
		String before = jdbc.queryForObject(sql, String.class, device.userId());
		upgradeRequired(mvc.perform(reissue(device, OLD)));
		assertThat(before.equals(jdbc.queryForObject(sql, String.class, device.userId())))
				.as("device credential row unchanged").isTrue();
		mvc.perform(reissue(device, SUPPORTED)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.accessToken").isNotEmpty());
	}

	@Test
	@DisplayName("INT-006: 구버전 탈퇴 요청과 철회는 두 계정과 연관 행을 보존한다")
	void blocksWithdrawalAndCancellationBeforeMutations() throws Exception {
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		var active = register(UUID.randomUUID().toString());
		var pending = register(UUID.randomUUID().toString());
		prepareWithdrawalState(active);
		mvc.perform(withdrawal(post(WITHDRAWAL), pending, SUPPORTED)).andExpect(status().isOk());
		var before = withdrawalRows();
		upgradeRequired(mvc.perform(withdrawal(post(WITHDRAWAL), active, OLD)));
		upgradeRequired(mvc.perform(withdrawal(delete(WITHDRAWAL), pending, OLD)));
		assertThat(before.equals(withdrawalRows())).as("withdrawal-related rows unchanged").isTrue();
		mvc.perform(withdrawal(post(WITHDRAWAL), active, SUPPORTED)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("WITHDRAWAL_PENDING"));
		mvc.perform(withdrawal(delete(WITHDRAWAL), pending, SUPPORTED)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("ACTIVE"));
	}

	@Test
	@DisplayName("INT-008: 정책은 플랫폼별로 독립적이고 권장 버전 미만은 허용된다")
	void isolatesPoliciesByPlatform() throws Exception {
		setPolicy(DevicePlatform.ANDROID, "1.10.0");
		upgradeRequired(mvc.perform(list("ANDROID", "1.9.0", bearer)));
		mvc.perform(list("ANDROID", "1.10.0", bearer)).andExpect(status().isOk());
		mvc.perform(list("IOS", "1.9.0", bearer)).andExpect(status().isOk());
		invalidHeader(get(INBOX).header(HttpHeaders.AUTHORIZATION, bearer), PLATFORM, "APP-VAL-004");
		setPolicy(DevicePlatform.IOS, "1.9.0");
		mvc.perform(list("IOS", "1.9.0", bearer)).andExpect(status().isOk());
		mvc.perform(list("IOS", "1.10.0", bearer)).andExpect(status().isOk());
		upgradeRequired(mvc.perform(list("ANDROID", "1.9.0", bearer)));
		setPolicy(DevicePlatform.ANDROID, "1.9.0");
		setPolicy(DevicePlatform.IOS, "1.10.0");
		upgradeRequired(mvc.perform(list("IOS", "1.9.0", bearer)));
		mvc.perform(list("ANDROID", "1.9.0", bearer)).andExpect(status().isOk());
	}

	@Test
	@DisplayName("INT-009: 목록과 공개 가입에서 누락·오류·중복을 400으로 쓰기 전에 거절한다")
	void rejectsRawHeadersBeforeAuthOrSignup() throws Exception {
		var before = registrationRows();
		String installation = UUID.randomUUID().toString();
		assertInvalidHeaders(() -> get(INBOX));
		assertInvalidHeaders(() -> signup(installation));
		assertThat(registrationRows()).isEqualTo(before);
	}

	@Test
	@DisplayName("INT-011: 정확한 공개 GET bootstrap만 버전 검사에서 제외된다")
	void limitsBootstrapExemptionToExactGet() throws Exception {
		setPolicy(DevicePlatform.ANDROID, SUPPORTED);
		assertBootstrap(SUPPORTED);
		for (var request : List.of(headers(get(BOOTSTRAP), "ANDROID", OLD),
				headers(get(BOOTSTRAP), "unknown", "wrong"))) {
			mvc.perform(request.param("platform", "ANDROID")).andExpect(status().isOk())
					.andExpect(jsonPath("$.data.versionPolicy.minimumSupportedVersion").value(SUPPORTED))
					.andExpect(jsonPath("$.data.versionPolicy.storeUrl").value(STORE));
		}
		mvc.perform(get(BOOTSTRAP)).andExpect(status().isBadRequest());
		for (var request : List.of(post(BOOTSTRAP), head(BOOTSTRAP), get(BOOTSTRAP + "/"), get(BOOTSTRAP + "-extra"))) {
			mvc.perform(headers(request, "ANDROID", OLD)).andExpect(status().is(426));
		}
		mvc.perform(get(BOOTSTRAP).param("platform", "ANDROID").header(HttpHeaders.AUTHORIZATION, expiredBearer()))
				.andExpect(status().isUnauthorized());
	}

	@Test
	@DisplayName("INT-013: 앱 체인만 게이트를 포함하고 관리·운영자·문서는 헤더 없이 기존대로 동작한다")
	void keepsVersionGateLocalToAppChain() throws Exception {
		var filters = filterNames(INBOX);
		String gate = "AppVersionGateFilter";
		assertThat(filters.stream().filter(gate::equals)).hasSize(1);
		assertThat(filters.indexOf(gate)).isGreaterThan(filters.indexOf(CorsFilter.class.getSimpleName()))
				.isLessThan(filters.indexOf(BearerTokenAuthenticationFilter.class.getSimpleName()));
		for (String path : List.of(POLICIES, "/admin/login", "/v3/api-docs", "/actuator/health", "/other")) {
			assertThat(filterNames(path)).doesNotContain(gate);
		}
		assertThat(servletContext.getFilterRegistrations().values().stream().map(r -> r.getClassName()))
				.noneMatch(name -> name.endsWith("." + gate));
		var operator = loginOperator();
		mvc.perform(operator.attach(get(POLICIES))).andExpect(status().isOk());
		mvc.perform(get(POLICIES)).andExpect(status().isUnauthorized());
		mvc.perform(put(POLICIES + "/ANDROID").cookie(operator.session())).andExpect(status().isForbidden());
		mvc.perform(get("/admin/login")).andExpect(status().isOk());
		mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
	}

	private List<String> filterNames(String path) {
		var request = new MockHttpServletRequest(servletContext, "GET", path);
		request.setServletPath(path);
		return security.getFilterChains().stream().filter(chain -> chain.matches(request)).findFirst().orElseThrow()
				.getFilters().stream().map(filter -> filter.getClass().getSimpleName()).toList();
	}

	private String expiredBearer() {
		var issued = clock.instant().minus(Duration.ofMinutes(15));
		var claims = JwtClaimsSet.builder().issuer(tokenProperties.issuer())
				.audience(List.of(tokenProperties.audience())).subject(Long.toString(user)).issuedAt(issued)
				.expiresAt(issued.plusSeconds(60)).claim("role", "USER").claim("did", 1L).build();
		var header = JwsHeader.with(MacAlgorithm.HS256).build();
		return "Bearer " + encoder.encode(JwtEncoderParameters.from(header, claims))
				.getTokenValue();
	}

	private void assertInvalidHeaders(Supplier<MockHttpServletRequestBuilder> request)
			throws Exception {
		for (String value : List.of("", " ", "WEB", "ios", "ANDROID,IOS")) {
			invalidHeader(headers(request.get(), value, OLD), PLATFORM, "APP-VAL-004");
		}
		invalidHeader(request.get(), PLATFORM, "APP-VAL-004");
		invalidHeader(headers(request.get(), "ANDROID", OLD).header(PLATFORM, "ANDROID"), PLATFORM, "APP-VAL-004");
		invalidHeader(headers(request.get(), "unknown", "wrong"), PLATFORM, "APP-VAL-004");
		invalidHeader(request.get().header(PLATFORM, "ANDROID"), VERSION, "APP-VAL-001");
		for (String value : List.of("", " ", "1.2", "-1.0.0", "1.0.0-rc", "2147483648.0.0", "1.0.0,1.0.1")) {
			invalidHeader(headers(request.get(), "ANDROID", value), VERSION, "APP-VAL-001");
		}
		invalidHeader(headers(request.get(), "ANDROID", OLD).header(VERSION, OLD), VERSION, "APP-VAL-001");
	}

	private void invalidHeader(MockHttpServletRequestBuilder request, String field, String code) throws Exception {
		mvc.perform(request).andExpect(status().isBadRequest()).andExpect(jsonPath("$.errorDetail.field").value(field))
				.andExpect(jsonPath("$.errorDetail.code").value(code)).andExpect(jsonPath("$.data").doesNotExist());
	}

	private void prepareWithdrawalState(Registered device) throws Exception {
		var now = clock.instant();
		jdbc.update("""
				INSERT INTO location_consent_history (user_id, terms_version, action, recorded_at)
				VALUES (?, 'test-v1', 'CONSENT', ?)
				""", device.userId(), Timestamp.from(now.minusSeconds(120)));
		mvc.perform(withdrawal(put("/api/v1/direction/presence"), device, SUPPORTED)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"latitude":37.512345,"longitude":127.098765,"accuracyMeters":1,
						 "receiveAllowed":true,"observedAt":"%s"}
						""".formatted(now))).andExpect(status().isOk());
		var push = notifications.saveDevice(new PushDevice(null, device.userId(), PushPlatform.ANDROID,
				new byte[]{1}, UUID.randomUUID().toString(), PushDeviceStatus.ACTIVE, now, null));
		var event = outbox.save(OutboxEvent.pending(OutboxAggregateType.POST_RECIPIENT, device.userId(),
				OutboxEventType.RECIPIENTS_CONFIRMED, key, "{}", now));
		notificationEvents.add(event.id());
		var notification = notifications.save(new Notification(null, device.userId(), event.id(),
				NotificationType.DIRECTION_POST_RECEIVED, key, null, null, null, NotificationStatus.UNREAD, now, null));
		notifications.saveDelivery(NotificationDelivery.pending(notification.id(), push.id(), now));
	}

	private List<String> withdrawalRows() {
		return List
				.of("user_account", "device_credential", "push_device", "notification_delivery", "active_user_presence",
						"location_consent_history", "terms_consent_history")
				.stream()
				.map(table -> jdbc.queryForObject(
						"SELECT coalesce(jsonb_agg(to_jsonb(t) ORDER BY to_jsonb(t)::text)::text, '[]') FROM " + table
								+ " t",
						String.class))
				.toList();
	}

	private List<Integer> registrationRows() {
		return List.of(count("user_account"), count("device_credential"), count("terms_consent_history"),
				count("location_consent_history"));
	}

	private Registered register(String installation) throws Exception {
		JsonNode result = json.readTree(mvc.perform(headers(signup(installation), "ANDROID", SUPPORTED))
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString()).path("data");
		long id = result.path("userId").asLong();
		registered.add(id);
		return new Registered(id, installation, result.path("deviceSecret").asText(),
				result.path("accessToken").asText());
	}

	private MockHttpServletRequestBuilder signup(String installation) {
		return post(SIGNUP).contentType(MediaType.APPLICATION_JSON).content("""
				{"installationId":"%s","platform":"ANDROID","countryCode":"KR",
				 "locale":"ko-KR","timezone":"Asia/Seoul","nickname":"바람%s","ageOver14Confirmed":true,"agreements":%s}
				""".formatted(installation, installation.substring(0, 8), TestTermsAgreements.JSON));
	}

	private MockHttpServletRequestBuilder reissue(Registered device, String version) {
		return headers(post(REISSUE), "ANDROID", version).contentType(MediaType.APPLICATION_JSON).content("""
				{"installationId":"%s","deviceSecret":"%s"}
				""".formatted(device.installation(), device.credential()));
	}

	private MockHttpServletRequestBuilder withdrawal(
			MockHttpServletRequestBuilder request, Registered device, String version) {
		return headers(request, "ANDROID", version).header(HttpHeaders.AUTHORIZATION, "Bearer " + device.token());
	}

	private Question prepareQuestion() throws Exception {
		return prepareQuestion(jdbc, mvc, releases, user, clock.instant(), bearer);
	}

	static Question prepareQuestion(JdbcTemplate jdbc, MockMvc mvc, FilterReleaseRegistryService releases,
			long user, Instant now, String bearer) throws Exception {
		jdbc.update("""
				INSERT INTO location_consent_history (user_id, terms_version, action, recorded_at)
				VALUES (?, 'test-v1', 'CONSENT', ?)
				""", user, Timestamp.from(now.minusSeconds(120)));
		mvc.perform(headers(put("/api/v1/direction/presence"), "ANDROID", SUPPORTED)
				.header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"latitude":37.512345,"longitude":127.098765,"accuracyMeters":1,
						 "receiveAllowed":true,"observedAt":"%s"}
						""".formatted(now))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.applied").value(true));
		long id = jdbc.queryForObject(
				"""
						INSERT INTO approved_question (source_type, status, question_text, answer_format, active_from, approved_at, approved_by)
						VALUES ('OPERATOR', 'ACTIVE', 'version gate question', 'TEXT', ?, ?, ?) RETURNING id
						""",
				Long.class, Timestamp.from(now.minusSeconds(120)), Timestamp.from(now), user);
		long scheme = jdbc.queryForObject("SELECT id FROM direction_scheme WHERE code = 'OCTANT' AND status = 'ACTIVE'",
				Long.class);
		AnswerModerationReleaseTestFixture.promotedRelease(releases, 1L);
		return new Question(id, scheme);
	}

	private void assertBlockedSubmission(Question question) throws Exception {
		var before = questionRows();
		upgradeRequired(mvc.perform(submission(question, OLD)));
		assertThat(questionRows()).isEqualTo(before);
		upgradeRequired(mvc.perform(submission(question, OLD)));
		assertThat(questionRows()).isEqualTo(before);
	}

	private void assertSubmissionAccepted(Question question, String version) throws Exception {
		int before = count("direction_post");
		mvc.perform(submission(question, version)).andExpect(status().isAccepted());
		assertThat(count("direction_post")).isEqualTo(before + 1);
	}

	private List<Integer> questionRows() {
		return List.of(count("direction_post"), count("post_audience"), count("post_recipient"),
				count("outbox_event"), count("filter_job"), count("filter_job_status_history"));
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
	}

	private MockHttpServletRequestBuilder submission(Question question, String version) {
		return submission(question, version, bearer, key);
	}

	static MockHttpServletRequestBuilder submission(Question question, String version, String bearer, String key) {
		return headers(post(POSTS), "ANDROID", version).header(HttpHeaders.AUTHORIZATION, bearer)
				.header("Idempotency-Key", key)
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"approvedQuestionId":%d,"schemeId":%d,"segmentKey":"N","bodyText":"Version gate","mediaIds":[]}
						""".formatted(question.id(), question.scheme()));
	}

	private MockHttpServletRequestBuilder app(MockHttpServletRequestBuilder request, String version) {
		return headers(request, "ANDROID", version).header(HttpHeaders.AUTHORIZATION, bearer);
	}

	private MockHttpServletRequestBuilder list(String platform, String version, String authorization) {
		var request = headers(get(INBOX), platform, version);
		return authorization.isEmpty() ? request : request.header(HttpHeaders.AUTHORIZATION, authorization);
	}

	static MockHttpServletRequestBuilder headers(MockHttpServletRequestBuilder request, String platform,
			String version) {
		return request.header(PLATFORM, platform).header(VERSION, version);
	}

	private void assertListsOk(String version) throws Exception {
		mvc.perform(app(get(INBOX), version)).andExpect(status().isOk());
		mvc.perform(app(get(POSTS), version)).andExpect(status().isOk());
	}

	static void upgradeRequired(ResultActions result) throws Exception {
		result.andExpect(status().is(426)).andExpect(jsonPath("$.errorDetail.code").value("APP-APP-001"))
				.andExpect(jsonPath("$.data").doesNotExist());
	}

	private void setPolicy(DevicePlatform platform, String minimum) {
		policies.updatePolicy(platform, AppVersion.parse(minimum, "minimum"), new AppVersion(2, 0, 0), STORE);
	}

	private void assertBootstrap(String minimum) throws Exception {
		mvc.perform(get(BOOTSTRAP).param("platform", "ANDROID")).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.versionPolicy.minimumSupportedVersion").value(minimum))
				.andExpect(jsonPath("$.data.versionPolicy.latestVersion").value("2.0.0"))
				.andExpect(jsonPath("$.data.versionPolicy.storeUrl").value(STORE));
	}

	private OperatorSession loginOperator() throws Exception {
		var password = new RawPassword(UUID.randomUUID().toString());
		seeder.seedIfAbsent(LoginId.of(LOGIN), password, LOGIN, "KR", "ko-KR", "Asia/Seoul");
		OperatorTestAccounts.completePasswordChange(jdbc, LOGIN);
		OperatorTestAccounts.enrollOtp(enrollment, LOGIN);
		var csrf = mvc.perform(get("/admin/csrf")).andExpect(status().isOk()).andReturn().getResponse();
		var data = json.readTree(csrf.getContentAsString()).path("data");
		String header = data.path("headerName").asText();
		String value = data.path("token").asText();
		var credentials = json.createObjectNode().put("loginId", LOGIN).put("password", password.value());
		var pending = mvc.perform(post("/admin/login").header(header, value).cookie(csrf.getCookies())
				.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(credentials)))
				.andExpect(status().isOk()).andReturn().getResponse().getCookie("SESSION");
		var session = OperatorTestAccounts.passOtp(mvc, pending, header, value, csrf.getCookies(), jdbc, LOGIN, clock);
		return new OperatorSession(header, value, csrf.getCookies(), session);
	}

	private void changeMinimum(OperatorSession operator, String minimum) throws Exception {
		mvc.perform(operator.attach(put(POLICIES + "/ANDROID"))
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"minimumSupportedVersion":"%s","latestVersion":"2.0.0","storeUrl":"%s"}
						""".formatted(minimum, STORE))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.minimumSupportedVersion").value(minimum));
	}

	record Question(long id, long scheme) {
	}

	private record Registered(long userId, String installation, String credential, String token) {
	}

	private record OperatorSession(String header, String value, Cookie[] csrf, Cookie session) {
		MockHttpServletRequestBuilder attach(MockHttpServletRequestBuilder request) {
			return request.header(header, value).cookie(csrf).cookie(session);
		}
	}
}
