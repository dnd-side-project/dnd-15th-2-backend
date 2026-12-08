package com.dnd.qello.app.web;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.common.web.response.ApiResponse;
import com.dnd.qello.common.web.response.ApiResponseFactory;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/api/v1/app")
@RequiredArgsConstructor
public class AppBootstrapController implements AppBootstrapApiSpec {

	private final BootstrapCache cache;
	private final ApiResponseFactory responses;

	@Override
	public ApiResponse<AppBootstrapResponse> bootstrap(DevicePlatform platform) {
		return responses.success(AppBootstrapResponse.from(cache.get(platform)));
	}
}
