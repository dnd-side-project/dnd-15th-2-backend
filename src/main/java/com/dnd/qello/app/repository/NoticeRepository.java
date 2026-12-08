package com.dnd.qello.app.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Types;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.dnd.qello.app.domain.Notice;
import com.dnd.qello.app.domain.Notice.Category;
import com.dnd.qello.app.domain.Notice.Publication;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class NoticeRepository {

	private final JdbcClient jdbc;

	public List<Notice> findAll() {
		return jdbc.sql("SELECT * FROM notice ORDER BY starts_at DESC, id DESC").query(NoticeRepository::map).list();
	}

	public List<Notice> findPopups(Instant now) {
		return jdbc.sql("""
				SELECT * FROM notice
				WHERE active AND show_as_popup AND starts_at <= :now AND ends_at > :now
				ORDER BY starts_at DESC, id DESC
				""")
				.param("now", now.atOffset(ZoneOffset.UTC))
				.query(NoticeRepository::map)
				.list();
	}

	public Optional<Instant> nextPopupBoundary(Instant now) {
		return jdbc.sql("""
				SELECT LEAST(
				    (SELECT min(starts_at) FROM notice WHERE active AND show_as_popup AND starts_at > :now),
				    (SELECT min(ends_at) FROM notice WHERE active AND show_as_popup AND ends_at > :now)
				) AS boundary
				""")
				.param("now", now.atOffset(ZoneOffset.UTC))
				.query((row, number) -> row.getObject("boundary", OffsetDateTime.class))
				.optional()
				.map(OffsetDateTime::toInstant);
	}

	public Notice insert(Publication publication, Instant now) {
		return bind(jdbc.sql("""
				INSERT INTO notice (category, title, body, show_as_popup, starts_at, ends_at, link_url, active,
				                    created_at, updated_at)
				VALUES (:category, :title, :body, :popup, :starts, :ends, :link, :active, :now, :now)
				RETURNING *
				"""), publication, now)
				.query(NoticeRepository::map)
				.single();
	}

	public Optional<Notice> update(long id, Publication publication, Instant now) {
		return bind(jdbc.sql("""
				UPDATE notice SET category = :category, title = :title, body = :body, show_as_popup = :popup,
				    starts_at = :starts, ends_at = :ends, link_url = :link, active = :active, updated_at = :now
				WHERE id = :id
				RETURNING *
				"""), publication, now)
				.param("id", id)
				.query(NoticeRepository::map)
				.optional();
	}

	public Optional<Notice> deactivate(long id, Instant now) {
		return jdbc.sql("""
				UPDATE notice SET active = false, updated_at = :now WHERE id = :id RETURNING *
				""")
				.param("now", now.atOffset(ZoneOffset.UTC))
				.param("id", id)
				.query(NoticeRepository::map)
				.optional();
	}

	private static JdbcClient.StatementSpec bind(JdbcClient.StatementSpec statement, Publication input, Instant now) {
		return statement.param("category", input.category().name()).param("title", input.title())
				.param("body", input.body()).param("popup", input.showAsPopup()).param("active", input.active())
				.param("starts", input.startsAt().atOffset(ZoneOffset.UTC))
				.param("ends", input.endsAt().atOffset(ZoneOffset.UTC))
				.param("link", input.linkUrl(), Types.VARCHAR).param("now", now.atOffset(ZoneOffset.UTC));
	}

	private static Notice map(ResultSet row, int number) throws SQLException {
		Publication publication = new Publication(Category.valueOf(row.getString("category")), row.getString("title"),
				row.getString("body"), row.getBoolean("show_as_popup"), instant(row, "starts_at"),
				instant(row, "ends_at"), row.getString("link_url"), row.getBoolean("active"));
		return new Notice(row.getLong("id"), publication, instant(row, "created_at"), instant(row, "updated_at"));
	}

	private static Instant instant(ResultSet row, String column) throws SQLException {
		return row.getObject(column, OffsetDateTime.class).toInstant();
	}
}
