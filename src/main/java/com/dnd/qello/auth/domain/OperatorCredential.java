package com.dnd.qello.auth.domain;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;

import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.security.PasswordHash;

// 백오피스 운영자의 자격증명.
//
// 계정(Account)과 분리된 애그리거트다. 비밀번호와 잠금 상태가 한곳에 있어야
// "연속 실패 임계치를 넘으면 잠근다"는 규칙을 이 객체 혼자 지킬 수 있다.
// 근거는 docs/adr/0006-split-operator-and-device-authentication.md에 있다.
//
// TOTP 2차 인증(#377, ADR-0010)의 secret 암호문과 마지막 통과 step도 여기 둔다. 비밀번호 실패와 OTP 실패를 같은
// 카운터로 합산해 잠그려면 두 값이 한 애그리거트에 있어야 한다. 비밀번호 성공은 실패 기록을 지우지 않고 OTP 성공만
// 지운다. 비밀번호 성공이 지우면 비밀번호를 아는 사람이 재로그인으로 카운터를 비워 OTP를 끝없이 대입할 수 있다.
public final class OperatorCredential {

	public static final int MAX_FAILED_ATTEMPTS = 5;
	public static final Duration LOCK_DURATION = Duration.ofMinutes(15);

	private final Long userId;
	private final LoginId loginId;
	private final PasswordHash passwordHash;
	private final int failedAttemptCount;
	private final Instant lockedUntil;
	private final Instant passwordUpdatedAt;
	// 초기 비밀번호 여부(#376). 시드로 발급한 비밀번호는 운영자가 직접 바꾸기 전까지 true다.
	private final boolean passwordChangeRequired;
	private final Instant lastLoginAt;
	// AES-GCM envelope(AesGcmOtpSecretProtector). null이면 OTP 미등록이다.
	private final byte[] otpSecretCiphertext;
	// 마지막으로 통과한 TOTP time step. 이 값 이하 step의 코드는 다시 받지 않는다.
	private final Long otpLastUsedStep;

	private OperatorCredential(
			Long userId,
			LoginId loginId,
			PasswordHash passwordHash,
			int failedAttemptCount,
			Instant lockedUntil,
			Instant passwordUpdatedAt,
			boolean passwordChangeRequired,
			Instant lastLoginAt,
			byte[] otpSecretCiphertext,
			Long otpLastUsedStep) {
		this.userId = requireValue(userId, "userId");
		this.loginId = requireValue(loginId, "loginId");
		this.passwordHash = requireValue(passwordHash, "passwordHash");
		this.failedAttemptCount = validateFailedAttemptCount(failedAttemptCount);
		this.lockedUntil = lockedUntil;
		this.passwordUpdatedAt = requireValue(passwordUpdatedAt, "passwordUpdatedAt");
		this.passwordChangeRequired = passwordChangeRequired;
		this.lastLoginAt = lastLoginAt;
		this.otpSecretCiphertext = validateOtpSecretCiphertext(otpSecretCiphertext);
		this.otpLastUsedStep = validateOtpLastUsedStep(otpLastUsedStep);
	}

	// 발급한 비밀번호는 시드 설정으로 받은 값이라 운영자 본인이 정한 비밀번호가 아니다. 첫 로그인에서
	// 바꾸게 하려고 변경 필요 상태로 시작한다.
	public static OperatorCredential issue(
			Long userId,
			LoginId loginId,
			PasswordHash passwordHash,
			Instant issuedAt) {
		return new OperatorCredential(userId, loginId, passwordHash, 0, null, issuedAt, true, null, null, null);
	}

	// OTP를 등록하지 않은 자격증명을 복원한다.
	public static OperatorCredential restore(
			Long userId,
			LoginId loginId,
			PasswordHash passwordHash,
			int failedAttemptCount,
			Instant lockedUntil,
			Instant passwordUpdatedAt,
			boolean passwordChangeRequired,
			Instant lastLoginAt) {
		return restore(userId, loginId, passwordHash, failedAttemptCount, lockedUntil,
				passwordUpdatedAt, passwordChangeRequired, lastLoginAt, null, null);
	}

	public static OperatorCredential restore(
			Long userId,
			LoginId loginId,
			PasswordHash passwordHash,
			int failedAttemptCount,
			Instant lockedUntil,
			Instant passwordUpdatedAt,
			boolean passwordChangeRequired,
			Instant lastLoginAt,
			byte[] otpSecretCiphertext,
			Long otpLastUsedStep) {
		return new OperatorCredential(userId, loginId, passwordHash, failedAttemptCount, lockedUntil,
				passwordUpdatedAt, passwordChangeRequired, lastLoginAt, otpSecretCiphertext, otpLastUsedStep);
	}

	// 잠금은 시각 비교로만 판단한다. 별도 상태 컬럼을 두면 잠금 해제 시각이 지난 뒤에도
	// 누군가 상태를 되돌려야 풀리는 구조가 된다.
	public boolean isLockedAt(Instant now) {
		requireValue(now, "now");
		return lockedUntil != null && lockedUntil.isAfter(now);
	}

	// 실패를 한 번 기록한다. 임계치에 도달하면 잠근다.
	public OperatorCredential recordFailure(Instant failedAt) {
		requireValue(failedAt, "failedAt");
		int nextCount = failedAttemptCount + 1;
		Instant nextLockedUntil = nextCount >= MAX_FAILED_ATTEMPTS
				? failedAt.plus(LOCK_DURATION)
				: lockedUntil;
		return new OperatorCredential(userId, loginId, passwordHash, nextCount, nextLockedUntil,
				passwordUpdatedAt, passwordChangeRequired, lastLoginAt, otpSecretCiphertext, otpLastUsedStep);
	}

	public boolean hasOtpSecret() {
		return otpSecretCiphertext != null;
	}

	// 처음 한 번만 등록한다. 이미 있는 secret을 덮어쓰면 등록 경로가 secret 교체 경로가 된다(ADR-0010 D1).
	public OperatorCredential enrollOtp(byte[] secretCiphertext) {
		requireValue(secretCiphertext, "otpSecretCiphertext");
		if (hasOtpSecret()) {
			throw new AuthException(AuthErrorCode.INVALID_CREDENTIAL_STATE, "otpSecretCiphertext",
					"이미 OTP가 등록된 자격증명입니다");
		}
		return new OperatorCredential(userId, loginId, passwordHash, failedAttemptCount, lockedUntil,
				passwordUpdatedAt, passwordChangeRequired, lastLoginAt, secretCiphertext, otpLastUsedStep);
	}

	// 마지막으로 통과한 step 이하이면 이미 쓴 코드다. 허용 창의 이전 step도 여기서 함께 막힌다.
	public boolean isOtpStepUsed(long step) {
		return otpLastUsedStep != null && step <= otpLastUsedStep;
	}

	// 2차 인증까지 끝난 로그인. 실패 기록과 잠금을 지우고 통과한 step과 로그인 시각을 남긴다.
	public OperatorCredential recordOtpSuccess(long step, Instant succeededAt) {
		requireValue(succeededAt, "succeededAt");
		if (isOtpStepUsed(step)) {
			throw new AuthException(AuthErrorCode.INVALID_CREDENTIAL_STATE, "otpLastUsedStep",
					"이미 사용한 OTP step입니다");
		}
		return new OperatorCredential(userId, loginId, passwordHash, 0, null, passwordUpdatedAt,
				passwordChangeRequired, succeededAt, otpSecretCiphertext, step);
	}

	// 운영자가 직접 바꾼 비밀번호다. 변경 필요 상태와 실패 기록, 잠금을 함께 지운다.
	public OperatorCredential changePassword(PasswordHash newPasswordHash, Instant changedAt) {
		requireValue(newPasswordHash, "passwordHash");
		requireValue(changedAt, "changedAt");
		return new OperatorCredential(userId, loginId, newPasswordHash, 0, null, changedAt, false, lastLoginAt,
				otpSecretCiphertext, otpLastUsedStep);
	}

	/**
	 * 비밀번호를 바꿔야 하는지 판정한다(#376). 초기 비밀번호이거나, 마지막 변경 후 maxAge가 지났으면 true다.
	 *
	 * <p>
	 * 마지막 변경 시각 + maxAge가 되는 순간부터 만료다. 세션 절대
	 * 만료(OperatorSessionAbsoluteTimeoutFilter)와 같은 경계 규칙이다.
	 */
	public boolean requiresPasswordChangeAt(Instant now, Duration maxAge) {
		requireValue(now, "now");
		requireValue(maxAge, "maxAge");
		return passwordChangeRequired || !now.isBefore(passwordUpdatedAt.plus(maxAge));
	}

	public Long getUserId() {
		return userId;
	}

	public LoginId getLoginId() {
		return loginId;
	}

	public PasswordHash getPasswordHash() {
		return passwordHash;
	}

	public int getFailedAttemptCount() {
		return failedAttemptCount;
	}

	public Instant getLockedUntil() {
		return lockedUntil;
	}

	public Instant getPasswordUpdatedAt() {
		return passwordUpdatedAt;
	}

	public boolean isPasswordChangeRequired() {
		return passwordChangeRequired;
	}

	public Instant getLastLoginAt() {
		return lastLoginAt;
	}

	public byte[] getOtpSecretCiphertext() {
		return otpSecretCiphertext == null ? null : otpSecretCiphertext.clone();
	}

	public Long getOtpLastUsedStep() {
		return otpLastUsedStep;
	}

	private static <T> T requireValue(T value, String field) {
		if (value == null) {
			throw new AuthException(
					AuthErrorCode.REQUIRED_VALUE_MISSING, field, field + "은 필수입니다");
		}
		return value;
	}

	private static byte[] validateOtpSecretCiphertext(byte[] ciphertext) {
		if (ciphertext == null) {
			return null;
		}
		if (ciphertext.length == 0) {
			throw new AuthException(AuthErrorCode.INVALID_CREDENTIAL_STATE, "otpSecretCiphertext",
					"otpSecretCiphertext는 비어 있을 수 없습니다");
		}
		return Arrays.copyOf(ciphertext, ciphertext.length);
	}

	private static Long validateOtpLastUsedStep(Long step) {
		if (step != null && step < 0) {
			throw new AuthException(AuthErrorCode.INVALID_CREDENTIAL_STATE, "otpLastUsedStep",
					"otpLastUsedStep은 음수일 수 없습니다");
		}
		return step;
	}

	private static int validateFailedAttemptCount(int failedAttemptCount) {
		if (failedAttemptCount < 0) {
			throw new AuthException(
					AuthErrorCode.INVALID_CREDENTIAL_STATE,
					"failedAttemptCount",
					"failedAttemptCount는 음수일 수 없습니다");
		}
		return failedAttemptCount;
	}

}
