package com.dnd.qello.app.service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.dnd.qello.app.config.BootstrapProperties;
import com.dnd.qello.app.error.AppErrorCode;
import com.dnd.qello.app.error.AppException;
import com.dnd.qello.auth.domain.DevicePlatform;

import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class BootstrapCache {

	private static final int MAX_LOAD_ATTEMPTS = 3;

	private final Clock clock;
	private final BootstrapProperties properties;
	private final BootstrapSnapshotLoader loader;
	private final Map<DevicePlatform, Entry> entries = new EnumMap<>(DevicePlatform.class);
	private long generation;

	public BootstrapSnapshot get(DevicePlatform platform) {
		for (int attempt = 0; attempt < MAX_LOAD_ATTEMPTS; attempt++) {
			Instant now;
			long loadGeneration;
			synchronized (this) {
				now = clock.instant();
				Entry entry = entries.get(platform);
				if (entry != null && entry.contains(now)) {
					return entry.snapshot();
				}
				loadGeneration = generation;
			}
			BootstrapSnapshot snapshot = loader.load(platform, now);
			synchronized (this) {
				Instant completedAt = clock.instant();
				if (generation != loadGeneration || publicationChanged(snapshot, now, completedAt)) {
					continue;
				}
				storeIfFresh(platform, snapshot, now, completedAt);
				return snapshot;
			}
		}
		throw new AppException(AppErrorCode.BOOTSTRAP_TEMPORARILY_UNAVAILABLE, null, null);
	}

	public synchronized void invalidate() {
		generation++;
		entries.clear();
	}

	private static boolean publicationChanged(BootstrapSnapshot snapshot, Instant loadedAt, Instant completedAt) {
		return completedAt.isBefore(loadedAt)
				|| snapshot.nextPopupBoundary().filter(boundary -> !completedAt.isBefore(boundary)).isPresent();
	}

	private void storeIfFresh(DevicePlatform platform, BootstrapSnapshot snapshot, Instant loadedAt,
			Instant completedAt) {
		Instant expiry = loadedAt.plus(properties.cacheTtl());
		Instant nextBoundary = snapshot.nextPopupBoundary().orElse(expiry);
		Instant expiresAt = nextBoundary.isBefore(expiry) ? nextBoundary : expiry;
		if (completedAt.isBefore(expiresAt)) {
			entries.put(platform, new Entry(snapshot, loadedAt, expiresAt));
		}
	}

	private record Entry(BootstrapSnapshot snapshot, Instant loadedAt, Instant expiresAt) {
		boolean contains(Instant now) {
			return !now.isBefore(loadedAt) && now.isBefore(expiresAt);
		}
	}
}
