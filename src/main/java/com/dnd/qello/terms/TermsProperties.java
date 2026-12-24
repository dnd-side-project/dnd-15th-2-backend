package com.dnd.qello.terms;

import java.net.URI;
import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("qello.terms")
public record TermsProperties(List<TermsRevision> service, List<TermsRevision> privacy, List<TermsRevision> location) {

	public TermsProperties {
		service = validate("service", service, false);
		privacy = validate("privacy", privacy, false);
		location = validate("location", location, true);
	}

	public TermsSchedule serviceSchedule() {
		return new TermsSchedule(service);
	}

	public TermsSchedule privacySchedule() {
		return new TermsSchedule(privacy);
	}

	public TermsSchedule locationSchedule() {
		return new TermsSchedule(location);
	}

	public Optional<Instant> nextEffectiveAfter(Instant now) {
		return Stream.of(serviceSchedule(), privacySchedule(), locationSchedule())
				.flatMap(schedule -> schedule.nextEffectiveAfter(now).stream())
				.min(Comparator.naturalOrder());
	}

	private static List<TermsRevision> validate(String type, List<TermsRevision> revisions, boolean reconsentAllowed) {
		if (revisions == null) {
			return List.of();
		}
		String key = "qello.terms." + type;
		Set<String> versions = new HashSet<>();
		Instant previousEffectiveAt = null;
		for (TermsRevision revision : revisions) {
			if (revision == null || !validVersion(revision.version())) {
				throw new IllegalStateException(key + "의 version은 앞뒤 공백 없는 1~100자여야 합니다");
			}
			if (!versions.add(revision.version())) {
				throw new IllegalStateException(key + "의 version은 중복될 수 없습니다");
			}
			Instant effectiveAt = revision.effectiveAt();
			if (effectiveAt == null || (previousEffectiveAt != null && !effectiveAt.isAfter(previousEffectiveAt))) {
				throw new IllegalStateException(key + "의 effective-at은 필수이며 오름차순이어야 합니다");
			}
			if (revision.url() != null && !validUrl(revision.url())) {
				throw new IllegalStateException(key + "의 url은 host가 있는 HTTPS 절대 주소여야 합니다");
			}
			if (revision.requiresReconsent() && !reconsentAllowed) {
				throw new IllegalStateException(key + "에는 requires-reconsent를 지정할 수 없습니다");
			}
			previousEffectiveAt = effectiveAt;
		}
		return List.copyOf(revisions);
	}

	private static boolean validVersion(String version) {
		return version != null && !version.isEmpty() && version.length() <= 100
				&& !whitespace(version.codePointAt(0)) && !whitespace(version.codePointBefore(version.length()));
	}

	private static boolean whitespace(int codePoint) {
		return Character.isWhitespace(codePoint) || Character.isSpaceChar(codePoint) || codePoint == 0x85;
	}

	private static boolean validUrl(String url) {
		try {
			URI uri = URI.create(url);
			return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
		} catch (IllegalArgumentException e) {
			return false;
		}
	}
}
