/*
 * Created at: 2026-12-08T21:53:21+09:00
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-002
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-004
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-005
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-006
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-008
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-011
 */
package com.dnd.qello;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import com.dnd.qello.AppBootstrapApiIntegrationTest.AdjustableClock;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.domain.Notice.Category;
import com.dnd.qello.app.domain.Notice.Publication;
import com.dnd.qello.app.repository.VersionPolicyRepository;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.OperatorAppService;
import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.security.RawPassword;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

import static com.dnd.qello.auth.domain.DevicePlatform.ANDROID;
import static com.dnd.qello.auth.domain.DevicePlatform.IOS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "account-persistence"})
@Import(AppBootstrapApiIntegrationTest.ClockConfig.class)
class OperatorAppPolicyAndNoticeIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String POLICIES = "/api/v1/operator/app/version-policies";
	private static final String IOS_POLICY = POLICIES + "/IOS";
	private static final String NOTICES = "/api/v1/operator/notices";
	private static final String LOGIN = "app-policy-fixture";
	private static final String PASSWORD = "example-operator-password";
	private static final String REGION = "APP-POLICY-FIXTURE";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ObjectMapper json;
	@Autowired
	private AdjustableClock clock;
	@Autowired
	private OperatorSeedService seeder;
	@Autowired
	private OperatorOtpEnrollmentService enrollment;
	@Autowired
	private AccessTokenIssuer tokens;
	@Autowired
	private PlatformTransactionManager transactions;
	@Autowired
	private OperatorAppService service;
	@Autowired
	private BootstrapCache cache;
	@MockitoSpyBean
	private VersionPolicyRepository policies;

	private Instant now;

	@BeforeEach
	void reset() {
		now = Instant.now().truncatedTo(ChronoUnit.SECONDS);
		clock.set(now);
		cache.invalidate();
		jdbc.execute("TRUNCATE app_version_policy, notice RESTART IDENTITY");
		jdbc.update("DELETE FROM operator_access_log");
		jdbc.update(
				"INSERT INTO region_code(code, display_name, level) VALUES (?, 'Fixture', 'COUNTRY') ON CONFLICT DO NOTHING",
				REGION);
		seeder.seedIfAbsent(LoginId.of(LOGIN), new RawPassword(PASSWORD), "app-policy-operator", REGION, "ko-KR",
				"Asia/Seoul");
		OperatorTestAccounts.completePasswordChange(jdbc, LOGIN);
		OperatorTestAccounts.enrollOtp(enrollment, LOGIN);
	}

	@Test
	@DisplayName("INT-002: 정책 수정은 정규화된 버전을 정수 열에 저장하고 잘못된 입력은 기존 행을 보존한다")
	void updatesVersionPoliciesWithoutCoercion() throws Exception {
		Session operator = login();
		perform(operator.auth(put(IOS_POLICY)), policy("01.9.0", "1.10.0", "ios-store"))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.minimumSupportedVersion").value("1.9.0"));
		assertThat(policyColumns()).isEqualTo(List.of(1, 9, 0, 1, 10, 0));
		perform(operator.auth(put(IOS_POLICY)), policy("1.9.0", "1.9.0", "ios-store")).andExpect(status().isOk());
		for (String input : List.of("1.0", "1.0.0-beta", "-1.0.0", " 1.0.0", "1.0.0 ", "2147483648.0.0")) {
			rejectPolicy(operator, policy(input, "1.9.0", "bad"), "APP-VAL-001");
		}
		rejectPolicy(operator, policy("1.10.0", "1.9.0", "bad"), "APP-VAL-002");
		rejectPolicy(operator, policy("1.0.0", "1.9.0", "bad").put("minimumSupportedVersion", 1), "APP-VAL-001");
		assertThat(policyColumns()).isEqualTo(List.of(1, 9, 0, 1, 9, 0));
		mvc.perform(operator.auth(get(POLICIES))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].storeUrl").value("ios-store"));
	}

	@Test
	@DisplayName("INT-004: 공개 GET만 익명 허용하고 운영자 세션·CSRF를 강제하며 V34에만 접근을 기록한다")
	void preservesSecurityBoundariesAndAudit() throws Exception {
		Csrf csrf = csrf();
		Session operator = login(csrf);
		String bearer = "Bearer " + tokens.issue(operatorId(), AccountRole.USER, 1L).value();
		bootstrap("IOS").andExpect(jsonPath("$.data.versionPolicy").isEmpty());
		mvc.perform(post(AppBootstrapApiIntegrationTest.PATH).with(AppRequestHeaders.android()))
				.andExpect(status().isUnauthorized());
		mvc.perform(get("/api/v1/location-consents/current").with(AppRequestHeaders.android()))
				.andExpect(status().isUnauthorized());
		mvc.perform(get(POLICIES)).andExpect(status().isUnauthorized());
		mvc.perform(get(NOTICES).header("Authorization", bearer)).andExpect(status().isUnauthorized());
		ObjectNode changed = policy("1.0.0", "1.1.0", "ios-store");
		perform(csrf.attach(put(IOS_POLICY)), changed).andExpect(status().isUnauthorized());
		perform(csrf.attach(put(IOS_POLICY).header("Authorization", bearer)), changed)
				.andExpect(status().isUnauthorized());
		perform(csrf.attach(put(IOS_POLICY).cookie(passwordStep(csrf))), changed).andExpect(status().isForbidden());
		perform(put(IOS_POLICY).cookie(operator.session()), changed).andExpect(status().isForbidden());
		assertThat(jdbc.queryForObject("SELECT count(*) FROM app_version_policy", Integer.class)).isZero();
		assertSuccessfulCalls(operator, changed);
	}

	private void assertSuccessfulCalls(Session operator, ObjectNode changed) throws Exception {
		int oldAudit = jdbc.queryForObject("SELECT count(*) FROM operator_action_audit", Integer.class);
		mvc.perform(operator.auth(get(POLICIES))).andExpect(status().isOk());
		perform(operator.auth(put(IOS_POLICY)), changed).andExpect(status().isOk());
		mvc.perform(operator.auth(get(NOTICES))).andExpect(status().isOk());
		long id = create(operator, notice("POLICY", "공지"));
		perform(operator.auth(put(NOTICES + "/" + id)), notice("GENERAL", "수정")).andExpect(status().isOk());
		mvc.perform(operator.auth(post(NOTICES + "/" + id + "/deactivate"))).andExpect(status().isOk());

		assertThat(jdbc.queryForList("""
				SELECT concat(http_method, ' ', request_path, ' ', http_status) FROM operator_access_log
				WHERE operator_user_id = ? AND event_type = 'API_CALL' AND http_status BETWEEN 200 AND 299 ORDER BY id
				""", String.class, operatorId())).containsExactly(
				"GET " + POLICIES + " 200", "PUT " + IOS_POLICY + " 200", "GET " + NOTICES + " 200",
				"POST " + NOTICES + " 201", "PUT " + NOTICES + "/" + id + " 200",
				"POST " + NOTICES + "/" + id + "/deactivate 200");
		assertThat(jdbc.queryForObject("SELECT count(*) FROM operator_action_audit", Integer.class))
				.isEqualTo(oldAudit);
	}

	@Test
	@DisplayName("INT-005: 플랫폼 캐시의 TTL 정각을 지키고 커밋된 공지 변경은 즉시 두 플랫폼에 나타난다")
	void honorsTtlAndReflectsEachCommittedMutation() throws Exception {
		Session operator = login();
		clearInvocations(policies);
		bootstrap("IOS");
		bootstrap("ANDROID");
		clock.set(now.plusSeconds(59));
		bootstrap("IOS");
		bootstrap("ANDROID");
		verify(policies).find(IOS);
		verify(policies).find(ANDROID);
		clock.set(now.plusSeconds(60));
		bootstrap("IOS");
		bootstrap("ANDROID");
		verify(policies, times(2)).find(IOS);
		verify(policies, times(2)).find(ANDROID);

		perform(operator.auth(put(IOS_POLICY)), policy("1.9.0", "1.10.0", "ios-store")).andExpect(status().isOk());
		bootstrap("IOS").andExpect(jsonPath("$.data.versionPolicy.latestVersion").value("1.10.0"));
		bootstrap("ANDROID").andExpect(jsonPath("$.data.versionPolicy").isEmpty());
		long id = create(operator, notice("GENERAL", "첫 공지"));
		assertNoticeInBoth("첫 공지");
		perform(operator.auth(put(NOTICES + "/" + id)), notice("POLICY", "바뀐 공지")).andExpect(status().isOk());
		assertNoticeInBoth("바뀐 공지");
		mvc.perform(operator.auth(post(NOTICES + "/" + id + "/deactivate"))).andExpect(status().isOk());
		bootstrap("IOS").andExpect(jsonPath("$.data.notices").isEmpty());
		bootstrap("ANDROID").andExpect(jsonPath("$.data.notices").isEmpty());
		mvc.perform(operator.auth(get(NOTICES))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].active").value(false));
	}

	@Test
	@DisplayName("INT-006: 별도 DB 연결은 미커밋 값을 보지 않으며 롤백은 캐시를 무효화하지 않는다")
	void ignoresRolledBackChanges() throws Exception {
		writePolicy("1.0.0", "1.1.0", "original");
		var notice = service.createNotice(publication("original"));
		assertSnapshot("original");

		try (var reader = Executors.newSingleThreadExecutor()) {
			new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
				writePolicy("2.0.0", "2.1.0", "rolled back");
				service.updateNotice(notice.id(), publication("rolled back"));
				clearInvocations(policies);
				otherThreadSnapshot(reader, "original");
				transaction.setRollbackOnly();
			});
			otherThreadSnapshot(reader, "original");
			verify(policies, times(0)).find(IOS);
		}
		assertThat(jdbc.queryForObject("SELECT store_url FROM app_version_policy WHERE platform = 'IOS'", String.class))
				.isEqualTo("original");
		assertThat(jdbc.queryForObject("SELECT title FROM notice WHERE id = ?", String.class, notice.id()))
				.isEqualTo("original");
		new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
			writePolicy("2.0.0", "2.1.0", "committed");
			service.updateNotice(notice.id(), publication("committed"));
		});
		assertSnapshot("committed");
	}

	@Test
	@DisplayName("INT-006: 빈 캐시를 다른 연결의 GET으로 채워도 롤백할 변경은 노출하지 않는다")
	void coldCacheReadOnAnotherConnectionIgnoresUncommittedWrites() throws Exception {
		writePolicy("1.0.0", "1.1.0", "original");
		var notice = service.createNotice(publication("original"));

		try (var reader = Executors.newSingleThreadExecutor()) {
			new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
				writePolicy("2.0.0", "2.1.0", "rolled back");
				service.updateNotice(notice.id(), publication("rolled back"));
				cache.invalidate();
				clearInvocations(policies);
				otherThreadSnapshot(reader, "original");
				verify(policies).find(IOS);
				transaction.setRollbackOnly();
			});
			otherThreadSnapshot(reader, "original");
			verify(policies).find(IOS);
		}
	}

	@Test
	@DisplayName("INT-006: 쓰기 스레드에서 빈 캐시를 채울 때도 별도 읽기 트랜잭션이 커밋된 값만 읽는다")
	void coldCacheReadOnWriterThreadIgnoresUncommittedWrites() throws Exception {
		writePolicy("1.0.0", "1.1.0", "original");
		var notice = service.createNotice(publication("original"));

		new TransactionTemplate(transactions).executeWithoutResult(transaction -> {
			writePolicy("2.0.0", "2.1.0", "rolled back");
			service.updateNotice(notice.id(), publication("rolled back"));
			assertThat(jdbc.queryForObject("SELECT store_url FROM app_version_policy WHERE platform = 'IOS'",
					String.class)).isEqualTo("rolled back");
			cache.invalidate();
			clearInvocations(policies);
			var snapshot = cache.get(IOS);
			assertThat(snapshot.versionPolicy().storeUrl()).isEqualTo("original");
			assertThat(snapshot.notices()).singleElement()
					.satisfies(row -> assertThat(row.publication().title()).isEqualTo("original"));
			verify(policies).find(IOS);
			transaction.setRollbackOnly();
		});

		assertSnapshot("original");
		verify(policies).find(IOS);
	}

	@Test
	@DisplayName("INT-008: 동시 upsert 뒤 플랫폼 행은 하나이며 최소·최신·스토어 값이 한 요청과 일치한다")
	void concurrentWritesNeverMixVersionTuples() throws Exception {
		var start = new CountDownLatch(1);
		try (var writers = Executors.newFixedThreadPool(2)) {
			var first = writers.submit(() -> {
				await(start);
				return writePolicy("1.2.3", "2.3.4", "first");
			});
			var second = writers.submit(() -> {
				await(start);
				return writePolicy("3.4.5", "4.5.6", "second");
			});
			start.countDown();
			assertThat(first.get(10, TimeUnit.SECONDS).storeUrl()).isEqualTo("first");
			assertThat(second.get(10, TimeUnit.SECONDS).storeUrl()).isEqualTo("second");
		}
		assertThat(jdbc.queryForObject("SELECT count(*) FROM app_version_policy", Integer.class)).isEqualTo(1);
		String winner = jdbc.queryForObject("SELECT store_url FROM app_version_policy", String.class);
		assertThat(winner).isIn("first", "second");
		boolean firstWon = "first".equals(winner);
		assertThat(policyColumns()).isEqualTo(firstWon ? List.of(1, 2, 3, 2, 3, 4) : List.of(3, 4, 5, 4, 5, 6));
		bootstrap("IOS").andExpect(jsonPath("$.data.versionPolicy.storeUrl").value(winner))
				.andExpect(jsonPath("$.data.versionPolicy.minimumSupportedVersion").value(firstWon ? "1.2.3" : "3.4.5"))
				.andExpect(jsonPath("$.data.versionPolicy.latestVersion").value(firstWon ? "2.3.4" : "4.5.6"));
	}

	@Test
	@DisplayName("INT-008: 커밋 이전 구값을 읽고 멈춘 로더는 커밋 후 캐시를 구값으로 덮을 수 없다")
	void preventsStaleRefillAfterCommit() throws Exception {
		writePolicy("1.0.0", "1.1.0", "old");
		var readOld = new CountDownLatch(1);
		var resume = new CountDownLatch(1);
		var first = new AtomicBoolean(true);
		doAnswer(call -> {
			Object row = call.callRealMethod();
			if (first.getAndSet(false)) {
				readOld.countDown();
				await(resume);
			}
			return row;
		}).when(policies).find(IOS);
		try (var readers = Executors.newSingleThreadExecutor()) {
			var stale = readers.submit(() -> bootstrap("IOS")
					.andExpect(jsonPath("$.data.versionPolicy.storeUrl").value("new")));
			try {
				await(readOld);
				writePolicy("2.0.0", "2.1.0", "new");
				bootstrap("IOS").andExpect(jsonPath("$.data.versionPolicy.storeUrl").value("new"));
			} finally {
				resume.countDown();
			}
			stale.get(10, TimeUnit.SECONDS);
		}
		bootstrap("IOS").andExpect(jsonPath("$.data.versionPolicy.storeUrl").value("new"));
	}

	@Test
	@DisplayName("INT-011: 공지 생성·수정은 유효한 범주와 링크를 저장하고 잘못된 입력은 행을 바꾸지 않는다")
	void validatesNoticeCreatesAndUpdates() throws Exception {
		Session operator = login();
		long id = create(operator, notice("POLICY", "유효한 공지"));
		String url = "https://example.invalid/help";
		perform(operator.auth(put(NOTICES + "/" + id)), notice("GENERAL", "수정된 공지").put("linkUrl", url))
				.andExpect(status().isOk()).andExpect(jsonPath("$.data.linkUrl").value(url));
		for (ObjectNode invalid : invalidNotices()) {
			rejectNotice(operator.auth(post(NOTICES)), invalid);
			rejectNotice(operator.auth(put(NOTICES + "/" + id)), invalid);
		}
		assertThat(jdbc.queryForList("SELECT category, title, body, link_url FROM notice")).singleElement()
				.satisfies(row -> assertThat(row).containsEntry("category", "GENERAL").containsEntry("title", "수정된 공지")
						.containsEntry("body", "공지 본문").containsEntry("link_url", url));
		mvc.perform(operator.auth(get(NOTICES))).andExpect(status().isOk())
				.andExpect(jsonPath("$.data[0].title").value("수정된 공지"));
		mvc.perform(operator.auth(post(NOTICES + "/999/deactivate"))).andExpect(status().isNotFound())
				.andExpect(jsonPath("$.errorDetail.code").value("APP-DOM-001"));
	}

	private List<ObjectNode> invalidNotices() {
		return List.of(notice("UNKNOWN", "제목"), notice("GENERAL", " \t"),
				notice("GENERAL", "제목").put("body", " \n"),
				notice("GENERAL", "제목").put("endsAt", now.minusSeconds(10).toString()),
				notice("GENERAL", "제목").put("endsAt", now.minusSeconds(11).toString()),
				notice("GENERAL", "제목").put("linkUrl", "http://example.invalid"),
				notice("GENERAL", "제목").put("linkUrl", "https:/missing-host"),
				notice("GENERAL", "제목").put("linkUrl", "/relative"));
	}

	private Session login() throws Exception {
		return login(csrf());
	}

	private Session login(Csrf csrf) throws Exception {
		var pending = passwordStep(csrf);
		var session = OperatorTestAccounts.passOtp(mvc, pending, csrf.header(), csrf.value(), csrf.cookies(),
				jdbc, LOGIN, clock);
		return new Session(csrf, session);
	}

	private Cookie passwordStep(Csrf csrf) throws Exception {
		var credentials = json.createObjectNode().put("loginId", LOGIN).put("password", PASSWORD);
		var pending = perform(csrf.attach(post("/admin/login")), credentials).andExpect(status().isOk())
				.andReturn().getResponse().getCookie("SESSION");
		assertThat(pending).isNotNull();
		return pending;
	}

	private Csrf csrf() throws Exception {
		var response = mvc.perform(get("/admin/csrf")).andExpect(status().isOk()).andReturn().getResponse();
		JsonNode data = json.readTree(response.getContentAsString()).path("data");
		return new Csrf(data.path("headerName").asText(), data.path("token").asText(), response.getCookies());
	}

	private long operatorId() {
		return jdbc.queryForObject("SELECT user_id FROM operator_credential WHERE login_id = ?", Long.class, LOGIN);
	}

	private ResultActions bootstrap(String platform) throws Exception {
		return mvc.perform(get(AppBootstrapApiIntegrationTest.PATH).param("platform", platform))
				.andExpect(status().isOk());
	}

	private ResultActions perform(MockHttpServletRequestBuilder request, ObjectNode body) throws Exception {
		return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)));
	}

	private ObjectNode policy(String minimum, String latest, String store) {
		return json.createObjectNode().put("minimumSupportedVersion", minimum).put("latestVersion", latest)
				.put("storeUrl", store);
	}

	private ObjectNode notice(String category, String title) {
		return json.createObjectNode().put("category", category).put("title", title).put("body", "공지 본문")
				.put("showAsPopup", true).put("active", true).put("startsAt", now.minusSeconds(10).toString())
				.put("endsAt", now.plusSeconds(3600).toString()).putNull("linkUrl");
	}

	private long create(Session operator, ObjectNode body) throws Exception {
		var result = perform(operator.auth(post(NOTICES)), body).andExpect(status().isCreated()).andReturn();
		return json.readTree(result.getResponse().getContentAsString()).at("/data/id").longValue();
	}

	private void rejectNotice(MockHttpServletRequestBuilder request, ObjectNode body) throws Exception {
		perform(request, body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorDetail.code").value("APP-VAL-003"));
	}

	private void rejectPolicy(Session operator, ObjectNode body, String error) throws Exception {
		perform(operator.auth(put(IOS_POLICY)), body).andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorDetail.code").value(error));
	}

	private List<Integer> policyColumns() {
		return jdbc.queryForObject("""
				SELECT minimum_supported_major, minimum_supported_minor, minimum_supported_patch,
				       latest_major, latest_minor, latest_patch FROM app_version_policy WHERE platform = 'IOS'
				""", (row, index) -> List.of(row.getInt(1), row.getInt(2), row.getInt(3), row.getInt(4), row.getInt(5),
				row.getInt(6)));
	}

	private void assertNoticeInBoth(String title) throws Exception {
		bootstrap("IOS").andExpect(jsonPath("$.data.notices[0].title").value(title));
		bootstrap("ANDROID").andExpect(jsonPath("$.data.notices[0].title").value(title));
	}

	private void assertSnapshot(String text) throws Exception {
		bootstrap("IOS").andExpect(jsonPath("$.data.versionPolicy.storeUrl").value(text))
				.andExpect(jsonPath("$.data.notices[0].title").value(text));
	}

	private void otherThreadSnapshot(java.util.concurrent.ExecutorService reader, String text) {
		assertThat(reader.submit(() -> {
			assertSnapshot(text);
			return true;
		}))
				.succeedsWithin(java.time.Duration.ofSeconds(10)).isEqualTo(true);
	}

	private com.dnd.qello.app.domain.VersionPolicy writePolicy(String minimum, String latest, String store) {
		return service.updatePolicy(IOS, AppVersion.parse(minimum, "minimum"), AppVersion.parse(latest, "latest"),
				store);
	}

	private Publication publication(String title) {
		return new Publication(Category.GENERAL, title, "공지 본문", true, now.minusSeconds(10), now.plusSeconds(3600),
				null, true);
	}

	private static void await(CountDownLatch latch) throws InterruptedException {
		assertThat(latch.await(10, TimeUnit.SECONDS)).as("expected interleaving reached").isTrue();
	}

	private record Csrf(String header, String value, Cookie[] cookies) {
		MockHttpServletRequestBuilder attach(MockHttpServletRequestBuilder request) {
			return request.cookie(cookies).header(header, value);
		}
	}

	private record Session(Csrf csrf, Cookie session) {
		MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request) {
			return csrf.attach(request.cookie(session));
		}
	}
}
