# Test Report: TEST-PLAN-GH-486-PRE-PUSH-SCOPE

> Created at: `2027-01-02T19:28:02+09:00`
> GitHub Issue: `#486`
> Branch: `chore/gh-486-pre-push-scope`
> Commit: `75487fe112b83426d7c3ce460763630d981654b6` (미커밋 변경 포함)

## 1. Executive summary

- Result: `PARTIAL` — 로컬 시나리오는 통과했다. `INT-006`은 `BLOCKED`다.
- Tested scope: 훅의 명령 순서·환경 격리·종료 코드 전파, 실제 훅의 검사 범위와 실패 차단, base 동기화 검사, 선택 전체 검증, 동일 환경에서 전후 시간 비교, 문서 대조.
- Unverified scope: 두 CI job이 실패했을 때의 실제 머지 차단, Windows에서의 `gradlew.bat` 실행, 최종 PR head의 CI 결과.
- Release recommendation: `main-ruleset`을 활성화하고 `test`·`deployment-test`를 필수 검사로 적용한 뒤, 우회 권한 없는 사용자의 머지 차단과 최종 PR head의 두 job 성공을 확인하기 전에는 머지하지 않는다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Host | macOS 27.3 arm64, Apple M5 10코어, RAM 24 GiB |
| Java / Gradle | Eclipse Temurin 21.0.13.1 / Gradle Wrapper 8.14.3 |
| Spring Boot | 3.5.16 |
| Database | Docker Desktop의 격리된 Testcontainers PostGIS, `linux/amd64` |
| Test runner | JUnit 5, Python `unittest` |
| Local tools | Node 26.15.1, npm 11.21.3, Python 3.15.3. 전체 검사·시간 측정에는 격리된 Python 3.13.18·PyYAML 6.0.3 사용 |
| Deployment test tools | Docker Engine 29.7.2, Compose 5.4.0, Terraform 1.17.3 |
| Integration fixture | 최신 `origin/main` `3654894e5ebd1fe2c79a95270d6d7591f71b344b`의 사본에 #486 작업 계약과 변경을 복사했다. 작업 브랜치의 HEAD는 변경하지 않았다. |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `python3 scripts/test-run-hook.py` — 구현 전 | 예상 실패, exit 1 | 3개 중 2개 실패 | 1.144초 | 기존 단일 호출과 둘째 명령의 종료 코드 미전파 검출 |
| `python3 scripts/test-run-hook.py` — 구현 후 | PASS, exit 0 | 3개 통과 | 1.592초 | `UNIT-001`·`002`, 기존 다른 훅의 대체 index 회귀 테스트 |
| `./harness check`; `npm run hooks:validate`; `git diff --check` | 모두 PASS, exit 0 | — | 미측정 | 하네스·훅 구조·diff 검사 |
| `./gradlew javaConventionCheck test --dry-run` | PASS, exit 0 | 실행 없음 | Gradle 0.636초 | 태스크 그래프에 통합·배포 없음 |
| `npm run hooks:pre-push` — 정상 사본 | PASS, exit 0 | 컨벤션 26, 단위 2,286 | Gradle 51초 | 새 JUnit XML, 통합·배포 태스크 없음 |
| `npm run hooks:pre-push` — 포맷 위반 사본 | 예상 차단, exit 1 | — | 8.759초 | `pr-ready` 성공 뒤 `:spotlessJavaCheck FAILED` |
| `npm run hooks:pre-push` — 단위 실패 사본 | 예상 차단, exit 1 | 2,286개 중 1개 실패 | 50.870초 | `pr-ready` 성공 뒤 `RateLimitPolicyTest` 실패, `:test FAILED` |
| `npm run hooks:pre-push` — 뒤처진 사본 | 예상 차단, exit 2 | 실행 없음 | 미측정 | `branch is behind origin/main` 경고, Gradle 미호출 |
| A: `./harness pr-ready && ./gradlew check --rerun-tasks` | PASS, exit 0 | 컨벤션 26, 단위 2,286, 통합 1,267, 배포 61 | 470.029초 | `:check`, 전체 JUnit XML, 실행 태스크 15개 |
| B: `./harness pr-ready && ./gradlew javaConventionCheck test --rerun-tasks` | PASS, exit 0 | 컨벤션 26, 단위 2,286 | 77.497초 | 통합·배포 제외, 실행 태스크 11개 |
| `./harness pr-ready --project-tests` | PASS, exit 0 | 전체 이전 결과 재사용 | 5.440초 | 실제 진입점에서 `:check` 및 네 검사 범위가 `UP-TO-DATE`로 성공 |
| `./harness test-run --id TEST-PLAN-GH-486-PRE-PUSH-SCOPE` | PASS, exit 0 | 단위·통합 이전 결과 재사용 | 2.386초 | `:test`, `:integrationTest`가 `UP-TO-DATE`, 사본에서 보고서 생성 확인 |

A와 B는 같은 장비·SHA·JDK·Gradle·캐시에서 정상 훅 실행과
`./gradlew integrationTestClasses dependencies --configuration integrationTestRuntimeClasspath`
예열(4.189초) 뒤, 다른 빌드와 겹치지 않게 A → B 순으로 1회씩 실행했다. 두 명령의
전체 경과를 단조 시계로 측정했다. npm·훅 기동 시간은 포함하지 않았다.
차이는 **392.532초(83.5%)**다. 반복 측정 평균이나 실제 push 소요 시간은 아니다.

A에서 실제 실행한 검사 태스크는 `checkstyleMain`, `spotlessJavaCheck`,
`javaConventionSourceTest`, `javaConventionArchitectureTest`, `test`, `integrationTest`,
`deploymentTest`다. B에서는 앞의 컨벤션·단위 태스크만 실행했다. `checkstyleTest`와
`checkstyleIntegrationTest`는 기존 Gradle 설정상 A에서도 비활성으로 표시됐다.

## 4. Scenario results

아래 ID는 `TEST-PLAN-GH-486-PRE-PUSH-SCOPE-` 접두사의 뒷부분이다.

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| `UNIT-001` | PASS | `RunHookTest.test_gh486_unit_001_pre_push_runs_both_commands_in_linked_worktree` | 두 명령의 순서·인자와 양쪽의 cwd·HEAD·빈 stage·Git 설정 보존을 확인했다. 네 Git 위치 변수는 자식에 전달되지 않았고 부모 환경과 sentinel 저장소는 그대로였다. |
| `UNIT-002` | PASS | `RunHookTest.test_gh486_unit_002_pre_push_stops_and_propagates_each_child_failure` | 첫 명령 실패는 호출 1건·exit 23, 둘째 실패는 호출 2건·exit 37이다. 둘 다 훅 성공 메시지가 없었다. |
| `INT-001` | PASS | Gradle dry-run / npm 훅 / JUnit XML | 두 경로에 `:javaConventionCheck`와 `:test`가 있고 통합·배포가 없었다. 소스 컨벤션 XML에 3개, 아키텍처 컨벤션 XML에 23개가 있으며 해당 5개 클래스가 일반 `test` XML에는 없었다. |
| `INT-002` | PASS | `RateLimitPolicy.java`, `RateLimitPolicyTest.keepsValidValues` | 두 사본이 정상 훅을 각각 통과한 뒤 한 줄씩 변경했다. 포맷 위반은 Spotless, 기대값 변경은 일반 단위 테스트에서 각각 차단됐다. |
| `INT-003` | PASS | `./harness pr-ready --project-tests` | `./gradlew check`에 해당하는 전체 그래프가 성공했다. 재실행 없이 기존 결과를 사용했으며, 전체 테스트의 실제 실행 증거는 A에 있다. |
| `INT-004` | PASS | 단조 시계 A/B | A 470.029초, B 77.497초. 같은 SHA에서 392.532초 감소했다. PR은 만들지 않았다. |
| `INT-005` | PASS | 문서 검색 및 양쪽 PR Skill diff | 지정 문서에 로컬 필수와 선택 전체 검증을 구분했다. 양쪽 Skill은 로컬 미실행 통합·배포 검증을 PR 본문에 기록하도록 안내한다. CI YAML은 주석만 바뀌었다. |
| `INT-006` | BLOCKED | GitHub Ruleset 읽기 확인 | `main-ruleset`이 비활성이다. 비활성 규칙의 목록에는 `sync-labels`, `policy`, `test`만 있으며 `deployment-test`가 없다. PR의 실패별 실차단은 확인하지 않았다. |
| Base 동기화 | PASS | 이전 SHA 사본 → 동기화된 정상 사본 | 뒤처진 사본은 `pr-ready`에서 exit 2로 중단되고 Gradle을 호출하지 않았다. 최신 base의 같은 변경은 `INT-001`에서 정상 통과했다. |

## 5. Failures and diagnostics

- 구현 전 `UNIT-001`은 `pr-ready --project-tests` 한 번만 기록해 실패했고,
  `UNIT-002`의 둘째 명령 실패 분기는 `SystemExit(37)`이 발생하지 않아 실패했다.
- 구현 직후 테스트 픽스처의 셸이 cwd와 일치하지 않는 `PWD`를 바꿔 환경 단언이
  실패했다. 픽스처의 `PWD`를 linked worktree에 맞춘 뒤 통과했다.
- `INT-002`의 포맷 위반·기대값 오류와 base 뒤처짐은 격리 사본에서 의도한 비영
  종료다. 작업 워크트리에 위반 파일은 만들지 않았다.
- 최종 로컬 검사에 예상 밖 실패는 없다. `INT-006`은 로컬 실패가 아니라 비활성
  Ruleset으로 차단된 검증이다.

## 6. Potential issues

### Application code

- 제품 코드 변경 없이 pre-push의 검사 범위만 축소했다. 통합·배포 회귀를 기본 로컬
  훅에서는 발견하지 못하며, 필요한 경우 선택 전체 검증을 실행한다.

### Infrastructure and resource limits

- 배포 테스트 61개를 격리 환경에서 실행했다. 실제 배포·인프라 변경은 하지 않았다.
- 시간은 한 장비에서 1회씩 측정했다. Docker, 캐시, 장비 성능에 따라 절대 시간은 달라질 수 있다.

### Database and migrations

- DB·마이그레이션 변경은 없으며 통합 테스트는 격리된 PostGIS에서 실행했다.

### Concurrency and idempotency

- 두 실패 사본의 빌드와 로그를 분리했다. A/B에는 다른 검증 빌드가 겹치지 않았다.

### Transactions and event ordering

- 애플리케이션 트랜잭션·이벤트 순서 변경은 없다. 훅은 `pr-ready` 성공 뒤에만 Gradle을 실행한다.

### External APIs

- GitHub 설정은 읽기만 했다. Ruleset이 활성화되기 전에는 CI job 실행이 머지 차단을 보장하지 않는다.

### Failure recovery and reconciliation

- base가 뒤처졌으면 작업 브랜치의 기존 변경을 보존한 채 `./harness sync`로 최신화한 뒤 훅을 재실행한다.
- 변경을 롤백하려면 pre-push의 전체 검사 호출과 관련 안내를 함께 복원한다.

## 7. Regression and residual risk

- 관리자: `main-ruleset`을 활성화하고 `deployment-test`를 `test`와 함께 필수 검사로 지정한다.
  독립 검증자는 각각 실패한 main 대상 PR의 차단 사유와 최종 #486 head에서의 두 검사 성공을 확인한다.
- Windows용 배치 호출 단언은 작성했지만 실행 환경은 macOS뿐이었다.
- PR 본문에 전후 측정값과 검증 범위를 옮기는 작업은 이후 PR 단계에서 한다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-486-TEST-PLAN-GH-486-PRE-PUSH-SCOPE.md`
- CI run: 없음. Ruleset 조회는 읽기 전용이었다.
- Related ADR: 없음.
- PR: 미생성.

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [x] 머지 차단 후속 조치가 #486의 완료 조건에 연결됨
- [ ] 실행 결과와 PR 설명이 일치함 — PR 미생성
