/**
 * Created at: 2026-12-24T18:06:18+09:00
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-003
 */
package com.dnd.qello.terms;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TermsPropertiesTest {

	private static final Instant T1 = Instant.parse("2027-01-01T00:00:00Z");
	private static final Instant T2 = T1.plusSeconds(60);
	private static final Instant T3 = T2.plusSeconds(60);

	@ParameterizedTest
	@MethodSource("invalidRevisions")
	@DisplayName("잘못된 약관 일정은 약관 종류를 명시해 거부한다")
	void rejectsInvalidRevisions(String type, String reason, List<TermsRevision> revisions) {
		assertThatThrownBy(() -> propertiesFor(type, revisions))
				.as("%s: %s", type, reason)
				.isInstanceOf(IllegalStateException.class)
				.hasMessageContaining("qello.terms." + type);
	}

	static Stream<Arguments> invalidRevisions() {
		return Stream.of("service", "privacy", "location").flatMap(type -> Stream.of(
				Arguments.of(type, "버전 누락", List.of(revision(null, T1))),
				Arguments.of(type, "빈 버전", List.of(revision("", T1))),
				Arguments.of(type, "버전 앞 공백", List.of(revision(" v1", T1))),
				Arguments.of(type, "버전 뒤 공백", List.of(revision("v1\u00a0", T1))),
				Arguments.of(type, "버전 뒤 NEL", List.of(revision("v1\u0085", T1))),
				Arguments.of(type, "101자 버전", List.of(revision("v".repeat(101), T1))),
				Arguments.of(type, "버전 중복", List.of(revision("v1", T1), revision("v1", T2))),
				Arguments.of(type, "시행일 누락", List.of(revision("v1", null))),
				Arguments.of(type, "같은 시행일", List.of(revision("v1", T1), revision("v2", T1))),
				Arguments.of(type, "시행일 역순", List.of(revision("v1", T2), revision("v2", T1))),
				Arguments.of(type, "비 HTTPS URL",
						List.of(new TermsRevision("v1", T1, "http://terms.example/v1", false))),
				Arguments.of(type, "host 없는 URL", List.of(new TermsRevision("v1", T1, "https:/v1", false))),
				Arguments.of(type, "상대 URL", List.of(new TermsRevision("v1", T1, "/v1", false))),
				Arguments.of(type, "잘못된 URL",
						List.of(new TermsRevision("v1", T1, "https://terms.example/v 1", false)))));
	}

	@Test
	@DisplayName("재동의 요구는 위치 약관에만 허용한다")
	void rejectsReconsentForServiceAndPrivacy() {
		var required = List.of(new TermsRevision("v1", T1, null, true));

		assertThatThrownBy(() -> new TermsProperties(required, null, null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("qello.terms.service");
		assertThatThrownBy(() -> new TermsProperties(null, required, null))
				.isInstanceOf(IllegalStateException.class).hasMessageContaining("qello.terms.privacy");
		assertThat(new TermsProperties(null, null, required).locationSchedule().currentAt(T1))
				.map(TermsRevision::requiresReconsent).contains(true);
	}

	@Test
	@DisplayName("1자·100자 버전과 URL 생략 또는 유효한 HTTPS URL을 허용한다")
	void acceptsBoundaryVersionsAndMissingUrl() {
		var revisions = List.of(revision("v", T1),
				new TermsRevision("v".repeat(100), T2, "https://terms.example/v2", false));

		var properties = new TermsProperties(revisions, null, null);

		assertThat(properties.serviceSchedule().revisions()).containsExactlyElementsOf(revisions);
	}

	@Test
	@DisplayName("누락된 약관 목록은 빈 일정으로 읽는다")
	void treatsMissingListsAsEmpty() {
		var properties = new TermsProperties(null, null, null);

		assertThat(properties.serviceSchedule().revisions()).isEmpty();
		assertThat(properties.privacySchedule().revisions()).isEmpty();
		assertThat(properties.locationSchedule().revisions()).isEmpty();
		assertThat(properties.nextEffectiveAfter(T1)).isEmpty();
	}

	@Test
	@DisplayName("세 약관 중 현재보다 늦은 가장 이른 시행 시각을 반환한다")
	void findsEarliestUpcomingRevisionAcrossAllTerms() {
		var properties = new TermsProperties(List.of(revision("v1", T3)), List.of(revision("v1", T1)),
				List.of(revision("v1", T2)));

		assertThat(properties.nextEffectiveAfter(T1.minusNanos(1))).contains(T1);
		assertThat(properties.nextEffectiveAfter(T1)).contains(T2);
		assertThat(properties.nextEffectiveAfter(T2)).contains(T3);
		assertThat(properties.nextEffectiveAfter(T3)).isEmpty();
	}

	private static TermsProperties propertiesFor(String type, List<TermsRevision> revisions) {
		return switch (type) {
			case "service" -> new TermsProperties(revisions, null, null);
			case "privacy" -> new TermsProperties(null, revisions, null);
			case "location" -> new TermsProperties(null, null, revisions);
			default -> throw new IllegalArgumentException(type);
		};
	}

	private static TermsRevision revision(String version, Instant effectiveAt) {
		return new TermsRevision(version, effectiveAt, null, false);
	}
}
