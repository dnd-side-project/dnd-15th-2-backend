package com.dnd.qello.app.web;

import java.util.List;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.common.openapi.OpenApiConfiguration;
import com.dnd.qello.common.web.response.ApiErrorResponse;
import com.dnd.qello.common.web.response.ApiResponse;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;

@Tag(name = "앱 정책 및 공지 관리", description = "운영자가 앱 버전 정책과 공지를 관리합니다.")
@SecurityRequirement(name = OpenApiConfiguration.OPERATOR_SESSION_SCHEME)
@ApiResponses({
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "401", description = "운영자 세션이 없거나 만료되었습니다.", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class))),
		@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "403", description = "운영자 권한이 없거나 변경 요청의 CSRF 토큰이 유효하지 않습니다.", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
})
public interface OperatorAppApiSpec {

	@Operation(summary = "앱 버전 정책 목록 조회", description = "운영자 세션으로 등록된 플랫폼별 앱 버전 정책을 조회합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "버전 정책 목록을 조회했습니다.", useReturnTypeSchema = true)
	@GetMapping(value = "/app/version-policies", produces = MediaType.APPLICATION_JSON_VALUE)
	ApiResponse<List<VersionPolicyResponse>> versionPolicies();

	@Operation(summary = "앱 버전 정책 저장", description = """
			해당 플랫폼의 버전 정책을 등록하거나 교체합니다. 운영자 세션과 CSRF 토큰이 필요합니다.

			버전은 0 이상의 정수 세 개를 점으로 연결한 문자열입니다. 최소 지원 버전은 최신 버전 이하여야 합니다.""")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "버전 정책을 저장했습니다.", useReturnTypeSchema = true)
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "플랫폼이 잘못되었거나 APP-VAL-001, APP-VAL-002 조건에 해당합니다.", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@PutMapping(value = "/app/version-policies/{platform}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ApiResponse<VersionPolicyResponse> updatePolicy(
			@Parameter(description = "정책을 저장할 앱 플랫폼입니다.") @PathVariable("platform") DevicePlatform platform,
			@RequestBody VersionPolicyRequest request);

	@Operation(summary = "공지 목록 조회", description = "운영자 세션으로 비활성 공지를 포함한 공지 목록을 조회합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "공지 목록을 조회했습니다.", useReturnTypeSchema = true)
	@GetMapping(value = "/notices", produces = MediaType.APPLICATION_JSON_VALUE)
	ApiResponse<List<NoticeResponse>> notices();

	@Operation(summary = "공지 생성", description = "공지를 등록합니다. 운영자 세션과 CSRF 토큰이 필요합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "201", description = "공지를 생성했습니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "JSON을 파싱할 수 없거나 요청 형식이 맞지 않습니다(CMN-VAL-001). 정상 파싱된 공지 입력이 도메인 규칙을 위반했습니다(APP-VAL-003).", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@PostMapping(value = "/notices", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ResponseEntity<ApiResponse<NoticeResponse>> createNotice(@RequestBody NoticeRequest request);

	@Operation(summary = "공지 수정", description = "공지의 내용을 교체합니다. 운영자 세션과 CSRF 토큰이 필요합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "공지를 수정했습니다.", useReturnTypeSchema = true)
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "400", description = "JSON을 파싱할 수 없거나 요청 형식이 맞지 않습니다(CMN-VAL-001). 정상 파싱된 공지 입력이 도메인 규칙을 위반했습니다(APP-VAL-003).", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "수정할 공지가 없습니다(APP-DOM-001).", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@PutMapping(value = "/notices/{noticeId}", consumes = MediaType.APPLICATION_JSON_VALUE, produces = MediaType.APPLICATION_JSON_VALUE)
	ApiResponse<NoticeResponse> updateNotice(
			@Parameter(description = "수정할 공지 식별자입니다.") @PathVariable("noticeId") long noticeId,
			@RequestBody NoticeRequest request);

	@Operation(summary = "공지 비활성화", description = "공지를 삭제하지 않고 비활성화합니다. 운영자 세션과 CSRF 토큰이 필요합니다.")
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "200", description = "공지를 비활성화했습니다.", useReturnTypeSchema = true)
	@io.swagger.v3.oas.annotations.responses.ApiResponse(responseCode = "404", description = "비활성화할 공지가 없습니다(APP-DOM-001).", content = @Content(mediaType = MediaType.APPLICATION_JSON_VALUE, schema = @Schema(implementation = ApiErrorResponse.class)))
	@PostMapping(value = "/notices/{noticeId}/deactivate", produces = MediaType.APPLICATION_JSON_VALUE)
	ApiResponse<NoticeResponse> deactivateNotice(
			@Parameter(description = "비활성화할 공지 식별자입니다.") @PathVariable("noticeId") long noticeId);
}
