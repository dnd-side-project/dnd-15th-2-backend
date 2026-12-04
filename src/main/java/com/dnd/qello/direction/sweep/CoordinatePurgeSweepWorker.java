package com.dnd.qello.direction.sweep;

import java.time.Clock;
import java.time.Instant;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import com.dnd.qello.direction.error.DirectionErrorCode;
import com.dnd.qello.direction.error.DirectionException;
import com.dnd.qello.direction.repository.CoordinatePurgeRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 보관 기간이 끝난 정확 좌표를 파기한다(#395, 위치기반서비스 점검표 C6).
 *
 * <p>
 * 위치 갱신 좌표는 {@code active_user_presence.expires_at}(관측 시각 + presence TTL)이 지나면
 * 행을 삭제하고, 발송 원점은 질문글 {@code expires_at}이 지나면 암호문만 NULL로 바꾼다. 한 번 실행할 때 batch가
 * 가득 차지 않을 때까지 반복해 backlog를 비우며, 실행당 batch 수 상한에 걸리면 다음 실행이 이어서 처리한다.
 * </p>
 *
 * <p>
 * 두 대상은 서로 독립이다. 한쪽 실패가 다른 쪽 파기를 막지 않고, 실패한 행은 다음 실행에서 다시 대상이 된다. DB 오류 메시지에 행
 * 값이 섞일 수 있어 로그에는 개수와 예외 유형만 남긴다.
 * </p>
 *
 * <p>
 * 다른 sweep과 같이 trigger를 갖지 않는다. 주기 실행은
 * {@code CoordinatePurgeSweepScheduledAdapter}가 맡는다.
 * </p>
 */
@Service
@RequiredArgsConstructor
@Slf4j
@Transactional(readOnly = true)
public class CoordinatePurgeSweepWorker {

	private final CoordinatePurgeRepository repository;
	private final Clock clock;

	// batch마다 repository 문장 하나가 따로 커밋돼야 한다. 클래스 read-only 트랜잭션에 합류하면 쓰기가 실패하므로
	// 진입 메서드는 트랜잭션 없이 실행한다.
	@Transactional(propagation = Propagation.NOT_SUPPORTED)
	public CoordinatePurgeResult processBatch(BatchCommand command) {
		requireCommand(command);
		Instant at = command.at() == null ? clock.instant() : command.at();
		TargetResult presences = drain(command, at, repository::deleteExpiredPresences);
		TargetResult origins = drain(command, at, repository::clearExpiredPostOrigins);
		CoordinatePurgeResult result = new CoordinatePurgeResult(presences, origins);
		logSummary(result);
		return result;
	}

	private TargetResult drain(BatchCommand command, Instant at, PurgeStep step) {
		int purged = 0;
		int batches = 0;
		try {
			while (batches < command.maxBatches()) {
				int count = step.purge(at, command.limit());
				batches++;
				purged += count;
				if (count < command.limit()) {
					return new TargetResult(purged, batches, false, null);
				}
			}
			return new TargetResult(purged, batches, true, null);
		} catch (RuntimeException failure) {
			return new TargetResult(purged, batches, false, failure.getClass().getSimpleName());
		}
	}

	private void logSummary(CoordinatePurgeResult result) {
		TargetResult presences = result.presences();
		TargetResult origins = result.origins();
		if (!presences.failed() && !origins.failed() && !presences.capped() && !origins.capped()) {
			log.info("좌표 파기 sweep 완료: presencePurged={} originPurged={}", presences.purged(), origins.purged());
			return;
		}
		log.warn("좌표 파기 sweep 완료: presencePurged={} presenceCapped={} presenceFailure={} "
				+ "originPurged={} originCapped={} originFailure={}",
				presences.purged(), presences.capped(), presences.failureType(),
				origins.purged(), origins.capped(), origins.failureType());
	}

	private void requireCommand(BatchCommand command) {
		if (command == null) {
			throw new DirectionException(DirectionErrorCode.REQUIRED_VALUE_MISSING, "command", "command는 필수입니다");
		}
	}

	@FunctionalInterface
	private interface PurgeStep {
		int purge(Instant at, int limit);
	}

	/** at이 null이면 두 대상 모두 Clock의 현재 시각 하나를 기준으로 판단한다. */
	public record BatchCommand(int limit, int maxBatches, Instant at) {
		public BatchCommand {
			if (limit <= 0) {
				throw new DirectionException(DirectionErrorCode.INVALID_VALUE_RANGE, "limit", "limit은 양수여야 합니다");
			}
			if (maxBatches <= 0) {
				throw new DirectionException(
						DirectionErrorCode.INVALID_VALUE_RANGE, "maxBatches", "maxBatches는 양수여야 합니다");
			}
		}
	}

	/** 대상 하나의 실행 결과. failureType은 실패한 경우의 예외 유형 이름이며 메시지는 담지 않는다. */
	public record TargetResult(int purged, int batches, boolean capped, String failureType) {
		public boolean failed() {
			return failureType != null;
		}
	}

	public record CoordinatePurgeResult(TargetResult presences, TargetResult origins) {
	}
}
