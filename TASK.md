# GitHub Issue #482 Task Contract

> Generated at: `2027-01-02T18:19:48+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `사용자 차단 후 기존 답변 본문과 답변 수에 양방향 가시성 적용`
- GitHub Issue: `#482`
- Branch: `fix/gh-482-block-answer-visibility`
- Base branch: `main`
- 테스트 계획 승인: `TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY`, Byuntil 발언 `"둘 다 승인, 구현 진행해줘"` (2027-01-02T18:26:56+09:00). 나머지 하나는 숨겨진 답변의 공감 제한을 별도 이슈로 나누는 결정이다. 커밋·push·PR·배포는 포함하지 않는다.
- 커밋·push·PR 승인: Byuntil 발언 `"응 커밋하고 PR까지 올려줘"` (2027-01-02). 배포는 포함하지 않는다.

## Objective

차단 관계인 두 사용자는 누가 차단했는지와 관계없이 상대가 쓴 답변을 본문·전체 수·미읽음 수에서 함께 보지 못하게 한다.

## Findings

- `PostAnswerQuerySql.SELECT_ANSWERS`, `SentPostQuerySql.SELECT_CARD`의 집계 2곳, `InboxQuerySql.SELECT_CARD`의 집계 2곳이 "조회자가 차단한 작성자"만 제외한다. "조회자를 차단한 작성자"는 남는다.
- 같은 판정이 이미 양방향인 곳: `CAN_VIEW_ANSWERS_SQL`(질문자와 조회자), `FeedScopeSql.ACTIVE_POST_VISIBILITY`, `ReportTargetSql`, 알림과 매칭 SQL.
- 역방향 조회용 부분 인덱스 `user_block_reverse_idx`가 이미 있다.

## Contract decisions

| # | 결정 |
| --- | --- |
| 1 | 조회자와 답변 작성자 사이에 어느 방향이든 활성 차단이 있으면 그 답변을 본문·전체 수·미읽음 수에서 모두 뺀다. 질문자와 수신자, 같은 질문을 받은 수신자끼리 모두 해당한다. |
| 2 | 작성자 본인의 답변과 차단 관계가 없는 제3자의 답변은 유지한다. 제3자가 보는 화면은 바뀌지 않는다. |
| 3 | 차단을 해제하면 답변과 집계가 다시 보인다. 서로 차단했다면 둘 다 해제해야 보인다. 원본 답변과 읽음 기준 시각은 바꾸지 않는다. |
| 4 | 다섯 곳이 같은 SQL 조각을 쓴다. 신고·삭제·만료 조건과 질문글 열람 자격은 그대로 둔다. |

## Scope

- `feed/repository/jdbc/sql`의 답변 작성자 차단 조건과 공통 SQL 조각
- 관련 통합·단위 테스트
- 테스트 계획과 보고서

## Explicit exclusions

- 차단·해제 API, 수신 슬롯 반환, 매칭, 알림의 동작 변경(회귀 확인만 한다)
- 질문 공감 수·답변 공감 수의 집계 방식, 답변 공감 자격 변경
- 운영자 계정 정지, 기존 콘텐츠 삭제, DB 스키마 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-482-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-482-impl`(승인 후 시작) | 독립 검증, PR 승인 |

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

- 차단 주체를 양쪽으로 바꿔도 상대가 쓴 답변이 상세·전체 수·미읽음 수에서 함께 빠진다.
- 제3자의 답변과 집계가 보존되고, 차단 해제 후 다시 보인다.
- 기존 수신 슬롯 반환, 신규 매칭과 알림 제한에 회귀가 없다.
- 병합 후 RC-01 · SAFE-04(BUG-016) 재검증은 별도로 진행한다.
