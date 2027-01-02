package com.dnd.qello.app.service;

import java.time.Clock;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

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
	private final Map<DevicePlatform, CompletableFuture<LoadResult>> inFlight = new EnumMap<>(DevicePlatform.class);

	public BootstrapSnapshot get(DevicePlatform platform) {
		for (int attempt = 0; attempt < MAX_LOAD_ATTEMPTS; attempt++) {
			Instant now;
			CompletableFuture<LoadResult> pending;
			boolean startsLoad;
			synchronized (this) {
				now = clock.instant();
				Entry entry = entries.get(platform);
				if (entry != null && entry.contains(now)) {
					return entry.snapshot();
				}
				pending = inFlight.get(platform);
				startsLoad = pending == null;
				if (startsLoad) {
					pending = new CompletableFuture<>();
					inFlight.put(platform, pending);
				}
			}
			if (startsLoad) {
				loadAndPublish(platform, now, pending);
			}
			BootstrapSnapshot snapshot = pending.join().snapshotOrThrow();
			if (snapshot != null) {
				return snapshot;
			}
		}
		throw new AppException(AppErrorCode.BOOTSTRAP_TEMPORARILY_UNAVAILABLE, null, null);
	}

	public synchronized void invalidate() {
		entries.clear();
		// A new generation cannot join a load that started before this commit.
		inFlight.clear();
	}

	private void loadAndPublish(DevicePlatform platform, Instant loadedAt, CompletableFuture<LoadResult> pending) {
		try {
			BootstrapSnapshot snapshot = loader.load(platform, loadedAt);
			synchronized (this) {
				Instant completedAt = clock.instant();
				if (inFlight.get(platform) != pending || publicationChanged(snapshot, loadedAt, completedAt)) {
					finishLoad(platform, pending, LoadResult.RETRY);
					return;
				}
				storeIfFresh(platform, snapshot, loadedAt, completedAt);
				finishLoad(platform, pending, new LoadResult(snapshot, null));
			}
		} catch (RuntimeException | Error failure) {
			synchronized (this) {
				finishLoad(platform, pending, new LoadResult(null, failure));
			}
		}
	}

	private void finishLoad(DevicePlatform platform, CompletableFuture<LoadResult> pending, LoadResult result) {
		inFlight.remove(platform, pending);
		pending.complete(result);
	}

	private static boolean publicationChanged(BootstrapSnapshot snapshot, Instant loadedAt, Instant completedAt) {
		return completedAt.isBefore(loadedAt)
				|| snapshot.nextBoundary().filter(boundary -> !completedAt.isBefore(boundary)).isPresent();
	}

	private void storeIfFresh(DevicePlatform platform, BootstrapSnapshot snapshot, Instant loadedAt,
			Instant completedAt) {
		Instant expiry = loadedAt.plus(properties.cacheTtl());
		Instant nextBoundary = snapshot.nextBoundary().orElse(expiry);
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

	private record LoadResult(BootstrapSnapshot snapshot, Throwable failure) {
		private static final LoadResult RETRY = new LoadResult(null, null);

		// Complete the future normally so joined requests receive the original
		// exception, not a wrapper.
		BootstrapSnapshot snapshotOrThrow() {
			if (failure instanceof RuntimeException exception) {
				throw exception;
			}
			if (failure instanceof Error error) {
				throw error;
			}
			return snapshot;
		}
	}
}
