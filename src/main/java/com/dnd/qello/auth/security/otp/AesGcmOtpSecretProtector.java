package com.dnd.qello.auth.security.otp;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Objects;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import com.dnd.qello.auth.config.OperatorOtpProperties;

// AES-256-GCM envelope: 버전(1) | key id 길이(1) | key id | nonce(12) | 암호문 + tag(16).
//
// AAD에 header, 용도 문자열, 운영자 user_id를 넣는다. key id를 바꿔치거나 다른 운영자 행으로 암호문을 옮기면 tag 검증이
// 실패한다. 형식은 좌표 envelope(ADR-0009)와 같고 용도 문자열과 key가 다르다(ADR-0010 D2).
@Component
public final class AesGcmOtpSecretProtector implements OtpSecretProtector {

	private static final byte VERSION = 1;
	private static final int HEADER_FIXED_BYTES = 2;
	private static final int NONCE_LENGTH_BYTES = 12;
	private static final int TAG_LENGTH_BITS = 128;
	private static final int MIN_CIPHERTEXT_BYTES = TotpSecret.MIN_LENGTH_BYTES + TAG_LENGTH_BITS / Byte.SIZE;
	private static final byte[] PURPOSE = "operator-otp-secret".getBytes(StandardCharsets.UTF_8);

	private final OtpSecretKeyRing keyRing;
	private final SecureRandom secureRandom;

	@Autowired
	public AesGcmOtpSecretProtector(OperatorOtpProperties properties) {
		this(properties.keyRing());
	}

	public AesGcmOtpSecretProtector(OtpSecretKeyRing keyRing) {
		this.keyRing = Objects.requireNonNull(keyRing, "keyRing");
		this.secureRandom = new SecureRandom();
	}

	@Override
	public byte[] protect(TotpSecret secret, long operatorUserId) {
		validateContext(secret, operatorUserId);
		byte[] plaintext = secret.bytes();
		byte[] keyId = keyRing.currentKeyId().getBytes(StandardCharsets.UTF_8);
		byte[] header = ByteBuffer.allocate(HEADER_FIXED_BYTES + keyId.length)
				.put(VERSION).put((byte) keyId.length).put(keyId).array();
		byte[] nonce = new byte[NONCE_LENGTH_BYTES];
		secureRandom.nextBytes(nonce);
		try {
			Cipher cipher = cipher(Cipher.ENCRYPT_MODE, keyRing.currentKeyId(), nonce, header, operatorUserId);
			byte[] ciphertext = cipher.doFinal(plaintext);
			return ByteBuffer.allocate(header.length + nonce.length + ciphertext.length)
					.put(header).put(nonce).put(ciphertext).array();
		} catch (GeneralSecurityException exception) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.ENCRYPTION_FAILED);
		} finally {
			Arrays.fill(plaintext, (byte) 0);
		}
	}

	@Override
	public TotpSecret reveal(byte[] envelope, long operatorUserId) {
		if (operatorUserId <= 0) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.INVALID_CONTEXT);
		}
		validateEnvelope(envelope);
		int headerLength = HEADER_FIXED_BYTES + Byte.toUnsignedInt(envelope[1]);
		String keyId = new String(envelope, HEADER_FIXED_BYTES, headerLength - HEADER_FIXED_BYTES,
				StandardCharsets.UTF_8);
		byte[] header = Arrays.copyOf(envelope, headerLength);
		byte[] nonce = Arrays.copyOfRange(envelope, headerLength, headerLength + NONCE_LENGTH_BYTES);
		int ciphertextOffset = headerLength + NONCE_LENGTH_BYTES;
		byte[] plaintext = null;
		try {
			Cipher cipher = cipher(Cipher.DECRYPT_MODE, keyId, nonce, header, operatorUserId);
			plaintext = cipher.doFinal(envelope, ciphertextOffset, envelope.length - ciphertextOffset);
			return TotpSecret.fromBytes(plaintext);
		} catch (GeneralSecurityException exception) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.AUTHENTICATION_FAILED);
		} finally {
			if (plaintext != null) {
				Arrays.fill(plaintext, (byte) 0);
			}
		}
	}

	private Cipher cipher(int mode, String keyId, byte[] nonce, byte[] header, long operatorUserId)
			throws GeneralSecurityException {
		Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
		cipher.init(mode, keyRing.key(keyId), new GCMParameterSpec(TAG_LENGTH_BITS, nonce));
		cipher.updateAAD(header);
		cipher.updateAAD(PURPOSE);
		cipher.updateAAD(ByteBuffer.allocate(Long.BYTES).putLong(operatorUserId).array());
		return cipher;
	}

	private static void validateContext(TotpSecret secret, long operatorUserId) {
		if (secret == null || operatorUserId <= 0) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.INVALID_CONTEXT);
		}
	}

	private static void validateEnvelope(byte[] envelope) {
		if (envelope == null || envelope.length < HEADER_FIXED_BYTES + 1 || envelope[0] != VERSION) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.INVALID_ENVELOPE);
		}
		int keyIdLength = Byte.toUnsignedInt(envelope[1]);
		if (keyIdLength == 0
				|| envelope.length < HEADER_FIXED_BYTES + keyIdLength + NONCE_LENGTH_BYTES + MIN_CIPHERTEXT_BYTES) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.INVALID_ENVELOPE);
		}
	}
}
