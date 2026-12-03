package com.dnd.qello.auth.security.otp;

import java.io.ByteArrayOutputStream;
import java.util.Arrays;

import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;

/**
 * 운영자 TOTP secret(ADR-0010).
 *
 * <p>
 * 원래 값을 서버가 다시 써야 해서 해시가 아니라 암호화해 저장한다(AesGcmOtpSecretProtector). 값은 이 패키지 밖으로
 * 꺼내지 않고, 문자열 표현과 예외 메시지에 넣지 않는다.
 */
public final class TotpSecret {

	// RFC 4226 4절이 권하는 최소 길이(160비트).
	public static final int MIN_LENGTH_BYTES = 20;

	private static final String BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
	private static final int BITS_PER_CHAR = 5;

	private final byte[] value;

	private TotpSecret(byte[] value) {
		if (value == null || value.length < MIN_LENGTH_BYTES) {
			throw invalid();
		}
		this.value = value.clone();
	}

	/**
	 * 시드 설정의 Base32(RFC 4648) 문자열을 읽는다. 대소문자를 가리지 않고 끝의 '=' padding은 있어도 없어도 된다.
	 *
	 * @throws AuthException
	 *             Base32가 아니거나 160비트보다 짧으면 AUT-VAL-006. 메시지에 입력값을 담지 않는다
	 */
	public static TotpSecret fromBase32(String encoded) {
		if (encoded == null) {
			throw invalid();
		}
		String body = stripPadding(encoded);
		if (body.isEmpty()) {
			throw invalid();
		}
		ByteArrayOutputStream decoded = new ByteArrayOutputStream();
		int buffer = 0;
		int bufferedBits = 0;
		for (int index = 0; index < body.length(); index++) {
			int symbol = BASE32_ALPHABET.indexOf(Character.toUpperCase(body.charAt(index)));
			if (symbol < 0) {
				throw invalid();
			}
			buffer = (buffer << BITS_PER_CHAR) | symbol;
			bufferedBits += BITS_PER_CHAR;
			if (bufferedBits >= Byte.SIZE) {
				bufferedBits -= Byte.SIZE;
				decoded.write((buffer >> bufferedBits) & 0xFF);
			}
		}
		byte[] bytes = decoded.toByteArray();
		try {
			return new TotpSecret(bytes);
		} finally {
			Arrays.fill(bytes, (byte) 0);
		}
	}

	static TotpSecret fromBytes(byte[] value) {
		return new TotpSecret(value);
	}

	// 호출자가 다 쓰면 0으로 지울 수 있게 사본을 준다.
	byte[] bytes() {
		return value.clone();
	}

	private static String stripPadding(String encoded) {
		int end = encoded.length();
		while (end > 0 && encoded.charAt(end - 1) == '=') {
			end--;
		}
		return encoded.substring(0, end);
	}

	private static AuthException invalid() {
		return new AuthException(AuthErrorCode.INVALID_TOTP_SECRET, "totpSecret",
				"TOTP secret은 160비트 이상의 Base32 값이어야 합니다");
	}

	@Override
	public String toString() {
		return "TotpSecret[REDACTED]";
	}
}
