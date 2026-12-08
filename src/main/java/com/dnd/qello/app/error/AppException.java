package com.dnd.qello.app.error;

import com.dnd.qello.common.error.DomainException;

public class AppException extends DomainException {

	public AppException(AppErrorCode code, String field, String reason) {
		super(code, field, reason);
	}
}
