package com.dnd.qello.auth.terms;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import com.dnd.qello.auth.terms.TermsAgreement.Type;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class TermsConsentHistory {

	private final JdbcTemplate jdbc;

	public void append(long userId, Type type, String version, Instant recordedAt) {
		jdbc.update("""
				INSERT INTO terms_consent_history (user_id, terms_type, terms_version, recorded_at)
				VALUES (?, ?, ?, ?)
				""", userId, type.name(), version, OffsetDateTime.ofInstant(recordedAt, ZoneOffset.UTC));
	}
}
