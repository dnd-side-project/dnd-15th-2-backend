package com.dnd.qello.app.web;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dnd.qello.app.service.OperatorAppService;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.common.web.response.ApiResponse;
import com.dnd.qello.common.web.response.ApiResponseFactory;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/operator")
@RequiredArgsConstructor
public class OperatorAppController implements OperatorAppApiSpec {

	private final OperatorAppService service;
	private final ApiResponseFactory responses;

	@Override
	public ApiResponse<List<VersionPolicyResponse>> versionPolicies() {
		return responses.success(service.versionPolicies().stream().map(VersionPolicyResponse::from).toList());
	}

	@Override
	public ApiResponse<VersionPolicyResponse> updatePolicy(DevicePlatform platform, VersionPolicyRequest request) {
		return responses.success(VersionPolicyResponse.from(
				service.updatePolicy(platform, request.minimum(), request.latest(), request.storeUrl())));
	}

	@Override
	public ApiResponse<List<NoticeResponse>> notices() {
		return responses.success(service.notices().stream().map(NoticeResponse::from).toList());
	}

	@Override
	public ResponseEntity<ApiResponse<NoticeResponse>> createNotice(NoticeRequest request) {
		var notice = service.createNotice(request.publication());
		return ResponseEntity.status(HttpStatus.CREATED).body(responses.success(NoticeResponse.from(notice)));
	}

	@Override
	public ApiResponse<NoticeResponse> updateNotice(long noticeId, NoticeRequest request) {
		return responses.success(NoticeResponse.from(service.updateNotice(noticeId, request.publication())));
	}

	@Override
	public ApiResponse<NoticeResponse> deactivateNotice(long noticeId) {
		return responses.success(NoticeResponse.from(service.deactivateNotice(noticeId)));
	}
}
