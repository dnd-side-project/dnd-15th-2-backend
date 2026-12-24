package com.dnd.qello.account.domain;

import java.text.Normalizer;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Pattern;

import com.dnd.qello.account.error.AccountErrorCode;
import com.dnd.qello.account.error.AccountException;

public final class Account {

	private static final int REGION_CODE_MAX_LENGTH = 100;
	private static final Pattern COUNTRY_CODE_PATTERN = Pattern.compile("^[A-Z]{2}$");
	private static final int LOCALE_MAX_LENGTH = 35;
	private static final int TIMEZONE_MAX_LENGTH = 64;
	private static final int NICKNAME_MAX_LENGTH = 50;
	// Cc(제어)·Cf(서식: zero-width·BOM·방향 제어). 공백류와 ZWJ는 여기서 지우지 않고 뒤 단계에서 다룬다.
	private static final Pattern NICKNAME_HIDDEN_CHARACTERS = Pattern.compile("[\\p{Cc}\\p{Cf}&&[^\\s\\u200D]]");
	private static final Pattern NICKNAME_WHITESPACE_RUN = Pattern.compile("(?U)\\s+");
	private static final int ZERO_WIDTH_JOINER = 0x200D;

	private final Long id;
	private final AccountRole role;
	private final AccountStatus status;
	private final String countryCode;
	private final String coarseRegionCode;
	private final String locale;
	private final String timezone;
	private final String nickname;
	private final Long profileImageMediaId;
	private final Instant nicknameChangedAt;
	private final Instant deletedAt;
	private final Instant withdrawalRequestedAt;
	private final Instant ageOver14ConfirmedAt;

	private Account(
			Long id,
			AccountRole role,
			AccountStatus status,
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Long profileImageMediaId,
			Instant nicknameChangedAt,
			Instant deletedAt,
			Instant withdrawalRequestedAt,
			Instant ageOver14ConfirmedAt) {
		this.id = validateId(id);
		this.role = requireValue(role, "role");
		this.status = requireValue(status, "status");
		this.countryCode = validateCountryCode(role, countryCode);
		this.coarseRegionCode = requireText(
				coarseRegionCode, "coarseRegionCode", REGION_CODE_MAX_LENGTH);
		this.locale = requireText(locale, "locale", LOCALE_MAX_LENGTH);
		this.timezone = requireTimezone(timezone);
		this.nickname = validateNickname(nickname);
		this.profileImageMediaId = validateProfileImageMediaId(profileImageMediaId);
		this.nicknameChangedAt = nicknameChangedAt;
		this.deletedAt = deletedAt;
		this.withdrawalRequestedAt = withdrawalRequestedAt;
		this.ageOver14ConfirmedAt = ageOver14ConfirmedAt;
		validateDeletionState(status, deletedAt);
		validateWithdrawalState(status, withdrawalRequestedAt);
	}

	/**
	 * 확인 기록을 제공하지 않는 기존 호출자의 일반 사용자 생성 경로.
	 */
	public static Account createUser(
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname) {
		return createUser(countryCode, coarseRegionCode, locale, timezone, nickname, null);
	}

	/**
	 * 일반 사용자 생성. 확인 시각이 주어지면 최초 저장에 포함한다.
	 *
	 * <p>
	 * 프로필 이미지는 여기서 받지 않는다. 자산의 소유자와 상태를 검증한 뒤에만 붙일 수 있고 그 검증은 서비스 계층의 몫이므로, 생성은 항상
	 * 기본 이미지 상태(null)에서 시작하고 {@link #withProfileImage(long)}로 합성한다.
	 */
	public static Account createUser(
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Instant ageOver14ConfirmedAt) {
		return new Account(
				null,
				AccountRole.USER,
				AccountStatus.ACTIVE,
				countryCode,
				coarseRegionCode,
				locale,
				timezone,
				normalizeNewNickname(nickname),
				null,
				null,
				null,
				null,
				ageOver14ConfirmedAt);
	}

	/**
	 * 관리자 계정 생성. 일반 가입 유스케이스에서는 호출할 수 없다.
	 *
	 * <p>
	 * 자격증명은 이 애그리거트에 없다. 운영자 생성은 계정 생성과 {@code operator_credential} 생성 두 단계로 나뉜다.
	 * 근거는 {@code docs/adr/0006-split-operator-and-device-authentication.md}에 있다.
	 */
	public static Account createOperator(
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname) {
		return new Account(
				null,
				AccountRole.OPERATOR,
				AccountStatus.ACTIVE,
				null,
				coarseRegionCode,
				locale,
				timezone,
				normalizeNewNickname(nickname),
				null,
				null,
				null,
				null,
				null);
	}

	/**
	 * 영속화된 계정을 복원한다. id가 없는 상태는 신규 생성 경로와 구분되어야 하므로 허용하지 않는다.
	 *
	 * <p>
	 * 프로필 이미지는 이 시그니처에 없다. 인자로 추가하면 기존 호출자가 값을 빠뜨렸을 때 프로필이 조용히 사라지므로, 복원한 뒤
	 * {@link #withProfileImage(long)}로 합성한다.
	 *
	 * <p>
	 * 닉네임은 {@link #normalizeNickname(String)}을 거치지 않고 저장된 값 그대로 복원한다. 이전 규칙으로 저장된
	 * 행(보이지 않는 문자만 있는 닉네임 등)도 읽을 수 있어야 하기 때문이다(#317).
	 */
	public static Account restore(
			Long id,
			AccountRole role,
			AccountStatus status,
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Instant deletedAt) {
		return restore(id, role, status, countryCode, coarseRegionCode, locale, timezone, nickname, deletedAt, null);
	}

	/**
	 * 탈퇴 유예 중인 계정까지 복원한다. 유예 중이 아닌 계정은 withdrawalRequestedAt이 null이어야 한다(#337).
	 *
	 * <p>
	 * 기존 시그니처를 남겨 둔 이유: 유예 중이 아닌 계정을 복원하는 호출자는 이 값을 알 필요가 없다. 유예 중 계정을 기존 시그니처로
	 * 복원하면 상태 불변식이 거절하므로 값이 조용히 사라지지 않는다.
	 */
	public static Account restore(
			Long id,
			AccountRole role,
			AccountStatus status,
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Instant deletedAt,
			Instant withdrawalRequestedAt) {
		return restore(id, role, status, countryCode, coarseRegionCode, locale, timezone, nickname, deletedAt,
				withdrawalRequestedAt, null);
	}

	/**
	 * 확인 시각을 포함해 영속 계정을 복원한다. 기록이 없는 계정의 시각은 null이다.
	 */
	public static Account restore(
			Long id,
			AccountRole role,
			AccountStatus status,
			String countryCode,
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname,
			Instant deletedAt,
			Instant withdrawalRequestedAt,
			Instant ageOver14ConfirmedAt) {
		if (id == null) {
			throw new AccountException(
					AccountErrorCode.INVALID_ID, "id", "restore는 유효한 기존 id가 필요합니다");
		}
		return new Account(
				id,
				role,
				status,
				countryCode,
				coarseRegionCode,
				locale,
				timezone,
				nickname,
				null,
				null,
				deletedAt,
				withdrawalRequestedAt,
				ageOver14ConfirmedAt);
	}

	public Account updateProfile(
			String coarseRegionCode,
			String locale,
			String timezone,
			String nickname) {
		return new Account(
				id,
				role,
				status,
				countryCode,
				coarseRegionCode,
				locale,
				timezone,
				normalizeNewNickname(nickname),
				profileImageMediaId,
				nicknameChangedAt,
				deletedAt,
				withdrawalRequestedAt,
				ageOver14ConfirmedAt);
	}

	/**
	 * 프로필 이미지를 지정한다. 자산의 소유자와 상태 검증은 서비스 계층이 끝낸 뒤 호출한다.
	 */
	public Account withProfileImage(long mediaId) {
		return copyWithProfileImage(requirePositiveMediaId(mediaId));
	}

	/**
	 * 프로필 이미지를 해제해 기본 이미지 상태로 되돌린다. 참조만 끊고 media_asset은 건드리지 않는다.
	 */
	public Account withoutProfileImage() {
		return copyWithProfileImage(null);
	}

	/**
	 * 본인 요청으로 닉네임을 바꾸고 그 시각을 기록한다. 변경 주기는 호출 전에
	 * {@link #canChangeNicknameAt(Instant, Duration)}로 확인한다.
	 */
	public Account changeNickname(String newNickname, Instant changedAt) {
		requireValue(changedAt, "nicknameChangedAt");
		return new Account(
				id, role, status, countryCode, coarseRegionCode, locale, timezone, normalizeNewNickname(newNickname),
				profileImageMediaId, changedAt, deletedAt, withdrawalRequestedAt, ageOver14ConfirmedAt);
	}

	/**
	 * 새로 입력받은 닉네임을 정규화하고 검증한다. 저장·중복 검사·moderation이 이 값 하나를 함께 쓴다(#317).
	 *
	 * <p>
	 * NFC로 조합한 뒤 제어·서식 문자(zero-width, BOM, 방향 제어 등)를 지우고, 유니코드 공백(전각 공백 포함)을 한 칸으로
	 * 줄이고 앞뒤를 제거한다. 이모지 결합에 쓰인 ZWJ만 남긴다. moderation 정규화와 달리 NFKC는 적용하지 않는다 — 한글 호환
	 * 자모(ㄱ)가 첫소리 자모(ᄀ)로 바뀌어 표시가 깨진다. 결과가 비면 REQUIRED_VALUE_MISSING, 50자를 넘으면
	 * TEXT_TOO_LONG을 던진다.
	 */
	public static String normalizeNickname(String nickname) {
		if (nickname == null) {
			throw new AccountException(
					AccountErrorCode.REQUIRED_VALUE_MISSING, "nickname", "nickname은 공백일 수 없습니다");
		}
		String composed = Normalizer.normalize(nickname, Normalizer.Form.NFC);
		String visible = removeStrayJoiners(NICKNAME_HIDDEN_CHARACTERS.matcher(composed).replaceAll(""));
		return validateNickname(NICKNAME_WHITESPACE_RUN.matcher(visible).replaceAll(" ").strip());
	}

	/**
	 * 영속화된 마지막 닉네임 변경 시각을 합성한다. 프로필 이미지와 같은 이유로 restore 인자에 두지 않는다.
	 */
	public Account withNicknameChangedAt(Instant changedAt) {
		return new Account(
				id, role, status, countryCode, coarseRegionCode, locale, timezone, nickname,
				profileImageMediaId, changedAt, deletedAt, withdrawalRequestedAt, ageOver14ConfirmedAt);
	}

	/**
	 * 마지막 변경 후 cooldown이 지났으면 true다. 가입할 때 정한 닉네임은 변경 이력이 없으므로 첫 변경은 언제든 허용한다(F01,
	 * #315).
	 */
	public boolean canChangeNicknameAt(Instant now, Duration cooldown) {
		return nicknameChangedAt == null || !now.isBefore(nicknameChangedAt.plus(cooldown));
	}

	private Account copyWithProfileImage(Long nextProfileImageMediaId) {
		return new Account(
				id,
				role,
				status,
				countryCode,
				coarseRegionCode,
				locale,
				timezone,
				nickname,
				nextProfileImageMediaId,
				nicknameChangedAt,
				deletedAt,
				withdrawalRequestedAt,
				ageOver14ConfirmedAt);
	}

	/**
	 * 탈퇴 유예 중인 계정은 차단하지 않는다(#337). 유예 중에는 이미 쓰기·매칭·알림에서 빠지고, 철회하면 ACTIVE로 돌아오므로 그때
	 * 차단하면 된다. 유예 중 차단을 허용하면 BLOCKED 상태가 만료 시각을 따로 들고 있어야 한다.
	 */
	public Account block() {
		if (status == AccountStatus.DELETED) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "삭제된 계정은 차단할 수 없습니다");
		}
		if (status == AccountStatus.WITHDRAWAL_PENDING) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "탈퇴 유예 중인 계정은 차단할 수 없습니다");
		}
		return new Account(
				id, role, AccountStatus.BLOCKED, countryCode, coarseRegionCode, locale, timezone, nickname,
				profileImageMediaId, nicknameChangedAt, deletedAt, null, ageOver14ConfirmedAt);
	}

	public Account unblock() {
		if (status != AccountStatus.BLOCKED) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "차단 상태인 계정만 차단 해제할 수 있습니다");
		}
		return new Account(
				id, role, AccountStatus.ACTIVE, countryCode, coarseRegionCode, locale, timezone, nickname,
				profileImageMediaId, nicknameChangedAt, deletedAt, null, ageOver14ConfirmedAt);
	}

	public Account delete(Instant deletedAt) {
		requireValue(deletedAt, "deletedAt");
		if (status == AccountStatus.DELETED) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "이미 삭제된 계정입니다");
		}
		return new Account(
				id, role, AccountStatus.DELETED, countryCode, coarseRegionCode, locale, timezone, nickname,
				profileImageMediaId, nicknameChangedAt, deletedAt, null, ageOver14ConfirmedAt);
	}

	/**
	 * 탈퇴를 요청한다(#337). 이미 유예 중이면 처음 요청 시각을 그대로 둔다 — 재요청으로 삭제 시각이 미뤄지지 않는다. ACTIVE가
	 * 아닌 계정은 거절한다. 차단된 계정이 탈퇴로 차단을 피하지 못하게 한다.
	 */
	public Account requestWithdrawal(Instant requestedAt) {
		requireValue(requestedAt, "withdrawalRequestedAt");
		if (status == AccountStatus.WITHDRAWAL_PENDING) {
			return this;
		}
		if (status != AccountStatus.ACTIVE) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "활성 계정만 탈퇴를 요청할 수 있습니다");
		}
		return new Account(
				id, role, AccountStatus.WITHDRAWAL_PENDING, countryCode, coarseRegionCode, locale, timezone, nickname,
				profileImageMediaId, nicknameChangedAt, null, requestedAt, ageOver14ConfirmedAt);
	}

	/**
	 * 탈퇴를 철회한다(#337). ACTIVE 계정은 그대로 돌려준다. 삭제 예정 시각이 지났으면 sweep이 아직 처리하지 않았어도 거절한다
	 * — 삭제 시점이 sweep 실행 간격에 따라 달라지지 않게 한다.
	 */
	public Account cancelWithdrawal(Instant now, Duration gracePeriod) {
		if (status == AccountStatus.ACTIVE) {
			return this;
		}
		if (status != AccountStatus.WITHDRAWAL_PENDING) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "탈퇴 유예 중인 계정만 철회할 수 있습니다");
		}
		if (isWithdrawalDue(now, gracePeriod)) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "탈퇴 유예 기간이 끝났습니다");
		}
		return new Account(
				id, role, AccountStatus.ACTIVE, countryCode, coarseRegionCode, locale, timezone, nickname,
				profileImageMediaId, nicknameChangedAt, null, null, ageOver14ConfirmedAt);
	}

	/**
	 * 유예가 끝난 탈퇴를 완료한다(#337). 닉네임을 비워 다른 사람이 쓸 수 있게 하고, 남은 답변은 작성자 없이 표시된다.
	 */
	public Account completeWithdrawal(Instant completedAt, Duration gracePeriod) {
		requireValue(completedAt, "deletedAt");
		if (!isWithdrawalDue(completedAt, gracePeriod)) {
			throw new AccountException(
					AccountErrorCode.INVALID_STATUS_TRANSITION, "status", "유예가 끝난 탈퇴 요청만 완료할 수 있습니다");
		}
		return new Account(
				id, role, AccountStatus.DELETED, countryCode, coarseRegionCode, locale, timezone, null,
				profileImageMediaId, nicknameChangedAt, completedAt, null, ageOver14ConfirmedAt);
	}

	/** 유예 중이고 now가 삭제 예정 시각 이후(같은 시각 포함)이면 true다. */
	public boolean isWithdrawalDue(Instant now, Duration gracePeriod) {
		requireValue(now, "now");
		return status == AccountStatus.WITHDRAWAL_PENDING && !now.isBefore(withdrawalDeadline(gracePeriod));
	}

	/** 유예 중인 계정의 삭제 예정 시각이다. 유예 중이 아니면 null이다. */
	public Instant withdrawalDeadline(Duration gracePeriod) {
		requireValue(gracePeriod, "gracePeriod");
		return withdrawalRequestedAt == null ? null : withdrawalRequestedAt.plus(gracePeriod);
	}

	public Long getId() {
		return id;
	}

	public AccountRole getRole() {
		return role;
	}

	public AccountStatus getStatus() {
		return status;
	}

	public String getCountryCode() {
		return countryCode;
	}

	public String getCoarseRegionCode() {
		return coarseRegionCode;
	}

	public String getLocale() {
		return locale;
	}

	public String getTimezone() {
		return timezone;
	}

	public String getNickname() {
		return nickname;
	}

	/** null이면 기본 이미지를 사용한다는 뜻이다. */
	public Long getProfileImageMediaId() {
		return profileImageMediaId;
	}

	/** null이면 가입 후 닉네임을 바꾼 적이 없다는 뜻이다. */
	public Instant getNicknameChangedAt() {
		return nicknameChangedAt;
	}

	public Instant getDeletedAt() {
		return deletedAt;
	}

	/** null이면 탈퇴 유예 중이 아니라는 뜻이다. */
	public Instant getWithdrawalRequestedAt() {
		return withdrawalRequestedAt;
	}

	/** null이면 만 14세 이상 확인 기록이 없다는 뜻이다. */
	public Instant getAgeOver14ConfirmedAt() {
		return ageOver14ConfirmedAt;
	}

	private static Long validateId(Long id) {
		if (id != null && id <= 0) {
			throw new AccountException(AccountErrorCode.INVALID_ID, "id", "id는 양수여야 합니다");
		}
		return id;
	}

	private static Long validateProfileImageMediaId(Long profileImageMediaId) {
		if (profileImageMediaId != null && profileImageMediaId <= 0) {
			throw new AccountException(
					AccountErrorCode.INVALID_ID, "profileImageMediaId", "profileImageMediaId는 양수여야 합니다");
		}
		return profileImageMediaId;
	}

	private static long requirePositiveMediaId(long mediaId) {
		if (mediaId <= 0) {
			throw new AccountException(
					AccountErrorCode.INVALID_ID, "profileImageMediaId", "profileImageMediaId는 양수여야 합니다");
		}
		return mediaId;
	}

	private static String validateCountryCode(AccountRole role, String countryCode) {
		if (role == AccountRole.USER && countryCode == null) {
			throw new AccountException(
					AccountErrorCode.REQUIRED_VALUE_MISSING, "countryCode", "countryCode는 필수입니다");
		}
		if (countryCode == null) {
			return null;
		}
		String normalized = countryCode.trim().toUpperCase(Locale.ROOT);
		if (!COUNTRY_CODE_PATTERN.matcher(normalized).matches()) {
			throw new AccountException(
					AccountErrorCode.INVALID_COUNTRY_CODE, "countryCode", "countryCode 형식이 올바르지 않습니다");
		}
		return normalized;
	}

	private static <T> T requireValue(T value, String field) {
		if (value == null) {
			throw new AccountException(
					AccountErrorCode.REQUIRED_VALUE_MISSING, field, field + "은 필수입니다");
		}
		return value;
	}

	private static String requireText(String value, String field, int maxLength) {
		if (value == null || value.isBlank()) {
			throw new AccountException(
					AccountErrorCode.REQUIRED_VALUE_MISSING, field, field + "은 비어 있을 수 없습니다");
		}
		if (codePointLength(value) > maxLength) {
			throw new AccountException(
					AccountErrorCode.TEXT_TOO_LONG, field, field + "은 " + maxLength + "자를 초과할 수 없습니다");
		}
		return value;
	}

	private static String requireTimezone(String timezone) {
		String validated = requireText(timezone, "timezone", TIMEZONE_MAX_LENGTH);
		try {
			ZoneId.of(validated);
		} catch (DateTimeException exception) {
			throw new AccountException(
					AccountErrorCode.INVALID_TIMEZONE, "timezone", "timezone은 유효한 IANA ID여야 합니다", exception);
		}
		return validated;
	}

	private static String normalizeNewNickname(String nickname) {
		return nickname == null ? null : normalizeNickname(nickname);
	}

	// 가족 이모지처럼 여러 이모지를 잇는 ZWJ 결합의 U+200D만 남긴다(#317 D2). 판정 기준은 UAX #29 GB11과 같다.
	// 앞쪽은 결합 부호·변형 선택자·피부색 수식자를 건너뛴 Extended_Pictographic, 바로 뒤는
	// Extended_Pictographic이다.
	private static String removeStrayJoiners(String value) {
		if (value.indexOf(ZERO_WIDTH_JOINER) < 0) {
			return value;
		}
		int[] codePoints = value.codePoints().toArray();
		StringBuilder kept = new StringBuilder(value.length());
		for (int index = 0; index < codePoints.length; index++) {
			int codePoint = codePoints[index];
			boolean nextIsEmoji = index + 1 < codePoints.length
					&& Character.isExtendedPictographic(codePoints[index + 1]);
			if (codePoint != ZERO_WIDTH_JOINER || nextIsEmoji && endsWithEmoji(kept)) {
				kept.appendCodePoint(codePoint);
			}
		}
		return kept.toString();
	}

	private static boolean endsWithEmoji(CharSequence value) {
		int index = value.length();
		while (index > 0) {
			int codePoint = Character.codePointBefore(value, index);
			if (!isEmojiExtender(codePoint)) {
				return Character.isExtendedPictographic(codePoint);
			}
			index -= Character.charCount(codePoint);
		}
		return false;
	}

	private static boolean isEmojiExtender(int codePoint) {
		int type = Character.getType(codePoint);
		return type == Character.NON_SPACING_MARK
				|| type == Character.ENCLOSING_MARK
				|| Character.isEmojiModifier(codePoint);
	}

	private static String validateNickname(String nickname) {
		if (nickname == null) {
			return null;
		}
		// 앞뒤 공백만 다른 닉네임이 대소문자 무시 유일성 검사와 uq_user_account_nickname_ci
		// 인덱스(둘 다 lower()만 적용하고 trim은 하지 않는다)를 우회해 시각적으로 동일한
		// 닉네임이 공존하지 않도록, 저장되는 값 자체를 여기서 정규화한다(#168).
		// 새 입력은 normalizeNickname()을 먼저 거친다. restore로 읽은 값은 이 trim과 길이 검사만 받는다(#317).
		String trimmed = nickname.trim();
		if (trimmed.isBlank()) {
			throw new AccountException(
					AccountErrorCode.REQUIRED_VALUE_MISSING, "nickname", "nickname은 공백일 수 없습니다");
		}
		if (codePointLength(trimmed) > NICKNAME_MAX_LENGTH) {
			throw new AccountException(
					AccountErrorCode.TEXT_TOO_LONG,
					"nickname",
					"nickname은 " + NICKNAME_MAX_LENGTH + "자를 초과할 수 없습니다");
		}
		return trimmed;
	}

	private static void validateDeletionState(AccountStatus status, Instant deletedAt) {
		boolean deleted = status == AccountStatus.DELETED;
		if (deleted != (deletedAt != null)) {
			throw new AccountException(
					AccountErrorCode.INVALID_DELETION_STATE, "deletedAt", "DELETED 상태와 deletedAt은 함께 설정되어야 합니다");
		}
	}

	private static void validateWithdrawalState(AccountStatus status, Instant withdrawalRequestedAt) {
		boolean pending = status == AccountStatus.WITHDRAWAL_PENDING;
		if (pending != (withdrawalRequestedAt != null)) {
			throw new AccountException(
					AccountErrorCode.INVALID_DELETION_STATE,
					"withdrawalRequestedAt",
					"WITHDRAWAL_PENDING 상태와 withdrawalRequestedAt은 함께 설정되어야 합니다");
		}
	}

	private static int codePointLength(String value) {
		return value.codePointCount(0, value.length());
	}

}
