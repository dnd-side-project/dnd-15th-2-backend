package com.dnd.qello.direction.repository.jdbc;

import java.sql.Timestamp;
import java.time.Instant;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import com.dnd.qello.direction.repository.CoordinatePurgeRepository;
import com.dnd.qello.direction.repository.jdbc.sql.CoordinatePurgeSql;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@Repository
public class JdbcCoordinatePurgeRepository implements CoordinatePurgeRepository {

	private final NamedParameterJdbcTemplate jdbc;

	@Override
	public int deleteExpiredPresences(Instant at, int limit) {
		return jdbc.update(CoordinatePurgeSql.DELETE_EXPIRED_PRESENCES, parameters(at, limit));
	}

	@Override
	public int clearExpiredPostOrigins(Instant at, int limit) {
		return jdbc.update(CoordinatePurgeSql.CLEAR_EXPIRED_POST_ORIGINS, parameters(at, limit));
	}

	private static MapSqlParameterSource parameters(Instant at, int limit) {
		return new MapSqlParameterSource()
				.addValue("at", Timestamp.from(at))
				.addValue("limit", limit);
	}
}
