# Test Plan: TEST-PLAN-GH-486-PRE-PUSH-SCOPE

> Created at: `2027-01-02T19:01:48+09:00`
> GitHub Issue: `#486`
> Status: Approved

## 1. Objective

push 전 대기 시간을 줄이되 base 동기화·컨벤션·단위 검사 실패는 로컬에서, 통합·배포 검사 실패는 머지 전에 막는지 확인한다.

## 2. Scope

### Included

- pre-push와 PR 준비 명령, Git 환경 격리, 실패 전파, 전체 검사 보존, 시간 비교와 CI 차단 증거.

### Excluded

- 다른 훅, Gradle·하네스 전체 검사 구성, CI job과 Ruleset 변경, 신규 JUnit 클래스, 실제 배포.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #486, `TASK.md` | `./harness pr-ready` 성공 뒤 `./gradlew javaConventionCheck test`. PR 준비도 동일하며 전체 실행은 선택 |
| `scripts/harness.py`, `harness.config.json` | 두 모드 모두 base 동기화·하네스·diff 검사 유지. `--project-tests`만 `commands.full`로 `./gradlew check` 실행 |
| #485, `harness-policy.yml` | `test`는 `check -x deploymentTest --profile`, `deployment-test`는 `deploymentTest --profile` 담당 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 명령·환경·종료 코드 누락 | 다른 저장소 검사 또는 실패한 push 허용 | 중간 | P0 | 호출 기록과 실제 실패 로그 |
| 로컬 검사 누락·CI 미강제 | 회귀가 main에 유입 | 높음 | P0 | task별 XML과 실패 PR 차단 사유 |
| 캐시·문서 혼선 | 시간 왜곡·전체 검사 중복 | 중간 | P1 | 회차별 원본 시간과 안내 대조 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-UNIT-001 | 위치 변수가 sentinel을 가리키는 linked worktree | `pre_push()` 성공 | 아래 두 호출만 순서대로 기록, 양쪽 환경 단언 통과 | P0 | 구현 담당 |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-UNIT-002 | 가짜 명령별 종료 코드 지정 | 첫 명령 23 / 첫 명령 0·둘째 37로 각각 실행 | 각각 기록 1건·`SystemExit(23)` / 2건·`SystemExit(37)`. 둘 다 성공 문구 없음 | P0 | 구현 담당 |

`scripts/test-run-hook.py`의 기존 1건 단언을 확장한다. 현재 없는 실행 가능 `gradlew`와 Windows용 `gradlew.bat`을
임시 루트에 두고 공통 PROBE로 인자와 종료 코드를 전달한다. `ProbeRecord`에 인자를 추가하고 공통 `PROBE_EXIT`는 명령별로 나눈다.
기대 순서는 `[sys.executable, scripts/harness.py, pr-ready]` → `[./gradlew, javaConventionCheck, test]`다.
Windows에서는 `run()`이 첫 토큰만 `ROOT/gradlew.bat`으로 바꾸는지 실제 subprocess 인자로 확인한다.

각 기록에 `assert_probe`를 적용해 cwd·toplevel·HEAD, 빈 stage, command·parameter·global·system Git 설정과
나머지 환경 보존을 확인한다. `GIT_DIR`, `GIT_WORK_TREE`, `GIT_COMMON_DIR`, `GIT_INDEX_FILE`은 모두 없어야 한다.
부모 환경·sentinel 불변과 다른 훅의 대체 index 검사도 유지한다.

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-INT-001 | 실제 훅 | base 동기화 후 정상 사본 | `./gradlew javaConventionCheck test --dry-run`과 `npm run hooks:pre-push` 비교 | 둘 다 `:javaConventionCheck`, `:test` 포함, `:integrationTest`, `:deploymentTest` 없음. 훅 성공 | 로그 분리 |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-INT-002 | 실제 실패 | 정상 통과한 일회용 사본 두 개 | 한쪽은 컴파일 가능한 Java 들여쓰기 위반, 다른 쪽은 일반 단위 테스트의 기대값 하나만 틀리게 하고 각각 훅 실행 | `pr-ready` 통과 뒤 각각 `:spotlessJavaCheck`, `:test`에서 해당 원인으로 실패, 훅 비영 종료 | 사본만 폐기 |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-INT-003 | 전체 검사 | 정상 사본 | `./harness pr-ready --project-tests` 실행 | `./gradlew check` 호출 및 컨벤션·단위·통합·배포 모두 성공 | 회차별 결과 분리 |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-INT-004 | 시간 | 동일 SHA | 8절 전후 비교 | 예열 뒤 양쪽 1회씩 재고 차이를 PR에 기록 | 임시 기록 분리 |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-INT-005 | 문서 | 승인 범위 확정 | 9절 대조 | 필수·선택 구분과 미실행 안내 일치 | 없음 |
| TEST-PLAN-GH-486-PRE-PUSH-SCOPE-INT-006 | 머지 차단 | main 대상 PR | 7절 확인 | 두 job 각각 실패 시 차단 증거 확보 | 읽기 전용 |

INT-004·005는 P1, 나머지는 P0다. `build.gradle`의 `test`는 `javaSourceConventionTests`와
`javaArchitectureConventionTests`를 제외한다. INT-001에서 `javaConventionCheck`가 의존하는
`javaConventionSourceTest`·`javaConventionArchitectureTest`의 새 XML에 해당 클래스가 있고 `test` XML에는 없는지 본다.
dry-run만으로 실행 성공을 판정하지 않는다.

## 7. Cross-cutting scenarios

### Database and transactions

- DB·트랜잭션 변경 없음. 전체 실행은 기존 격리된 테스트 환경만 쓴다.

### Concurrency and idempotency

- 임시 저장소와 기록은 사례마다 새로 만들고 시간 측정 중에는 다른 빌드를 돌리지 않는다.

### External APIs

- `main-ruleset`은 현재 비활성이며 필수 목록은 `sync-labels`, `policy`, `test`뿐이다. INT-006은 현재 **BLOCKED**다.
  결정 2 승인 후 머지 전에 관리자가 main에 적용된 활성 규칙과 `test`·`deployment-test` 필수 여부를 확인한다.
  독립 검증자는 적용 후 각 job이 실패한 main 대상 PR에서 우회 권한 없는 사용자의 머지 차단 사유가 해당 필수 검사인지 대조한다.
  PR 번호·head SHA·검사명·차단 사유와 #486 최종 head의 두 검사 성공을 기록한다. 실패 사례나 권한이 없으면 BLOCKED로 남긴다.

### Failure recovery and reconciliation

- base가 뒤처진 사본에서는 `pr-ready` 단계에서 멈추고 Gradle을 호출하지 않아야 한다. 원인 해소 후 정상 경로를 다시 확인한다.

## 8. Test data and isolation

실제 위반은 `origin/main`과 유효한 브랜치·계약을 갖춘 일회용 사본에서만 만든다. 환경 원문과 비밀값은 보고하지 않는다.

훅은 `--rerun-tasks`를 전달하지 않는다. 같은 장비·커밋·JDK·Gradle·캐시 조건에서 **훅에 해당하는 명령 묶음**을
단조 시계로 시작부터 종료까지 잰다. npm·훅 기동 시간은 제외하며 실제 훅 실측과 구분한다.

- 변경 전 A: `./harness pr-ready && ./gradlew check --rerun-tasks`
- 변경 후 B: `./harness pr-ready && ./gradlew javaConventionCheck test --rerun-tasks`

A는 기존 `--project-tests`의 전체 검사를 분리해 diff 검사가 Gradle보다 앞선다. 의존성과 Gradle daemon을 예열한 뒤 A, B를 1회씩 이어서 잰다. 통합·배포 테스트 전체가 빠지는 차이라 반복 측정은 하지 않으며, 1회 측정임을 함께 적는다.
장비 사양·SHA·도구 버전·명령·순서·종료 코드·실행 task·경과 초와 차이(A−B)를 기록한다. 실패도 남기며 성공 표본으로 세지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | 구현 담당 | `scripts/run-hook.py`, `scripts/test-run-hook.py` | UNIT-001~002, INT-001~004 | `python3 scripts/test-run-hook.py`와 6·8절 |
| 2 | 구현 담당 | 아래 승인된 문서와 Skill | INT-005 | 검색 결과 문맥과 양쪽 Skill 비교 |
| 3 | 독립 검증자 | `docs/reports/tests/`의 보고서만 | 전체 | 원본 증거와 10절 대조, 머지 전 INT-006 확인 |

`AGENTS.md` §8·10, `docs/harness/`의 `HUSKY.md`, `DAILY_WORKFLOW.md`, `WORKFLOW_SKILLS.md`, `CHEATSHEET.md`,
`.agents`·`.claude`의 `skills/harness-pr/SKILL.md`에서 `pre-push`, `pr-ready`, `check`, `javaConventionCheck`를 검색한다.
예시와 설명을 3절과 대조하고 두 Skill을 diff해 로컬 미실행 통합 테스트의 PR 본문 기록 지침까지 확인한다.
`check`를 push·PR 생성에 필수로 남긴 문구는 실패다. `./harness check`와 선택 전체 검사는 구분한다. 결정 3에 따라 `README.md`와 `branch-policy.yml` 주석도 대조하고, 결정 4의 문서는 바꾸지 않는다.

## 10. Completion criteria

- [ ] 전체 시나리오 충족. 예상한 실패 외에는 `./harness check`, `npm run hooks:validate`, `npm run hooks:pre-push`, `./harness pr-ready --project-tests`, `git diff --check` 모두 성공
- [ ] `templates/test-report.md`에 실패·미실행·잔여 위험 기록. 시간 비교와 머지 차단 증거 확인 전 완료 처리 금지

## 11. Human approval

- Reviewer: 사용자(오케스트레이터 검토 후)
- Decision: 승인. 시간 측정을 예열 뒤 전후 1회씩으로 줄이는 조건. 사용자 발언 `"전부승인"`
- Approved at: `2027-01-02T19:08:08+09:00`

`TASK.md` 결정 2~4와 `AGENTS.md`, `.claude/skills/harness-pr/SKILL.md` 수정도 같은 발언으로 승인됐다.
커밋·push·PR 생성과 `templates/task-contract.md` 수정은 이후 별도로 승인됐다(`TASK.md` 참고).
