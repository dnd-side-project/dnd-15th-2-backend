/*
 * Created at: 2026-08-03T17:45:39+09:00
 * Source scenario: TEST-PLAN-GH-36-FLYWAY-BASELINE-UNIT-001 through UNIT-002, TEST-PLAN-GH-78-SCHEMA-REVISION-V7-UNIT-001, TEST-PLAN-GH-88-COUNTRY-ONBOARDING-UNIT-004, TEST-PLAN-GH-115-DIRECTION-MATCHING-CONTRACT-INT-001
 * Source scenario: TEST-PLAN-GH-137-DIRECTION-POST-MODERATION-UNIT-020 (added 2026-10-07T22:12:28+09:00)
 * Source scenario: TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-UNIT-026 (added 2026-10-09T18:14:46+09:00)
 * Source scenario: TEST-PLAN-GH-375-OPERATOR-ACCESS-LOG-INT-001 (V34 latest migration, added 2026-11-22T22:02:56+09:00)
 * Source scenario: TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-INT-001 (V35 latest migration, added 2026-11-24T23:50:07+09:00)
 * Source scenario: TEST-PLAN-GH-388-COORDINATE-ENCRYPTION-INT-001 (added 2026-11-25T01:43:04.889Z)
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-INT-001 (V39 latest migration, added 2026-12-04T03:10:25+09:00)
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-UNIT-004
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-009 (V38 latest migration, added 2026-12-03T18:14:02Z)
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-004 (added 2026-12-08T21:41:36+09:00)
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-013 (V44 latest migration, added 2027-01-02T12:42:47Z)
 */
package com.dnd.qello;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Properties;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.YamlPropertiesFactoryBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PropertiesLoaderUtils;

import static org.assertj.core.api.Assertions.assertThat;

class FlywayMigrationContractTest {

	private static final String ACCEPTED_DDL_SHA_256 = "cc93ba87aa5999bdd48589b63fa4da4e383270626fb36ecb7adac482ed3d95a7";
	private static final String ACCEPTED_V2_SHA_256 = "c8daf71f9ce75fb75b6c30ecb49a4b2d912b887a34d8f602617c2ca8a27f4e04";
	private static final String ACCEPTED_V8_SHA_256 = "082ed77d45bf48deaf31b9705baa979fd24633e78d3c3490a40421663eb852cb";
	// 문자열 정렬이라 "V10"이 "V1_"보다 앞선다('0' < '_'). Flyway 자체는 버전을
	// 수치로 비교해 순서에 영향이 없지만, 이 목록은 실제 디렉터리 정렬 순서와
	// 일치해야 한다.
	private static final List<String> EXPECTED_MIGRATIONS = List.of(
			"V10__create_filtering_schema.sql",
			"V11__add_filter_release_registry.sql",
			"V12__add_direction_matching_outbox_contract.sql",
			"V13__add_answer_moderation_job_deadline_and_outbox_contract.sql",
			"V14__add_answer_moderation_retry_budget_and_release_gate.sql",
			"V15__add_snapshot_health_and_emergency_migration.sql",
			"V16__add_manual_review_priority_and_authority.sql",
			"V17__add_notification_event_for_slack_manual_review.sql",
			"V18__add_appeal_case_decision_and_window.sql",
			"V19__add_report_case_and_evidence_snapshot.sql",
			"V1__create_direction_communication_schema.sql",
			"V20__add_operator_action_audit.sql",
			"V21__add_user_account_nickname_uniqueness.sql",
			"V22__add_user_account_profile_image.sql",
			"V23__add_report_reporter_answer_suppression_index.sql",
			"V24__add_notification_inbox_read_state.sql",
			"V25__add_report_case_sla_and_manual_review_link.sql",
			"V26__split_notification_user_setting.sql",
			"V27__add_self_harm_sub_reason_and_evidence_purge_exception.sql",
			"V28__add_push_dispatch_group_and_budget.sql",
			"V29__seed_country_region_code.sql",
			"V2__add_reactions_and_skip_pending.sql",
			"V30__add_question_proposal_delete_and_mute.sql",
			"V31__add_user_account_nickname_changed_at.sql",
			"V32__allow_direction_post_moderation_target.sql",
			"V33__add_user_account_withdrawal.sql",
			"V34__add_operator_access_log.sql",
			"V35__add_operator_password_change_required.sql",
			"V36__add_location_consent_history.sql",
			"V37__encrypt_exact_coordinates.sql",
			"V38__add_coordinate_purge_indexes.sql",
			"V39__add_operator_otp.sql",
			"V3__add_user_account_password_hash.sql",
			"V40__add_terms_consent_history.sql",
			"V41__add_app_version_policy_and_notice.sql",
			"V42__add_location_usage_record.sql",
			"V43__add_user_account_age_over_14_confirmed_at.sql",
			"V44__add_answer_rejected_notification.sql",
			"V4__add_user_account_optimistic_lock.sql",
			"V5__add_operator_credential.sql",
			"V6__add_spring_session_tables.sql",
			"V7__add_device_credential.sql",
			"V8__widen_answer_visibility_to_recipients.sql",
			"V9__require_country_before_user_account_creation.sql");

	@Test
	@DisplayName("V1은 승인된 독립 DDL과 동일하고 V2는 승인된 delta와 동일하다")
	void migrationsMatchAcceptedContent() throws Exception {
		ClassPathResource v1 = new ClassPathResource(
				"db/migration/V1__create_direction_communication_schema.sql");
		ClassPathResource v2 = new ClassPathResource(
				"db/migration/V2__add_reactions_and_skip_pending.sql");
		Properties scriptConfiguration = PropertiesLoaderUtils.loadProperties(
				new ClassPathResource(
						"db/migration/V1__create_direction_communication_schema.sql.conf"));

		assertThat(sha256(v1)).isEqualTo(ACCEPTED_DDL_SHA_256);
		assertThat(sha256(v2)).isEqualTo(ACCEPTED_V2_SHA_256);
		assertThat(scriptConfiguration)
				.containsEntry("executeInTransaction", "false");
		assertThat(sqlMigrationNames()).containsExactlyElementsOf(EXPECTED_MIGRATIONS);
	}

	@Test
	@DisplayName("TEST-PLAN-GH-337-ACCOUNT-WITHDRAWAL-UNIT-026: V44까지 존재하며 V33은 유예 상태 값, 요청 시각 CHECK, sweep 부분 인덱스를 함께 추가한다")
	void v33AddsWithdrawalStateContract() throws IOException {
		List<Integer> versions = sqlMigrationNames().stream()
				.map(name -> Integer.parseInt(name.substring(1, name.indexOf("__"))))
				.sorted()
				.toList();
		String v33 = Files.readString(Path.of("src/main/resources/db/migration/V33__add_user_account_withdrawal.sql"));

		assertThat(versions).contains(33, 41, 42, 43);
		assertThat(versions.getLast()).isEqualTo(44);
		assertThat(v33)
				.contains("CHECK (status IN ('ACTIVE', 'WITHDRAWAL_PENDING', 'BLOCKED', 'DELETED'))")
				.contains("ADD COLUMN withdrawal_requested_at TIMESTAMPTZ")
				.contains("CHECK ((status = 'WITHDRAWAL_PENDING') = (withdrawal_requested_at IS NOT NULL))")
				.contains("WHERE status = 'WITHDRAWAL_PENDING'");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-375-OPERATOR-ACCESS-LOG-INT-001: V34는 FK 없는 접근 기록 테이블과 이벤트 CHECK를 추가한다")
	void v34AddsOperatorAccessLogContract() throws IOException {
		String v34 = Files.readString(Path.of("src/main/resources/db/migration/V34__add_operator_access_log.sql"));

		assertThat(v34)
				.contains("CREATE TABLE operator_access_log")
				.contains("CHECK (event_type IN ('LOGIN_SUCCEEDED', 'LOGIN_FAILED', 'LOGOUT', 'API_CALL'))")
				.contains("CHECK (event_type = 'LOGIN_FAILED' OR operator_user_id IS NOT NULL)")
				.doesNotContain("REFERENCES");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-376-OPERATOR-PASSWORD-POLICY-INT-001: V44까지 존재하며 V35는 기존 행을 TRUE로 채우는 변경 필요 컬럼만 추가한다")
	void v35AddsPasswordChangeRequiredContract() throws IOException {
		List<Integer> versions = sqlMigrationNames().stream()
				.map(name -> Integer.parseInt(name.substring(1, name.indexOf("__"))))
				.sorted()
				.toList();
		String v35 = Files.readString(
				Path.of("src/main/resources/db/migration/V35__add_operator_password_change_required.sql"));

		assertThat(versions).contains(35, 41, 42, 43);
		assertThat(versions.getLast()).isEqualTo(44);
		assertThat(v35)
				.contains("ALTER TABLE operator_credential")
				.contains("ADD COLUMN password_change_required BOOLEAN NOT NULL DEFAULT TRUE")
				.doesNotContain("CONSTRAINT")
				.doesNotContain("CREATE INDEX");
	}

	@Test
	@DisplayName("UNIT-004: V40은 가입 약관 원장과 열·참조·종류·버전·최신 이력 인덱스를 정의한다")
	void v40DefinesSignupTermsHistory() throws IOException {
		String v40 = Files.readString(Path.of("src/main/resources/db/migration/V40__add_terms_consent_history.sql"));
		assertThat(v40).contains("CREATE TABLE terms_consent_history",
				"id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY",
				"user_id BIGINT NOT NULL", "terms_type VARCHAR(16) NOT NULL", "terms_version VARCHAR(100) NOT NULL",
				"recorded_at TIMESTAMPTZ NOT NULL", "CONSTRAINT fk_terms_consent_history_user",
				"REFERENCES user_account(id) ON DELETE RESTRICT", "CONSTRAINT ck_terms_consent_history_terms_type",
				"CHECK (terms_type IN ('SERVICE', 'PRIVACY'))", "CONSTRAINT ck_terms_consent_history_terms_version",
				"char_length(terms_version) BETWEEN 1 AND 100", "terms_version !~ '^[[:space:]]|[[:space:]]$'",
				"CREATE INDEX ix_terms_consent_history_user_type_latest", "(user_id, terms_type, id DESC)");
	}

	@Test
	@DisplayName("TEST-PLAN-GH-377-OPERATOR-OTP-INT-001: V39는 nullable OTP 컬럼 두 개를 더하고 접근 기록 이벤트 CHECK만 교체한다")
	void v39AddsOperatorOtpContract() throws IOException {
		String v39 = Files.readString(Path.of("src/main/resources/db/migration/V39__add_operator_otp.sql"));

		assertThat(v39)
				.contains("ADD COLUMN otp_secret_ciphertext BYTEA,")
				.contains("ADD COLUMN otp_last_used_step BIGINT,")
				.contains("CHECK (otp_last_used_step IS NULL OR otp_last_used_step >= 0)")
				.contains("DROP CONSTRAINT ck_operator_access_log_event_type")
				.contains("'OTP_SUCCEEDED', 'OTP_FAILED'")
				.doesNotContain("NOT NULL")
				.doesNotContain("ck_operator_access_log_operator_required")
				.doesNotContain("CREATE INDEX");
	}

	@Test
	@DisplayName("V8은 승인된 delta와 동일하다")
	void v8MatchesAcceptedContent() throws Exception {
		ClassPathResource v8 = new ClassPathResource(
				"db/migration/V8__widen_answer_visibility_to_recipients.sql");

		assertThat(sha256(v8)).isEqualTo(ACCEPTED_V8_SHA_256);
	}

	@Test
	@DisplayName("UNIT-004: V41은 플랫폼 PK와 정수 버전 순서, 공지 PK와 범주·기간을 SQL로 제한한다")
	void v41AddsAppStartupSchema() throws IOException {
		String v41 = Files
				.readString(Path.of("src/main/resources/db/migration/V41__add_app_version_policy_and_notice.sql"));
		assertThat(v41).contains("platform VARCHAR(16) PRIMARY KEY", "CHECK (platform IN ('IOS', 'ANDROID'))",
				"minimum_supported_major INTEGER NOT NULL", "minimum_supported_minor INTEGER NOT NULL",
				"minimum_supported_patch INTEGER NOT NULL", "latest_major INTEGER NOT NULL",
				"latest_minor INTEGER NOT NULL", "latest_patch INTEGER NOT NULL",
				"(minimum_supported_major, minimum_supported_minor, minimum_supported_patch)",
				"<= (latest_major, latest_minor, latest_patch)",
				"id BIGINT GENERATED BY DEFAULT AS IDENTITY PRIMARY KEY",
				"CHECK (category IN ('POLICY', 'GENERAL'))", "CHECK (starts_at < ends_at)");
	}

	@Test
	@DisplayName("V2 이후 delta는 script configuration 없이 기본 transaction 안에서 실행된다")
	void deltaMigrationsRunInsideTheDefaultTransaction() throws IOException {
		assertThat(scriptConfigurationNames()).containsExactly(
				"V1__create_direction_communication_schema.sql.conf");
	}

	@Test
	@DisplayName("Flyway는 migration 이름을 검증하고 clean과 자동 baseline을 금지한다")
	void flywaySafetySettingsAreEnabled() throws IOException {
		YamlPropertiesFactoryBean yaml = new YamlPropertiesFactoryBean();
		yaml.setResources(new ClassPathResource("application.yml"));
		Properties properties = yaml.getObject();
		if (properties == null) {
			throw new IllegalStateException("application.yml을 읽을 수 없습니다");
		}

		assertThat(properties)
				.containsEntry("spring.flyway.enabled", true)
				.containsEntry("spring.flyway.locations", "classpath:db/migration")
				.containsEntry("spring.flyway.clean-disabled", true)
				.containsEntry("spring.flyway.baseline-on-migrate", false)
				.containsEntry("spring.flyway.validate-migration-naming", true)
				.containsEntry("spring.session.jdbc.initialize-schema", "never");
	}

	private String sha256(ClassPathResource resource)
			throws IOException, NoSuchAlgorithmException {
		MessageDigest digest = MessageDigest.getInstance("SHA-256");
		try (InputStream input = resource.getInputStream()) {
			return HexFormat.of().formatHex(digest.digest(input.readAllBytes()));
		}
	}

	private List<String> sqlMigrationNames() throws IOException {
		Path migrationDirectory = Path.of("src/main/resources/db/migration");
		try (var paths = Files.list(migrationDirectory)) {
			return paths
					.map(path -> path.getFileName().toString())
					.filter(name -> name.endsWith(".sql"))
					.sorted()
					.toList();
		}
	}

	private List<String> scriptConfigurationNames() throws IOException {
		Path migrationDirectory = Path.of("src/main/resources/db/migration");
		try (var paths = Files.list(migrationDirectory)) {
			return paths
					.map(path -> path.getFileName().toString())
					.filter(name -> name.endsWith(".conf"))
					.sorted()
					.toList();
		}
	}

}
