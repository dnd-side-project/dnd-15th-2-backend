# GitHub Issue #489 Task Contract

> Generated at: `2027-01-02T20:42:27+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `Label Policy PR 라벨 자동화 중단: pull_request_target 기본 차단 대응`
- GitHub Issue: `#489`
- Branch: `fix/gh-489-label-policy-event`
- Base branch: `main`

## Objective

`Label Policy`가 PR에서 다시 실행되어 `type: *`와 `status: needs-review` 라벨을 자동으로 붙이게 한다.

## Cause

GitHub이 2026-12-02부터 공개 저장소의 `pull_request_target`을 기본 차단했다. 이 이벤트를 명시적으로 허용하는 Actions 이벤트 정책이 있으면 실행된다. 2027-01-02 조회 결과 이 저장소의 정책은 0개다. 이 이벤트를 쓰는 워크플로는 `label-policy.yml` 하나다.

- [GitHub 공지](https://blog.github.com/changelog/2026-12-02-github-actions-will-block-pull-request-target-by-default-in-affected-public-repo/)
- [기본 정책 설명](https://docs.github.com/en/actions/reference/security/securely-using-pull_request_target)
- [정책 API](https://docs.github.com/en/rest/actions/policies)

## Policy decisions

| # | 결정 | 상태 |
| --- | --- | --- |
| 1 | 저장소 Actions 정책 `label-policy-events`를 만든다. 대상은 `.github/workflows/label-policy.yml`뿐이고 허용 이벤트는 이 파일이 쓰는 `push`, `issues`, `pull_request_target`, `workflow_dispatch`다. 정책은 허용 목록이라 하나라도 빠지면 그 이벤트의 실행이 막힌다. | 확정. 2027-01-02T20:48:00+09:00 사용자 발언 `"전부 승인, 설정 적용하고 문서도 고쳐줘"` |
| 2 | `docs/harness/GITHUB_ENFORCEMENT.md` §1·§7과 `LABELS.md`의 Ruleset 안내를 2027-01-02 실제 설정에 맞춘다(승인 0명, 필수 검사 `policy`·`test`·`deployment-test`). 지금 문서는 `classify-pull-request`를 필수로 지정하라고 안내한다. Issue 범위에도 추가했다. | 확정. 2027-01-02T20:48:00+09:00 사용자 발언 `"전부 승인, 설정 적용하고 문서도 고쳐줘"` |

## Scope

- 저장소 Actions 이벤트 정책 1개(결정 1)
- `docs/harness/GITHUB_ENFORCEMENT.md`: 정책의 위치, 대상 파일, 허용 이벤트와 이유
- `docs/harness/LABELS.md`: 이 정책이 없으면 PR 라벨 자동화가 멈춘다는 점
- 두 문서의 Ruleset 안내(결정 2)

## Explicit exclusions

- `label-policy.yml`, `scripts/validate-workflows.py`와 라벨 종류·분류 규칙 변경
- `main-ruleset`의 필수 검사 목록 변경
- 이미 닫힌 PR의 라벨 보정
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 정책 적용과 확인, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 문서 수정 | 구현 터미널 `omo-489-impl`(승인 뒤 시작) | 오케스트레이터 검토 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 만든 새 worktree).

## Validation

Java 코드와 JUnit 테스트는 바꾸지 않는다. 라벨 동작은 이 작업의 PR로 확인한다.

| 확인할 것 | 방법 |
| --- | --- |
| 저장소 브랜치 PR | Draft로 열어 `classify-pull-request` 성공, `type: bug` 1개, `status: needs-review` 없음 |
| Draft 전환 | Ready에서 `status: needs-review`가 붙고 Draft로 되돌리면 제거됨 |
| Issue 이벤트 | 정책 적용 뒤에도 `classify-issue`가 실행됨 |
| fork PR | 정책 적용 뒤 처음 올라오는 fork PR에서 확인. 그 전에는 `BLOCKED` |
| 정책 대상 | API 조회 결과가 `label-policy.yml` 하나 |

```bash
./harness check
./harness pr-ready
./gradlew javaConventionCheck test
git diff --check
```

## Completion criteria

- 저장소 브랜치 PR과 fork PR에서 `classify-pull-request`가 각각 성공하고 `type: *` 라벨이 하나 붙는다.
- Draft를 Ready로 바꾸면 `status: needs-review`가 붙고, 되돌리면 제거된다.
- 이벤트 정책이 `pull_request_target`을 허용하는 워크플로는 `label-policy.yml`뿐이다.
- `./harness check`가 통과한다.

## Approval status

- Issue 수정, 브랜치와 `TASK.md` 준비: 승인됨. 2027-01-02 사용자 발언 `"이슈 수정하고 #489 작업 시작해줘"`
- 결정 1(GitHub 설정 변경), 결정 2, 문서 수정: 승인됨(2027-01-02T20:48:00+09:00, 사용자 발언 `"전부 승인, 설정 적용하고 문서도 고쳐줘"`)
- 커밋 2개, push, Draft PR 생성과 Ready 전환 확인: 승인됨(2027-01-02T20:52:53+09:00, 사용자 발언 `"승인"`)

## Rollback

정책을 삭제하면 기본 차단 상태로 돌아간다. PR 라벨 자동화만 다시 멈춘다.
