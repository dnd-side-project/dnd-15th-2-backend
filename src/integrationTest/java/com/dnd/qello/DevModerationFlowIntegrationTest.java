/**
 * Created at: 2026-12-24T04:44:32Z
 * Source scenario: TEST-PLAN-GH-439-DEV-MODERATION-INT-001 through INT-004, INT-006 through INT-008
 */
package com.dnd.qello;

import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.ScheduledFuture;
import java.util.function.Consumer;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.annotation.DirtiesContext.HierarchyMode;
import org.springframework.test.context.TestContextManager;

import com.dnd.qello.direction.matching.DirectionMatchingWorker;
import com.dnd.qello.direction.sweep.RecipientExpirationSweepWorker;
import com.dnd.qello.direction.sweep.SkipConfirmationSweepWorker;
import com.dnd.qello.filtering.moderation.AnswerModerationDeadlineWorker;
import com.dnd.qello.filtering.moderation.AnswerModerationExecutionWorker;
import com.dnd.qello.filtering.moderation.AnswerModerationVerdictWorker;
import com.dnd.qello.notification.domain.ExponentialJitterBackoffStrategy;
import com.dnd.qello.notification.domain.OutboxRetryPolicy;
import com.dnd.qello.notification.fanout.NotificationFanOutWorker;
import com.dnd.qello.notification.fanout.RecipientNotificationFanOutWorker;
import com.dnd.qello.scheduling.adapter.AnswerModerationDeadlineScheduledAdapter;
import com.dnd.qello.scheduling.adapter.AnswerModerationExecutionScheduledAdapter;
import com.dnd.qello.scheduling.adapter.AnswerModerationVerdictScheduledAdapter;
import com.dnd.qello.scheduling.config.WorkerSchedulingProperties;
import com.fasterxml.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@Import(DevModerationFlowIntegrationTest.ManualBatches.class)
@ExtendWith(DevModerationFlowIntegrationTest.ResetFixture.class)
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DevModerationFlowIntegrationTest extends DevModerationIntegrationSupport {

	private static final Instant START = Instant.parse("2026-12-24T04:00:00Z");
	private static final String MODEL = "dev-rule-model-v1";
	private static final String MATCH = "RECIPIENT_MATCH_REQUESTED";
	private static final String EXECUTE = "MODERATION_EXECUTION_REQUESTED";
	private static final String VERDICT = "MODERATION_VERDICT_READY";

	@Autowired
	private DirectionFlow127MutableClock time;
	@Autowired
	private WorkerSchedulingProperties schedule;
	@Autowired
	private DirectionMatchingWorker matching;
	@Autowired
	private AnswerModerationExecutionWorker execution;
	@Autowired
	private AnswerModerationDeadlineWorker deadline;
	@Autowired
	private AnswerModerationVerdictWorker verdict;
	@Autowired
	private RecipientNotificationFanOutWorker recipientFanOut;
	@Autowired
	private NotificationFanOutWorker notificationFanOut;
	@Autowired
	private RecipientExpirationSweepWorker expiration;
	@Autowired
	private SkipConfirmationSweepWorker skip;

	@BeforeEach
	void resetClock() {
		time.setInstant(START);
	}

	@Test
	@DisplayName("GH-439 INT-001: 실제 판정을 거친 질문·답변·공감이 대상별 알림을 한 번씩 남긴다")
	void allowsQuestionAnswerAndReaction() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long question = send(users, "차단 시험은 연속한 문구가 아니다");
		long job = assertPendingQuestion(question);
		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.RETRYABLE);
		assertUndelivered(users, question);

		executeAndConsume(job, release, "ALLOW");
		assertQuestion(question, "MATCHING", "PASSED");
		moveToDue(question, MATCH);
		long recipient = deliver(users, question);
		assertThat(slots(users)).isEqualTo(1);

		long answer = answer(users, recipient, "허용할 답변");
		long answerJob = job("ANSWER", answer);
		assertThat(answerStatus(answer)).isEqualTo("SUBMITTED");
		assertThat(eventCount(answerJob, EXECUTE)).isEqualTo(1);
		assertThat(answers(users, question)).isEmpty();
		assertThat(slots(users)).isEqualTo(1);
		assertThat(notifications(users.sender(), "ANSWER_RECEIVED")).isZero();

		executeAndConsume(answerJob, release, "ALLOW");
		assertThat(answerStatus(answer)).isEqualTo("PUBLISHED");
		assertThat(recipientStatus(recipient)).isEqualTo("ANSWERED");
		assertThat(answers(users, question)).hasSize(1);
		assertThat(slots(users)).isZero();
		assertThat(eventCount(answer, "ANSWER_PUBLISHED")).isEqualTo(1);
		reactTwice(users, answer);
		fanOut();
		fanOut();
		assertThat(notifications(users.sender(), "ANSWER_RECEIVED")).isEqualTo(1);
		assertThat(notifications(users.recipient(), "ANSWER_REACTED")).isEqualTo(1);
		assertThat(eventCount(answer, "ANSWER_REACTED")).isEqualTo(1);
	}

	@Test
	@DisplayName("GH-439 INT-002/006: 차단 문구는 사진이 있어도 없더라도 수신함과 슬롯을 만들지 않는다")
	void rejectsQuestionsWithOrWithoutPhoto() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long photo = media(users.sender(), "READY");
		assertRejectedQuestion(users, release, send(users, "앞차단시험뒤"));
		long withPhoto = data(send(users, "photo-blocked", "차단\u200B시험", List.of(photo))
				.andExpect(status().isAccepted()).andReturn()).path("postId").longValue();
		assertRejectedQuestion(users, release, withPhoto);
	}

	private void assertRejectedQuestion(DirectionUsers users, long release, long question) throws Exception {
		long job = assertPendingQuestion(question);
		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.RETRYABLE);
		assertUndelivered(users, question);
		executeAndConsume(job, release, "BLOCK");
		assertQuestion(question, "MATCHING", "REJECTED");
		moveToDue(question, MATCH);
		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.PROCESSED);
		assertThat(match().claimed()).isZero();
		fanOut();
		fanOut();
		assertUndelivered(users, question);
	}

	@Test
	@DisplayName("GH-439 INT-002: 차단된 답변은 목록·알림·슬롯을 바꾸지 않고 새 키로 다시 제출할 수 있다")
	void rejectedAnswerNeverPublishes() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long question = send(users, "허용 질문");
		executeAndConsume(job("DIRECTION_POST", question), release, "ALLOW");
		long recipient = deliver(users, question);
		long blocked = answer(users, recipient, "차단시험 답변");
		assertThat(answers(users, question)).isEmpty();

		executeAndConsume(job("ANSWER", blocked), release, "BLOCK");
		fanOut();
		fanOut();
		assertThat(answerStatus(blocked)).isEqualTo("REJECTED");
		assertThat(recipientStatus(recipient)).isEqualTo("AVAILABLE");
		assertThat(slots(users)).isEqualTo(1);
		assertThat(answers(users, question)).isEmpty();
		assertThat(eventCount(blocked, "ANSWER_PUBLISHED")).isZero();
		assertThat(notifications(users.sender(), "ANSWER_RECEIVED")).isZero();

		long replacement = answer(users, recipient, "다시 제출하는 일반 답변");
		assertThat(replacement).isNotEqualTo(blocked);
		assertThat(answerStatus(replacement)).isEqualTo("SUBMITTED");
	}

	@Test
	@DisplayName("GH-439 INT-003: 무승격 제출은 503이며 질문과 audience·job·outbox를 저장하지 않는다")
	void noReleaseRejectsSubmissionAtomically() throws Exception {
		var users = seedDirection();
		send(users, "without-release", "일반 질문", List.of(media(users.sender(), "READY")))
				.andExpect(status().isServiceUnavailable())
				.andExpect(jsonPath("$.errorDetail.code").value("FLT-DOM-006"));
		assertThat(count("SELECT count(*) FROM direction_post")).isZero();
		assertThat(count("SELECT count(*) FROM post_audience")).isZero();
		assertThat(count("SELECT count(*) FROM filter_job")).isZero();
		assertThat(count("SELECT count(*) FROM outbox_event")).isZero();
		assertThat(count("SELECT count(*) FROM media_attachment")).isZero();
	}

	@Test
	@DisplayName("GH-439 INT-004: 인증·CSRF·순서를 강제하고 조회 후 다음 단계부터 재개하며 이전 승격을 복원한다")
	void resumesOperatorPromotionAndRestoresPreviousRelease() throws Exception {
		var operator = loginOperator();
		long first = createCandidate(operator, MODEL);
		mvc.perform(post(RELEASES + "/{id}/promote", first).contentType(MediaType.APPLICATION_JSON).content(REASON))
				.andExpect(status().isForbidden());
		mvc.perform(post(RELEASES + "/{id}/offline-evaluation", first).cookie(operator.session())
				.contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isForbidden());
		mvc.perform(post(RELEASES + "/{id}/offline-evaluation", first).cookie(operator.csrfCookies())
				.header(operator.header(), operator.token()).with(user("fixture-viewer").roles("VIEWER"))
				.contentType(MediaType.APPLICATION_JSON).content(REASON)).andExpect(status().isForbidden());
		mvc.perform(operator.write(post(RELEASES + "/{id}/promote", first), REASON))
				.andExpect(status().isConflict());
		assertReleaseState(operator, first, "CANDIDATE");
		transition(operator, first, "offline-evaluation");
		assertReleaseState(operator, first, "OFFLINE_EVALUATED");
		transition(operator, first, "shadow");
		transition(operator, first, "canary");
		transition(operator, first, "promote");
		long second = createCandidate(operator, "different-model");
		promoteCandidate(operator, second);
		assertReleaseState(operator, first, "ROLLED_BACK");
		transition(operator, first, "rollback");
		assertReleaseState(operator, first, "PROMOTED");
		assertReleaseState(operator, second, "ROLLED_BACK");
		assertThat(count("SELECT count(*) FROM filter_release WHERE status = 'PROMOTED'")).isEqualTo(1);
	}

	@Test
	@DisplayName("GH-439 INT-004: 판정 OFF 기동이 접수된 원본을 보존하고 다시 ON으로 기동하면 한 번만 반영한다")
	void queuedJobSurvivesADevModerationRestart() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long question = send(users, "재기동 동안 보존할 질문");
		long job = assertPendingQuestion(question);
		withRestartedContext(ModerationOff.class, context -> {
			assertThat(context.getBeansOfType(AnswerModerationExecutionWorker.class)).isEmpty();
			assertThat(context.getBeansOfType(AnswerModerationExecutionScheduledAdapter.class)).isEmpty();
			assertThat(context.getBeansOfType(AnswerModerationDeadlineScheduledAdapter.class)).isEmpty();
			assertThat(context.getBeansOfType(AnswerModerationVerdictScheduledAdapter.class)).isEmpty();
			assertThat(eventStatus(job, EXECUTE)).isEqualTo("PENDING");
			assertThat(count("SELECT count(*) FROM filter_job WHERE id = ? AND filter_release_id = ?", job, release))
					.isEqualTo(1);
			assertThat(count("SELECT count(*) FROM filter_decision WHERE filter_job_id = ?", job)).isZero();
		});
		withRestartedContext(ModerationOn.class, context -> {
			var worker = context.getBean(AnswerModerationExecutionWorker.class);
			var command = new AnswerModerationExecutionWorker.BatchCommand(3, "gh439-restart",
					clock.instant(), clock.instant().plusSeconds(60));
			assertThat(worker.processBatch(command).outcomes())
					.containsExactly(AnswerModerationExecutionWorker.Outcome.RESOLVED);
			assertThat(worker.processBatch(command).claimed()).isZero();
		});

		assertThat(consumeVerdict().outcomes()).containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
		deliver(users, question);
		assertThat(eventCount(job, VERDICT)).isEqualTo(1);
		assertThat(count("SELECT count(*) FROM filter_decision WHERE filter_job_id = ?", job)).isEqualTo(1);
	}

	private static void withRestartedContext(Class<?> configuration, Consumer<ApplicationContext> scenario) {
		var context = new TestContextManager(configuration).getTestContext();
		try {
			scenario.accept(context.getApplicationContext());
		} finally {
			context.markApplicationContextDirty(HierarchyMode.CURRENT_LEVEL);
		}
	}

	@Test
	@DisplayName("GH-439 INT-006: 사진 단독은 질문에만 허용하고 타인 또는 미준비 첨부는 원자적으로 거절한다")
	void imageOnlyQuestionSkipsTextModerationWithoutSkippingOwnershipChecks() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long own = media(users.sender(), "READY");
		send(users, "other-media", "일반 질문", List.of(media(users.recipient(), "READY")))
				.andExpect(status().isNotFound()).andExpect(jsonPath("$.errorDetail.code").value("ANS-DOM-007"));
		send(users, "unready-media", "일반 질문", List.of(media(users.sender(), "UPLOADING")))
				.andExpect(status().isConflict()).andExpect(jsonPath("$.errorDetail.code").value("ANS-DOM-006"));
		assertThat(count("SELECT count(*) FROM direction_post")).isZero();
		assertThat(count("SELECT count(*) FROM media_attachment")).isZero();
		assertThat(count("SELECT count(*) FROM filter_job")).isZero();
		long photoOnly = data(send(users, "photo-only", null, List.of(own))
				.andExpect(status().isAccepted()).andReturn()).path("postId").longValue();
		assertQuestion(photoOnly, "MATCHING", "PASSED");
		assertThat(count("SELECT count(*) FROM filter_job")).isZero();
		long recipient = deliver(users, photoOnly);
		assertAnswerWithPhoto(users, recipient, release);

		long nextPhoto = media(users.sender(), "READY");
		long textAndPhoto = data(send(users, "text-with-photo", "허용할 본문", List.of(nextPhoto))
				.andExpect(status().isAccepted()).andReturn()).path("postId").longValue();
		executeAndConsume(assertPendingQuestion(textAndPhoto), release, "ALLOW");
		assertQuestion(textAndPhoto, "MATCHING", "PASSED");
	}

	private void assertAnswerWithPhoto(DirectionUsers users, long recipient, long release) throws Exception {
		long photo = media(users.recipient(), "READY");
		submitAnswer(users, recipient, null, List.of(photo)).andExpect(status().isBadRequest());
		assertThat(count("SELECT count(*) FROM answer WHERE post_recipient_id = ?", recipient)).isZero();
		long answer = data(submitAnswer(users, recipient, "허용할 답변 본문", List.of(photo))
				.andExpect(status().isAccepted()).andReturn()).path("answerId").longValue();
		executeAndConsume(job("ANSWER", answer), release, "ALLOW");
		assertThat(answerStatus(answer)).isEqualTo("PUBLISHED");
		assertThat(count("SELECT count(*) FROM media_attachment WHERE answer_id = ?", answer)).isEqualTo(1);
	}

	@Test
	@DisplayName("GH-439 INT-007: 매칭을 다섯 번 넘게 claim한 후 ALLOW가 오면 정확히 한 번 전달한다")
	void lateAllowStillDelivers() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long question = send(users, "늦게 허용할 질문");
		claimPendingSixTimes(question);
		assertUndelivered(users, question);

		executeAndConsume(job("DIRECTION_POST", question), release, "ALLOW");
		deliver(users, question);
		assertThat(match().claimed()).isZero();
		fanOut();
		assertThat(notifications(users.recipient(), "DIRECTION_POST_RECEIVED")).isEqualTo(1);
	}

	@Test
	@DisplayName("GH-439 INT-007: 여러 매칭 claim 뒤 늦은 BLOCK은 이벤트만 종결하고 미전달 상태를 유지한다")
	void lateBlockNeverDelivers() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long question = send(users, "차단시험");
		claimPendingSixTimes(question);

		executeAndConsume(job("DIRECTION_POST", question), release, "BLOCK");
		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.PROCESSED);
		assertThat(match().claimed()).isZero();
		fanOut();
		assertThat(eventStatus(question, MATCH)).isEqualTo("PROCESSED");
		assertUndelivered(users, question);
	}

	@Test
	@DisplayName("GH-439 INT-003/007: 짝이 틀린 release는 자동 결정 없이 소진되고 운영자 ALLOW만 전달한다")
	void wrongReleaseExhaustsThenManualAllowDelivers() throws Exception {
		promote("other-snapshot");
		var users = seedDirection();
		long question = send(users, "수동 검토할 질문");
		long job = job("DIRECTION_POST", question);
		claimPendingSixTimes(question);
		for (int attempt = 1; attempt <= 5; attempt++) {
			moveToDue(job, EXECUTE);
			assertThat(execute().outcomes()).containsExactly(attempt < 5
					? AnswerModerationExecutionWorker.Outcome.RETRY_SCHEDULED
					: AnswerModerationExecutionWorker.Outcome.RETRY_EXHAUSTED);
			assertThat(count("SELECT logical_attempt_count FROM filter_job WHERE id = ?", job)).isEqualTo(attempt);
		}
		assertThat(count("SELECT count(*) FROM filter_decision WHERE filter_job_id = ?", job)).isZero();
		assertThat(jdbc.queryForObject("SELECT status FROM filter_job WHERE id = ?", String.class, job))
				.isEqualTo("MANUAL_REVIEW_REQUIRED");
		assertThat(eventCount(job, VERDICT)).isZero();
		assertUndelivered(users, question);
		assertThat(execute().claimed()).isZero();
		long caseId = jdbc.queryForObject(
				"SELECT id FROM manual_review_case WHERE target_type = 'DIRECTION_POST' AND target_id = ?", Long.class,
				question);
		mvc.perform(loginOperator().write(post("/admin/filtering/manual-review-cases/{id}/decide", caseId),
				"""
						{"verdict":"ALLOW","reason":{"reasonCode":"TEST","reasonText":"합성 질문 검토 완료"}}
						""")).andExpect(status().isOk());
		consumeVerdict();
		deliver(users, question);
		assertThat(consumeVerdict().claimed()).isZero();
	}

	@Test
	@DisplayName("GH-439 INT-003/007: deadline은 공개하지 않고 REVIEW_HELD만 만들며 늦은 ALLOW가 전달한다")
	void deadlineHoldsUntilAllowArrives() throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long question = send(users, "기한 신호 후 허용할 질문");
		long job = job("DIRECTION_POST", question);
		claimPendingSixTimes(question);
		time.setInstant(jdbc.queryForObject("SELECT deadline_at FROM filter_job WHERE id = ?", Timestamp.class, job)
				.toInstant().plusSeconds(1));

		assertQuestion(question, "MATCHING", "PENDING");
		assertThat(deadline.processBatch(10, clock.instant()).outcomes())
				.containsExactly(AnswerModerationDeadlineWorker.Outcome.SIGNALED);
		consumeVerdict();
		assertQuestion(question, "MATCHING", "REVIEW_HELD");
		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.RETRYABLE);
		assertUndelivered(users, question);

		executeAndConsume(job, release, "ALLOW");
		moveToDue(question, MATCH);
		deliver(users, question);
		assertThat(eventCount(job, "MODERATION_DEADLINE_ELAPSED")).isEqualTo(1);
	}

	@Test
	@DisplayName("GH-439 INT-007: 질문 TTL 만료 뒤에는 판정 대기여도 매칭 이벤트를 끝내고 전달하지 않는다")
	void pendingPostExpiresInsteadOfRetryingForever() throws Exception {
		promote(MODEL);
		var users = seedDirection();
		long question = send(users, "판정 전에 만료될 질문");
		claimPendingSixTimes(question);
		time.setInstant(expiresAt(question));

		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.PROCESSED);
		assertThat(eventStatus(question, MATCH)).isEqualTo("PROCESSED");
		assertQuestion(question, "EXPIRED", "PENDING");
		fanOut();
		assertUndelivered(users, question);
	}

	@Test
	@DisplayName("GH-439 INT-008: 한 건 만료로 슬롯을 한 번만 돌려주면 여섯 번째 질문이 전달된다")
	void expirationFreesOneSlotForSixthPost() throws Exception {
		assertSweepFreesOneSlot(false);
	}

	@Test
	@DisplayName("GH-439 INT-008: 넘김 유예 종료로 슬롯을 한 번만 돌려주면 여섯 번째 질문이 전달된다")
	void skipConfirmationFreesOneSlotForSixthPost() throws Exception {
		assertSweepFreesOneSlot(true);
	}

	private void assertSweepFreesOneSlot(boolean skipped) throws Exception {
		long release = promote(MODEL);
		var users = seedDirection();
		long first = send(users, "첫 번째 질문");
		executeAndConsume(job("DIRECTION_POST", first), release, "ALLOW");
		long firstRecipient = deliver(users, first);
		time.setInstant(START.plusSeconds(30));
		for (int index = 2; index <= 5; index++) {
			long post = send(users, "수신 한도 채우기 " + index);
			executeAndConsume(job("DIRECTION_POST", post), release, "ALLOW");
			deliver(users, post);
		}
		assertThat(slots(users)).isEqualTo(5);
		if (skipped) {
			api(put("/api/v1/direction/inbox/{id}/skip", firstRecipient), users.recipient())
					.andExpect(status().isOk());
			time.setInstant(clock.instant().plusSeconds(6));
		} else {
			time.setInstant(expiresAt(first).plusSeconds(1));
		}
		assertThat(runSweep(skipped)).isEqualTo(1);
		assertThat(slots(users)).isEqualTo(4);
		assertThat(runSweep(skipped)).isZero();
		assertThat(slots(users)).isEqualTo(4);

		refreshPresence(users);
		long sixth = send(users, "여섯 번째 질문");
		executeAndConsume(job("DIRECTION_POST", sixth), release, "ALLOW");
		deliver(users, sixth);
		assertThat(slots(users)).isEqualTo(5);
	}

	private int runSweep(boolean skipped) {
		return skipped
				? skip.processBatch(new SkipConfirmationSweepWorker.BatchCommand(20, clock.instant())).released()
				: expiration.processBatch(new RecipientExpirationSweepWorker.BatchCommand(20, clock.instant()))
						.released();
	}

	private void assertReleaseState(OperatorSession operator, long releaseId, String state) throws Exception {
		mvc.perform(get(RELEASES + "/{id}", releaseId).cookie(operator.session())).andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value(state));
	}

	private long assertPendingQuestion(long post) {
		assertQuestion(post, "MATCHING", "PENDING");
		long job = job("DIRECTION_POST", post);
		assertThat(jdbc.queryForObject("SELECT status FROM filter_job WHERE id = ?", String.class, job))
				.isEqualTo("AUTOMATED");
		assertThat(count("SELECT count(*) FROM post_audience WHERE post_id = ?", post)).isEqualTo(1);
		assertThat(eventCount(post, MATCH)).isEqualTo(1);
		assertThat(eventCount(job, EXECUTE)).isEqualTo(1);
		return job;
	}

	private void executeAndConsume(long job, long release, String decision) {
		assertThat(execute().outcomes()).containsExactly(AnswerModerationExecutionWorker.Outcome.RESOLVED);
		assertThat(jdbc.queryForObject("SELECT status FROM filter_job WHERE id = ?", String.class, job))
				.isEqualTo("RESOLVED");
		assertThat(count("""
				SELECT count(*) FROM filter_decision
				WHERE filter_job_id = ? AND requested_release_id = ? AND actual_model = ? AND verdict = ?
				""", job, release, MODEL, decision)).isEqualTo(1);
		assertThat(eventCount(job, VERDICT)).isEqualTo(1);
		assertThat(eventStatus(job, VERDICT)).isEqualTo("PENDING");
		assertThat(consumeVerdict().outcomes()).containsExactly(AnswerModerationVerdictWorker.Outcome.RESOLVED);
	}

	private AnswerModerationExecutionWorker.BatchResult execute() {
		return execution.processBatch(new AnswerModerationExecutionWorker.BatchCommand(
				3, "gh439-execution", clock.instant(), clock.instant().plusSeconds(60)));
	}

	private AnswerModerationVerdictWorker.BatchResult consumeVerdict() {
		return verdict.processBatch(new AnswerModerationVerdictWorker.BatchCommand(
				3, "gh439-verdict", clock.instant(), clock.instant().plusSeconds(60)));
	}

	private DirectionMatchingWorker.BatchResult match() {
		var configured = schedule.directionMatching().retry();
		var retry = new OutboxRetryPolicy(configured.maxAttempts(), new ExponentialJitterBackoffStrategy(
				configured.baseDelay(), configured.maxDelay(), () -> 0.5));
		return matching.processBatch(new DirectionMatchingWorker.BatchCommand(
				20, "gh439-matching", clock.instant(), clock.instant().plusSeconds(60), retry));
	}

	private void claimPendingSixTimes(long question) {
		for (int claim = 1; claim <= 6; claim++) {
			assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.RETRYABLE);
			assertThat(count("SELECT attempt_count FROM outbox_event WHERE aggregate_id = ? AND event_type = ?",
					question, MATCH)).isEqualTo(claim);
			assertThat(eventStatus(question, MATCH)).isNotEqualTo("DEAD");
			moveToDue(question, MATCH);
		}
	}

	private long deliver(DirectionUsers users, long question) throws Exception {
		refreshPresence(users);
		assertThat(match().outcomes()).containsExactly(DirectionMatchingWorker.Outcome.PROCESSED);
		assertQuestion(question, "ACTIVE", "PASSED");
		long recipient = jdbc.queryForObject(
				"SELECT id FROM post_recipient WHERE post_id = ? AND recipient_id = ?", Long.class, question,
				users.recipient());
		assertThat(eventCount(recipient, "RECIPIENTS_CONFIRMED")).isEqualTo(1);
		fanOut();
		assertThat(count("""
				SELECT count(*) FROM notification WHERE direction_post_id = ? AND recipient_id = ?
				  AND notification_type = 'DIRECTION_POST_RECEIVED'
				""", question, users.recipient())).isEqualTo(1);
		assertThat(inbox(users.recipient())).filteredOn(card -> card.path("postId").asLong() == question).hasSize(1);
		return recipient;
	}

	private void assertUndelivered(DirectionUsers users, long question) throws Exception {
		assertThat(count("SELECT count(*) FROM post_recipient WHERE post_id = ?", question)).isZero();
		assertThat(count("SELECT count(*) FROM outbox_event WHERE event_type = 'RECIPIENTS_CONFIRMED'")).isZero();
		assertThat(slots(users)).isZero();
		assertThat(notifications(users.recipient(), "DIRECTION_POST_RECEIVED")).isZero();
		assertThat(inbox(users.recipient())).isEmpty();
	}

	private void reactTwice(DirectionUsers users, long answer) throws Exception {
		for (int repetition = 0; repetition < 2; repetition++) {
			api(put("/api/v1/direction/answers/{id}/reaction", answer), users.sender())
					.andExpect(status().isOk()).andExpect(jsonPath("$.data.reactionCount").value(1));
		}
		assertThat(count("SELECT count(*) FROM answer_reaction WHERE answer_id = ?", answer)).isEqualTo(1);
	}

	private void fanOut() {
		Instant at = clock.instant();
		var retry = new OutboxRetryPolicy(5, attempt -> Duration.ofSeconds(1));
		recipientFanOut.processBatch(new RecipientNotificationFanOutWorker.BatchCommand(
				20, "gh439-recipient-fan-out", at, at.plusSeconds(60), retry));
		notificationFanOut.processBatch(new NotificationFanOutWorker.BatchCommand(
				20, "gh439-notification-fan-out", at, at.plusSeconds(60), retry));
	}

	private long media(long user, String status) {
		return jdbc.queryForObject("""
				INSERT INTO media_asset (owner_id, status, storage_key, mime_type, byte_size, checksum)
				VALUES (?, ?, ?, 'image/png', 128, 'fixture') RETURNING id
				""", Long.class, user, status, "gh439/fixture-" + System.nanoTime());
	}

	private JsonNode answers(DirectionUsers users, long question) throws Exception {
		return response(get("/api/v1/direction/posts/{id}/answers", question), users.sender(), status().isOk())
				.path("answers");
	}

	private String answerStatus(long id) {
		return jdbc.queryForObject("SELECT status FROM answer WHERE id = ?", String.class, id);
	}

	private String recipientStatus(long id) {
		return jdbc.queryForObject("SELECT status FROM post_recipient WHERE id = ?", String.class, id);
	}

	private long job(String type, long target) {
		return jdbc.queryForObject("SELECT id FROM filter_job WHERE target_type = ? AND target_id = ?", Long.class,
				type, target);
	}

	private long eventCount(long aggregate, String type) {
		return count("SELECT count(*) FROM outbox_event WHERE aggregate_id = ? AND event_type = ?", aggregate, type);
	}

	private String eventStatus(long aggregate, String type) {
		return jdbc.queryForObject("SELECT status FROM outbox_event WHERE aggregate_id = ? AND event_type = ?",
				String.class, aggregate, type);
	}

	private void moveToDue(long aggregate, String type) {
		Instant due = jdbc.queryForObject(
				"SELECT next_attempt_at FROM outbox_event WHERE aggregate_id = ? AND event_type = ?",
				Timestamp.class, aggregate, type).toInstant();
		if (due.isAfter(clock.instant())) {
			time.setInstant(due);
		}
	}

	private Instant expiresAt(long post) {
		return jdbc.queryForObject("SELECT expires_at FROM direction_post WHERE id = ?", Timestamp.class, post)
				.toInstant();
	}

	private void assertQuestion(long post, String status, String moderation) {
		assertThat(jdbc.queryForObject("SELECT status FROM direction_post WHERE id = ?", String.class, post))
				.isEqualTo(status);
		assertThat(jdbc.queryForObject("SELECT moderation_status FROM direction_post WHERE id = ?", String.class, post))
				.isEqualTo(moderation);
	}

	private int notifications(long user, String type) {
		return count("SELECT count(*) FROM notification WHERE recipient_id = ? AND notification_type = ?", user, type);
	}

	private int slots(DirectionUsers users) {
		return jdbc.queryForObject("""
				SELECT coalesce((SELECT active_unhandled_count FROM recipient_receive_state WHERE user_id = ?), 0)
				""", Integer.class, users.recipient());
	}

	private int count(String sql, Object... args) {
		return jdbc.queryForObject(sql, Integer.class, args);
	}

	static class ResetFixture implements BeforeEachCallback {
		@Override
		public void beforeEach(ExtensionContext context) throws Exception {
			new SharedDatabaseResetExtension().beforeAll(context);
		}
	}

	@SpringBootTest(properties = "qello.filtering.dev-rule.enabled=false")
	@Import(ManualBatches.class)
	static class ModerationOff extends DevModerationIntegrationSupport {
	}

	@SpringBootTest(properties = "qello.filtering.dev-rule.enabled=true")
	@Import(ManualBatches.class)
	static class ModerationOn extends DevModerationIntegrationSupport {
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class ManualBatches {
		@Bean
		@Primary
		DirectionFlow127MutableClock devModerationClock() {
			return new DirectionFlow127MutableClock(START, ZoneOffset.UTC);
		}

		// 실제 dev 설정을 바인딩하되, 수동 배치 시험 중 예약과 같은 outbox를 claim하지 않는다.
		@Bean
		static BeanPostProcessor suppressAutomaticBatches() {
			return new BeanPostProcessor() {
				@Override
				public Object postProcessAfterInitialization(Object bean, String name) {
					if (bean instanceof ThreadPoolTaskScheduler scheduler && "workerTaskScheduler".equals(name)) {
						var idle = spy(scheduler);
						doAnswer(invocation -> mock(ScheduledFuture.class)).when(idle)
								.scheduleWithFixedDelay(any(Runnable.class), any(Duration.class));
						doAnswer(invocation -> mock(ScheduledFuture.class)).when(idle)
								.scheduleWithFixedDelay(any(Runnable.class), any(Instant.class), any(Duration.class));
						return idle;
					}
					return bean;
				}
			};
		}
	}
}
