package com.dnd.qello.app.service;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

import com.dnd.qello.app.domain.Notice;
import com.dnd.qello.app.domain.VersionPolicy;
import com.dnd.qello.terms.TermsRevision;

public record BootstrapSnapshot(VersionPolicy versionPolicy, List<Notice> notices, CurrentTerms terms,
		Optional<Instant> nextBoundary) {

	public BootstrapSnapshot {
		notices = List.copyOf(notices);
	}

	public record CurrentTerms(TermsRevision service, TermsRevision privacy, TermsRevision location) {
	}
}
