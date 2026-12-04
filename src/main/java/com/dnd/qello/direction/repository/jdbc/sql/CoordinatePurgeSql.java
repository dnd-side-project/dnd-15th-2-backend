package com.dnd.qello.direction.repository.jdbc.sql;

public final class CoordinatePurgeSql {

	private CoordinatePurgeSql() {
	}

	// 후보 잠금은 MATERIALIZED CTE로 한 번만 계산한다. IN 부분 질의로 두면 planner가 바깥 행마다 다시 실행해
	// LIMIT을 넘는 행을 처리할 수 있다. 바깥 조건은 잠금 대기 뒤 새 위치로 갱신된 행을 지우지 않기 위한 재확인이다.
	public static final String DELETE_EXPIRED_PRESENCES = """
			WITH candidate AS MATERIALIZED (
			        SELECT p.user_id
			        FROM active_user_presence p
			        WHERE p.expires_at <= :at
			        ORDER BY p.expires_at
			        LIMIT :limit
			        FOR UPDATE SKIP LOCKED)
			DELETE FROM active_user_presence target
			USING candidate
			WHERE target.user_id = candidate.user_id
			  AND target.expires_at <= :at
			""";

	// audience의 방향·거리·셀·snapshot 시각은 멱등 재생에 필요하므로 원점 암호문만 비운다.
	public static final String CLEAR_EXPIRED_POST_ORIGINS = """
			WITH candidate AS MATERIALIZED (
			        SELECT a.post_id
			        FROM post_audience a
			        JOIN direction_post post ON post.id = a.post_id
			        WHERE a.origin_position_ciphertext IS NOT NULL
			          AND post.expires_at <= :at
			        ORDER BY a.post_id
			        LIMIT :limit
			        FOR UPDATE OF a SKIP LOCKED)
			UPDATE post_audience target
			SET origin_position_ciphertext = NULL
			FROM candidate
			WHERE target.post_id = candidate.post_id
			  AND target.origin_position_ciphertext IS NOT NULL
			""";
}
