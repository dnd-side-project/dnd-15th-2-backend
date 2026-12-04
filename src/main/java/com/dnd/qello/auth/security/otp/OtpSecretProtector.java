package com.dnd.qello.auth.security.otp;

/**
 * TOTP secret을 저장용 envelope로 암호화하고 되돌린다. envelope는 운영자 user_id에 묶여 다른 행으로 옮기면
 * 복호화되지 않는다.
 */
public interface OtpSecretProtector {

	byte[] protect(TotpSecret secret, long operatorUserId);

	TotpSecret reveal(byte[] envelope, long operatorUserId);
}
