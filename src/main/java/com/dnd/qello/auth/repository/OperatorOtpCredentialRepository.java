package com.dnd.qello.auth.repository;

import java.time.Instant;

import com.dnd.qello.auth.domain.OperatorCredential;

/**
 * 운영자 자격증명의 OTP 상태 갱신(#377). 두 갱신 모두 조건부 UPDATE라 조회 후 덮어쓰는 기존 갱신 경로와 나눠 둔다.
 */
public interface OperatorOtpCredentialRepository {

	/**
	 * OTP secret 암호문이 비어 있을 때만 쓴다. 이미 등록된 secret은 덮어쓰지 않는다.
	 *
	 * @return 썼으면 true. 이미 등록됐거나 자격증명이 없으면 false
	 */
	boolean enrollOtpSecretIfAbsent(long userId, byte[] secretCiphertext, Instant enrolledAt);

	/**
	 * OTP 성공을 기록한다. 마지막 사용 step, 실패 횟수 0, 잠금 해제, 마지막 로그인 시각을 한 UPDATE로 쓴다. 저장된 마지막
	 * 사용 step이 credential의 step보다 작을 때만 쓰므로 같은 코드를 동시에 제출해도 하나만 성공한다.
	 *
	 * @param credential
	 *            {@code OperatorCredential.recordOtpSuccess}로 만든 자격증명
	 * @return 썼으면 true. 다른 요청이 같은 step 이상을 먼저 기록했으면 false
	 */
	boolean recordOtpSuccess(OperatorCredential credential);
}
