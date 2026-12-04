/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-INT-003 through INT-006, INT-008
 *
 * import 수가 많아 클래스 선언 위에 두면 정책 검사 범위(첫 30줄)를 벗어나므로 여기에 배치.
 */
package com.dnd.qello;

import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.security.RawPassword;
import com.dnd.qello.auth.security.otp.TotpCodeVerifier;
import com.dnd.qello.auth.service.OperatorOtpEnrollmentService;
import com.dnd.qello.auth.service.OperatorSeedService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

// #377: 고정 Clock으로 OTP 코드·time step을 결정해 세션 재발급, 합산 잠금, 재사용 거부, 같은 코드 동시 제출을 검증한다.
// 고정 Clock 빈 때문에 컨텍스트를 따로 쓴다. Clock은 실제 현재 시각을 초 단위로 잘라 고정해 세션 절대 만료(로그인 시각 +
// 12시간)가 테스트 중에 걸리지 않게 한다(OperatorPasswordExpiryIntegrationTest와 같은 방식).
//
// 재사용 거부를 검증하므로 OperatorTestAccounts.otpCode(마지막 사용 step을 비운다)를 쓰지 않고 코드를 직접 만든다.
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"test", "account-persistence"})
@Import(OperatorOtpClockIntegrationTest.FixedClockConfiguration.class)
class OperatorOtpClockIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION_CODE = "TEST-COUNTRY";
	private static final String LOGIN_ID = "qello-otp-clock-admin";
	private static final String OTHER_LOGIN_ID = "qello-otp-other-admin";
	private static final String PASSWORD = "example-operator-password";
	private static final String REPORT_CASES = "/api/v1/operator/report-cases";

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Autowired
	private OperatorSeedService operatorSeedService;

	@Autowired
	private OperatorOtpEnrollmentService otpEnrollmentService;

	@Autowired
	private ObjectMapper objectMapper;

	@Autowired
	private Clock clock;

	private long step;
	private Csrf csrf;

	@BeforeEach
	void seedOperators() throws Exception {
		jdbcTemplate.update("DELETE FROM operator_access_log");
		jdbcTemplate.update("DELETE FROM operator_credential");
		jdbcTemplate.update("DELETE FROM user_account");
		jdbcTemplate.update("DELETE FROM region_code WHERE code = ?", REGION_CODE);
		jdbcTemplate.update("""
				INSERT INTO region_code (code, display_name, level)
				VALUES (?, 'Test Country', 'COUNTRY')
				""", REGION_CODE);
		seedEnrolledOperator(LOGIN_ID, "otp-clock-admin");
		seedEnrolledOperator(OTHER_LOGIN_ID, "otp-other-admin");
		step = TotpCodeVerifier.stepAt(clock.instant());
		csrf = issueCsrf();
	}

	@Test
	@DisplayName("INT-003: 올바른 코드면 200이고 세션 ID가 바뀌어 이전 쿠키는 401, 새 쿠키는 운영자 API 200이며 step·로그인 시각이 남는다")
	void correctCodeRotatesSessionAndRecordsStep() throws Exception {
		jdbcTemplate.update("UPDATE operator_credential SET failed_attempt_count = 2 WHERE login_id = ?", LOGIN_ID);
		Cookie pending = sessionCookie(
				mockMvc.perform(login(LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());
		long createdBefore = sessionCreationTime(pending);

		Cookie rotated = sessionCookie(mockMvc.perform(otp(pending, OperatorTestAccounts.codeAt(step)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.passwordChangeRequired").value(false))
				.andReturn());

		assertThat(rotated.getValue()).isNotEqualTo(pending.getValue());
		mockMvc.perform(get(REPORT_CASES).cookie(pending)).andExpect(status().isUnauthorized());
		mockMvc.perform(get(REPORT_CASES).cookie(rotated)).andExpect(status().isOk());
		assertThat(sessionCreationTime(rotated)).isEqualTo(createdBefore);
		Credential credential = credential(LOGIN_ID);
		assertThat(credential.otpLastUsedStep()).isEqualTo(step);
		assertThat(credential.failedAttemptCount()).isZero();
		assertThat(credential.lockedUntil()).isNull();
		assertThat(credential.lastLoginAt()).isEqualTo(clock.instant());
	}

	@Test
	@DisplayName("INT-004: 틀린 코드 5회면 잠기고 올바른 코드·재로그인 모두 423이며, 기록에 OTP_FAILED 400·423이 남는다")
	void locksAfterFiveWrongCodes() throws Exception {
		Cookie pending = sessionCookie(
				mockMvc.perform(login(LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());

		for (int attempt = 1; attempt <= 5; attempt++) {
			mockMvc.perform(otp(pending, wrongCode()))
					.andExpect(status().isBadRequest())
					.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-011"));
			assertThat(credential(LOGIN_ID).failedAttemptCount()).isEqualTo(attempt);
		}

		assertThat(credential(LOGIN_ID).lockedUntil()).isNotNull();
		mockMvc.perform(otp(pending, OperatorTestAccounts.codeAt(step)))
				.andExpect(status().isLocked())
				.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-002"));
		mockMvc.perform(login(LOGIN_ID, PASSWORD))
				.andExpect(status().isLocked())
				.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-002"));
		assertThat(credential(LOGIN_ID).otpLastUsedStep()).isNull();
		// INT-008: 잠금 거절도 운영자 id와 함께 OTP_FAILED로 남는다.
		List<Map<String, Object>> otpRows = jdbcTemplate.queryForList(
				"SELECT * FROM operator_access_log WHERE event_type = 'OTP_FAILED' ORDER BY id");
		assertThat(otpRows).extracting(row -> row.get("http_status") + " " + row.get("result_code"))
				.containsExactly("400 AUT-APP-011", "400 AUT-APP-011", "400 AUT-APP-011", "400 AUT-APP-011",
						"400 AUT-APP-011", "423 AUT-APP-002");
		long operatorUserId = credential(LOGIN_ID).userId();
		assertThat(otpRows).allSatisfy(row -> assertThat(row).containsEntry("operator_user_id", operatorUserId));
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM operator_access_log WHERE request_path = '/admin/otp' AND event_type = 'API_CALL'",
				Integer.class)).isZero();
	}

	@Test
	@DisplayName("INT-004: 비밀번호 실패 2회 뒤 비밀번호를 통과해도 실패가 남아, OTP 실패 3회를 더하면 합산 5회로 잠긴다")
	void passwordAndOtpFailuresShareOneCounter() throws Exception {
		for (int attempt = 0; attempt < 2; attempt++) {
			mockMvc.perform(login(OTHER_LOGIN_ID, "wrong-password"))
					.andExpect(status().isUnauthorized())
					.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-001"));
		}

		Cookie pending = sessionCookie(
				mockMvc.perform(login(OTHER_LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());
		assertThat(credential(OTHER_LOGIN_ID).failedAttemptCount()).isEqualTo(2);
		for (int attempt = 0; attempt < 3; attempt++) {
			mockMvc.perform(otp(pending, wrongCode())).andExpect(status().isBadRequest());
		}

		assertThat(credential(OTHER_LOGIN_ID).failedAttemptCount()).isEqualTo(5);
		assertThat(credential(OTHER_LOGIN_ID).lockedUntil()).isNotNull();
		mockMvc.perform(login(OTHER_LOGIN_ID, PASSWORD))
				.andExpect(status().isLocked())
				.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-002"));
	}

	@Test
	@DisplayName("INT-005: 통과한 코드와 그 이전 step 코드는 재로그인 뒤에도 400 AUT-APP-011이고 실패로 세며 세션은 대기 그대로다")
	void rejectsReusedCodes() throws Exception {
		Cookie first = sessionCookie(mockMvc.perform(login(LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());
		mockMvc.perform(otp(first, OperatorTestAccounts.codeAt(step))).andExpect(status().isOk());

		Cookie pending = sessionCookie(
				mockMvc.perform(login(LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());
		mockMvc.perform(otp(pending, OperatorTestAccounts.codeAt(step)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-011"));
		mockMvc.perform(otp(pending, OperatorTestAccounts.codeAt(step - 1)))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-011"));

		assertThat(credential(LOGIN_ID).failedAttemptCount()).isEqualTo(2);
		assertThat(credential(LOGIN_ID).otpLastUsedStep()).isEqualTo(step);
		mockMvc.perform(get(REPORT_CASES).cookie(pending))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("AUT-APP-012"));
	}

	@Test
	@DisplayName("INT-006: 두 대기 세션이 같은 올바른 코드를 동시에 보내면 하나만 200이고 다른 하나는 400 AUT-APP-011이다")
	void concurrentSameCodeSucceedsOnce() throws Exception {
		Cookie firstSession = sessionCookie(
				mockMvc.perform(login(LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());
		Cookie secondSession = sessionCookie(
				mockMvc.perform(login(LOGIN_ID, PASSWORD)).andExpect(status().isOk()).andReturn());
		String code = OperatorTestAccounts.codeAt(step);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		List<Future<MvcResult>> futures = new ArrayList<>();
		try {
			for (Cookie session : List.of(firstSession, secondSession)) {
				futures.add(executor.submit(() -> {
					ready.countDown();
					assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
					return mockMvc.perform(otp(session, code)).andReturn();
				}));
			}
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			List<MvcResult> results = new ArrayList<>();
			for (Future<MvcResult> future : futures) {
				results.add(future.get(30, TimeUnit.SECONDS));
			}

			assertThat(results).extracting(result -> result.getResponse().getStatus())
					.containsExactlyInAnyOrder(200, 400);
			MvcResult loser = results.stream().filter(result -> result.getResponse().getStatus() == 400)
					.findFirst().orElseThrow();
			JsonNode body = objectMapper.readTree(loser.getResponse().getContentAsString());
			assertThat(body.get("errorDetail").get("code").asText()).isEqualTo("AUT-APP-011");
		} finally {
			executor.shutdownNow();
		}

		Credential credential = credential(LOGIN_ID);
		assertThat(credential.otpLastUsedStep()).isEqualTo(step);
		assertThat(credential.failedAttemptCount()).isEqualTo(1);
		assertThat(jdbcTemplate.queryForObject(
				"SELECT COUNT(*) FROM operator_access_log WHERE event_type = 'OTP_SUCCEEDED'", Integer.class))
				.isEqualTo(1);
	}

	private void seedEnrolledOperator(String loginId, String nickname) {
		operatorSeedService.seedIfAbsent(LoginId.of(loginId), new RawPassword(PASSWORD), nickname, REGION_CODE,
				"ko-KR", "Asia/Seoul");
		OperatorTestAccounts.enrollOtp(otpEnrollmentService, loginId);
		OperatorTestAccounts.completePasswordChange(jdbcTemplate, loginId);
	}

	// 허용 창(현재 ±1 step) 밖의 코드.
	private String wrongCode() {
		for (long candidateStep = step + 10;; candidateStep++) {
			String candidate = OperatorTestAccounts.codeAt(candidateStep);
			if (!candidate.equals(OperatorTestAccounts.codeAt(step - 1))
					&& !candidate.equals(OperatorTestAccounts.codeAt(step))
					&& !candidate.equals(OperatorTestAccounts.codeAt(step + 1))) {
				return candidate;
			}
		}
	}

	private MockHttpServletRequestBuilder login(String loginId, String password) {
		return withCsrf(post("/admin/login"))
				.contentType(MediaType.APPLICATION_JSON)
				.content("{\"loginId\":\"%s\",\"password\":\"%s\"}".formatted(loginId, password));
	}

	private MockHttpServletRequestBuilder otp(Cookie session, String code) {
		return withCsrf(post("/admin/otp"))
				.cookie(session)
				.contentType(MediaType.APPLICATION_JSON)
				.content(OperatorTestAccounts.otpBody(code));
	}

	// spring-security-test의 csrf() post-processor를 쓰지
	// 않는다(OperatorLoginIntegrationTest 주석과 같은 이유).
	private MockHttpServletRequestBuilder withCsrf(MockHttpServletRequestBuilder request) {
		return request.header(csrf.headerName(), csrf.token()).cookie(csrf.cookies());
	}

	private Csrf issueCsrf() throws Exception {
		MvcResult issued = mockMvc.perform(get("/admin/csrf")).andExpect(status().isOk()).andReturn();
		JsonNode data = objectMapper.readTree(issued.getResponse().getContentAsString()).get("data");
		return new Csrf(data.get("headerName").asText(), data.get("token").asText(),
				issued.getResponse().getCookies());
	}

	private static Cookie sessionCookie(MvcResult result) {
		Cookie session = result.getResponse().getCookie("SESSION");
		assertThat(session).as("SESSION 쿠키").isNotNull();
		return session;
	}

	// SESSION 쿠키 값은 세션 ID를 Base64로 인코딩한 값이다(Spring Session 기본 쿠키 직렬화).
	private long sessionCreationTime(Cookie session) {
		String sessionId = new String(Base64.getDecoder().decode(session.getValue()), StandardCharsets.UTF_8);
		return jdbcTemplate.queryForObject(
				"SELECT CREATION_TIME FROM SPRING_SESSION WHERE SESSION_ID = ?", Long.class, sessionId);
	}

	private Credential credential(String loginId) {
		return jdbcTemplate.queryForObject("""
				SELECT user_id, failed_attempt_count, locked_until, last_login_at, otp_last_used_step
				FROM operator_credential
				WHERE login_id = ?
				""", (resultSet, rowNumber) -> new Credential(
				resultSet.getLong(1),
				resultSet.getInt(2),
				resultSet.getTimestamp(3),
				toInstant(resultSet.getTimestamp(4)),
				resultSet.getObject(5, Long.class)), loginId);
	}

	private static Instant toInstant(Timestamp timestamp) {
		return timestamp == null ? null : timestamp.toInstant();
	}

	private record Csrf(String headerName, String token, Cookie[] cookies) {
	}

	private record Credential(long userId, int failedAttemptCount, Timestamp lockedUntil, Instant lastLoginAt,
			Long otpLastUsedStep) {
	}

	@TestConfiguration
	static class FixedClockConfiguration {

		@Bean
		@Primary
		Clock operatorOtpTestClock() {
			return Clock.fixed(Instant.now().truncatedTo(ChronoUnit.SECONDS), ZoneOffset.UTC);
		}
	}
}
