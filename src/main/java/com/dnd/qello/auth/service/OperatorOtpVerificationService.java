package com.dnd.qello.auth.service;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.OptionalLong;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.auth.config.OperatorPasswordProperties;
import com.dnd.qello.auth.domain.OperatorAccessLogEntry;
import com.dnd.qello.auth.domain.OperatorAccessRequest;
import com.dnd.qello.auth.domain.OperatorCredential;
import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.repository.OperatorCredentialRepository;
import com.dnd.qello.auth.repository.OperatorOtpCredentialRepository;
import com.dnd.qello.auth.security.otp.OtpSecretProtector;
import com.dnd.qello.auth.security.otp.TotpCodeVerifier;
import com.dnd.qello.auth.security.otp.TotpSecret;

import lombok.RequiredArgsConstructor;

// 운영자 로그인의 2차 인증(#377, ADR-0010).
//
// 검사 순서는 잠금 → secret 등록 → 계정 활성 → 코드(형식·허용 창·재사용) → 조건부 갱신이다. 잠겨 있으면 코드를
// 비교하지 않는다. 형식이 틀린 코드도 실패로 센다. 형식 검사를 먼저 해 카운터를 건너뛰면 대입 통로가 생긴다.
//
// 판정은 모두 접근 기록(OTP_SUCCEEDED·OTP_FAILED)에 남기고, 로그인과 같이 판정 트랜잭션 안에서 기록한다. 세션 ID
// 재발급과 권한 교체는 이 트랜잭션이 커밋된 뒤 컨트롤러가 한다.
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorOtpVerificationService {

	private final OperatorCredentialRepository credentialRepository;
	private final OperatorOtpCredentialRepository otpCredentialRepository;
	private final AccountRepository accountRepository;
	private final OtpSecretProtector secretProtector;
	private final OperatorAccessLogRecorder accessLogRecorder;
	private final OperatorPasswordProperties passwordProperties;
	private final Clock clock;

	/**
	 * OTP 코드를 검증하고, 통과하면 운영자 id와 비밀번호 변경 필요 여부를 돌려준다.
	 *
	 * @param userId
	 *            비밀번호를 통과한 OTP 대기 세션의 운영자 id
	 * @param code
	 *            제출한 코드. 로그·예외·접근 기록에 남기지 않는다
	 * @throws AuthException
	 *             틀린 코드·형식 위반·재사용은 AUT-APP-011, 잠금은 AUT-APP-002, 미등록은 AUT-APP-013
	 */
	// noRollbackFor가 없으면 실패 카운터 증가와 OTP_FAILED 기록이 예외와 함께 rollback되어 잠금이 걸리지 않는다.
	@Transactional(noRollbackFor = AuthException.class)
	public OperatorLoginResult verify(long userId, String code, OperatorAccessRequest accessRequest) {
		Instant now = Instant.now(clock);
		OperatorCredential credential = credentialRepository.findByUserId(userId)
				.orElseThrow(() -> rejected(userId, AuthErrorCode.CREDENTIAL_NOT_FOUND, accessRequest, now));
		if (credential.isLockedAt(now)) {
			throw rejected(userId, AuthErrorCode.CREDENTIAL_LOCKED, accessRequest, now);
		}
		if (!credential.hasOtpSecret()) {
			throw rejected(userId, AuthErrorCode.OTP_NOT_ENROLLED, accessRequest, now);
		}
		requireActiveAccount(userId, accessRequest, now);

		OptionalLong step = unusedMatchingStep(credential, code, now);
		if (step.isEmpty()) {
			credentialRepository.updateLoginState(credential.recordFailure(now));
			throw rejected(userId, AuthErrorCode.OTP_MISMATCH, accessRequest, now);
		}
		OperatorCredential succeeded = credential.recordOtpSuccess(step.getAsLong(), now);
		if (!otpCredentialRepository.recordOtpSuccess(succeeded)) {
			// 같은 코드를 먼저 통과시킨 요청이 있다. 재사용과 같이 실패로 센다. 처음 읽은 값으로 실패를 더하면 앞선 요청이
			// 지운 카운터와 마지막 로그인 시각을 오래된 값으로 덮어쓰므로, 그 요청이 커밋한 행을 다시 읽어 더한다.
			recordFailureOnLatest(userId, now);
			throw rejected(userId, AuthErrorCode.OTP_MISMATCH, accessRequest, now);
		}
		accessLogRecorder.recordWithinTransaction(OperatorAccessLogEntry.otpSucceeded(userId, accessRequest, now));
		return new OperatorLoginResult(userId, succeeded.requiresPasswordChangeAt(now, passwordProperties.maxAge()));
	}

	// 허용 창 안에서 일치하고 아직 통과하지 않은 step. 최근 step이 이미 쓰였으면 그보다 이전 step도 쓰인 것이다.
	private OptionalLong unusedMatchingStep(OperatorCredential credential, String code, Instant now) {
		TotpSecret secret = secretProtector.reveal(credential.getOtpSecretCiphertext(), credential.getUserId());
		OptionalLong step = TotpCodeVerifier.matchingStep(secret, code, now);
		if (step.isPresent() && credential.isOtpStepUsed(step.getAsLong())) {
			return OptionalLong.empty();
		}
		return step;
	}

	private void recordFailureOnLatest(long userId, Instant now) {
		credentialRepository.findByUserId(userId)
				.ifPresent(latest -> credentialRepository.updateLoginState(latest.recordFailure(now)));
	}

	// 비밀번호 단계 뒤에 계정이 차단·삭제됐을 수 있다. OTP 단계에서도 확인해야 상태 변경이 새 세션에 반영된다.
	private void requireActiveAccount(long userId, OperatorAccessRequest accessRequest, Instant now) {
		Optional<Account> account = accountRepository.findById(userId);
		if (account.isEmpty() || account.get().getStatus() != AccountStatus.ACTIVE) {
			throw rejected(userId, AuthErrorCode.ACCOUNT_NOT_ACTIVE, accessRequest, now);
		}
	}

	// 거절을 기록하고 던질 예외를 만든다. field와 reason에 제출한 코드를 담지 않는다.
	private AuthException rejected(
			long userId, AuthErrorCode errorCode, OperatorAccessRequest accessRequest, Instant now) {
		accessLogRecorder.recordWithinTransaction(
				OperatorAccessLogEntry.otpFailed(userId, errorCode, accessRequest, now));
		return new AuthException(errorCode, null, reasonOf(errorCode));
	}

	private static String reasonOf(AuthErrorCode errorCode) {
		return switch (errorCode) {
			case CREDENTIAL_LOCKED -> "잠금이 해제된 뒤 다시 시도해 주세요";
			case ACCOUNT_NOT_ACTIVE -> "사용할 수 없는 계정입니다";
			case OTP_NOT_ENROLLED -> "2차 인증이 등록되지 않은 계정입니다";
			case CREDENTIAL_NOT_FOUND -> "자격증명을 찾을 수 없습니다";
			default -> "인증 코드가 올바르지 않습니다";
		};
	}
}
