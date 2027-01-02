package com.dnd.qello.feed.repository.jdbc.sql;

final class AnswerVisibilitySql {

	private AnswerVisibilitySql() {
	}

	/** 두 인자는 SQL 호출부에 고정된 bind 파라미터 또는 컬럼 표현식이다. */
	static String notBlockedBetween(String viewerExpression, String authorExpression) {
		return """
				AND NOT EXISTS (SELECT 1 FROM user_block ub
				                WHERE ub.released_at IS NULL
				                  AND ((ub.blocker_id = %1$s AND ub.blocked_id = %2$s)
				                    OR (ub.blocker_id = %2$s AND ub.blocked_id = %1$s)))
				""".formatted(viewerExpression, authorExpression);
	}
}
