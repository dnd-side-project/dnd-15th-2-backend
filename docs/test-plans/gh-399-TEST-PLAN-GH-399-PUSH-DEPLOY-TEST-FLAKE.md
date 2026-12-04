# Test Plan: TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE

> Created at: `2026-12-04T14:35:22+09:00`
> GitHub Issue: `#399`
> Status: `APPROVED` — 2026-12-04, @tkv00 (D1~D4 추천안 승인). 테스트 코드 작성·실행 승인.

## 1. Objective

`PushSecretDeploymentIntegrationTest`가 실행 환경 속도와 관계없이 같은 계약을 같은 결과로 검증하게 만든다.
지금은 production 결함이 없어도 로컬 macOS에서 실패해 `./harness pr-ready --project-tests`와 pre-push가
막히고, PR이 hook 우회를 기록해야 한다. 이런 우회가 반복되면 이 테스트가 잡아야 할 실제 배포 회귀도
같이 무시될 위험이 있다.

검증 대상 계약(배포 runtime·workflow의 동작)과 assertion은 바꾸지 않는다. 바꾸는 것은 fixture가 시간을
흉내 내는 범위와 같은 기준 상태를 만드는 비용이다.

## 2. Scope

### Included

- workflow fixture(`workflow_runner`)의 가상 `time.monotonic`·`time.sleep`을 workflow 코드에만 적용한다.
  `subprocess`의 내부 대기는 실제 시간을 쓴다.
- INT002(`prepublicationAndRenameFailures`)에서 성공 기준 배포를 한 번 실행하고, 그 결과 파일을
  각 실패 케이스의 새 sandbox로 권한째 복제한다.
- 클래스 헤더에 이 계획의 source scenario를 추가한다. 기존 `Created at`과 #364·#390 source scenario는 유지한다.
- 추가 승인(@tkv00, 2026-12-04): 파일을 staged 하면 메서드 길이 검사(QELLO-JAVA-SIZE-001, 50줄)를 받는다.
  INT002(기존 약 52줄)·INT009(기존 70줄)의 Python 시나리오 앞부분을 `failureCases()`·`rejectedPushInputs()`
  private 문자열 메서드로 옮긴다. 실행되는 시나리오 문자열은 분리 전과 바이트 단위로 같아야 한다.
- rebase 결정(@tkv00, 2026-12-04): #401이 같은 파일을 바꿔 먼저 병합됐다. #401 버전 위에 INT-001·INT-002 변경만 다시 적용하고,
  #401의 helper(`prepublicationFailureCases()`, `pushRejection*()`)를 그대로 쓴다. #401 대비 실행 문자열 차이는 두 변경뿐이어야 한다.
- 저장소 밖 scratch 사본에서 부하 반복 실행과 변이 확인을 수행하고 결과를 보고서에 기록한다.

### Excluded

- `.github/workflows/deploy-test-server.yml`, `infra/modules/app-server/user_data.sh.tftpl` 등 production 변경.
- `run()`의 180초 timeout 변경, 테스트 skip·`@Disabled`·태그 분리, 케이스·assertion 삭제·완화.
- `host_runner`의 `time.sleep` no-op 교체 변경(§4 잔여 위험 참조, 현재 관찰된 실패 없음).
- 새 helper 파일, 다른 테스트 클래스, CI workflow, Python 의존성 설치 방식 변경.
- 실제 AWS·SSM·ECR·서버 접근과 Terraform plan/apply.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| Issue #399 | INT011·INT012 부하 반복 통과, INT002 로컬 60초 안팎, timeout 증가·skip·assertion 삭제 없음, 변이 확인 |
| TASK.md | 소유 파일은 `PushSecretDeploymentIntegrationTest.java`와 계획·보고서뿐 |
| TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY | INT-011·INT-012의 가상 deadline·백오프·재전송 금지 계약 유지 |
| TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY | INT-002의 좌표 응답 실패 행렬과 active·backup byte 보존 계약 유지 |
| 실제 workflow | `time.monotonic()` 기반 deadline, `time.sleep(min(delay, remaining))`, 조회마다 `timeout=min(30, remaining)` |
| CPython `subprocess` | POSIX `Popen._wait(timeout)`은 `time.sleep(0.001→0.05)` 폴링을 쓰고 `_time`은 import 시점의 실제 `monotonic`에 묶인다 |

### 진단 증거 (2026-12-04, origin/main 6cf8297b, 대상 파일은 ce66349d와 동일)

| 항목 | 원본 | scratch 수정안 |
| --- | --- | --- |
| INT011·INT012, CPU 부하(코어 수만큼 `yes`) 동시 실행 | 6회 중 3회 실패, trace에 `["sleep", 0.05]` 수십 개 | 8회 모두 통과, 폴링 sleep 0건 |
| INT002 단독 실행(macOS) | 198초(Gradle 경유 173초), 예산 180초 | 49초 |
| INT002 CI(Linux, #397 실행 측정 기록) | 41초 | 측정 예정 |
| 40개 sandbox(실패 39 + 잠금 1)의 기준 배포 결과 | `.env`·`compose.push.yaml`·`previous.json`이 모두 같고 sandbox 경로 미포함 | — |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 가짜 `time` 모듈이 workflow에 적용되지 않아 실제 sleep(최대 900초)·실제 시계로 동작 | 테스트가 매우 느려지거나 가상 시각 assertion 실패 | 낮음 | P0 | INT011·INT012의 기존 sleep·query 시각 assertion 통과, 실행 시간 수 초 |
| 가상 시계가 subprocess 대기에 여전히 섞임 | 부하에서 플래키 지속 | 중간 | P0 | 부하 아래 반복 실행 전부 통과, trace에 1초 미만 sleep 0건 |
| 기준 상태 복제가 실제 배포 결과와 달라 실패 경로를 다른 초기 상태에서 검증 | 커버리지 저하 | 낮음 | P0 | 복제 직후 각 케이스의 pair·backup이 기준 sandbox와 같다는 assertion, 파일 권한 0600·디렉터리 0700 유지 |
| 기준 배포를 한 번만 하면서 케이스 간 상태 공유 | 앞 케이스 실패가 뒤 케이스를 가림 | 낮음 | P0 | 각 케이스는 여전히 새 sandbox, 기준 sandbox는 실패 케이스에 쓰지 않음 |
| 수정 후에도 runtime·workflow 회귀를 놓침 | 테스트가 녹색이지만 배포 결함 통과 | 낮음 | P0 | 저장소 밖 사본에서 변이 2건 이상이 각각 실패로 잡힘 |
| 전역 `sleep` no-op인 `host_runner`가 앞으로 timeout 있는 subprocess를 쓰면 busy-spin | 느려짐(정확성 영향 없음) | 낮음 | P2 | 현재 runtime에 `timeout=` 인자 없음을 보고서에 기록. 이번 범위에서는 바꾸지 않는다 |

## 5. Unit scenarios

해당 없음. 대상은 JUnit이 구동하는 Python 통합 fixture이고 `src/test` 변경은 없다.

## 6. Integration scenarios

Owner I는 통합 테스트 실행 에이전트다. 전부 기존 `PushSecretDeploymentIntegrationTest` 안에서 수행한다.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-001 | 실제 workflow deploy step·`workflow_runner`·fake aws | 가짜 `time` 모듈(monotonic·sleep만 가상)을 `sys.modules["time"]`로 workflow에만 노출, `subprocess`는 실제 `time` 유지 | 기존 INT011·INT012 시나리오를 assertion 변경 없이 실행 | 조회 시각 `[0,5,15,35,65,95]`, 조회 timeout, sleep 순서가 기존 기대와 정확히 같고 trace에 1초 미만 sleep 없음 | `@TempDir`, 자식 프로세스 강제 종료(기존 `run()`) |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-002 | 실제 runtime·실제 Compose config·SSM double | 기준 sandbox 하나에서 성공 배포 1회. 각 케이스 sandbox는 새로 만들고 `.env`·`compose.push.yaml`·`.runtime/`을 권한째 복제한 뒤 pair·backup이 기준과 같음을 assert | 기존 39개 실패 케이스(조회·파싱·Compose·rename·좌표 응답 행렬)와 잠금 케이스를 그대로 실행 | 케이스 수·실패 stage·active/backup 보존·`up` 미증가·`safe_files` assertion 모두 기존과 동일하게 통과, 로컬 macOS 60초 안팎 | 동일 |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-003 | 저장소 밖 scratch 사본 | 저장소 파일을 복사한 사본에만 변이 주입: (a) workflow 백오프 배수를 바꿈 (b) secrets 단계 실패 전에 `.env`를 게시 (c) 좌표 key 길이 검증 제거 | 수정된 fixture로 해당 시나리오 실행 | 각 변이가 INT011/INT012 또는 INT002에서 실패로 잡힘. 저장소와 OCI·CI에는 변이를 남기지 않음 | scratch 사본 삭제 |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-004 | 로컬 부하 재현 | 코어 수만큼 CPU 부하, 수정 fixture에서 INT011·INT012 Python 시나리오 각 10회 동시 실행(저장소 밖 추출본) | 반복 실행 | 20회 모두 통과. 같은 조건에서 원본 fixture는 실패를 재현(대조군) | 부하 프로세스·scratch 삭제 |

INT-003·INT-004는 저장소에 커밋하지 않는 실행 증거다. 명령과 결과 요약만 보고서에 남긴다.

## 7. Cross-cutting scenarios

### Database and transactions

- 해당 없음. Compose의 db 서비스 정의 보존은 기존 INT001이 계속 검증한다.

### Concurrency and idempotency

- INT002의 잠금 케이스(`fcntl` 선점 시 `prepare` 실패)는 실제 배포를 거친 sandbox에서 그대로 유지한다.
- 기준 배포 결과 복제는 lock 파일도 새 inode로 복제하므로 sandbox 간 잠금 공유가 없다.

### External APIs

- AWS·Docker·curl은 기존 boundary double을 그대로 쓴다. 실제 Compose `config`는 계속 실제 바이너리로 해석한다.

### Failure recovery and reconciliation

- INT003·INT007·INT013의 복구 경로는 바꾸지 않고 전체 클래스 실행으로 회귀를 확인한다.

## 8. Test data and isolation

- Fixtures: 기존 합성 sentinel·합성 key만 사용한다.
- Database isolation: 해당 없음.
- Clock/randomness: workflow 가상 시계는 workflow 모듈 범위에만 둔다. subprocess timeout과 대기는 실제 시계를 쓴다.
- External API doubles: 기존 fake `aws`·`docker`·`curl` 유지.
- Cleanup: JUnit `@TempDir`, `run()`의 자식 프로세스 강제 종료. scratch 사본은 실행 후 삭제한다.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | I | `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java` | INT-001, INT-002 | `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'` |
| 2 | I | 저장소 밖 scratch 사본만 | INT-003, INT-004 | 변이별 실패 확인, 부하 반복 실행 |
| 3 | I | `docs/reports/tests/gh-399-TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE.md` | 전체 | `./gradlew integrationTest`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` |

## 10. Decisions for approval

| ID | 결정 | 추천안 | 대안 |
| --- | --- | --- | --- |
| D1 | 가상 시계 범위 | 가짜 `time` 모듈을 `sys.modules["time"]`로 workflow에만 노출 | 호출 frame이 `subprocess`면 실제 sleep 위임(구현 세부에 의존해 깨지기 쉬움) |
| D2 | INT002 비용 | 기준 배포 1회 + 결과 복제(198초 → 49초) | INT002를 두 메서드로 분리(각 180초 예산, 부하 시 여전히 빠듯), Python 내부 병렬 실행(비결정성 추가) |
| D3 | 회귀 방지 증거 | 기존 sleep·시각 assertion이 오염을 직접 잡으므로 새 assertion은 추가하지 않고 INT-004 부하 반복으로 확인 | trace에 1초 미만 sleep이 없음을 assert하는 줄 추가 |
| D4 | `host_runner` 전역 sleep no-op | 이번 범위에서 제외하고 잔여 위험으로 기록 | 같은 방식으로 범위 축소 |

## 11. Completion criteria

- [ ] INT-001·INT-002 구현, 기존 assertion 무변경
- [ ] 모든 테스트 메서드에 `@DisplayName` 유지
- [ ] 클래스 헤더 timestamp 유지와 GH-399 source scenario 추가
- [ ] `PushSecretDeploymentIntegrationTest` 로컬 통과, INT002 60초 안팎
- [ ] INT-003 변이 확인, INT-004 부하 반복 통과
- [ ] 통합 테스트 전체 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성

## 12. Human approval

- Reviewer: @tkv00
- Decision: D1~D4 추천안대로 승인
- Approved at: 2026-12-04 (작업 세션 대화)
