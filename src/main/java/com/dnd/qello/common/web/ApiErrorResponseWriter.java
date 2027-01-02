package com.dnd.qello.common.web;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import jakarta.servlet.http.HttpServletResponse;

import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import com.dnd.qello.common.error.ApiErrorResponseFactory;
import com.dnd.qello.common.error.ErrorCode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public final class ApiErrorResponseWriter {

	private final ApiErrorResponseFactory errorResponseFactory;
	private final ObjectMapper objectMapper;

	public void write(HttpServletResponse response, ErrorCode code, String field, String reason) throws IOException {
		var body = errorResponseFactory.from(code, field, reason);
		response.setStatus(code.httpStatus().value());
		response.setContentType(MediaType.APPLICATION_JSON_VALUE);
		response.setCharacterEncoding(StandardCharsets.UTF_8.name());
		objectMapper.writeValue(response.getWriter(), body);
	}
}
