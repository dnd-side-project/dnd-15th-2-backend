package com.dnd.qello.auth.config;

import java.util.Base64;
import java.util.HashMap;
import java.util.Map;

import org.springframework.boot.context.properties.ConfigurationProperties;

import com.dnd.qello.auth.security.otp.OtpSecretKeyRing;
import com.dnd.qello.auth.security.otp.OtpSecretProtectionException;

// 운영자 TOTP secret 암호화 key(ADR-0010 D2).
//
// 값은 환경변수(QELLO_OPERATOR_OTP_*)로만 주입한다. current key가 없으면 바인딩 단계에서 기동을 실패시킨다. key가
// 없을 때 OTP를 건너뛰면 설정 누락만으로 2차 인증이 조용히 꺼진다. 좌표 key와 같은 값을 쓰지 않는다.
@ConfigurationProperties(prefix = "qello.auth.operator-otp")
public record OperatorOtpProperties(
		String currentKeyId,
		String currentKeyBase64,
		String previousKeyId,
		String previousKeyBase64) {

	public OperatorOtpProperties {
		buildKeyRing(currentKeyId, currentKeyBase64, previousKeyId, previousKeyBase64);
	}

	public OtpSecretKeyRing keyRing() {
		return buildKeyRing(currentKeyId, currentKeyBase64, previousKeyId, previousKeyBase64);
	}

	private static OtpSecretKeyRing buildKeyRing(String currentId, String currentBase64,
			String previousId, String previousBase64) {
		if (isBlank(currentId) || isBlank(currentBase64)) {
			throw invalidConfiguration();
		}
		boolean hasPreviousId = !isBlank(previousId);
		boolean hasPreviousKey = !isBlank(previousBase64);
		if (hasPreviousId != hasPreviousKey || currentId.equals(previousId)) {
			throw invalidConfiguration();
		}
		Map<String, byte[]> keys = new HashMap<>();
		keys.put(currentId, decode(currentBase64));
		if (hasPreviousId) {
			keys.put(previousId, decode(previousBase64));
		}
		return new OtpSecretKeyRing(currentId, keys);
	}

	private static boolean isBlank(String value) {
		return value == null || value.isBlank();
	}

	private static byte[] decode(String base64) {
		try {
			return Base64.getDecoder().decode(base64);
		} catch (IllegalArgumentException exception) {
			throw invalidConfiguration();
		}
	}

	private static OtpSecretProtectionException invalidConfiguration() {
		return new OtpSecretProtectionException(OtpSecretProtectionException.Reason.INVALID_CONFIGURATION);
	}

	@Override
	public String toString() {
		return "OperatorOtpProperties[REDACTED]";
	}
}
