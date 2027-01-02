/**
 * Created at: 2027-01-02T05:56:36Z
 * Source scenario: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-005
 */
package com.dnd.qello.safety.service;

import java.time.Instant;
import java.util.Optional;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpStatus;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.account.service.AccountEligibilityGate;
import com.dnd.qello.direction.service.ReceiveSlotReleaseService;
import com.dnd.qello.safety.domain.UserBlock;
import com.dnd.qello.safety.error.SafetyException;
import com.dnd.qello.safety.repository.SafetyRepository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SafetyServiceTest {

	private static final long BLOCKER_ID = 51L;
	private static final long TARGET_ID = 52L;
	private static final Instant NOW = Instant.parse("2027-01-02T05:00:00Z");

	private final AccountRepository accountRepository = mock(AccountRepository.class);
	private final SafetyRepository safetyRepository = mock(SafetyRepository.class);
	private final ReceiveSlotReleaseService slotReleaseService = mock(ReceiveSlotReleaseService.class);
	private final SafetyService service = new SafetyService(safetyRepository, slotReleaseService,
			new AccountEligibilityGate(accountRepository));

	@ParameterizedTest(name = "{0}")
	@MethodSource("rejectedAccounts")
	@DisplayName("부적격 차단 주체는 차단 저장과 수신 슬롯 해제 전에 거절한다")
	void rejectsBeforeBlocking(String scenario, Optional<Account> blocker, HttpStatus status, String code) {
		givenBlocker(blocker);
		UserBlock newBlock = UserBlock.create(BLOCKER_ID, TARGET_ID, NOW);
		when(safetyRepository.block(newBlock)).thenReturn(newBlock);

		assertThatThrownBy(() -> service.block(BLOCKER_ID, TARGET_ID, NOW))
				.isInstanceOfSatisfying(SafetyException.class, exception -> {
					assertThat(exception.getErrorCode().httpStatus()).isEqualTo(status);
					assertThat(exception.getErrorCode().code()).isEqualTo(code);
				});
		verifyNoInteractions(safetyRepository, slotReleaseService);
	}

	@ParameterizedTest(name = "{0}")
	@MethodSource("rejectedAccounts")
	@DisplayName("부적격 차단 주체는 해제할 활성 차단이 있어도 변경 전에 거절한다")
	void rejectsBeforeReleasing(String scenario, Optional<Account> blocker, HttpStatus status, String code) {
		givenBlocker(blocker);
		UserBlock active = UserBlock.create(BLOCKER_ID, TARGET_ID, NOW.minusSeconds(60));
		when(safetyRepository.releaseBlock(BLOCKER_ID, TARGET_ID, NOW)).thenReturn(active.release(NOW));

		assertThatThrownBy(() -> service.releaseBlock(BLOCKER_ID, TARGET_ID, NOW))
				.isInstanceOfSatisfying(SafetyException.class, exception -> {
					assertThat(exception.getErrorCode().httpStatus()).isEqualTo(status);
					assertThat(exception.getErrorCode().code()).isEqualTo(code);
				});
		verifyNoInteractions(safetyRepository, slotReleaseService);
	}

	@Test
	@DisplayName("정상 사용자는 상대 계정 상태와 무관하게 차단하고 해제할 수 있다")
	void activeBlockerCanBlockAndReleaseBlockedTarget() {
		when(accountRepository.findById(BLOCKER_ID))
			.thenReturn(Optional.of(account(BLOCKER_ID, AccountRole.USER, AccountStatus.ACTIVE)));
		when(accountRepository.findById(TARGET_ID))
			.thenReturn(Optional.of(account(TARGET_ID, AccountRole.USER, AccountStatus.BLOCKED)));
		UserBlock active = UserBlock.create(BLOCKER_ID, TARGET_ID, NOW);
		Instant releasedAt = NOW.plusSeconds(60);
		when(safetyRepository.block(active)).thenReturn(active);
		when(safetyRepository.releaseBlock(BLOCKER_ID, TARGET_ID, releasedAt)).thenReturn(active.release(releasedAt));

		assertThat(service.block(BLOCKER_ID, TARGET_ID, NOW).active()).isTrue();
		assertThat(service.releaseBlock(BLOCKER_ID, TARGET_ID, releasedAt).releasedAt()).isEqualTo(releasedAt);
		verify(safetyRepository).block(active);
		verify(slotReleaseService).blockAllPendingFor(BLOCKER_ID, TARGET_ID, NOW);
		verify(safetyRepository).releaseBlock(BLOCKER_ID, TARGET_ID, releasedAt);
	}

	private void givenBlocker(Optional<Account> blocker) {
		when(accountRepository.findById(BLOCKER_ID)).thenReturn(blocker);
		when(accountRepository.findById(TARGET_ID))
			.thenReturn(Optional.of(account(TARGET_ID, AccountRole.USER, AccountStatus.ACTIVE)));
	}

	private static Stream<Arguments> rejectedAccounts() {
		return Stream.of(
				Arguments.of("WITHDRAWAL_PENDING USER",
						Optional.of(account(BLOCKER_ID, AccountRole.USER, AccountStatus.WITHDRAWAL_PENDING)),
						HttpStatus.FORBIDDEN, "SAF-APP-007"),
				Arguments.of("BLOCKED USER", Optional.of(account(BLOCKER_ID, AccountRole.USER, AccountStatus.BLOCKED)),
						HttpStatus.FORBIDDEN, "SAF-APP-007"),
				Arguments.of("ACTIVE OPERATOR",
						Optional.of(account(BLOCKER_ID, AccountRole.OPERATOR, AccountStatus.ACTIVE)),
						HttpStatus.FORBIDDEN, "SAF-APP-007"),
				Arguments.of("missing account", Optional.empty(), HttpStatus.NOT_FOUND, "SAF-APP-006"));
	}

	private static Account account(long id, AccountRole role, AccountStatus status) {
		return Account.restore(id, role, status, role == AccountRole.OPERATOR ? null : "KR",
				"KR-11", "ko-KR", "Asia/Seoul", "safety-fixture", null,
				status == AccountStatus.WITHDRAWAL_PENDING ? NOW.minusSeconds(60) : null);
	}
}
