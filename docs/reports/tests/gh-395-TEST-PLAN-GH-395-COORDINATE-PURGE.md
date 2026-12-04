# Test Report: TEST-PLAN-GH-395-COORDINATE-PURGE

> Created at: `2026-12-04T05:15:00+09:00`
> GitHub Issue: `#395`
> Branch: `feat/gh-395-coordinate-purge-sweep`
> Commit: `295499c3` (검증한 코드·테스트. 이 보고서 커밋 직전)
> `./harness test-run`이 통합 단계 1건 실패로 종료돼 보고서 scaffold를 만들지 않았다. 같은 `templates/test-report.md` 구조로 직접 작성했다.

## 1. Executive summary

- Result: `PASS` — 승인된 시나리오 21개와 PERF-001, 최종 `./harness pr-ready --project-tests`에서 단위 1,905개·통합 1,044개가
  실패·오류·건너뜀 없이 통과했다. 앞선 전체 실행의 무관한 시간 초과 1건(§5 F8)은 기기 부하 때문이었고 부하가 내려간 뒤 통과했다.
- status: `PASS`
- Tested scope: 만료 presence 행 삭제와 만료 글 원점 암호문 NULL 처리, batch 반복·상한·실패 격리, `SKIP LOCKED` 동시 실행,
  위치 갱신과의 잠금 경합, 원점 파기 후 멱등 재생·수신함/답변 거리·매칭 worker 불변, 위치 수집 환경 기동 가드,
  V38 인덱스 migration, dev 6 worker 등록, 설정 파일 값.
- Unverified scope: 운영 DB 크기·부하에서의 실행 시간, 실제 다중 인스턴스 배포, 운영 환경 설정 반영(범위 밖).
- Release recommendation: 병합 가능. 운영 수집 개시 전에는 운영 설정에서 전역 scheduling과 파기 sweep이 켜져 있어야 하며,
  켜져 있지 않으면 기동 가드가 애플리케이션 기동을 막는다.
- issue_number: `395`
- task_id: `TASK.md / TEST-PLAN-GH-395-COORDINATE-PURGE`
- design_id: 해당 없음. 승인 계획의 D1~D3을 적용했다.
- assumptions: 최대 잔존 시간은 대상별 만료 backlog가 실행당 처리량(10,000건) 이하라는 가정에서 계산했다.
- required_human_decisions: 신고서 4.4 문구를 §7의 최대 잔존 시간에 맞출지 결정. #377과의 V38 번호 순서.
- executed_checks / passed_checks: §3. failed_checks: 최종 결과 없음(중간 실패와 처리는 §5). blocked_checks: 없음.
- risks: §6, §7.

## 2. Environment

런타임과 도구 버전만 기록한다. `.env` 값, 토큰, 서버 주소, 계정/IAM 식별자는
기록하지 않는다.

| Item | Version / safe description |
| --- | --- |
| Java | Gradle toolchain Java 21 |
| Spring Boot | 3.5.16 |
| Database | 로컬 Docker Testcontainers PostGIS 16-3.5-alpine. PERF-001은 performanceTest 기본 arm64 이미지, DB 컨테이너 1 CPU·4GiB·swap 없음 |
| Test runner | JUnit 5 / Gradle |
| Host | Apple M2, 8 core, 16GiB. Docker Desktop VM 8 CPU |

`gh`와 `harness`는 SSL_CERT_FILE·SSL_CERT_DIR을 해제한 환경으로 실행했다.

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test --tests '*CoordinatePurge*'` (E1·E2 최초) | PASS | 16 | 수 초 | 단위 시나리오 UNIT-001~009 |
| `./gradlew integrationTest --tests '*CoordinatePurge*' …` (1차) | FAIL | 24, 실패 4 | 11분 | §5 F1~F3 |
| 같은 명령, 수정 후 재실행 | PASS | 19 | 3분 44초 | Sweep·Concurrency·Behavior·CoordinateMigration·DevProfileBoot |
| `./gradlew performanceTest --tests '*CoordinatePurgePerformance*' -Pqello.performance.db-cpuset=0 -Pqello.performance.db-memory-bytes=4294967296` | PASS | 1 | 2분 33초 | §4 PERF-001 |
| `./harness test-run --id TEST-PLAN-GH-395-COORDINATE-PURGE` (1차) | FAIL | 단위 1,905, 실패 7 | 4분 21초 | §5 F4 |
| `./gradlew test --tests '*WorkerSchedulingConfigurationTest' --tests '*CoordinatePurge*'` | PASS | — | 15초 | F4 수정 확인 |
| `./harness test-run --id TEST-PLAN-GH-395-COORDINATE-PURGE` (2차) | FAIL | 단위 1,905, 실패 1 | 6분 35초 | §5 F5. 단독 재실행 3회 통과 |
| `./harness test-run --id TEST-PLAN-GH-395-COORDINATE-PURGE` (3차) | FAIL | 단위 통과, 통합 실패 2 후 중단 | 7분 19초 + 통합 | §5 F6·F7 |
| `./gradlew integrationTest --tests '*FlywayMigrationIntegrationTest'` | PASS | — | 1분 28초 | F7 수정 확인 |
| `./harness test-run --id TEST-PLAN-GH-395-COORDINATE-PURGE` (4차) | FAIL | 단위 통과(변경 없음), 통합 실패 1 후 중단 | 약 22분 | §5 F6·F8 |
| `GRADLE_USER_HOME=<분리 경로> ./harness test-run --id TEST-PLAN-GH-395-COORDINATE-PURGE` (최종) | 통합 1건 환경 실패 | 단위 1,905 전부 통과(3차 실행 결과, 입력 동일해 재사용). 통합 1,044, 실패 1 | 통합 21분 47초 | §5 F8. 좌표 파기 관련 통합 테스트 전부 통과 |
| `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'` | FAIL | 13, 실패 1 | 5분 39초 | §5 F8. 기기 load average 32~77 |
| `./harness pr-ready --project-tests` (1차, 6개 커밋 후) | FAIL | 통합 1,044, 실패 1 | 20분 | §5 F8. harness check·hooks·diff check는 통과 |
| 같은 단일 테스트, `origin/main` 별도 작업 폴더 | PASS | 13 | 4분 44초 | load average 5~11. F8 비교 기준 |
| 같은 단일 테스트, 이 브랜치 | PASS | 13 | 3분 31초 | load average 5~11. INT002 102초 |
| `./harness pr-ready --project-tests` (최종) | PASS | 단위 1,905(입력 동일해 재사용), 통합 1,044. 실패·오류·건너뜀 0 | 9분 36초 | `Local PR readiness checks passed.` |
| `./harness check`, `npm run hooks:validate`, `git diff --check origin/main...HEAD` | PASS | — | — | 커밋 후 실행 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `CoordinatePurgeSweepWorkerTest` | 덜 찬 batch에서 멈춤 |
| UNIT-002 | PASS | `CoordinatePurgeSweepWorkerTest` | 상한 도달 시 `capped`와 WARN 한 줄 |
| UNIT-003 | PASS | `CoordinatePurgeSweepWorkerTest` | 편차 D-1 |
| UNIT-004 | PASS | `CoordinatePurgeSweepWorkerTest` | 로그에 좌표·예외 메시지·stack trace 없음 |
| UNIT-005 | PASS | `CoordinatePurgeSweepWorkerTest` | |
| UNIT-006 | PASS | `CoordinatePurgeSweepScheduledAdapterTest` | 편차 D-2 |
| UNIT-007 | PASS | `CoordinatePurgeRequirementTest` | |
| UNIT-008 | PASS | `CoordinatePurgeSweepScheduledAdapterTest`, `WorkerSchedulingConfigurationTest` | 편차 D-3 |
| UNIT-009 | PASS | `CoordinatePurgeConfigurationFilesTest` | |
| INT-001 | PASS | `CoordinatePurgeSweepIntegrationTest` | 수신을 끈 만료 행도 삭제 |
| INT-002 | PASS | `CoordinatePurgeSweepIntegrationTest` | 메타데이터·만료 전 원점 보존 |
| INT-003 | PASS | `CoordinatePurgeSweepIntegrationTest` | §5 F1 수정 후 |
| INT-004 | PASS | `CoordinatePurgeSweepIntegrationTest` | |
| INT-005 | PASS | `CoordinatePurgeBehaviorIntegrationTest` | fingerprint 저장·NULL 두 경로 |
| INT-006 | PASS | `CoordinatePurgeBehaviorIntegrationTest` | 수신함 상세·답변 목록 거리 동일 |
| INT-007 | PASS | `CoordinatePurgeBehaviorIntegrationTest` | 편차 D-4 |
| INT-008 | PASS | `CoordinatePurgeConcurrencyIntegrationTest` | §5 F2 수정 후 |
| INT-009 | PASS | `CoordinatePurgeMigrationIntegrationTest` | V1~V37 checksum 불변 |
| INT-010 | PASS | `CoordinatePurgeBootIntegrationTest` | 프로필 없는 실제 기동 |
| INT-011 | PASS | `DevProfileBootIntegrationTest` | task 6개, 파기 주기 1분 |
| PERF-001 | 측정 완료 | `CoordinatePurgePerformanceIntegrationTest` | 아래 표. 판정 기준 아님 |

PERF-001: 대상별 만료 10,000건 + 만료 전 10,000건, `BatchCommand(500, 20, at)` 1회, 5번 재시드 반복.

| 회차 | 실행 시간(ms) | presence batch / capped | 원점 batch / capped |
| --- | --- | --- | --- |
| 1 | 427 | 20 / true | 20 / true |
| 2 | 1,102 | 20 / true | 20 / true |
| 3 | 1,247 | 20 / true | 20 / true |
| 4 | 2,310 | 20 / true | 20 / true |
| 5 | 1,163 | 20 / true | 20 / true |

중앙값 1,163ms, 최대 2,310ms. 매 회차 두 대상 모두 10,000건을 지웠고 만료 전 10,000건은 남았다. backlog가 처리량과 같아
`capped=true`가 남는다.

### 승인 계획과 다른 점

- D-1(UNIT-003): 계획은 "첫 실패 예외를 로그에 붙인다"였다. 예외 메시지에 좌표가 섞일 수 있어 결과에 예외 유형 이름만 남기고
  로그에는 예외 객체를 넣지 않았다. UNIT-004가 이를 확인한다.
- D-2(UNIT-006): 지표 이름을 `coordinate_purge_sweep`의 scanned 대신 대상별 `coordinate_purge_presence`·`coordinate_purge_origin`의
  `PURGED`·`CAPPED`·`FAILED`로 기록한다. 파기는 조회 후 처리가 아니라 한 문장이라 scanned 값이 없다.
- D-3(UNIT-008): 설정을 `WorkerSchedulingProperties`의 필드가 아니라 같은 prefix 아래 별도 `CoordinatePurgeSweepProperties`로 뒀다.
  기존 record를 직접 생성하는 테스트 3개를 바꾸지 않기 위해서다. TASK.md에 기록했다.
- D-4(INT-007): 계획은 "not eligible 영구 실패"를 기대했지만 실제 worker는 그보다 먼저 `expireIfDeadlinePassed`로 글을 EXPIRED로
  바꾸고 이벤트를 PROCESSED로 끝낸다. 원점을 읽지 않는다는 핵심 기대는 같다.
- 기존 테스트 수정: 계획 §9 범위 안에서 `FlywayMigrationContractTest`, `NotificationPreferenceMigrationIntegrationTest`,
  `CoordinateMigrationIntegrationTest`, `DevProfileBootIntegrationTest`, `WorkerSchedulingConfigurationTest`를 고쳤다.
  `CoordinateMigrationIntegrationTest`는 INT-001 외에 INT-002·INT-003도 target을 37로 고정했다(§5 F3).
- 계획 밖 기존 테스트 1개: `FlywayMigrationIntegrationTest`도 최신 버전(37)과 인덱스 목록을 고정하고 있어 V38로 갱신했다(§5 F7).
  D2와 같은 종류의 고정값 갱신이며 검증을 삭제하거나 건너뛰지 않았다. 계획 §9 목록에는 없어 사람 확인 대상이다.

## 5. Failures and diagnostics

- F0(환경): 첫 통합 실행에서 Docker daemon이 꺼져 있어 Testcontainers 초기화가 실패했다. Docker Desktop을 켠 뒤 재실행했다. 구현 문제 아님.
- F1(구현, 수정함): Sweep INT-003이 274초 걸리고 상한 2 batch 실행에서 원점 1,201건을 처리했다(기대 1,000).
  `UPDATE … WHERE post_id IN (SELECT … LIMIT … FOR UPDATE SKIP LOCKED)`를 planner가 바깥 행마다 다시 실행해 LIMIT을 넘었다.
  두 SQL을 `WITH candidate AS MATERIALIZED (…)` 후 `USING`/`FROM` 조인으로 바꿨다. 재실행에서 같은 테스트가 1초 안에 통과했다.
- F2(테스트, 수정함): Concurrency INT-008b의 잠금 대기 확인이 10초 뒤 실패했다. 확인 조회가 파기 트랜잭션 연결에서 돌아
  `pg_stat_activity`가 트랜잭션 첫 조회 시점 값으로 고정됐다. 조회마다 `pg_stat_clear_snapshot()`을 호출하도록 고쳤다.
- F3(테스트, 수정함): `CoordinateMigrationIntegrationTest` INT-002·INT-003이 최신까지 migrate해 V38도 실행돼 V37 단독 기대(checksum 비교,
  실행 수 1)와 어긋났다. target을 37로 고정했다.
- F4(테스트, 수정함): 전체 단위 실행에서 `WorkerSchedulingConfigurationTest` 7건이 실패했다. 새 adapter 테스트의 nested `@Configuration`이
  scheduling adapter 패키지 component scan에 섞여 `clock` bean이 겹쳤다. `@Configuration`을 빼고 `withUserConfiguration`으로만 등록했다.
  남은 GH-366 UNIT-006은 dev가 파기 sweep을 켜서 worker bean이 필요해졌다. 계획 E2 범위대로 worker mock과 호출 검증을 추가했다.

- F5(테스트 환경, 이 변경과 무관): 2차 전체 단위 실행에서 `FcmHttpV1PushProviderTest` UNIT-004/UNIT-013 1건이 실패했다.
  로컬 가짜 서버 응답이 1초 읽기 제한을 넘어 `RetryableFailure`가 나왔다(테스트 소요 2.2초). 알림 코드는 바꾸지 않았고 단독 재실행 3회 모두 통과했다.
  부하에 따라 흔들리는 테스트로 판단하며 후속 확인 대상이다.
- F6(테스트 환경): 3차 실행 중 통합 단계에서 Gradle daemon이 외부 stop 명령으로 중단됐다. 같은 기기의 다른 작업이 daemon을 멈춘 것으로 보인다.
  중단 전 결과는 판정에 쓰지 않고 전체를 다시 실행했다.
- F7(테스트, 수정함): 같은 3차 실행에서 `FlywayMigrationIntegrationTest`의 최신 버전 37 고정과 V35 이후 실행 수 기대가 V38과 어긋났다.
  `LATEST_MIGRATION_VERSION`을 38로 올리고 기대 인덱스 목록에 V38 인덱스 2개를 넣었다.

- F8(테스트 환경, 이 변경과 무관): 3·4차와 최종 실행, 단독 실행에서 `PushSecretDeploymentIntegrationTest` INT002가
  Python sandbox 프로세스 180초 제한을 넘었다. 이 테스트는 `infra/modules/app-server/user_data.sh.tftpl`과
  `.github/workflows/deploy-test-server.yml`만 읽으며 이 브랜치는 두 파일을 바꾸지 않았다. 측정 시점 기기 load average가 32~77(8 core)로,
  다른 작업의 빌드가 함께 돌고 있었다. 부하가 5~11로 내려간 뒤 `origin/main`과 이 브랜치에서 각각 단독으로 통과했고(INT002 102초),
  최종 pr-ready 전체 실행에서도 통과했다. 재현 조건은 높은 기기 부하다.

## 6. Potential issues

### Application code

- 파기 sweep이 꺼진 채 위치 수집이 켜지면 기동을 막지만, 실행 중 scheduler 스레드가 멈추면 감지하지 못한다. `capped`·`failed`
  지표와 WARN 로그로 관측해야 한다(운영 경보 연결은 범위 밖).

### Infrastructure and resource limits

- 측정값은 로컬 1 CPU DB 컨테이너 기준이다. 운영 DB 사양에서 실행 시간은 다를 수 있다.

### Database and migrations

- V38은 일반 `CREATE INDEX`라 테이블 쓰기를 잠깐 막는다. 현재 두 테이블은 TTL 데이터라 작지만, 큰 테이블이면 배포 시점을 고려해야 한다.
- #377이 같은 V38 번호를 쓸 예정이다. 나중에 병합하는 쪽이 번호를 올리고 §5의 고정값 테스트를 함께 고친다.

### Concurrency and idempotency

- `SKIP LOCKED`로 다른 인스턴스나 위치 갱신이 잡은 행은 그 실행에서 건너뛰고 다음 실행에서 처리한다(INT-008).
- 잠금 대기 뒤에는 바깥 조건으로 만료를 다시 확인해 새 위치로 갱신된 행을 지우지 않는다(INT-008b).

### Transactions and event ordering

- batch마다 독립 문장(autocommit)이다. 중간 batch가 실패해도 앞선 batch는 되돌리지 않고, 다른 대상은 계속 처리한다.

### External APIs

- 해당 없음.

### Failure recovery and reconciliation

- 애플리케이션이 멈춘 동안 만료된 행은 재기동 후 첫 실행부터 순서대로 지운다. backlog가 크면 10,000건마다 한 주기씩 늘어난다.

## 7. Regression and residual risk

최대 잔존 시간(신고서 4.4 문구 근거):

| 대상 | 기준 | 계산 | 최대 잔존 시간 |
| --- | --- | --- | --- |
| 위치 갱신 좌표 | 서버 수신 | 만료(관측 + 24h, 관측은 수신보다 최대 30초 미래) + 휴식 1분 + 실행 2회(최대 2.3초 × 2) ≈ 24h 30s + 65s | 24시간 2분 |
| 글 발송 원점 | 질문글 제출 | 만료(제출 + 12h) + 1분 + 실행 2회 ≈ 12h + 65s | 12시간 2분 |

- 대상별 만료 backlog가 10,000건을 넘으면 10,000건마다 약 1분씩 늘어난다.
- 동의 철회·탈퇴 즉시 삭제는 기존 경로 그대로다(이 작업에서 바꾸지 않음).
- 범위 밖으로 남는 위험: `post_recipient` 거리·방위 파생값(ADR-0009 D9), 운영자 접근 기록, 백업·WAL에 남은 과거 좌표.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-395-TEST-PLAN-GH-395-COORDINATE-PURGE.md`
- CI run: PR 생성 후 GitHub Actions
- Related ADR: ADR-0009(좌표 암호화), `docs/location-collection-gate.md` §6
- PR: 생성 후 기록

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨
- [ ] 실행 결과와 PR 설명이 일치함
