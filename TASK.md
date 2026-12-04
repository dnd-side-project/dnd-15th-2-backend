# GitHub Issue #400 Task Contract

> Generated at: `2026-12-04T14:35:12+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `test-server 운영자 OTP key와 시드 TOTP secret SSM 주입`
- GitHub Issue: `#400`
- Branch: `infra/gh-400-dev-operator-otp-ssm`
- Base branch: `main`

## Objective

- #377(PR #397)이 dev 프로필에서 요구하는 운영자 TOTP secret 암호화 key와, test-server에서 운영자를 만들고 OTP를 등록하는 시드 값을 컨테이너에 주입하는 경로를 추가한다. #390(D-6)의 좌표 key 주입 경로를 따른다.
- DESIGN-ID: `D-9` (D-7은 #394 HTTPS, D-8은 #396 백신이 쓴다)
- Design report: `docs/reports/infrastructure/gh-400-D-9.md`
- Design status: `APPROVED_FOR_BUILD` — @tkv00, 2026-12-04, rev 3 추천안(H-1~H-9).
- 승인 증거: `https://github.com/dnd-side-project/dnd-15th-2-backend/issues/400#issuecomment-7402762169`
- Test plan: `docs/test-plans/gh-400-TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY.md` — `APPROVED`, @tkv00, 2026-12-04, https://github.com/dnd-side-project/dnd-15th-2-backend/issues/400#issuecomment-7402822429
- 확인된 사실(2026-12-04):
  - PR #397의 `application-dev.yml`은 `QELLO_OPERATOR_OTP_CURRENT_KEY_ID`, `QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64`를 기본값 없이 요구하고, `QELLO_OPERATOR_OTP_PREVIOUS_KEY_ID`, `QELLO_OPERATOR_OTP_PREVIOUS_KEY_BASE64`는 빈 값을 허용한다(ADR-0010 D2).
  - `OperatorSeedRunner`는 `qello.auth.operator-seed.enabled=true`일 때만 동작하고, 시드가 켜져 있으면 `totp-secret`(Base32, 160비트 이상)이 없거나 틀릴 때 기동에 실패한다. 이미 있는 운영자에게는 secret이 비어 있을 때만 등록한다(ADR-0010 D1).
  - test-server 배포 템플릿(`user_data.sh.tftpl`)에는 현재 `qello.auth.operator-seed.*` 환경변수가 없다. 시드가 꺼져 있어 OTP 등록 경로가 없다.
  - D-5·D-6은 SSM SecureString + `value_wo`, `ssm_parameter_arns`로 한정한 EC2 role과 허용 목록 밖 Deny, 배포 SSM 명령에서 `.env` 갱신, `infrastructure-apply.yml` TF_VAR binding을 사용했다.
- 결정(2026-12-04, @tkv00): 유형 인프라, Priority P0. 범위는 OTP key ring 2개 + 시드 활성화(login ID·비밀번호·TOTP secret을 SecureString으로 주입). 비밀이 아닌 시드 값의 주입 방식과 previous key 슬롯은 설계에서 정한다.
- 승인된 설계(rev 3): 이번 PR은 시드 비밀을 주입하되 `QELLO_AUTH_OPERATOR_SEED_ENABLED=false`. 시드 활성화는 #397 배포와 test-server HTTPS(#394) 적용 뒤 후속 PR로 한다.

## Scope

- D-9 Infrastructure Design Report 작성(`/harness-infra-design`). 독립 보안·비용 검토 결과를 구분해 통합한다.
- 승인된 D-9 §9 구현 파일:
  1. `infra/environments/dev/test-server/main.tf`
  2. `infra/environments/dev/test-server/variables.tf`
  3. `infra/environments/dev/test-server/outputs.tf`
  4. `infra/environments/dev/test-server/README.md`
  5. `infra/modules/app-server/variables.tf`
  6. `infra/modules/app-server/main.tf`
  7. `infra/modules/app-server/user_data.sh.tftpl`
  8. `.github/workflows/infrastructure-apply.yml` (TF_VAR binding 5줄만)
  9. `src/test/java/com/dnd/qello/infrastructure/PushSecretEncodingTest.java` (테스트 계획 승인 후)
  10. `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java` (테스트 계획 승인 후)
  11. binding 단위 테스트 1개, `src/test/java/com/dnd/qello/auth/config/` 아래 새 파일 (테스트 계획 승인 후)
- 추가 승인(@tkv00, 2026-12-04, https://github.com/dnd-side-project/dnd-15th-2-backend/issues/400#issuecomment-7403034409): `infra/modules/app-server/tests/antivirus.tftest.hcl`의 `variables` 블록에 합성 파라미터 이름 5줄만 추가한다. run·assert 변경 없음.
- H-7 담당: 발급·병합 동결 @Byuntil, 복구본 보관 @tkv00, TOTP 등록 운영자·후속 Issue @tkv00. 회전 재검토일 2027-06-04.
- H-9 후속 Issue(이번 PR 범위 밖): 시드 2단계 활성화, 3단계 비활성화·비밀 제거, OTP secret DB 재등록 절차, apply workflow action SHA 고정·step env 축소.

## Explicit exclusions

- 운영(prod) key·시드 주입, key 자동 회전, TOTP secret 분실 복구 절차, 애플리케이션 코드 변경.
- 설계 승인 전 Terraform 구현.
- terraform apply·State 명령·AWS 리소스 직접 변경. 실제 key·secret 생성과 등록은 secret owner가 한다.
- `.github/workflows/*apply*` 변경은 설계 승인에 명시된 TF_VAR binding 외에는 하지 않는다.
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `TASK.md`, 범위 | @tkv00 | 사람의 범위 승인 |
| D-9 설계 보고서 | 설계 오케스트레이터 | 독립 보안·비용 검토 후 사람의 설계 승인 |
| D-9 구현 파일 | 실행 에이전트 | 정적 검사 후 독립 검증, PR에서 작성자가 아닌 `@Byuntil` 리뷰 |
| key·secret 발급, 보호된 입력, plan·apply | 사람 | PR·Environment 게이트 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 출력은 `TASK.md`(task-init) 하나였다.
- `gh`와 `harness`는 `env -u SSL_CERT_FILE -u SSL_CERT_DIR`로 시스템 CA를 사용한다.
- #394(HTTPS, 미병합)가 같은 test-server·app-server 파일을 고친다. 먼저 병합되는 쪽 기준으로 rebase한다.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
terraform fmt -check -recursive
terraform init -backend=false
terraform validate
```

## Completion criteria

- D-9 설계가 `APPROVED_FOR_BUILD`이고 사람 승인 증거가 있다.
- 새 파라미터가 모두 `SecureString`이고 `value_wo`로 넣어 State에 값이 남지 않는다.
- EC2 role의 SSM·KMS 범위가 기존 파라미터와 새 파라미터로만 한정된다.
- Terraform 정적 검사와 구성된 검사(TFLint, Checkov 등)가 통과한다.
- 배포 fixture 테스트에서 새 환경변수가 `.env`와 compose `environment`에 매핑되고, 형식 오류에서 배포가 멈추고, 값이 출력되지 않는다.
- PR까지 만든다. plan은 사람이 승인된 Plan 환경에서 실행하고, apply와 배포는 보호된 workflow만 한다.
