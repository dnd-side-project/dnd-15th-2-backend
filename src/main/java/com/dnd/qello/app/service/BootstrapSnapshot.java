package com.dnd.qello.app.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.dnd.qello.app.domain.Notice;
import com.dnd.qello.app.domain.VersionPolicy;

public record BootstrapSnapshot(VersionPolicy versionPolicy, List<Notice> notices, TermsVersions termsVersions,
		Optional<Instant> nextPopupBoundary) {

	public BootstrapSnapshot {
		notices = List.copyOf(notices);
	}

	public record TermsVersions(String service, String privacy, String location) {
	}
}
