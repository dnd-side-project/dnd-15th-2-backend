package com.dnd.qello.direction.repository;

import java.time.Instant;

/**
 * 보관 기간이 끝난 정확 좌표를 물리적으로 지운다(#395, 위치기반서비스 점검표 C6).
 *
 * <p>
 * 각 메서드는 한 문장으로 최대 {@code limit}건을 처리하고 그 문장 안에서 커밋된다. 다른 인스턴스가 잠근 행은 건너뛰므로 여러
 * 인스턴스가 동시에 호출해도 같은 행을 두 번 처리하지 않는다.
 * </p>
 */
public interface CoordinatePurgeRepository {

	/** {@code expires_at <= at}인 위치 행을 삭제하고 삭제한 행 수를 돌려준다. 수신 허용 여부와 무관하다. */
	int deleteExpiredPresences(Instant at, int limit);

	/** 질문글의 {@code expires_at <= at}인 발송 원점 암호문을 NULL로 바꾸고 바꾼 행 수를 돌려준다. */
	int clearExpiredPostOrigins(Instant at, int limit);
}
