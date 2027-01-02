# GitHub Issue #500 Task Contract

> Generated at: `2027-01-02T19:07:57+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `차단 관계인 상대의 답변에 공감을 남길 수 없도록 제한`
- GitHub Issue: `#500`
- Branch: `fix/gh-500-blocked-answer-reaction`
- Base branch: `main`
- 테스트 계획 승인: `TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION`, Byuntil 발언 `"추천대로 승인"` (2027-01-02T19:15:41+09:00). 목록에 보이지 않는 다른 답변의 공감도 함께 막는 것, V8 트리거를 유지하고 동시 차단 경합을 수용하는 것, `AnswerReactionService` 생성자를 Java 관례에 맞추고 예외 항목을 정리하는 것을 포함한다. 커밋·push·PR·배포는 포함하지 않는다.
- 커밋 3개 분할, push, PR 생성: 승인됨(2027-01-02T19:38:52+09:00, 사용자 발언 `"승인"`). 배포는 포함하지 않는다.

## Objective

볼 수 없는 상대의 답변에는 새 공감도 남길 수 없게 한다.

## Findings

- `AnswerReactionService.requireEligibleReactor`는 답변 존재, 본인 답변 여부, 질문글 열람 자격만 확인한다. 답변 작성자와의 차단은 확인하지 않는다.
- 답변 목록(`PostAnswerQuerySql.SELECT_ANSWERS`)은 여기에 더해 공개 상태, 삭제 여부, 양방향 차단(#482), 본인 신고 여부를 확인한다. 공감 자격과 목록 자격을 같은 규칙으로 둔다는 `PostAnswerQueryRepository`의 설명과 다르다.
- V8 트리거는 본인 여부와 질문자·수신자 소속만 강제한다. 시점에 따라 달라지는 열람 자격은 조회 계층이 맡는다.

## Contract decisions

| # | 결정 |
| --- | --- |
| 1 | 조회자와 답변 작성자 사이에 어느 방향이든 활성 차단이 있으면 새 공감을 거절한다. 공감과 `ANSWER_REACTED` 이벤트를 저장하지 않는다. |
| 2 | 기존 403 `ANS-DOM-004`를 쓴다. 응답의 메시지와 이유에 차단 사실을 드러내지 않는다. |
| 3 | 차단을 모두 해제하면 다시 공감할 수 있다. |
| 4 | 공감 취소는 지금처럼 자격을 확인하지 않는다. 차단 전에 남긴 공감은 지우지 않고 집계 방식도 바꾸지 않는다. |
| 5 | 차단 조건은 #482의 `AnswerVisibilitySql`을 재사용한다. |
| 6 | 공감 자격은 답변 목록과 같은 조건을 쓴다. 공개되지 않았거나 삭제된 답변, 본인이 신고한 답변에도 새로 공감할 수 없다. |
| 7 | 자격은 판정 시점을 기준으로 한다. 판정 직후 차단이 커밋되면 공감이 남을 수 있으며, V8 트리거는 바꾸지 않는다. |
| 8 | 차단 뒤 이미 공감한 답변에 PUT을 다시 보내면 200 대신 403이다. 기존 공감은 그대로 남는다. |

## Scope

- 답변 공감의 자격 확인과 그에 필요한 조회
- `AnswerReactionService` 생성자의 Java 관례 적용과 `config/java-conventions/baseline.json`의 `JAVA-CONV-0045` 제거
- 공감 API 명세의 403 설명, 필요하면 `docs/api/openapi.json`과 `docs/error-codes.md`
- 관련 단위·통합 테스트, 테스트 계획과 보고서

## Explicit exclusions

- 질문글 공감, 공감 수 집계, 기존 공감 삭제, 공감 취소 규칙
- 차단·신고 API와 알림 동작의 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-500-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-500-impl`(승인 후 시작) | 독립 검증, PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 어느 쪽이 차단해도 상대 답변에 새 공감을 남길 수 없고, 공감과 이벤트가 저장되지 않는다.
- 차단 해제 후에는 다시 공감할 수 있다.
- 공개되지 않았거나 삭제된 답변, 본인이 신고한 답변의 새 공감도 403이다.
- 차단 전에 남긴 공감의 취소와 제3자의 공감은 그대로 동작한다.
