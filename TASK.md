# GitHub Issue #491 Task Contract

> Generated at: `2027-01-02T23:10:51+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `탈퇴 완료 후 기존 세션에서 삭제 상태를 확인할 수 있도록 프로필 조회 계약 보완`
- GitHub Issue: `#491`
- Branch: `fix/gh-491-deleted-account-profile`
- Base branch: `main`

## Objective

탈퇴가 끝난 계정의 기존 액세스 토큰으로 프로필을 조회하면, 앱이 삭제 완료를 구분할 수 있는 오류를 반환한다. 삭제된 계정을 정상 사용자로 반환하지 않는다.

## Cause

`ProfileService.getProfile`은 계정이 있는지만 확인한다. 삭제 처리는 계정 행을 지우지 않고 `DELETED`로 바꾸므로, 만료 전 토큰으로는 200이 나온다. Android는 이 조회가 401이면 삭제로 판단한다.

## Policy decisions

| # | 결정 | 상태 |
| --- | --- | --- |
| 1 | `GET /api/v1/me/profile`은 `DELETED` 계정이면 401과 새 코드 `ACC-APP-006`을 반환한다. Android는 401을 받으면 토큰을 재발급해 보고, 그 재발급도 401일 때 저장된 계정 정보를 지운다. 403·404·410은 현재 앱이 삭제로 처리하지 못한다. 전용 코드가 있으면 토큰 만료(`CMN-VAL-003`)와 구분할 수 있다. | 확정(2027-01-02T23:23:58+09:00) |
| 2 | 프로필 조회만 바꾼다. 다른 조회 API는 기존처럼 토큰 만료까지 최대 30분 유지한다. 인증 필터에 계정 조회를 넣지 않는다. | 확정(2027-01-02T23:23:58+09:00) |
| 3 | `BLOCKED` 계정의 프로필 조회는 지금처럼 200이다. 삭제와 혼동하지 않게 하고, 차단 반영은 재발급 403이 맡는다. | 확정(2027-01-02T23:23:58+09:00) |
| 4 | 삭제 예정 시각이 지났지만 정리 작업 전이면 아직 `WITHDRAWAL_PENDING`이므로 프로필은 200이다. 이때 철회는 기존 409 `ACC-DOM-004`로 거절한다. | 확정(2027-01-02T23:23:58+09:00) |
| 5 | 만료·위조 토큰의 401 응답은 바꾸지 않는다. 본문이 비어 있을 수 있지만 모든 앱 API에 걸친 기존 동작이다. 삭제는 `ACC-APP-006`으로만 구분하고, 본문 보완은 필요하면 별도 이슈로 다룬다. | 확정(2027-01-02T23:23:58+09:00) |

## Scope

- 프로필 조회의 삭제 계정 판정과 오류 코드 1개
- API 문서(`ProfileApiSpec`, `docs/api/openapi.json`), `docs/error-codes.md`, `docs/product/AUTH_DESIGN.md` §4.7
- 단위·통합 회귀 테스트

## Explicit exclusions

- 전체 JWT 즉시 폐기, 차단 캐시, 다른 조회 API의 계정 상태 검사
- 탈퇴 요청·철회·정리 작업·재발급 동작 변경
- DB 구조 변경
- Android 구현과 앱 검증(dnd-side-project/dnd-15th-2-android#101)
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 승인 관리, 독립 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-491-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 실행 | 구현 터미널 `omo-491-impl`(승인 뒤 시작) | 오케스트레이터 검토 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 만든 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
./gradlew javaConventionCheck test
git diff --check
```

## Completion criteria

- 실제 정리 작업 전후에 같은 토큰으로 조회하면 전에는 200, 후에는 401 `ACC-APP-006`이다.
- `ACTIVE`의 이용과 `WITHDRAWAL_PENDING`의 기한 내 철회·재발급이 그대로 동작하고, 삭제 후 재발급은 계속 401이다.
- 상태별 응답이 API 문서와 회귀 테스트에 반영된다.
- Android 검증은 #101에서 한다. 이 PR만으로는 완료로 표시하지 않는다.

## Approval status

- 브랜치, `TASK.md`, 테스트 계획 준비: 승인됨(2027-01-02, 사용자 발언 `"#491 이슈 이어서 진행해"`)
- 결정 1~5, 테스트 계획, 구현: 승인됨(2027-01-02T23:23:58+09:00, 사용자 발언 `"승인"`)
- 커밋 3개 분할, push, PR 생성: 승인됨(2027-01-02T23:51:34+09:00, 사용자 발언 `"승인"`)

## Rollback

이 PR을 되돌리고 다시 배포하면 이전 동작으로 돌아간다. 되돌릴 데이터는 없다.
