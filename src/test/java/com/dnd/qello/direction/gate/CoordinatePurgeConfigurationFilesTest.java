/**
 * Created at: 2026-12-03T18:14:02Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-UNIT-009
 */
package com.dnd.qello.direction.gate;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import static org.assertj.core.api.Assertions.assertThat;

class CoordinatePurgeConfigurationFilesTest {

	private static final String PREFIX = "qello.worker.scheduling.coordinate-purge-sweep.";

	@Test
	@DisplayName("UNIT-009: 기본 설정은 파기 sweep을 켜고 1분 주기·batch 500·실행당 20 batch로 둔다")
	void defaultConfigurationEnablesPurge() throws IOException {
		PropertySource<?> source = load("application.yml");

		assertThat(String.valueOf(source.getProperty(PREFIX + "enabled"))).isEqualTo("true");
		assertThat(String.valueOf(source.getProperty(PREFIX + "fixed-delay"))).isEqualTo("PT1M");
		assertThat(String.valueOf(source.getProperty(PREFIX + "batch-size"))).isEqualTo("500");
		assertThat(String.valueOf(source.getProperty(PREFIX + "max-batches-per-run"))).isEqualTo("20");
	}

	@Test
	@DisplayName("UNIT-009: dev는 위치 수집과 전역 scheduling을 켜고 파기 sweep을 끄지 않는다")
	void devKeepsPurgeRunning() throws IOException {
		PropertySource<?> source = load("application-dev.yml");

		assertThat(String.valueOf(source.getProperty("qello.location.collection.enabled"))).isEqualTo("true");
		assertThat(String.valueOf(source.getProperty("qello.worker.scheduling.enabled"))).isEqualTo("true");
		assertThat(source.getProperty(PREFIX + "enabled")).isNull();
	}

	private static PropertySource<?> load(String file) throws IOException {
		List<PropertySource<?>> sources = new YamlPropertySourceLoader().load(file, new ClassPathResource(file));
		assertThat(sources).as(file).hasSize(1);
		return sources.get(0);
	}
}
