package com.dnd.qello.account.repository.jpa;

import java.time.Instant;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.common.persistence.JpaAuditableEntity;

import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "user_account")
@Getter(AccessLevel.PACKAGE)
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class AccountJpaEntity extends JpaAuditableEntity {

	@Id
	@GeneratedValue(strategy = GenerationType.IDENTITY)
	private Long id;

	@Enumerated(EnumType.STRING)
	@Column(name = "role", nullable = false, length = 20)
	private AccountRole role;

	@Enumerated(EnumType.STRING)
	@Column(name = "status", nullable = false, length = 20)
	private AccountStatus status;

	@Column(name = "country_code", length = 2)
	private String countryCode;

	@Column(name = "coarse_region_code", nullable = false, length = 100)
	private String coarseRegionCode;

	@Column(name = "locale", nullable = false, length = 35)
	private String locale;

	@Column(name = "timezone", nullable = false, length = 64)
	private String timezone;

	// TODO(#48): Nickname Null 허용 유무 논의
	@Column(name = "nickname", length = 50)
	private String nickname;

	// null이면 기본 이미지를 사용한다. 참조 무결성과 소유권은 fk_user_account_profile_image
	// 복합 FK가 강제하므로 JPA 연관을 두지 않고 식별자만 보관한다.
	@Column(name = "profile_image_media_id")
	private Long profileImageMediaId;

	// 본인 요청으로 닉네임을 마지막으로 바꾼 시각. 가입 때 정한 닉네임은 NULL로 남는다(#315).
	@Column(name = "nickname_changed_at")
	private Instant nicknameChangedAt;

	@Column(name = "deleted_at")
	private Instant deletedAt;

	// 탈퇴를 요청한 시각. WITHDRAWAL_PENDING일 때만 값이 있다(#337,
	// ck_user_account_withdrawal_requested_at).
	@Column(name = "withdrawal_requested_at")
	private Instant withdrawalRequestedAt;

	@Column(name = "age_over_14_confirmed_at", updatable = false)
	private Instant ageOver14ConfirmedAt;

	// 같은 계정을 동시에 수정한 요청 중 뒤늦은 쪽을 거절한다. 값은 Hibernate가 관리하므로
	// 도메인이나 Mapper가 읽거나 쓰지 않는다.
	@Version
	@Column(name = "version", nullable = false)
	private Long version;

	AccountJpaEntity(
			AccountRole role,
			AccountStatus status,
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Instant ageOver14ConfirmedAt) {
		this.role = role;
		this.status = status;
		this.countryCode = countryCode;
		this.coarseRegionCode = coarseRegionCode;
		this.locale = locale;
		this.timezone = timezone;
		// TODO(#48): Nickname Null 허용 유무 논의
		this.nickname = nickname;
		this.ageOver14ConfirmedAt = ageOver14ConfirmedAt;
	}

	void updateProfile(
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Instant nicknameChangedAt) {
		this.coarseRegionCode = coarseRegionCode;
		this.locale = locale;
		this.timezone = timezone;
		this.nickname = nickname;
		this.nicknameChangedAt = nicknameChangedAt;
	}

	void updateProfileImage(Long profileImageMediaId) {
		this.profileImageMediaId = profileImageMediaId;
	}

	void updateStatus(AccountStatus status, Instant deletedAt, Instant withdrawalRequestedAt) {
		this.status = status;
		this.deletedAt = deletedAt;
		this.withdrawalRequestedAt = withdrawalRequestedAt;
	}

	void clearNickname() {
		this.nickname = null;
	}

}
