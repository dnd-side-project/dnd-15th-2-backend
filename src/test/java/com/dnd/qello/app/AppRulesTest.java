/*
 * Created at: 2026-12-08T21:41:36+09:00
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-001
 * Source scenario: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-002
 */
package com.dnd.qello.app;

import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.domain.Notice.Category;
import com.dnd.qello.app.domain.Notice.Publication;
import com.dnd.qello.app.domain.VersionPolicy;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.auth.domain.DevicePlatform;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AppRulesTest {

	private static final Instant START = Instant.parse("2026-12-08T00:00:00Z");
	private static final Instant END = START.plusSeconds(60);

	@ParameterizedTest
	@ValueSource(strings = {"1.0", "1.0.0-beta", "-1.0.0", " 1.0.0", "1.0.0 ", "2147483648.0.0", "1.2147483648.0"})
	@DisplayName("UNIT-001: 세 자리 ASCII 숫자 형식 밖의 버전과 오버플로는 거절한다")
	void rejectsInvalidVersions(String value) {
		assertThatThrownBy(() -> version(value)).isInstanceOf(AppException.class);
	}

	@Test
	@DisplayName("UNIT-001: 선행 0을 정규화하고 성분별로 비교하며 최소와 최신이 같아도 된다")
	void comparesVersionComponents() {
		assertThat(version("01.0.0").toString()).isEqualTo("1.0.0");
		assertThat(version("2147483647.0.0").major()).isEqualTo(Integer.MAX_VALUE);
		assertThat(version("1.9.0")).isLessThan(version("1.10.0"));
		assertThat(policy("1.9.0", "1.9.0").latestVersion()).isEqualTo(version("1.9.0"));
		assertThatThrownBy(() -> policy("1.10.0", "1.9.0")).isInstanceOf(AppException.class);
	}

	@Test
	@DisplayName("UNIT-002: 두 공지 범주와 HTTPS 링크 또는 null을 허용한다")
	void allowsValidPublication() {
		assertThat(Category.parse("GENERAL")).isEqualTo(Category.GENERAL);
		assertThat(Category.parse("POLICY")).isEqualTo(Category.POLICY);
		assertThat(publication("제목", "본문", START, END, null).linkUrl()).isNull();
		assertThat(publication("제목", "본문", START, END, "https://example.invalid/help").linkUrl())
				.isEqualTo("https://example.invalid/help");
	}

	@Test
	@DisplayName("UNIT-002: 미등록 범주, 공백 텍스트, 동일·역전 기간 및 잘못된 링크를 거절한다")
	void rejectsInvalidPublication() {
		assertThatThrownBy(() -> Category.parse("UNKNOWN")).isInstanceOf(AppException.class);
		assertThatThrownBy(() -> publication(" \t", "본문", START, END, null)).isInstanceOf(AppException.class);
		assertThatThrownBy(() -> publication("제목", " \n", START, END, null)).isInstanceOf(AppException.class);
		assertThatThrownBy(() -> publication("제목", "본문", START, START, null)).isInstanceOf(AppException.class);
		assertThatThrownBy(() -> publication("제목", "본문", END, START, null)).isInstanceOf(AppException.class);
		for (String link : List.of("", "http://example.invalid", "/local", "https:/missing-host",
				"https://example.invalid/white space")) {
			assertThatThrownBy(() -> publication("제목", "본문", START, END, link)).isInstanceOf(AppException.class);
		}
	}

	private static AppVersion version(String value) {
		return AppVersion.parse(value, "version");
	}

	private static VersionPolicy policy(String minimum, String latest) {
		return new VersionPolicy(DevicePlatform.IOS, version(minimum), version(latest), "store", START);
	}

	private static Publication publication(String title, String body, Instant start, Instant end, String link) {
		return new Publication(Category.GENERAL, title, body, true, start, end, link, true);
	}
}
