package com.dnd.qello.app.web;

import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;

import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.common.web.response.ApiErrorResponse;
import com.dnd.qello.common.web.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "앱 시작", description = "앱 스플래시에 필요한 정책과 공지를 제공합니다.")
public interface AppBootstrapApiSpec {

	@Operation(summary = "앱 시작 정보 조회", description = """
			앱이 시작할 때 버전 정책, 지금 보여 줄 팝업 공지, 시행 중인 약관의 버전·시행 시각·본문 주소를 한 번에 조회합니다.

			인증이 필요하지 않습니다. 플랫폼 정책이 없거나 해당 약관이 아직 시행되지 않았으면 해당 값은 null입니다.
			팝업은 시작 시각을 포함하고 종료 시각은 포함하지 않습니다.""")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "앱 시작 정보를 조회했습니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "플랫폼을 지정하지 않았거나 IOS, ANDROID 중 하나가 아닙니다.", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "503", description = "게시 경계 통과나 캐시 무효화가 반복되어 조회를 완료하지 못했습니다(APP-INFRA-001). 잠시 후 다시 시도할 수 있습니다.", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@GetMapping(value = "/bootstrap", produces = MediaType.APPLICATION_JSON_VALUE)
	ApiResponse<AppBootstrapResponse> bootstrap(
			@Parameter(description = "앱을 설치한 플랫폼입니다.") @RequestParam("platform") DevicePlatform platform);
}
