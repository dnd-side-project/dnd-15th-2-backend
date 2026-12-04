/*
 * Created at: 2026-12-04T03:10:25+09:00
 * Source scenario: TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-014
 */
package com.dnd.qello.auth.web;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class OperatorOtpRequestTest {

	@Test
	@DisplayName("UNIT-014: toString은 제출한 코드를 가린다")
	void toStringRedactsCode() {
		OperatorOtpRequest request = new OperatorOtpRequest("493817");

		assertThat(request.toString()).doesNotContain("493817").contains("code=REDACTED");
	}
}
