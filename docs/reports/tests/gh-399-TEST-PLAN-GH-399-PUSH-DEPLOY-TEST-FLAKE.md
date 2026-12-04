# Test Report: TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE

> Created at: `2026-12-04T15:40:00+09:00`
> GitHub Issue: `#399`
> Branch: `fix/gh-399-push-deploy-test-flake`
> Commit: PR #402 head. 처음 측정은 `c7a5478f`(origin/main `e68fa0d4` 기준), 최종 측정은 #401 병합 뒤 rebase한 커밋이다(§3.3).
> Scaffold: `./harness test-run`은 단위·통합 전체를 한 번 더 실행한 뒤 이 템플릿을 만든다.
> 같은 명령을 `./harness pr-ready --project-tests`로 이미 실행했으므로 템플릿을 직접 복사해 작성했다.

## 1. Executive summary

- Result: `PASS`
- Tested scope: 실제 workflow deploy step과 runtime을 구동하는 `PushSecretDeploymentIntegrationTest`(rebase 전 13개, #401 병합 뒤 17개 메서드),
  CPU 부하 아래 INT011·INT012 반복 실행(수정본 20회, 원본 대조군 10회), 저장소 밖 사본의 변이 3건,
  단위·통합 전체 회귀(`./harness pr-ready --project-tests`).
- Unverified scope: GitHub Actions의 새 실행 시간(PR CI에서 확인한다), 원본 fixture가 실패한 다른 개발자 환경.
- Release recommendation: 병합 가능. 테스트 코드만 바뀌었고 production 배포 동작은 그대로다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| OS | macOS 27.2, arm64, 8코어 |
| Java | Gradle Java 21 toolchain |
| Spring Boot | 3.5.16 |
| Python | 3.12.1(Framework), PyYAML 6.0.3 |
| Docker Compose | 2.37.1-desktop.1, Docker engine 28.2.2(Docker Desktop) |
| Terraform | 1.15.8, backend 없는 console/templatefile |
| Database | 전체 검사는 로컬 Testcontainers, 대상 fixture는 DB에 접속하지 않음 |
| Test runner | JUnit 5 |

합성 sentinel과 합성 key만 사용했다. 실제 AWS·SSM·ECR·서버에는 접근하지 않았다.
측정 중 다른 세션의 Gradle·Docker 작업이 함께 돌아 load average가 27~45였다. 시간 값은 그 조건의 참고값이다.

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'` (분리 전 수정본) | PASS | 13 | 6분 2초, INT002 89.9초 | load average 약 45 |
| `./harness pr-ready --project-tests` (분리 전 수정본) | PASS | 단위 1,889 / 통합 1,031, 실패·오류·skip 0 | 39분 49초, INT002 136.1초 | 전체 부하 중 INT001 16.5초(유휴 시 2.4초) |
| `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'` (rebase 전 `c7a5478f`) | PASS | 13, 실패·오류·skip 0 | 2분 33초, INT002 41.6초 | load average 약 6~11, INT001 2.2초 |
| `npm run hooks:validate` | PASS | — | — | Husky validation passed |
| `./harness check`, `git diff --check` | PASS | — | — | pre-commit에서도 통과 |

### 3.1 최종 커밋 재실행

메서드 길이 대응 분리 뒤 실행되는 시나리오 문자열 13개가 분리 전과 바이트 단위로 같음을 확인했다
(저장소 밖 사본에서 `run()`이 실행 대신 문자열을 기록하도록 바꿔 비교). 결과는 아래에 기록한다.

- 결과: PASS. 13개 통과, INT002 41.6초, INT009 31.4초, INT011 2.4초, INT012 7.0초.

### 3.2 원본과 비교 (같은 기기, rebase 전)

| 항목 | 원본(origin/main) | 수정본 |
| --- | --- | --- |
| INT002 단독 Python 실행 | 198초 | 49초 |
| INT002 Gradle 단독 | 173초(예산 180초) | 41.6초(load 약 6~11), 89.9초(load 약 45) |
| INT011·INT012 CPU 부하 반복 | 대조군 10회 중 10회 실패 | 20회 중 20회 통과 |
| workflow trace의 1초 미만 sleep | 678건 | 0건 |
| CI(Linux) INT002 | 41초(#397 실행 측정 기록) | PR CI에서 확인 |

### 3.3 #401 병합 뒤 rebase 재검증

PR 생성 직후 #401(운영자 OTP SSM 주입)이 같은 테스트 파일을 바꿔 병합됐다. #401은 INT002·INT009를 자체 helper로
나누고 INT009B·INT014~016과 운영자 값 검증을 추가했다. #401 버전 위에 INT-001·INT-002 변경만 다시 적용했다(@tkv00 결정).

| 확인 | 결과 |
| --- | --- |
| #401 버전 대비 실행 문자열 | 17개 시나리오 중 차이는 SANDBOX의 workflow 가상 시계 부분과 INT002의 기준 배포 복제 부분뿐 |
| 기준 배포 결과의 경로 독립성 | 운영자 값이 추가된 뒤에도 두 sandbox의 `.env`·`compose.push.yaml`·`previous.json`이 같고 sandbox 경로를 포함하지 않음 |
| `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'` | PASS, 17개, 실패·오류·skip 0, 3분 53초. INT002 57.7초 |
| INT002 단독 Python 실행(낮은 부하) | main(#401) 원본 119초, 수정본 44초 |
| INT011·INT012 CPU 부하 반복 | 수정본 20회 모두 통과(1초 미만 sleep 0건), main 원본 10회 중 9회 실패(412건) |
| 변이 3건(#401 runtime 기준) | 모두 실패로 검출. 메시지는 §4 INT-003과 같다 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-001 | PASS | `transientInvocationFailuresThenSuccess`, `unknownInvocationHasBoundedDeadline` | 기존 assertion 무변경. 가상 `time` 모듈을 `sys.modules`로 workflow에만 노출 |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-002 | PASS | `prepublicationAndRenameFailures` | 39개 실패 케이스와 잠금 케이스 유지. 복제 직후 pair·backup 동일성 assert |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-003 | PASS | 저장소 밖 사본 | (a) workflow 백오프 배수 2→3: INT011 389행·INT012 390행 실패 (b) 좌표 key 32바이트 길이 검증 제거: INT002가 "runtime complete OK"로 실패 (c) secrets 검증 전에 `.env` 덮어쓰기: INT002 "active pair changed in failure case 2" |
| TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE-INT-004 | PASS | 저장소 밖 추출본 | 코어 수만큼 `yes` 부하. 수정본 INT011·INT012 각 10회 전부 통과, 원본 각 5회 전부 실패 |

## 5. Failures and diagnostics

원본 fixture의 실패는 구현 문제가 아니라 테스트 fixture 문제다.

- 실패한 명령: `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'`(macOS, origin/main 6cf8297b)
- 오류 요약
  - INT011·INT012: 조회 가상 시각·timeout assertion 실패. `workflow_runner`가 전역 `time.sleep`을 바꿔
    `subprocess.run(timeout=…)`의 POSIX 대기 폴링(`Popen._wait`, 0.001→0.05초)이 가상 시계를 밀었다.
  - INT002: `run()`의 `process.onExit().get(180, SECONDS)` TimeoutException. 실패 케이스 39개와 잠금 케이스가 각각 성공 배포를 반복했다.
- 재현 조건: 자식 프로세스 회수가 늦는 환경(macOS, CPU 부하). Linux CI는 프로세스 생성·종료가 빨라 드러나지 않았다.
- 미검증 범위: 다른 개발자 기기의 실행 시간.
- 남은 위험: §7 참조.

## 6. Potential issues

### Application code

- 없음. production workflow와 runtime은 바꾸지 않았고, 변이 확인으로 fixture가 여전히 결함을 잡는다.

### Infrastructure and resource limits

- 아주 큰 부하(전체 검사 + 다른 세션 작업)에서 INT002가 136초까지 늘었다. 180초 예산 안이지만 여유가 무한하지 않다.
- `host_runner`는 여전히 전역 `time.sleep`을 no-op으로 바꾼다. 지금 runtime은 `subprocess.run`에 `timeout=`을 쓰지 않아
  영향이 없지만, 나중에 timeout을 넣으면 대기 폴링이 busy-spin으로 바뀌어 느려질 수 있다(정확성 영향 없음, 계획 D4).

### Database and migrations

- 해당 없음.

### Concurrency and idempotency

- 기준 배포 복제는 lock 파일을 새 inode로 만들므로 sandbox 사이에 잠금을 공유하지 않는다. 잠금 케이스는 실제 배포한 sandbox에서 그대로 검증한다.

### Transactions and event ordering

- 해당 없음.

### External APIs

- AWS·Docker·curl double은 그대로다. Compose `config`는 계속 실제 바이너리로 해석한다.

### Failure recovery and reconciliation

- INT003·INT007·INT013 복구 경로는 바꾸지 않았고 전체 실행에서 통과했다.

## 7. Regression and residual risk

- INT002가 기준 배포 결과를 복제하므로, runtime이 sandbox 경로에 따라 다른 결과를 쓰게 바뀌면 복제한 상태가 실제와 달라질 수 있다.
  복제 직후 pair·backup 동일성 assert와 기준 sandbox 자체의 성공 배포 검증이 이 차이를 일부 막는다.
  진단 시점에는 40개 sandbox의 결과가 바이트 단위로 같고 경로를 포함하지 않았다.
- 메서드 길이 제한(QELLO-JAVA-SIZE-001)에 맞추려고 rebase 전에는 INT002·INT009 시나리오 앞부분을 helper로 옮겼다.
  #401이 같은 분리를 먼저 병합해 최종 코드는 #401의 helper를 쓴다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-399-TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE.md`
- CI run: PR 생성 후 확인
- Related ADR: 없음. 선행 테스트 계획 `TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY`, `TEST-PLAN-GH-390-COORDINATE-KEY-DEPLOY`
- PR: 생성 예정

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨 — `host_runner` 항목은 영향이 없어 Issue를 만들지 않았다
- [ ] 실행 결과와 PR 설명이 일치함
