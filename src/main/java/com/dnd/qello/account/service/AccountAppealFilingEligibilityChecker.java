package com.dnd.qello.account.service;

import org.springframework.stereotype.Component;

import com.dnd.qello.filtering.error.FilteringErrorCode;
import com.dnd.qello.filtering.error.FilteringException;
import com.dnd.qello.filtering.moderation.AppealFilingEligibilityChecker;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class AccountAppealFilingEligibilityChecker implements AppealFilingEligibilityChecker {

	private final AccountEligibilityGate accountEligibilityGate;

	@Override
	public void requireEligible(long appellantUserId) {
		accountEligibilityGate.requireActiveUser(appellantUserId,
				() -> new FilteringException(FilteringErrorCode.APPEAL_ACCOUNT_NOT_FOUND),
				() -> new FilteringException(FilteringErrorCode.APPEAL_ACCOUNT_NOT_ELIGIBLE));
	}
}
