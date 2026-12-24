# Test Report: TEST-PLAN-GH-436-SEED-OFF

> Created at: `2026-12-24T02:16:02+09:00`
> GitHub Issue: `#436`
> Branch: `infra/gh-436-operator-seed-deactivation`
> 기준 커밋: `cbd670a8` (그 위의 미커밋 구현을 검사)

## 1. Executive summary

- 결과: **자동 12개 시나리오 PASS / 사람 인수 3개 BLOCKED.**
- 표적 단위·통합, 전체 단위·통합, Terraform mock, 격리 결함 주입·원복을 확인했다.
- 코드 검증은 실제 AWS/개발 서버의 배포, 인증, 권한 평가 또는 삭제 증거가 아니다.
  사람 plan 및 OPS-001~003은 승인된 작업 창에서 별도로 판정한다.

## 2. Environment

런타임과 도구 버전만 기록한다. `.env` 값, 토큰, 서버 주소, 계정/IAM 식별자는
기록하지 않는다.

| Item | Version / safe description |
| --- | --- |
| Java | Temurin 21 |
| Python / Terraform | Python 3.13 + PyYAML 6.0.3 / Terraform 1.17.1 격리 환경 |
| Database | 로컬 Testcontainers; 실제 개발 DB 미사용 |
| Test runner | JUnit 5 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test --tests '*PushSecretEncodingTest' --tests '*OperatorSeed*Test'` | PASS | 39 | 수정 후 6초 | JUnit XML, 실패·오류·skip 0 |
| `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest' --tests '*OperatorOtpIntegrationTest'` | PASS | 44 | 5분 18초 | 배포 38 + 운영자 OTP 6, 실패·오류·skip 0 |
| `./harness test-run --id TEST-PLAN-GH-436-SEED-OFF` | PASS | 단위 2,096 / 통합 1,180 | 단위 37초 / 통합 8분 6초 | 각 Gradle 단계 및 보고서 생성 exit 0, 실패·오류·skip 0 |
| `terraform -chdir=<dir> test` | PASS | root 18 / module 7 | — | 두 디렉터리 전체 mock 시험 |
| `./gradlew checkstyleStagedJava spotlessJavaCheck -PqelloConventionManifest=<manifest>` | PASS | 변경 Java 3파일 | 원복 사본 재검사 1초 | Checkstyle 50줄 규칙 포함, 스테이징 없음 |
| `./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest.rotationInputsDoNotLeakAcrossDeliveryAndRecovery'` | PASS | 1 | 12초 | 서식 수정 후 격리 재확인 |
| `./harness pr-ready --project-tests` | PASS | 전체 프로젝트 게이트 | Gradle 단계 11초 | 1회 실행, 하네스·Gradle `check`·공백 검사 exit 0 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `PushSecretEncodingTest.operatorEnvironmentUpdate` | 구 할당 7종 제거, 독립 기대 바이트·multiline·멱등성 |
| UNIT-002 | PASS | `OperatorSeedEnvironmentBindingTest.disabledSeedStartsWithoutRunner` | 실제 runner 조건의 false/true 대조 |
| INT-001 | PASS | `existingHostDeployment` | 독립 구 호스트 정상 전환·실행쌍·DB·권한 |
| INT-002 | PASS | `unmanagedOverrideLossStopsBeforePull` | 비관리값 손실 거부·보존 양성 대조 |
| INT-003 | PASS | `bootAndWorkflowConverge`, `terraformGzipAndBothDeliveryPaths` | 부팅·기존 배포 시드 조회 0, OTP/DB 조회 대조, gzip 상한 |
| INT-004 | PASS | `rotationClearsBothSlotsAfterHealth` | 7종 단독·D-12 회전·깨끗한 비회전, 슬롯 제거 순서 |
| INT-005 | PASS | `completedRotationOnlyAllowsNewPair`, `sameImageRollbackAndInterruptedRecovery` | 같은 SHA, 없는 SHA, 이후 깨끗한 세트 보관 |
| INT-006 | PASS | `rotationPrepublishFailuresKeepPublishedState`, `rotationBeforeHealthRecoversPendingPair` | 조회·pull·rename·start·health 실패와 pending 우선 복원 |
| INT-007 | PASS | `rotationCleanupFailuresKeepPendingRecovery` | 두 unlink 실패·사이 중단과 새 앱 보존 |
| INT-008 | PASS | `rotationTlsFailureAndLockContention`, `rotationInputsDoNotLeakAcrossDeliveryAndRecovery`, `diagnosticAndPayloadRedaction` | TLS 실패 후 커밋 보존·진단·payload 비노출 |
| TF-001 | PASS | `secret-rotation.tftest.hcl` / `default_rotation_versions` | OTP 두 SecureString 및 쓰기 표식 2, D-12 회귀 |
| TF-002 | PASS | `ingress.tftest.hcl` / 두 IAM run, `terraformParameterWiringAndOtpProtection` | 정책의 네 문장, 실제 root 목록·두 삭제 보호·정책 연결 |
| OPS-001 | BLOCKED | 첫 공란 배포, 파일·실행 앱, 기존 HTTPS 로그인·감사 인수 | 사람/개발 서버 검증 |
| OPS-002 | BLOCKED | 승인 SHA에 대한 plan·State·승인 대조 | 실제 plan 및 보호 workflow 미실행 |
| OPS-003 | BLOCKED | 수렴, 두 번째 공란 배포, 권한·로그인·시드 삭제 확인 | 사람/개발 인프라 검증 |

INT 및 TF-002의 Java 메서드는 `PushSecretDeploymentIntegrationTest`에 있다.
Terraform fixture 변경 파일은 root `tests/{antivirus-access,secret-rotation}.tftest.hcl`,
모듈 `tests/{antivirus,ingress}.tftest.hcl`이다. 두 antivirus 파일은 폐기 인자만 뺐다.

### 격리 결함 주입

변경하지 않은 작업 트리와 별도로, 임시 사본에서 각 결함을 하나씩 주입하고 대상
`./gradlew {test,integrationTest} --tests '*<클래스>.<메서드>'` 또는
`terraform test -filter=tests/ingress.tftest.hcl`을 실행했다. 각 주입은 컴파일/환경 오류가 아닌
지정 단언에서 실패했고, 원복 후 같은 시험이 통과했다.

| 결함 | 건수 | 지정 검출 지점 | 주입 → 원복 |
| --- | ---: | --- | --- |
| (a) `.env`에서 폐기 할당을 제거하지 않음 | 1 | UNIT-001의 바이트 일치 | 실패 → 통과 |
| (b) 기존 환경 일치 검사에서 정상 폐기까지 거부 | 1 | INT-001의 정상 workflow 성공 | 실패 → 통과 |
| (c) 시드 키 존재만으로는 회전 분기에 진입하지 않음 | 1 | INT-004의 슬롯 부재 | 실패 → 통과 |
| (d) 비관리 app 환경 비교 생략 | 1 | INT-002의 사전 거부 | 실패 → 통과 |
| (e) 부팅 map 또는 workflow prefix에 폐기 조회 복원 | 2 | INT-003의 두 전달 경로 성공 및 조회 계약 | 실패 → 통과 |
| (f) OTP 각각의 삭제 보호/목록 제거, 잘못된 정책/역할 부착, IAM 네 문장의 목록 축소 | 10 | TF-002 JUnit 단언 6건 / SID별 mock 단언 4건 | 실패 → 통과 |

합계 16개 주입·원복 쌍을 확인했다.

## 5. Failures and diagnostics

- 최초 Apply target guard: `python-hcl2` 미설치로 실패. `origin/main` 임시 worktree에서도 재현됐다.
  CI 의존성을 격리 설치하니 양쪽에서 통과했다.
- 최초 Spotless 검사: 이 변경의 INT-008 텍스트 블록 들여쓰기 문제. `origin/main`에서는 통과했다.
  서식만 고친 후 Spotless, staged Checkstyle, 해당 시험 및 전체 통합 시험을 통과했다.
- 개발 서버·AWS·실제 비밀에 접근하지 않았다. 실제 CI workflow를 실행하지 않았다.

## 6. Potential issues

### Application code

- 앱의 시드 기능과 신규 운영자 초기 등록 시험은 남긴다. 실제 기존 운영자 로그인은 OPS-001/003에 해당한다.

### Infrastructure and resource limits

- 합성 부팅 gzip 9,666바이트, 16,384바이트 이하. mock은 실제 State 삭제나 IAM 동작을 보증하지 않는다.

### Database and migrations

- DB와 마이그레이션 변경 없음. 기존 계정·암호문·감사의 실제 보존은 사람 인수가 필요하다.

### Concurrency and idempotency

- pending·잠금·재실행을 시험했다. 실제 UNKNOWN 명령이 남아 있으면 재전송이나 슬롯 정리를 하지 않는다.

### Transactions and event ordering

- 파일쌍 게시·복구를 검증했다. 앱 재생성 실패가 DB rollback을 뜻하지 않는다.

### External APIs

- 가짜 SSM/ECR과 시험용 Compose 경로를 사용했다. 실제 호출 지연·권한·서비스 상태는 별도 확인한다.

### Failure recovery and reconciliation

- health 후 unlink 실패만 건별 승인으로 수동 정리한다. 확인할 수 없으면 중단한다.

## 7. Regression and residual risk

- 삭제한 옛 runtime 메서드는 `operatorSeedLoginId`, `operatorSeedPasswordPolicy`,
  `operatorSeedTotpSecret`, `operatorSeedCredentialFailuresPreservePublishedPair`,
  `operatorTotpFailuresPreservePublishedPair`뿐이다. 기존 OTP 실패·시드 앱·D-12 회귀는 보존했다.
- INT-004의 legacy fixture는 시드가 활성인 상태에서 키를 하나씩 남긴다. 시드가 이미 꺼졌지만
  폐기 키를 가진 legacy app을 별도 대조한 시험은 없다. 구현은 플래그가 아닌 키 존재를 판정한다.
- 꺼진 뒤 시드 없는 OTP 재등록은 #440이다. 실제 보관본이 기대 기준을 만족하지 않으면 인수하지 않는다.

## 8. Artifacts

- [승인 시험 계획](../../test-plans/gh-436-TEST-PLAN-GH-436-SEED-OFF.md)
- [D-13 개정 1](../infrastructure/gh-436-D-13.md) · [빌드 보고서](../infrastructure/gh-436-D-13-build.md)
- CI run / PR: 생성하지 않음

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [x] 시드 없는 OTP 재등록 후속 이슈 #440 기록
- [ ] 실행 결과와 PR 설명이 일치함
