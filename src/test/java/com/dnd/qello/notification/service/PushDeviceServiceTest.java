/**
 * Created at: 2026-08-24T20:30:00+09:00
 * Source scenario: TEST-PLAN-GH-179-PUSH-DELIVERY-UNIT-006, TEST-PLAN-GH-179-PUSH-DELIVERY-UNIT-007,
 * TEST-PLAN-GH-179-PUSH-DELIVERY-UNIT-008
 * Extended at: 2027-01-02T14:56:24+09:00
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-004
 */
package com.dnd.qello.notification.service;

import java.lang.reflect.Array;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.account.service.AccountEligibilityGate;
import com.dnd.qello.notification.domain.PushDevice;
import com.dnd.qello.notification.domain.PushDeviceStatus;
import com.dnd.qello.notification.domain.PushPlatform;
import com.dnd.qello.notification.error.NotificationErrorCode;
import com.dnd.qello.notification.error.NotificationException;
import com.dnd.qello.notification.push.security.ProtectedPushToken;
import com.dnd.qello.notification.push.security.PushToken;
import com.dnd.qello.notification.push.security.PushTokenProtector;
import com.dnd.qello.notification.repository.NotificationRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PushDeviceServiceTest {

	private static final Instant NOW = Instant.parse("2026-08-24T11:30:00Z");
	private static final long OWNER_ID = 1791L;
	private static final long OTHER_OWNER_ID = 1792L;
	private static final String TOKEN_SENTINEL = "gh179-unit-token-sentinel";
	private static final String OTHER_TOKEN_SENTINEL = "gh179-unit-token-sentinel-other";
	private static final String REGISTER_ENVELOPE_REASON = "unit-register";
	private static final String REVOKE_ENVELOPE_REASON = "unit-revoke";
	private static final String COMMAND_CLASS = "com.dnd.qello.notification.service.PushDeviceCommand";

	@Mock
	private PushTokenProtector tokenProtector;

	@Mock
	private AccountRepository accounts;

	@Test
	@DisplayName("UNIT-006: 같은 사용자의 재등록은 보호된 ciphertext와 lastSeenAt만 갱신하고 token 원문은 넘기지 않는다")
	void reRegistersSameUserWithFreshCiphertextAndLastSeenAt() throws Exception {
		givenAccount(OWNER_ID, userAccount(OWNER_ID, AccountStatus.ACTIVE));
		RepositoryProbe repository = new RepositoryProbe();
		ProtectedPushToken protectedToken = protectedToken(REGISTER_ENVELOPE_REASON);
		PushDevice stored = new PushDevice(101L, OWNER_ID, PushPlatform.ANDROID, protectedToken.envelope(),
				protectedToken.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null);
		repository.registerResults.add(stored);
		when(tokenProtector.protect(PushToken.of(TOKEN_SENTINEL))).thenReturn(protectedToken);
		Object service = newService(repository.repository);

		Object result = invoke(service, "registerOrTransferDevice", OWNER_ID,
				command(PushPlatform.ANDROID, TOKEN_SENTINEL));

		assertThat(result).isInstanceOf(PushDevice.class);
		assertThat(result).isEqualTo(stored);
		verify(tokenProtector).protect(PushToken.of(TOKEN_SENTINEL));
		verify(tokenProtector, never()).fingerprint(any(PushToken.class));
		assertThat(repository.calls).extracting(Invocation::name)
				.containsExactly("registerOrTransferDevice");
		Invocation call = repository.calls.get(0);
		assertThat(call.args()).hasSize(5);
		assertThat(call.args()[0]).isEqualTo(OWNER_ID);
		assertThat(call.args()[1]).isEqualTo("ANDROID");
		assertThat(call.args()[2]).isInstanceOf(byte[].class);
		assertThat((byte[]) call.args()[2]).isEqualTo(protectedToken.envelope());
		assertThat(call.args()[3]).isEqualTo(protectedToken.fingerprint());
		assertThat(call.args()[4]).isEqualTo(NOW);
		assertThat(call.args()[2].toString()).doesNotContain(TOKEN_SENTINEL);
	}

	@Test
	@DisplayName("UNIT-007: 다른 사용자가 같은 token을 등록하면 새 owner를 반영한 행을 돌려준다")
	void transfersSameTokenToAnotherUserWithoutRevealingPlaintext() throws Exception {
		givenAccount(OWNER_ID, userAccount(OWNER_ID, AccountStatus.ACTIVE));
		givenAccount(OTHER_OWNER_ID, userAccount(OTHER_OWNER_ID, AccountStatus.ACTIVE));
		RepositoryProbe repository = new RepositoryProbe();
		ProtectedPushToken firstProtected = protectedToken(REGISTER_ENVELOPE_REASON);
		ProtectedPushToken secondProtected = protectedToken(REVOKE_ENVELOPE_REASON);
		PushDevice firstStored = new PushDevice(201L, OWNER_ID, PushPlatform.IOS, firstProtected.envelope(),
				firstProtected.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null);
		PushDevice transferredStored = new PushDevice(202L, OTHER_OWNER_ID, PushPlatform.IOS,
				secondProtected.envelope(), secondProtected.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null);
		repository.registerResults.add(firstStored);
		repository.registerResults.add(transferredStored);
		when(tokenProtector.protect(PushToken.of(TOKEN_SENTINEL))).thenReturn(firstProtected, secondProtected);
		Object service = newService(repository.repository);
		Object command = command(PushPlatform.IOS, TOKEN_SENTINEL);

		PushDevice firstResult = (PushDevice) invoke(service, "registerOrTransferDevice", OWNER_ID, command);
		PushDevice secondResult = (PushDevice) invoke(service, "registerOrTransferDevice", OTHER_OWNER_ID, command);

		assertThat(firstResult.userId()).isEqualTo(OWNER_ID);
		assertThat(secondResult.userId()).isEqualTo(OTHER_OWNER_ID);
		assertThat(firstResult.status()).isEqualTo(PushDeviceStatus.ACTIVE);
		assertThat(secondResult.status()).isEqualTo(PushDeviceStatus.ACTIVE);
		assertThat(repository.calls).extracting(Invocation::name)
				.containsExactly("registerOrTransferDevice", "registerOrTransferDevice");
		assertThat(repository.calls.get(0).args()[0]).isEqualTo(OWNER_ID);
		assertThat(repository.calls.get(1).args()[0]).isEqualTo(OTHER_OWNER_ID);
		assertThat(repository.calls.get(0).args()[3]).isEqualTo(firstProtected.fingerprint());
		assertThat(repository.calls.get(1).args()[3]).isEqualTo(secondProtected.fingerprint());
		assertThat(repository.calls.get(0).args()[2]).isInstanceOf(byte[].class);
		assertThat(repository.calls.get(1).args()[2]).isInstanceOf(byte[].class);
		assertThat(Arrays.toString((byte[]) repository.calls.get(0).args()[2])).doesNotContain(TOKEN_SENTINEL);
		assertThat(Arrays.toString((byte[]) repository.calls.get(1).args()[2])).doesNotContain(TOKEN_SENTINEL);
	}

	@Test
	@DisplayName("UNIT-008: revoke는 본인·타인·없는·이미 해지된 token 모두 fingerprint만 쓰고 멱등하게 끝난다")
	void revokesOwnedOtherMissingAndRevokedTokensIdempotently() throws Exception {
		RepositoryProbe repository = new RepositoryProbe();
		repository.revokeResults.addAll(List.of(1, 0, 0, 0));
		when(tokenProtector.fingerprint(PushToken.of(TOKEN_SENTINEL))).thenReturn("fingerprint-owned");
		Object service = newService(repository.repository);
		Object command = command(PushPlatform.ANDROID, TOKEN_SENTINEL);

		int own = (Integer) invoke(service, "revokeOwnedDevice", OWNER_ID, command);
		int other = (Integer) invoke(service, "revokeOwnedDevice", OTHER_OWNER_ID, command);
		int missing = (Integer) invoke(service, "revokeOwnedDevice", OWNER_ID, command);
		int revoked = (Integer) invoke(service, "revokeOwnedDevice", OWNER_ID, command);

		assertThat(own).isEqualTo(1);
		assertThat(other).isZero();
		assertThat(missing).isZero();
		assertThat(revoked).isZero();
		verify(tokenProtector, times(4)).fingerprint(PushToken.of(TOKEN_SENTINEL));
		verify(tokenProtector, never()).protect(any(PushToken.class));
		assertThat(repository.calls).extracting(Invocation::name)
				.containsExactly("revokeOwnedDevice", "revokeOwnedDevice", "revokeOwnedDevice", "revokeOwnedDevice");
		assertThat(repository.calls.get(0).args()[0]).isEqualTo(OWNER_ID);
		assertThat(repository.calls.get(1).args()[0]).isEqualTo(OTHER_OWNER_ID);
		assertThat(repository.calls.get(0).args()[1]).isEqualTo("ANDROID");
		assertThat(repository.calls.get(0).args()[2]).isEqualTo("fingerprint-owned");
		assertThat(repository.calls.get(0).args()[3]).isEqualTo(NOW);
		assertThat(repository.calls.get(1).args()[2]).isEqualTo("fingerprint-owned");
		assertThat(repository.calls.get(2).args()[2]).isEqualTo("fingerprint-owned");
		assertThat(repository.calls.get(3).args()[2]).isEqualTo("fingerprint-owned");
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("ineligibleAccounts")
	@DisplayName("UNIT-004: 부적격 또는 없는 계정은 기기 보호·지문 계산·저장·이전 전에 거절한다")
	void rejectsRegistrationBeforeTokenProtectionOrPersistence(
			String state, Account requester, String expectedCode) {
		givenAccount(OWNER_ID, requester);
		RepositoryProbe repository = new RepositoryProbe();
		PushToken token = PushToken.of(TOKEN_SENTINEL);
		ProtectedPushToken protectedToken = protectedToken(REGISTER_ENVELOPE_REASON);
		// The ungated service must be able to complete the write, not fail on an
		// unstubbed dependency.
		lenient().when(tokenProtector.protect(token)).thenReturn(protectedToken);
		repository.registerResults.add(new PushDevice(301L, OWNER_ID, PushPlatform.ANDROID,
				protectedToken.envelope(), protectedToken.fingerprint(), PushDeviceStatus.ACTIVE, NOW, null));
		PushDeviceService service = newService(repository.repository);
		PushDeviceCommand command = new PushDeviceCommand(PushPlatform.ANDROID, token);

		assertAll(state,
				() -> assertThatThrownBy(() -> service.registerOrTransferDevice(OWNER_ID, command))
						.isInstanceOfSatisfying(NotificationException.class,
								exception -> assertThat(exception.getErrorCode().code()).isEqualTo(expectedCode)),
				() -> verifyNoInteractions(tokenProtector),
				() -> assertThat(repository.calls).isEmpty());
	}

	@ParameterizedTest
	@EnumSource(value = AccountStatus.class, names = {"WITHDRAWAL_PENDING", "BLOCKED"})
	@DisplayName("UNIT-004: 유예·차단 중에도 본인 기기만 해지하며 지문 계산 외 보호 작업은 하지 않는다")
	void revokesOnlyOwnedDeviceWithoutConsultingEligibility(AccountStatus status) {
		givenAccount(OWNER_ID, userAccount(OWNER_ID, status));
		RepositoryProbe repository = new RepositoryProbe();
		repository.revokeResults.addAll(List.of(1, 0));
		PushToken ownedToken = PushToken.of(TOKEN_SENTINEL);
		PushToken otherToken = PushToken.of(OTHER_TOKEN_SENTINEL);
		when(tokenProtector.fingerprint(ownedToken)).thenReturn("fingerprint-owned");
		when(tokenProtector.fingerprint(otherToken)).thenReturn("fingerprint-other");
		PushDeviceService service = newService(repository.repository);

		int owned = service.revokeOwnedDevice(OWNER_ID, new PushDeviceCommand(PushPlatform.ANDROID, ownedToken));
		int other = service.revokeOwnedDevice(OWNER_ID, new PushDeviceCommand(PushPlatform.ANDROID, otherToken));

		assertThat(owned).isEqualTo(1);
		assertThat(other).isZero();
		verify(tokenProtector).fingerprint(ownedToken);
		verify(tokenProtector).fingerprint(otherToken);
		verify(tokenProtector, never()).protect(any(PushToken.class));
		verifyNoInteractions(accounts);
		assertThat(repository.calls).extracting(Invocation::name)
				.containsExactly("revokeOwnedDevice", "revokeOwnedDevice");
		assertThat(repository.calls.get(0).args()).containsExactly(OWNER_ID, "ANDROID", "fingerprint-owned", NOW);
		assertThat(repository.calls.get(1).args()).containsExactly(OWNER_ID, "ANDROID", "fingerprint-other", NOW);
	}

	@Test
	@DisplayName("UNIT-004: 잘못된 등록 요청은 계정 조회나 토큰 처리 전에 검증한다")
	void validatesRegistrationCommandBeforeAccountLookup() {
		RepositoryProbe repository = new RepositoryProbe();
		PushDeviceService service = newService(repository.repository);

		assertThatThrownBy(() -> service.registerOrTransferDevice(OWNER_ID, null))
				.isInstanceOfSatisfying(NotificationException.class,
						exception -> assertThat(exception.getErrorCode())
								.isEqualTo(NotificationErrorCode.INVALID_PUSH_DEVICE_REQUEST));
		verifyNoInteractions(accounts, tokenProtector);
		assertThat(repository.calls).isEmpty();
	}

	private static Stream<Arguments> ineligibleAccounts() {
		Account operator = Account.restore(OWNER_ID, AccountRole.OPERATOR, AccountStatus.ACTIVE, null,
				"KR-11", "ko-KR", "Asia/Seoul", "gh480-operator", null);
		return Stream.of(
				Arguments.of("탈퇴 유예", userAccount(OWNER_ID, AccountStatus.WITHDRAWAL_PENDING), "NOT-APP-003"),
				Arguments.of("차단", userAccount(OWNER_ID, AccountStatus.BLOCKED), "NOT-APP-003"),
				Arguments.of("운영자", operator, "NOT-APP-003"),
				Arguments.of("계정 없음", null, "NOT-APP-001"));
	}

	private static Account userAccount(long userId, AccountStatus status) {
		return Account.restore(userId, AccountRole.USER, status, "KR", "KR-11", "ko-KR", "Asia/Seoul",
				"gh480-user", null, status == AccountStatus.WITHDRAWAL_PENDING ? NOW : null);
	}

	private void givenAccount(long userId, Account account) {
		lenient().when(accounts.findById(userId)).thenReturn(Optional.ofNullable(account));
	}

	private PushDeviceService newService(NotificationRepository repository) {
		var beans = new StaticListableBeanFactory(Map.of("protector", tokenProtector));
		return new PushDeviceService(repository, beans.getBeanProvider(PushTokenProtector.class),
				Clock.fixed(NOW, ZoneOffset.UTC), new AccountEligibilityGate(accounts));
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

	private Object invoke(Object service, String methodName, long userId, Object command) {
		try {
			Method method = service.getClass().getMethod(methodName, long.class, command.getClass());
			method.setAccessible(true);
			return method.invoke(service, userId, command);
		} catch (ReflectiveOperationException exception) {
			throw new AssertionError("PushDeviceService method " + methodName + " is not available yet", exception);
		}
	}

	private ProtectedPushToken protectedToken(String label) {
		byte[] envelope = (label + "-envelope").getBytes();
		return new ProtectedPushToken(envelope, label + "-fingerprint");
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

	private static final Object UNMATCHED = new Object();

	private record Invocation(String name, Object[] args) {
		Invocation {
			args = args == null ? new Object[0] : args.clone();
		}

		@Override
		public Object[] args() {
			return args.clone();
		}
	}

	private final class RepositoryProbe implements InvocationHandler {

		private final Deque<PushDevice> registerResults = new ArrayDeque<>();
		private final Deque<Integer> revokeResults = new ArrayDeque<>();
		private final List<Invocation> calls = new ArrayList<>();
		private final NotificationRepository repository = (NotificationRepository) Proxy.newProxyInstance(
				NotificationRepository.class.getClassLoader(), new Class<?>[]{NotificationRepository.class}, this);

		@Override
		public Object invoke(Object proxy, Method method, Object[] args) {
			Object[] safeArgs = args == null ? new Object[0] : args.clone();
			calls.add(new Invocation(method.getName(), safeArgs));
			return switch (method.getName()) {
				case "registerOrTransferDevice" -> poll(registerResults, "registerOrTransferDevice");
				case "revokeOwnedDevice" -> poll(revokeResults, "revokeOwnedDevice");
				default -> defaultValue(method.getReturnType());
			};
		}

		private Object poll(Deque<?> values, String methodName) {
			if (values.isEmpty()) {
				throw new AssertionError("unexpected call to " + methodName);
			}
			return values.removeFirst();
		}

		private Object defaultValue(Class<?> returnType) {
			if (returnType.equals(void.class)) {
				return null;
			}
			if (returnType.equals(boolean.class)) {
				return false;
			}
			if (returnType.equals(byte.class) || returnType.equals(short.class)
					|| returnType.equals(int.class) || returnType.equals(long.class)
					|| returnType.equals(char.class)) {
				return 0;
			}
			if (returnType.equals(float.class) || returnType.equals(double.class)) {
				return 0.0;
			}
			if (returnType.isArray()) {
				return Array.newInstance(returnType.componentType(), 0);
			}
			return null;
		}
	}
}
