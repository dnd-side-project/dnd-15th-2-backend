package com.dnd.qello.terms;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

public record TermsSchedule(List<TermsRevision> revisions) {

	public TermsSchedule {
		revisions = List.copyOf(revisions);
	}

	public Optional<TermsRevision> currentAt(Instant now) {
		for (int i = revisions.size() - 1; i >= 0; i--) {
			TermsRevision revision = revisions.get(i);
			if (!revision.effectiveAt().isAfter(now)) {
				return Optional.of(revision);
			}
		}
		return Optional.empty();
	}

	public Optional<Instant> nextEffectiveAfter(Instant now) {
		return revisions.stream().map(TermsRevision::effectiveAt).filter(effectiveAt -> effectiveAt.isAfter(now))
				.findFirst();
	}

	public boolean acceptsConsent(String version, Instant now) {
		int consentIndex = -1;
		int latestRequiredIndex = -1;
		for (int i = 0; i < revisions.size(); i++) {
			TermsRevision revision = revisions.get(i);
			if (revision.effectiveAt().isAfter(now)) {
				break;
			}
			if (revision.version().equals(version)) {
				consentIndex = i;
			}
			if (revision.requiresReconsent()) {
				latestRequiredIndex = i;
			}
		}
		return consentIndex >= 0 && consentIndex >= latestRequiredIndex;
	}
}
