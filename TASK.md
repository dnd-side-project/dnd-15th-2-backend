# GitHub Issue #487 Task Contract

> Generated at: `2027-01-02T21:21:24+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `답변 작성자가 검토 상태와 거절 결과를 확인할 수 있도록 지원`
- GitHub Issue: `#487`
- Branch: `feat/gh-487-answer-review-status`
- Base branch: `main`

## Objective

답변 작성자가 수신 상세에서 내 답변의 검토 상태를 확인하고, 답변이 거절되면 알림을 한 번 받게 한다.

## Policy decisions

| # | 결정 | 상태 |
| --- | --- | --- |
| 1 | 상세 응답에 내 최신 답변(`answerId`, 본문, 사진, 접수 시각, 상태)을 추가한다. 없으면 `null`이다. | 확정. 2027-01-02 사용자 발언 `"추천대로 #487 백엔드 작업 진행해주고"` |
| 2 | 상태는 검토 중·공개·거절로 구분한다. 운영자 검토를 기다리는 답변은 검토 중이다. | 확정. Issue 완료 조건 |
| 3 | 거절 사유와 `filterDecisionId`는 내려주지 않는다. | 확정. 결정 1과 같은 발언 |
| 4 | 거절 알림은 질문글을 대상으로 한다. 만료 뒤 거절돼도 알림함 기록은 남기고, 상세 이동은 만료 전까지만 보장한다. | 확정. 결정 1과 같은 발언 |
| 5 | 알림 대상 응답에 상세 이동용 `postRecipientId`를 추가한다. | 확정. 결정 1과 같은 발언 |
| 6 | 최신 답변이 신고로 숨겨졌거나 삭제됐으면 내 답변을 `null`로 내려준다. 그보다 오래된 답변으로 대체하지 않는다. | 확정. 2027-01-02T21:32:18+09:00 사용자 발언 `"승인"` |
| 7 | 질문자가 탈퇴했거나 둘 사이에 차단이 있어도 거절 알림함 기록은 남기고 푸시만 보내지 않는다. 본인 답변의 검토 결과이기 때문이다. `NOTIFICATION_INBOX_DESIGN.md` §10의 차단 원칙에 대한 예외다. | 확정. 2027-01-02T21:32:18+09:00 사용자 발언 `"승인"` |
| 8 | `postRecipientId`는 본인이 그 상세를 열 수 있을 때만 내려준다. 넘김이 확정되는 등 열 수 없으면 `null`이다. | 확정. 2027-01-02T21:32:18+09:00 사용자 발언 `"승인"` |

## Scope

- 수신 상세 조회: 내 최신 답변 projection과 응답 DTO
- `AnswerNotificationService.reject`: 거절 저장과 같은 트랜잭션에서 거절 이벤트 기록
- 거절 이벤트 유형, 알림 유형, fan-out 처리기, 질문글 대상 알림 저장
- 이벤트·알림·알림 설정·푸시 그룹의 CHECK 제약을 넓히는 새 Flyway 마이그레이션
- 알림 설정 6종을 7종으로 확장, 푸시 설정 조회 SQL
- 알림 대상 응답의 `postRecipientId`
- API 문서, `docs/api/openapi.json`, 관련 제품·데이터 모델 문서
- 위 변경의 단위·통합 테스트, 테스트 계획과 보고서

## Explicit exclusions

- 거절 사유 공개, 이의제기 대상 확대와 인용 뒤 답변 복원
- 기존에 거절된 답변에 대한 소급 알림
- Android 변경(dnd-side-project/dnd-15th-2-android#103)
- 기존 답변 목록·답변 수의 기준 변경, 이미 적용된 마이그레이션 수정
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-487-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-487-impl` | 독립 검증, PR 승인 |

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

- 상세를 다시 열어도 내 최신 답변의 본문, 사진, 상태가 내려온다.
- 거절 시 알림이 정확히 한 번 만들어지고, 판정이 재처리돼도 늘지 않는다.
- 질문 만료 전에는 알림 대상 응답의 `postRecipientId`로 상세를 열 수 있다.
- 미공개 답변은 작성자에게만 보이고 답변 목록과 답변 수에 들어가지 않는다.
- 기존 응답 필드와 기존 알림 6종의 동작이 그대로다.

## Approval status

- Issue 갱신, 브랜치, `TASK.md`, 테스트 계획 준비: 승인됨. 2027-01-02 사용자 발언 `"추천대로 #487 백엔드 작업 진행해주고 안드로이드에는 이슈 만들어줘"`
- 결정 6~8과 테스트 계획 `TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS`: 승인됨(2027-01-02T21:32:18+09:00, 사용자 발언 `"승인"`)
- 구현과 테스트 작성·실행: 승인됨(같은 발언)
- 커밋 4개 분할, push, PR 생성: 승인됨(2027-01-02T22:50:06+09:00, 사용자 발언 `"승인"`)
