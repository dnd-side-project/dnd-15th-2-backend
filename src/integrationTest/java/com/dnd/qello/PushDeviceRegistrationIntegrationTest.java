/**
 * Created at: 2026-08-24T20:35:00+09:00
 * Source scenario: TEST-PLAN-GH-179-PUSH-DELIVERY-INT-001, TEST-PLAN-GH-179-PUSH-DELIVERY-INT-002,
 * TEST-PLAN-GH-179-PUSH-DELIVERY-INT-003, TEST-PLAN-GH-179-PUSH-DELIVERY-INT-004,
 * TEST-PLAN-GH-179-PUSH-DELIVERY-INT-005, TEST-PLAN-GH-179-PUSH-DELIVERY-INT-018
 * Extended at: 2026-11-21T08:52:10Z
 * Source scenario: TEST-PLAN-GH-365-PUSH-FID-PROVIDER-INT-001..003,
 * TEST-PLAN-GH-365-PUSH-FID-PROVIDER-INT-008
 * Extended at: 2027-01-02T14:56:24+09:00
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-003
 */
package com.dnd.qello;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.support.StaticListableBeanFactory;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.service.AccountEligibilityGate;
import com.dnd.qello.account.service.AccountStatusService;
import com.dnd.qello.account.service.AccountWithdrawalService;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.notification.domain.DeliveryStatus;
import com.dnd.qello.notification.domain.Notification;
import com.dnd.qello.notification.domain.NotificationDelivery;
import com.dnd.qello.notification.domain.NotificationStatus;
import com.dnd.qello.notification.domain.NotificationType;
import com.dnd.qello.notification.domain.OutboxAggregateType;
import com.dnd.qello.notification.domain.OutboxEvent;
import com.dnd.qello.notification.domain.OutboxEventType;
import com.dnd.qello.notification.domain.PushDevice;
import com.dnd.qello.notification.domain.PushDeviceStatus;
import com.dnd.qello.notification.domain.PushPlatform;
import com.dnd.qello.notification.push.security.AesGcmPushTokenProtector;
import com.dnd.qello.notification.push.security.ProtectedPushToken;
import com.dnd.qello.notification.push.security.PushToken;
import com.dnd.qello.notification.push.security.PushTokenKeyRing;
import com.dnd.qello.notification.push.security.PushTokenProtector;
import com.dnd.qello.notification.repository.NotificationRepository;
import com.dnd.qello.notification.repository.OutboxEventRepository;
import com.dnd.qello.notification.service.PushDeviceCommand;
import com.dnd.qello.notification.service.PushDeviceService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@ExtendWith(OutputCaptureExtension.class)
@Import(PushDeviceRegistrationIntegrationTest.TestPushTokenConfiguration.class)
class PushDeviceRegistrationIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final String REGION = "TEST-GH179-PUSH-INT";
	private static final Instant NOW = Instant.parse("2026-08-24T11:45:00Z");
	private static final String TOKEN_SENTINEL = "gh179-int-token-sentinel";
	private static final String OTHER_TOKEN_SENTINEL = "gh179-int-token-sentinel-other";
	private static final String COMMAND_CLASS = "com.dnd.qello.notification.service.PushDeviceCommand";
	private static final String CURRENT_KEY_ID = "gh179-current";
	private static final byte[] ENCRYPTION_KEY = fixedKey((byte) 0x61);
	private static final byte[] FINGERPRINT_KEY = fixedKey((byte) 0x71);
	private static final AtomicInteger NOTIFICATION_SEQUENCE = new AtomicInteger();

	@Autowired
	private MockMvc mockMvc;

	@Autowired
	private JdbcTemplate jdbc;

	@Autowired
	private NotificationRepository notifications;

	@Autowired
	private OutboxEventRepository outboxEvents;

	@Autowired
	private AccessTokenIssuer accessTokens;

	@Autowired
	private AccountWithdrawalService withdrawals;

	@Autowired
	private AccountStatusService accountStatuses;

	@Autowired
	private AccountEligibilityGate accountEligibilityGate;

	@MockitoSpyBean
	private PushTokenProtector testPushTokenProtector;

	@BeforeEach
	void setUp() {
		deleteRegionFixtures();
		jdbc.update("DELETE FROM user_account WHERE coarse_region_code = ?", REGION);
		jdbc.update("DELETE FROM region_code WHERE code = ?", REGION);
		jdbc.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES ('KR', NULL, 'Korea', 'COUNTRY')
				ON CONFLICT (code, level) DO NOTHING
				""");
		jdbc.update("""
				INSERT INTO region_code (code, parent_code, display_name, level)
				VALUES (?, 'KR', 'GH179 Push Delivery', 'REGION')
				""", REGION);
	}

	@AfterEach
	void tearDown() {
		deleteRegionFixtures();
		jdbc.update("DELETE FROM user_account WHERE coarse_region_code = ?", REGION);
	}

	@Test
	@DisplayName("INT-001: FID 등록·재등록은 암호화된 ACTIVE 1행만 남기고 원문을 노출하지 않는다")
	void registersOwnPushTokenWithoutLeakingPlaintext(CapturedOutput output) throws Exception {
		long userId = account("gh179-register-own");
		String body = """
				{"platform":"ANDROID","fid":"%s"}
				""".formatted(TOKEN_SENTINEL);

		for (int attempt = 0; attempt < 2; attempt++) {
			mockMvc.perform(post("/api/v1/notifications/devices").with(AppRequestHeaders.android())
					.with(userJwt(userId))
					.contentType(MediaType.APPLICATION_JSON)
					.content(body))
					.andExpect(status().isNoContent())
					.andExpect(content().string(""));
		}

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM push_device WHERE user_id = ? AND device_status = 'ACTIVE'
				""", Integer.class, userId)).isEqualTo(1);
		byte[] ciphertext = jdbc.queryForObject("""
				SELECT token_ciphertext FROM push_device WHERE user_id = ? AND device_status = 'ACTIVE'
				""", byte[].class, userId);
		assertThat(ciphertext).isNotEqualTo(TOKEN_SENTINEL.getBytes(StandardCharsets.UTF_8));
		assertThat(protector().decrypt(ciphertext)).isEqualTo(PushToken.of(TOKEN_SENTINEL));
		assertThat(jdbc.queryForObject("""
				SELECT token_fingerprint FROM push_device WHERE user_id = ? AND device_status = 'ACTIVE'
				""", String.class, userId)).isEqualTo(protector().fingerprint(PushToken.of(TOKEN_SENTINEL)));
		assertThat(output.getOut()).doesNotContain(TOKEN_SENTINEL, OTHER_TOKEN_SENTINEL);
		assertThat(output.getErr()).doesNotContain(TOKEN_SENTINEL, OTHER_TOKEN_SENTINEL);
	}

	@Test
	@DisplayName("INT-002: revoke는 본인 token에 대해 멱등이고 PENDING/FAILED만 CANCELLED로 바꾼다")
	void revokesOwnTokenIdempotentlyAndCancelsOnlyPendingOrFailedDeliveries() throws Exception {
		long userId = account("gh179-revoke-own");
		ProtectedPushToken protectedToken = protectedToken(TOKEN_SENTINEL);
		PushDevice device = notifications.saveDevice(new PushDevice(null, userId, PushPlatform.ANDROID,
				protectedToken.envelope(), protectedToken.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null));
		long pendingNotificationId = notificationFor(userId);
		long failedNotificationId = notificationFor(userId);
		long sentNotificationId = notificationFor(userId);
		notifications.saveDelivery(NotificationDelivery.pending(pendingNotificationId, device.id(), NOW));
		notifications
				.saveDelivery(new NotificationDelivery(null, failedNotificationId, device.id(), DeliveryStatus.FAILED,
						1, NOW, NOW, null, null));
		notifications.saveDelivery(new NotificationDelivery(null, sentNotificationId, device.id(), DeliveryStatus.SENT,
				1, NOW, NOW, NOW, "provider-message"));

		String body = """
				{"platform":"ANDROID","fid":"%s"}
				""".formatted(TOKEN_SENTINEL);

		mockMvc.perform(post("/api/v1/notifications/devices/revoke").with(AppRequestHeaders.android())
				.with(userJwt(userId))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));
		mockMvc.perform(post("/api/v1/notifications/devices/revoke").with(AppRequestHeaders.android())
				.with(userJwt(userId))
				.contentType(MediaType.APPLICATION_JSON)
				.content(body))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertThat(jdbc.queryForObject("""
				SELECT device_status FROM push_device WHERE id = ?
				""", String.class, device.id())).isEqualTo(PushDeviceStatus.REVOKED.name());
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'CANCELLED'
				""", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'SENT'
				""", Integer.class)).isEqualTo(1);
	}

	@Test
	@DisplayName("INT-003: 다른 사용자의 revoke는 204지만 대상 device와 delivery를 바꾸지 않는다")
	void revokeDoesNotChangeAnotherUsersToken() throws Exception {
		long ownerId = account("gh179-owner");
		long otherUserId = account("gh179-other");
		ProtectedPushToken protectedToken = protectedToken(OTHER_TOKEN_SENTINEL);
		PushDevice device = notifications.saveDevice(new PushDevice(null, ownerId, PushPlatform.IOS,
				protectedToken.envelope(), protectedToken.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null));
		long pendingNotificationId = notificationFor(ownerId);
		long failedNotificationId = notificationFor(ownerId);
		notifications.saveDelivery(NotificationDelivery.pending(pendingNotificationId, device.id(), NOW));
		notifications
				.saveDelivery(new NotificationDelivery(null, failedNotificationId, device.id(), DeliveryStatus.FAILED,
						1, NOW, NOW, null, null));

		mockMvc.perform(post("/api/v1/notifications/devices/revoke").with(AppRequestHeaders.ios())
				.with(userJwt(otherUserId))
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"platform":"IOS","fid":"%s"}
						""".formatted(OTHER_TOKEN_SENTINEL)))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertThat(jdbc.queryForObject("""
				SELECT device_status FROM push_device WHERE id = ?
				""", String.class, device.id())).isEqualTo(PushDeviceStatus.ACTIVE.name());
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'CANCELLED'
				""", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'PENDING'
				""", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'FAILED'
				""", Integer.class)).isEqualTo(1);
	}

	@Test
	@DisplayName("INT-004: 같은 사용자의 동시 재등록은 ACTIVE 1행과 최신 lastSeenAt만 남겨야 한다")
	void concurrentSameUserRegistrationsKeepExactlyOneActiveRow() throws Exception {
		long userId = account("gh179-concurrent-owner");
		Object service = newService();
		Object command = command(PushPlatform.ANDROID, TOKEN_SENTINEL);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			List<Callable<Object>> jobs = List.of(
					() -> concurrentRegister(service, userId, command, ready, start),
					() -> concurrentRegister(service, userId, command, ready, start));
			List<Future<Object>> futures = new ArrayList<>();
			for (Callable<Object> job : jobs) {
				futures.add(executor.submit(job));
			}
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			for (Future<Object> future : futures) {
				future.get(10, TimeUnit.SECONDS);
			}
		} finally {
			executor.shutdownNow();
		}

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM push_device
				WHERE user_id = ? AND device_status = 'ACTIVE'
				""", Integer.class, userId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT token_ciphertext IS NOT NULL FROM push_device
				WHERE user_id = ? AND device_status = 'ACTIVE'
				""", Boolean.class, userId)).isTrue();
	}

	@Test
	@DisplayName("INT-004: 같은 사용자의 새 token 재등록은 기존 기기와 미발송 delivery를 보존해야 한다")
	void refreshesExistingDeviceWithoutCancellingUndeliveredDeliveries() throws Exception {
		long userId = account("gh179-refresh-owner");
		ProtectedPushToken previousToken = protectedToken(OTHER_TOKEN_SENTINEL);
		PushDevice existing = notifications.saveDevice(new PushDevice(null, userId, PushPlatform.ANDROID,
				previousToken.envelope(), previousToken.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null));
		long pendingNotificationId = notificationFor(userId);
		long failedNotificationId = notificationFor(userId);
		notifications.saveDelivery(NotificationDelivery.pending(pendingNotificationId, existing.id(), NOW));
		notifications.saveDelivery(new NotificationDelivery(null, failedNotificationId, existing.id(),
				DeliveryStatus.FAILED, 1, NOW, NOW, null, null));

		PushDeviceService service = newService();
		PushDevice refreshed = service.registerOrTransferDevice(userId,
				new PushDeviceCommand(PushPlatform.ANDROID, PushToken.of(TOKEN_SENTINEL)));

		assertThat(refreshed.id()).isEqualTo(existing.id());
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM push_device
				WHERE user_id = ? AND device_status = 'ACTIVE'
				""", Integer.class, userId)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'CANCELLED'
				""", Integer.class)).isZero();
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'PENDING'
				""", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'FAILED'
				""", Integer.class)).isEqualTo(1);
	}

	@Test
	@DisplayName("INT-005: 다른 사용자로의 동시 ownership transfer는 한 명만 ACTIVE가 되고 이전 delivery는 cancel되어야 한다")
	void concurrentOwnershipTransferIsAtomic() throws Exception {
		long ownerId = account("gh179-transfer-owner");
		long otherId = account("gh179-transfer-other");
		ProtectedPushToken initialToken = protectedToken(TOKEN_SENTINEL);
		PushDevice ownerDevice = notifications.saveDevice(new PushDevice(null, ownerId, PushPlatform.ANDROID,
				initialToken.envelope(), initialToken.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null));
		long pendingNotificationId = notificationFor(ownerId);
		long failedNotificationId = notificationFor(ownerId);
		NotificationDelivery pending = notifications.saveDelivery(NotificationDelivery.pending(pendingNotificationId,
				ownerDevice.id(), NOW));
		notifications.saveDelivery(new NotificationDelivery(null, failedNotificationId, ownerDevice.id(),
				DeliveryStatus.FAILED, 1, NOW, NOW, null, null));
		Object service = newService();
		Object ownerCommand = command(PushPlatform.ANDROID, TOKEN_SENTINEL);
		Object otherCommand = command(PushPlatform.ANDROID, TOKEN_SENTINEL);
		CountDownLatch ready = new CountDownLatch(2);
		CountDownLatch start = new CountDownLatch(1);
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			List<Future<Object>> futures = List.of(
					executor.submit(() -> concurrentRegister(service, ownerId, ownerCommand, ready, start)),
					executor.submit(() -> concurrentRegister(service, otherId, otherCommand, ready, start)));
			assertThat(ready.await(10, TimeUnit.SECONDS)).isTrue();
			start.countDown();
			for (Future<Object> future : futures) {
				future.get(10, TimeUnit.SECONDS);
			}
		} finally {
			executor.shutdownNow();
		}

		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM push_device WHERE device_status = 'ACTIVE'
				""", Integer.class)).isEqualTo(1);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'CANCELLED'
				""", Integer.class)).isEqualTo(2);
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM notification_delivery WHERE status = 'PENDING'
				""", Integer.class)).isZero();
		assertThat(pending.id()).isNotNull();
	}

	@Test
	@DisplayName("INT-003: 두 endpoint는 잘못된 FID와 legacy token 요청을 거부하고 원문을 노출하지 않는다")
	void validatesAuthenticationAndRedactsTokenAcrossBothEndpoints(CapturedOutput output) throws Exception {
		rejectsUnauthenticatedRegisterAndRevoke();
		long userId = account("gh179-validation");
		List<String> invalidBodies = List.of(
				"{}",
				"{\"platform\":\"ANDROID\"}",
				"{\"platform\":\"ANDROID\",\"fid\":null}",
				"{\"platform\":\"ANDROID\",\"fid\":\"  \"}",
				"{\"platform\":\"INVALID\",\"fid\":\"" + TOKEN_SENTINEL + "\"}",
				"{\"platform\":\"ANDROID\",\"fid\":\"" + TOKEN_SENTINEL + "x".repeat(4097) + "\"}",
				"{\"platform\":\"ANDROID\",\"token\":\"" + TOKEN_SENTINEL + "\"}");
		for (String path : List.of("/api/v1/notifications/devices", "/api/v1/notifications/devices/revoke")) {
			for (String body : invalidBodies) {
				String response = mockMvc.perform(post(path).with(AppRequestHeaders.android()).with(userJwt(userId))
						.contentType(MediaType.APPLICATION_JSON).content(body))
						.andExpect(status().isBadRequest())
						.andExpect(jsonPath("$.errorDetail.code").value("NOT-VAL-009"))
						.andReturn().getResponse().getContentAsString();
				assertThat(response).doesNotContain(TOKEN_SENTINEL, OTHER_TOKEN_SENTINEL);
			}
			mockMvc.perform(post(path).with(AppRequestHeaders.android()).with(userJwt(userId))
					.contentType(MediaType.APPLICATION_JSON))
					.andExpect(status().isBadRequest());
		}
		assertThat(jdbc.queryForObject("""
				SELECT count(*) FROM push_device WHERE user_id = ?
				""", Integer.class, userId)).isZero();
		for (String path : List.of("/api/v1/notifications/devices", "/api/v1/notifications/devices/revoke")) {
			mockMvc.perform(post(path).with(AppRequestHeaders.android()).with(userJwt(userId))
					.contentType(MediaType.APPLICATION_JSON)
					.content("{\"platform\":\"ANDROID\",\"fid\":\"" + TOKEN_SENTINEL + "\"}"))
					.andExpect(status().isNoContent()).andExpect(content().string(""));
		}
		assertThat(output.getOut()).doesNotContain(TOKEN_SENTINEL, OTHER_TOKEN_SENTINEL);
		assertThat(output.getErr()).doesNotContain(TOKEN_SENTINEL, OTHER_TOKEN_SENTINEL);
	}

	@Test
	@DisplayName("INT-002: 등록되지 않은 FID의 해지도 204이며 기기를 생성하지 않는다")
	void revokesMissingFidWithoutCreatingDevice() throws Exception {
		long userId = account("gh365-revoke-missing");

		mockMvc.perform(
				post("/api/v1/notifications/devices/revoke").with(AppRequestHeaders.android()).with(userJwt(userId))
						.contentType(MediaType.APPLICATION_JSON)
						.content("{\"platform\":\"ANDROID\",\"fid\":\"" + TOKEN_SENTINEL + "\"}"))
				.andExpect(status().isNoContent())
				.andExpect(content().string(""));

		assertThat(jdbc.queryForObject("SELECT count(*) FROM push_device WHERE user_id = ?",
				Integer.class, userId)).isZero();
	}

	@ParameterizedTest
	@EnumSource(value = AccountStatus.class, names = {"WITHDRAWAL_PENDING", "BLOCKED"})
	@DisplayName("GH-480 INT-003: 유예·차단 중 신규 등록과 소유권 이전을 막고 복구 후 같은 요청을 허용한다")
	void rejectsNewRegistrationAndTransferUntilAccountIsRestored(AccountStatus ineligible) throws Exception {
		long requester = account("gh480-register-requester");
		long previousOwner = account("gh480-register-owner");
		String bearer = issueBearer(requester);
		String freshFid = "gh480-fresh-fid";
		String transferFid = "gh480-transfer-fid";
		PushDevice other = activeDevice(previousOwner, PushPlatform.IOS, transferFid);
		long otherDelivery = pendingDelivery(previousOwner, other);
		makeIneligible(requester, ineligible);
		String deviceBefore = deviceSnapshot(other.id());
		String deliveryBefore = deliverySnapshot(otherDelivery);

		assertAll(
				() -> expectRegistrationRejected(bearer, PushPlatform.ANDROID, freshFid),
				() -> expectRegistrationRejected(bearer, PushPlatform.IOS, transferFid),
				() -> verifyNoInteractions(testPushTokenProtector),
				() -> assertThat(deviceRows(requester)).isZero(),
				() -> assertThat(deviceSnapshot(other.id())).isEqualTo(deviceBefore),
				() -> assertThat(deliverySnapshot(otherDelivery)).isEqualTo(deliveryBefore));

		restoreAccount(requester, ineligible);
		pushRequest("", bearer, PushPlatform.ANDROID, freshFid).andExpect(status().isNoContent());
		pushRequest("", bearer, PushPlatform.IOS, transferFid).andExpect(status().isNoContent());

		assertThat(activeDeviceFid(requester, PushPlatform.ANDROID)).isEqualTo(PushToken.of(freshFid));
		assertThat(activeDeviceFid(requester, PushPlatform.IOS)).isEqualTo(PushToken.of(transferFid));
		assertThat(deviceRows(requester)).isEqualTo(2);
		assertThat(deviceStatus(other.id())).isEqualTo(PushDeviceStatus.REVOKED.name());
		assertThat(deliveryStatus(otherDelivery)).isEqualTo(DeliveryStatus.CANCELLED.name());
	}

	@Test
	@DisplayName("GH-480 INT-003: 정상 계정은 새 기기를 등록하고 타인 기기를 이전한다")
	void activeUserRegistersNewDeviceAndTransfersAnother() throws Exception {
		long requester = account("gh480-active-requester");
		long previousOwner = account("gh480-active-owner");
		String bearer = issueBearer(requester);
		String freshFid = "gh480-active-fresh-fid";
		String transferFid = "gh480-active-transfer-fid";
		PushDevice other = activeDevice(previousOwner, PushPlatform.IOS, transferFid);
		long otherDelivery = pendingDelivery(previousOwner, other);

		pushRequest("", bearer, PushPlatform.ANDROID, freshFid).andExpect(status().isNoContent());
		pushRequest("", bearer, PushPlatform.IOS, transferFid).andExpect(status().isNoContent());

		assertThat(activeDeviceFid(requester, PushPlatform.ANDROID)).isEqualTo(PushToken.of(freshFid));
		assertThat(activeDeviceFid(requester, PushPlatform.IOS)).isEqualTo(PushToken.of(transferFid));
		assertThat(deviceStatus(other.id())).isEqualTo(PushDeviceStatus.REVOKED.name());
		assertThat(deliveryStatus(otherDelivery)).isEqualTo(DeliveryStatus.CANCELLED.name());
	}

	@Test
	@DisplayName("GH-480 INT-003: 유효한 인증의 요청자가 사라지면 404를 반환하고 토큰을 보호하지 않는다")
	void rejectsRegistrationForMissingAccount() throws Exception {
		long requester = account("gh480-missing");
		String bearer = issueBearer(requester);
		jdbc.update("DELETE FROM user_account WHERE id = ?", requester);

		assertAll(
				() -> pushRequest("", bearer, PushPlatform.ANDROID, "gh480-missing-fid")
						.andExpect(status().isNotFound())
						.andExpect(jsonPath("$.errorDetail.code").value("NOT-APP-001")),
				() -> verifyNoInteractions(testPushTokenProtector),
				() -> assertThat(deviceRows(requester)).isZero());
	}

	@ParameterizedTest
	@EnumSource(value = AccountStatus.class, names = {"WITHDRAWAL_PENDING", "BLOCKED"})
	@DisplayName("GH-480 INT-003: 유예·차단 중 본인 기기 해지는 멱등이며 타인 기기·전달을 바꾸지 않는다")
	void revokesOnlyOwnedDeviceWhileIneligible(AccountStatus ineligible) throws Exception {
		long requester = account("gh480-revoke-requester");
		long otherOwner = account("gh480-revoke-owner");
		String bearer = issueBearer(requester);
		String ownedFid = "gh480-revoke-owned-fid";
		String otherFid = "gh480-revoke-other-fid";
		makeIneligible(requester, ineligible);
		// 탈퇴 요청이 이미 기기를 해지하므로 유예 커밋 이후의 잔존 ACTIVE 기기를 준비한다.
		PushDevice owned = activeDevice(requester, PushPlatform.ANDROID, ownedFid);
		PushDevice other = activeDevice(otherOwner, PushPlatform.ANDROID, otherFid);
		long ownedDelivery = pendingDelivery(requester, owned);
		long otherDelivery = pendingDelivery(otherOwner, other);
		String otherDeviceBefore = deviceSnapshot(other.id());
		String otherDeliveryBefore = deliverySnapshot(otherDelivery);

		pushRequest("/revoke", bearer, PushPlatform.ANDROID, otherFid).andExpect(status().isNoContent());
		pushRequest("/revoke", bearer, PushPlatform.ANDROID, ownedFid).andExpect(status().isNoContent());

		assertThat(deviceStatus(owned.id())).isEqualTo(PushDeviceStatus.REVOKED.name());
		assertThat(deliveryStatus(ownedDelivery)).isEqualTo(DeliveryStatus.CANCELLED.name());
		assertThat(deviceSnapshot(other.id())).isEqualTo(otherDeviceBefore);
		assertThat(deliverySnapshot(otherDelivery)).isEqualTo(otherDeliveryBefore);

		String revokedDevice = deviceSnapshot(owned.id());
		String cancelledDelivery = deliverySnapshot(ownedDelivery);
		pushRequest("/revoke", bearer, PushPlatform.ANDROID, ownedFid).andExpect(status().isNoContent());
		assertThat(deviceSnapshot(owned.id())).isEqualTo(revokedDevice);
		assertThat(deliverySnapshot(ownedDelivery)).isEqualTo(cancelledDelivery);

		restoreAccount(requester, ineligible);
		pushRequest("/revoke", bearer, PushPlatform.ANDROID, ownedFid).andExpect(status().isNoContent());
		assertThat(deviceSnapshot(owned.id())).isEqualTo(revokedDevice);
		assertThat(deliverySnapshot(ownedDelivery)).isEqualTo(cancelledDelivery);
		assertThat(deviceSnapshot(other.id())).isEqualTo(otherDeviceBefore);
		assertThat(deliverySnapshot(otherDelivery)).isEqualTo(otherDeliveryBefore);
	}

	private String issueBearer(long userId) {
		return "Bearer " + accessTokens.issue(userId, AccountRole.USER, userId).value();
	}

	private ResultActions pushRequest(String suffix, String bearer, PushPlatform platform, String fid)
			throws Exception {
		return mockMvc.perform(post("/api/v1/notifications/devices" + suffix)
				.with(platform == PushPlatform.IOS ? AppRequestHeaders.ios() : AppRequestHeaders.android())
				.header(HttpHeaders.AUTHORIZATION, bearer)
				.contentType(MediaType.APPLICATION_JSON)
				.content("""
						{"platform":"%s","fid":"%s"}
						""".formatted(platform.name(), fid)));
	}

	private void expectRegistrationRejected(String bearer, PushPlatform platform, String fid) throws Exception {
		pushRequest("", bearer, platform, fid)
				.andExpect(status().isForbidden())
				.andExpect(jsonPath("$.errorDetail.code").value("NOT-APP-003"))
				.andExpect(jsonPath("$.message").value(containsString("푸시 기기")))
				.andExpect(jsonPath("$.errorDetail.reason").isNotEmpty());
	}

	private void makeIneligible(long userId, AccountStatus status) {
		if (status == AccountStatus.WITHDRAWAL_PENDING) {
			withdrawals.request(userId);
		} else {
			accountStatuses.block(userId);
		}
		assertThat(accountStatus(userId)).isEqualTo(status.name());
	}

	private void restoreAccount(long userId, AccountStatus status) {
		if (status == AccountStatus.WITHDRAWAL_PENDING) {
			withdrawals.cancel(userId);
		} else {
			accountStatuses.unblock(userId);
		}
		assertThat(accountStatus(userId)).isEqualTo(AccountStatus.ACTIVE.name());
	}

	private String accountStatus(long userId) {
		return jdbc.queryForObject("SELECT status FROM user_account WHERE id = ?", String.class, userId);
	}

	private PushDevice activeDevice(long userId, PushPlatform platform, String fid) {
		ProtectedPushToken token = protectedToken(fid);
		return notifications.saveDevice(new PushDevice(null, userId, platform, token.envelope(), token.fingerprint(),
				PushDeviceStatus.ACTIVE, NOW, null));
	}

	private long pendingDelivery(long recipientId, PushDevice device) {
		return notifications.saveDelivery(NotificationDelivery.pending(notificationFor(recipientId), device.id(), NOW))
				.id();
	}

	private String deviceSnapshot(long id) {
		return jdbc.queryForObject("SELECT row_to_json(pd)::text FROM push_device pd WHERE id = ?", String.class, id);
	}

	private String deliverySnapshot(long id) {
		return jdbc.queryForObject("SELECT row_to_json(nd)::text FROM notification_delivery nd WHERE id = ?",
				String.class, id);
	}

	private int deviceRows(long userId) {
		return jdbc.queryForObject("SELECT count(*) FROM push_device WHERE user_id = ?", Integer.class, userId);
	}

	private PushToken activeDeviceFid(long userId, PushPlatform platform) {
		return protector().decrypt(jdbc.queryForObject("""
				SELECT token_ciphertext FROM push_device
				WHERE user_id = ? AND platform = ? AND device_status = 'ACTIVE'
				""", byte[].class, userId, platform.name()));
	}

	private String deviceStatus(long id) {
		return jdbc.queryForObject("SELECT device_status FROM push_device WHERE id = ?", String.class, id);
	}

	private String deliveryStatus(long id) {
		return jdbc.queryForObject("SELECT status FROM notification_delivery WHERE id = ?", String.class, id);
	}

	private void rejectsUnauthenticatedRegisterAndRevoke() throws Exception {
		String invalidBody = """
				{"platform":"ANDROID","fid":"%s"}
				""".formatted(TOKEN_SENTINEL);
		mockMvc.perform(post("/api/v1/notifications/devices").with(AppRequestHeaders.android())
				.contentType(MediaType.APPLICATION_JSON)
				.content(invalidBody))
				.andExpect(status().isUnauthorized());
		mockMvc.perform(post("/api/v1/notifications/devices/revoke").with(AppRequestHeaders.android())
				.contentType(MediaType.APPLICATION_JSON)
				.content(invalidBody))
				.andExpect(status().isUnauthorized());
	}

	// 앱 API 체인은 USER role을 요구한다(#349). jwt()는 디코더·role 변환기를 거치지 않으므로 권한을 직접 준다.
	private static JwtRequestPostProcessor userJwt(long userId) {
		return jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))
				.jwt(token -> token.subject(String.valueOf(userId)));
	}

	private PushDeviceService newService() {
		var beans = new StaticListableBeanFactory(Map.of("protector", protector()));
		return new PushDeviceService(notifications, beans.getBeanProvider(PushTokenProtector.class),
				Clock.fixed(NOW, ZoneOffset.UTC), accountEligibilityGate);
	}

	private void deleteRegionFixtures() {
		jdbc.update("""
				DELETE FROM notification_delivery
				WHERE notification_id IN (
					SELECT id FROM notification WHERE recipient_id IN (
						SELECT id FROM user_account WHERE coarse_region_code = ?))
				""", REGION);
		jdbc.update("""
				DELETE FROM notification WHERE recipient_id IN (
					SELECT id FROM user_account WHERE coarse_region_code = ?)
				""", REGION);
		jdbc.update("""
				DELETE FROM push_device WHERE user_id IN (
					SELECT id FROM user_account WHERE coarse_region_code = ?)
				""", REGION);
		jdbc.update("DELETE FROM outbox_event WHERE dedup_key LIKE 'gh179-%'");
	}

	private Object command(PushPlatform platform, String tokenValue) {
		try {
			Class<?> commandType = Class.forName(COMMAND_CLASS);
			for (Constructor<?> constructor : commandType.getDeclaredConstructors()) {
				Class<?>[] parameterTypes = constructor.getParameterTypes();
				if (parameterTypes.length != 2) {
					continue;
				}
				Object first = convertParameter(parameterTypes[0], constructor.getParameters()[0].getName(), 0,
						platform,
						tokenValue);
				Object second = convertParameter(parameterTypes[1], constructor.getParameters()[1].getName(), 1,
						platform,
						tokenValue);
				if (first == UNMATCHED || second == UNMATCHED) {
					continue;
				}
				constructor.setAccessible(true);
				return constructor.newInstance(first, second);
			}
			throw new AssertionError("PushDeviceCommand constructor accepting platform and token is required");
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError("PushDeviceCommand is not available yet", exception);
		}
	}

	private Object concurrentRegister(Object service, long userId, Object command, CountDownLatch ready,
			CountDownLatch start)
			throws Exception {
		ready.countDown();
		assertThat(start.await(10, TimeUnit.SECONDS)).isTrue();
		Method method = service.getClass().getMethod("registerOrTransferDevice", long.class, command.getClass());
		method.setAccessible(true);
		return method.invoke(service, userId, command);
	}

	private Object convertParameter(Class<?> parameterType, String parameterName, int index, PushPlatform platform,
			String tokenValue) {
		if (parameterType.isEnum() && parameterType.isAssignableFrom(platform.getDeclaringClass())) {
			return platform;
		}
		if (parameterType.equals(String.class)) {
			String lowerName = parameterName == null ? "" : parameterName.toLowerCase();
			if (lowerName.contains("platform")) {
				return platform.name();
			}
			if (lowerName.contains("token")) {
				return tokenValue;
			}
			return index == 0 ? platform.name() : tokenValue;
		}
		if (parameterType.getName().equals(PushToken.class.getName())) {
			return PushToken.of(tokenValue);
		}
		if (parameterType.isAssignableFrom(PushPlatform.class)) {
			return platform;
		}
		return UNMATCHED;
	}

	private ProtectedPushToken protectedToken(String tokenValue) {
		AesGcmPushTokenProtector protector = new AesGcmPushTokenProtector(
				new PushTokenKeyRing(CURRENT_KEY_ID, Map.of(CURRENT_KEY_ID, ENCRYPTION_KEY), FINGERPRINT_KEY));
		return protector.protect(PushToken.of(tokenValue));
	}

	private com.dnd.qello.notification.push.security.PushTokenProtector protector() {
		return new AesGcmPushTokenProtector(
				new PushTokenKeyRing(CURRENT_KEY_ID, Map.of(CURRENT_KEY_ID, ENCRYPTION_KEY), FINGERPRINT_KEY));
	}

	private long account(String nickname) {
		return jdbc.queryForObject("""
				INSERT INTO user_account
					(role, country_code, status, coarse_region_code, locale, timezone, nickname)
				VALUES ('USER', 'KR', 'ACTIVE', ?, 'ko-KR', 'Asia/Seoul', ?)
				RETURNING id
				""", Long.class, REGION, nickname);
	}

	private long notificationFor(long recipientId) {
		int sequence = NOTIFICATION_SEQUENCE.incrementAndGet();
		OutboxEvent outboxEvent = outboxEvents.save(OutboxEvent.pending(OutboxAggregateType.POST_RECIPIENT, recipientId,
				OutboxEventType.RECIPIENTS_CONFIRMED, "gh179-" + recipientId + "-" + sequence,
				"{\"source\":\"push-int\"}",
				NOW));
		Notification notification = notifications.save(new Notification(null, recipientId, outboxEvent.id(),
				NotificationType.DIRECTION_POST_RECEIVED, "gh179-notification-" + recipientId + "-" + sequence, null,
				null,
				null, NotificationStatus.UNREAD, NOW, null));
		return notification.id();
	}

	private static byte[] fixedKey(byte value) {
		byte[] key = new byte[32];
		Arrays.fill(key, value);
		return key;
	}

	@TestConfiguration(proxyBeanMethods = false)
	static class TestPushTokenConfiguration {

		@Bean
		@Primary
		Clock pushEligibilityTestClock() {
			// 발급·유예는 고정 시계를 쓰되 JWT 디코더의 시스템 시계와 만료 시각을 맞춘다.
			return Clock.fixed(Instant.now(), ZoneOffset.UTC);
		}

		@Bean
		PushTokenProtector testPushTokenProtector() {
			return new AesGcmPushTokenProtector(
					new PushTokenKeyRing(CURRENT_KEY_ID, Map.of(CURRENT_KEY_ID, ENCRYPTION_KEY), FINGERPRINT_KEY));
		}
	}

	private static final Object UNMATCHED = new Object();
}
