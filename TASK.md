# GitHub Issue #486 Task Contract

> Generated at: `2027-01-02T18:58:49+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `pre-push 검증을 컨벤션과 단위 테스트로 축소`
- GitHub Issue: `#486`
- Branch: `chore/gh-486-pre-push-scope`
- Base branch: `main`

## Objective

push할 때 로컬에서 반드시 돌리는 검증을 컨벤션 검사와 단위 테스트로 줄인다. 통합·배포 테스트의 필수 실행은 GitHub Actions가 맡는다.

## Policy decisions

| # | 결정 | 상태 |
| --- | --- | --- |
| 1 | pre-push는 `./harness pr-ready` 뒤에 `./gradlew javaConventionCheck test`를 실행한다. `pr-ready --project-tests`의 동작은 바꾸지 않는다. | Issue #486의 범위 |
| 2 | `main-ruleset`을 켜고 `deployment-test`를 필수 검사에 추가한 뒤에 이 작업을 머지한다. 설정은 저장소 관리자가 한다. | 확정. 2027-01-02T19:08:08+09:00 사용자 발언 `"전부승인"` |
| 3 | `README.md`의 pre-push 설명과 `.github/workflows/branch-policy.yml`의 주석도 고친다. Issue 범위에는 없지만 변경 뒤 틀린 설명이 된다. | 확정. 2027-01-02T19:08:08+09:00 사용자 발언 `"전부승인"` |
| 4 | `harness-test-run`·`harness-api-docs` Skill과 `agents/`의 실행 문서는 `pr-ready --project-tests`를 그대로 요구한다. 테스트 증거를 만드는 절차이기 때문이다. | 확정. 2027-01-02T19:08:08+09:00 사용자 발언 `"전부승인"` |

## Scope

- `scripts/run-hook.py`의 `pre_push`: 실행 명령 변경. base 동기화 확인과 `GIT_*` 위치 변수 제거는 두 명령 모두에 유지
- `scripts/test-run-hook.py`: 실행 명령과 순서, 실패 시 push 중단 검사
- `.agents/skills/harness-pr/SKILL.md`, `.claude/skills/harness-pr/SKILL.md`: PR 생성 전 필수 검증을 pre-push와 맞추고 전체 검증은 선택으로 변경. 로컬에서 실행하지 않은 통합 테스트를 PR 본문에 기록
- `AGENTS.md` 8절, 10절
- `docs/harness/`의 `HUSKY.md`, `DAILY_WORKFLOW.md`, `WORKFLOW_SKILLS.md`, `CHEATSHEET.md`
- `README.md`, `.github/workflows/branch-policy.yml`의 주석(결정 3)
- `templates/task-contract.md`: 새 작업 계약의 기본 검증 명령(2027-01-02 추가 승인)
- 테스트 계획과 보고서

## Explicit exclusions

- pre-commit, prepare-commit-msg, commit-msg 훅 변경
- `./harness pr-ready --project-tests`와 Gradle `check`의 구성 변경
- GitHub Actions의 테스트 범위와 job 변경
- Ruleset 설정 변경 작업
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-486-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-486-impl`(승인 뒤 시작) | 독립 검증, PR 승인 |
| Ruleset 설정 | 저장소 관리자 | 사람 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main` `75487fe1`에서 만든 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
npm run hooks:pre-push
git diff --check
```

## Completion criteria

- `npm run hooks:pre-push` 출력에 `javaConventionCheck`와 `test`가 있고 `integrationTest`와 `deploymentTest`는 없다.
- 단위 테스트나 컨벤션 검사가 실패하면 pre-push가 0이 아닌 코드로 끝난다.
- `./harness pr-ready --project-tests`는 계속 `./gradlew check`를 실행한다.
- 변경 전후 pre-push 시간을 같은 장비와 커밋에서 `--rerun-tasks` 조건으로 재고 PR에 기록한다.
- 통합 테스트 job이 실패한 PR은 머지할 수 없다. 현재 `main-ruleset`이 비활성이라 미충족이며 관리자 설정이 필요하다.
- `./harness check`와 `npm run hooks:validate`가 통과한다.

## Approval status

- 브랜치, `TASK.md`, 테스트 계획 준비: 승인됨. 2027-01-02 사용자 발언 `"#486 브랜치랑 TASK.md, 테스트 계획 준비해줘"`
- 결정 2~4: 승인됨(2027-01-02T19:08:08+09:00, 사용자 발언 `"전부승인"`)
- `AGENTS.md`, `.claude/**` 수정: 승인됨(같은 발언). `.claude/**`는 `.claude/skills/harness-pr/SKILL.md`만 해당한다
- 테스트 계획 `TEST-PLAN-GH-486-PRE-PUSH-SCOPE`, 구현, 테스트 작성·실행: 승인됨(같은 발언). 시간 측정은 예열 뒤 전후 1회씩으로 줄인다
- 커밋 4개 분할, rebase, push, PR 생성과 `templates/task-contract.md` 수정: 승인됨(2027-01-02T19:36:33+09:00, 사용자 발언 `"1,2 둘다 승인"`)
