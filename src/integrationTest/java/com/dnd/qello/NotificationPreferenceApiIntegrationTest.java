/**
 * Created at: 2026-08-21T21:25:00+09:00
 * Source scenario: TEST-PLAN-GH-178-NOTIFICATION-PREFERENCES-INT-010
 * Source scenario: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-011
 */
package com.dnd.qello;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.notification.domain.NotificationPreferenceSnapshot;
import com.dnd.qello.notification.domain.NotificationQuietHours;
import com.dnd.qello.notification.domain.NotificationType;
import com.dnd.qello.notification.repository.NotificationPreferenceRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class NotificationPreferenceApiIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION = "TEST-GH178-PREF-API";

	@Autowired
	private MockMvc mockMvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private NotificationPreferenceRepository preferences;

	private long userA;
	private long userB;
	private long blockedUser;

	@BeforeEach
	void setUp() {
		jdbc.update("DELETE FROM notification_user_setting");
		jdbc.update("DELETE FROM notification_preference");
		jdbc.update("DELETE FROM user_account WHERE coarse_region_code = ?", REGION);
		jdbc.update("DELETE FROM region_code WHERE code = ?", REGION);
		jdbc.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES ('KR', NULL, 'Korea', 'COUNTRY')
				ON CONFLICT (code, level) DO NOTHING
				""");
		jdbc.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES (?, 'KR', 'GH178 Preference API', 'REGION')
				""", REGION);
		userA = account("pref-api-a", "ACTIVE");
		userB = account("pref-api-b", "ACTIVE");
		blockedUser = account("pref-api-blocked", "BLOCKED");
		preferences.saveUserSetting(userB, false, quietHoursB());
		legacyTypesB().forEach((type, enabled) -> jdbc.update("""
				INSERT INTO notification_preference (user_id, notification_type, enabled) VALUES (?, ?, ?)
				""", userB, type.name(), enabled));
	}

	@Test
	@DisplayName("인증 사용자 A는 B용 body 필드를 보내도 A 설정만 조회·변경하고 B는 건드리지 않는다")
	void authenticatedUserCanOnlyAccessOwnPreferences() throws Exception {
		mockMvc.perform(get("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(userA)))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(true))
				.andExpect(jsonPath("$.data.quietHours").doesNotExist())
				.andExpect(jsonPath("$.data.preferences.length()").value(7))
				.andExpect(jsonPath("$.data.preferences[*].enabled")
						.value(contains(true, true, true, true, true, true, true)))
				.andExpect(jsonPath("$.data.inboxRecordingPolicy").value("ALWAYS_RECORD"));

		String putResponse = mockMvc.perform(put("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(userA))))
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestForUserA().replace("}", ",\"userId\":" + userB + "}")))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(false))
				.andExpect(jsonPath("$.data.quietHours.zoneId").value("Asia/Seoul"))
				.andExpect(jsonPath("$.data.preferences.length()").value(7))
				.andExpect(jsonPath("$.data.inboxRecordingPolicy").value("ALWAYS_RECORD"))
				.andReturn()
				.getResponse()
				.getContentAsString();

		assertThat(putResponse).doesNotContain("\"userId\"");
		mockMvc.perform(get("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(userA)))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(false))
				.andExpect(jsonPath("$.data.preferences.length()").value(7))
				.andExpect(jsonPath("$.data.preferences[?(@.type == 'ANSWER_REJECTED')].enabled")
						.value(contains(false)));
		assertThat(preferences.findByUserId(userA)).isEqualTo(snapshot(userA, false, mixedTypesA(), quietHoursA()));
		var expectedB = new EnumMap<>(legacyTypesB());
		expectedB.put(NotificationType.valueOf("ANSWER_REJECTED"), true);
		assertThat(preferences.findByUserId(userB)).isEqualTo(snapshot(userB, false, expectedB, quietHoursB()));
	}

	@Test
	@DisplayName("기존 6행은 그대로 조회하고 거절 알림은 기본 ON이지만 전체 OFF가 우선한다")
	void readsSixStoredTypesWithRejectionDefault() throws Exception {
		mockMvc.perform(get("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(userB)))))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.data.pushEnabled").value(false))
				.andExpect(jsonPath("$.data.quietHours.zoneId").value("Asia/Tokyo"))
				.andExpect(jsonPath("$.data.preferences.length()").value(7))
				.andExpect(jsonPath("$.data.preferences[?(@.enabled == false)].type").value(containsInAnyOrder(
						"ANSWER_RECEIVED", "DIRECTION_POST_RECEIVED", "QUESTION_PROPOSAL_REVIEWED")))
				.andExpect(jsonPath("$.data.preferences[?(@.enabled == true)].type").value(containsInAnyOrder(
						"ANSWER_REACTED", "REPORT_RESOLVED", "QUESTION_RECOMMENDED", "ANSWER_REJECTED")));

		assertThat(preferences.isPushEnabled(userB, NotificationType.valueOf("ANSWER_REJECTED"))).isFalse();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_preference WHERE user_id = ?",
				Integer.class, userB)).isEqualTo(6);
	}

	@Test
	@DisplayName("구버전 6종 PUT은 400이며 전체 설정과 기존 6행을 변경하지 않는다")
	void rejectsLegacyPutWithoutWriting() throws Exception {
		String global = "SELECT * FROM notification_user_setting WHERE user_id = ?";
		String types = "SELECT * FROM notification_preference WHERE user_id = ? ORDER BY notification_type";
		var beforeGlobal = jdbc.queryForMap(global, userB);
		var beforeTypes = jdbc.queryForList(types, userB);
		assertThat(beforeTypes).hasSize(6);

		mockMvc.perform(put("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(userB))))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"pushEnabled": true, "quietHours": null, "preferences": [
						  {"type":"ANSWER_RECEIVED","enabled":true},
						  {"type":"ANSWER_REACTED","enabled":false},
						  {"type":"DIRECTION_POST_RECEIVED","enabled":true},
						  {"type":"REPORT_RESOLVED","enabled":false},
						  {"type":"QUESTION_PROPOSAL_REVIEWED","enabled":true},
						  {"type":"QUESTION_RECOMMENDED","enabled":false}
						]}
						"""))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.errorDetail.code").value("NOT-VAL-008"));

		assertThat(jdbc.queryForMap(global, userB)).isEqualTo(beforeGlobal);
		assertThat(jdbc.queryForList(types, userB)).isEqualTo(beforeTypes);
	}

	@Test
	@DisplayName("비활성 사용자는 preference GET·PUT 모두 403이다")
	void inactiveUserIsForbidden() throws Exception {
		mockMvc.perform(get("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(blockedUser)))))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("NOT-APP-002"));

		mockMvc.perform(put("/api/v1/notifications/preferences").with(AppRequestHeaders.android())
				.with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
						.jwt(token -> token.subject(String.valueOf(blockedUser))))
				.contentType(MediaType.APPLICATION_JSON)
				.content(requestForUserA()))
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("NOT-APP-002"));

		assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_user_setting WHERE user_id = ?",
				Integer.class, blockedUser)).isZero();
		assertThat(jdbc.queryForObject("SELECT count(*) FROM notification_preference WHERE user_id = ?",
				Integer.class, blockedUser)).isZero();
	}

	private long account(String nickname, String status) {
		return jdbc.queryForObject("""
				INSERT INTO user_account
					(role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', ?, ?, 'ko-KR', 'Asia/Seoul', ?)
				RETURNING id
				""", Long.class, status, REGION, nickname);
	}

	private NotificationPreferenceSnapshot snapshot(
			long accountId,
			boolean pushEnabled,
			Map<NotificationType, Boolean> typeEnabled,
			NotificationQuietHours quietHours) {
		return new NotificationPreferenceSnapshot(accountId, pushEnabled, quietHours, typeEnabled);
	}

	private Map<NotificationType, Boolean> mixedTypesA() {
		return Map.ofEntries(
				Map.entry(NotificationType.ANSWER_RECEIVED, true),
				Map.entry(NotificationType.ANSWER_REACTED, false),
				Map.entry(NotificationType.DIRECTION_POST_RECEIVED, true),
				Map.entry(NotificationType.REPORT_RESOLVED, false),
				Map.entry(NotificationType.QUESTION_PROPOSAL_REVIEWED, true),
				Map.entry(NotificationType.QUESTION_RECOMMENDED, false),
				Map.entry(NotificationType.valueOf("ANSWER_REJECTED"), false));
	}

	private Map<NotificationType, Boolean> legacyTypesB() {
		return Map.ofEntries(
				Map.entry(NotificationType.ANSWER_RECEIVED, false),
				Map.entry(NotificationType.ANSWER_REACTED, true),
				Map.entry(NotificationType.DIRECTION_POST_RECEIVED, false),
				Map.entry(NotificationType.REPORT_RESOLVED, true),
				Map.entry(NotificationType.QUESTION_PROPOSAL_REVIEWED, false),
				Map.entry(NotificationType.QUESTION_RECOMMENDED, true));
	}

	private NotificationQuietHours quietHoursA() {
		return new NotificationQuietHours(LocalTime.of(22, 0), LocalTime.of(7, 0), ZoneId.of("Asia/Seoul"));
	}

	private NotificationQuietHours quietHoursB() {
		return new NotificationQuietHours(LocalTime.of(1, 30), LocalTime.of(8, 45), ZoneId.of("Asia/Tokyo"));
	}

	private String requestForUserA() {
		return """
				{
				  "pushEnabled": false,
				  "quietHours": {
				    "start": "22:00:00",
				    "end": "07:00:00",
				    "zoneId": "Asia/Seoul"
				  },
				  "preferences": [
				    {"type": "ANSWER_RECEIVED", "enabled": true},
				    {"type": "ANSWER_REACTED", "enabled": false},
				    {"type": "DIRECTION_POST_RECEIVED", "enabled": true},
				    {"type": "REPORT_RESOLVED", "enabled": false},
				    {"type": "QUESTION_PROPOSAL_REVIEWED", "enabled": true},
				    {"type": "QUESTION_RECOMMENDED", "enabled": false},
				    {"type": "ANSWER_REJECTED", "enabled": false}
				  ]
				}
				""";
	}
}
