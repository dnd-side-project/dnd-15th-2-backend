/**
 * Created at: 2027-01-02T23:26:25+09:00
 * Source scenario: TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-UNIT-003
 */
package com.dnd.qello.account.error;

import java.util.Arrays;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import com.dnd.qello.common.error.ErrorCategory;

import static org.assertj.core.api.Assertions.assertThat;

class AccountErrorCodeTest {

	@Test
	@DisplayName("#491 UNIT-003: 계정 오류 코드는 유일하고 ACC-APP-006은 401 애플리케이션 오류다")
	void documentsUniqueDeletedAccountError() {
		AccountErrorCode[] errors = AccountErrorCode.values();

		assertThat(errors).extracting(AccountErrorCode::code).doesNotHaveDuplicates();
		assertThat(Arrays.stream(errors).filter(error -> "ACC-APP-006".equals(error.code())).toList())
				.singleElement()
				.satisfies(error -> {
					assertThat(error.category()).isEqualTo(ErrorCategory.APP);
					assertThat(error.httpStatus()).isEqualTo(HttpStatus.UNAUTHORIZED);
				});
	}
}
