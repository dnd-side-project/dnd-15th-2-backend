# GitHub Issue #399 Task Contract

> Generated at: `2026-12-04T14:35:08+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `PushSecretDeploymentIntegrationTest 로컬 실패: 가상 시계 오염과 INT002 시간 예산 초과`
- GitHub Issue: `#399`
- Branch: `fix/gh-399-push-deploy-test-flake`
- Base branch: `main`

## Objective

- 로컬 macOS(Docker Desktop)에서 `PushSecretDeploymentIntegrationTest`가 production 결함 없이 실패해 `./harness pr-ready --project-tests`와 pre-push가 막히는 문제를 테스트 fixture 수정으로 해결한다. CI(Linux)는 통과한다.
- 확인된 사실(2026-12-04, origin/main 6cf8297b·ce66349d, 대상 파일 동일):
  - INT011·INT012: `workflow_runner`가 전역 `time.sleep`·`time.monotonic`을 가상 시계로 바꾼다. `subprocess.run(timeout=…)`의 POSIX 대기 루프(`Popen._wait`)가 같은 `time.sleep`을 호출해, 자식 프로세스 회수가 늦으면 가상 시계가 밀린다. CPU 부하 아래 6회 중 3회 실패했다(INT012 390행, INT011 389행). #364에서 도입됐다.
  - INT002: #390이 실패 케이스를 11개에서 39개로 늘렸다(잠금 케이스 별도). 케이스마다 같은 성공 기준 배포(약 3초)를 반복한다. CI 41초, 로컬 단독 173~198초로 `run()` 예산 180초를 넘는다. 기준 배포 결과 파일은 40개 sandbox에서 바이트 단위로 같고 경로를 포함하지 않는다.
- 결정(2026-12-04, @tkv00): Issue 초안대로 진행한다. 테스트 계획 승인은 별도다.
- 결정(2026-12-04, @tkv00): 테스트 계획 D1~D4를 추천안대로 승인했다. 메서드 길이 검사(QELLO-JAVA-SIZE-001) 통과를 위해 INT002·INT009 시나리오 일부를 private 문자열 메서드로 분리하는 것을 추가 승인했다. 실행 문자열은 바이트 단위로 같아야 한다.
- 결정(2026-12-04, @tkv00): PR #402 생성 직후 #401(운영자 OTP SSM 주입)이 같은 테스트 파일을 바꿔 병합됐다. #401 버전 위에 이 작업의 두 변경(workflow 가상 시계 범위, INT002 기준 배포 복제)만 다시 적용한다. #401이 INT002·INT009를 자체 helper로 이미 나눴으므로 이 브랜치의 helper 분리는 쓰지 않는다.

## Scope

- `PushSecretDeploymentIntegrationTest`의 workflow fixture에서 가상 시계를 workflow 코드에만 적용한다.
- INT002의 성공 기준 배포를 한 번만 실행하고 결과 파일을 권한째 각 케이스 sandbox로 복제한다. 케이스·실패 단계·assertion은 유지한다.
- 테스트 계획 `docs/test-plans/gh-399-TEST-PLAN-GH-399-PUSH-DEPLOY-TEST-FLAKE.md`와 실행 보고서.

## Explicit exclusions

- `.github/workflows/deploy-test-server.yml`, `infra/modules/app-server/user_data.sh.tftpl` 등 production 변경.
- `run()`의 180초 timeout 증가, 테스트 skip, 케이스·assertion 삭제·완화.
- 다른 테스트 클래스와 CI workflow 변경.
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `TASK.md`, 범위 | @tkv00 | 사람의 범위 승인 |
| 테스트 계획 | 계획 에이전트 | 사람의 계획 승인 |
| `PushSecretDeploymentIntegrationTest.java`, 테스트 보고서 | 실행 에이전트 | PR에서 작성자가 아닌 백엔드 한 명 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 출력은 `TASK.md`(task-init) 하나였다.
- `gh`와 `harness`는 `env -u SSL_CERT_FILE -u SSL_CERT_DIR`로 시스템 CA를 사용한다.

## Validation

```bash
./harness check
./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest'
./gradlew integrationTest
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 테스트 계획이 `APPROVED`이고 사람 승인 기록이 있다.
- CPU 부하 아래 INT011·INT012 반복 실행이 모두 통과하고 workflow trace에 subprocess 대기 sleep이 없다.
- 로컬 macOS에서 INT002가 60초 안팎으로 끝난다.
- timeout 증가, skip, 케이스·assertion 삭제가 없다.
- 변경 뒤에도 의도적으로 넣은 runtime·workflow 결함을 잡는다(저장소 밖 사본에서 변이 확인).
- `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`가 통과한다.
