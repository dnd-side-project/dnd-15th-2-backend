package com.dnd.qello.auth.web;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.auth.terms.TermsAgreement;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

// 기기 최초 등록 요청 본문.
@Schema(description = "새 계정과 기기 자격증명을 만들 때 보내는 등록 정보")
public record DeviceRegistrationRequest(
		@Schema(description = "앱 설치를 식별하는 값") @NotBlank(message = "installationId는 필수입니다") String installationId,
		@Schema(description = "기기를 등록한 앱 플랫폼입니다. IOS 또는 ANDROID입니다.") @NotNull(message = "platform은 필수입니다") DevicePlatform platform,
		@Schema(description = "ISO 3166-1 alpha-2 국가 코드입니다. 지원 국가 목록에 있어야 합니다.") @NotBlank(message = "countryCode는 필수입니다") String countryCode,
		@Schema(description = "계정의 언어·지역 설정") @NotBlank(message = "locale은 필수입니다") String locale,
		@Schema(description = "계정의 IANA 시간대 식별자") @NotBlank(message = "timezone은 필수입니다") String timezone,
		@Schema(description = "선택할 수 있는 계정 닉네임. 닉네임 변경과 같은 규칙으로 보이지 않는 문자와 공백을 정규화한 뒤 저장합니다.") String nickname,
		// 누락·null·false는 Bean Validation이 아니라 등록 서비스가 같은 오류 코드로 처리한다.
		@Schema(description = "만 14세 이상임을 확인한 경우 true를 보냅니다.", requiredMode = Schema.RequiredMode.REQUIRED) Boolean ageOver14Confirmed,
		@ArraySchema(arraySchema = @Schema(description = "서비스·개인정보·위치 약관의 현재 버전을 각 한 번씩 동의합니다.", requiredMode = Schema.RequiredMode.REQUIRED), minItems = 3, maxItems = 3) List<TermsAgreement> agreements) {
}
