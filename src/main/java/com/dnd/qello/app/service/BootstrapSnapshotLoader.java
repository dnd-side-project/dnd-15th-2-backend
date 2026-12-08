package com.dnd.qello.app.service;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import org.springframework.core.env.Environment;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.app.repository.NoticeRepository;
import com.dnd.qello.app.repository.VersionPolicyRepository;
import com.dnd.qello.auth.domain.DevicePlatform;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class BootstrapSnapshotLoader {

	private final VersionPolicyRepository versionPolicies;
	private final NoticeRepository notices;
	private final Environment environment;

	// A cache fill must not share caller writes; popup rows and the expiry query
	// share one DB snapshot.
	@Transactional(readOnly = true, propagation = Propagation.REQUIRES_NEW, isolation = Isolation.REPEATABLE_READ)
	public BootstrapSnapshot load(DevicePlatform platform, Instant now) {
		Instant databaseNow = now.truncatedTo(ChronoUnit.MICROS);
		return new BootstrapSnapshot(versionPolicies.find(platform).orElse(null), notices.findPopups(databaseNow),
				new BootstrapSnapshot.TermsVersions(
						environment.getProperty("qello.terms.service-current-version"),
						environment.getProperty("qello.terms.privacy-current-version"),
						environment.getProperty("qello.location.consent.current-terms-version")),
				notices.nextPopupBoundary(databaseNow));
	}
}
