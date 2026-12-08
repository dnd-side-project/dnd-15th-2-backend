/*
 * Created at: 2026-12-08T21:41:36+09:00
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-003
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-005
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
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.BootstrapSnapshot;
import com.dnd.qello.app.service.BootstrapSnapshot.TermsVersions;
import com.dnd.qello.app.service.BootstrapSnapshotLoader;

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
			new TermsVersions("service", "privacy", "location"), Optional.empty());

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
	@DisplayName("UNIT-005: 일시적인 저장소 실패를 캐싱하지 않아 다음 요청이 복구된다")
	void doesNotCacheDatabaseFailure() {
		at(0);
		when(loader.load(IOS, START)).thenThrow(new DataAccessResourceFailureException("test store failure"))
				.thenReturn(SNAPSHOT);
		var cache = new BootstrapCache(clock, new BootstrapProperties(Duration.ofSeconds(60)), loader);

		assertThatThrownBy(() -> cache.get(IOS)).isInstanceOf(DataAccessResourceFailureException.class);
		assertThat(cache.get(IOS).termsVersions().service()).isEqualTo("service");
		verify(loader, times(2)).load(IOS, START);
	}

	private void at(long seconds) {
		when(clock.instant()).thenReturn(START.plusSeconds(seconds));
	}
}
