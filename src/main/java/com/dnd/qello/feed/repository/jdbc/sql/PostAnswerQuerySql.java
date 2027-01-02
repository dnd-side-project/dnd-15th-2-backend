package com.dnd.qello.feed.repository.jdbc.sql;

/**
 * JdbcPostAnswerQueryRepository가 쓰는 SQL 상수. CAN_VIEW_ANSWERS_SQL은 뷰어가 그 질문글의
 * 답변을 볼 수 있는지(질문자이거나, 시점 기준 자격을 유지한 수신자인지)를 EXISTS로 판정한다.
 */
public final class PostAnswerQuerySql {

	private PostAnswerQuerySql() {
	}

	private static final String POST_FILTER = """
			WHERE dp.id = :postId
			  AND dp.deleted_at IS NULL
			""";

	private static final String POST_VIEWER_ELIGIBILITY = """
			AND (
			  dp.sender_id = :viewerId
			  OR EXISTS (
			      SELECT 1 FROM post_recipient pr
			      WHERE pr.post_id = dp.id
			        AND pr.recipient_id = :viewerId
			        AND\s""" + FeedScopeSql.RECIPIENT_VIEW_ELIGIBILITY + """
			    )
			  )
			""" + AnswerVisibilitySql.notBlockedBetween(":viewerId", "dp.sender_id");

	private static final String ANSWER_SOURCE = """
			FROM answer a
			JOIN post_recipient answer_pr ON answer_pr.id = a.post_recipient_id
			JOIN direction_post dp ON dp.id = answer_pr.post_id
			""";

	private static final String ANSWER_VISIBILITY = """
			  AND a.status = 'PUBLISHED'
			  AND a.deleted_at IS NULL
			""" + AnswerVisibilitySql.notBlockedBetween(":viewerId", "a.author_id")
			+ ContentSuppressionSql.notReportedByViewer(":viewerId", "a.id");

	public static final String CAN_VIEW_ANSWERS_SQL = """
			SELECT EXISTS (
			    SELECT 1
			    FROM direction_post dp
			""" + POST_FILTER + POST_VIEWER_ELIGIBILITY + """
			)
			""";

	public static final String CAN_VIEW_ANSWER_SQL = """
			SELECT EXISTS (
			    SELECT 1
			""" + ANSWER_SOURCE + POST_FILTER + """
			  AND a.id = :answerId
			""" + POST_VIEWER_ELIGIBILITY + ANSWER_VISIBILITY + ")";

	/**
	 * 답변 목록 projection. 현재 조회자의 post_recipient 거리만 거리 표시의 근거로 사용하고
	 * answer.distance_m·answer.distance_band는 읽지 않는다.
	 *
	 * <p>
	 * 탈퇴를 요청했거나 탈퇴가 끝난 작성자의 닉네임은 내보내지 않는다(#337). 탈퇴가 끝나면 그 닉네임을 다른 계정이 쓸 수 있어 옛 답변이
	 * 새 주인의 것처럼 보이기 때문이다. 답변 본문은 남긴다.
	 */
	public static final String SELECT_ANSWERS = """
			SELECT a.id AS answer_id,
			       CASE WHEN ua.status IN ('WITHDRAWAL_PENDING', 'DELETED') THEN NULL ELSE ua.nickname END
			           AS author_nickname,
			       ua.status IN ('WITHDRAWAL_PENDING', 'DELETED') AS author_withdrawn,
			       a.coarse_region_code AS author_region_code,
			       a.body_text,
			       a.bearing_from_sender_deg,
			       CASE WHEN (CASE WHEN dp.sender_id = :viewerId THEN 0 ELSE viewer_pr.distance_m END) < :nearFloor
			            THEN NULL
			            ELSE (CASE WHEN dp.sender_id = :viewerId THEN 0 ELSE viewer_pr.distance_m END)
			       END AS distance_m,
			       CASE WHEN (CASE WHEN dp.sender_id = :viewerId THEN 0 ELSE viewer_pr.distance_m END) < :nearFloor
			            THEN :nearDistanceLabel
			            ELSE NULL
			       END AS distance_band,
			       a.published_at,
			       a.edited_at,
			""" + FeedMediaSql.attachedMediaColumns("ma.answer_id = a.id") + """
			       EXISTS (SELECT 1 FROM answer_reaction ar
			               WHERE ar.answer_id = a.id AND ar.reactor_id = :viewerId) AS reacted_by_me,
			       (SELECT count(*) FROM answer_reaction ar2 WHERE ar2.answer_id = a.id) AS reaction_count
			""" + ANSWER_SOURCE + """
			LEFT JOIN post_recipient viewer_pr ON viewer_pr.post_id = dp.id AND viewer_pr.recipient_id = :viewerId
			JOIN user_account ua ON ua.id = a.author_id
			""" + POST_FILTER + ANSWER_VISIBILITY;

	public static final String CURSOR_FILTER = " AND (a.published_at, a.id) < (:cursorPublishedAt, :cursorId)";
	public static final String ANSWER_ORDER = " ORDER BY a.published_at DESC, a.id DESC";
}
