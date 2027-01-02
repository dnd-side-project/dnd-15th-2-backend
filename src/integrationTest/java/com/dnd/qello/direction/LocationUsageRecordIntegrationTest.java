/**
 * Created at: 2026-12-23T23:12:30+09:00
 * Source scenario: TEST-PLAN-GH-435-LOCATION-USAGE-RECORD-INT-001 through INT-006, INT-010
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dnd.qello.AppRequestHeaders;
import com.dnd.qello.direction.domain.ActiveUserPresence;
import com.dnd.qello.direction.matching.DirectionMatchingWorker;
import com.dnd.qello.direction.matching.DirectionMatchingWorker.Outcome;
import com.dnd.qello.direction.repository.ActiveUserPresenceRepository;
import com.dnd.qello.filtering.service.FilterReleaseRegistryService;
import com.dnd.qello.notification.domain.OutboxRetryPolicy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxyUtil;
import ch.qos.logback.core.read.ListAppender;

// 같은 패키지의 PostGIS 초기화와 검열 릴리스 픽스처를 공유한다. 테스트 트랜잭션 없이 커밋된 행만 읽는다.
@SpringBootTest(properties = "qello.direction.post.max-distance-meters=1000")
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(LocationUsageRecordIntegrationTest.FixedTime.class)
class LocationUsageRecordIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Instant NOW = Instant.parse("2026-12-23T13:00:00Z");
	private static final String REGION = "TEST-USAGE-435";
	private static final String LAT = "37.512345";
	private static final String LON = "127.098765";
	private static final String NAME = "UsageName435";
	private static final String BODY = "SyntheticBody435 010-0000-0435";
	private static final String PRESENCE = "/api/v1/direction/presence";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ActiveUserPresenceRepository presences;
	@Autowired
	private DirectionMatchingWorker worker;
	@Autowired
	private FilterReleaseRegistryService releases;
	@Autowired
	private DataSource dataSource;

	private long sender;
	private long question;
	private long scheme;

	@TestConfiguration(proxyBeanMethods = false)
	static class FixedTime {
		@Bean
		@Primary
		Clock usageClock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}
	}

	@BeforeEach
	void setUp() {
		jdbc.execute("""
				TRUNCATE location_usage_record, outbox_event, filter_job, direction_post,
				    approved_question, user_account CASCADE
				""");
		jdbc.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES (?, 'KR', 'Usage region', 'REGION') ON CONFLICT DO NOTHING
				""", REGION);
		sender = account(NAME);
		question = jdbc.queryForObject("""
				INSERT INTO approved_question
				    (source_type, status, question_text, answer_format, active_from, approved_at, approved_by)
				VALUES ('OPERATOR', 'ACTIVE', 'Usage question', 'TEXT', ?, ?, ?) RETURNING id
				""", Long.class, Timestamp.from(NOW.minusSeconds(60)), Timestamp.from(NOW.minusSeconds(60)), sender);
		scheme = jdbc.queryForObject("SELECT id FROM direction_scheme WHERE code = 'OCTANT' AND status = 'ACTIVE'",
				Long.class);
	}

	@Test
	@DisplayName("INT-001: 동일·과거 관측도 성공마다 기록하고 동시 갱신 후 가장 최근 위치만 유지한다")
	void recordsEveryAcceptedObservation() throws Exception {
		Instant first = NOW.minusSeconds(10);
		mvc.perform(update(LAT, first)).andExpect(status().isOk()).andExpect(jsonPath("$.data.applied").value(true));
		for (Instant earlier : List.of(first, first.minusSeconds(1))) {
			mvc.perform(update("37.500001", earlier)).andExpect(status().isOk())
					.andExpect(jsonPath("$.data.applied").value(false));
		}
		assertThat(presences.findByUserId(sender).orElseThrow().getLatitude()).isEqualByComparingTo(LAT);
		assertThat(subjects("UPDATE")).containsExactly(sender, sender, sender);

		concurrently(() -> mvc.perform(update("37.515555", NOW.minusSeconds(1))).andExpect(status().isOk()),
				() -> mvc.perform(update("37.516666", NOW)).andExpect(status().isOk()));

		assertThat(presences.findByUserId(sender).orElseThrow().getLatitude()).isEqualByComparingTo("37.516666");
		assertThat(subjects("UPDATE")).containsExactly(sender, sender, sender, sender, sender);
		assertThat(count("location_usage_record")).isEqualTo(5);
		assertThat(jdbc.queryForList("SELECT DISTINCT used_at FROM location_usage_record", Timestamp.class))
				.containsExactly(Timestamp.from(NOW));
	}

	@Test
	@DisplayName("INT-001: 인증·동의·계정 자격·좌표·시각 검증 실패는 위치와 원장을 변경하지 않는다")
	void rejectsBeforeRecording() throws Exception {
		mvc.perform(put(PRESENCE).with(AppRequestHeaders.android()).contentType(MediaType.APPLICATION_JSON)
				.content(observation(LAT, NOW)))
				.andExpect(status().isUnauthorized());
		mvc.perform(update("91.123456", NOW)).andExpect(status().isBadRequest());
		mvc.perform(update(LAT, NOW.minusSeconds(301))).andExpect(status().isBadRequest());
		mvc.perform(update(LAT, NOW.plusSeconds(3600))).andExpect(status().isBadRequest());
		mvc.perform(preview()).andExpect(status().isConflict());
		jdbc.update("UPDATE user_account SET status = 'BLOCKED' WHERE id = ?", sender);
		mvc.perform(update(LAT, NOW)).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("DIR-APP-007"));
		jdbc.update("UPDATE user_account SET status = 'ACTIVE' WHERE id = ?", sender);
		jdbc.update("DELETE FROM location_consent_history WHERE user_id = ?", sender);
		for (var request : List.of(update(LAT, NOW), preview(), submit(BODY))) {
			mvc.perform(request).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.errorDetail.code").value("DIR-APP-009"));
		}
		assertThat(count("active_user_presence")).isZero();
		assertThat(count("location_usage_record")).isZero();
	}

	@Nested
	@TestPropertySource(properties = "qello.location.collection.enabled=false")
	@DisplayName("INT-001: 위치 수집이 꺼진 경우")
	class DisabledGate {
		@Test
		@DisplayName("갱신·미리보기·발송 모두 거절하고 기록하지 않는다")
		void rejectsLocationUse(@Autowired MockMvc disabled) throws Exception {
			for (var request : List.of(update(LAT, NOW), preview(), submit(BODY))) {
				disabled.perform(request).andExpect(status().isServiceUnavailable())
						.andExpect(jsonPath("$.errorDetail.code").value("DIR-APP-008"));
			}
			assertThat(count("active_user_presence")).isZero();
			assertThat(count("location_usage_record")).isZero();
		}
	}

	@Test
	@DisplayName("INT-002: 빈 집합과 여러 구획을 집계할 때 차단·거리 탈락자는 제외하고 요청자만 기록한다")
	void recordsPreviewerOnly() throws Exception {
		locate(sender, LAT, LON);
		expectPreview(0, 0);
		assertThat(subjects("PREVIEW")).containsExactly(sender);

		north(2);
		locate(account("east"), LAT, "127.100765");
		locate(account("distant"), "37.612345", LON);
		long blocked = account("blocked");
		locate(blocked, "37.514345", LON);
		jdbc.update("INSERT INTO user_block (blocker_id, blocked_id, created_at) VALUES (?, ?, ?)", sender, blocked,
				Timestamp.from(NOW));

		expectPreview(2, 1);
		assertThat(subjects("PREVIEW")).containsExactly(sender, sender);
		assertThat(count("location_usage_record")).isEqualTo(2);
	}

	private MvcResult expectPreview(int north, int east) throws Exception {
		var response = mvc.perform(preview()).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.schemeCode").value("OCTANT"))
				.andExpect(jsonPath("$.data.segments.length()").value(8));
		int[] counts = {north, 0, east, 0, 0, 0, 0, 0};
		for (int index = 0; index < counts.length; index++) {
			response.andExpect(jsonPath("$.data.segments[" + index + "].count").value(counts[index]));
		}
		return response.andReturn();
	}

	@Test
	@DisplayName("INT-003: 같은 키의 동시 발송·재생은 한 글로 수렴하고 본문 충돌도 발신자 기록을 늘리지 않는다")
	void recordsOnlyTheWinningSend() throws Exception {
		prepareSend();
		concurrently(this::send, this::send);
		assertThat(subjects("SEND")).containsExactly(sender);
		long postId = jdbc.queryForObject("SELECT id FROM direction_post", Long.class);
		mvc.perform(submit(BODY)).andExpect(status().isAccepted()).andExpect(jsonPath("$.data.postId").value(postId));
		mvc.perform(submit("changed")).andExpect(status().isConflict())
				.andExpect(jsonPath("$.errorDetail.code").value("DIR-APP-005"));
		assertThat(subjects("SEND")).containsExactly(sender);
		assertThat(count("location_usage_record")).isOne();
		assertThat(count("post_audience")).isOne();
		assertThat(count("filter_job")).isOne();
		assertMatchingStatus("PENDING");
	}

	@Test
	@DisplayName("INT-004: 후보가 없으면 매칭은 완료하고 발신자의 SEND만 남긴다")
	void finishesWithoutRecipients() throws Exception {
		prepareSend();
		sendForMatching();
		match(NOW, Outcome.PROCESSED);
		assertMatchingStatus("PROCESSED");
		assertRecipients(List.of());
		assertThat(subjects("SEND")).containsExactly(sender);
		assertThat(count("location_usage_record")).isOne();
	}

	@Test
	@DisplayName("INT-004: 잠긴 슬롯과 가득 찬 슬롯은 건너뛰고 재처리 때 이미 확정한 대상은 중복 기록하지 않는다")
	void skipsContendedAndPreviouslyMatchedRecipients() throws Exception {
		prepareSend();
		List<Long> candidates = north(3);
		long locked = candidates.getFirst();
		jdbc.update("""
				INSERT INTO recipient_receive_state (user_id, active_unhandled_count, recent_window_started_at)
				VALUES (?, 0, ?), (?, 5, ?)
				""", locked, Timestamp.from(NOW), candidates.get(1), Timestamp.from(NOW));
		sendForMatching();
		try (var connection = dataSource.getConnection()) {
			connection.setAutoCommit(false);
			try (var lock = connection.prepareStatement(
					"SELECT user_id FROM recipient_receive_state WHERE user_id = ? FOR UPDATE")) {
				lock.setLong(1, locked);
				try (var rows = lock.executeQuery()) {
					assertThat(rows.next()).isTrue();
				}
				match(NOW, Outcome.PROCESSED);
				assertRecipients(List.of(candidates.getLast()));
			} finally {
				connection.rollback();
			}
		}

		// 이미 확정한 수신자가 있는 채로 작업을 다시 접수한다. 잠금이 풀린 한 명만 추가해야 한다.
		jdbc.update("UPDATE direction_post SET status = 'MATCHING', published_at = NULL");
		jdbc.update("""
				UPDATE outbox_event SET status = 'FAILED', processed_at = NULL
				WHERE event_type = 'RECIPIENT_MATCH_REQUESTED'
				""");
		match(NOW.plusSeconds(1), Outcome.PROCESSED);
		assertRecipients(List.of(locked, candidates.getLast()));
	}

	@Test
	@DisplayName("INT-010·004: 같은 후보 12명의 미리보기와 매칭을 병행해도 임대 안에 10명만 확정·기록한다")
	void previewsWhileMatchingAtCapacity() throws Exception {
		prepareSend();
		List<Long> candidates = north(12);
		sendForMatching();
		concurrently(() -> expectPreview(12, 0), () -> match(NOW, Outcome.PROCESSED));
		assertMatchingStatus("PROCESSED");
		assertThat(subjects("PREVIEW")).containsExactly(sender);
		assertThat(subjects("SEND")).containsExactly(sender);
		assertRecipients(candidates.subList(0, 10));
		assertThat(count("location_usage_record")).isEqualTo(12);
	}

	@Test
	@DisplayName("INT-005: 갱신·미리보기·발송 원장 오류는 500이고 위치·글·원점·작업은 롤백 후 재시도된다")
	void abortsHttpOperationsOnLedgerFailure() throws Exception {
		prepareSend();
		var before = jdbc.queryForMap("SELECT * FROM active_user_presence WHERE user_id = ?", sender);
		withFailedInsert(1, () -> {
			ledgerError(update("37.519999", NOW));
			ledgerError(preview());
			ledgerError(submit(BODY));
			assertThat(attempts()).isEqualTo(3);
		});

		assertThat(jdbc.queryForMap("SELECT * FROM active_user_presence WHERE user_id = ?", sender))
				.usingRecursiveComparison().isEqualTo(before);
		for (String table : List.of("location_usage_record", "direction_post", "post_audience", "filter_job",
				"filter_job_status_history", "outbox_event")) {
			assertThat(count(table)).as(table).isZero();
		}

		mvc.perform(update("37.519999", NOW)).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.applied").value(true));
		expectPreview(0, 0);
		send();
		assertThat(subjects("UPDATE")).containsExactly(sender);
		assertThat(subjects("PREVIEW")).containsExactly(sender);
		assertThat(subjects("SEND")).containsExactly(sender);
		assertMatchingStatus("PENDING");
	}

	@Test
	@DisplayName("INT-005: 두 번째 MATCH 기록 실패는 앞 수신자·슬롯·이벤트까지 롤백하고 다음 시도에 한 번씩 확정한다")
	void retriesTheWholeMatchAfterPartialFailure() throws Exception {
		prepareSend();
		List<Long> recipients = north(3);
		sendForMatching();
		withFailedInsert(2, () -> {
			match(NOW, Outcome.RETRYABLE);
			assertThat(attempts()).isEqualTo(2);
		});

		assertMatchingStatus("FAILED");
		assertThat(jdbc.queryForObject("SELECT status FROM direction_post", String.class)).isEqualTo("MATCHING");
		assertThat(count("recipient_receive_state")).isZero();
		assertRecipients(List.of());
		assertThat(subjects("SEND")).containsExactly(sender);
		assertThat(count("location_usage_record")).isOne();
		assertThat(worker.processBatch(batch(NOW)).claimed()).isZero();

		match(NOW.plusSeconds(1), Outcome.PROCESSED);
		assertMatchingStatus("PROCESSED");
		assertRecipients(recipients);
		assertThat(jdbc.queryForList("""
				SELECT DISTINCT used_at FROM location_usage_record WHERE operation_code = 'MATCH'
				""", Timestamp.class)).containsExactly(Timestamp.from(NOW.plusSeconds(1)));
		assertThat(jdbc.queryForList("""
				SELECT user_id FROM recipient_receive_state
				WHERE active_unhandled_count = 1 AND recent_received_count = 1 ORDER BY user_id
				""", Long.class)).containsExactlyElementsOf(recipients);
		assertThat(jdbc.queryForObject("SELECT status FROM direction_post", String.class)).isEqualTo("ACTIVE");
	}

	@Test
	@DisplayName("INT-006: 성공·거부·원장 오류에서 좌표·이름·전화번호·본문은 원장·로그·예외에 노출되지 않는다")
	void keepsPrivateDataOutOfLedgerAndDiagnostics() throws Exception {
		AnswerModerationReleaseTestFixture.promotedRelease(releases, sender);
		long recipient = north(1).getFirst();
		Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
		Logger errors = (Logger) LoggerFactory.getLogger("APP_ERROR");
		ListAppender<ILoggingEvent> logs = new ListAppender<>();
		logs.start();
		root.addAppender(logs);
		errors.addAppender(logs);
		try {
			assertPrivate(mvc.perform(update(LAT, NOW.minusSeconds(5))).andExpect(status().isOk()).andReturn());
			assertPrivate(mvc.perform(update(LAT, NOW.minusSeconds(600))).andExpect(status().isBadRequest())
					.andReturn());
			assertPrivate(expectPreview(1, 0));
			withFailedInsert(1, () -> {
				ledgerError(update(LAT, NOW));
				ledgerError(preview());
				ledgerError(submit(BODY));
				assertThat(attempts()).isEqualTo(3);
			});
			assertPrivate(send());
			jdbc.update("UPDATE direction_post SET moderation_status = 'PASSED'");
			match(NOW, Outcome.PROCESSED);
			assertThat(logs.list).anyMatch(event -> event.getThrowableProxy() != null);
			for (var event : logs.list) {
				assertRedacted(event.getFormattedMessage() + event.getMDCPropertyMap());
				if (event.getThrowableProxy() != null) {
					assertRedacted(ThrowableProxyUtil.asString(event.getThrowableProxy()));
				}
			}
		} finally {
			root.detachAppender(logs);
			errors.detachAppender(logs);
			logs.stop();
		}
		assertLedgerContents(recipient);
	}

	private void assertLedgerContents(long recipient) {
		assertThat(jdbc.queryForList("""
				SELECT column_name FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'location_usage_record'
				""", String.class)).containsExactlyInAnyOrder("id", "subject_user_id", "acquisition_source",
				"service_name", "operation_code", "provided_to", "used_at");
		assertThat(subjects("UPDATE")).containsExactly(sender);
		assertThat(subjects("PREVIEW")).containsExactly(sender);
		assertThat(subjects("SEND")).containsExactly(sender);
		assertThat(subjects("MATCH")).containsExactly(recipient);
		var rows = jdbc.queryForList("SELECT * FROM location_usage_record");
		assertThat(rows).hasSize(4);
		for (var row : rows) {
			assertRedacted(row.toString());
			assertThat(row.get("acquisition_source")).isEqualTo("DEVICE");
			assertThat(row.get("service_name")).isEqualTo("Qello 방향 글 전달");
			assertThat(row.get("provided_to")).isNull();
			assertThat(row.get("used_at")).isEqualTo(Timestamp.from(NOW));
		}
	}

	private void ledgerError(MockHttpServletRequestBuilder request) throws Exception {
		var result = mvc.perform(request).andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.errorDetail.code").value("CMN-INFRA-001")).andReturn();
		assertThat(result.getResolvedException()).isNotNull();
		assertPrivate(result);
	}

	private void assertPrivate(MvcResult result) throws Exception {
		assertRedacted(result.getResponse().getContentAsString());
		for (Throwable cause = result.getResolvedException(); cause != null; cause = cause.getCause()) {
			assertRedacted(cause.toString());
		}
	}

	private void assertRedacted(String text) {
		var markers = List.of(LAT, LON, "37.513345", "37.519999", NAME, "north-0", "010-0000-0435",
				"SyntheticBody435", "accuracyMeters", "approvedQuestionId", "gh435_fail_append",
				"Failing row contains");
		assertThat(markers.stream().noneMatch(text::contains)).as("민감한 입력 또는 DB 원문 노출").isTrue();
	}

	// 테스트 DB의 원장에만 CHECK를 추가한다. 시퀀스는 롤백되지 않아 부분 처리 중 실패한 지점을 증명한다.
	private void withFailedInsert(int firstFailure, Scenario action) throws Exception {
		jdbc.execute("CREATE SEQUENCE gh435_append_attempt");
		try {
			jdbc.execute("""
					ALTER TABLE location_usage_record ADD CONSTRAINT gh435_fail_append
					CHECK (nextval('gh435_append_attempt') < %d) NOT VALID
					""".formatted(firstFailure));
			action.run();
		} finally {
			jdbc.execute("ALTER TABLE location_usage_record DROP CONSTRAINT IF EXISTS gh435_fail_append");
			jdbc.execute("DROP SEQUENCE gh435_append_attempt");
		}
	}

	private long attempts() {
		return jdbc.queryForObject("SELECT CASE WHEN is_called THEN last_value ELSE 0 END FROM gh435_append_attempt",
				Long.class);
	}

	@FunctionalInterface
	private interface Scenario {
		void run() throws Exception;
	}

	private List<Long> north(int size) {
		List<Long> users = new ArrayList<>();
		for (int i = 0; i < size; i++) {
			long user = account("north-" + i);
			locate(user, new BigDecimal("37.513345").add(BigDecimal.valueOf(i, 4)).toPlainString(), LON);
			users.add(user);
		}
		return users;
	}

	private void prepareSend() {
		locate(sender, LAT, LON);
		AnswerModerationReleaseTestFixture.promotedRelease(releases, sender);
	}

	private MvcResult send() throws Exception {
		return mvc.perform(submit(BODY)).andExpect(status().isAccepted())
				.andExpect(jsonPath("$.data.submissionStatus").value("SUBMITTED")).andReturn();
	}

	private void sendForMatching() throws Exception {
		send();
		// 외부 검열 판정만 대체한다. 글·원점·매칭 요청은 실제 발송이 만든 행을 사용한다.
		assertThat(jdbc.update("UPDATE direction_post SET moderation_status = 'PASSED'")).isOne();
	}

	private DirectionMatchingWorker.BatchCommand batch(Instant at) {
		var retry = new OutboxRetryPolicy(3, attempt -> Duration.ofSeconds(1));
		return new DirectionMatchingWorker.BatchCommand(1, "usage-435", at, at.plusSeconds(60), retry);
	}

	private DirectionMatchingWorker.BatchResult match(Instant at, Outcome expected) {
		var result = worker.processBatch(batch(at));
		assertThat(result.claimed()).isOne();
		assertThat(result.outcomes()).containsExactly(expected);
		return result;
	}

	private void assertMatchingStatus(String expected) {
		assertThat(jdbc.queryForList("""
				SELECT status FROM outbox_event WHERE event_type = 'RECIPIENT_MATCH_REQUESTED'
				""", String.class)).containsExactly(expected);
	}

	private void assertRecipients(List<Long> expected) {
		assertThat(jdbc.queryForList("SELECT recipient_id FROM post_recipient ORDER BY recipient_id", Long.class))
				.containsExactlyElementsOf(expected);
		assertThat(subjects("MATCH")).containsExactlyElementsOf(expected);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM outbox_event WHERE event_type = 'RECIPIENTS_CONFIRMED'
				""", Integer.class)).isEqualTo(expected.size());
	}

	private long account(String nickname) {
		long user = jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', ?, 'ko-KR', 'Asia/Seoul', ?) RETURNING id
				""", Long.class, REGION, nickname);
		jdbc.update("""
				INSERT INTO location_consent_history (user_id, terms_version, action, recorded_at)
				VALUES (?, 'test-v1', 'CONSENT', ?)
				""", user, Timestamp.from(NOW.minusSeconds(120)));
		return user;
	}

	private void locate(long user, String latitude, String longitude) {
		presences.save(ActiveUserPresence.create(user, new BigDecimal(latitude), new BigDecimal(longitude), null,
				REGION, BigDecimal.ONE, true, NOW.minusSeconds(60), NOW.plusSeconds(3600)));
	}

	private MockHttpServletRequestBuilder authenticated(MockHttpServletRequestBuilder request) {
		return request.with(AppRequestHeaders.android()).with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
				.jwt(token -> token.subject(Long.toString(sender))));
	}

	private String observation(String latitude, Instant at) {
		return """
				{"latitude":%s,"longitude":%s,"accuracyMeters":10,"receiveAllowed":true,"observedAt":"%s"}
				""".formatted(latitude, LON, at);
	}

	private MockHttpServletRequestBuilder update(String latitude, Instant at) {
		return authenticated(put(PRESENCE)).contentType(MediaType.APPLICATION_JSON).content(observation(latitude, at));
	}

	private MockHttpServletRequestBuilder preview() {
		return authenticated(get("/api/v1/direction/preview"));
	}

	private MockHttpServletRequestBuilder submit(String body) {
		return authenticated(post("/api/v1/direction/posts")).header("Idempotency-Key", "usage-435")
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"approvedQuestionId":%d,"schemeId":%d,"segmentKey":"N","bodyText":"%s","mediaIds":[]}
						""".formatted(question, scheme, body));
	}

	private List<Long> subjects(String operation) {
		return jdbc.queryForList("""
				SELECT subject_user_id FROM location_usage_record WHERE operation_code = ? ORDER BY subject_user_id
				""", Long.class, operation);
	}

	private int count(String table) {
		return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
	}

	private void concurrently(Callable<?> first, Callable<?> second) throws Exception {
		CyclicBarrier start = new CyclicBarrier(2);
		try (var pool = Executors.newFixedThreadPool(2)) {
			var futures = List.of(first, second).stream().map(action -> pool.submit(() -> {
				start.await(5, TimeUnit.SECONDS);
				return action.call();
			})).toList();
			for (var future : futures) {
				future.get(15, TimeUnit.SECONDS);
			}
		}
	}
}
