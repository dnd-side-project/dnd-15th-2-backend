/**
 * Created at: 2026-12-08T21:42:12+09:00
 * Source scenario: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-008
 */
package com.dnd.qello;

import java.util.List;

import com.dnd.qello.auth.terms.TermsAgreement;
import com.dnd.qello.auth.terms.TermsAgreement.Type;

final class TestTermsAgreements {

	static final String JSON = """
			[{"termsType":"SERVICE","termsVersion":"test-v1"},
			 {"termsType":"PRIVACY","termsVersion":"test-v1"},
			 {"termsType":"LOCATION","termsVersion":"test-v1"}]
			""".strip();

	static final List<TermsAgreement> CURRENT = List.of(new TermsAgreement(Type.SERVICE, "test-v1"),
			new TermsAgreement(Type.PRIVACY, "test-v1"), new TermsAgreement(Type.LOCATION, "test-v1"));

	private TestTermsAgreements() {
	}
}
