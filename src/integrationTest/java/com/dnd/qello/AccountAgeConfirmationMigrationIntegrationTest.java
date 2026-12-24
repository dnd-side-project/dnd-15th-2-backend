/**
 * Created at: 2026-12-24T20:48:51+09:00
 * Source scenario: TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-003
 */
package com.dnd.qello;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles({"test", "flyway-migration"})
class AccountAgeConfirmationMigrationIntegrationTest extends PostgisContainerIntegrationTestSupport {

	@Test
	@DisplayName("V43은 기존 계정을 소급하지 않고 이전 코드가 확인 시각 없이 새 계정을 INSERT할 수 있게 한다")
	void upgradesFromV42WithoutRequiringAgeConfirmation() {
		try (var database = CoordinateEncryptionTestFixture.database()) {
			var v42 = database.flyway("42");
			v42.migrate();
			assertThat(v42.info().current().getVersion().getVersion()).isEqualTo("42");
			JdbcTemplate jdbc = database.jdbc();
			long existing = insertOldStyleAccount(jdbc);

			var v43 = database.flyway("43");
			assertThat(v43.migrate().migrationsExecuted).isOne();
			assertThat(v43.info().current().getVersion().getVersion()).isEqualTo("43");
			long insertedAfterUpgrade = insertOldStyleAccount(jdbc);

			assertThat(jdbc.queryForList("""
					SELECT id FROM user_account WHERE age_over_14_confirmed_at IS NULL ORDER BY id
					""", Long.class)).containsExactly(existing, insertedAfterUpgrade);
			assertThat(jdbc.queryForMap("""
					SELECT data_type, is_nullable, column_default FROM information_schema.columns
					WHERE table_schema = 'public' AND table_name = 'user_account'
					  AND column_name = 'age_over_14_confirmed_at'
					""")).containsEntry("data_type", "timestamp with time zone")
					.containsEntry("is_nullable", "YES")
					.containsEntry("column_default", null);
		}
	}

	private static long insertOldStyleAccount(JdbcTemplate jdbc) {
		return jdbc.queryForObject("""
				INSERT INTO user_account (country_code, coarse_region_code, locale, timezone)
				VALUES ('KR', 'KR', 'ko-KR', 'UTC') RETURNING id
				""", Long.class);
	}

}
