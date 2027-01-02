/**
 * Created at: 2027-01-02T14:57:31+09:00
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-006
 */
package com.dnd.qello;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.test.web.servlet.RequestBuilder;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.service.AccountStatusService;
import com.dnd.qello.account.service.AccountWithdrawalService;
import com.dnd.qello.answer.domain.MediaAssetStatus;
import com.dnd.qello.answer.domain.MediaStorageKeys;
import com.dnd.qello.answer.service.port.ObjectStoragePort;
import com.dnd.qello.answer.service.port.StoredObjectMetadata;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.filtering.moderation.NicknameModerationChecker;
import com.dnd.qello.filtering.moderation.NicknameModerationOutcome;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = "qello.account.nickname-change.attempt-rate-limit.max-requests=2")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AccountWriteRaceIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final byte[] PNG = Base64.getDecoder().decode(
			"iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAAC0lEQVR42mNgAAIAAAUAAen63NgAAAAASUVORK5CYII=");

	@Autowired
	private MockMvc mvc;
	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private AccessTokenIssuer tokens;
	@Autowired
	private AccountWithdrawalService withdrawals;
	@Autowired
	private AccountStatusService accounts;
	@MockitoBean
	private NicknameModerationChecker moderation;
	@MockitoBean
	private ObjectStoragePort storage;

	private final Map<String, byte[]> served = new HashMap<>();
	private final List<Long> users = new ArrayList<>();
	private final CountDownLatch reached = new CountDownLatch(1);
	private final CountDownLatch resume = new CountDownLatch(1);
	private boolean armed;
	private long userId;

	@AfterEach
	void cleanup() {
		served.clear();
		for (long id : users) {
			jdbc.update("DELETE FROM media_asset WHERE owner_id = ?", id);
			jdbc.update("DELETE FROM user_account WHERE id = ?", id);
		}
	}

	@ParameterizedTest
	@EnumSource(value = AccountStatus.class, names = {"WITHDRAWAL_PENDING", "BLOCKED"})
	@DisplayName("INT-006: moderation 중 탈퇴·차단이 커밋되면 닉네임 저장만 거절하고 시도는 차감한다")
	void nicknameRace(AccountStatus restriction) throws Exception {
		doAnswer(call -> {
			pauseBeforeReturning();
			return NicknameModerationOutcome.allowed();
		}).when(moderation).check(anyString(), any());
		mvc.perform(changeNickname(activeUser(), "정상대조")).andExpect(status().isOk());
		userId = activeUser();
		var request = changeNickname(userId, "변경대상");
		clearInvocations(moderation);

		restrictDuring(request, restriction, "ACC-APP-005");
		verify(moderation).check(anyString(), any());

		restore(restriction);
		mvc.perform(request).andExpect(status().isOk());
		assertThat(snapshot()).containsEntry("nickname", "변경대상");
		mvc.perform(changeNickname(userId, "한도확인")).andExpect(status().isTooManyRequests())
				.andExpect(jsonPath("$.errorDetail.code").value("ACC-APP-003"));
		verify(moderation, times(2)).check(anyString(), any());
	}

	private RequestBuilder changeNickname(long id, String name) {
		return patch("/api/v1/users/me/nickname").with(AppRequestHeaders.ios())
				.header(HttpHeaders.AUTHORIZATION, bearer(id))
				.contentType(MediaType.APPLICATION_JSON).content("{\"nickname\":\"%s\"}".formatted(name));
	}

	@ParameterizedTest
	@CsvSource({"WITHDRAWAL_PENDING, READY", "BLOCKED, READY",
			"WITHDRAWAL_PENDING, REJECTED", "BLOCKED, REJECTED"})
	@DisplayName("INT-006: 처리본 저장 직후 또는 크기 불일치 응답 중 탈퇴·차단되면 UPLOADING을 유지하고 복구 후 한 번만 확정한다")
	void confirmRace(AccountStatus restriction, MediaAssetStatus candidate) throws Exception {
		boolean ready = candidate == MediaAssetStatus.READY;
		stubStorage(ready);
		long control = activeUser();
		confirmAs(confirmRequest(control), candidate);
		served.clear();
		userId = activeUser();
		var request = confirmRequest(userId);
		String upload = (String) snapshot().get("storage_key");
		String serving = MediaStorageKeys.servingKeyOf(upload);
		clearInvocations(storage);

		restrictDuring(request, restriction, "ANS-APP-006");
		assertThat(snapshot()).containsEntry("status", "UPLOADING").containsEntry("storage_key", upload)
				.containsEntry("exif_stripped", false);
		verifyStorage(upload, ready, 1);
		assertThat(served).hasSize(ready ? 1 : 0);
		assertThat(served.get(serving)).isEqualTo(ready ? PNG : null);

		restore(restriction);
		confirmAs(request, candidate);
		var confirmed = snapshot();
		assertThat(confirmed).containsEntry("status", candidate.name()).containsEntry("exif_stripped", ready)
				.containsEntry("storage_key", ready ? serving : upload);
		confirmAs(request, candidate);
		assertThat(snapshot()).isEqualTo(confirmed);
		verifyStorage(upload, ready, 2);
	}

	private void stubStorage(boolean ready) {
		doAnswer(call -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			var metadata = new StoredObjectMetadata(ready ? PNG.length : PNG.length + 1, "image/png");
			if (!ready) {
				pauseBeforeReturning();
			}
			return Optional.of(metadata);
		}).when(storage).headObject(anyString());
		doAnswer(call -> {
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			return Optional.of(PNG.clone());
		}).when(storage).readObjectPrefix(anyString(), anyInt());
		doAnswer(call -> {
			served.put(call.getArgument(0), call.getArgument(2));
			pauseBeforeReturning();
			return null;
		}).when(storage).putObject(anyString(), anyString(), any(byte[].class));
	}

	private void verifyStorage(String key, boolean ready, int attempts) {
		verify(storage, times(attempts)).headObject(key);
		if (ready) {
			verify(storage, times(attempts)).readObjectPrefix(key, PNG.length + 1);
			verify(storage, times(attempts)).putObject(MediaStorageKeys.servingKeyOf(key), "image/png", PNG);
		}
		verifyNoMoreInteractions(storage);
	}

	private RequestBuilder confirmRequest(long id) {
		String key = MediaStorageKeys.uploadKey(id, UUID.randomUUID());
		long mediaId = jdbc.queryForObject("""
				INSERT INTO media_asset (owner_id, status, storage_key, mime_type, byte_size, checksum, exif_stripped)
				VALUES (?, 'UPLOADING', ?, 'image/png', ?, 'checksum', false) RETURNING id
				""", Long.class, id, key, PNG.length);
		return post("/api/v1/media-assets/{mediaId}/confirm", mediaId).with(AppRequestHeaders.ios())
				.header(HttpHeaders.AUTHORIZATION, bearer(id));
	}

	private void confirmAs(RequestBuilder request, MediaAssetStatus candidate) throws Exception {
		mvc.perform(request).andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value(candidate.name()));
	}

	private void pauseBeforeReturning() throws InterruptedException {
		assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
		if (armed) {
			reached.countDown();
			assertThat(resume.await(15, TimeUnit.SECONDS)).as("상태 변경 커밋 대기").isTrue();
		}
	}

	private void restrictDuring(RequestBuilder request, AccountStatus restriction, String code) throws Exception {
		var worker = Executors.newSingleThreadExecutor();
		armed = true;
		try {
			var result = worker.submit(() -> mvc.perform(request));
			assertThat(reached.await(10, TimeUnit.SECONDS)).as("외부 호출 도달").isTrue();
			// 테스트 스레드에 상위 트랜잭션이 없어 서비스 반환 시 커밋된다.
			assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
			if (restriction == AccountStatus.BLOCKED) {
				accounts.block(userId);
			} else {
				withdrawals.request(userId);
			}
			var committed = snapshot();
			assertThat(committed).containsEntry("account_status", restriction.name());
			resume.countDown();
			result.get(10, TimeUnit.SECONDS).andExpect(status().isForbidden())
					.andExpect(jsonPath("$.errorDetail.code").value(code));
			assertThat(snapshot()).isEqualTo(committed);
		} finally {
			resume.countDown();
			worker.shutdownNow();
			assertThat(worker.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
			armed = false;
		}
	}

	private void restore(AccountStatus restriction) {
		AccountStatus restored = restriction == AccountStatus.BLOCKED
				? accounts.unblock(userId)
				: withdrawals.cancel(userId).status();
		assertThat(restored).isEqualTo(AccountStatus.ACTIVE);
	}

	private Map<String, Object> snapshot() {
		// xmin은 같은 값으로 다시 UPDATE한 경우에도 바뀐다.
		return jdbc.queryForMap(
				"""
						SELECT a.status AS account_status, a.nickname, a.nickname_changed_at, a.version,
						       a.profile_image_media_id, m.id, m.status, m.storage_key, m.exif_stripped, m.xmin::text AS revision
						FROM user_account a LEFT JOIN media_asset m ON m.owner_id = a.id WHERE a.id = ?
						""",
				userId);
	}

	private long activeUser() {
		long id = jdbc.queryForObject("""
				INSERT INTO user_account (role, status, country_code, coarse_region_code, locale, timezone)
				VALUES ('USER', 'ACTIVE', 'KR', 'KR', 'ko-KR', 'Asia/Seoul') RETURNING id
				""", Long.class);
		users.add(id);
		return id;
	}

	private String bearer(long id) {
		return "Bearer " + tokens.issue(id, AccountRole.USER, 1L).value();
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestClock {
		@Bean
		@Primary
		Clock raceClock() {
			return Clock.fixed(Instant.now(), ZoneOffset.UTC);
		}
	}
}
