package com.dnd.qello.auth.security.otp;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import javax.crypto.spec.SecretKeySpec;

// TOTP secret 전용 AES-256 key ring(ADR-0010 D2). 좌표 key ring(direction/security)과 구조는 같지만 key를 공유하지
// 않으려고 따로 둔다. current로 암호화하고, 회전 중에는 previous로 쓴 암호문도 읽는다.
public final class OtpSecretKeyRing {

	private static final int KEY_LENGTH_BYTES = 32;
	private static final int MAX_KEY_ID_BYTES = 255;

	private final String currentKeyId;
	private final Map<String, SecretKeySpec> keys;

	public OtpSecretKeyRing(String currentKeyId, Map<String, byte[]> keys) {
		if (!validKeyId(currentKeyId) || keys == null || keys.isEmpty() || keys.size() > 2
				|| !keys.containsKey(currentKeyId)) {
			throw invalidConfiguration();
		}
		Map<String, SecretKeySpec> copiedKeys = new HashMap<>();
		for (Map.Entry<String, byte[]> entry : keys.entrySet()) {
			byte[] material = entry.getValue();
			if (!validKeyId(entry.getKey()) || material == null || material.length != KEY_LENGTH_BYTES) {
				throw invalidConfiguration();
			}
			copiedKeys.put(entry.getKey(), new SecretKeySpec(material, "AES"));
		}
		this.currentKeyId = currentKeyId;
		this.keys = Map.copyOf(copiedKeys);
	}

	String currentKeyId() {
		return currentKeyId;
	}

	SecretKeySpec key(String keyId) {
		SecretKeySpec key = keys.get(keyId);
		if (key == null) {
			throw new OtpSecretProtectionException(OtpSecretProtectionException.Reason.UNKNOWN_KEY);
		}
		return key;
	}

	private static boolean validKeyId(String keyId) {
		return keyId != null && !keyId.isBlank() && keyId.getBytes(StandardCharsets.UTF_8).length <= MAX_KEY_ID_BYTES;
	}

	private static OtpSecretProtectionException invalidConfiguration() {
		return new OtpSecretProtectionException(OtpSecretProtectionException.Reason.INVALID_CONFIGURATION);
	}

	@Override
	public String toString() {
		return "OtpSecretKeyRing[REDACTED]";
	}
}
