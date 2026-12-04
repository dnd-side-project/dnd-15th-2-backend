package com.dnd.qello.auth.security.otp;

// TOTP secret 암호화·복호화 실패. 메시지에는 원인 분류만 담고 secret·key·암호문은 담지 않는다.
public final class OtpSecretProtectionException extends RuntimeException {

	private final Reason reason;

	public OtpSecretProtectionException(Reason reason) {
		super("OTP secret protection failed: " + reason);
		this.reason = reason;
	}

	public Reason reason() {
		return reason;
	}

	public enum Reason {
		INVALID_CONFIGURATION, INVALID_CONTEXT, INVALID_ENVELOPE, UNKNOWN_KEY, AUTHENTICATION_FAILED, ENCRYPTION_FAILED
	}
}
