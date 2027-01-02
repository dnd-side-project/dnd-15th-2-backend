/*
 * Created at: 2026-08-03T17:45:39+09:00
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-007 (V40 catalog and V39 upgrade)
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-013 (latest migration version, added 2027-01-02T21:41:51+09:00)
 * Source scenario: TEST-PLAN-GH-36-FLYWAY-BASELINE-INT-001 through INT-004,
 * TEST-PLAN-GH-78-SCHEMA-REVISION-V7-INT-001,
 * TEST-PLAN-GH-88-COUNTRY-ONBOARDING-INT-003,
 * TEST-PLAN-GH-88-COUNTRY-ONBOARDING-INT-004,
 * TEST-PLAN-GH-115-DIRECTION-MATCHING-CONTRACT-INT-001,
 * TEST-PLAN-GH-294-COUNTRY-SEED-INT-006,
 * TEST-PLAN-GH-137-DIRECTION-POST-MODERATION (V32 latest version, added 2026-10-07T22:38:41+09:00),
 * TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-INT-001 (V33 latest version and catalog, added 2026-10-09T18:47:28+09:00),
 * TEST-PLAN-GH-375-OPERATOR-ACCESS-LOG-INT-001 (V34 latest version and catalog, added 2026-11-22T22:02:56+09:00),
 * TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-INT-001 (V35 latest version, column and backfill, added 2026-11-24T23:50:07+09:00)
 * Source scenario: TEST-PLAN-GH-388-COORDINATE-ENCRYPTION-INT-001 (V37 catalog, added 2026-11-24T17:42:01.738Z)
 * Extended at: 2026-12-23T14:07:54Z
 * Source scenario: TEST-PLAN-GH-435-LOCATION-USAGE-RECORD-INT-009
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-INT-001 (V39 latest version and catalog, added 2026-12-04T03:10:25+09:00)
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-009 (V38 latest version and purge indexes, added 2026-12-03T18:14:02Z)
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-007 (added 2026-12-08T21:53:21+09:00)
 */
package com.dnd.qello;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.IntStream;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.flywaydb.core.api.output.MigrateResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles({"test", "flyway-migration"})
class FlywayMigrationIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Set<String> EXPECTED_TABLES = Set.of(
			"region_code",
			"user_account",
			"user_private_attribute",
			"active_user_presence",
			"recipient_receive_state",
			"question_proposal",
			"question_proposal_review",
			"approved_question",
			"question_assignment_cycle",
			"question_assignment",
			"direction_scheme",
			"direction_segment",
			"media_asset",
			"direction_post",
			"post_audience",
			"post_recipient",
			"answer",
			"post_reaction",
			"answer_reaction",
			"media_attachment",
			"user_block",
			"report",
			"moderation_review",
			"push_device",
			"notification_user_setting",
			"notification_preference",
			"outbox_event",
			"notification",
			"notification_delivery",
			"operator_credential",
			"spring_session",
			"spring_session_attributes",
			"device_credential",
			"operator_action_audit",
			"operator_access_log",
			"push_dispatch_group",
			"push_dispatch_group_member",
			"push_daily_budget",
			"app_version_policy",
			"location_usage_record",
			"notice");

	private static final Set<String> EXPECTED_INDEXES = Set.of(
			"uq_media_attachment_post_order",
			"uq_media_attachment_answer_order",
			"region_code_parent_idx",
			"active_user_presence_expiry_idx",
			"active_user_presence_purge_idx",
			"approved_question_active_idx",
			"uq_direction_scheme_active",
			"user_account_region_idx",
			"active_user_presence_region_idx",
			"question_proposal_proposer_idx",
			"question_proposal_review_reviewer_idx",
			"approved_question_approver_idx",
			"media_asset_owner_idx",
			"direction_post_question_idx",
			"direction_post_region_idx",
			"post_audience_segment_idx",
			"post_audience_origin_purge_idx",
			"post_recipient_region_idx",
			"answer_region_idx",
			"report_target_user_idx",
			"report_direction_post_idx",
			"report_answer_idx",
			"report_queue_idx",
			"moderation_review_report_idx",
			"moderation_review_reviewer_idx",
			"push_device_user_idx",
			"notification_preference_user_idx",
			"notification_outbox_idx",
			"notification_post_idx",
			"notification_answer_idx",
			"notification_delivery_device_idx",
			"question_proposal_review_queue_idx",
			"question_proposal_review_history_idx",
			"question_assignment_history_idx",
			"direction_post_sender_idx",
			"direction_post_expiry_idx",
			"post_recipient_inbox_idx",
			"post_recipient_capacity_idx",
			"recipient_receive_selection_idx",
			"answer_recipient_idx",
			"user_block_reverse_idx",
			"uq_open_report_user",
			"uq_open_report_post",
			"uq_open_report_answer",
			"uq_active_push_token",
			"outbox_event_dispatch_idx",
			"uq_outbox_event_direction_matching_round",
			"outbox_event_claim_idx",
			"notification_inbox_idx",
			"notification_delivery_dispatch_idx",
			"uq_answer_one_per_recipient",
			"post_reaction_reactor_idx",
			"answer_reaction_reactor_idx",
			"uq_user_account_id_role",
			"uq_operator_credential_login_id",
			"spring_session_ix1",
			"spring_session_ix2",
			"spring_session_ix3",
			"uq_device_credential_secret",
			"uq_active_device_installation",
			"device_credential_user_idx",
			"uq_region_code_code_level",
			"user_account_country_idx",
			"operator_action_audit_target_idx",
			"operator_action_audit_operator_idx",
			"uq_user_account_nickname_ci",
			"idx_report_reporter_answer_suppression",
			"uq_push_dispatch_group_collecting",
			"push_dispatch_group_due_idx",
			"push_dispatch_group_recommendation_history_idx",
			"uq_push_dispatch_group_member_notification",
			"user_account_withdrawal_due_idx",
			"operator_access_log_occurred_at_idx",
			"location_usage_record_used_at_id_idx",
			"notice_popup_start_idx",
			"notice_popup_end_idx");

	private static final Set<String> EXPECTED_FUNCTIONS = Set.of(
			"enforce_question_text_immutability",
			"enforce_direction_post_question_active",
			"enforce_post_recipient_not_sender",
			"enforce_post_recipient_capacity_release",
			"assert_post_has_content",
			"assert_answer_has_content",
			"enforce_post_has_content",
			"enforce_answer_has_content",
			"enforce_media_attachment_preserves_content",
			"enforce_media_status_preserves_content",
			"enforce_answer_reaction_reactor_can_view");

	private static final Set<String> EXPECTED_TRIGGERS = Set.of(
			"tr_approved_question_text_immutable",
			"tr_question_proposal_text_immutable_after_submit",
			"ct_direction_post_question_active",
			"ct_post_recipient_not_sender",
			"ct_post_recipient_capacity_release",
			"ct_direction_post_has_content",
			"ct_answer_has_content",
			"ct_media_attachment_preserves_content",
			"ct_media_status_preserves_content",
			"ct_answer_reaction_reactor_can_view");

	private static final int LATEST_MIGRATION_VERSION = 44;

	@Autowired
	private Flyway flyway;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@Test
	@DisplayName("빈 PostGIS 데이터베이스의 startup에서 V1부터 최신 버전까지 migration을 적용한다")
	void appliesAllMigrationsOnApplicationStartup() {
		// 버전마다 성공 이력이 정확히 한 행이어야 한다. 새 migration을 추가하면
		// LATEST_MIGRATION_VERSION만 올린다.
		List<String> successfulVersions = jdbcTemplate.queryForList("""
				SELECT version
				FROM flyway_schema_history
				WHERE success AND version IS NOT NULL
				""", String.class);
		String postgisVersion = jdbcTemplate.queryForObject(
				"SELECT PostGIS_Version()", String.class);

		assertThat(successfulVersions).containsExactlyInAnyOrderElementsOf(IntStream
				.rangeClosed(1, LATEST_MIGRATION_VERSION)
				.mapToObj(String::valueOf)
				.toList());
		assertThat(flyway.info().applied()).hasSize(LATEST_MIGRATION_VERSION);
		assertThat(postgisVersion).isNotBlank();
	}

	@Test
	@DisplayName("같은 데이터베이스에 Flyway를 다시 실행해도 추가 migration을 적용하지 않는다")
	void secondMigrateIsIdempotent() {
		MigrateResult secondResult = flyway.migrate();
		Integer successfulV1 = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM flyway_schema_history
				WHERE version = '1' AND success
				""", Integer.class);

		assertThat(secondResult.migrationsExecuted).isZero();
		assertThat(successfulV1).isEqualTo(1);
	}

	@Test
	@DisplayName("적용된 schema의 catalog와 고정 방향 seed가 승인 manifest와 일치한다")
	void catalogMatchesApprovedManifest() {
		assertCatalogObjectNames();

		assertConstraintCounts();
		assertOtherCatalogCounts();
		assertDirectionSeedAndReactionKey();
	}

	private void assertConstraintCounts() {
		List<ConstraintDescriptor> constraints = jdbcTemplate.query("""
				SELECT c.relname, pc.contype::text
				FROM pg_constraint pc
				JOIN pg_class c ON c.oid = pc.conrelid
				JOIN pg_namespace n ON n.oid = c.relnamespace
				WHERE n.nspname = 'public'
				""", (resultSet, rowNumber) -> new ConstraintDescriptor(
				resultSet.getString(1), resultSet.getString(2)));

		// countConstraints는 EXPECTED_TABLES에 속한 테이블만 센다. notification_event
		// (V17, #111)는 manual_review_case·filter_job 등 V10~V16의 filtering
		// 테이블과 마찬가지로 EXPECTED_TABLES에 없어(이 매니페스트는 V1~V9 catalog
		// 전용) 그 제약은 총계에 반영되지 않는다. V19(#153)이 report.case_id·
		// notification.report_id FK 2개를 추가했다(report_case/
		// report_content_snapshot/report_case_event 자체의 FK도 EXPECTED_TABLES
		// 밖이라 잡히지 않는다). V18(#112)의 appeal_case·outbox_event ALTER도
		// EXPECTED_TABLES 밖이라 총계에 반영되지 않는다.
		// V22(#166)이 user_account.fk_user_account_profile_image를 추가해 54에서 55가 됐다.
		// user_account는 V1 catalog에 속하므로 이 FK는 총계에 반영된다.
		// V26(#178)이 fk_notification_user_setting_user 1개를 추가해 55에서 56이 됐다.
		// V28(#180)이 group, member, budget의 FK 4개를 추가해 60이 됐다.
		assertThat(countConstraints(constraints, "f")).isEqualTo(60);
		// V28(#180)이 aggregation key UNIQUE 제약 1개를 추가해 22가 됐다.
		assertThat(countConstraints(constraints, "u")).isEqualTo(22);
		// V7(#81, device_credential)이 4개, V8(#78)이 ck_post_recipient_inbound_bearing,
		// ck_post_recipient_distance_m, ck_post_recipient_answers_read_at,
		// ck_answer_distance_m, ck_answer_edit_count, ck_answer_edit_count_edited_at
		// 6개를 추가해 101에서 111이 됐고, V9(#88)이 국가 CHECK 2개를 추가했다.
		// V19(#153)이 report.ck_report_sub_reason 1개를 추가해 116에서 117이 됐다
		// (ck_report_reason·ck_notification_target은 같은 이름으로 교체돼 순증가는 없다).
		// V20(#113)이 operator_action_audit의 CHECK 7개(operator_user_id, target_key,
		// reason_code, reason_text, policy_version, action_type, target_type)를 추가해
		// 117에서 124가 됐다.
		// V26(#178)이 notification_user_setting의 CHECK 2개를 추가하고
		// notification_preference의 ck_notification_preference_quiet_hours 1개를 제거해
		// 124에서 125가 됐다.
		// V28(#180)이 group CHECK 7개와 budget count CHECK 1개를 추가해 133이 됐다.
		// V33(#337)이 ck_user_account_withdrawal_requested_at 1개를 추가해 134가 됐다
		// (ck_user_account_status는 같은 이름으로 교체돼 순증가는 없다).
		// V34(#375)가 operator_access_log의 CHECK 8개를 추가해 142가 됐다.
		// event_type, operator, operator_required, client_address, http_method,
		// request_path, http_status, result_code.
		// V37(#388)이 ck_post_audience_origin 1개를 제거해 141이 됐다.
		// V39(#377)이 ck_operator_credential_otp_last_used_step 1개를 추가해 142가 됐다
		// (ck_operator_access_log_event_type은 같은 이름으로 교체돼 순증가는 없다).
		// V41이 이 카탈로그 집계에 앱 버전 정책과 공지 제약을 5개 더한다.
		// V42가 위치정보 원장 CHECK 5개를 더한다.
		assertThat(countConstraints(constraints, "c")).isEqualTo(152);
	}

	private void assertOtherCatalogCounts() {
		// V20(#113)이 operator_action_audit의 조회 인덱스 2개를 추가해 62에서 64가 됐다.
		// V21(#168)이 uq_user_account_nickname_ci 1개를 추가해 64에서 65가 됐다.
		// CREATE UNIQUE INDEX로 만든 부분 인덱스라 pg_constraint에는 잡히지 않는다 —
		// countConstraints(constraints, "u")는 그대로다.
		// V23(#155)이 report(reporter_id, answer_id) 부분 인덱스 1개를 추가해 65에서 66이 됐다.
		// V28(#180)이 group/member 조회·멱등성 인덱스 4개를 추가해 70이 됐다.
		// V33(#337)이 탈퇴 유예 만료 조회용 부분 인덱스 user_account_withdrawal_due_idx 1개를 추가해 71이
		// 됐다.
		// V34(#375)가 접근 기록 기간 조회·파기용 operator_access_log_occurred_at_idx 1개를 추가해 72가
		// 됐다.
		// V38(#395)이 좌표 파기 조회용 active_user_presence_purge_idx,
		// post_audience_origin_purge_idx 2개를 추가해
		// 73이 됐다.
		// V42가 위치정보 원장 파기용 인덱스 하나를 더한다.
		assertThat(EXPECTED_INDEXES).hasSize(76);
		assertThat(EXPECTED_FUNCTIONS).hasSize(11);
		assertThat(EXPECTED_TRIGGERS).hasSize(10);
	}

	private void assertDirectionSeedAndReactionKey() {
		List<String> answerReactionPkColumns = jdbcTemplate.queryForList("""
				SELECT a.attname
				FROM pg_constraint pc
				JOIN pg_class c ON c.oid = pc.conrelid
				JOIN unnest(pc.conkey) WITH ORDINALITY AS key_column(attnum, position) ON true
				JOIN pg_attribute a ON a.attrelid = c.oid AND a.attnum = key_column.attnum
				WHERE c.relname = 'answer_reaction' AND pc.contype = 'p'
				ORDER BY key_column.position
				""", String.class);

		assertThat(answerReactionPkColumns).containsExactly("answer_id", "reactor_id");

		Integer activeScheme = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM direction_scheme
				WHERE code = 'OCTANT' AND version = 1 AND status = 'ACTIVE'
				""", Integer.class);
		Integer segmentCount = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM direction_segment segment
				JOIN direction_scheme scheme ON scheme.id = segment.scheme_id
				WHERE scheme.code = 'OCTANT' AND scheme.version = 1
				""", Integer.class);

		assertThat(activeScheme).isEqualTo(1);
		assertThat(segmentCount).isEqualTo(8);
	}

	@Test
	@DisplayName("V12는 fingerprint·매칭 round·lease fencing 컬럼과 실제 제약을 생성한다")
	void v12AddsDirectionMatchingAndLeaseCatalog() {
		assertThat(columnExists("direction_post", "request_fingerprint")).isTrue();
		assertThat(columnExists("outbox_event", "match_round")).isTrue();
		assertThat(columnExists("outbox_event", "lease_owner")).isTrue();
		assertThat(columnExists("outbox_event", "lease_expires_at")).isTrue();
		assertThat(columnExists("outbox_event", "lease_generation")).isTrue();

		Set<String> constraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid IN ('direction_post'::regclass, 'outbox_event'::regclass)
				""", String.class));
		assertThat(constraintNames).contains(
				"ck_outbox_event_match_round",
				"ck_outbox_event_lease_generation",
				"ck_outbox_event_lease_state");

		String matchingIndex = jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'uq_outbox_event_direction_matching_round'",
				String.class);
		String claimIndex = jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'outbox_event_claim_idx'",
				String.class);
		assertThat(matchingIndex).contains("aggregate_id", "match_round", "event_type", "DIRECTION_POST",
				"RECIPIENT_MATCH_REQUESTED");
		assertThat(claimIndex).contains("lease_expires_at", "PROCESSING");
	}

	@Test
	@DisplayName("V13은 filter_job.deadline_at·deadline scan 인덱스와 outbox_event의 확장된 CHECK 제약을 생성한다")
	void v13AddsAnswerModerationDeadlineAndOutboxContractCatalog() {
		assertThat(columnExists("filter_job", "deadline_at")).isTrue();
		Integer nullableDeadlineAt = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'filter_job' AND column_name = 'deadline_at'
				  AND is_nullable = 'NO'
				""", Integer.class);
		assertThat(nullableDeadlineAt).isEqualTo(1);

		String deadlineScanIndex = jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'filter_job_deadline_scan_idx'", String.class);
		assertThat(deadlineScanIndex).contains("deadline_at", "RESOLVED");

		String aggregateTypeConstraint = jdbcTemplate.queryForObject("""
				SELECT pg_get_constraintdef(oid)
				FROM pg_constraint
				WHERE conname = 'ck_outbox_event_aggregate_type' AND conrelid = 'outbox_event'::regclass
				""", String.class);
		String eventTypeConstraint = jdbcTemplate.queryForObject("""
				SELECT pg_get_constraintdef(oid)
				FROM pg_constraint
				WHERE conname = 'ck_outbox_event_event_type' AND conrelid = 'outbox_event'::regclass
				""", String.class);
		assertThat(aggregateTypeConstraint).contains("FILTER_JOB");
		assertThat(eventTypeConstraint).contains(
				"MODERATION_EXECUTION_REQUESTED", "MODERATION_VERDICT_READY", "MODERATION_DEADLINE_ELAPSED");
	}

	@Test
	@DisplayName("V14는 filter_job.logical_attempt_count와 filter_release_retry_gate 테이블·제약을 생성한다")
	void v14AddsAnswerModerationRetryBudgetAndReleaseGateCatalog() {
		assertThat(columnExists("filter_job", "logical_attempt_count")).isTrue();
		Integer nullableLogicalAttemptCount = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'filter_job' AND column_name = 'logical_attempt_count'
				  AND is_nullable = 'NO'
				""", Integer.class);
		assertThat(nullableLogicalAttemptCount).isEqualTo(1);

		Integer retryGateTableExists = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.tables
				WHERE table_schema = 'public' AND table_name = 'filter_release_retry_gate'
				""", Integer.class);
		assertThat(retryGateTableExists).isEqualTo(1);

		Set<String> retryGateConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'filter_release_retry_gate'::regclass
				""", String.class));
		assertThat(retryGateConstraintNames).contains(
				"fk_filter_release_retry_gate_release",
				"ck_filter_release_retry_gate_state",
				"ck_filter_release_retry_gate_limit",
				"ck_filter_release_retry_gate_limit_positive",
				"ck_filter_release_retry_gate_counts");
	}

	@Test
	@DisplayName("V15는 snapshot_health·probe_result·emergency_migration_history 테이블과 제약을 생성한다")
	void v15AddsSnapshotHealthAndEmergencyMigrationCatalog() {
		Set<String> newTableNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT table_name
				FROM information_schema.tables
				WHERE table_schema = 'public'
				  AND table_name IN
				      ('snapshot_health', 'snapshot_health_probe_result', 'snapshot_emergency_migration_history')
				""", String.class));
		assertThat(newTableNames).containsExactlyInAnyOrder(
				"snapshot_health", "snapshot_health_probe_result", "snapshot_emergency_migration_history");

		Set<String> snapshotHealthConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'snapshot_health'::regclass
				""", String.class));
		assertThat(snapshotHealthConstraintNames).contains(
				"ck_snapshot_health_status", "ck_snapshot_health_target_only_failure_count",
				"ck_snapshot_health_confirmed");

		Set<String> probeResultConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'snapshot_health_probe_result'::regclass
				""", String.class));
		assertThat(probeResultConstraintNames).contains(
				"fk_snapshot_health_probe_result_snapshot", "ck_snapshot_health_probe_result_type",
				"ck_snapshot_health_probe_result_classification");

		Set<String> migrationHistoryConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'snapshot_emergency_migration_history'::regclass
				""", String.class));
		assertThat(migrationHistoryConstraintNames).contains(
				"fk_snapshot_emergency_migration_history_snapshot",
				"fk_snapshot_emergency_migration_history_source_release",
				"fk_snapshot_emergency_migration_history_target_release",
				"ck_snapshot_emergency_migration_history_job_count",
				"ck_snapshot_emergency_migration_history_different_release");
	}

	@Test
	@DisplayName("V16은 manual_review_case 확장 컬럼과 manual_review_priority_evaluation 테이블·제약을 생성한다")
	void v16AddsManualReviewPriorityAndAuthorityCatalog() {
		assertThat(columnExists("manual_review_case", "filter_job_id")).isTrue();
		assertThat(columnExists("manual_review_case", "band")).isTrue();
		assertThat(columnExists("manual_review_case", "status")).isTrue();

		Set<String> manualReviewCaseConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'manual_review_case'::regclass
				""", String.class));
		assertThat(manualReviewCaseConstraintNames).contains(
				"fk_manual_review_case_job", "ck_manual_review_case_status", "ck_manual_review_case_band",
				"ck_manual_review_case_report_signal_count", "ck_manual_review_case_resolved_verdict",
				"ck_manual_review_case_resolved_fields");

		Integer evaluationTableExists = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.tables
				WHERE table_schema = 'public' AND table_name = 'manual_review_priority_evaluation'
				""", Integer.class);
		assertThat(evaluationTableExists).isEqualTo(1);

		Set<String> evaluationConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'manual_review_priority_evaluation'::regclass
				""", String.class));
		assertThat(evaluationConstraintNames).contains(
				"fk_manual_review_priority_evaluation_case", "ck_manual_review_priority_evaluation_band");
	}

	@Test
	@DisplayName("V17은 notification_event 테이블과 제약을 생성한다")
	void v17AddsNotificationEventForSlackManualReview() {
		Integer notificationEventTableExists = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.tables
				WHERE table_schema = 'public' AND table_name = 'notification_event'
				""", Integer.class);
		assertThat(notificationEventTableExists).isEqualTo(1);

		assertThat(columnExists("notification_event", "case_id")).isTrue();
		assertThat(columnExists("notification_event", "admin_link_path")).isTrue();

		Set<String> notificationEventConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'notification_event'::regclass
				""", String.class));
		assertThat(notificationEventConstraintNames).contains(
				"uq_notification_event_case_id", "fk_notification_event_case", "ck_notification_event_status",
				"ck_notification_event_attempt_count", "ck_notification_event_processed_at",
				"ck_notification_event_lease_generation", "ck_notification_event_lease_state");

		String indexDefinition = jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'notification_event_claim_idx'", String.class);
		assertThat(indexDefinition).contains("status", "next_attempt_at", "lease_expires_at");
	}

	@Test
	@DisplayName("V19는 report_case·report_content_snapshot·report_case_event 테이블과 제약을 생성한다")
	void v19AddsReportCaseAndEvidenceSnapshotCatalog() {
		Set<String> newTableNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT table_name
				FROM information_schema.tables
				WHERE table_schema = 'public'
				  AND table_name IN ('report_case', 'report_content_snapshot', 'report_case_event')
				""", String.class));
		assertThat(newTableNames).containsExactlyInAnyOrder(
				"report_case", "report_content_snapshot", "report_case_event");

		Set<String> reportCaseConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'report_case'::regclass
				""", String.class));
		assertThat(reportCaseConstraintNames).contains(
				"ck_report_case_exactly_one_target", "ck_report_case_status", "ck_report_case_severity",
				"ck_report_case_queue", "ck_report_case_decision", "ck_report_case_resolution");

		Set<String> snapshotConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'report_content_snapshot'::regclass
				""", String.class));
		assertThat(snapshotConstraintNames).contains(
				"fk_report_content_snapshot_report", "ck_report_content_snapshot_target_type",
				"ck_report_content_snapshot_target_id", "ck_report_content_snapshot_author_id",
				"ck_report_content_snapshot_edit_count");

		Set<String> caseEventConstraintNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'report_case_event'::regclass
				""", String.class));
		assertThat(caseEventConstraintNames).contains("fk_report_case_event_case", "ck_report_case_event_type");

		assertThat(columnExists("report", "case_id")).isTrue();
		assertThat(columnExists("report", "sub_reason_code")).isTrue();
		assertThat(columnExists("notification", "report_id")).isTrue();

		Set<String> reportIndexNames = new HashSet<>(jdbcTemplate.queryForList("""
				SELECT indexname FROM pg_indexes WHERE tablename IN ('report', 'report_case')
				""", String.class));
		assertThat(reportIndexNames).contains(
				"uq_open_case_user", "uq_open_case_post", "uq_open_case_answer",
				"uq_open_report_user", "uq_open_report_post", "uq_open_report_answer");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-INT-001: V33은 계정 상태에 WITHDRAWAL_PENDING을 더하고 요청 시각 컬럼·CHECK와 유예 계정 전용 부분 인덱스를 만든다")
	void v33AddsAccountWithdrawalCatalog() {
		String statusConstraint = jdbcTemplate.queryForObject("""
				SELECT pg_get_constraintdef(oid)
				FROM pg_constraint
				WHERE conname = 'ck_user_account_status' AND conrelid = 'user_account'::regclass
				""", String.class);
		String withdrawalConstraint = jdbcTemplate.queryForObject("""
				SELECT pg_get_constraintdef(oid)
				FROM pg_constraint
				WHERE conname = 'ck_user_account_withdrawal_requested_at' AND conrelid = 'user_account'::regclass
				""", String.class);
		var column = jdbcTemplate.queryForMap(
				"""
						SELECT data_type, is_nullable
						FROM information_schema.columns
						WHERE table_schema = 'public' AND table_name = 'user_account' AND column_name = 'withdrawal_requested_at'
						""");
		String dueIndex = jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'user_account_withdrawal_due_idx'", String.class);

		assertThat(statusConstraint).contains("ACTIVE", "WITHDRAWAL_PENDING", "BLOCKED", "DELETED");
		assertThat(withdrawalConstraint).contains("WITHDRAWAL_PENDING", "withdrawal_requested_at IS NOT NULL");
		assertThat(column).containsEntry("data_type", "timestamp with time zone").containsEntry("is_nullable", "YES");
		assertThat(dueIndex).contains("(withdrawal_requested_at, id)", "WHERE", "WITHDRAWAL_PENDING");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-375-OPERATOR-ACCESS-LOG-INT-001: V34는 FK 없는 append-only 접근 기록 테이블과 CHECK·발생 시각 인덱스를 만든다")
	void v34AddsOperatorAccessLogCatalog() {
		List<String> columns = jdbcTemplate.queryForList("""
				SELECT column_name
				FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'operator_access_log'
				ORDER BY ordinal_position
				""", String.class);
		List<String> checkNames = jdbcTemplate.queryForList("""
				SELECT conname
				FROM pg_constraint
				WHERE conrelid = 'operator_access_log'::regclass AND contype = 'c'
				""", String.class);
		Integer foreignKeys = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM pg_constraint
				WHERE conrelid = 'operator_access_log'::regclass AND contype = 'f'
				""", Integer.class);
		String occurredAtIndex = jdbcTemplate.queryForObject(
				"SELECT indexdef FROM pg_indexes WHERE indexname = 'operator_access_log_occurred_at_idx'",
				String.class);

		assertThat(columns).containsExactly("id", "event_type", "operator_user_id", "client_address",
				"http_method", "request_path", "http_status", "result_code", "occurred_at");
		assertThat(checkNames).containsExactlyInAnyOrder(
				"ck_operator_access_log_event_type",
				"ck_operator_access_log_operator",
				"ck_operator_access_log_operator_required",
				"ck_operator_access_log_client_address",
				"ck_operator_access_log_http_method",
				"ck_operator_access_log_request_path",
				"ck_operator_access_log_http_status",
				"ck_operator_access_log_result_code");
		// 계정이 삭제·탈퇴해도 기록이 남아야 하므로 user_account FK를 두지 않는다.
		assertThat(foreignKeys).isZero();
		assertThat(occurredAtIndex).contains("(occurred_at)");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-375-OPERATOR-ACCESS-LOG-INT-001: V34의 CHECK가 정의되지 않은 이벤트, 운영자 없는 성공, 범위 밖 상태를 거절한다")
	void v34RejectsInvalidAccessLogRows() {
		assertThat(jdbcTemplate.update(accessLogInsert(), "LOGIN_FAILED", null, 401)).isEqualTo(1);

		assertThatThrownBy(() -> jdbcTemplate.update(accessLogInsert(), "NOT_A_REAL_EVENT", 1L, 200))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(accessLogInsert(), "LOGIN_SUCCEEDED", null, 200))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(accessLogInsert(), "API_CALL", 1L, 600))
				.isInstanceOf(DataIntegrityViolationException.class);
		jdbcTemplate.update("DELETE FROM operator_access_log");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-INT-001: V35는 operator_credential에 기본값 TRUE인 NOT NULL 변경 필요 컬럼만 더한다")
	void v35AddsPasswordChangeRequiredColumn() {
		var column = jdbcTemplate.queryForMap("""
				SELECT data_type, is_nullable, column_default
				FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'operator_credential'
				  AND column_name = 'password_change_required'
				""");

		assertThat(column)
				.containsEntry("data_type", "boolean")
				.containsEntry("is_nullable", "NO")
				.containsEntry("column_default", "true");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-INT-001: V35는 V34까지 있던 자격증명 행을 변경 필요(TRUE)로 채운다")
	void v35BackfillsExistingCredentialsAsChangeRequired() {
		String schema = "operator_password_v35";
		try {
			migrationFlyway(schema, "34").migrate();
			jdbcTemplate.update("""
					INSERT INTO %s.region_code (code, parent_code, display_name, level)
					VALUES ('V35-REGION', 'KR', 'Migration Region', 'REGION')
					""".formatted(schema));
			Long operatorId = jdbcTemplate.queryForObject("""
					INSERT INTO %s.user_account (role, status, coarse_region_code, locale, timezone, nickname)
					VALUES ('OPERATOR', 'ACTIVE', 'V35-REGION', 'ko-KR', 'Asia/Seoul', 'v35-operator')
					RETURNING id
					""".formatted(schema), Long.class);
			jdbcTemplate.update("""
					INSERT INTO %s.operator_credential (user_id, login_id, password_hash)
					VALUES (?, 'v35-operator', '$2a$10$not-a-real-hash')
					""".formatted(schema), operatorId);

			MigrateResult result = migrationFlyway(schema).migrate();
			Boolean changeRequired = jdbcTemplate.queryForObject(
					"SELECT password_change_required FROM %s.operator_credential WHERE user_id = ?".formatted(schema),
					Boolean.class, operatorId);

			assertThat(result.migrationsExecuted).isEqualTo(LATEST_MIGRATION_VERSION - 34);
			assertThat(changeRequired).isTrue();
		} finally {
			jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
		}
	}

	@Test
	@DisplayName("TEST-PLAN-GH-377-OPERATOR-OTP-INT-001: V39는 operator_credential에 nullable OTP 컬럼 두 개와 음수 step CHECK를 더한다")
	void v38AddsOperatorOtpColumns() {
		List<String> columns = jdbcTemplate.query("""
				SELECT column_name, data_type, is_nullable, column_default
				FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'operator_credential'
				  AND column_name IN ('otp_secret_ciphertext', 'otp_last_used_step')
				ORDER BY ordinal_position
				""", (resultSet, rowNumber) -> resultSet.getString(1) + " " + resultSet.getString(2) + " "
				+ resultSet.getString(3) + " " + resultSet.getString(4));
		String stepCheck = jdbcTemplate.queryForObject("""
				SELECT pg_get_constraintdef(oid)
				FROM pg_constraint
				WHERE conname = 'ck_operator_credential_otp_last_used_step'
				""", String.class);

		assertThat(columns).containsExactly("otp_secret_ciphertext bytea YES null",
				"otp_last_used_step bigint YES null");
		assertThat(stepCheck).contains("otp_last_used_step IS NULL", "otp_last_used_step >= 0");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-377-OPERATOR-OTP-INT-001: V39의 이벤트 CHECK는 OTP 판정을 받고 미정의 값과 운영자 없는 OTP_FAILED를 거절한다")
	void v38AcceptsOtpAccessEvents() {
		assertThat(jdbcTemplate.update(accessLogInsert(), "OTP_SUCCEEDED", 1L, 200)).isEqualTo(1);
		assertThat(jdbcTemplate.update(accessLogInsert(), "OTP_FAILED", 1L, 400)).isEqualTo(1);

		assertThatThrownBy(() -> jdbcTemplate.update(accessLogInsert(), "OTP_SKIPPED", 1L, 200))
				.isInstanceOf(DataIntegrityViolationException.class);
		assertThatThrownBy(() -> jdbcTemplate.update(accessLogInsert(), "OTP_FAILED", null, 400))
				.isInstanceOf(DataIntegrityViolationException.class);
		jdbcTemplate.update("DELETE FROM operator_access_log");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-377-OPERATOR-OTP-INT-001: V39는 V38까지 있던 자격증명의 OTP 컬럼을 NULL로 두고 음수 step을 거절한다")
	void v38LeavesExistingCredentialsUnenrolled() {
		String schema = "operator_otp_v38";
		try {
			migrationFlyway(schema, "38").migrate();
			jdbcTemplate.update("""
					INSERT INTO %s.region_code (code, parent_code, display_name, level)
					VALUES ('V38-REGION', 'KR', 'Migration Region', 'REGION')
					""".formatted(schema));
			Long operatorId = jdbcTemplate.queryForObject("""
					INSERT INTO %s.user_account (role, status, coarse_region_code, locale, timezone, nickname)
					VALUES ('OPERATOR', 'ACTIVE', 'V38-REGION', 'ko-KR', 'Asia/Seoul', 'v38-operator')
					RETURNING id
					""".formatted(schema), Long.class);
			jdbcTemplate.update("""
					INSERT INTO %s.operator_credential (user_id, login_id, password_hash)
					VALUES (?, 'v38-operator', '$2a$10$not-a-real-hash')
					""".formatted(schema), operatorId);

			MigrateResult result = migrationFlyway(schema).migrate();
			var otp = jdbcTemplate.queryForMap(
					"SELECT otp_secret_ciphertext, otp_last_used_step FROM %s.operator_credential WHERE user_id = ?"
							.formatted(schema),
					operatorId);

			assertThat(result.migrationsExecuted).isEqualTo(LATEST_MIGRATION_VERSION - 38);
			assertThat(otp).containsEntry("otp_secret_ciphertext", null).containsEntry("otp_last_used_step", null);
			assertThatThrownBy(() -> jdbcTemplate.update(
					"UPDATE %s.operator_credential SET otp_last_used_step = -1 WHERE user_id = ?".formatted(schema),
					operatorId))
					.isInstanceOf(DataIntegrityViolationException.class);
		} finally {
			jdbcTemplate.execute("DROP SCHEMA IF EXISTS " + schema + " CASCADE");
		}
	}

	@Test
	@DisplayName("INT-007: V39에서 V40으로 한 번만 업그레이드하고 사용자와 기존 이력은 보존한다")
	void upgradesV39ToV40WithoutBackfill() {
		String schema = "signup_terms_v39";
		try {
			migrationFlyway(schema, "39").migrate();
			long user = insertTermsUser(schema);
			jdbcTemplate.update("""
					INSERT INTO signup_terms_v39.location_consent_history (user_id, terms_version, action, recorded_at)
					VALUES (?, 'legacy-v1', 'CONSENT', now())
					""", user);

			Flyway upgraded = migrationFlyway(schema, "40");
			assertThat(upgraded.migrate().migrationsExecuted).isEqualTo(1);
			upgraded.validate();
			assertThat(upgraded.info().current().getVersion().getVersion()).isEqualTo("40");
			assertThat(upgraded.migrate().migrationsExecuted).isZero();
			assertThat(jdbcTemplate.queryForObject("SELECT id FROM signup_terms_v39.user_account", Long.class))
					.isEqualTo(user);
			assertThat(jdbcTemplate.queryForObject(
					"SELECT terms_version FROM signup_terms_v39.location_consent_history", String.class))
					.isEqualTo("legacy-v1");
			assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM signup_terms_v39.terms_consent_history",
					Long.class))
					.isZero();
		} finally {
			jdbcTemplate.execute("DROP SCHEMA IF EXISTS signup_terms_v39 CASCADE");
		}
	}

	@Test
	@DisplayName("INT-007: PostgreSQL이 앱 버전 정수·플랫폼 PK·공지 게시 기간 계약을 강제한다")
	void appStartupConstraintsRejectInvalidWrites() {
		try {
			assertThat(insertPolicy("IOS", 9, 10, 0)).isEqualTo(1);
			assertThat(insertPolicy("ANDROID", 9, 9, 0)).isEqualTo(1);
			assertThatThrownBy(() -> insertPolicy("IOS", 0, 1, 0))
					.hasMessageContaining("app_version_policy_pkey");
			assertThatThrownBy(() -> insertPolicy("WEB", 0, 1, 0))
					.hasMessageContaining("ck_app_version_policy_platform");
			jdbcTemplate.update("DELETE FROM app_version_policy WHERE platform = 'ANDROID'");
			assertThatThrownBy(() -> insertPolicy("ANDROID", 10, 9, 0))
					.hasMessageContaining("ck_app_version_policy_order");
			assertThatThrownBy(() -> insertPolicy("ANDROID", 9, 10, -1))
					.hasMessageContaining("ck_app_version_policy_components");
			assertThat(insertNotice("GENERAL", 1)).isEqualTo(1);
			assertThat(insertNotice("POLICY", 1)).isEqualTo(1);
			assertThatThrownBy(() -> insertNotice("UNKNOWN", 1)).hasMessageContaining("ck_notice_category");
			assertThatThrownBy(() -> insertNotice("POLICY", 0)).hasMessageContaining("ck_notice_period");
			assertThatThrownBy(() -> insertNotice("POLICY", -1)).hasMessageContaining("ck_notice_period");
		} finally {
			jdbcTemplate.execute("TRUNCATE app_version_policy, notice RESTART IDENTITY");
		}
	}

	@Test
	@DisplayName("INT-007: V40 catalog, FK·CHECK 강제와 기존 동의 행 보존을 검증한다")
	void v40EnforcesTermsHistoryContract() {
		assertThat(jdbcTemplate.queryForObject("""
				SELECT indexdef FROM pg_indexes WHERE schemaname = 'public'
				AND indexname = 'ix_terms_consent_history_user_type_latest'
				""", String.class)).contains("(user_id, terms_type, id DESC)");
		long user = insertTermsUser("public");
		try {
			insertTermsRow(user, "SERVICE", "v");
			insertTermsRow(user, "SERVICE", "v".repeat(100));
			insertTermsRow(user, "PRIVACY", "privacy-v1");
			for (String version : Arrays.asList(null, "", " ", " v", "v ", "\tv", "v\t", "v".repeat(101))) {
				assertThatThrownBy(() -> insertTermsRow(user, "SERVICE", version))
						.isInstanceOf(DataIntegrityViolationException.class);
			}
			for (String type : Arrays.asList(null, "LOCATION", "UNKNOWN")) {
				assertThatThrownBy(() -> insertTermsRow(user, type, "v"))
						.isInstanceOf(DataIntegrityViolationException.class);
			}
			assertThatThrownBy(() -> insertTermsRow(-1, "SERVICE", "v"))
					.isInstanceOf(DataIntegrityViolationException.class);
			assertThatThrownBy(() -> jdbcTemplate.update("DELETE FROM user_account WHERE id = ?", user))
					.isInstanceOf(DataIntegrityViolationException.class);
			assertThat(jdbcTemplate.queryForList(
					"""
							SELECT terms_version FROM terms_consent_history WHERE user_id = ? AND terms_type = 'SERVICE' ORDER BY id
							""",
					String.class, user)).containsExactly("v", "v".repeat(100));
			assertThat(jdbcTemplate.queryForObject("""
					SELECT recorded_at = TIMESTAMPTZ '2026-12-08 12:00:00+00' FROM terms_consent_history
					WHERE user_id = ? AND terms_type = 'SERVICE' ORDER BY id LIMIT 1
					""", Boolean.class, user)).isTrue();
		} finally {
			jdbcTemplate.update("DELETE FROM terms_consent_history WHERE user_id = ?", user);
			jdbcTemplate.update("DELETE FROM user_account WHERE id = ?", user);
		}
	}

	private long insertTermsUser(String schema) {
		return jdbcTemplate.queryForObject("""
				INSERT INTO %s.user_account (country_code, coarse_region_code, locale, timezone)
				VALUES ('KR', 'KR', 'ko-KR', 'UTC') RETURNING id
				""".formatted(schema), Long.class);
	}

	private void insertTermsRow(long user, String type, String version) {
		jdbcTemplate.update("""
				INSERT INTO terms_consent_history (user_id, terms_type, terms_version, recorded_at)
				VALUES (?, ?, ?, TIMESTAMPTZ '2026-12-08 12:00:00+00')
				""", user, type, version);
	}

	@Test
	@DisplayName("INT-007: 카탈로그에 정수 6열·공지 identity·nullable 링크와 팝업 부분 인덱스가 있다")
	void appStartupColumnsMatchCatalogContract() {
		assertThat(jdbcTemplate.queryForList("""
				SELECT column_name FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'app_version_policy'
				  AND data_type = 'integer' AND is_nullable = 'NO'
				""", String.class)).containsExactlyInAnyOrder("minimum_supported_major", "minimum_supported_minor",
				"minimum_supported_patch", "latest_major", "latest_minor", "latest_patch");
		assertThat(jdbcTemplate.queryForList("""
				SELECT column_name FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'notice' AND is_nullable = 'YES'
				""", String.class)).containsExactly("link_url");
		assertThat(jdbcTemplate.queryForObject("""
				SELECT identity_generation FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = 'notice' AND column_name = 'id'
				""", String.class)).isEqualTo("BY DEFAULT");
		assertThat(jdbcTemplate.queryForList("""
				SELECT indexdef FROM pg_indexes WHERE schemaname = 'public' AND tablename = 'notice'
				  AND indexname LIKE 'notice_popup_%' ORDER BY indexname
				""", String.class)).satisfiesExactly(
				end -> assertThat(end).contains("(ends_at)", "WHERE (active AND show_as_popup)"),
				start -> assertThat(start).contains("(starts_at DESC, id DESC)", "WHERE (active AND show_as_popup)"));
	}

	private int insertPolicy(String platform, int minimumMinor, int latestMinor, int latestPatch) {
		return jdbcTemplate.update("""
				INSERT INTO app_version_policy
				VALUES (?, 1, ?, 0, 1, ?, ?, 'store', now())
				""", platform, minimumMinor, latestMinor, latestPatch);
	}

	private int insertNotice(String category, int minutes) {
		return jdbcTemplate.update(
				"""
						INSERT INTO notice (category, title, body, show_as_popup, starts_at, ends_at, active, created_at, updated_at)
						VALUES (?, '제목', '본문', true, now(), now() + (? * interval '1 minute'), true, now(), now())
						""",
				category, minutes);
	}

	private static Flyway migrationFlyway(String schema, String... target) {
		var configuration = Flyway.configure()
				.dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
				.schemas(schema)
				.defaultSchema(schema)
				.locations("classpath:db/migration")
				.cleanDisabled(true);
		if (target.length > 0) {
			configuration = configuration.target(target[0]);
		}
		return configuration.load();
	}

	private static String accessLogInsert() {
		return """
				INSERT INTO operator_access_log
					(event_type, operator_user_id, client_address, http_method, request_path, http_status, occurred_at)
				VALUES (?, ?, '192.0.2.10', 'GET', '/admin/questions', ?, now())
				""";
	}

	@Test
	@DisplayName("transactional V2가 실패하면 변경과 성공 이력을 남기지 않는다")
	void failedMigrationIsNotRecordedAsSuccessful() {
		Flyway failingFlyway = Flyway.configure()
				.dataSource(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword())
				.schemas("flyway_failure")
				.defaultSchema("flyway_failure")
				.locations("classpath:db/failure")
				.cleanDisabled(true)
				.load();

		assertThatThrownBy(failingFlyway::migrate)
				.isInstanceOf(FlywayException.class);

		Integer successfulV2 = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM flyway_failure.flyway_schema_history
				WHERE version = '2' AND success
				""", Integer.class);
		Integer rolledBackColumn = jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.columns
				WHERE table_schema = 'flyway_failure'
				  AND table_name = 'migration_probe'
				  AND column_name = 'transient_value'
				""", Integer.class);

		assertThat(successfulV2).isZero();
		assertThat(rolledBackColumn).isZero();
	}

	private void assertCatalogObjectNames() {
		assertCatalogNames("""
				SELECT table_name
				FROM information_schema.tables
				WHERE table_schema = 'public' AND table_type = 'BASE TABLE'
				""", EXPECTED_TABLES);
		assertCatalogNames("""
				SELECT indexname
				FROM pg_indexes
				WHERE schemaname = 'public'
				""", EXPECTED_INDEXES);
		assertCatalogNames("""
				SELECT p.proname
				FROM pg_proc p
				JOIN pg_namespace n ON n.oid = p.pronamespace
				WHERE n.nspname = 'public'
				""", EXPECTED_FUNCTIONS);
		assertCatalogNames("""
				SELECT t.tgname
				FROM pg_trigger t
				JOIN pg_class c ON c.oid = t.tgrelid
				JOIN pg_namespace n ON n.oid = c.relnamespace
				WHERE n.nspname = 'public' AND NOT t.tgisinternal
				""", EXPECTED_TRIGGERS);
	}

	private void assertCatalogNames(String sql, Set<String> expectedNames) {
		Set<String> actualNames = new HashSet<>(jdbcTemplate.queryForList(sql, String.class));
		actualNames.retainAll(expectedNames);

		assertThat(actualNames).containsExactlyInAnyOrderElementsOf(expectedNames);
	}

	private boolean columnExists(String tableName, String columnName) {
		return jdbcTemplate.queryForObject("""
				SELECT count(*)
				FROM information_schema.columns
				WHERE table_schema = 'public' AND table_name = ? AND column_name = ?
				""", Integer.class, tableName, columnName) == 1;
	}

	private long countConstraints(
			List<ConstraintDescriptor> constraints,
			String constraintType) {
		return constraints.stream()
				.filter(constraint -> EXPECTED_TABLES.contains(constraint.tableName()))
				.filter(constraint -> constraintType.equals(constraint.type()))
				.count();
	}

	private record ConstraintDescriptor(String tableName, String type) {
	}

}
