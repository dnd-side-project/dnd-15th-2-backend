/*
 * Created at: 2026-08-07T20:52:09+09:00
 * Source scenario: TEST-PLAN-GH-73-DEVICE-REGISTRATION-UNIT-001 through UNIT-004,
 * TEST-PLAN-GH-88-COUNTRY-ONBOARDING-UNIT-001 through UNIT-005,
 * TEST-PLAN-GH-312-COUNTRY-ONLY-REGISTRATION-UNIT-001 through UNIT-003,
 * TEST-PLAN-GH-317-NICKNAME-INVISIBLE-CHARS-UNIT-009
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-UNIT-001 through UNIT-003
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-004
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-005
 * Source scenario: TEST-PLAN-GH-449-AGE-CONFIRMATION-UNIT-001 through UNIT-002 (added 2026-12-24T21:03:58+09:00)
 *
 * import 수가 많아 클래스 선언 위에 두면 정책 검사 범위(첫 30줄)를 벗어나므로 여기에 배치.
 */
package com.dnd.qello.auth.service;

import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.transaction.PlatformTransactionManager;

import com.dnd.qello.account.config.NicknameChangeProperties;
import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.account.service.AccountEligibilityGate;
import com.dnd.qello.account.service.NicknameRegistrationService;
import com.dnd.qello.auth.domain.DeviceCredential;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.auth.domain.SecretHash;
import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.repository.DeviceCredentialRepository;
import com.dnd.qello.auth.security.DeviceSecretGenerator;
import com.dnd.qello.auth.security.DeviceSecretHasher;
import com.dnd.qello.auth.terms.SignupTerms;
import com.dnd.qello.auth.terms.TermsAgreement;
import com.dnd.qello.auth.terms.TermsAgreement.Type;
import com.dnd.qello.auth.terms.TermsConsentHistory;
import com.dnd.qello.auth.token.AccessTokenIssuer;
import com.dnd.qello.auth.token.AccessTokenProperties;
import com.dnd.qello.common.ratelimit.RateLimitPolicy;
import com.dnd.qello.direction.consent.LocationConsent;
import com.dnd.qello.direction.consent.LocationConsentAction;
import com.dnd.qello.direction.consent.LocationConsentRepository;
import com.dnd.qello.direction.consent.LocationConsentService;
import com.dnd.qello.direction.gate.LocationCollectionGate;
import com.dnd.qello.direction.gate.LocationCollectionGateProperties;
import com.dnd.qello.direction.repository.ActiveUserPresenceRepository;
import com.dnd.qello.filtering.moderation.ModerationLanguage;
import com.dnd.qello.filtering.moderation.NicknameModerationChecker;
import com.dnd.qello.filtering.moderation.NicknameModerationOutcome;
import com.dnd.qello.filtering.moderation.NicknameModerationOutcome.Reason;
import com.dnd.qello.terms.TermsProperties;
import com.dnd.qello.terms.TermsRevision;
import com.nimbusds.jose.jwk.source.ImmutableSecret;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class DeviceRegistrationServiceTest {

	private static final Instant NOW = Instant.parse("2026-08-07T09:00:00Z");
	private static final String SECRET = "test-only-access-token-signing-key-32-bytes-min";
	private static final String ZWSP = Character.toString(0x200B);
	private static final List<TermsAgreement> AGREEMENTS = List.of(
			new TermsAgreement(Type.LOCATION, "location-v3"), new TermsAgreement(Type.PRIVACY, "privacy-v2"),
			new TermsAgreement(Type.SERVICE, "service-v1"));

	private FakeAccountRepository accountRepository;
	private FakeDeviceCredentialRepository credentialRepository;
	private ConfigurableNicknameModerationChecker moderationChecker;
	private DeviceRegistrationService service;
	private TermsConsentHistory history;
	private LocationConsentService location;

	@BeforeEach
	void setUp() {
		accountRepository = new FakeAccountRepository();
		credentialRepository = new FakeDeviceCredentialRepository();
		moderationChecker = new ConfigurableNicknameModerationChecker(NicknameModerationOutcome.allowed());
		history = mock(TermsConsentHistory.class);
		location = mock(LocationConsentService.class);
		service = serviceFor("service-v1", "privacy-v2", "location-v3");
	}

	private DeviceRegistrationService serviceFor(String serviceVersion, String privacyVersion, String locationVersion) {
		return serviceFor(new TermsProperties(published(serviceVersion), published(privacyVersion),
				published(locationVersion)), Clock.fixed(NOW, ZoneOffset.UTC), location);
	}

	private DeviceRegistrationService serviceFor(TermsProperties terms, Clock clock,
			LocationConsentService locationService) {
		return serviceFor(new SignupTerms(terms), clock, locationService);
	}

	private DeviceRegistrationService serviceFor(SignupTerms signupTerms, Clock clock,
			LocationConsentService locationService) {
		SecretKeySpec key = new SecretKeySpec(SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
		JwtEncoder jwtEncoder = new NimbusJwtEncoder(new ImmutableSecret<>(key));
		AccessTokenIssuer accessTokenIssuer = new AccessTokenIssuer(
				jwtEncoder,
				new AccessTokenProperties("qello", "qello-app", 1800, SECRET),
				Clock.fixed(NOW, ZoneOffset.UTC));

		return new DeviceRegistrationService(
				accountRepository,
				new FakeCountryCatalogRepository(),
				credentialRepository,
				new NicknameRegistrationService(
						accountRepository,
						moderationChecker,
						new NicknameChangeProperties(Duration.ofDays(30), new RateLimitPolicy(10, Duration.ofDays(1))),
						mock(PlatformTransactionManager.class),
						Clock.fixed(NOW, ZoneOffset.UTC),
						new AccountEligibilityGate(accountRepository)),
				new DeviceSecretGenerator(),
				new DeviceSecretHasher(),
				accessTokenIssuer,
				clock,
				signupTerms,
				history, locationService);
	}

	private static List<TermsRevision> published(String version) {
		return List.of(new TermsRevision(version, NOW.minusSeconds(60), null, false));
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(booleans = false)
	@DisplayName("만 14세 이상 확인이 null 또는 false면 약관·닉네임 검사와 저장 전에 거부한다")
	void rejectsMissingAgeConfirmationBeforeSignupChecks(Boolean confirmed) {
		SignupTerms signupTerms = mock(SignupTerms.class);
		var registration = serviceFor(signupTerms, Clock.fixed(NOW, ZoneOffset.UTC), location);

		assertThatThrownBy(() -> registration.register(
				"age-unconfirmed", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람", confirmed, AGREEMENTS))
				.isInstanceOfSatisfying(AuthException.class, failure -> {
					assertThat(failure.getErrorCode().code()).isEqualTo("AUT-VAL-009");
					assertThat(failure.getField()).isEqualTo("ageOver14Confirmed");
				});
		verifyNoInteractions(signupTerms);
		assertThat(moderationChecker.callCount).isZero();
		assertNoWrites();
	}

	@Test
	@DisplayName("UNIT-001: 순서와 무관하게 종류별 서버 버전과 기록 시각이 올바른 원장으로 전달된다")
	void recordsConsentsForNewAccount() {
		long user = register("terms-unit", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", null).userId();

		verify(history).append(user, Type.SERVICE, "service-v1", NOW);
		verify(history).append(user, Type.PRIVACY, "privacy-v2", NOW);
		verify(location).consentAt(user, "location-v3", NOW);
	}

	@Test
	@DisplayName("UNIT-004: 검사 중 세 약관이 전환되어도 동의와 만 14세 이상 확인을 요청 시작 시각으로 기록한다")
	void keepsOneInstantAcrossSignup() {
		Instant boundary = NOW.plusSeconds(1);
		TermsProperties terms = new TermsProperties(revisions("service-v1", boundary),
				revisions("privacy-v2", boundary), revisions("location-v3", boundary));
		AtomicReference<Instant> time = new AtomicReference<>(NOW);
		Clock clock = mock(Clock.class);
		when(clock.instant()).thenAnswer(ignored -> time.get());
		moderationChecker.onCheck = () -> time.set(boundary.plusSeconds(1));
		LocationConsentRepository events = mock(LocationConsentRepository.class);
		when(events.append(any())).thenAnswer(call -> call.getArgument(0));
		var locationService = new LocationConsentService(events, accountRepository, accountRepository::findById,
				mock(ActiveUserPresenceRepository.class), terms,
				new LocationCollectionGate(new LocationCollectionGateProperties(true, null), new StandardEnvironment()),
				clock);
		service = serviceFor(terms, clock, locationService);

		long user = register("terms-crossing", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람").userId();

		assertThat(time.get()).isAfter(boundary);
		assertThat(accountRepository.findById(user).orElseThrow().getAgeOver14ConfirmedAt()).isEqualTo(NOW);
		assertThat(credentialRepository.findActiveByInstallationId("terms-crossing").orElseThrow().getCreatedAt())
				.isEqualTo(NOW);
		verify(history).append(user, Type.SERVICE, "service-v1", NOW);
		verify(history).append(user, Type.PRIVACY, "privacy-v2", NOW);
		ArgumentCaptor<LocationConsent> event = ArgumentCaptor.forClass(LocationConsent.class);
		verify(events).append(event.capture());
		assertThat(event.getValue()).isEqualTo(
				new LocationConsent(null, user, "location-v3", LocationConsentAction.CONSENT, NOW));
		verify(clock).instant();
	}

	private static List<TermsRevision> revisions(String version, Instant boundary) {
		return List.of(new TermsRevision(version, NOW.minusSeconds(60), null, false),
				new TermsRevision(version + "-next", boundary, null, false));
	}

	@ParameterizedTest
	@MethodSource("invalidAgreements")
	@DisplayName("UNIT-002: 누락·중복·형식 오류·구버전 동의는 어떤 저장도 수행하지 않는다")
	void rejectsInvalidAgreements(RejectedAgreement scenario) {
		assertThatThrownBy(() -> service.register(
				"terms-rejected", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", null, true, scenario.agreements()))
				.hasFieldOrPropertyWithValue("errorCode", scenario.code());
		assertNoWrites();
	}

	@ParameterizedTest
	@ValueSource(ints = {1, 100})
	@DisplayName("UNIT-002: 각 약관의 현재 버전이 1자나 100자여도 가입할 수 있다")
	void acceptsVersionBoundaries(int length) {
		String version = "v".repeat(length);
		var result = serviceFor(version, version, version).register("terms-boundary", DevicePlatform.IOS,
				"KR", "ko-KR", "Asia/Seoul", null, true,
				Arrays.stream(Type.values()).map(type -> new TermsAgreement(type, version)).toList());
		assertThat(result.userId()).isPositive();
		verify(history).append(result.userId(), Type.SERVICE, version, NOW);
	}

	@ParameterizedTest
	@MethodSource("unavailableTerms")
	@DisplayName("UNIT-005: 어느 약관이든 비어 있거나 아직 시행 전이면 가입을 거부하고 저장하지 않는다")
	void failsClosedWithoutEffectiveRevision(Type type, List<TermsRevision> unavailable) {
		var terms = new TermsProperties(type == Type.SERVICE ? unavailable : published("service-v1"),
				type == Type.PRIVACY ? unavailable : published("privacy-v2"),
				type == Type.LOCATION ? unavailable : published("location-v3"));
		var configured = serviceFor(terms, Clock.fixed(NOW, ZoneOffset.UTC), location);

		assertThatThrownBy(() -> configured.register(
				"terms-unavailable", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", null, true, AGREEMENTS))
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.SIGNUP_TERMS_UNAVAILABLE);
		assertNoWrites();
	}

	private static Stream<Arguments> unavailableTerms() {
		return Arrays.stream(Type.values()).flatMap(type -> Stream.of(Arguments.of(type, List.of()),
				Arguments.of(type, List.of(new TermsRevision("future", NOW.plusSeconds(1), null, false)))));
	}

	private static Stream<RejectedAgreement> invalidAgreements() {
		List<RejectedAgreement> cases = new ArrayList<>();
		for (int mask = 0; mask < 7; mask++) {
			List<TermsAgreement> subset = new ArrayList<>();
			for (int i = 0; i < 3; i++) {
				if ((mask & (1 << i)) != 0) {
					subset.add(AGREEMENTS.get(i));
				}
			}
			cases.add(new RejectedAgreement(subset, AuthErrorCode.INVALID_SIGNUP_AGREEMENTS));
		}
		cases.add(new RejectedAgreement(null, AuthErrorCode.INVALID_SIGNUP_AGREEMENTS));
		cases.add(new RejectedAgreement(List.of(AGREEMENTS.get(0), AGREEMENTS.get(2), AGREEMENTS.get(2)),
				AuthErrorCode.INVALID_SIGNUP_AGREEMENTS));
		cases.add(new RejectedAgreement(
				List.of(AGREEMENTS.get(0), AGREEMENTS.get(1), AGREEMENTS.get(2), AGREEMENTS.get(2)),
				AuthErrorCode.INVALID_SIGNUP_AGREEMENTS));
		cases.add(new RejectedAgreement(List.of(AGREEMENTS.get(0), AGREEMENTS.get(1), new TermsAgreement(null, "v")),
				AuthErrorCode.INVALID_SIGNUP_AGREEMENTS));
		for (int i = 0; i < AGREEMENTS.size(); i++) {
			for (String version : Arrays.asList("old", null, "", " ", "v".repeat(101), " v", "v\t")) {
				List<TermsAgreement> changed = new ArrayList<>(AGREEMENTS);
				changed.set(i, new TermsAgreement(AGREEMENTS.get(i).termsType(), version));
				cases.add(new RejectedAgreement(changed, "old".equals(version)
						? AuthErrorCode.SIGNUP_TERMS_VERSION_MISMATCH
						: AuthErrorCode.INVALID_TERMS_VERSION));
			}
		}
		return cases.stream();
	}

	private void assertNoWrites() {
		assertThat(accountRepository.accounts).isEmpty();
		assertThat(credentialRepository.byId).isEmpty();
		verifyNoInteractions(history, location);
	}

	private DeviceRegistrationResult register(String installationId, DevicePlatform platform, String country,
			String locale, String timezone, String nickname) {
		return service.register(installationId, platform, country, locale, timezone, nickname, true, AGREEMENTS);
	}

	private record RejectedAgreement(List<TermsAgreement> agreements, AuthErrorCode code) {
	}

	@Test
	@DisplayName("UNIT-013: 닉네임이 이미 존재하면 계정과 자격증명 모두 생성하지 않는다")
	void rejectsRegistrationWhenNicknameAlreadyExists() {
		register("install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람");

		assertThatThrownBy(() -> register(
				"install-b", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람"))
				.isInstanceOf(com.dnd.qello.account.error.AccountException.class);
		assertThat(accountRepository.accounts).hasSize(1);
		assertThat(credentialRepository.findActiveByInstallationId("install-b")).isEmpty();
	}

	@Test
	@DisplayName("UNIT-014: 닉네임이 null이면 중복·moderation 검사를 건너뛰고 정상 등록한다")
	void skipsNicknameChecksWhenNicknameIsNull() {
		DeviceRegistrationResult result = register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", null);

		assertThat(result.userId()).isPositive();
		assertThat(moderationChecker.callCount).isZero();
	}

	@Test
	@DisplayName("UNIT-015: moderation이 거부하면 계정과 자격증명 모두 생성하지 않는다")
	void rejectsRegistrationWhenModerationRejectsNickname() {
		moderationChecker.outcome = NicknameModerationOutcome.rejected(Reason.BLOCKED_BY_PRIMARY);

		assertThatThrownBy(() -> register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "부적절한닉네임"))
				.isInstanceOf(com.dnd.qello.account.error.AccountException.class);
		assertThat(accountRepository.accounts).isEmpty();
		assertThat(credentialRepository.byId).isEmpty();
	}

	@Test
	@DisplayName("#317 UNIT-009: 정규화하면 비는 닉네임은 REQUIRED_VALUE_MISSING이고 계정·자격증명을 만들지 않으며 moderation을 부르지 않는다")
	void rejectsRegistrationWhenNicknameBecomesEmpty() {
		assertThatThrownBy(() -> register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", ZWSP))
				.isInstanceOf(com.dnd.qello.account.error.AccountException.class)
				.hasFieldOrPropertyWithValue(
						"errorCode", com.dnd.qello.account.error.AccountErrorCode.REQUIRED_VALUE_MISSING);
		assertThat(accountRepository.accounts).isEmpty();
		assertThat(credentialRepository.byId).isEmpty();
		assertThat(moderationChecker.callCount).isZero();
	}

	@Test
	@DisplayName("#317 UNIT-009: 보이지 않는 문자가 섞인 닉네임은 정규화한 값으로 저장한다")
	void storesNormalizedNicknameOnRegistration() {
		DeviceRegistrationResult result = register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람" + ZWSP);

		assertThat(accountRepository.accounts.get(result.userId()).getNickname()).isEqualTo("바람");
	}

	@Test
	@DisplayName("등록에 성공하면 계정을 만들고 평문 시크릿과 액세스 토큰을 돌려준다")
	void registersNewDeviceAndAccount() {
		DeviceRegistrationResult result = register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람");

		assertThat(result.userId()).isPositive();
		assertThat(result.deviceSecret().value()).isNotBlank();
		assertThat(result.accessToken().value()).isNotBlank();
		assertThat(accountRepository.findById(result.userId())).isPresent();
	}

	@Test
	@DisplayName("저장된 자격증명은 요청한 installationId와 발급 시각을 그대로 갖는다")
	void storesCredentialWithRequestedInstallationId() {
		register("install-a", DevicePlatform.ANDROID, "KR", "ko-KR", "Asia/Seoul", "바람");

		DeviceCredential stored = credentialRepository.findActiveByInstallationId("install-a").orElseThrow();
		assertThat(stored.getPlatform()).isEqualTo(DevicePlatform.ANDROID);
		assertThat(stored.getCreatedAt()).isEqualTo(NOW);
	}

	@Test
	@DisplayName("이미 ACTIVE 자격증명이 있는 installationId는 재등록을 거절한다")
	void rejectsReRegistrationOfActiveInstallation() {
		register("install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람");

		assertThatThrownBy(
				() -> register("install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "다른닉네임"))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.DEVICE_ALREADY_REGISTERED);
		assertThatThrownBy(() -> service.register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", null, false, AGREEMENTS))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.DEVICE_ALREADY_REGISTERED);
	}

	@Test
	@DisplayName("저장된 자격증명에는 평문 시크릿의 해시만 남는다")
	void storesOnlyHashedSecret() {
		DeviceRegistrationResult result = register(
				"install-a", DevicePlatform.IOS, "KR", "ko-KR", "Asia/Seoul", "바람");

		DeviceCredential stored = credentialRepository.findActiveByInstallationId("install-a").orElseThrow();
		assertThat(stored.getSecretHash().value()).doesNotContain(result.deviceSecret().value());
	}

	@Test
	@DisplayName("UNIT-001: 국가 코드는 대문자로 정규화되어 국가와 기준 지역 모두에 저장된다")
	void normalizesCountryCodeBeforeAccountCreation() {
		DeviceRegistrationResult result = register(
				"install-a", DevicePlatform.IOS, "kr", "ko-KR", "Asia/Seoul", "바람");

		Account account = accountRepository.findById(result.userId()).orElseThrow();
		assertThat(account.getCountryCode()).isEqualTo("KR");
		assertThat(account.getCoarseRegionCode()).isEqualTo("KR");
	}

	@Test
	@DisplayName("국가가 없으면 계정과 자격증명을 만들지 않는다")
	void rejectsMissingCountryBeforePersistence() {
		assertThatThrownBy(() -> register(
				"install-a", DevicePlatform.IOS, null, "ko-KR", "Asia/Seoul", "바람"))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.REQUIRED_VALUE_MISSING);

		assertThat(accountRepository.accounts).isEmpty();
		assertThat(credentialRepository.byId).isEmpty();
	}

	@Test
	@DisplayName("UNIT-002: 지원하지 않는 국가는 계정과 자격증명을 만들지 않고 등록을 거절한다")
	void rejectsUnsupportedCountryBeforePersistence() {
		assertThatThrownBy(() -> register(
				"install-a", DevicePlatform.IOS, "US", "ko-KR", "Asia/Seoul", "바람"))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_COUNTRY_CODE);

		assertThat(accountRepository.accounts).isEmpty();
		assertThat(credentialRepository.byId).isEmpty();
	}

	@Test
	@DisplayName("UNIT-003: 형식이 틀리거나 공백뿐인 국가 코드는 계정과 자격증명을 만들지 않고 거절한다")
	void rejectsMalformedOrBlankCountryBeforePersistence() {
		assertThatThrownBy(() -> register(
				"install-a", DevicePlatform.IOS, "KOR", "ko-KR", "Asia/Seoul", "바람"))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_COUNTRY_CODE);
		assertThatThrownBy(() -> register(
				"install-b", DevicePlatform.IOS, "1A", "ko-KR", "Asia/Seoul", "바람"))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.INVALID_COUNTRY_CODE);
		assertThatThrownBy(() -> register(
				"install-c", DevicePlatform.IOS, "   ", "ko-KR", "Asia/Seoul", "바람"))
				.isInstanceOf(AuthException.class)
				.hasFieldOrPropertyWithValue("errorCode", AuthErrorCode.REQUIRED_VALUE_MISSING);

		assertThat(accountRepository.accounts).isEmpty();
		assertThat(credentialRepository.byId).isEmpty();
	}

	private static final class FakeAccountRepository implements AccountRepository {

		private final Map<Long, Account> accounts = new HashMap<>();
		private long nextId = 1;

		@Override
		public Account save(Account account) {
			Account saved = Account.restore(
					nextId++,
					account.getRole(),
					account.getStatus(),
					account.getCountryCode(),
					account.getCoarseRegionCode(),
					account.getLocale(),
					account.getTimezone(),
					account.getNickname(),
					account.getDeletedAt(),
					account.getWithdrawalRequestedAt(),
					account.getAgeOver14ConfirmedAt());
			accounts.put(saved.getId(), saved);
			return saved;
		}

		@Override
		public Account updateProfile(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateProfileImage(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateStatus(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Account updateDeletion(Account account) {
			throw new UnsupportedOperationException();
		}

		@Override
		public Optional<Account> findById(long id) {
			return Optional.ofNullable(accounts.get(id));
		}

		@Override
		public boolean existsActiveNickname(String nickname) {
			return accounts.values().stream()
					.anyMatch(account -> account.getNickname() != null
							&& account.getNickname().equalsIgnoreCase(nickname)
							&& account.getDeletedAt() == null);
		}

		@Override
		public List<Long> findWithdrawalDueIds(Instant requestedAtOrBefore, int limit) {
			throw new UnsupportedOperationException();
		}

	}

	private static final class ConfigurableNicknameModerationChecker implements NicknameModerationChecker {
		private NicknameModerationOutcome outcome;
		private int callCount;
		private Runnable onCheck = () -> {
		};

		private ConfigurableNicknameModerationChecker(NicknameModerationOutcome outcome) {
			this.outcome = outcome;
		}

		@Override
		public NicknameModerationOutcome check(String nickname, ModerationLanguage language) {
			callCount++;
			onCheck.run();
			return outcome;
		}
	}

	private static final class FakeCountryCatalogRepository
			implements
				com.dnd.qello.account.repository.CountryCatalogRepository {

		@Override
		public boolean existsCountry(String countryCode) {
			return "KR".equals(countryCode);
		}

	}

	private static final class FakeDeviceCredentialRepository implements DeviceCredentialRepository {

		private final Map<Long, DeviceCredential> byId = new HashMap<>();
		private long nextId = 1;

		@Override
		public DeviceCredential save(DeviceCredential credential) {
			DeviceCredential saved = DeviceCredential.restore(
					nextId++,
					credential.getUserId(),
					credential.getInstallationId(),
					credential.getSecretHash(),
					credential.getPlatform(),
					credential.getStatus(),
					credential.getLastUsedAt(),
					credential.getCreatedAt(),
					credential.getRevokedAt());
			byId.put(saved.getId(), saved);
			return saved;
		}

		@Override
		public DeviceCredential updateLastUsedAt(DeviceCredential credential) {
			byId.put(credential.getId(), credential);
			return credential;
		}

		@Override
		public Optional<DeviceCredential> findBySecretHash(SecretHash secretHash) {
			return byId.values().stream()
					.filter(credential -> credential.getSecretHash().equals(secretHash))
					.findFirst();
		}

		@Override
		public Optional<DeviceCredential> findActiveByInstallationId(String installationId) {
			return byId.values().stream()
					.filter(credential -> credential.getInstallationId().equals(installationId)
							&& credential.isActive())
					.findFirst();
		}

		@Override
		public int revokeAllActiveByUserId(long userId, Instant revokedAt) {
			throw new UnsupportedOperationException();
		}

	}

}
