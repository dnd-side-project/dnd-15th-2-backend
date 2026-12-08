package com.dnd.qello.app.domain;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;

public record Notice(long id, Publication publication, Instant createdAt, Instant updatedAt) {

	public enum Category {
		POLICY, GENERAL;

		public static Category parse(String value) {
			if ("POLICY".equals(value)) {
				return POLICY;
			}
			if ("GENERAL".equals(value)) {
				return GENERAL;
			}
			throw invalid("category", "POLICY 또는 GENERAL이어야 합니다.");
		}
	}

	public record Publication(Category category, String title, String body, boolean showAsPopup, Instant startsAt,
			Instant endsAt, String linkUrl, boolean active) {

		public Publication {
			if (title == null || title.isBlank() || title.codePointCount(0, title.length()) > 200) {
				throw invalid("title", "제목은 비어 있지 않은 200자 이하여야 합니다.");
			}
			if (body == null || body.isBlank()) {
				throw invalid("body", "본문은 비어 있을 수 없습니다.");
			}
			if (startsAt == null || endsAt == null) {
				throw invalid("endsAt", "시작과 종료 시각을 모두 지정해야 합니다.");
			}
			// Compare the values PostgreSQL will store, rather than two distinct nanosecond
			// instants.
			startsAt = startsAt.truncatedTo(ChronoUnit.MICROS);
			endsAt = endsAt.truncatedTo(ChronoUnit.MICROS);
			if (!startsAt.isBefore(endsAt)) {
				throw invalid("endsAt", "종료 시각은 시작 시각 이후여야 합니다.");
			}
			validateLink(linkUrl);
		}
	}

	private static void validateLink(String linkUrl) {
		if (linkUrl == null) {
			return;
		}
		try {
			URI uri = new URI(linkUrl);
			if (linkUrl.length() <= 2048 && "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null) {
				return;
			}
		} catch (URISyntaxException e) {
			throw invalidLink();
		}
		throw invalidLink();
	}

	private static AppException invalidLink() {
		return invalid("linkUrl", "호스트가 있는 2048자 이하의 절대 HTTPS 주소여야 합니다.");
	}

	private static AppException invalid(String field, String reason) {
		return new AppException(AppErrorCode.INVALID_NOTICE, field, reason);
	}
}
