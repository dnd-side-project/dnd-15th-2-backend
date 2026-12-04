/**
 * Created at: 2026-12-03T18:17:56Z
 * Source scenario: TEST-PLAN-GH-395-COORDINATE-PURGE-INT-008
 */
package com.dnd.qello;

import java.math.BigDecimal;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.DefaultTransactionDefinition;

import com.dnd.qello.direction.domain.ActiveUserPresence;
import com.dnd.qello.direction.repository.ActiveUserPresenceRepository;
import com.dnd.qello.direction.repository.CoordinatePurgeRepository;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.BatchCommand;
import com.dnd.qello.direction.sweep.CoordinatePurgeSweepWorker.CoordinatePurgeResult;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
class CoordinatePurgeConcurrencyIntegrationTest extends PostgisContainerIntegrationTestSupport {

	private static final Instant AT = CoordinatePurgeSweepIntegrationTest.AT;
	private static final Duration WAIT = Duration.ofSeconds(10);

	@Autowired
	private JdbcTemplate jdbc;
	@Autowired
	private CoordinatePurgeSweepWorker worker;
	@Autowired
	private CoordinatePurgeRepository purgeRepository;
	@Autowired
	private ActiveUserPresenceRepository presenceRepository;
	@Autowired
	private PlatformTransactionManager transactionManager;

	private ExecutorService executor;

	@BeforeEach
	void reset() {
		CoordinatePurgeSweepIntegrationTest.resetCoordinateTables(jdbc);
		executor = Executors.newFixedThreadPool(2);
	}

	@AfterEach
	void shutdown() throws InterruptedException {
		executor.shutdownNow();
		assertThat(executor.awaitTermination(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
	}

	@Test
	@DisplayName("INT-008a: 두 인스턴스가 동시에 실행해도 만료 행을 한 번씩만 처리하고 모두 지운다")
	void concurrentWorkersPurgeEachRowOnce() throws Exception {
		CoordinatePurgeSweepIntegrationTest.seedExpiredPresences(jdbc, 1_000, AT.minusSeconds(1));
		CoordinatePurgeSweepIntegrationTest.seedExpiredOrigins(jdbc, 1_000, AT.minusSeconds(1));
		CyclicBarrier start = new CyclicBarrier(2);

		List<Future<CoordinatePurgeResult>> runs = List.of(
				executor.submit(() -> {
					start.await(WAIT.toSeconds(), TimeUnit.SECONDS);
					return worker.processBatch(new BatchCommand(100, 20, AT));
				}),
				executor.submit(() -> {
					start.await(WAIT.toSeconds(), TimeUnit.SECONDS);
					return worker.processBatch(new BatchCommand(100, 20, AT));
				}));
		CoordinatePurgeResult first = runs.get(0).get(WAIT.toSeconds(), TimeUnit.SECONDS);
		CoordinatePurgeResult second = runs.get(1).get(WAIT.toSeconds(), TimeUnit.SECONDS);

		assertThat(first.presences().failed() || second.presences().failed()).isFalse();
		assertThat(first.origins().failed() || second.origins().failed()).isFalse();
		assertThat(first.presences().purged() + second.presences().purged()).isEqualTo(1_000);
		assertThat(first.origins().purged() + second.origins().purged()).isEqualTo(1_000);
		assertThat(CoordinatePurgeSweepIntegrationTest.remainingPresences(jdbc)).isZero();
		assertThat(CoordinatePurgeSweepIntegrationTest.remainingOrigins(jdbc)).isZero();
	}

	@Test
	@DisplayName("INT-008b: 파기가 행을 잡은 사이 들어온 새 위치는 파기 commit 뒤 새 행으로 남는다")
	void newLocationWaitingOnPurgeSurvives() throws Exception {
		long user = CoordinateEncryptionTestFixture.user(jdbc);
		presenceRepository.save(presence(user, AT.minusSeconds(1)));
		TransactionStatus purge = transactionManager.getTransaction(new DefaultTransactionDefinition());
		CompletableFuture<Boolean> update;
		try {
			assertThat(purgeRepository.deleteExpiredPresences(AT, 500)).isEqualTo(1);
			update = CompletableFuture.supplyAsync(
					() -> presenceRepository.saveIfNewer(presence(user, AT.plusSeconds(86_400))), executor);
			awaitPresenceUpsertBlocked();
		} finally {
			transactionManager.commit(purge);
		}

		assertThat(update.get(WAIT.toSeconds(), TimeUnit.SECONDS)).isTrue();
		assertThat(storedExpiry(user)).isEqualTo(AT.plusSeconds(86_400));
	}

	@Test
	@DisplayName("INT-008b: 새 위치 갱신이 행을 잡고 있으면 파기는 건너뛰고 갱신된 행은 남는다")
	void purgeSkipsRowLockedByNewLocation() throws Exception {
		long user = CoordinateEncryptionTestFixture.user(jdbc);
		presenceRepository.save(presence(user, AT.minusSeconds(1)));
		TransactionStatus update = transactionManager.getTransaction(new DefaultTransactionDefinition());
		int deleted;
		try {
			assertThat(presenceRepository.saveIfNewer(presence(user, AT.plusSeconds(86_400)))).isTrue();
			deleted = executor.submit(() -> purgeRepository.deleteExpiredPresences(AT, 500))
					.get(WAIT.toSeconds(), TimeUnit.SECONDS);
		} finally {
			transactionManager.commit(update);
		}

		assertThat(deleted).isZero();
		assertThat(purgeRepository.deleteExpiredPresences(AT, 500)).isZero();
		assertThat(storedExpiry(user)).isEqualTo(AT.plusSeconds(86_400));
	}

	// 갱신 문장이 파기 트랜잭션의 잠금을 기다리는지 DB에서 직접 확인한다. 시간 지연이 아니라 상태를 보고 진행한다.
	// 이 조회는 파기 트랜잭션의 연결에서 돈다. PostgreSQL은 pg_stat_activity를 트랜잭션 동안 한 번만 읽어 두므로
	// 매번 스냅샷을 비워야 새 대기 상태가 보인다.
	private void awaitPresenceUpsertBlocked() {
		long deadline = System.nanoTime() + WAIT.toNanos();
		while (System.nanoTime() < deadline) {
			jdbc.queryForObject("SELECT pg_stat_clear_snapshot()", Object.class);
			Integer waiting = jdbc.queryForObject("""
					SELECT count(*) FROM pg_stat_activity
					WHERE wait_event_type = 'Lock' AND query LIKE '%INSERT INTO active_user_presence%'
					""", Integer.class);
			if (waiting != null && waiting > 0) {
				return;
			}
			Thread.onSpinWait();
		}
		throw new AssertionError("위치 갱신이 파기 잠금을 기다리는 상태가 되지 않았다");
	}

	private Instant storedExpiry(long user) {
		return jdbc.queryForObject("SELECT expires_at FROM active_user_presence WHERE user_id = ?", Timestamp.class,
				user).toInstant();
	}

	private static ActiveUserPresence presence(long user, Instant expiresAt) {
		return ActiveUserPresence.create(user, new BigDecimal("37.5"), new BigDecimal("127.0"), null, "KR",
				BigDecimal.ONE, true, expiresAt.minusSeconds(86_400), expiresAt);
	}
}
