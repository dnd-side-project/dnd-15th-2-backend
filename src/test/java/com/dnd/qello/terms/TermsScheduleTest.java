/**
 * Created at: 2026-12-24T18:06:18+09:00
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-001
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-002
 */
package com.dnd.qello.terms;

import java.time.Instant;
import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class TermsScheduleTest {

	private static final Instant T1 = Instant.parse("2027-01-01T00:00:00Z");
	private static final Instant T2 = T1.plusSeconds(60);
	private static final Instant T3 = T2.plusSeconds(60);
	private static final Instant T4 = T3.plusSeconds(60);

	private final TermsSchedule schedule = new TermsSchedule(List.of(
			new TermsRevision("v1", T1, null, false),
			new TermsRevision("v2", T2, null, false),
			new TermsRevision("v3", T3, null, true),
			new TermsRevision("v4", T4, null, false)));

	@Test
	@DisplayName("시행 정각에 현재 버전을 전환하고 다음 시행 시각은 현재보다 늦은 값만 반환한다")
	void resolvesCurrentRevisionAtBoundaries() {
		assertThat(schedule.currentAt(T1.minusNanos(1))).isEmpty();
		assertThat(schedule.currentAt(T2.minusNanos(1))).map(TermsRevision::version).contains("v1");
		assertThat(schedule.currentAt(T2)).map(TermsRevision::version).contains("v2");
		assertThat(schedule.currentAt(T2.plusNanos(1))).map(TermsRevision::version).contains("v2");
		assertThat(schedule.nextEffectiveAfter(T2.minusNanos(1))).contains(T2);
		assertThat(schedule.nextEffectiveAfter(T2)).contains(T3);
		assertThat(schedule.nextEffectiveAfter(T4)).isEmpty();
	}

	@Test
	@DisplayName("이미 시행된 버전 중 최근 재동의 필요 버전보다 오래되지 않은 동의만 인정한다")
	void acceptsConsentFromLatestRequiredRevision() {
		assertThat(accepted(T3.minusNanos(1))).containsExactly("v1", "v2");
		assertThat(accepted(T3)).containsExactly("v3");
		assertThat(accepted(T4)).containsExactly("v3", "v4");
		assertThat(schedule.acceptsConsent("removed", T4)).isFalse();
	}

	private List<String> accepted(Instant now) {
		return Stream.of("v1", "v2", "v3", "v4").filter(version -> schedule.acceptsConsent(version, now)).toList();
	}
}
