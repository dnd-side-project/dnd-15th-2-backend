package com.dnd.qello.direction.consent;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;

import jakarta.annotation.PostConstruct;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountLockRepository;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.direction.error.DirectionErrorCode;
import com.dnd.qello.direction.error.DirectionException;
import com.dnd.qello.direction.gate.LocationCollectionGate;
import com.dnd.qello.direction.repository.ActiveUserPresenceRepository;
import com.dnd.qello.terms.TermsProperties;
import com.dnd.qello.terms.TermsRevision;
import com.dnd.qello.terms.TermsSchedule;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LocationConsentService {

	private final LocationConsentRepository repository;
	private final AccountRepository accountRepository;
	private final AccountLockRepository accountLockRepository;
	private final ActiveUserPresenceRepository presenceRepository;
	private final TermsProperties properties;
	private final LocationCollectionGate locationCollectionGate;
	private final Clock clock;

	@PostConstruct
	void validateConfiguration() {
		if (locationCollectionGate.isEnabled()) {
			requireCurrentVersion(properties.locationSchedule(), clock.instant());
		}
	}

	@Transactional
	public CurrentConsent consent(long userId, String termsVersion) {
		requireActiveUser(accountLockRepository.findByIdForUpdate(userId));
		return consentLocked(userId, termsVersion, clock.instant());
	}

	@Transactional
	public CurrentConsent consentAt(long userId, String termsVersion, Instant at) {
		requireActiveUser(accountLockRepository.findByIdForUpdate(userId));
		return consentLocked(userId, termsVersion, at);
	}

	private CurrentConsent consentLocked(long userId, String termsVersion, Instant at) {
		TermsSchedule schedule = properties.locationSchedule();
		String currentVersion = requireCurrentVersion(schedule, at);
		if (termsVersion == null || termsVersion.isBlank() || termsVersion.length() > 100
				|| !termsVersion.equals(termsVersion.strip())) {
			throw new DirectionException(DirectionErrorCode.INVALID_TEXT, "termsVersion", "약관 버전 형식이 올바르지 않습니다");
		}
		if (!currentVersion.equals(termsVersion)) {
			throw new DirectionException(DirectionErrorCode.LOCATION_CONSENT_VERSION_MISMATCH, "termsVersion",
					"현재 약관 버전으로 동의해야 합니다");
		}
		// 같은 계정의 최초 요청도 직렬화하며 잠금 뒤 새 statement로 최신 이력을 읽는다.
		repository.findLatestByUserId(userId);
		LocationConsent saved = repository.append(
				new LocationConsent(null, userId, termsVersion, LocationConsentAction.CONSENT, at));
		return state(Optional.of(saved), schedule, at);
	}

	@Transactional
	public CurrentConsent withdraw(long userId) {
		requireActiveUser(accountLockRepository.findByIdForUpdate(userId));
		Instant now = clock.instant();
		TermsSchedule schedule = properties.locationSchedule();
		Optional<LocationConsent> latest = repository.findLatestByUserId(userId);
		String version = latest.map(LocationConsent::termsVersion)
				.orElseGet(() -> requireCurrentVersion(schedule, now));
		LocationConsent saved = repository.append(
				new LocationConsent(null, userId, version, LocationConsentAction.WITHDRAW, now));
		presenceRepository.deleteByUserId(userId);
		return state(Optional.of(saved), schedule, now);
	}

	public CurrentConsent current(long userId) {
		requireActiveUser(accountRepository.findById(userId));
		Instant now = clock.instant();
		return state(repository.findLatestByUserId(userId), properties.locationSchedule(), now);
	}

	public void ensureConsented(long userId) {
		Instant now = clock.instant();
		TermsSchedule schedule = properties.locationSchedule();
		if (repository.findLatestByUserId(userId)
				.filter(consent -> isConsented(consent, schedule, now)).isEmpty()) {
			throw new DirectionException(DirectionErrorCode.LOCATION_CONSENT_REQUIRED, null,
					"현재 약관에 대한 위치정보 이용 동의가 필요합니다");
		}
	}

	private CurrentConsent state(Optional<LocationConsent> latest, TermsSchedule schedule, Instant now) {
		return new CurrentConsent(schedule.currentAt(now).map(TermsRevision::version).orElse(null),
				latest.filter(consent -> isConsented(consent, schedule, now)).isPresent(),
				latest.map(LocationConsent::action).orElse(null),
				latest.map(LocationConsent::termsVersion).orElse(null),
				latest.map(LocationConsent::recordedAt).orElse(null));
	}

	private boolean isConsented(LocationConsent latest, TermsSchedule schedule, Instant now) {
		return latest.action() == LocationConsentAction.CONSENT && schedule.acceptsConsent(latest.termsVersion(), now);
	}

	private String requireCurrentVersion(TermsSchedule schedule, Instant now) {
		return schedule.currentAt(now).map(TermsRevision::version).orElseThrow(
				() -> new IllegalStateException("qello.terms.location에 시행된 약관이 필요합니다"));
	}

	private void requireActiveUser(Optional<Account> found) {
		Account account = found.orElseThrow(() -> new DirectionException(
				DirectionErrorCode.PRESENCE_ACCOUNT_NOT_FOUND, "userId", "계정을 찾을 수 없습니다"));
		if (account.getRole() != AccountRole.USER || account.getStatus() != AccountStatus.ACTIVE) {
			throw new DirectionException(DirectionErrorCode.PRESENCE_ACCOUNT_NOT_ELIGIBLE, "userId",
					"현재 계정은 위치정보 동의 기능을 사용할 수 없습니다");
		}
	}

	public record CurrentConsent(String currentTermsVersion, boolean consented, LocationConsentAction lastAction,
			String lastTermsVersion, Instant recordedAt) {
	}
}
