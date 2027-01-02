package com.dnd.qello.notification.repository.jdbc;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Time;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalTime;

import com.dnd.qello.notification.domain.NotificationStatus;
import com.dnd.qello.notification.domain.NotificationType;
import com.dnd.qello.notification.view.NotificationCard;
import com.dnd.qello.notification.view.NotificationTargetDecision;
import com.dnd.qello.notification.view.NotificationTargetKind;
import com.dnd.qello.notification.view.NotificationTargetState;

/** 이 패키지의 Jdbc 저장소들이 공유하는 ResultSet/파라미터 변환 헬퍼. */
final class NotificationRowMappers {

	private NotificationRowMappers() {
	}

	static NotificationCard card(ResultSet rs) throws SQLException {
		NotificationTargetKind kind = NotificationTargetKind.valueOf(rs.getString("target_kind"));
		return new NotificationCard(
				rs.getLong("notification_id"),
				NotificationType.valueOf(rs.getString("notification_type")),
				instant(rs, "created_at"),
				instant(rs, "read_at"),
				NotificationStatus.valueOf(rs.getString("status")) == NotificationStatus.UNREAD,
				kind,
				nullableLong(rs, "target_id"),
				nullableTargetState(rs, "target_state"),
				instant(rs, "expires_at"));
	}

	static NotificationTargetDecision targetDecision(ResultSet rs) throws SQLException {
		NotificationTargetKind kind = NotificationTargetKind.valueOf(rs.getString("target_kind"));
		return new NotificationTargetDecision(
				kind, nullableLong(rs, "target_id"), nullableTargetState(rs, "target_state"),
				nullableLong(rs, "post_recipient_id"));
	}

	static Instant instant(ResultSet rs, String column) throws SQLException {
		Timestamp value = rs.getTimestamp(column);
		return value == null ? null : value.toInstant();
	}

	static Timestamp timestamp(Instant value) {
		return value == null ? null : Timestamp.from(value);
	}

	static LocalTime toLocalTime(Time value) {
		return value == null ? null : value.toLocalTime();
	}

	static Long nullableLong(ResultSet rs, String column) throws SQLException {
		long value = rs.getLong(column);
		return rs.wasNull() ? null : value;
	}

	private static NotificationTargetState nullableTargetState(ResultSet rs, String column) throws SQLException {
		String value = rs.getString(column);
		return value == null ? null : NotificationTargetState.valueOf(value);
	}
}
