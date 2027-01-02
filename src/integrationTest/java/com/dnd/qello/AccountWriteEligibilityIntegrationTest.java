/**
 * Created at: 2027-01-02T14:59:19+09:00
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-001
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-002
 */
package com.dnd.qello;

import java.net.URI;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.service.AccountStatusService;
import com.dnd.qello.account.service.AccountWithdrawalService;
import com.dnd.qello.answer.service.port.ObjectStoragePort;
import com.dnd.qello.answer.service.port.PresignedUpload;
import com.dnd.qello.answer.service.port.PresignedView;
import com.dnd.qello.answer.service.port.StoredObjectMetadata;
import com.dnd.qello.filtering.moderation.NicknameModerationChecker;
import com.dnd.qello.filtering.moderation.NicknameModerationOutcome;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "qello.account.nickname-change.attempt-rate-limit.max-requests=1")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountWriteEligibilityIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String IMAGE = "/api/v1/me/profile/image";
	private static final String UPLOAD = "/api/v1/media-assets/upload-requests";
	private static final String CONFIRM = "/api/v1/media-assets/{mediaId}/confirm";
	private static final byte[] PNG = ExifTestImages.basePng();

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private ObjectMapper mapper;
	@Autowired
	private AccountStatusService statuses;
	@Autowired
	private AccountWithdrawalService withdrawals;
	@Autowired
	private Clock clock;
	@MockitoBean
	private NicknameModerationChecker moderation;
	@MockitoBean
	private ObjectStoragePort storage;

	private long userId;
	private String bearer;

	@TestConfiguration
	static class FixedTime {
		@Bean
		@Primary
		Clock eligibilityClock() {
			// JWT 검증은 시스템 시계를 사용한다.
			return Clock.fixed(Instant.now().truncatedTo(ChronoUnit.MICROS), ZoneOffset.UTC);
		}
	}

	static Stream<AccountStatus> states() {
		return Stream.of(AccountStatus.ACTIVE, AccountStatus.WITHDRAWAL_PENDING, AccountStatus.BLOCKED);
	}

	@BeforeEach
	void registerActiveUser() throws Exception {
		var url = URI.create("https://storage.invalid/image").toURL();
		var expiry = clock.instant().plusSeconds(600);
		when(storage.issueGetUrl(anyString(), any())).thenReturn(new PresignedView(url, expiry));
		when(storage.issuePutUrl(anyString(), eq("image/png"), any())).thenReturn(new PresignedUpload(url, expiry));
		when(storage.headObject(anyString()))
				.thenReturn(Optional.of(new StoredObjectMetadata(PNG.length, "image/png")));
		when(storage.readObjectPrefix(anyString(), eq(PNG.length + 1))).thenReturn(Optional.of(PNG));
		when(moderation.check(anyString(), any())).thenReturn(NicknameModerationOutcome.allowed());

		var result = mvc.perform(post("/api/v1/auth/devices").with(AppRequestHeaders.ios())
				.contentType(MediaType.APPLICATION_JSON).content("""
						{"installationId":"%s","platform":"IOS","countryCode":"KR","locale":"ko-KR",
						 "timezone":"Asia/Seoul","ageOver14Confirmed":true,"agreements":%s}
						""".formatted(UUID.randomUUID(), TestTermsAgreements.JSON)))
				.andExpect(status().isCreated()).andReturn();
		var data = mapper.readTree(result.getResponse().getContentAsByteArray()).required("data");
		userId = data.required("userId").asLong();
		bearer = "Bearer " + data.required("accessToken").asText();
	}

	@AfterEach
	void removeFixtures() {
		jdbc.update("UPDATE user_account SET profile_image_media_id = NULL WHERE id = ?", userId);
		jdbc.update("DELETE FROM media_asset WHERE owner_id = ?", userId);
		jdbc.update("DELETE FROM device_credential WHERE user_id = ?", userId);
		jdbc.update("DELETE FROM terms_consent_history WHERE user_id = ?", userId);
		jdbc.update("DELETE FROM location_consent_history WHERE user_id = ?", userId);
		jdbc.update("DELETE FROM user_account WHERE id = ?", userId);
	}

	@ParameterizedTest
	@MethodSource("states")
	@DisplayName("INT-001: 닉네임 변경은 활성 계정만 가능하고 거절해도 검사와 시도 한도를 소모하지 않는다")
	void nickname(AccountStatus state) throws Exception {
		jdbc.update("UPDATE user_account SET nickname = ?, nickname_changed_at = ? WHERE id = ?", "이전이름",
				Timestamp.from(clock.instant().minus(31, ChronoUnit.DAYS)), userId);
		var request = patch("/api/v1/users/me/nickname").content("{\"nickname\":\"새이름\"}");
		exercise(state, request, "ACC-APP-005").andExpect(status().isOk());
		assertThat(account()).containsEntry("nickname", "새이름")
				.containsEntry("nickname_changed_at", Timestamp.from(clock.instant()));
		verify(moderation).check(eq("새이름"), any());
		verifyNoMoreInteractions(moderation, storage);
	}

	@ParameterizedTest
	@MethodSource("states")
	@DisplayName("INT-001: 기존 프로필을 본인의 다른 준비된 이미지로 교체하려면 활성 계정이어야 한다")
	void replaceImage(AccountStatus state) throws Exception {
		attachImage();
		long replacement = asset("READY");
		var request = put(IMAGE).content("{\"mediaId\":%d}".formatted(replacement));
		exercise(state, request, "ACC-APP-005").andExpect(status().isOk());
		assertThat(account()).containsEntry("profile_image_media_id", replacement);
		verify(storage).issueGetUrl(eq(key(replacement)), any());
		verifyNoMoreInteractions(moderation, storage);
	}

	@ParameterizedTest
	@MethodSource("states")
	@DisplayName("INT-001: 기존 프로필 이미지 삭제는 활성 계정에서만 기본 이미지로 전환한다")
	void removeImage(AccountStatus state) throws Exception {
		attachImage();
		exercise(state, delete(IMAGE), "ACC-APP-005").andExpect(status().isOk());
		assertThat(account()).containsEntry("profile_image_media_id", null);
		verify(storage).issueGetUrl(anyString(), any());
		verifyNoMoreInteractions(moderation, storage);
	}

	@ParameterizedTest
	@MethodSource("states")
	@DisplayName("INT-002: 활성 계정에서만 업로드 행을 만들고 업로드 주소를 한 번 발급한다")
	void issueUpload(AccountStatus state) throws Exception {
		var request = post(UPLOAD).content("""
				{"contentType":"image/png","byteSize":%d,"checksum":"fixture"}
				""".formatted(PNG.length));
		var result = exercise(state, request, "ANS-APP-006").andExpect(status().isCreated()).andReturn();
		long id = mapper.readTree(result.getResponse().getContentAsByteArray()).required("data").required("mediaId")
				.asLong();
		assertThat(assets()).singleElement().satisfies(row -> assertThat(row)
				.containsEntry("id", id).containsEntry("status", "UPLOADING"));
		verify(storage).issuePutUrl(eq(key(id)), eq("image/png"), any());
		verifyNoMoreInteractions(moderation, storage);
	}

	@ParameterizedTest
	@MethodSource("states")
	@DisplayName("INT-002: 활성 계정에서만 업로드를 확인하고 재확인해도 처리본은 한 번만 저장한다")
	void confirmUpload(AccountStatus state) throws Exception {
		long id = asset("UPLOADING");
		String original = key(id);
		var request = post(CONFIRM, id);
		exercise(state, request, "ANS-APP-006").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.status").value("READY"));
		String serving = key(id);
		assertThat(serving).isNotEqualTo(original);
		var ready = assets();
		assertThat(ready).singleElement().satisfies(row -> assertThat(row).containsEntry("status", "READY"));
		mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("READY"));
		assertThat(assets()).isEqualTo(ready);
		verify(storage).headObject(original);
		verify(storage).readObjectPrefix(original, PNG.length + 1);
		verify(storage).putObject(eq(serving), eq("image/png"), any(byte[].class));
		verifyNoMoreInteractions(moderation, storage);
	}

	@ParameterizedTest
	@MethodSource("states")
	@DisplayName("INT-002: 이미 완료한 자산도 유예·차단 중에는 재확인을 거절하고 복구 후에는 그대로 반환한다")
	void confirmCompleted(AccountStatus state) throws Exception {
		long id = asset("READY");
		var ready = assets();
		exercise(state, post(CONFIRM, id), "ANS-APP-006").andExpect(status().isOk())
				.andExpect(jsonPath("$.data.mediaId").value(id)).andExpect(jsonPath("$.data.status").value("READY"));
		assertThat(assets()).isEqualTo(ready);
		verifyNoInteractions(moderation, storage);
	}

	private void attachImage() {
		jdbc.update("UPDATE user_account SET profile_image_media_id = ? WHERE id = ?", asset("READY"), userId);
	}

	private long asset(String status) {
		boolean ready = status.equals("READY");
		String key = (ready ? "media/" : "uploads/") + userId + "/" + UUID.randomUUID();
		return jdbc.queryForObject("""
				INSERT INTO media_asset (owner_id, status, storage_key, mime_type, byte_size, checksum, exif_stripped)
				VALUES (?, ?, ?, 'image/png', ?, 'fixture', ?) RETURNING id
				""", Long.class, userId, status, key, PNG.length, ready);
	}

	private String key(long id) {
		return jdbc.queryForObject("SELECT storage_key FROM media_asset WHERE id = ?", String.class, id);
	}

	private Map<String, Object> account() {
		return jdbc.queryForMap("""
				SELECT status, nickname, nickname_changed_at, profile_image_media_id, version
				FROM user_account WHERE id = ?
				""", userId);
	}

	private List<Map<String, Object>> assets() {
		return jdbc.queryForList("""
				SELECT id, status, storage_key, exif_stripped, xmin::text AS revision
				FROM media_asset WHERE owner_id = ? ORDER BY id
				""", userId);
	}

	private ResultActions exercise(AccountStatus state, MockHttpServletRequestBuilder request, String code)
			throws Exception {
		request.with(AppRequestHeaders.ios()).header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON);
		clearInvocations(moderation, storage);
		if (state == AccountStatus.ACTIVE) {
			return mvc.perform(request);
		}
		boolean blocked = state == AccountStatus.BLOCKED;
		assertThat(blocked ? statuses.block(userId) : withdrawals.request(userId).status()).isEqualTo(state);
		// 전이 트랜잭션이 커밋된 후 기준값을 읽고, 거절 뒤 별도 JDBC 조회로 비교한다.
		var before = account();
		assertThat(before).containsEntry("status", state.name());
		var media = assets();
		String subject = code.equals("ACC-APP-005") ? "계정" : "미디어";
		mvc.perform(request).andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value(code))
				.andExpect(jsonPath("$.message").value(containsString(subject)))
				.andExpect(jsonPath("$.errorDetail.reason").value(containsString(subject)));
		assertThat(account()).isEqualTo(before);
		assertThat(assets()).isEqualTo(media);
		verifyNoInteractions(moderation, storage);
		assertThat(blocked ? statuses.unblock(userId) : withdrawals.cancel(userId).status())
				.isEqualTo(AccountStatus.ACTIVE);
		return mvc.perform(request);
	}
}
