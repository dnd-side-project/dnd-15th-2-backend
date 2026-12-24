/**
 * Created at: 2026-08-08T18:24:00+09:00
 * Source scenario: TEST-PLAN-GH-88-COUNTRY-ONBOARDING-UNIT-005
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-005
 */
package com.dnd.qello;

import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.auth.service.DeviceRegistrationResult;
import com.dnd.qello.auth.service.DeviceRegistrationService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest
@ActiveProfiles({"test", "account-persistence"})
class DeviceRegistrationTransactionIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION_CODE = "TEST-TRANSACTION-COUNTRY";

	@Autowired
	private DeviceRegistrationService registrationService;

	@Autowired
	private AccountRepository accountRepository;

	@Autowired
	private JdbcTemplate jdbcTemplate;

	@BeforeEach
	void resetFixtures() {
		jdbcTemplate.update("DELETE FROM location_consent_history");
		jdbcTemplate.update("DELETE FROM terms_consent_history");
		jdbcTemplate.update("DELETE FROM device_credential");
		jdbcTemplate.update("DELETE FROM user_account");
		jdbcTemplate.update("DELETE FROM region_code WHERE code = ?", REGION_CODE);
		jdbcTemplate.update("DELETE FROM region_code WHERE code = 'KR'");
		jdbcTemplate.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES ('KR', NULL, 'Korea', 'COUNTRY'), (?, 'KR', 'Transaction Test', 'REGION')
				""", REGION_CODE);
	}

	@Test
	@DisplayName("자격증명 저장 실패는 계정 저장까지 롤백한다")
	void rollsBackAccountWhenCredentialPersistenceFails() {
		assertRolledBack(FailurePoint.CREDENTIAL);
		assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM user_account", Integer.class)).isZero();
		assertThat(accountRepository.findById(1L)).isEmpty();
	}

	@ParameterizedTest
	@EnumSource(FailurePoint.class)
	@DisplayName("INT-005: 저장 지점별 실패는 이전 실제 쓰기까지 롤백하고 같은 설치 재가입을 허용한다")
	void rollsBackEachWriteAndRetries(FailurePoint point) {
		assertRolledBack(point);
		long user = register().userId();
		assertThat(counts()).containsExactly(1, 1, 2, 1);
		assertThat(jdbcTemplate.queryForList("SELECT user_id FROM terms_consent_history", Long.class))
				.containsExactly(user, user);
		assertThat(jdbcTemplate.queryForObject("SELECT user_id FROM location_consent_history", Long.class))
				.isEqualTo(user);
	}

	private void assertRolledBack(FailurePoint point) {
		jdbcTemplate.execute("ALTER TABLE " + point.table + " ADD CONSTRAINT test_signup_write_failure CHECK ("
				+ point.check + ") NOT VALID");
		try {
			assertThatThrownBy(this::register).isInstanceOf(DataIntegrityViolationException.class)
					.hasStackTraceContaining("test_signup_write_failure");
			assertThat(counts()).containsExactly(0, 0, 0, 0);
		} finally {
			jdbcTemplate.execute("ALTER TABLE " + point.table + " DROP CONSTRAINT test_signup_write_failure");
		}
	}

	private DeviceRegistrationResult register() {
		return registrationService.register("transaction-installation", DevicePlatform.IOS,
				"KR", "ko-KR", "Asia/Seoul", null, true, TestTermsAgreements.CURRENT);
	}

	private int[] counts() {
		return Stream.of("user_account", "device_credential", "terms_consent_history", "location_consent_history")
				.mapToInt(table -> jdbcTemplate.queryForObject("SELECT count(*) FROM " + table, Integer.class))
				.toArray();
	}

	enum FailurePoint {
		CREDENTIAL("device_credential", "false"), SERVICE("terms_consent_history", "terms_type <> 'SERVICE'"), PRIVACY(
				"terms_consent_history", "terms_type <> 'PRIVACY'"), LOCATION("location_consent_history", "false");

		private final String table;
		private final String check;

		FailurePoint(String table, String check) {
			this.table = table;
			this.check = check;
		}
	}

}
