package com.dnd.qello.auth.repository.jpa;

import java.time.Instant;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

interface SpringDataOperatorCredentialRepository
		extends
			JpaRepository<OperatorCredentialJpaEntity, Long> {

	Optional<OperatorCredentialJpaEntity> findByLoginId(String loginId);

	// 조건부 UPDATE다. 조회 후 갱신(Dirty Checking)으로 하면 두 요청이 같은 상태를 읽고 둘 다 쓴다(#377).
	// 영속성 컨텍스트를 비워 같은 트랜잭션의 뒤 조회가 갱신 전 엔티티를 읽지 않게 한다.
	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update OperatorCredentialJpaEntity e
			set e.otpSecretCiphertext = :ciphertext, e.updatedAt = :updatedAt
			where e.userId = :userId and e.otpSecretCiphertext is null
			""")
	int enrollOtpSecretIfAbsent(
			@Param("userId") long userId,
			@Param("ciphertext") byte[] ciphertext,
			@Param("updatedAt") Instant updatedAt);

	@Modifying(flushAutomatically = true, clearAutomatically = true)
	@Query("""
			update OperatorCredentialJpaEntity e
			set e.otpLastUsedStep = :step, e.failedAttemptCount = 0, e.lockedUntil = null,
				e.lastLoginAt = :succeededAt, e.updatedAt = :succeededAt
			where e.userId = :userId and (e.otpLastUsedStep is null or e.otpLastUsedStep < :step)
			""")
	int recordOtpSuccess(
			@Param("userId") long userId,
			@Param("step") long step,
			@Param("succeededAt") Instant succeededAt);

}
