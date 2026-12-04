/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-005 through UNIT-006
 */
package com.dnd.qello.auth.security.otp;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Base64;
import java.util.Map;
import java.util.stream.Stream;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.dnd.qello.auth.config.OperatorOtpProperties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

class AesGcmOtpSecretProtectorTest {

	private static final String CURRENT_ID = "otp-current";
	private static final String PREVIOUS_ID = "otp-former";
	private static final byte[] CURRENT_KEY = material((byte) 0x41);
	private static final byte[] PREVIOUS_KEY = material((byte) 0x52);
	private static final String CURRENT_BASE64 = Base64.getEncoder().encodeToString(CURRENT_KEY);
	private static final String PREVIOUS_BASE64 = Base64.getEncoder().encodeToString(PREVIOUS_KEY);
	private static final String SECRET_BASE32 = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
	private static final byte[] SECRET_BYTES = "12345678901234567890".getBytes(StandardCharsets.US_ASCII);
	private static final long OPERATOR = 7L;

	static Stream<Arguments> invalidKeyConfigurations() {
		return Stream.of(
				Arguments.of("current 없음", new OperatorOtpPropertiesInput(null, null, null, null)),
				Arguments.of("current key만 없음", new OperatorOtpPropertiesInput(CURRENT_ID, " ", null, null)),
				Arguments.of("previous id만 있음",
						new OperatorOtpPropertiesInput(CURRENT_ID, CURRENT_BASE64, PREVIOUS_ID, null)),
				Arguments.of("previous key만 있음",
						new OperatorOtpPropertiesInput(CURRENT_ID, CURRENT_BASE64, null, PREVIOUS_BASE64)),
				Arguments.of("current와 previous id가 같음",
						new OperatorOtpPropertiesInput(CURRENT_ID, CURRENT_BASE64, CURRENT_ID, PREVIOUS_BASE64)),
				Arguments.of("Base64가 아님", new OperatorOtpPropertiesInput(CURRENT_ID, "not*base64", null, null)),
				Arguments.of("32바이트가 아님", new OperatorOtpPropertiesInput(CURRENT_ID,
						Base64.getEncoder().encodeToString(new byte[16]), null, null)));
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("invalidKeyConfigurations")
	@DisplayName("UNIT-005: key 설정이 빠지거나 어긋나면 설정 오류로 거절하고 메시지에 key를 담지 않는다")
	void rejectsInvalidKeyConfiguration(String label, OperatorOtpPropertiesInput input) {
		OtpSecretProtectionException exception = catchThrowableOfType(
				OtpSecretProtectionException.class, input::toProperties);

		assertThat(exception.reason()).isEqualTo(OtpSecretProtectionException.Reason.INVALID_CONFIGURATION);
		assertThat(exception.getMessage()).doesNotContain(CURRENT_BASE64, PREVIOUS_BASE64);
	}

	@Test
	@DisplayName("UNIT-005: 올바른 current·previous로 key ring을 만들고 문자열 표현에 key가 없다")
	void buildsKeyRingFromValidConfiguration() {
		OperatorOtpProperties properties = new OperatorOtpProperties(CURRENT_ID, CURRENT_BASE64, PREVIOUS_ID,
				PREVIOUS_BASE64);

		OtpSecretKeyRing keyRing = properties.keyRing();

		assertThat(keyRing.currentKeyId()).isEqualTo(CURRENT_ID);
		assertThat(keyRing.key(PREVIOUS_ID).getEncoded()).isEqualTo(PREVIOUS_KEY);
		assertThat(properties.toString()).doesNotContain(CURRENT_BASE64, PREVIOUS_BASE64, CURRENT_ID);
		assertThat(keyRing.toString()).doesNotContain(CURRENT_BASE64, PREVIOUS_BASE64);
	}

	@Test
	@DisplayName("UNIT-006: 독립 JCE가 header·용도·운영자 id에 결합된 envelope를 원래 secret으로 복원한다")
	void independentlyDecryptsBoundEnvelope() throws Exception {
		byte[] envelope = protector(currentOnly()).protect(secret(), OPERATOR);

		assertThat(envelope[0]).isEqualTo((byte) 1);
		int headerLength = 2 + Byte.toUnsignedInt(envelope[1]);
		assertThat(new String(envelope, 2, headerLength - 2, StandardCharsets.UTF_8)).isEqualTo(CURRENT_ID);
		assertThat(envelope.length).isEqualTo(headerLength + 12 + SECRET_BYTES.length + 16);
		byte[] nonce = Arrays.copyOfRange(envelope, headerLength, headerLength + 12);
		Cipher oracle = Cipher.getInstance("AES/GCM/NoPadding");
		oracle.init(Cipher.DECRYPT_MODE, new SecretKeySpec(CURRENT_KEY, "AES"), new GCMParameterSpec(128, nonce));
		oracle.updateAAD(Arrays.copyOf(envelope, headerLength));
		oracle.updateAAD("operator-otp-secret".getBytes(StandardCharsets.UTF_8));
		oracle.updateAAD(ByteBuffer.allocate(Long.BYTES).putLong(OPERATOR).array());

		byte[] plaintext = oracle.doFinal(envelope, headerLength + 12, envelope.length - headerLength - 12);

		assertThat(plaintext).isEqualTo(SECRET_BYTES);
	}

	@Test
	@DisplayName("UNIT-006: 암호화한 뒤 복호화하면 원래 secret이고, 두 번 암호화한 결과는 서로 다르다")
	void roundTripsWithFreshNonce() {
		AesGcmOtpSecretProtector protector = protector(currentOnly());

		byte[] first = protector.protect(secret(), OPERATOR);
		byte[] second = protector.protect(secret(), OPERATOR);

		assertThat(protector.reveal(first, OPERATOR).bytes()).isEqualTo(SECRET_BYTES);
		assertThat(first).isNotEqualTo(second);
	}

	@Test
	@DisplayName("UNIT-006: 암호문에 secret 원문 바이트와 Base32 문자열이 들어 있지 않다")
	void ciphertextDoesNotContainSecret() {
		byte[] envelope = protector(currentOnly()).protect(secret(), OPERATOR);

		assertThat(indexOf(envelope, SECRET_BYTES)).isNegative();
		assertThat(indexOf(envelope, SECRET_BASE32.getBytes(StandardCharsets.US_ASCII))).isNegative();
	}

	@Test
	@DisplayName("UNIT-006: 다른 운영자 id로 복호화하면 인증 실패다")
	void rejectsEnvelopeMovedToAnotherOperator() {
		AesGcmOtpSecretProtector protector = protector(currentOnly());
		byte[] envelope = protector.protect(secret(), OPERATOR);

		assertFailure(() -> protector.reveal(envelope, OPERATOR + 1),
				OtpSecretProtectionException.Reason.AUTHENTICATION_FAILED);
	}

	@Test
	@DisplayName("UNIT-006: 암호문을 1바이트라도 바꾸면 인증 실패다")
	void rejectsTamperedEnvelope() {
		AesGcmOtpSecretProtector protector = protector(currentOnly());
		byte[] envelope = protector.protect(secret(), OPERATOR);
		envelope[envelope.length - 1] ^= 0x01;

		assertFailure(() -> protector.reveal(envelope, OPERATOR),
				OtpSecretProtectionException.Reason.AUTHENTICATION_FAILED);
	}

	@Test
	@DisplayName("UNIT-006: key ring에 없는 key id의 암호문은 알 수 없는 key로 거절한다")
	void rejectsUnknownKeyId() {
		byte[] envelope = protector(new OtpSecretKeyRing(PREVIOUS_ID, Map.of(PREVIOUS_ID, PREVIOUS_KEY)))
				.protect(secret(), OPERATOR);

		assertFailure(() -> protector(currentOnly()).reveal(envelope, OPERATOR),
				OtpSecretProtectionException.Reason.UNKNOWN_KEY);
	}

	@Test
	@DisplayName("UNIT-006: current를 previous로 내린 key ring으로 예전 암호문을 복호화한다")
	void revealsEnvelopeAfterRotation() {
		byte[] envelope = protector(new OtpSecretKeyRing(PREVIOUS_ID, Map.of(PREVIOUS_ID, PREVIOUS_KEY)))
				.protect(secret(), OPERATOR);
		AesGcmOtpSecretProtector rotated = protector(new OtpSecretKeyRing(CURRENT_ID,
				Map.of(CURRENT_ID, CURRENT_KEY, PREVIOUS_ID, PREVIOUS_KEY)));

		assertThat(rotated.reveal(envelope, OPERATOR).bytes()).isEqualTo(SECRET_BYTES);
	}

	@Test
	@DisplayName("UNIT-006: 잘린 envelope와 잘못된 운영자 id는 거절하고 예외 메시지에 secret·key가 없다")
	void rejectsMalformedInputWithoutLeakingSecret() {
		AesGcmOtpSecretProtector protector = protector(currentOnly());
		byte[] envelope = protector.protect(secret(), OPERATOR);

		OtpSecretProtectionException truncated = assertFailure(
				() -> protector.reveal(Arrays.copyOf(envelope, envelope.length - 20), OPERATOR),
				OtpSecretProtectionException.Reason.INVALID_ENVELOPE);
		assertFailure(() -> protector.protect(secret(), 0L), OtpSecretProtectionException.Reason.INVALID_CONTEXT);
		assertFailure(() -> protector.reveal(envelope, 0L), OtpSecretProtectionException.Reason.INVALID_CONTEXT);
		assertThat(truncated.getMessage()).doesNotContain(SECRET_BASE32, "1234567890", CURRENT_BASE64);
	}

	private static OtpSecretProtectionException assertFailure(Runnable action,
			OtpSecretProtectionException.Reason reason) {
		OtpSecretProtectionException exception = catchThrowableOfType(OtpSecretProtectionException.class, action::run);
		assertThat(exception.reason()).isEqualTo(reason);
		return exception;
	}

	private static AesGcmOtpSecretProtector protector(OtpSecretKeyRing keyRing) {
		return new AesGcmOtpSecretProtector(keyRing);
	}

	private static OtpSecretKeyRing currentOnly() {
		return new OtpSecretKeyRing(CURRENT_ID, Map.of(CURRENT_ID, CURRENT_KEY));
	}

	private static TotpSecret secret() {
		return TotpSecret.fromBase32(SECRET_BASE32);
	}

	private static byte[] material(byte seed) {
		byte[] key = new byte[32];
		Arrays.fill(key, seed);
		return key;
	}

	private static int indexOf(byte[] haystack, byte[] needle) {
		for (int start = 0; start + needle.length <= haystack.length; start++) {
			if (Arrays.equals(haystack, start, start + needle.length, needle, 0, needle.length)) {
				return start;
			}
		}
		return -1;
	}

	private record OperatorOtpPropertiesInput(
			String currentId, String currentBase64, String previousId, String previousBase64) {

		OperatorOtpProperties toProperties() {
			return new OperatorOtpProperties(currentId, currentBase64, previousId, previousBase64);
		}
	}
}
