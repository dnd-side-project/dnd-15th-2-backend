package com.dnd.qello.app.repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import com.dnd.qello.app.domain.AppVersion;
import com.dnd.qello.app.domain.VersionPolicy;
import com.dnd.qello.auth.domain.DevicePlatform;

import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class VersionPolicyRepository {

	private static final String UPSERT = """
			INSERT INTO app_version_policy (
			    platform, minimum_supported_major, minimum_supported_minor, minimum_supported_patch,
			    latest_major, latest_minor, latest_patch, store_url, updated_at)
			VALUES (:platform, :minMajor, :minMinor, :minPatch, :major, :minor, :patch, :url, :updatedAt)
			ON CONFLICT (platform) DO UPDATE SET
			    minimum_supported_major = EXCLUDED.minimum_supported_major,
			    minimum_supported_minor = EXCLUDED.minimum_supported_minor,
			    minimum_supported_patch = EXCLUDED.minimum_supported_patch,
			    latest_major = EXCLUDED.latest_major, latest_minor = EXCLUDED.latest_minor,
			    latest_patch = EXCLUDED.latest_patch, store_url = EXCLUDED.store_url,
			    updated_at = EXCLUDED.updated_at
			RETURNING *
			""";

	private final JdbcClient jdbc;

	public Optional<VersionPolicy> find(DevicePlatform platform) {
		return jdbc.sql("SELECT * FROM app_version_policy WHERE platform = :platform")
				.param("platform", platform.name())
				.query(VersionPolicyRepository::map)
				.optional();
	}

	public List<VersionPolicy> findAll() {
		return jdbc.sql("SELECT * FROM app_version_policy ORDER BY platform")
				.query(VersionPolicyRepository::map)
				.list();
	}

	public VersionPolicy upsert(VersionPolicy policy) {
		AppVersion min = policy.minimumSupportedVersion();
		AppVersion latest = policy.latestVersion();
		return jdbc.sql(UPSERT)
				.param("platform", policy.platform().name())
				.param("minMajor", min.major()).param("minMinor", min.minor()).param("minPatch", min.patch())
				.param("major", latest.major()).param("minor", latest.minor()).param("patch", latest.patch())
				.param("url", policy.storeUrl())
				.param("updatedAt", policy.updatedAt().atOffset(ZoneOffset.UTC))
				.query(VersionPolicyRepository::map)
				.single();
	}

	private static VersionPolicy map(ResultSet row, int rowNum) throws SQLException {
		return new VersionPolicy(DevicePlatform.valueOf(row.getString("platform")),
				readVersion(row, "minimum_supported"), readVersion(row, "latest"),
				row.getString("store_url"), row.getObject("updated_at", OffsetDateTime.class).toInstant());
	}

	private static AppVersion readVersion(ResultSet row, String prefix) throws SQLException {
		return new AppVersion(row.getInt(prefix + "_major"), row.getInt(prefix + "_minor"),
				row.getInt(prefix + "_patch"));
	}
}
