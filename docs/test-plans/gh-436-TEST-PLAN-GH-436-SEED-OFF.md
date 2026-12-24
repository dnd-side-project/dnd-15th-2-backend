# 시험 계획: TEST-PLAN-GH-436-SEED-OFF

> #436 · 작성 `2026-12-24T01:36:22+09:00` · 개정 1 · **시험 계획 승인: APPROVED** (2026-12-24T01:48:03+09:00 Byuntil, 발언 `"#436 시험 계획 승인"`) · 시험 미실행

**목표:** test-server가 시드 없이 배포되고 기존 운영자는 같은 비밀번호와 OTP로 로그인할 수 있어야 한다. 첫 전환이 성공하면 이미지 rollback으로 옛 시드가 돌아오지 않아야 하며, 성공 전 pending 복구는 보존한다. [D-13 개정 1](../reports/infrastructure/gh-436-D-13.md)과 `TASK.md`에서 설계·workflow 연결 3줄 제거는 승인됐다. 이 계획의 승인이나 실제 삭제 승인을 뜻하지 않는다. 앱의 시드 기능 제거, OTP key 교체, DB 변경, #440 재등록 기능은 제외한다.

## 소유 파일과 집계

| 표기 | 승인 후 수정할 시험·인수 파일 |
|---|---|
| U / B | `src/test/java/com/dnd/qello/infrastructure/PushSecretEncodingTest.java` / `src/test/java/com/dnd/qello/auth/config/OperatorSeedEnvironmentBindingTest.java` |
| I | `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java` |
| T | `infra/environments/dev/test-server/tests/secret-rotation.tftest.hcl` |
| M / F | M: `infra/modules/app-server/tests/ingress.tftest.hcl` (기존 mock에 IAM 단언 추가). F: `infra/environments/dev/test-server/tests/antivirus-access.tftest.hcl`, `infra/modules/app-server/tests/antivirus.tftest.hcl` (폐기 fixture 인자만 제거). 기존 단언 유지. |
| H | `infra/environments/dev/test-server/README.md` (사람 인수·실패 판정) |

구현 파일 전체: 위 파일과 `infra/modules/app-server/{user_data.sh.tftpl,main.tf,variables.tf}`, `infra/environments/dev/test-server/{main.tf,variables.tf,outputs.tf}`, `.github/workflows/infrastructure-apply.yml`. 기록 파일은 `TASK.md`, D-13, 이 계획, `docs/reports/tests/gh-436-TEST-PLAN-GH-436-SEED-OFF.md`, `docs/reports/infrastructure/gh-436-D-13-build.md`다. **D-13 §6 밖의 수정 파일 없음.** 아래의 기존 승인 검사 스크립트·앱 인증 시험은 수정 없이 실행한다.

모든 ID의 접두사는 `TEST-PLAN-GH-436-SEED-OFF-`, 우선순위는 P0. **15개 = 단위 2 + 통합 8 + Terraform 2 + 사람 인수 3. 기존 시나리오 확장 9, 신규 6(자동 3·사람 3).** 아래 삭제할 옛 시험 5개는 이 수에 포함하지 않는다.

### 단위

| ID · 파일 · 구분 | 준비 → 동작 | 기대 결과 / 잡는 결함 |
|---|---|---|
| UNIT-001 · U · 확장 | `operatorEnvironmentUpdate`의 구 `.env`에 폐기 키 7종의 중복·export·CRLF 할당, 무관한 multiline **내부**의 동명 텍스트를 섞어 두 번 갱신 | 독립적으로 구성한 기대 파일과 바이트 일치. 실제 폐기 할당 0, multiline과 비관리 값 보존, false 하나, 2회 결과 동일. **(a)** override만 지우고 파일에 남기거나 줄 단위로 무관한 값을 훼손하면 실패. |
| UNIT-002 · B · 신규 | 환경 property source에 enabled만 false로 주고 실제 조건부 runner를 포함한 최소 Spring context 시작. 합성 의존성으로 true 양성 대조 | false에서 context 성공·runner 없음·시드 서비스 호출 없음·login ID 불필요. true에서 runner bean 존재. Binder 기본 false만 보고 runner 조건 오류를 놓치는 결함 검출. |

### 통합

I의 `Sandbox`에서 시드가 **켜져 있던 구 파일 쌍**을 독립 fixture로 만든다. 새 runtime으로 구 상태를 만들지 않는다. 서명 키·FCM·OTP key는 같은 세대로 고정해 D-12 회전이 시드 전환 오류를 가리지 않게 한다. 별도 대조군에서만 서명/FCM을 바꾼다. 폐기 목록은 생산 코드에서 가져오지 않는다.

| ID · 파일 · 구분 | 준비 → 동작 | 기대 결과 / 잡는 결함 |
|---|---|---|
| INT-001 · I · 확장 | `existingHostDeployment`: 기존 app에 폐기 7종과 보존할 비관리 키를 넣고 부모 환경을 오염시켜 공란 배포 | **배포 성공**. staged/게시 `.env`·override·effective app에 폐기 키가 없고 추적한 실행 앱과 게시 구성이 일치. false·보존 키·DB 서비스·권한 유지. **(b)** 옛 환경 일치 검사가 정상 삭제까지 거부하면 실패. |
| INT-002 · I · 신규 | 같은 구 호스트에서 폐기 대상이 **아닌** 비관리 app 키 하나를 구 override에만 넣어 새 후보에서는 사라지게 한다. 대조군에서는 그 키를 base로 보존 | 음성군은 `validate`에서 거부, pull·게시·재생성 0, 구 쌍 불변. 양성군은 성공. **(d)** 기존 환경 검사 전체를 건너뛰면 음성군이 성공해 실패. |
| INT-003 · I · 확장 | `terraformGzipAndBothDeliveryPaths`·`bootAndWorkflowConverge`: 신규 `parameters` map과 기존 workflow prefix 모두에서 시드 3개는 누락/접근 거부로 설정 | 양쪽 성공, **시도한 조회 이벤트**에 시드 이름 0(실패 삼키기도 검출), OTP 둘은 각각 조회, DB 비밀번호는 부팅에서만 조회. 두 앱 구성 일치, 압축 부팅 데이터 ≤16,384바이트. **(e)** 어느 한 경로라도 구 목록을 쓰면 실패. |
| INT-004 · I · 확장 | `rotationClearsBothSlotsAfterHealth`: 구 app에 폐기 키를 **한 종류씩** 남겨 7회 전환. 최초 슬롯 없음/기존 previous 있음 및 폐기 키 없는 비회전 대조 | 모든 전환에서 health→previous 삭제→pending 삭제, 첫 성공 직후 양 슬롯 부재. **(c)** 옛 쌍 저장·상수 일부 누락을 검출. 깨끗한 입력·이미지 변경은 previous 유지. 기존 서명만/FCM만/둘 다 회전 검사도 유지. |
| INT-005 · I · 확장 | `completedRotationOnlyAllowsNewPair`·기존 동일 SHA 시험: 시드 전환 직후 같은 SHA 및 세트 없는 과거 SHA 지정. 이후 깨끗한 다른 이미지 정상 배포 | 같은 SHA는 현재 깨끗한 쌍만 사용, 없는 쌍은 거부, rollback SSM 조회 0. 이후 생긴 previous 안의 두 파일도 시드 없음. SHA만으로 구 세트 복원 또는 모든 정상 백업의 영구 비활성화를 검출. |
| INT-006 · I · 확장 | 게시 전 조회/pull 실패, rename 중단, start/health 실패를 각각 주입. pending이 남은 경우 공란 재시도와 게시 전 SHA 지정 비교 | 게시 전에는 기존 쌍·앱 유지. pending에서 공란은 거부, SHA 지정은 previous보다 pending 우선·SSM 없이 이전 쌍과 앱 복구. 미완료 전환을 성공으로 보거나 pending을 자동 폐기하면 실패. |
| INT-007 · I · 확장 | `rotationCleanupFailuresKeepPendingRecovery`: 시드만 바뀔 때 previous unlink 실패, 두 unlink 사이 중단, pending unlink 실패를 분리 | 세 경우 모두 성공 아님. 첫 실패는 구 previous(있었다면)·pending 보존, 뒤 두 경우는 pending만 잔존. health 통과한 새 앱은 구 쌍으로 자동 복귀하지 않음. 순서 역전·예외 무시 검출. |
| INT-008 · I · 확장 | TLS probe만 실패시키는 사례와 정상·실패·비상 복구의 비노출 사례에 구 시드 합성 표식을 넣는다 | TLS 실패는 앱 커밋 뒤 실패, pending 부재·새 앱 유지. 진단·stdout/stderr·전달 payload에 원문 없음. TLS 실패를 이유로 구 시드를 되살리거나 진단으로 유출하면 실패. |

### Terraform 및 구성 계약

| ID · 파일 · 구분 | 준비 → 동작 | 기대 결과 / 잡는 결함 |
|---|---|---|
| TF-001 · T(+F) · 확장 | `default_rotation_versions`에 OTP current ID·key를 포함해 서로 구별되는 합성 입력으로 root mock 실행. 네 fixture에서 시드 인자를 빼고 기존 run 전체 실행 | 두 리소스 모두 SecureString·쓰기 표식 2, 기존 서명/FCM 회귀 유지. 필수 시드 입력이 남거나 다른 key까지 변경하면 실패. 초기 mock 생성 수는 live 삭제 수가 아니다. |
| TF-002 · M + I · 신규 | M은 구별되는 합성 파라미터 12개로 모듈의 IAM 입력을 평가한다. I는 Python 표준 라이브러리로 실제 root 전달식·정책 부착식·삭제 보호를 검사한다. | **(f)** 두 부분 모두 통과해야 한다. 임시 사본에서 OTP ID·key 각각의 보호 해제와 목록 탈락, 네 문장의 목록 연결 단절, 잘못된 정책 문서 부착을 하나씩 넣으면 해당 단언이 실패해야 한다. |

- **IAM 입력(M):** 기존 `mock_data "aws_iam_policy_document"`의 `json = "{}"`는 계산 결과다. 이를 역직렬화하지 말고 `data.aws_iam_policy_document.instance_permissions.statement`에서 **설정된 입력**을 SID별로 찾아 각각 한 건인지 검사한다. 읽기 Allow `resources`/Deny `not_resources`는 정확한 12개 집합이고 actions는 GetParameter·GetParameters다. 복호화 Allow/Deny는 `kms:Decrypt`, 지정 SSM key, `kms:EncryptionContext:PARAMETER_ARN`의 12개 값 및 각각 `ForAnyValue:StringLike`/`StringNotEquals`를 검사한다. Allow의 `kms:ViaService` 조건도 유지한다. mock region을 알려진 값으로 설정하고, 서로 다른 12개 합성 입력으로 반복해 고정 목록을 걸러낸다.
- **root→module(I):** 모듈 자체 시험에 넣은 fixture는 실제 root 배선의 증거가 아니다. child 내부 입력은 root output이 아니므로 실제 root `module "app_server"`의 `source`와 `ssm_parameter_arns` 대입식에서 **서로 다른 직접 `.arn` 참조 12개**를 독립 기대 목록과 대조한다(DB·서명 각 1, push 5, 좌표 2, OTP 둘, TLS 1). 모듈 `aws_iam_role_policy.instance`의 role과 `policy`가 각각 instance role과 `instance_permissions.json`을 가리키는지도 확인한다. live IAM은 OPS-003의 별도 증거다.
- **보호(I):** `prevent_destroy`는 계획된 자원 속성이 아니다. 표준 라이브러리로 인용 문자열·이스케이프를 구별해 `#`, `//`, `/* … */` 주석을 제거하고, 문자열 밖 중괄호 짝으로 블록 경계를 찾는다. 정확한 type·label의 두 OTP SSM 자원 **각각**의 직접 `lifecycle` 안에 `prevent_destroy = true`가 있어야 한다. 이웃 블록이나 주석 속 같은 문구로 통과하지 않는다. 누락·중복·해석 불가 시 실패한다. 새 의존성·파일·output은 필요 없다.

### 사람 인수 — 자동 시험과 별도, 현재 실행 불가

| ID · 파일 · 구분 | 준비 → 동작 | 기대 결과 / 잡는 결함 |
|---|---|---|
| OPS-001 · H · 신규 | 동결·진행 명령 없음·두 슬롯 부재·기존 로그인·OTP key 쌍 MATCH를 확인한 뒤 승인 main에서 첫 공란 배포 | 실제 dev 기동 성공. `.env` 할당·override 참조·effective/실행 앱에서 7종 부재/false, 두 슬롯·잔여 stage 부재. 변경된 비밀번호와 OTP로 새 세션 로그인, 기존 계정·기존 감사 보존. health만 정상인 로그인 장애 검출. |
| OPS-002 · H · 신규 | OPS-001 인수 후 사람이 그 merge SHA의 plan·해시·State 최신성 및 지정 리뷰어와 Environment 승인 증거 확인 | 생성/변경/삭제/교체 **0/1/3/0**, 인스턴스 정책 축소 1·지정 시드 3개 삭제만. OTP 두 자원 무변경. 수정 PR이면 그 PR로 재인수·재plan. 불일치/부분 적용 시 동결 유지. 잘못된 대상 삭제와 승인 재사용 검출. |
| OPS-003 · H · 신규 | 보호 apply 종료·스위치 복원 후 메타데이터·실효 권한 확인, 두 번째 공란 배포·로그인, Environment scope 점검 | 3종 이름 부재·IAM 허용 12개·범위 밖 읽기/복호화 거부(NotFound만으로 통과 불가), 두 key 전후 MATCH. 시드 없는 세트로 재배포·로그인 성공. 승인된 3줄만 제거됐고 Environment secret 삭제 후 동명 fallback 없음. 인증 불능·권한/입력 잔존 검출. |

**README 장애 확인 절차(H, 인수 횟수에 포함하지 않음).** 정상 창에는 장애를 만들지 않는다. 실제 실패 때 담당자 한 명이 다음 순서로 확인한다.

1. 배포·apply를 멈춘다. 명령이 UNKNOWN이거나 잠금이 사용 중이면 재전송·삭제하지 않는다.
2. 명령 종결 후 app health 뒤 `rotation cleanup`의 unlink만 실패했는지 확인한다. 일반 publish/start/health 실패나 다른 pending이면 수동 정리하지 않는다.
3. 실행 이미지·게시 파일·실행 앱의 일치, false와 폐기 7종 부재를 값 출력 없이 확인한다. 성공으로 보고됐어도 previous에 구 `.env`가 남으면 인수하지 않는다.
4. 정리만 남았다는 증거와 건별 승인이 있을 때만 남은 previous→pending 순으로 정리한다. 판단할 수 없으면 중단한다.
5. 두 슬롯 부재 확인 후 공란 정상 배포와 OPS-001 로그인 인수를 다시 수행한다.

## 삭제·보존 경계

| 폐기하는 **배포 runtime** 시험 | 이유와 대체 증거 |
|---|---|
| U `operatorSeedLoginId`, `operatorSeedPasswordPolicy`, `operatorSeedTotpSecret` (D9 UNIT004~006, 3개) | 폐기할 `validate_operator_seed`의 형식 계약이다. 더는 읽지 않는 값의 형식을 검증하는 대신 UNIT-001·INT-003으로 미보관·미조회 검증. |
| I `operatorSeedCredentialFailuresPreservePublishedPair`, `operatorTotpFailuresPreservePublishedPair` (INT015~016, 2개) | 시드 누락 시 배포 실패라는 기대가 뒤집힌다. INT-003은 실제 누락/거부 상태에서 두 전달 경로의 성공을 요구한다. |

**남긴다:** B의 활성 binding·오타 음성 대조, 앱의 `OperatorSeedRunnerTest`·`OperatorSeedServiceTest`·OTP 등록/로그인 시험, 배포의 `operatorOtpFailuresPreservePublishedPair`(INT014). 공유 helper에서 폐기 입력 의존만 제거한다. 기존 D9 UNIT007·INT001 등의 옛 게시 기대는 삭제가 아니라 확장 대상이다.

## 실행·분담·판정

승인 후 U/B, I(TF-002 표준 라이브러리 부분), T/M/F(TF-002 mock 부분) 세 묶음은 **파일별 단일 소유자**로 병렬 작성한다. H는 합성 결과 후 사람이 순서대로 인수한다. fixture는 사례별 임시 디렉터리·가짜 SSM/ECR·기존 Compose·분리된 Terraform 데이터 디렉터리를 쓰고 임시 파일/로그를 정리한다. 실제 자격증명·AWS 접근은 자동 시험에 사용하지 않는다. 결함 (a)~(f)의 독립 검증은 각각 UNIT-001, INT-001, INT-004, INT-002, INT-003, TF-002가 대응한다. 승인 뒤 격리 사본에서 하나씩 넣어 **지정 단언이 실패하고 원복 후 통과**함을 기록한다. 컴파일/환경 오류는 검출 증거가 아니다.

```bash
./gradlew test --tests '*PushSecretEncodingTest' --tests '*OperatorSeed*Test'
./gradlew integrationTest --tests '*PushSecretDeploymentIntegrationTest' --tests '*OperatorOtpIntegrationTest'
```

`harness-policy.yml:test`는 Java 21, Python 3.13·PyYAML, Terraform 1.17.1로 `./gradlew check --profile`을 실행한다. 기존 I의 Compose 실행 가능 여부 확인과 `terraform console` 경로는 유지한다. Gradle에 `python-hcl2`, TFLint, Checkov를 설치하지 않는다. 아래 mock 시험은 승인 뒤 별도 인프라 검증 환경에서 실행한다. `infrastructure-static.yml`의 fmt/init/validate는 `terraform test` 실행 증거가 아니다.

```bash
set -e
terraform fmt -check -recursive infra
for dir in infra/environments/dev/test-server infra/modules/app-server; do
  terraform -chdir="$dir" init -backend=false -input=false -lockfile=readonly
  terraform -chdir="$dir" validate
  terraform -chdir="$dir" test
done
```

두 디렉터리의 전체 `test`에 T와 M의 run이 포함된다. TFLint·Checkov는 기존 infra lint/policy 환경에서, 아래 Python 세 명령은 기존 `infrastructure-static.yml`의 guard 의존성이 설치된 safety 환경에서 실행한다.

```bash
python scripts/test-infra-approvals.py
python scripts/test-infra-apply-target.py
python scripts/test-infrastructure-apply-logs.py
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

위 명령과 저장소의 Checkov·전체 인프라 CI를 실행한다. 보호 workflow diff는 승인된 입력 3줄만인지 독립 확인한다. 기존 JUnit 헤더 출처를 보존하고 새 `@DisplayName`·계획 ID·생성 시각을 남긴다. 결함이 재현되면 FAIL, 필수 도구·파서·현장 권한/승인이 없으면 해당 항목 BLOCKED. mock·부분 통과를 현장 PASS로 대체하지 않는다. 결과 보고서는 자동 결과와 사람 인수의 일시·건수·판정만 분리해 기록한다.

**사람 결정:** 지금은 이 15개 시나리오와 옛 배포 시험 5개 폐기 범위의 승인 여부. 실제 작업 창 날짜·중단 담당자·종료 시각은 PR 준비 뒤 지정한다. 이미 승인된 설계·workflow 범위·#440은 재결정 대상이 아니다.
