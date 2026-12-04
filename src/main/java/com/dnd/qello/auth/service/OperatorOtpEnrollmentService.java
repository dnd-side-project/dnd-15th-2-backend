package com.dnd.qello.auth.service;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.auth.domain.LoginId;
import com.dnd.qello.auth.domain.OperatorCredential;
import com.dnd.qello.auth.error.AuthErrorCode;
import com.dnd.qello.auth.error.AuthException;
import com.dnd.qello.auth.repository.OperatorCredentialRepository;
import com.dnd.qello.auth.repository.OperatorOtpCredentialRepository;
import com.dnd.qello.auth.security.otp.OtpSecretProtector;
import com.dnd.qello.auth.security.otp.TotpSecret;

import lombok.RequiredArgsConstructor;

// 운영자 TOTP secret의 최초 등록(#377, ADR-0010 D1).
//
// 등록 API는 두지 않는다. 비밀번호 인증 직후 등록하게 하면 비밀번호만 아는 사람이 먼저 등록해 2차 인증을 무력화할 수
// 있다. 운영자 생성과 같은 시드 설정(OperatorSeedRunner)으로만 등록하고, 이미 등록된 secret은 덮어쓰지 않는다.
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OperatorOtpEnrollmentService {

	private final OperatorCredentialRepository credentialRepository;
	private final OperatorOtpCredentialRepository otpCredentialRepository;
	private final OtpSecretProtector secretProtector;
	private final Clock clock;

	/**
	 * secret이 없는 운영자에게만 암호화해 등록한다.
	 *
	 * @return 새로 등록했으면 true. 이미 등록돼 있으면 false
	 * @throws AuthException
	 *             loginId의 자격증명이 없으면 AUT-APP-004
	 */
	@Transactional
	public boolean enrollIfAbsent(LoginId loginId, TotpSecret secret) {
		OperatorCredential credential = credentialRepository.findByLoginId(loginId)
				.orElseThrow(() -> new AuthException(
						AuthErrorCode.CREDENTIAL_NOT_FOUND, "loginId", "대상 자격증명이 존재하지 않습니다"));
		if (credential.hasOtpSecret()) {
			return false;
		}
		byte[] envelope = secretProtector.protect(secret, credential.getUserId());
		// 동시에 기동한 다른 인스턴스가 먼저 썼으면 조건부 UPDATE가 0행이 되어 false다.
		return otpCredentialRepository.enrollOtpSecretIfAbsent(
				credential.getUserId(), credential.enrollOtp(envelope).getOtpSecretCiphertext(), Instant.now(clock));
	}
}
