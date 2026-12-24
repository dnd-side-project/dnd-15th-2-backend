/**
 * Created at: 2026-11-23T13:41:12Z
 * Source scenario: TEST-PLAN-GH-381-LOCATION-CONSENT-UNIT-001
 */
package com.dnd.qello.direction.consent;

import java.time.Instant;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import com.dnd.qello.direction.error.DirectionErrorCode;
import com.dnd.qello.direction.error.DirectionException;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocationConsentTest {

	@ParameterizedTest
	@NullAndEmptySource
	@ValueSource(strings = {" ", " test-v2", "test-v2 "})
	@DisplayName("동의 이력은 누락되었거나 공백이 잘못된 버전을 저장할 수 없다")
	void rejectsInvalidHistoryVersion(String version) {
		assertThatThrownBy(() -> new LocationConsent(1L, 7L, version, LocationConsentAction.CONSENT,
				Instant.parse("2026-11-23T13:41:12Z")))
				.isInstanceOf(DirectionException.class)
				.hasFieldOrPropertyWithValue("errorCode", DirectionErrorCode.INVALID_TEXT);
	}
}
