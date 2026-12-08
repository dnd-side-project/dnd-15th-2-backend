package com.dnd.qello.app.error;

import org.springframework.http.HttpStatus;

import com.dnd.qello.common.error.ErrorCategory;
import com.dnd.qello.common.error.ErrorCode;

public enum AppErrorCode implements ErrorCode {

	// 앱 버전이 major.minor.patch 형식이 아니거나 성분이 정수 범위를 벗어난다.
	INVALID_VERSION(HttpStatus.BAD_REQUEST, "APP-VAL-001", ErrorCategory.VAL,
			"앱 버전 형식이 올바르지 않습니다."),

	// 최소 지원 버전이 최신 버전보다 크거나 스토어 주소가 비어 있거나 너무 길다.
	INVALID_VERSION_POLICY(HttpStatus.BAD_REQUEST, "APP-VAL-002", ErrorCategory.VAL,
			"앱 버전 정책이 올바르지 않습니다."),

	// 공지 범주·제목·본문·기간·팝업/활성 플래그·링크가 입력 규칙을 어긴다.
	INVALID_NOTICE(HttpStatus.BAD_REQUEST, "APP-VAL-003", ErrorCategory.VAL, "공지 입력이 올바르지 않습니다."),

	// 수정하거나 비활성화할 공지가 존재하지 않는다.
	NOTICE_NOT_FOUND(HttpStatus.NOT_FOUND, "APP-DOM-001", ErrorCategory.DOM, "공지를 찾을 수 없습니다."),

	// 조회가 완료되기 전에 게시 경계 또는 캐시 무효화가 반복되어 재조회 한도를 소진했다.
	BOOTSTRAP_TEMPORARILY_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "APP-INFRA-001", ErrorCategory.INFRA,
			"앱 시작 정보를 일시적으로 조회할 수 없습니다. 다시 시도해 주세요.");

	private final HttpStatus httpStatus;
	private final String code;
	private final ErrorCategory category;
	private final String message;

	AppErrorCode(HttpStatus httpStatus, String code, ErrorCategory category, String message) {
		this.httpStatus = httpStatus;
		this.code = code;
		this.category = category;
		this.message = message;
	}

	@Override
	public HttpStatus httpStatus() {
		return httpStatus;
	}

	@Override
	public String code() {
		return code;
	}

	@Override
	public ErrorCategory category() {
		return category;
	}

	@Override
	public String message() {
		return message;
	}
}
