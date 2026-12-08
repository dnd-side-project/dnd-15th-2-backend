package com.dnd.qello.app.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.app.repository.NoticeRepository;
import com.dnd.qello.app.repository.VersionPolicyRepository;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.auth.terms.TermsProperties;
import com.dnd.qello.direction.consent.LocationConsentProperties;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BootstrapSnapshotLoader {

	private final VersionPolicyRepository versionPolicies;
	private final NoticeRepository notices;
	private final TermsProperties termsProperties;
	private final LocationConsentProperties locationConsentProperties;

	// A cache fill must not share caller writes; popup rows and the expiry query
	// share one DB snapshot.
	@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
	public BootstrapSnapshot load(DevicePlatform platform, Instant now) {
		Instant databaseNow = now.truncatedTo(ChronoUnit.MICROS);
		return new BootstrapSnapshot(versionPolicies.find(platform).orElse(null), notices.findPopups(databaseNow),
				new BootstrapSnapshot.TermsVersions(
						termsProperties.serviceCurrentVersion(),
						termsProperties.privacyCurrentVersion(),
						locationConsentProperties.currentTermsVersion()),
				notices.nextPopupBoundary(databaseNow));
	}
}
