/**
 * Created at: 2026-12-24T20:48:51+09:00
 * Source scenario: TEST-PLAN-GH-449-AGE-CONFIRMATION-UNIT-003
 */
package com.dnd.qello.account.domain;

import java.time.Duration;
import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class AccountAgeConfirmationTest {

	private static final Instant CONFIRMED_AT = Instant.parse("2026-12-24T10:00:00Z");
	private static final Instant CHANGED_AT = CONFIRMED_AT.plusSeconds(60);
	private static final Duration GRACE_PERIOD = Duration.ofDays(30);

	@Test
	@DisplayName("프로필·닉네임·이미지 변경과 영속 닉네임 시각 합성은 만 14세 이상 확인 시각을 보존한다")
	void profileChangesPreserveAgeConfirmation() {
		Account account = confirmedAccount();
		Account withImage = account.withProfileImage(11L);

		assertConfirmation(withImage, "이미지 지정");
		assertConfirmation(withImage.withoutProfileImage(), "이미지 해제");
		assertConfirmation(withImage.updateProfile("KR", "en-US", "UTC", "new-profile"), "프로필 변경");
		assertConfirmation(withImage.changeNickname("new-nickname", CHANGED_AT), "닉네임 변경");
		assertConfirmation(withImage.withNicknameChangedAt(CHANGED_AT), "닉네임 변경 시각 합성");
	}

	@Test
	@DisplayName("차단·차단 해제·삭제·탈퇴 상태 변경은 만 14세 이상 확인 시각을 보존한다")
	void statusChangesPreserveAgeConfirmation() {
		Account account = confirmedAccount();
		Account blocked = account.block();
		Account pending = account.requestWithdrawal(CHANGED_AT);

		assertConfirmation(blocked, "차단");
		assertConfirmation(blocked.unblock(), "차단 해제");
		assertConfirmation(account.delete(CHANGED_AT), "삭제");
		assertConfirmation(pending, "탈퇴 요청");
		assertConfirmation(pending.cancelWithdrawal(CHANGED_AT.plusSeconds(1), GRACE_PERIOD), "탈퇴 철회");
		assertConfirmation(pending.completeWithdrawal(CHANGED_AT.plus(GRACE_PERIOD), GRACE_PERIOD), "탈퇴 완료");
	}

	private static Account confirmedAccount() {
		return Account.restore(
				7L, AccountRole.USER, AccountStatus.ACTIVE, "KR", "KR", "ko-KR", "Asia/Seoul", "nickname",
				null, null, CONFIRMED_AT);
	}

	private static void assertConfirmation(Account account, String operation) {
		assertThat(account.getAgeOver14ConfirmedAt()).as(operation).isEqualTo(CONFIRMED_AT);
	}

}
