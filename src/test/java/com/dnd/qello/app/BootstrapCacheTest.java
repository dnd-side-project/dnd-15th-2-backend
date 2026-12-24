/*
 * Created at: 2026-12-08T21:41:36+09:00
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-003
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-005
 * Source scenario: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-008
 */
package com.dnd.qello.app;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;

import com.dnd.qello.app.config.BootstrapProperties;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.BootstrapSnapshot;
import com.dnd.qello.app.service.BootstrapSnapshot.CurrentTerms;
import com.dnd.qello.app.service.BootstrapSnapshotLoader;
import com.dnd.qello.terms.TermsRevision;

import static com.dnd.qello.auth.domain.DevicePlatform.ANDROID;
import static com.dnd.qello.auth.domain.DevicePlatform.IOS;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class BootstrapCacheTest {

	private static final Instant START = Instant.parse("2026-12-08T00:00:00Z");
	private static final BootstrapSnapshot SNAPSHOT = new BootstrapSnapshot(null, List.of(),
			new CurrentTerms(new TermsRevision("service", START, null, false), null, null), Optional.empty());

	private final Clock clock = mock(Clock.class);
	private final BootstrapSnapshotLoader loader = mock(BootstrapSnapshotLoader.class);

	@Test
	@DisplayName("UNIT-003: 플랫폼별 조회는 59초에 적중하고 60초 정각에 다시 로드한다")
	void cachesPerPlatformUntilTtl() {
		when(loader.load(any(), any())).thenReturn(SNAPSHOT);
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(60)), loader);
		at(0);
		cache.get(IOS);
		at(59);
		cache.get(IOS);
		cache.get(ANDROID);
		verify(loader).load(eq(IOS), any());
		verify(loader).load(eq(ANDROID), any());
		at(60);
		cache.get(IOS);
		cache.get(ANDROID);
		verify(loader, times(2)).load(eq(IOS), any());
		verify(loader).load(eq(ANDROID), any());
	}

	@Test
	@DisplayName("UNIT-003: 별도 TTL 설정의 만료 경계를 사용한다")
	void honorsConfiguredTtl() {
		when(loader.load(any(), any())).thenReturn(SNAPSHOT);
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(5)), loader);
		at(0);
		cache.get(IOS);
		at(4);
		cache.get(IOS);
		at(5);
		cache.get(IOS);
		verify(loader).load(IOS, START);
		verify(loader).load(IOS, START.plusSeconds(5));
		verify(loader, times(2)).load(eq(IOS), any());
	}

	@Test
	@DisplayName("UNIT-008: TTL보다 이른 게시 경계 직전에는 캐시를 사용하고 정각에 새 약관을 조회한다")
	void expiresAtNextBoundaryInsideTtl() {
		Instant boundary = START.plusSeconds(30);
		var before = new BootstrapSnapshot(null, List.of(), SNAPSHOT.terms(), Optional.of(boundary));
		var after = new BootstrapSnapshot(null, List.of(),
				new CurrentTerms(new TermsRevision("next-service", boundary, null, false), null, null),
				Optional.empty());
		when(loader.load(IOS, START)).thenReturn(before);
		when(loader.load(IOS, boundary)).thenReturn(after);
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(60)), loader);

		at(0);
		assertThat(cache.get(IOS).terms().service().version()).isEqualTo("service");
		at(29);
		assertThat(cache.get(IOS).terms().service().version()).isEqualTo("service");
		at(30);
		assertThat(cache.get(IOS).terms().service().version()).isEqualTo("next-service");
	}

	@Test
	@DisplayName("UNIT-005: 일시적인 저장소 실패를 캐싱하지 않아 다음 요청이 복구된다")
	void doesNotCacheDatabaseFailure() {
		at(0);
		when(loader.load(IOS, START)).thenThrow(new DataAccessResourceFailureException("test store failure"))
				.thenReturn(SNAPSHOT);
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(60)), loader);

		assertThatThrownBy(() -> cache.get(IOS)).isInstanceOf(DataAccessResourceFailureException.class);
		assertThat(cache.get(IOS).terms().service().version()).isEqualTo("service");
		verify(loader, times(2)).load(IOS, START);
	}

	private void at(long seconds) {
		when(clock.instant()).thenReturn(START.plusSeconds(seconds));
	}

	@Test
	@DisplayName("UNIT-003: 로딩 중 게시 경계를 한 번 넘으면 새 기준으로 다시 조회한다")
	void retriesAcrossPopupBoundary() {
		at(0);
		var boundary = new BootstrapSnapshot(null, List.of(), SNAPSHOT.terms(),
				Optional.of(START.plusSeconds(1)));
		when(loader.load(IOS, START)).thenAnswer(call -> {
			at(1);
			return boundary;
		});
		when(loader.load(IOS, START.plusSeconds(1))).thenReturn(SNAPSHOT);
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(60)), loader);

		assertThat(cache.get(IOS)).isSameAs(SNAPSHOT);
		assertThat(cache.get(IOS)).isSameAs(SNAPSHOT);
		verify(loader, times(2)).load(eq(IOS), any());
	}

	@Test
	@DisplayName("UNIT-005: 세 번 연속 무효화되면 503 오류를 내고 다음 요청에서 다시 조회한다")
	void failsAfterThreeInvalidatedLoadsWithoutCachingStaleData() {
		at(0);
		var stale = new BootstrapSnapshot(null, List.of(),
				new CurrentTerms(new TermsRevision("stale", START, null, false), null, null), Optional.empty());
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(60)), loader);
		when(loader.load(IOS, START)).thenAnswer(call -> {
			cache.invalidate();
			return stale;
		}).thenAnswer(call -> {
			cache.invalidate();
			return stale;
		}).thenAnswer(call -> {
			cache.invalidate();
			return stale;
		}).thenReturn(SNAPSHOT);

		assertThatThrownBy(() -> cache.get(IOS)).isInstanceOfSatisfying(AppException.class, error -> {
			assertThat(error.getErrorCode().code()).isEqualTo("APP-INFRA-001");
			assertThat(error.getErrorCode().httpStatus().value()).isEqualTo(503);
		});
		verify(loader, times(3)).load(IOS, START);
		assertThat(cache.get(IOS)).isSameAs(SNAPSHOT);
		assertThat(cache.get(IOS)).isSameAs(SNAPSHOT);
		verify(loader, times(4)).load(IOS, START);
	}

	@Test
	@DisplayName("UNIT-003: TTL은 0초부터 60초까지 허용한다")
	void acceptsTtlWithinBounds() {
		for (long seconds : List.of(0L, 5L, 60L)) {
			Duration ttl = Duration.ofSeconds(seconds);
			assertThat(new BootstrapProperties(ttl).cacheTtl()).isEqualTo(ttl);
		}
	}

	@Test
	@DisplayName("UNIT-003: 음수 및 60초를 초과하는 TTL을 거부한다")
	void rejectsTtlOutsideBounds() {
		for (long seconds : List.of(61L, 120L, -1L)) {
			assertThatThrownBy(() -> new BootstrapProperties(Duration.ofSeconds(seconds)))
					.isInstanceOf(IllegalArgumentException.class);
		}
	}
}
