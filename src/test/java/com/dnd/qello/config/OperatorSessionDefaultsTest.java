/*
 * Created at: 2026-10-09T20:42:16+09:00
 * Source scenario: TEST-PLAN-GH-342-OPERATOR-SESSION-LIFETIME-UNIT-005 through UNIT-006
 * Source scenario: TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-004 (added 2026-12-04T03:59:02+09:00)
 */
package com.dnd.qello.config;

import java.io.IOException;
import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.bind.PropertySourcesPlaceholdersResolver;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.PropertySource;
import org.springframework.core.io.ClassPathResource;

import com.dnd.qello.auth.config.OperatorSessionProperties;

import static org.assertj.core.api.Assertions.assertThat;

// 환경변수가 섞이지 않도록 YAML 파일 하나만 property source로 두고 바인딩한다(RateLimitDefaultsTest와 같은 방식).
class OperatorSessionDefaultsTest {

	@Test
	@DisplayName("UNIT-005: 기본 설정은 미사용 8시간, 최대 12시간, Secure 쿠키이고 프록시 헤더를 읽지 않는다")
	void defaultProfile() throws IOException {
		Binder binder = binderFor("application.yml");

		assertThat(binder.bind("spring.session.timeout", Duration.class).get()).isEqualTo(Duration.ofHours(8));
		assertThat(binder.bind("server.servlet.session.cookie.secure", Boolean.class).get()).isTrue();
		assertThat(binder.bind("qello.auth.operator-session", OperatorSessionProperties.class).get().absoluteTimeout())
				.isEqualTo(Duration.ofHours(12));
		assertThat(binder.bind("server.forward-headers-strategy", String.class).isBound()).isFalse();
	}

	@Test
	@DisplayName("UNIT-006: HTTP로 직접 노출하는 local 프로필은 Secure 쿠키를 끄고 프록시 헤더를 읽지 않는다")
	void localHttpProfile() throws IOException {
		Binder binder = binderFor("application-local.yml");

		assertThat(binder.bind("server.servlet.session.cookie.secure", Boolean.class).get()).isFalse();
		assertThat(binder.bind("server.forward-headers-strategy", String.class).isBound()).isFalse();
	}

	// D-7 1단계는 8080 평문 경로를 남기므로 dev 쿠키 secure는 false로 두고(H-8, 2단계에서 결정),
	// Caddy가 TLS를 종단하므로 프록시 헤더는 Caddy 고정 주소에서 온 연결만 읽는다.
	@Test
	@DisplayName("D7 UNIT004: Caddy 뒤 dev 프로필은 1단계 동안 Secure 쿠키를 끄고 신뢰 프록시를 한정해 프록시 헤더를 읽는다")
	void devProfileBehindCaddy() throws IOException {
		Binder binder = binderFor("application-dev.yml");

		assertThat(binder.bind("server.servlet.session.cookie.secure", Boolean.class).get()).isFalse();
		assertThat(binder.bind("server.forward-headers-strategy", String.class).get()).isEqualTo("native");
		assertThat(binder.bind("server.tomcat.remoteip.internal-proxies", String.class).get())
				.isNotBlank().startsWith("^").endsWith("$");
	}

	private static Binder binderFor(String resource) throws IOException {
		List<PropertySource<?>> documents = new YamlPropertySourceLoader().load(resource,
				new ClassPathResource(resource));
		MutablePropertySources sources = new MutablePropertySources();
		documents.forEach(sources::addLast);
		return new Binder(ConfigurationPropertySources.from(sources), new PropertySourcesPlaceholdersResolver(sources));
	}
}
