/**
 * Created at: 2027-01-02T17:30:02+09:00
 * Source scenario: TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-UNIT-001
 */
package com.dnd.qello.account.service;

import java.time.Instant;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.HttpStatus;

import com.dnd.qello.account.domain.Account;
import com.dnd.qello.account.domain.AccountRole;
import com.dnd.qello.account.domain.AccountStatus;
import com.dnd.qello.account.repository.AccountRepository;
import com.dnd.qello.filtering.error.FilteringException;
import com.dnd.qello.filtering.moderation.AppealFilingEligibilityChecker;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class AccountAppealFilingEligibilityCheckerTest {

	private static final long APPELLANT_ID = 15L;

	private final AccountRepository repository = mock(AccountRepository.class);
	private final AppealFilingEligibilityChecker checker = new AccountAppealFilingEligibilityChecker(
			new AccountEligibilityGate(repository));

	@Test
	@DisplayName("UNIT-001: 활성 일반 사용자만 이의제기 자격을 통과한다")
	void acceptsActiveUser() {
		givenAccount(AccountRole.USER, AccountStatus.ACTIVE);

		checker.requireEligible(APPELLANT_ID);

		verifyLookup();
	}

	@ParameterizedTest
	@CsvSource({"USER, WITHDRAWAL_PENDING", "USER, BLOCKED", "OPERATOR, ACTIVE"})
	@DisplayName("UNIT-001: 유예·차단 일반 사용자와 활성 운영자를 접수 자격 전용 403으로 거절한다")
	void rejectsIneligibleAccount(AccountRole role, AccountStatus status) {
		givenAccount(role, status);

		assertThatThrownBy(() -> checker.requireEligible(APPELLANT_ID))
				.isInstanceOfSatisfying(FilteringException.class, failure -> {
					assertThat(failure.getErrorCode().httpStatus()).isEqualTo(HttpStatus.FORBIDDEN);
					assertThat(failure.getErrorCode().code()).isEqualTo("FLT-APP-002");
					assertThat(failure).hasMessage("현재 계정 상태로는 이의제기를 접수할 수 없습니다.");
					assertThat(failure.getReason()).isEqualTo(failure.getMessage());
				});
		verifyLookup();
	}

	@Test
	@DisplayName("UNIT-001: 계정이 없으면 접수 계정 전용 404로 거절한다")
	void rejectsMissingAccount() {
		when(repository.findById(APPELLANT_ID)).thenReturn(Optional.empty());

		assertThatThrownBy(() -> checker.requireEligible(APPELLANT_ID))
				.isInstanceOfSatisfying(FilteringException.class, failure -> {
					assertThat(failure.getErrorCode().httpStatus()).isEqualTo(HttpStatus.NOT_FOUND);
					assertThat(failure.getErrorCode().code()).isEqualTo("FLT-APP-001");
					assertThat(failure).hasMessage("이의제기를 접수할 계정을 찾을 수 없습니다.");
					assertThat(failure.getReason()).isEqualTo(failure.getMessage());
				});
		verifyLookup();
	}

	private void givenAccount(AccountRole role, AccountStatus status) {
		String country = role == AccountRole.USER ? "KR" : null;
		Instant requestedAt = status == AccountStatus.WITHDRAWAL_PENDING ? Instant.EPOCH : null;
		Account account = Account.restore(APPELLANT_ID, role, status, country, "KR-11", "ko-KR", "Asia/Seoul",
				"이의제기테스트", null, requestedAt);
		when(repository.findById(APPELLANT_ID)).thenReturn(Optional.of(account));
	}

	private void verifyLookup() {
		verify(repository).findById(APPELLANT_ID);
		verifyNoMoreInteractions(repository);
	}
}
