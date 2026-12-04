/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-001 through UNIT-003
 */
package com.dnd.qello.auth.security.otp;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;

class TotpCodeVerifierTest {

	// RFC 6238 부록 B의 SHA1 secret(ASCII "12345678901234567890").
	private static final TotpSecret RFC_SECRET = TotpSecret
			.fromBytes("12345678901234567890".getBytes(StandardCharsets.US_ASCII));
	private static final Instant NOW = Instant.ofEpochSecond(1_111_111_109L);

	static Stream<Arguments> rfc6238Vectors() {
		// 부록 B의 8자리 값에서 끝 6자리. 앞자리 0이 남는지도 함께 본다.
		return Stream.of(
				Arguments.of(59L, "287082"),
				Arguments.of(1_111_111_109L, "081804"),
				Arguments.of(1_111_111_111L, "050471"),
				Arguments.of(1_234_567_890L, "005924"),
				Arguments.of(2_000_000_000L, "279037"),
				Arguments.of(20_000_000_000L, "353130"));
	}

	@ParameterizedTest(name = "{0}초 → {1}")
	@MethodSource("rfc6238Vectors")
	@DisplayName("UNIT-001: RFC 6238 부록 B 시각의 코드는 부록 값의 끝 6자리이고 앞자리 0을 보존한다")
	void matchesRfc6238Vectors(long epochSecond, String expected) {
		Instant at = Instant.ofEpochSecond(epochSecond);

		assertThat(TotpCodeVerifier.codeAt(RFC_SECRET, TotpCodeVerifier.stepAt(at))).isEqualTo(expected);
		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, expected, at))
				.hasValue(TotpCodeVerifier.stepAt(at));
	}

	@Test
	@DisplayName("UNIT-002: 현재 step과 앞뒤 한 step의 코드만 일치하고, 일치한 step을 돌려준다")
	void acceptsOnlyAdjacentSteps() {
		long current = TotpCodeVerifier.stepAt(NOW);

		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, codeAt(current - 2), NOW)).isEmpty();
		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, codeAt(current - 1), NOW)).hasValue(current - 1);
		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, codeAt(current), NOW)).hasValue(current);
		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, codeAt(current + 1), NOW)).hasValue(current + 1);
		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, codeAt(current + 2), NOW)).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@NullAndEmptySource
	@ValueSource(strings = {"08180", "0818040", "08a804", " 081804", "081804 ", "０８１８０４", "-81804", "+81804"})
	@DisplayName("UNIT-003: 6자리 ASCII 숫자가 아닌 입력은 예외 없이 불일치로 판정한다")
	void rejectsMalformedCodesWithoutException(String code) {
		assertThat(TotpCodeVerifier.matchingStep(RFC_SECRET, code, NOW)).isEmpty();
	}

	private static String codeAt(long step) {
		return TotpCodeVerifier.codeAt(RFC_SECRET, step);
	}
}
