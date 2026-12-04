/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-004
 */
package com.dnd.qello.auth.security.otp;

import java.nio.charset.StandardCharsets;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class TotpSecretTest {

	// ASCII "12345678901234567890"(160비트)의 Base32.
	private static final String BASE32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
	private static final byte[] DECODED = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);

	@Test
	@DisplayName("UNIT-004: 대소문자와 '=' padding 유무와 관계없이 같은 바이트로 해독한다")
	void decodesCaseAndPaddingInsensitively() {
		assertThat(TotpSecret.fromBase32(BASE32).bytes()).isEqualTo(DECODED);
		assertThat(TotpSecret.fromBase32(BASE32.toLowerCase()).bytes()).isEqualTo(DECODED);
		assertThat(TotpSecret.fromBase32("GEZDGNBVGY3TQOJQgezdgnbvgy3tqojq").bytes()).isEqualTo(DECODED);
		assertThat(TotpSecret.fromBase32(BASE32 + "======").bytes()).isEqualTo(DECODED);
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@DisplayName("UNIT-004: Base32가 아니거나 160비트보다 짧으면 AUT-VAL-006이고 예외 메시지에 입력값이 없다")
	@NullAndEmptySource
	@ValueSource(strings = {
			"GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJ1", // 허용 밖 문자 1
			"GEZDGNBVGY3TQOJQ GEZDGNBVGY3TQOJQ", // 공백
			"GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ8", // 허용 밖 문자 8
			"GEZDGNBVGY3TQOJQGEZDGNBVGY======", // 128비트(16바이트)
			"======"
	})
	void rejectsInvalidSecretWithoutEchoingInput(String encoded) {
		AuthException exception = catchThrowableOfType(AuthException.class, () -> TotpSecret.fromBase32(encoded));

		assertThat(exception.getErrorCode()).isEqualTo(AuthErrorCode.INVALID_TOTP_SECRET);
		assertThat(exception.getField()).isEqualTo("totpSecret");
		if (encoded != null && !encoded.isBlank()) {
			assertThat(exception.getMessage()).doesNotContain(encoded);
			assertThat(exception.getReason()).doesNotContain(encoded);
		}
	}

	@Test
	@DisplayName("UNIT-004: 문자열 표현에 secret을 담지 않는다")
	void redactsToString() {
		TotpSecret secret = TotpSecret.fromBase32(BASE32);

		assertThat(secret.toString()).isEqualTo("TotpSecret[REDACTED]").doesNotContain(BASE32, "1234567890");
	}

	@Test
	@DisplayName("UNIT-004: 꺼낸 바이트를 바꿔도 secret은 바뀌지 않는다")
	void returnsDefensiveCopy() {
		TotpSecret secret = TotpSecret.fromBase32(BASE32);

		secret.bytes()[0] = 0;

		assertThat(secret.bytes()).isEqualTo(DECODED);
	}
}
