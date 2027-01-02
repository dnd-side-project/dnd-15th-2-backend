package com.dnd.qello.filtering.moderation;

public interface AppealFilingEligibilityChecker {

	void requireEligible(long appellantUserId);
}
