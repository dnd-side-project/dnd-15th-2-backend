/**
 * Created at: 2027-01-02T17:30:02+09:00
 * Source scenario: TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-INT-001 through INT-003
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.service.AccountStatusService;
import com.dnd.qello.account.service.AccountWithdrawalService;
import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.repository.AnswerRepository;
import com.dnd.qello.filtering.domain.FilterDecision;
import com.dnd.qello.filtering.domain.FilterJob;
import com.dnd.qello.filtering.domain.FilterRelease;
import com.dnd.qello.filtering.domain.FilterTarget;
import com.dnd.qello.filtering.domain.FilterTargetType;
import com.dnd.qello.filtering.domain.FilterVerdict;
import com.dnd.qello.filtering.repository.FilterDecisionRepository;
import com.dnd.qello.filtering.repository.FilterJobRepository;
import com.dnd.qello.filtering.repository.FilterReleaseRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@ActiveProfiles("test")
class AppealEligibilityIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String MODEL = "appeal-eligibility-fixture";
	private static final String INELIGIBLE_MESSAGE = "현재 계정 상태로는 이의제기를 접수할 수 없습니다.";

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private Clock clock;
	@Autowired
	private AccountStatusService statuses;
	@Autowired
	private AccountWithdrawalService withdrawals;
	@Autowired
	private AnswerRepository answers;
	@Autowired
	private FilterReleaseRepository releases;
	@Autowired
	private FilterJobRepository jobs;
	@Autowired
	private FilterDecisionRepository decisions;

	private AppUser author;
	private AppUser sender;
	private long questionId;
	private long releaseId;

	@TestConfiguration
	static class FixedTime {
		@Bean
		@Primary
		Clock appealClock() {
			// JWT 검증에는 시스템 시계가 쓰인다.
			return Clock.fixed(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
		}
	}

	@BeforeEach
	void prepareFixtures() throws Exception {
		author = register();
		sender = register();
		Timestamp now = Timestamp.from(clock.instant());
		questionId = jdbc.queryForObject("""
				INSERT INTO approved_question
					(source_type, status, question_text, answer_format, active_from, approved_at, approved_by)
				VALUES ('OPERATOR', 'ACTIVE', '이의제기 접수 질문', 'TEXT', ?, ?, ?) RETURNING id
				""", Long.class, now, now, sender.id());
		releaseId = releases.save(FilterRelease.candidate("test-norm", "test-rules", "test-map", MODEL, clock.instant())
				.markOfflineEvaluated().designateShadow().designateCanary().promote(clock.instant())).id();
	}

	@AfterEach
	void removeFixtures() {
		jdbc.update("""
				DELETE FROM outbox_event WHERE aggregate_type = 'APPEAL_CASE' AND aggregate_id IN
					(SELECT id FROM appeal_case WHERE filter_decision_id IN
						(SELECT id FROM filter_decision WHERE requested_release_id = ?))
				""", releaseId);
		jdbc.update("""
				DELETE FROM appeal_case WHERE filter_decision_id IN
					(SELECT id FROM filter_decision WHERE requested_release_id = ?)
				""", releaseId);
		jdbc.update("DELETE FROM filter_decision WHERE requested_release_id = ?", releaseId);
		jdbc.update("DELETE FROM filter_job WHERE filter_release_id = ?", releaseId);
		jdbc.update("DELETE FROM filter_release WHERE id = ?", releaseId);
		jdbc.update("""
				DELETE FROM answer WHERE post_recipient_id IN
					(SELECT r.id FROM post_recipient r JOIN direction_post p ON p.id = r.post_id
					 WHERE p.approved_question_id = ?)
				""", questionId);
		jdbc.update("""
				DELETE FROM post_recipient WHERE post_id IN
					(SELECT id FROM direction_post WHERE approved_question_id = ?)
				""", questionId);
		jdbc.update("DELETE FROM direction_post WHERE approved_question_id = ?", questionId);
		jdbc.update("DELETE FROM approved_question WHERE id = ?", questionId);
		removeAccount(author);
		removeAccount(sender);
	}

	@Test
	@DisplayName("INT-001: 활성 작성자의 접수만 OPEN 한 행을 만들고 중복은 기존 409로 거절한다")
	void acceptsActiveAuthorOnlyOnce() throws Exception {
		var target = moderatedAnswer(FilterVerdict.BLOCK, 10);
		var before = publicationState(target);
		var request = filing("ANSWER", target.answerId(), target.decisionId(), author);

		assertOpenFiling(request, target);
		expectError(request, HttpStatus.CONFLICT, "FLT-INFRA-001");

		assertSingleOpenRow(target);
		assertThat(publicationState(target)).isEqualTo(before);
	}

	@Test
	@DisplayName("INT-001: 기존 소유권·판정·기한·입력·인증 오류 계약을 유지하고 접수 행을 만들지 않는다")
	void preservesExistingFilingErrors() throws Exception {
		var hidden = moderatedAnswer(FilterVerdict.BLOCK, 10);
		var allowed = moderatedAnswer(FilterVerdict.ALLOW, 10);
		var expired = moderatedAnswer(FilterVerdict.BLOCK, 185);

		expectError(filing("ANSWER", hidden.answerId(), hidden.decisionId(), sender),
				HttpStatus.FORBIDDEN, "FLT-DOM-015");
		expectError(filing("ANSWER", hidden.answerId(), allowed.decisionId(), author),
				HttpStatus.NOT_FOUND, "FLT-DOM-017");
		expectError(filing("ANSWER", allowed.answerId(), allowed.decisionId(), author),
				HttpStatus.CONFLICT, "FLT-DOM-014");
		expectError(filing("ANSWER", expired.answerId(), expired.decisionId(), author),
				HttpStatus.CONFLICT, "FLT-DOM-013");
		expectError(filing("NICKNAME", hidden.answerId(), hidden.decisionId(), author),
				HttpStatus.BAD_REQUEST, "FLT-VAL-005");
		mvc.perform(filing("ANSWER", hidden.answerId(), hidden.decisionId(), null))
				.andExpect(status().isUnauthorized());

		for (var target : List.of(hidden, allowed, expired)) {
			assertThat(filingsFor(target)).isEmpty();
		}
	}

	@Test
	@DisplayName("INT-002: 탈퇴 유예 중에는 접수를 거절하고 철회 후 동일 토큰과 요청으로 접수한다")
	void refusesDuringWithdrawalAndAcceptsAfterCancellation() throws Exception {
		var target = moderatedAnswer(FilterVerdict.BLOCK, 10);
		var request = filing("ANSWER", target.answerId(), target.decisionId(), author);
		assertThat(withdrawals.request(author.id()).status()).isEqualTo(AccountStatus.WITHDRAWAL_PENDING);

		assertIneligibleWithoutSideEffects(request, target, AccountStatus.WITHDRAWAL_PENDING);

		assertThat(withdrawals.cancel(author.id()).status()).isEqualTo(AccountStatus.ACTIVE);
		assertOpenFiling(request, target);
	}

	@Test
	@DisplayName("INT-003: 계정 차단 중에는 접수를 거절하고 해제 후 동일 토큰과 요청으로 접수한다")
	void refusesWhileBlockedAndAcceptsAfterUnblocking() throws Exception {
		var target = moderatedAnswer(FilterVerdict.BLOCK, 10);
		var request = filing("ANSWER", target.answerId(), target.decisionId(), author);
		assertThat(statuses.block(author.id())).isEqualTo(AccountStatus.BLOCKED);

		assertIneligibleWithoutSideEffects(request, target, AccountStatus.BLOCKED);

		assertThat(statuses.unblock(author.id())).isEqualTo(AccountStatus.ACTIVE);
		assertOpenFiling(request, target);
	}

	private void assertIneligibleWithoutSideEffects(MockHttpServletRequestBuilder request, ModeratedAnswer target,
			AccountStatus accountStatus) throws Exception {
		assertThat(jdbc.queryForObject("SELECT status FROM user_account WHERE id = ?", String.class, author.id()))
				.isEqualTo(accountStatus.name());
		assertThat(filingsFor(target)).isEmpty();
		var before = publicationState(target);

		mvc.perform(request).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("FLT-APP-002"))
				.andExpect(jsonPath("$.message").value(INELIGIBLE_MESSAGE))
				.andExpect(jsonPath("$.errorDetail.reason").value(INELIGIBLE_MESSAGE));

		assertThat(filingsFor(target)).isEmpty();
		assertThat(publicationState(target)).isEqualTo(before);
	}

	private void assertOpenFiling(MockHttpServletRequestBuilder request, ModeratedAnswer target) throws Exception {
		var before = publicationState(target);
		mvc.perform(request).andExpect(status().isCreated())
				.andExpect(jsonPath("$.data.status").value("OPEN"))
				.andExpect(jsonPath("$.data.appellantUserId").value(author.id()));
		assertSingleOpenRow(target);
		assertThat(publicationState(target)).isEqualTo(before);
	}

	private void assertSingleOpenRow(ModeratedAnswer target) {
		assertThat(filingsFor(target)).singleElement().satisfies(row -> assertThat(row)
				.containsEntry("appellant_user_id", author.id())
				.containsEntry("target_type", "ANSWER")
				.containsEntry("target_id", target.answerId())
				.containsEntry("filter_decision_id", target.decisionId())
				.containsEntry("status", "OPEN"));
	}

	private void expectError(MockHttpServletRequestBuilder request, HttpStatus httpStatus, String code)
			throws Exception {
		mvc.perform(request).andExpect(status().is(httpStatus.value()))
				.andExpect(jsonPath("$.errorDetail.code").value(code));
	}

	private List<Map<String, Object>> filingsFor(ModeratedAnswer target) {
		return jdbc.queryForList("""
				SELECT appellant_user_id, target_type, target_id, filter_decision_id, status
				FROM appeal_case WHERE (target_type = 'ANSWER' AND target_id = ?) OR filter_decision_id = ?
				""", target.answerId(), target.decisionId());
	}

	private Map<String, Object> publicationState(ModeratedAnswer target) {
		return jdbc.queryForMap("""
				SELECT a.status AS answer_status, a.moderation_status, j.status AS job_status, j.resolved_verdict,
					(SELECT count(*) FROM outbox_event WHERE event_type = 'MODERATION_APPEAL_RESOLVED') AS restores
				FROM answer a CROSS JOIN filter_job j WHERE a.id = ? AND j.id = ?
				""", target.answerId(), target.jobId());
	}

	private MockHttpServletRequestBuilder filing(String targetType, long answerId, long decisionId, AppUser user) {
		var request = post("/api/v1/filtering/appeals").with(AppRequestHeaders.ios())
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"targetType":"%s","targetId":%d,"filterDecisionId":%d}
						""".formatted(targetType, answerId, decisionId));
		return user == null ? request : request.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken());
	}

	private AppUser register() throws Exception {
		var result = mvc.perform(post("/api/v1/auth/devices").with(AppRequestHeaders.ios())
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"installationId":"%s","platform":"IOS","countryCode":"KR","locale":"ko-KR",
						 "timezone":"Asia/Seoul","ageOver14Confirmed":true,"agreements":%s}
						""".formatted(UUID.randomUUID(), TestTermsAgreements.JSON)))
				.andExpect(status().isCreated()).andReturn();
		var data = mapper.readTree(result.getResponse().getContentAsByteArray()).required("data");
		return new AppUser(data.required("userId").asLong(), data.required("accessToken").asText());
	}

	private void removeAccount(AppUser user) {
		if (user != null) {
			jdbc.update("DELETE FROM device_credential WHERE user_id = ?", user.id());
			jdbc.update("DELETE FROM terms_consent_history WHERE user_id = ?", user.id());
			jdbc.update("DELETE FROM location_consent_history WHERE user_id = ?", user.id());
			jdbc.update("DELETE FROM user_account WHERE id = ?", user.id());
		}
	}

	private ModeratedAnswer moderatedAnswer(FilterVerdict verdict, long decisionAgeDays) {
		Instant now = clock.instant();
		Instant decidedAt = now.minus(decisionAgeDays, ChronoUnit.DAYS);
		Instant submittedAt = decidedAt.minusSeconds(60);
		long slot = createRecipientSlot(submittedAt);
		Answer answer = Answer.submit(slot, author.id(), UUID.randomUUID().toString(), "접수 대상 답변",
				"KR", BigDecimal.valueOf(90), "NEAR", submittedAt, 5000L)
				.startSafetyCheck().markSafetyPassed().publish(submittedAt);
		long answerId = answers.save(verdict == FilterVerdict.BLOCK ? answer.hide(decidedAt) : answer).getId();
		var target = FilterTarget.of(FilterTargetType.ANSWER, answerId);
		var job = jobs.save(FilterJob.create(target, releaseId, UUID.randomUUID().toString(),
				submittedAt.plusSeconds(600), submittedAt).applyAutomatedDecision(1, verdict, decidedAt));
		var decision = decisions.save(FilterDecision.of(job.id(), 1, verdict, releaseId, MODEL, decidedAt));
		return new ModeratedAnswer(answerId, job.id(), decision.id());
	}

	private long createRecipientSlot(Instant submittedAt) {
		Timestamp submitted = Timestamp.from(submittedAt);
		long postId = jdbc.queryForObject("""
				INSERT INTO direction_post
					(sender_id, approved_question_id, status, idempotency_key, body_text,
					 coarse_region_code, moderation_status, submitted_at, published_at, expires_at)
				VALUES (?, ?, 'ACTIVE', ?, '글', 'KR', 'PASSED', ?, ?, ?) RETURNING id
				""", Long.class, sender.id(), questionId, UUID.randomUUID().toString(), submitted, submitted,
				Timestamp.from(submittedAt.plus(1, ChronoUnit.HOURS)));
		return jdbc.queryForObject("""
				INSERT INTO post_recipient
					(post_id, recipient_id, status, distance_band, matched_bearing_deg, matched_region_code, matched_at,
					 inbound_bearing_deg, distance_m)
				VALUES (?, ?, 'AVAILABLE', 'NEAR', 10, 'KR', ?, 190, 5000) RETURNING id
				""", Long.class, postId, author.id(), submitted);
	}

	private record AppUser(long id, String accessToken) {
	}

	private record ModeratedAnswer(long answerId, long jobId, long decisionId) {
	}
}
