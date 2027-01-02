/**
 * Created at: 2026-08-18T22:30:00+09:00
 * Source scenario: TEST-PLAN-GH-154-REPORT-INTAKE-API-INT-001 through INT-015
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-004 (added 2027-01-02T05:56:36Z)
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.support.TransactionTemplate;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.service.AccountStatusService;
import com.dnd.qello.account.service.AccountWithdrawalService;
import com.dnd.qello.answer.domain.Answer;
import com.dnd.qello.answer.domain.AnswerModerationStatus;
import com.dnd.qello.answer.domain.AnswerStatus;
import com.dnd.qello.answer.repository.AnswerRepository;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.auth.token.AccessTokenProperties;
import com.dnd.qello.direction.service.ReceiveSlotReleaseService;
import com.dnd.qello.safety.domain.Report;
import com.dnd.qello.safety.domain.ReportContentSnapshot;
import com.dnd.qello.safety.domain.ReportReason;
import com.dnd.qello.safety.domain.ReportSubmission;
import com.dnd.qello.safety.error.SafetyErrorCode;
import com.dnd.qello.safety.error.SafetyException;
import com.dnd.qello.safety.repository.ReportContentSnapshotRepository;
import com.dnd.qello.safety.repository.SafetyRepository;
import com.dnd.qello.safety.service.ReportOutcome;
import com.dnd.qello.safety.service.SafetyReportService;
import com.dnd.qello.safety.service.SafetyService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Import(ReportIntakeApiIntegrationTest.SafetyClockConfiguration.class)
class ReportIntakeApiIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION = "TEST-GH154";
	private static final Instant NOW = Instant.parse("2026-08-18T12:00:00Z");

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private TransactionTemplate transactionTemplate;
	@Autowired
	private AnswerRepository answerRepository;
	@MockitoSpyBean
	private SafetyRepository safetyRepository;
	@Autowired
	private ReportContentSnapshotRepository reportContentSnapshotRepository;
	@Autowired
	private SafetyReportService safetyReportService;
	@Autowired
	private SafetyService safetyService;
	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JwtEncoder jwtEncoder;
	@Autowired
	private AccessTokenProperties accessTokenProperties;
	@Autowired
	private AccountStatusService accountStatusService;
	@Autowired
	private AccountWithdrawalService accountWithdrawalService;
	@MockitoSpyBean
	private ReceiveSlotReleaseService slotReleaseService;

	private long reporterId;
	private long authorId;
	private long senderId;
	private long unrelatedUserId;
	private long postId;
	private long answerId;
	private long reporterRecipientId;
	private long questionId;

	@AfterEach
	void cleanSchemaFixtures() {
		jdbc.update("TRUNCATE report_case_event");
		jdbc.update("TRUNCATE report_content_snapshot");
		jdbc.update("DELETE FROM notification_delivery");
		jdbc.update("DELETE FROM notification");
		jdbc.update("DELETE FROM moderation_review");
		jdbc.update("DELETE FROM user_block");
		jdbc.update("DELETE FROM report");
		jdbc.update("DELETE FROM report_case");
		jdbc.update("DELETE FROM outbox_event");
		jdbc.update("DELETE FROM media_attachment");
		jdbc.update("DELETE FROM media_asset");
		jdbc.update("DELETE FROM answer");
		jdbc.update("DELETE FROM post_recipient");
		jdbc.update("DELETE FROM post_audience");
		jdbc.update("DELETE FROM direction_post");
		jdbc.update("DELETE FROM approved_question");
		jdbc.update("DELETE FROM recipient_receive_state WHERE user_id IN "
				+ "(SELECT id FROM user_account WHERE coarse_region_code = ?)", REGION);
		jdbc.update("DELETE FROM user_account WHERE coarse_region_code = ?", REGION);
		jdbc.update("DELETE FROM region_code WHERE code = ?", REGION);
	}

	@BeforeEach
	void setUpSchemaFixtures() {
		jdbc.update("INSERT INTO region_code (code, parent_code, display_name, level) "
				+ "VALUES ('KR', NULL, 'Korea', 'COUNTRY') ON CONFLICT (code, level) DO NOTHING");
		jdbc.update("INSERT INTO region_code (code, parent_code, display_name, level) "
				+ "VALUES (?, 'KR', 'GH154 Test', 'REGION')", REGION);

		reporterId = account("reporter");
		authorId = account("author");
		senderId = account("sender");
		unrelatedUserId = account("unrelated");
		questionId = question();
		postId = post(senderId, "gh154-post");
		// ANSWERED로의 실제 전이는 별도 트랜잭션에서 capacity_released_at과 함께
		// 기록돼야 하는 지연 트리거 제약이 있다 — 이 테스트는 열람 자격만
		// 필요하므로 AVAILABLE(+ 만료 전) 경로로 자격을 준다.
		long authorRecipientId = insertRecipient(postId, authorId, "AVAILABLE");
		// reporter는 같은 질문글의 또 다른 recipient다 — sender가 아니어도 답변을
		// 열람·신고할 수 있는 현실적인 경로(#79 이후 recipient 간 상호 열람)다.
		reporterRecipientId = insertRecipient(postId, reporterId, "AVAILABLE");
		answerId = answerRepository.save(Answer.restore(null, authorRecipientId, authorId,
				AnswerStatus.PUBLISHED, "gh154-answer", "신고 대상 답변", REGION,
				BigDecimal.valueOf(90), "NEAR", AnswerModerationStatus.PASSED,
				NOW, NOW, null, 5000L, null, 0)).getId();
	}

	@Test
	@DisplayName("신고 접수는 report·스냅샷·사건·CASE_OPENED 이벤트를 같은 트랜잭션에서 만든다 (INV-RPT-003)")
	void submitCreatesReportSnapshotCaseAndEventAtomically() {
		ReportOutcome outcome = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);

		assertThat(outcome.alreadyReceived()).isFalse();
		Report saved = outcome.report();
		assertThat(reportContentSnapshotRepository.findByReportId(saved.id())).isPresent();
		assertThat(saved.caseId()).isNotNull();
		Integer caseCount = jdbc.queryForObject(
				"SELECT count(*) FROM report_case WHERE answer_id = ? AND status = 'OPEN'", Integer.class, answerId);
		assertThat(caseCount).isEqualTo(1);
		Integer eventCount = jdbc.queryForObject(
				"SELECT count(*) FROM report_case_event WHERE case_id = ? AND event_type = 'CASE_OPENED'",
				Integer.class, saved.caseId());
		assertThat(eventCount).isEqualTo(1);
	}

	@Test
	@DisplayName("같은 신고자의 열린 신고 재접수는 새 행을 만들지 않고 기존 접수증을 반환한다")
	void resubmitReturnsExistingOpenReport() {
		ReportOutcome first = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);

		ReportOutcome second = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW.plusSeconds(10));

		assertThat(second.alreadyReceived()).isTrue();
		assertThat(second.report().id()).isEqualTo(first.report().id());
		Integer reportCount = jdbc.queryForObject(
				"SELECT count(*) FROM report WHERE reporter_id = ? AND answer_id = ?",
				Integer.class, reporterId, answerId);
		assertThat(reportCount).isEqualTo(1);
	}

	@Test
	@DisplayName("MORE_INFO_REQUIRED 상태에서도 재접수는 멱등하다 (Foundation INV-RPT-002 회귀 확인)")
	void resubmitIsIdempotentWhenExistingReportAwaitsMoreInfo() {
		ReportOutcome first = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);
		jdbc.update("UPDATE report SET status = 'MORE_INFO_REQUIRED' WHERE id = ?", first.report().id());

		ReportOutcome second = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW.plusSeconds(10));

		assertThat(second.alreadyReceived()).isTrue();
		assertThat(second.report().id()).isEqualTo(first.report().id());
	}

	@Test
	@DisplayName("서로 다른 신고자 2명의 동시 신고는 사건 1개로 수렴한다 (INV-RPT-001)")
	void concurrentReportsFromDifferentReportersMergeIntoOneCase() throws Exception {
		long secondReporterId = account("second-reporter");
		insertRecipient(postId, secondReporterId, "AVAILABLE");
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<ReportOutcome>> results = List.of(
					executor.submit(() -> submitAnswerReportInTransaction(reporterId, answerId, ready, start)),
					executor.submit(() -> submitAnswerReportInTransaction(secondReporterId, answerId, ready, start)));
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			ReportOutcome first = results.get(0).get(10, TimeUnit.SECONDS);
			ReportOutcome second = results.get(1).get(10, TimeUnit.SECONDS);

			assertThat(first.report().caseId()).isEqualTo(second.report().caseId());
			Integer caseCount = jdbc.queryForObject(
					"SELECT count(*) FROM report_case WHERE answer_id = ?", Integer.class, answerId);
			assertThat(caseCount).isEqualTo(1);
			Integer openedEvents = jdbc.queryForObject(
					"SELECT count(*) FROM report_case_event WHERE case_id = ? AND event_type = 'CASE_OPENED'",
					Integer.class, first.report().caseId());
			Integer attachedEvents = jdbc.queryForObject(
					"SELECT count(*) FROM report_case_event WHERE case_id = ? AND event_type = 'REPORT_ATTACHED'",
					Integer.class, first.report().caseId());
			assertThat(openedEvents).isEqualTo(1);
			assertThat(attachedEvents).isEqualTo(1);
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	@DisplayName("종결된 사건과 내용이 같은 재신고는 새 사건 없이 DUPLICATE_SUPPRESSED 이벤트만 남긴다")
	void resubmitAfterResolutionIsSuppressedWhenContentUnchanged() {
		ReportOutcome first = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);
		jdbc.update("UPDATE report SET status = 'NO_VIOLATION', resolved_at = ? WHERE id = ?",
				Timestamp.from(NOW.plusSeconds(60)), first.report().id());
		jdbc.update(
				"UPDATE report_case SET status = 'RESOLVED', decision = 'NO_VIOLATION', resolved_at = ? WHERE id = ?",
				Timestamp.from(NOW.plusSeconds(60)), first.report().caseId());

		ReportOutcome second = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW.plusSeconds(120));

		assertThat(second.alreadyReceived()).isTrue();
		assertThat(second.report().id()).isEqualTo(first.report().id());
		Integer reportCount = jdbc.queryForObject(
				"SELECT count(*) FROM report WHERE reporter_id = ? AND answer_id = ?",
				Integer.class, reporterId, answerId);
		assertThat(reportCount).isEqualTo(1);
		Integer suppressedEvents = jdbc.queryForObject(
				"SELECT count(*) FROM report_case_event WHERE case_id = ? AND event_type = 'DUPLICATE_SUPPRESSED'",
				Integer.class, first.report().caseId());
		assertThat(suppressedEvents).isEqualTo(1);
	}

	@Test
	@DisplayName("종결된 사건이라도 내용이 바뀌었으면 새 사건을 만든다")
	void resubmitAfterResolutionCreatesNewCaseWhenContentChanged() {
		ReportOutcome first = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);
		jdbc.update("UPDATE report SET status = 'NO_VIOLATION', resolved_at = ? WHERE id = ?",
				Timestamp.from(NOW.plusSeconds(60)), first.report().id());
		jdbc.update(
				"UPDATE report_case SET status = 'RESOLVED', decision = 'NO_VIOLATION', resolved_at = ? WHERE id = ?",
				Timestamp.from(NOW.plusSeconds(60)), first.report().caseId());
		jdbc.update("UPDATE answer SET body_text = '수정된 본문' WHERE id = ?", answerId);

		ReportOutcome second = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW.plusSeconds(120));

		assertThat(second.alreadyReceived()).isFalse();
		assertThat(second.report().id()).isNotEqualTo(first.report().id());
		assertThat(second.report().caseId()).isNotEqualTo(first.report().caseId());
	}

	@Test
	@DisplayName("열람 자격이 없는 답변 신고는 404다")
	void reportingUnviewableAnswerIsNotFound() {
		long strangerId = account("stranger");

		assertThatThrownBy(() -> safetyReportService.submitAnswerReport(
				strangerId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW))
				.isInstanceOf(SafetyException.class)
				.hasFieldOrPropertyWithValue("errorCode", SafetyErrorCode.REPORT_TARGET_NOT_FOUND);
	}

	@Test
	@DisplayName("자기 답변을 신고하면 400이다")
	void reportingOwnAnswerIsRejected() {
		assertThatThrownBy(() -> safetyReportService.submitAnswerReport(
				authorId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW))
				.isInstanceOf(SafetyException.class)
				.hasFieldOrPropertyWithValue("errorCode", SafetyErrorCode.SELF_REPORT_NOT_ALLOWED);
	}

	@Test
	@DisplayName("주입된 rate limit 한도를 초과하면 429다")
	void exceedingRateLimitIsRejected() {
		for (int i = 0; i < 10; i++) {
			jdbc.update("""
					INSERT INTO report (reporter_id, target_user_id, reason_code, status, created_at)
					VALUES (?, ?, 'SPAM_OR_ADVERTISING', 'NO_VIOLATION', ?)
					""", reporterId, unrelatedUserId, Timestamp.from(NOW.minusSeconds(30)));
		}

		assertThatThrownBy(() -> safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW))
				.isInstanceOf(SafetyException.class)
				.hasFieldOrPropertyWithValue("errorCode", SafetyErrorCode.REPORT_RATE_LIMIT_EXCEEDED);
	}

	@Test
	@DisplayName("blockAuthor=true는 신고 저장과 같은 트랜잭션에서 차단까지 만든다")
	void blockAuthorOptionCreatesBlockInSameTransaction() {
		ReportOutcome outcome = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), true, NOW);

		assertThat(outcome.alreadyReceived()).isFalse();
		Integer blockCount = jdbc.queryForObject(
				"SELECT count(*) FROM user_block WHERE blocker_id = ? AND blocked_id = ? AND released_at IS NULL",
				Integer.class, reporterId, authorId);
		assertThat(blockCount).isEqualTo(1);
	}

	@Test
	@DisplayName("blockAuthor=true 경로에서 차단 삽입이 실패하면 신고·스냅샷·사건이 모두 롤백된다")
	void blockAuthorFailureRollsBackReportSnapshotAndCase() {
		// 실제 기존 차단 행으로 실패를 재현하면 열람 자격 NOT EXISTS 조건(신고자-작성자
		// 양방향)에도 걸려 대상 조회 자체가 404가 된다. block insert 단계만 실패시키기
		// 위해 이 테스트의 reporterId/authorId 조합에만 매칭되는 spy 스텁을 쓴다.
		doThrow(new DataIntegrityViolationException("gh154 rollback test"))
				.when(safetyRepository)
				.block(argThat(block -> block.blockerId() == reporterId && block.blockedId() == authorId));

		assertThatThrownBy(() -> safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), true, NOW))
				.isInstanceOf(DataIntegrityViolationException.class);

		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM report WHERE reporter_id = ? AND answer_id = ?",
				Integer.class, reporterId, answerId)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM report_content_snapshot", Integer.class)).isZero();
		assertThat(jdbc.queryForObject(
				"SELECT count(*) FROM report_case WHERE answer_id = ?", Integer.class, answerId)).isZero();
		Integer activeBlockCount = jdbc.queryForObject(
				"SELECT count(*) FROM user_block WHERE blocker_id = ? AND blocked_id = ?",
				Integer.class, reporterId, authorId);
		assertThat(activeBlockCount).isZero();
	}

	@Test
	@DisplayName("같은 신고자의 동시 재신고는 하나만 새로 접수되고 나머지는 기존 접수증을 반환한다")
	void concurrentReportsFromSameReporterAreIdempotent() throws Exception {
		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<ReportOutcome>> results = List.of(
					executor.submit(() -> submitAnswerReportInTransaction(reporterId, answerId, ready, start)),
					executor.submit(() -> submitAnswerReportInTransaction(reporterId, answerId, ready, start)));
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			ReportOutcome first = results.get(0).get(10, TimeUnit.SECONDS);
			ReportOutcome second = results.get(1).get(10, TimeUnit.SECONDS);

			assertThat(first.report().id()).isEqualTo(second.report().id());
			assertThat(List.of(first.alreadyReceived(), second.alreadyReceived()))
					.containsExactlyInAnyOrder(false, true);
			Integer reportCount = jdbc.queryForObject(
					"SELECT count(*) FROM report WHERE reporter_id = ? AND answer_id = ?",
					Integer.class, reporterId, answerId);
			assertThat(reportCount).isEqualTo(1);
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	@DisplayName("한도 직전의 동시 요청은 하나만 성공한다 (rate limit 원자성)")
	void concurrentReportsFromSameReporterEnforceRateLimitAtomically() throws Exception {
		for (int i = 0; i < 9; i++) {
			jdbc.update("""
					INSERT INTO report (reporter_id, target_user_id, reason_code, status, created_at)
					VALUES (?, ?, 'SPAM_OR_ADVERTISING', 'NO_VIOLATION', ?)
					""", reporterId, unrelatedUserId, Timestamp.from(NOW.minusSeconds(30)));
		}
		long secondAuthorId = account("rate-limit-second-author");
		long secondAuthorRecipientId = insertRecipient(postId, secondAuthorId, "AVAILABLE");
		long secondAnswerId = answerRepository.save(Answer.restore(null, secondAuthorRecipientId, secondAuthorId,
				AnswerStatus.PUBLISHED, "gh154-answer-3", "두 번째 신고 대상 답변", REGION,
				BigDecimal.valueOf(90), "NEAR", AnswerModerationStatus.PASSED,
				NOW, NOW, null, 5000L, null, 0)).getId();

		ExecutorService executor = Executors.newFixedThreadPool(2);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		try {
			List<Future<ReportOutcome>> results = List.of(
					executor.submit(() -> submitAnswerReportInTransaction(reporterId, answerId, ready, start)),
					executor.submit(() -> submitAnswerReportInTransaction(reporterId, secondAnswerId, ready, start)));
			assertThat(ready.await(5, TimeUnit.SECONDS)).isTrue();
			start.countDown();

			int succeeded = 0;
			int rateLimited = 0;
			for (Future<ReportOutcome> result : results) {
				try {
					ReportOutcome outcome = result.get(10, TimeUnit.SECONDS);
					assertThat(outcome.alreadyReceived()).isFalse();
					succeeded++;
				} catch (ExecutionException e) {
					assertThat(e.getCause()).isInstanceOf(SafetyException.class)
							.hasFieldOrPropertyWithValue("errorCode", SafetyErrorCode.REPORT_RATE_LIMIT_EXCEEDED);
					rateLimited++;
				}
			}
			assertThat(succeeded).isEqualTo(1);
			assertThat(rateLimited).isEqualTo(1);
			Integer totalReports = jdbc.queryForObject(
					"SELECT count(*) FROM report WHERE reporter_id = ? AND created_at >= ?",
					Integer.class, reporterId, Timestamp.from(NOW.minusSeconds(60)));
			assertThat(totalReports).isEqualTo(10);
		} finally {
			executor.shutdownNow();
		}
	}

	@Test
	@DisplayName("매칭 이력이 없는 사용자 신고는 404다")
	void reportingUnrelatedUserIsNotFound() {
		assertThatThrownBy(() -> safetyReportService.submitUserReport(
				reporterId, unrelatedUserId, submission(ReportReason.IMPERSONATION), false, NOW))
				.isInstanceOf(SafetyException.class)
				.hasFieldOrPropertyWithValue("errorCode", SafetyErrorCode.REPORT_TARGET_NOT_FOUND);
	}

	@Test
	@DisplayName("방향글로 마주친 사용자 신고는 성공하고 닉네임을 스냅샷 본문으로 캡처한다")
	void reportingMatchedUserSucceedsAndCapturesNickname() {
		ReportOutcome outcome = safetyReportService.submitUserReport(
				reporterId, authorId, submission(ReportReason.IMPERSONATION), false, NOW);

		assertThat(outcome.alreadyReceived()).isFalse();
		ReportContentSnapshot snapshot = reportContentSnapshotRepository.findByReportId(outcome.report().id())
				.orElseThrow();
		assertThat(snapshot.bodyText()).isEqualTo("author");
	}

	@Test
	@DisplayName("질문글 신고는 성공하고 발신자를 authorId로, 본문을 스냅샷으로 캡처한다")
	void reportingPostSucceeds() {
		ReportOutcome outcome = safetyReportService.submitPostReport(
				reporterId, postId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);

		assertThat(outcome.alreadyReceived()).isFalse();
		assertThat(outcome.report().directionPostId()).isEqualTo(postId);
		ReportContentSnapshot snapshot = reportContentSnapshotRepository.findByReportId(outcome.report().id())
				.orElseThrow();
		assertThat(snapshot.authorId()).isEqualTo(senderId);
	}

	@Test
	@DisplayName("내 신고 내역은 최신순이며 다른 신고자의 신고를 포함하지 않는다")
	void findMyReportsReturnsOwnReportsInDescendingOrder() {
		long secondAuthorId = account("author2");
		long secondAuthorRecipientId = insertRecipient(postId, secondAuthorId, "AVAILABLE");
		long otherAnswerId = answerRepository.save(Answer.restore(null, secondAuthorRecipientId, secondAuthorId,
				AnswerStatus.PUBLISHED, "gh154-answer-2", "두 번째 답변", REGION,
				BigDecimal.valueOf(90), "NEAR", AnswerModerationStatus.PASSED,
				NOW, NOW, null, 5000L, null, 0)).getId();
		safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);
		safetyReportService.submitAnswerReport(
				reporterId, otherAnswerId, submission(ReportReason.HATE_OR_HARASSMENT), false, NOW.plusSeconds(10));
		long otherReporterId = account("other-reporter");
		insertRecipient(postId, otherReporterId, "AVAILABLE");
		safetyReportService.submitAnswerReport(
				otherReporterId, answerId, submission(ReportReason.PRIVACY_VIOLATION), false, NOW.plusSeconds(20));

		List<Report> myReports = safetyReportService.findMyReports(reporterId, null, null, 20);

		assertThat(myReports).hasSize(2);
		assertThat(myReports.get(0).createdAt()).isAfterOrEqualTo(myReports.get(1).createdAt());
		assertThat(myReports).allMatch(report -> report.reporterId() == reporterId);
	}

	@Test
	@DisplayName("본인 소유가 아닌 신고 조회는 404다 (403 아님 — 존재 비노출)")
	void findReportReturnsNotFoundForNonOwner() {
		ReportOutcome outcome = safetyReportService.submitAnswerReport(
				reporterId, answerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW);
		long otherUserId = account("other-viewer");

		assertThatThrownBy(() -> safetyReportService.requireOwnReport(outcome.report().id(), otherUserId))
				.isInstanceOf(SafetyException.class)
				.hasFieldOrPropertyWithValue("errorCode", SafetyErrorCode.REPORT_NOT_FOUND);
	}

	@Test
	@DisplayName("SafetyController가 감싸는 차단·차단 해제 서비스 경로는 그대로 동작한다(#93 이후 회귀 없음)")
	void blockAndReleaseServiceCallsSucceed() {
		safetyService.block(reporterId, authorId, NOW);
		Integer blockCount = jdbc.queryForObject(
				"SELECT count(*) FROM user_block WHERE blocker_id = ? AND blocked_id = ? AND released_at IS NULL",
				Integer.class, reporterId, authorId);
		assertThat(blockCount).isEqualTo(1);

		safetyService.releaseBlock(reporterId, authorId, NOW.plusSeconds(10));
		Integer activeAfterRelease = jdbc.queryForObject(
				"SELECT count(*) FROM user_block WHERE blocker_id = ? AND blocked_id = ? AND released_at IS NULL",
				Integer.class, reporterId, authorId);
		assertThat(activeAfterRelease).isZero();
	}

	@ParameterizedTest(name = "{0}: {1}")
	@MethodSource("ineligibleWrites")
	@DisplayName("유효한 앱 세션의 안전 기능 쓰기는 부적격 중 변경 없이 거절되고 계정 복구 후 재시도된다")
	void rejectsValidSafetyWritesUntilAccountRecovers(SafetyWrite write, AccountStatus accountStatus) throws Exception {
		SafetyRelationship control = activeControlRelationship();
		SafetyRelationship subject = new SafetyRelationship(reporterId, authorId, senderId, postId, answerId,
				reporterRecipientId);
		prepareWrite(write, control);
		prepareWrite(write, subject);
		String subjectBearer = bearerFor(subject.reporter());

		assertSuccessfulWrite(write, control, bearerFor(control.reporter()));
		makeIneligible(subject.reporter(), accountStatus);
		SafetyState before = committedSafetyState(subject);

		assertAccountRejection(perform(write, subject, subjectBearer));
		assertThat(committedSafetyState(subject)).isEqualTo(before);

		restoreActive(subject.reporter(), accountStatus);
		assertSuccessfulWrite(write, subject, subjectBearer);
	}

	@ParameterizedTest
	@EnumSource(value = AccountStatus.class, names = {"WITHDRAWAL_PENDING", "BLOCKED"})
	@DisplayName("정상 중복 신고는 기존 접수증을 반환하지만 부적격 중에는 반환하지 않는다")
	void rejectsDuplicateReportUntilAccountRecovers(AccountStatus accountStatus) throws Exception {
		SafetyRelationship subject = new SafetyRelationship(reporterId, authorId, senderId, postId, answerId,
				reporterRecipientId);
		String bearer = bearerFor(reporterId);
		assertSuccessfulWrite(SafetyWrite.REPORT_ANSWER, subject, bearer);
		long reportId = reportIdFor(reporterId);
		assertDuplicateReceipt(subject, bearer, reportId);

		makeIneligible(reporterId, accountStatus);
		SafetyState before = committedSafetyState(subject);
		assertAccountRejection(perform(SafetyWrite.REPORT_ANSWER, subject, bearer));
		assertThat(committedSafetyState(subject)).isEqualTo(before);

		restoreActive(reporterId, accountStatus);
		assertDuplicateReceipt(subject, bearer, reportId);
		assertThat(committedSafetyState(subject)).isEqualTo(before);
	}

	@Test
	@DisplayName("동시 차단의 슬롯 해제 후 장애가 나면 신고·사건·증거·이벤트·차단·수신 상태가 모두 원복된다")
	void failureAfterBlockReleasesSlotRollsBackEntireIntake() throws Exception {
		SafetyRelationship subject = new SafetyRelationship(reporterId, authorId, senderId, postId, answerId,
				reporterRecipientId);
		SafetyWrite write = SafetyWrite.REPORT_POST_AND_BLOCK;
		prepareWrite(write, subject);
		SafetyState before = committedSafetyState(subject);
		doAnswer(invocation -> {
			assertThat(invocation.callRealMethod()).isEqualTo(1);
			assertReportRows(write, subject);
			assertBlockAndReleasedSlot(subject);
			throw new IllegalStateException("synthetic failure after slot release");
		}).when(slotReleaseService).blockAllPendingFor(reporterId, senderId, NOW);

		perform(write, subject, bearerFor(reporterId))
				.andExpect(status().isInternalServerError())
				.andExpect(result -> assertThat(result.getResolvedException())
						.isInstanceOf(IllegalStateException.class).hasMessage("synthetic failure after slot release"));
		assertThat(committedSafetyState(subject)).isEqualTo(before);
	}

	private static Stream<Arguments> ineligibleWrites() {
		return Stream.of(SafetyWrite.values()).flatMap(write -> Stream.of(
				Arguments.of(write, AccountStatus.WITHDRAWAL_PENDING), Arguments.of(write, AccountStatus.BLOCKED)));
	}

	private void makeIneligible(long actor, AccountStatus status) {
		if (status == AccountStatus.WITHDRAWAL_PENDING) {
			accountWithdrawalService.request(actor);
		} else {
			accountStatusService.block(actor);
		}
		assertThat(accountStatus(actor)).isEqualTo(status.name());
	}

	private void restoreActive(long actor, AccountStatus previousStatus) {
		if (previousStatus == AccountStatus.WITHDRAWAL_PENDING) {
			accountWithdrawalService.cancel(actor);
		} else {
			accountStatusService.unblock(actor);
		}
		assertThat(accountStatus(actor)).isEqualTo(AccountStatus.ACTIVE.name());
	}

	private String accountStatus(long actor) {
		return jdbc.queryForObject("SELECT status FROM user_account WHERE id = ?", String.class, actor);
	}

	private SafetyRelationship activeControlRelationship() {
		long actor = account("control-reporter");
		long author = account("control-author");
		long sender = account("control-sender");
		long post = post(sender, "gh480-control-post");
		long recipient = insertRecipient(post, actor, "AVAILABLE");
		long answerRecipient = insertRecipient(post, author, "AVAILABLE");
		long answer = answerRepository.save(Answer.restore(null, answerRecipient, author, AnswerStatus.PUBLISHED,
				"gh480-control-answer", "정상 대조 답변", REGION, BigDecimal.valueOf(90), "NEAR",
				AnswerModerationStatus.PASSED, NOW, NOW, null, 5000L, null, 0)).getId();
		return new SafetyRelationship(actor, author, sender, post, answer, recipient);
	}

	private void prepareWrite(SafetyWrite write, SafetyRelationship relationship) {
		if (write == SafetyWrite.BLOCK || write == SafetyWrite.RELEASE_BLOCK
				|| write == SafetyWrite.REPORT_POST_AND_BLOCK) {
			jdbc.update("""
					INSERT INTO recipient_receive_state
						(user_id, active_unhandled_count, recent_received_count, recent_window_started_at, updated_at)
					VALUES (?, 1, 1, ?, ?)
					""", relationship.reporter(), Timestamp.from(NOW), Timestamp.from(NOW));
		}
		if (write == SafetyWrite.RELEASE_BLOCK) {
			safetyService.block(relationship.reporter(), relationship.sender(), NOW);
		}
	}

	private String bearerFor(long actor) {
		// The real decoder validates JWT expiry against wall-clock time, independently
		// of the fixed application clock.
		return "Bearer " + new AccessTokenIssuer(jwtEncoder, accessTokenProperties, Clock.systemUTC())
				.issue(actor, AccountRole.USER, 1L).value();
	}

	private ResultActions perform(SafetyWrite write, SafetyRelationship relationship, String bearer) throws Exception {
		HttpMethod method = write == SafetyWrite.RELEASE_BLOCK ? HttpMethod.DELETE : HttpMethod.POST;
		String route = switch (write) {
			case BLOCK, RELEASE_BLOCK -> "/api/v1/users/%d/blocks".formatted(relationship.sender());
			case REPORT_ANSWER -> "/api/v1/answers/%d/reports".formatted(relationship.answer());
			case REPORT_POST, REPORT_POST_AND_BLOCK ->
				"/api/v1/direction-posts/%d/reports".formatted(relationship.post());
			case REPORT_USER -> "/api/v1/users/%d/reports".formatted(relationship.author());
		};
		MockHttpServletRequestBuilder request = request(method, route).with(AppRequestHeaders.ios())
				.header(HttpHeaders.AUTHORIZATION, bearer);
		if (write.isReport()) {
			request.contentType(MediaType.APPLICATION_JSON).content("""
					{"reasonCode":"SPAM_OR_ADVERTISING","blockAuthor":%s}
					""".formatted(write == SafetyWrite.REPORT_POST_AND_BLOCK));
		}
		return mockMvc.perform(request);
	}

	private void assertAccountRejection(ResultActions result) throws Exception {
		result.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("SAF-APP-007"))
				.andExpect(jsonPath("$.message", containsString("계정")))
				.andExpect(jsonPath("$.errorDetail.reason", containsString("계정")));
	}

	private void assertSuccessfulWrite(SafetyWrite write, SafetyRelationship relationship, String bearer)
			throws Exception {
		ResultActions result = perform(write, relationship, bearer);
		if (write.isReport()) {
			result.andExpect(status().isCreated())
					.andExpect(jsonPath("$.data.alreadyReceived").value(false));
			assertReportRows(write, relationship);
			if (write == SafetyWrite.REPORT_POST_AND_BLOCK) {
				assertBlockAndReleasedSlot(relationship);
			}
		} else {
			result.andExpect(status().isOk());
			if (write == SafetyWrite.BLOCK) {
				assertBlockAndReleasedSlot(relationship);
			} else {
				assertThat(jdbc.queryForObject("""
						SELECT released_at FROM user_block WHERE blocker_id = ? AND blocked_id = ?
						""", Timestamp.class, relationship.reporter(), relationship.sender()))
						.isEqualTo(Timestamp.from(NOW));
				assertThat(receiveState(relationship.reporter())).containsEntry("active_unhandled_count", 0);
			}
		}
	}

	private void assertDuplicateReceipt(SafetyRelationship subject, String bearer, long reportId) throws Exception {
		perform(SafetyWrite.REPORT_ANSWER, subject, bearer)
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.alreadyReceived").value(true))
				.andExpect(jsonPath("$.data.reportId").value(reportId));
	}

	private void assertReportRows(SafetyWrite write, SafetyRelationship relationship) {
		long id = reportIdFor(relationship.reporter());
		Map<String, Object> report = jdbc.queryForMap("""
				SELECT case_id, answer_id, direction_post_id, target_user_id FROM report WHERE id = ?
				""", id);
		assertThat(report.get("case_id")).isInstanceOf(Long.class);
		long caseId = (long) report.get("case_id");
		String targetColumn = switch (write) {
			case REPORT_ANSWER -> "answer_id";
			case REPORT_POST, REPORT_POST_AND_BLOCK -> "direction_post_id";
			case REPORT_USER -> "target_user_id";
			default -> throw new IllegalArgumentException("Not a report: " + write);
		};
		long targetId = switch (write) {
			case REPORT_ANSWER -> relationship.answer();
			case REPORT_POST, REPORT_POST_AND_BLOCK -> relationship.post();
			case REPORT_USER -> relationship.author();
			default -> throw new IllegalArgumentException("Not a report: " + write);
		};
		long targetAuthor = targetColumn.equals("direction_post_id") ? relationship.sender() : relationship.author();
		assertThat(report).containsEntry(targetColumn, targetId);
		assertThat(jdbc.queryForMap("SELECT * FROM report_case WHERE id = ?", caseId))
				.containsEntry(targetColumn, targetId).containsEntry("status", "OPEN");
		assertThat(reportContentSnapshotRepository.findByReportId(id)).hasValueSatisfying(snapshot -> {
			assertThat(snapshot.targetId()).isEqualTo(targetId);
			assertThat(snapshot.authorId()).isEqualTo(targetAuthor);
		});
		assertThat(
				jdbc.queryForList("SELECT event_type FROM report_case_event WHERE case_id = ?", String.class, caseId))
				.containsExactly("CASE_OPENED");
	}

	private long reportIdFor(long actor) {
		return jdbc.queryForObject("SELECT id FROM report WHERE reporter_id = ?", Long.class, actor);
	}

	private void assertBlockAndReleasedSlot(SafetyRelationship relationship) {
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM user_block WHERE blocker_id = ? AND blocked_id = ? AND released_at IS NULL
				""", Integer.class, relationship.reporter(), relationship.sender())).isEqualTo(1);
		assertThat(recipientState(relationship.recipient()))
				.containsEntry("status", "BLOCKED")
				.containsEntry("capacity_released_at", Timestamp.from(NOW));
		assertThat(receiveState(relationship.reporter())).containsEntry("active_unhandled_count", 0);
	}

	private Map<String, Object> recipientState(long recipient) {
		return jdbc.queryForMap("SELECT * FROM post_recipient WHERE id = ?", recipient);
	}

	private Map<String, Object> receiveState(long reporter) {
		return jdbc.queryForList("SELECT * FROM recipient_receive_state WHERE user_id = ?", reporter)
				.stream().findFirst().orElseGet(Map::of);
	}

	private SafetyState committedSafetyState(SafetyRelationship relationship) {
		return transactionTemplate.execute(status -> new SafetyState(
				jdbc.queryForList("SELECT * FROM report ORDER BY id"),
				jdbc.queryForList("SELECT * FROM report_case ORDER BY id"),
				jdbc.queryForList(
						"""
								SELECT report_id, to_jsonb(s)::text AS snapshot FROM report_content_snapshot s ORDER BY report_id
								"""),
				jdbc.queryForList("SELECT id, to_jsonb(e)::text AS event FROM report_case_event e ORDER BY id"),
				jdbc.queryForList("SELECT * FROM user_block WHERE blocker_id = ? ORDER BY blocked_id, created_at",
						relationship.reporter()),
				recipientState(relationship.recipient()), receiveState(relationship.reporter())));
	}

	private record SafetyState(
			List<Map<String, Object>> reports, List<Map<String, Object>> cases, List<Map<String, Object>> snapshots,
			List<Map<String, Object>> events, List<Map<String, Object>> blocks, Map<String, Object> recipient,
			Map<String, Object> receiveState) {
	}

	private record SafetyRelationship(long reporter, long author, long sender, long post, long answer, long recipient) {
	}

	private enum SafetyWrite {
		BLOCK, RELEASE_BLOCK, REPORT_ANSWER, REPORT_POST, REPORT_USER, REPORT_POST_AND_BLOCK;

		boolean isReport() {
			return this != BLOCK && this != RELEASE_BLOCK;
		}
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class SafetyClockConfiguration {

		@Bean
		@Primary
		Clock safetyClock() {
			return Clock.fixed(NOW, ZoneOffset.UTC);
		}
	}

	private ReportOutcome submitAnswerReportInTransaction(
			long asReporterId, long asAnswerId, CountDownLatch ready, CountDownLatch start) throws Exception {
		ready.countDown();
		start.await(5, TimeUnit.SECONDS);
		return transactionTemplate.execute(status -> safetyReportService.submitAnswerReport(
				asReporterId, asAnswerId, submission(ReportReason.SPAM_OR_ADVERTISING), false, NOW));
	}

	private ReportSubmission submission(ReportReason reason) {
		return new ReportSubmission(reason, null, null);
	}

	private long insertRecipient(long postIdValue, long recipientId, String status) {
		return jdbc.queryForObject("""
				INSERT INTO post_recipient
					(post_id, recipient_id, status, distance_band, matched_bearing_deg, matched_region_code,
					 matched_at, inbound_bearing_deg, distance_m)
				VALUES (?, ?, ?, 'NEAR', 10, ?, ?, 190, 5000)
				RETURNING id
				""", Long.class, postIdValue, recipientId, status, REGION, Timestamp.from(NOW));
	}

	private long account(String nickname) {
		return jdbc.queryForObject("""
				INSERT INTO user_account (role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', ?, 'ko-KR', 'Asia/Seoul', ?)
				RETURNING id
				""", Long.class, REGION, nickname);
	}

	private long question() {
		return jdbc.queryForObject("""
				INSERT INTO approved_question
					(source_type, status, question_text, answer_format, active_from, approved_at, approved_by)
				VALUES ('OPERATOR', 'ACTIVE', 'GH154 질문', 'TEXT', ?, ?, ?)
				RETURNING id
				""", Long.class, Timestamp.from(NOW.minusSeconds(10)), Timestamp.from(NOW), authorId);
	}

	private long post(long sender, String key) {
		return jdbc.queryForObject("""
				INSERT INTO direction_post
					(sender_id, approved_question_id, status, idempotency_key, body_text,
					 coarse_region_code, moderation_status, submitted_at, published_at, expires_at)
				VALUES (?, ?, 'ACTIVE', ?, '질문글 본문', ?, 'PASSED', ?, ?, ?)
				RETURNING id
				""", Long.class, sender, questionId, key, REGION, Timestamp.from(NOW), Timestamp.from(NOW),
				Timestamp.from(NOW.plus(1, ChronoUnit.HOURS)));
	}
}
