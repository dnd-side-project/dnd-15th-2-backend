package com.dnd.qello.filtering.error;

import org.springframework.http.HttpStatus;

import com.dnd.qello.common.error.ErrorCategory;
import com.dnd.qello.common.error.ErrorCode;

// filtering 기능의 오류 코드. BC 약어는 FLT.
//
// 코드 형식은 FLT-{CATEGORY}-{SEQ}, 한 번 배포한 코드 값은 변경 금지.
public enum FilteringErrorCode implements ErrorCode {

	// 식별자, target reference, 필수 값의 누락 또는 형식 오류
	REQUIRED_VALUE_MISSING(HttpStatus.BAD_REQUEST, "FLT-VAL-001", ErrorCategory.VAL, "필터링 필수 값이 없습니다."),

	// attemptGeneration이 1 미만이거나 target 식별자가 양수가 아님
	INVALID_VALUE_RANGE(HttpStatus.BAD_REQUEST, "FLT-VAL-002", ErrorCategory.VAL, "필터링 값의 범위가 올바르지 않습니다."),

	// 현재 job 상태에서 허용되지 않는 전이 시도. 재시도로 해결 불가
	INVALID_JOB_STATUS(HttpStatus.CONFLICT, "FLT-DOM-001", ErrorCategory.DOM, "현재 job 상태로는 요청을 처리할 수 없습니다."),

	// 이미 수동 결정으로 종결된 job에 자동 결과를 적용하려는 시도(INV-MAN-004)
	ALREADY_MANUALLY_RESOLVED(HttpStatus.CONFLICT, "FLT-DOM-002", ErrorCategory.DOM, "이미 수동으로 종결된 job입니다."),

	// job의 현재 attempt generation과 다른 generation의 결과 적용 시도(INV-GEN-004, INV-GEN-005)
	STALE_ATTEMPT_GENERATION(HttpStatus.CONFLICT, "FLT-DOM-003", ErrorCategory.DOM, "오래된 attempt generation의 결과입니다."),

	// 같은 대상·release로 이미 존재하는 manual review case 또는 appeal case
	DUPLICATE_CASE(HttpStatus.CONFLICT, "FLT-INFRA-001", ErrorCategory.INFRA, "이미 존재하는 case입니다."),

	// 같은 멱등키로 이미 등록된 job 존재. DB 유일성 제약에서 감지
	DUPLICATED_JOB(HttpStatus.CONFLICT, "FLT-INFRA-002", ErrorCategory.INFRA, "이미 접수된 job입니다."),

	// registry 참조 문자열(normalizationRef 등)의 공백 또는 허용 길이 초과
	INVALID_TEXT(HttpStatus.BAD_REQUEST, "FLT-VAL-003", ErrorCategory.VAL, "필터링 문자열 값이 올바르지 않습니다."),

	// registry 참조 값으로 "latest" alias를 쓰려는 시도(INV-REL-001)
	LATEST_ALIAS_NOT_ALLOWED(HttpStatus.BAD_REQUEST, "FLT-VAL-004", ErrorCategory.VAL, "\"latest\" alias는 사용할 수 없습니다."),

	// 현재 release 상태에서 허용되지 않는 전이 시도. 재시도로 해결 불가
	INVALID_RELEASE_STATUS(HttpStatus.CONFLICT, "FLT-DOM-004", ErrorCategory.DOM, "현재 release 상태로는 요청을 처리할 수 없습니다."),

	// 요청한 release를 찾을 수 없음
	RELEASE_NOT_FOUND(HttpStatus.NOT_FOUND, "FLT-DOM-005", ErrorCategory.DOM, "release를 찾을 수 없습니다."),

	// 현재 승격된 release가 없어 moderation job을 접수할 수 없음. fail-closed로
	// 거부한다 — 판정 불가 상태를 임의의 release로 대체하지 않는다(INV-GEN-002)
	NO_ACTIVE_RELEASE(HttpStatus.SERVICE_UNAVAILABLE, "FLT-DOM-006", ErrorCategory.DOM,
			"현재 승격된 moderation release가 없습니다."),

	// moderation 공급자 호출이 timeout/error로 끝나 판정을 완료하지 못함. 호출자가
	// 재시도·fail-closed 등을 결정해야 하며, 이 코드 자체를 ALLOW/BLOCK으로 바꾸지 않는다
	MODERATION_PROVIDER_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "FLT-EXT-001", ErrorCategory.EXT,
			"moderation 공급자 판정을 완료하지 못했습니다."),

	// 독립 보조 moderation 판정기 호출이 timeout/error로 끝나 판정을 완료하지 못함
	// (닉네임 동기 경로, INV-NICK-003~005). 주 판정기 실패 코드와 관측을 분리하기
	// 위한 별도 코드 — 이 코드 역시 ALLOW/BLOCK으로 바꾸지 않는다
	SECONDARY_MODERATOR_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "FLT-EXT-002", ErrorCategory.EXT,
			"보조 moderation 판정기 판정을 완료하지 못했습니다."),

	// outbox payload JSON 직렬화/역직렬화 실패. 입력값 검증 실패가 아니라 내부 오류이므로
	// INVALID_TEXT(FLT-VAL-003)와 구분한다
	PAYLOAD_SERIALIZATION_FAILED(HttpStatus.INTERNAL_SERVER_ERROR, "FLT-INFRA-003", ErrorCategory.INFRA,
			"payload 직렬화 처리에 실패했습니다."),

	// 현재 snapshot health 상태로는 허용되지 않는 전이 시도(#109). 재시도로 해결 불가
	INVALID_SNAPSHOT_HEALTH_STATUS(HttpStatus.CONFLICT, "FLT-DOM-007", ErrorCategory.DOM,
			"현재 snapshot health 상태로는 요청을 처리할 수 없습니다."),

	// emergency migration 대상 release가 pre-approved 조건(CANARY 또는 ROLLED_BACK)을
	// 만족하지 않거나 source release와 동일함(#109)
	INVALID_MIGRATION_TARGET(HttpStatus.CONFLICT, "FLT-DOM-008", ErrorCategory.DOM,
			"emergency migration 대상 release가 유효하지 않습니다."),

	// 이미 RESOLVED된 manual review case에 재결정을 시도함(#110, INV-MAN-001의
	// 연장 — case는 한 번만 종결된다)
	INVALID_MANUAL_REVIEW_CASE_STATUS(HttpStatus.CONFLICT, "FLT-DOM-009", ErrorCategory.DOM,
			"현재 manual review case 상태로는 요청을 처리할 수 없습니다."),

	// 요청한 manual review case를 찾을 수 없음(#110)
	MANUAL_REVIEW_CASE_NOT_FOUND(HttpStatus.NOT_FOUND, "FLT-DOM-010", ErrorCategory.DOM,
			"manual review case를 찾을 수 없습니다."),

	// 요청한 appeal case를 찾을 수 없음(#112)
	APPEAL_CASE_NOT_FOUND(HttpStatus.NOT_FOUND, "FLT-DOM-011", ErrorCategory.DOM,
			"appeal case를 찾을 수 없습니다."),

	// 이미 RESOLVED된 appeal case에 재결정을 시도하거나, 상태와 결정 필드가
	// 어긋난 조합을 만들려는 시도(#112)
	INVALID_APPEAL_CASE_STATUS(HttpStatus.CONFLICT, "FLT-DOM-012", ErrorCategory.DOM,
			"현재 appeal case 상태로는 요청을 처리할 수 없습니다."),

	// 이의제기 접수 기간(6개월)이 지난 뒤의 접수 시도(#112). 기산점을 확인할 수
	// 없는 경우는 이 코드로 거절하지 않고 접수를 허용한다(fallback)
	APPEAL_WINDOW_ELAPSED(HttpStatus.CONFLICT, "FLT-DOM-013", ErrorCategory.DOM,
			"이의제기 접수 기간이 지났습니다."),

	// 이의제기 대상 decision이 BLOCK이 아니어서 비공개 상태가 아님(#112)
	APPEAL_TARGET_NOT_HIDDEN(HttpStatus.CONFLICT, "FLT-DOM-014", ErrorCategory.DOM,
			"비공개 처리된 대상에만 이의제기할 수 있습니다."),

	// 대상 콘텐츠의 작성자가 아닌 사용자의 접수 시도(#112)
	APPEAL_NOT_OWNED(HttpStatus.FORBIDDEN, "FLT-DOM-015", ErrorCategory.DOM,
			"본인이 작성한 콘텐츠에만 이의제기할 수 있습니다."),

	// 접수 기간을 현재보다 이르거나 같은 시각으로 바꾸려는 시도(#112,
	// INV-APL-008·INV-APL-009 — 연장만 가능하고 단축 경로는 없다)
	APPEAL_EXPIRY_NOT_EXTENDABLE(HttpStatus.CONFLICT, "FLT-DOM-016", ErrorCategory.DOM,
			"이의제기 접수 기간은 연장만 할 수 있습니다."),

	// 이의제기 대상으로 지정한 filter decision을 찾을 수 없음(#112)
	FILTER_DECISION_NOT_FOUND(HttpStatus.NOT_FOUND, "FLT-DOM-017", ErrorCategory.DOM,
			"filter decision을 찾을 수 없습니다."),

	// 이의제기를 지원하지 않는 대상 유형(#112). NICKNAME은 동기 판정 경로라
	// 비공개(HIDDEN) 상태 자체가 존재하지 않는다
	UNSUPPORTED_APPEAL_TARGET(HttpStatus.BAD_REQUEST, "FLT-VAL-005", ErrorCategory.VAL,
			"이의제기를 지원하지 않는 대상 유형입니다."),

	// 접수자 계정이 없음(#494)
	APPEAL_ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "FLT-APP-001", ErrorCategory.APP,
			"이의제기를 접수할 계정을 찾을 수 없습니다."),

	// 접수자 계정이 활성 일반 사용자가 아님(#494)
	APPEAL_ACCOUNT_NOT_ELIGIBLE(HttpStatus.FORBIDDEN, "FLT-APP-002", ErrorCategory.APP,
			"현재 계정 상태로는 이의제기를 접수할 수 없습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final ErrorCategory category;
	private final String message;

	FilteringErrorCode(HttpStatus httpStatus, String code, ErrorCategory category, String message) {
		this.httpStatus = httpStatus;
		this.code = code;
		this.category = category;
		this.message = message;
	}

	@Override
	public HttpStatus httpStatus() {
		return httpStatus;
	}

	@Override
	public String code() {
		return code;
	}

	@Override
	public ErrorCategory category() {
		return category;
	}

	@Override
	public String message() {
		return message;
	}
}
