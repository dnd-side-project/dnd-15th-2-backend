/**
 * Created at: 2026-12-03T18:17:56Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-010
 */
package com.dnd.qello;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.test.context.ActiveProfiles;

import com.dnd.qello.scheduling.adapter.CoordinatePurgeSweepScheduledAdapter;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

// 공용 DB 초기화 확장이 Spring 테스트 컨텍스트를 요구하므로 캐시된 test 컨텍스트를 함께 쓴다.
// 검증 대상은 테스트 안에서 test 프로필 없이 새로 띄우는 애플리케이션이다. test 프로필은 파기 가드 면제
// 대상이라, 같은 fixture 값을 프로필 활성화 없이 config import로만 읽는다.
@SpringBootTest
@ActiveProfiles("test")
class CoordinatePurgeBootIntegrationTest extends PostgisContainerIntegrationTestSupport {

	@Test
	@DisplayName("INT-010: 운영과 같은 프로필 없는 기동에서 수집을 켜고 파기 sweep을 끄면 기동이 실패한다")
	void refusesCollectionWithoutPurgeSweep() {
		assertThatThrownBy(() -> {
			try (ConfigurableApplicationContext started = builder().run(args(false))) {
				assertThat(started.isActive()).as("기동되면 안 된다").isFalse();
			}
		}).satisfies(failure -> {
			Throwable root = failure;
			while (root.getCause() != null) {
				root = root.getCause();
			}
			assertThat(root).isInstanceOf(IllegalStateException.class)
					.hasMessageContaining("qello.worker.scheduling.coordinate-purge-sweep.enabled");
		});
	}

	@Test
	@DisplayName("INT-010: 같은 조건에서 파기 sweep을 켜면 기동하고 파기 adapter가 하나 등록된다")
	void startsWithPurgeSweep() {
		try (ConfigurableApplicationContext started = builder().run(args(true))) {
			assertThat(started.getEnvironment().getActiveProfiles()).isEmpty();
			assertThat(started.getBeansOfType(CoordinatePurgeSweepScheduledAdapter.class)).hasSize(1);
		}
	}

	private static SpringApplicationBuilder builder() {
		return new SpringApplicationBuilder(QelloApplication.class).web(WebApplicationType.SERVLET);
	}

	// 명령행 인자는 YAML보다 우선한다. 파기 sweep 첫 실행이 공용 DB에 닿지 않도록 주기를 길게 두지는 않지만,
	// 이 클래스는 좌표 행을 만들지 않으므로 지울 대상이 없다.
	private static String[] args(boolean purgeEnabled) {
		List<String> args = new ArrayList<>(List.of(
				"--spring.config.import=classpath:application-test.yml",
				"--server.port=0",
				"--spring.datasource.url=" + postgres.getJdbcUrl(),
				"--spring.datasource.username=" + postgres.getUsername(),
				"--spring.datasource.password=" + postgres.getPassword(),
				"--qello.location.collection.enabled=true",
				"--qello.worker.scheduling.enabled=true",
				"--qello.worker.scheduling.pool-size=1",
				"--qello.worker.scheduling.coordinate-purge-sweep.enabled=" + purgeEnabled));
		return args.toArray(String[]::new);
	}
}
