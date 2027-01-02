package com.dnd.qello.answer.error;

import org.springframework.http.HttpStatus;

import com.dnd.qello.common.error.ErrorCategory;
import com.dnd.qello.common.error.ErrorCode;

// answer 기능의 오류 코드. BC 약어는 ANS.
//
// 코드 형식은 ANS-{CATEGORY}-{SEQ}, 한 번 배포한 코드 값은 변경 금지.
// 값 단위 검증은 코드를 늘리지 않고 예외의 field와 reason으로 구분.
// 답변 본문은 사용자 콘텐츠이므로 메시지에 포함 금지.
public enum AnswerErrorCode implements ErrorCode {

	// 답변, 작성자, 수신자의 식별자가 양수가 아님
	INVALID_ID(HttpStatus.BAD_REQUEST, "ANS-VAL-001", ErrorCategory.VAL, "답변 식별자가 올바르지 않습니다."),

	// 상태, 시각처럼 반드시 있어야 하는 값의 누락
	REQUIRED_VALUE_MISSING(HttpStatus.BAD_REQUEST, "ANS-VAL-002", ErrorCategory.VAL, "답변 필수 값이 없습니다."),

	// 멱등키, 지역 코드, 거리 구간의 공백 또는 허용 길이 초과
	INVALID_TEXT(HttpStatus.BAD_REQUEST, "ANS-VAL-003", ErrorCategory.VAL, "답변 문자열 값이 올바르지 않습니다."),

	// 발신자 기준 방위각의 [0, 360) 범위 이탈
	INVALID_BEARING(HttpStatus.BAD_REQUEST, "ANS-VAL-004", ErrorCategory.VAL, "방위각이 올바르지 않습니다."),

	// 미디어 첨부 대상이 게시글과 답변 중 정확히 하나가 아니거나 식별자 오류
	INVALID_MEDIA_TARGET(HttpStatus.BAD_REQUEST, "ANS-VAL-005", ErrorCategory.VAL, "미디어 첨부 대상이 올바르지 않습니다."),

	// 미디어 metadata(mime type, 크기, storage key, checksum) 형식·화이트리스트 위반
	INVALID_MEDIA_METADATA(HttpStatus.BAD_REQUEST, "ANS-VAL-006", ErrorCategory.VAL, "미디어 값이 올바르지 않습니다."),

	// 거리(distanceM) 값이 음수
	INVALID_VALUE_RANGE(HttpStatus.BAD_REQUEST, "ANS-VAL-007", ErrorCategory.VAL, "값의 범위가 올바르지 않습니다."),

	// 답변 상태와 게시·삭제 시각의 불일치
	INVALID_ANSWER_STATE(HttpStatus.BAD_REQUEST, "ANS-DOM-001", ErrorCategory.DOM, "답변 상태와 값이 맞지 않습니다."),

	// 현재 답변 상태에서 허용되지 않는 전이 시도. 재시도로 해결 불가
	INVALID_ANSWER_STATUS(HttpStatus.CONFLICT, "ANS-DOM-002", ErrorCategory.DOM, "현재 답변 상태로는 요청을 처리할 수 없습니다."),

	// 안전 검사 미통과 답변의 공개 시도
	SAFETY_CHECK_NOT_PASSED(HttpStatus.CONFLICT, "ANS-DOM-003", ErrorCategory.DOM, "안전 검사를 통과한 답변만 공개할 수 있습니다."),

	// 그 질문글을 볼 수 있는 사람(질문글 작성자 또는 수신 자격자)이 아니거나 자기 답변에 공감을 시도. answer_reaction의
	// 지연 constraint trigger에서 커밋 시점에도 감지. 재시도로 해결 불가
	INELIGIBLE_REACTOR(HttpStatus.FORBIDDEN, "ANS-DOM-004", ErrorCategory.DOM, "그 질문글을 볼 수 있는 사람만 답변에 공감할 수 있습니다."),

	// 미디어 상태와 삭제 시각처럼 함께 있어야 하는 값의 불일치
	INVALID_MEDIA_STATE(HttpStatus.BAD_REQUEST, "ANS-DOM-005", ErrorCategory.DOM, "미디어 상태와 값이 맞지 않습니다."),

	// 현재 미디어 상태에서 허용되지 않는 전이 시도(예: DELETED 이후 재전이). 재시도로 해결 불가
	INVALID_MEDIA_STATUS(HttpStatus.CONFLICT, "ANS-DOM-006", ErrorCategory.DOM, "현재 미디어 상태로는 요청을 처리할 수 없습니다."),

	// 요청한 미디어 자산을 찾을 수 없음
	MEDIA_NOT_FOUND(HttpStatus.NOT_FOUND, "ANS-DOM-007", ErrorCategory.DOM, "미디어를 찾을 수 없습니다."),

	// presigned URL 발급 요청자 또는 attach 요청자가 미디어·대상 콘텐츠의 소유자가 아님
	MEDIA_OWNER_MISMATCH(HttpStatus.FORBIDDEN, "ANS-DOM-008", ErrorCategory.DOM, "본인 소유의 미디어만 사용할 수 있습니다."),

	// attach/detach 결과로 공개 상태 콘텐츠가 본문도 READY 미디어도 없게 됨.
	// ct_media_attachment_preserves_content/
	// ct_media_status_preserves_content deferred trigger의 애플리케이션 사전 검증
	MEDIA_CONTENT_REQUIRED(HttpStatus.CONFLICT, "ANS-DOM-009", ErrorCategory.DOM, "공개된 콘텐츠는 본문 또는 미디어가 있어야 합니다."),

	// editCount와 editedAt의 동치(수정 이력이 있으면 반드시 시각이 있다) 위반.
	// ck_answer_edit_count_edited_at의
	// 애플리케이션 사전 검증
	INVALID_EDIT_STATE(HttpStatus.BAD_REQUEST, "ANS-DOM-010", ErrorCategory.DOM, "수정 횟수와 수정 시각이 맞지 않습니다."),

	// 존재하지 않거나, 본인 소유가 아니거나, 만료·차단·넘김확정으로 답변할 수 없는 수신 항목.
	// 정보 노출을 막기 위해 세 경우를 구분하지 않는다(GitHub #125)
	RECIPIENT_NOT_FOUND(HttpStatus.NOT_FOUND, "ANS-DOM-011", ErrorCategory.DOM, "답변할 수 있는 수신 항목을 찾을 수 없습니다."),

	// moderation 결과 처리(publish/reject) 시점에 대상 answerId가 존재하지 않음. FilterJob target에서
	// 유래한 내부 호출이라 사용자 입력 검증이 아니라 상태 불변식 위반이다(GitHub #125)
	ANSWER_NOT_FOUND(HttpStatus.NOT_FOUND, "ANS-DOM-012", ErrorCategory.DOM, "답변을 찾을 수 없습니다."),

	// 같은 (authorId, Idempotency-Key)로 다른 postRecipientId·본문·미디어 조합을 재사용한 요청
	IDEMPOTENCY_KEY_REUSED(HttpStatus.CONFLICT, "ANS-APP-001", ErrorCategory.APP, "같은 멱등키로 다른 요청을 재사용할 수 없습니다."),

	// 답변 제출 대상 계정 부재. Account 예외를 기능 경계 밖으로 노출하지 않는다
	ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "ANS-APP-002", ErrorCategory.APP, "답변을 제출할 계정을 찾을 수 없습니다."),

	// 차단·삭제 계정 또는 일반 사용자가 아닌 계정의 답변 제출 시도
	ACCOUNT_NOT_ELIGIBLE(HttpStatus.FORBIDDEN, "ANS-APP-003", ErrorCategory.APP, "답변을 제출할 수 없는 계정입니다."),

	// moderation deadlineWindow 운영값이 아직 결정되지 않아 filtering intake가 활성화되지 않음(TASK.md
	// 제외 항목). 값이 정해지면 해소된다
	MODERATION_INTAKE_NOT_CONFIGURED(HttpStatus.SERVICE_UNAVAILABLE, "ANS-APP-004", ErrorCategory.APP,
			"현재 답변 제출을 처리할 수 없습니다."),

	MEDIA_ACCOUNT_NOT_FOUND(HttpStatus.NOT_FOUND, "ANS-APP-005", ErrorCategory.APP,
			"미디어 업로드를 요청한 계정을 찾을 수 없습니다."),

	MEDIA_ACCOUNT_NOT_ELIGIBLE(HttpStatus.FORBIDDEN, "ANS-APP-006", ErrorCategory.APP,
			"현재 계정으로는 미디어를 업로드하거나 업로드를 확인할 수 없습니다."),

	// 같은 멱등키로 이미 등록된 답변 존재. DB 유일성 제약에서 감지
	DUPLICATED_ANSWER(HttpStatus.CONFLICT, "ANS-INFRA-001", ErrorCategory.INFRA, "이미 등록된 답변입니다."),

	// 한 수신 항목에 이미 활성(REJECTED가 아닌) 답변이 존재. uq_answer_one_per_recipient에서 감지
	DUPLICATE_ACTIVE_ANSWER(HttpStatus.CONFLICT, "ANS-INFRA-002", ErrorCategory.INFRA, "이미 이 수신 항목에 답변이 등록되었습니다."),

	// presigned URL 발급/HeadObject 호출 중 객체 존재 여부와 무관한 S3 통신 실패(네트워크, timeout, 5xx).
	// 재시도 후보
	STORAGE_UNAVAILABLE(HttpStatus.SERVICE_UNAVAILABLE, "ANS-EXT-001", ErrorCategory.EXT, "미디어 저장소에 연결할 수 없습니다.");

	private final HttpStatus httpStatus;
	private final String code;
	private final ErrorCategory category;
	private final String message;

	AnswerErrorCode(HttpStatus httpStatus, String code, ErrorCategory category, String message) {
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
