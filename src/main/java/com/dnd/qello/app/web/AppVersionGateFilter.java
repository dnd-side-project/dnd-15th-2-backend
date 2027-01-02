package com.dnd.qello.app.web;

import java.io.IOException;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.http.HttpMethod;
import org.springframework.web.filter.OncePerRequestFilter;

import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.app.service.BootstrapCache;
import com.dnd.qello.app.service.BootstrapSnapshot;
import com.dnd.qello.auth.domain.DevicePlatform;
import com.dnd.qello.common.web.ApiErrorResponseWriter;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
public final class AppVersionGateFilter extends OncePerRequestFilter {

	public static final String BOOTSTRAP_PATH = "/api/v1/app/bootstrap";
	public static final String PLATFORM_HEADER = "X-App-Platform";
	public static final String VERSION_HEADER = "X-App-Version";

	private static final Logger APP_ERROR_LOG = LoggerFactory.getLogger("APP_ERROR");

	private final BootstrapCache cache;
	private final ApiErrorResponseWriter errorWriter;

	@Override
	protected boolean shouldNotFilter(HttpServletRequest request) {
		return HttpMethod.OPTIONS.matches(request.getMethod()) || (HttpMethod.GET.matches(request.getMethod())
				&& request.getRequestURI().equals(request.getContextPath() + BOOTSTRAP_PATH));
	}

	@Override
	protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
			throws ServletException, IOException {
		DevicePlatform platform = switch (singleHeader(request, PLATFORM_HEADER)) {
			case "ANDROID" -> DevicePlatform.ANDROID;
			case "IOS" -> DevicePlatform.IOS;
			case null, default -> null;
		};
		if (platform == null) {
			errorWriter.write(response, AppErrorCode.INVALID_APP_PLATFORM, PLATFORM_HEADER,
					"ANDROID 또는 IOS 값을 하나만 보내야 합니다.");
			return;
		}

		AppVersion version;
		try {
			version = AppVersion.parse(singleHeader(request, VERSION_HEADER), VERSION_HEADER);
		} catch (AppException invalidVersion) {
			errorWriter.write(response, invalidVersion.getErrorCode(), invalidVersion.getField(),
					invalidVersion.getReason());
			return;
		}

		BootstrapSnapshot snapshot;
		try {
			snapshot = cache.get(platform);
		} catch (RuntimeException lookupFailure) {
			var code = AppErrorCode.BOOTSTRAP_TEMPORARILY_UNAVAILABLE;
			logLookupFailure(code, lookupFailure);
			errorWriter.write(response, code, null, null);
			return;
		}
		var policy = snapshot.versionPolicy();
		if (policy != null && version.compareTo(policy.minimumSupportedVersion()) < 0) {
			errorWriter.write(response, AppErrorCode.APP_UPDATE_REQUIRED, null, null);
			return;
		}
		chain.doFilter(request, response);
	}

	private static void logLookupFailure(AppErrorCode code, RuntimeException failure) {
		try (var errorCode = MDC.putCloseable("errorCode", code.code());
				var errorType = MDC.putCloseable("errorType", failure.getClass().getName())) {
			APP_ERROR_LOG.error(code.message(), failure);
		}
	}

	private static String singleHeader(HttpServletRequest request, String name) {
		var values = request.getHeaders(name);
		if (!values.hasMoreElements()) {
			return null;
		}
		String value = values.nextElement();
		return values.hasMoreElements() ? null : value;
	}
}
