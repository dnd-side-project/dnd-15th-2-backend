package com.dnd.qello.auth.security.otp;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.Arrays;
import java.util.OptionalLong;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * RFC 6238 TOTP(HMAC-SHA1, 30초, 6자리)를 계산하고 검증한다(ADR-0010 D4).
 *
 * <p>
 * 시각은 호출자가 주입된 Clock에서 얻어 넘긴다. 같은 step의 재사용 판정은 자격증명의 마지막 사용 step으로 호출자가 한다.
 */
public final class TotpCodeVerifier {

	public static final long TIME_STEP_SECONDS = 30;
	public static final int CODE_DIGITS = 6;
	// RFC 6238 5.2절이 권하는 시계 차 허용. 현재 step과 앞뒤 한 step까지 받는다.
	public static final int ALLOWED_STEP_DRIFT = 1;

	private static final String HMAC_ALGORITHM = "HmacSHA1";
	private static final int MODULUS = 1_000_000;

	private TotpCodeVerifier() {
	}

	public static long stepAt(Instant instant) {
		return Math.floorDiv(instant.getEpochSecond(), TIME_STEP_SECONDS);
	}

	/**
	 * 허용 창 안에서 코드와 일치하는 step을 찾는다. 최근 step부터 비교한다.
	 *
	 * @return 일치한 step. 형식이 틀리거나(6자리 ASCII 숫자가 아님) 일치하는 step이 없으면 비어 있다
	 */
	public static OptionalLong matchingStep(TotpSecret secret, String code, Instant now) {
		if (!isWellFormed(code)) {
			return OptionalLong.empty();
		}
		byte[] submitted = code.getBytes(StandardCharsets.US_ASCII);
		long current = stepAt(now);
		for (long step = current + ALLOWED_STEP_DRIFT; step >= current - ALLOWED_STEP_DRIFT; step--) {
			if (step >= 0 && MessageDigest.isEqual(submitted,
					codeAt(secret, step).getBytes(StandardCharsets.US_ASCII))) {
				return OptionalLong.of(step);
			}
		}
		return OptionalLong.empty();
	}

	/**
	 * 한 step의 코드를 만든다(RFC 4226 5.3절 dynamic truncation). 앞자리 0을 채운 6자리다.
	 */
	public static String codeAt(TotpSecret secret, long step) {
		byte[] key = secret.bytes();
		try {
			Mac mac = Mac.getInstance(HMAC_ALGORITHM);
			mac.init(new SecretKeySpec(key, HMAC_ALGORITHM));
			byte[] hash = mac.doFinal(ByteBuffer.allocate(Long.BYTES).putLong(step).array());
			int offset = hash[hash.length - 1] & 0x0F;
			int binary = ((hash[offset] & 0x7F) << 24)
					| ((hash[offset + 1] & 0xFF) << 16)
					| ((hash[offset + 2] & 0xFF) << 8)
					| (hash[offset + 3] & 0xFF);
			return String.format("%0" + CODE_DIGITS + "d", binary % MODULUS);
		} catch (GeneralSecurityException exception) {
			// HmacSHA1은 모든 JDK가 제공해야 하는 알고리즘이다. 여기 오면 실행 환경이 깨진 것이다.
			throw new IllegalStateException("TOTP 계산에 실패했습니다");
		} finally {
			Arrays.fill(key, (byte) 0);
		}
	}

	// Character.isDigit는 전각 숫자도 받으므로 쓰지 않는다.
	private static boolean isWellFormed(String code) {
		if (code == null || code.length() != CODE_DIGITS) {
			return false;
		}
		for (int index = 0; index < code.length(); index++) {
			char digit = code.charAt(index);
			if (digit < '0' || digit > '9') {
				return false;
			}
		}
		return true;
	}
}
