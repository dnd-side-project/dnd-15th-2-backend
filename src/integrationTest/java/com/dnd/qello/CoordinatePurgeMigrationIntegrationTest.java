/**
 * Created at: 2026-12-03T18:17:56Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-009
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-013 (latest migration count, added 2027-01-02T21:41:51+09:00)
 */
package com.dnd.qello;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class CoordinatePurgeMigrationIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String CHECKSUMS = """
			SELECT version, checksum FROM flyway_schema_history WHERE success AND CAST(version AS integer) <= 37 ORDER BY installed_rank
			""";

	@Test
	@DisplayName("INT-009: V38은 한 번만 적용되고 파기용 인덱스 두 개를 만들며 V1~V37 checksum은 그대로다")
	void addsPurgeIndexesWithoutChangingHistory() {
		List<Map<String, Object>> v37Checksums;
		try (var database = CoordinateEncryptionTestFixture.database()) {
			database.flyway("37").migrate();
			v37Checksums = database.jdbc().queryForList(CHECKSUMS);
		}
		try (var database = CoordinateEncryptionTestFixture.database()) {
			var flyway = database.flyway(null);
			assertThat(flyway.migrate().migrationsExecuted).isEqualTo(44);
			flyway.validate();
			assertThat(flyway.migrate().migrationsExecuted).isZero();
			assertThat(database.jdbc().queryForObject(
					"SELECT count(*) FROM flyway_schema_history WHERE version = '38' AND success", Integer.class))
					.isEqualTo(1);
			assertThat(database.jdbc().queryForList(CHECKSUMS)).isEqualTo(v37Checksums);
			assertThat(indexDefinition(database, "active_user_presence_purge_idx"))
					.contains("ON public.active_user_presence USING btree (expires_at)")
					.doesNotContain("WHERE");
			assertThat(indexDefinition(database, "post_audience_origin_purge_idx"))
					.contains("ON public.post_audience USING btree (post_id)")
					.contains("WHERE (origin_position_ciphertext IS NOT NULL)");
		}
	}

	private static String indexDefinition(CoordinateEncryptionTestFixture.Database database, String name) {
		return database.jdbc().queryForObject("SELECT indexdef FROM pg_indexes WHERE indexname = ?", String.class,
				name);
	}
}
