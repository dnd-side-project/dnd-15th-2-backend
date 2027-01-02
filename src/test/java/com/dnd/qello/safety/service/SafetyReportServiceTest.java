/**
 * Created at: 2027-01-02T05:56:36Z
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-006
 */
package com.dnd.qello.safety.service;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.account.service.AccountEligibilityGate;
import com.dnd.qello.safety.domain.CriticalReportQuotaPolicy;
import com.dnd.qello.safety.domain.EvidenceRetentionPolicy;
import com.dnd.qello.safety.domain.Report;
import com.dnd.qello.safety.domain.ReportCase;
import com.dnd.qello.safety.domain.ReportCaseSeverity;
import com.dnd.qello.safety.domain.ReportRateLimitPolicy;
import com.dnd.qello.safety.domain.ReportReason;
import com.dnd.qello.safety.domain.ReportSubmission;
import com.dnd.qello.safety.domain.ReportTargetSnapshot;
import com.dnd.qello.safety.domain.ReportTargetType;
import com.dnd.qello.safety.domain.SlaPolicy;
import com.dnd.qello.safety.error.SafetyException;
import com.dnd.qello.safety.repository.ReportCaseEventRepository;
import com.dnd.qello.safety.repository.ReportCaseRepository;
import com.dnd.qello.safety.repository.ReportContentSnapshotRepository;
import com.dnd.qello.safety.repository.ReportTargetRepository;
import com.dnd.qello.safety.repository.SafetyRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SafetyReportServiceTest {

	private static final long REPORTER_ID = 61L;
	private static final long AUTHOR_ID = 62L;
	private static final long ANSWER_ID = 63L;
	private static final long POST_ID = 64L;
	private static final long CASE_ID = 65L;
	private static final long REPORT_ID = 66L;
	private static final Instant NOW = Instant.parse("2027-01-02T05:00:00Z");
	private static final ReportSubmission SUBMISSION = new ReportSubmission(ReportReason.SPAM_OR_ADVERTISING, null,
			null);

	private final AccountRepository accountRepository = mock(AccountRepository.class);
	private final SafetyRepository safetyRepository = mock(SafetyRepository.class);
	private final ReportCaseRepository caseRepository = mock(ReportCaseRepository.class);
	private final ReportContentSnapshotRepository snapshotRepository = mock(ReportContentSnapshotRepository.class);
	private final ReportCaseEventRepository eventRepository = mock(ReportCaseEventRepository.class);
	private final ReportTargetRepository targetRepository = mock(ReportTargetRepository.class);
	private final SafetyService safetyService = mock(SafetyService.class);
	private final ReportCaseAutoSuppressionEvaluator autoSuppression = mock(ReportCaseAutoSuppressionEvaluator.class);
	private final SafetyReportService service = new SafetyReportService(
			safetyRepository, caseRepository, snapshotRepository, eventRepository, targetRepository, safetyService,
			new ReportRateLimitPolicy(10, Duration.ofHours(1)), new SlaPolicy(Duration.ofDays(1), Duration.ofHours(1)),
			autoSuppression, new CriticalReportQuotaPolicy(2), new EvidenceRetentionPolicy(Duration.ofDays(30)),
			new AccountEligibilityGate(accountRepository));

	@ParameterizedTest(name = "{0}: {1}")
	@MethodSource("rejectedSubmissions")
	@DisplayName("부적격 신고자는 유효한 대상과 동시 차단 요청에도 신고자 잠금 전에 거절한다")
	void rejectsBeforeReportIntake(ReportTargetType type, String scenario, Optional<Account> reporter,
		HttpStatus status, String code) {
		when(accountRepository.findById(REPORTER_ID)).thenReturn(reporter);
		givenViewableTargetAndEmptyReportHistory(type);

		assertThatThrownBy(() -> submit(type))
			.isInstanceOfSatisfying(SafetyException.class, exception -> {
				assertThat(exception.getErrorCode().httpStatus()).isEqualTo(status);
				assertThat(exception.getErrorCode().code()).isEqualTo(code);
			});
		verifyNoInteractions(safetyRepository, caseRepository, snapshotRepository, eventRepository,
			targetRepository, safetyService, autoSuppression);
	}

	@ParameterizedTest
	@EnumSource(ReportTargetType.class)
	@DisplayName("정상 신고자는 각 대상으로 신고를 접수하고 작성자를 함께 차단할 수 있다")
	void activeReporterCanSubmitAndBlockAuthor(ReportTargetType type) {
		when(accountRepository.findById(REPORTER_ID))
			.thenReturn(Optional.of(account(AccountRole.USER, AccountStatus.ACTIVE)));
		givenViewableTargetAndEmptyReportHistory(type);

		ReportOutcome outcome = submit(type);

		assertThat(outcome.alreadyReceived()).isFalse();
		assertThat(outcome.report().caseId()).isEqualTo(CASE_ID);
		verify(safetyRepository).acquireReporterSubmissionLock(REPORTER_ID);
		verify(safetyRepository).countReportsByReporterSince(REPORTER_ID, NOW.minus(Duration.ofHours(1)));
		verify(caseRepository).tryOpen(any(ReportCase.class));
		verify(safetyRepository).saveReport(any(Report.class));
		verify(snapshotRepository).save(any());
		verify(eventRepository).save(any());
		verify(safetyService).block(REPORTER_ID, AUTHOR_ID, NOW);
		verify(autoSuppression).evaluate(CASE_ID, type == ReportTargetType.ANSWER ? ANSWER_ID : null,
			ReportCaseSeverity.NORMAL, NOW);
	}

	private ReportOutcome submit(ReportTargetType type) {
		return switch (type) {
			case ANSWER -> service.submitAnswerReport(REPORTER_ID, ANSWER_ID, SUBMISSION, true, NOW);
			case DIRECTION_POST -> service.submitPostReport(REPORTER_ID, POST_ID, SUBMISSION, true, NOW);
			case USER -> service.submitUserReport(REPORTER_ID, AUTHOR_ID, SUBMISSION, true, NOW);
		};
	}

	private void givenViewableTargetAndEmptyReportHistory(ReportTargetType type) {
		ReportTargetSnapshot target = new ReportTargetSnapshot(AUTHOR_ID, "reportable content", List.of(), 0, NOW);
		switch (type) {
			case ANSWER -> when(targetRepository.findViewableAnswer(ANSWER_ID, REPORTER_ID, NOW))
					.thenReturn(Optional.of(target));
			case DIRECTION_POST -> when(targetRepository.findViewablePost(POST_ID, REPORTER_ID, NOW))
					.thenReturn(Optional.of(target));
			case USER -> when(targetRepository.findViewableUser(AUTHOR_ID, REPORTER_ID))
					.thenReturn(Optional.of(target));
		}
		when(caseRepository.tryOpen(any(ReportCase.class))).thenAnswer(invocation -> {
			ReportCase draft = invocation.getArgument(0);
			return Optional.of(ReportCase.restore(CASE_ID, draft.targetUserId(), draft.directionPostId(),
					draft.answerId(), draft.status(), draft.severity(), draft.queue(), null, draft.createdAt(),
					null, draft.slaDueAt(), null));
		});
		when(safetyRepository.saveReport(any(Report.class))).thenAnswer(invocation -> {
			Report draft = invocation.getArgument(0);
			return new Report(REPORT_ID, draft.reporterId(), draft.targetUserId(), draft.directionPostId(),
					draft.answerId(), draft.reasonCode(), draft.detail(), draft.status(), draft.createdAt(),
					null, draft.caseId(), draft.subReasonCode());
		});
	}

	private static Stream<Arguments> rejectedSubmissions() {
		return Stream.of(ReportTargetType.values()).flatMap(type -> Stream.of(
				Arguments.of(type, "WITHDRAWAL_PENDING USER",
						Optional.of(account(AccountRole.USER, AccountStatus.WITHDRAWAL_PENDING)),
						HttpStatus.FORBIDDEN, "SAF-APP-007"),
				Arguments.of(type, "BLOCKED USER", Optional.of(account(AccountRole.USER, AccountStatus.BLOCKED)),
						HttpStatus.FORBIDDEN, "SAF-APP-007"),
				Arguments.of(type, "ACTIVE OPERATOR", Optional.of(account(AccountRole.OPERATOR, AccountStatus.ACTIVE)),
						HttpStatus.FORBIDDEN, "SAF-APP-007"),
				Arguments.of(type, "missing account", Optional.empty(), HttpStatus.NOT_FOUND, "SAF-APP-006")));
	}

	private static Account account(AccountRole role, AccountStatus status) {
		return Account.restore(REPORTER_ID, role, status, role == AccountRole.OPERATOR ? null : "KR",
				"KR-11", "ko-KR", "Asia/Seoul", "report-fixture", null,
				status == AccountStatus.WITHDRAWAL_PENDING ? NOW.minusSeconds(60) : null);
	}
}
