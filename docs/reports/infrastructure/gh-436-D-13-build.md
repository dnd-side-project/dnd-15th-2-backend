# 인프라 빌드 보고서: D-13 — test-server 운영자 시드 종료

> 2026-12-24 KST · Issue `#436` · 계약 `TASK.md` · [D-13 개정 1](gh-436-D-13.md)
> 브랜치 `infra/gh-436-operator-seed-deactivation` · 기준 `cbd670a8` 위 미커밋 변경

**상태: 로컬 인프라 검증 PASS / 실제 plan·적용·인수 BLOCKED.**

## 구현 및 변경 범위

| 파일 | 구현 |
| --- | --- |
| `infra/modules/app-server/user_data.sh.tftpl` | 부팅·배포의 시드 입력 제거와 `ENABLED=false`. 기존 dotenv 파서로 폐기 키 7종을 제거하고 staged `.env`와 effective app에서 부재를 확인한다. 기존 effective app에 폐기 키가 있으면 health 후 `previous` → `pending` 정리 분기를 사용한다. |
| `infra/modules/app-server/{main,variables}.tf` | 부팅 템플릿·모듈의 폐기 인자 제거. 인스턴스 정책의 설정된 입력은 승인 목록 12개를 받는다. |
| `infra/environments/dev/test-server/{main,variables,outputs}.tf` | 시드 SSM 3종 선언·변수·출력·IAM 목록 항목 제거. OTP 암호화 key ID·key, 쓰기 표식 2 및 삭제 보호 유지. |
| `.github/workflows/infrastructure-apply.yml` | 승인된 시드 입력 3줄만 삭제. 나머지 내용은 기준 커밋과 바이트 일치. |
| `infra/environments/dev/test-server/README.md` | OPS-001~003, 값 비노출 검사, 실패 지점별 정리·복구, 시드 없는 OTP 분실 대응. |
| 양쪽 Terraform 시험 4개, Java 단위 2개·통합 1개 | 승인된 시나리오를 반영하고 옛 배포 시험 5개만 제거했다. [시험 보고서](../tests/gh-436-TEST-PLAN-GH-436-SEED-OFF.md)에 목록과 결과를 기록한다. |

앱 시드 기능, DB·마이그레이션, 승인 게이트, `TASK.md`, 승인 설계·시험 계획, `.harness-local`은
수정하지 않았다. 자동 전진 복구, 슬롯 전체 분류, 인수 후 구 세트 자동 거부는 추가하지 않았다.

## 실행한 검증

| 명령 | 결과 |
| --- | --- |
| `terraform fmt -check -recursive infra` | PASS |
| `terraform -chdir=<dir> init -backend=false -input=false` / `validate` | PASS 6/6. 대상은 `infra/bootstrap`, `infra/environments/dev/{storage,test-server}`, `infra/modules/{app-server,network,s3-private-bucket}`. 변경 대상 두 디렉터리에는 `-lockfile=readonly`를 사용했다. 실제 backend 미사용. |
| 두 변경 디렉터리의 `terraform -chdir=<dir> test` | PASS: `dev/test-server` 18개, `app-server` 7개. 최종 런타임 사본에서도 동일. |
| `tflint --chdir=<dir>` | PASS 6/6. 위 여섯 디렉터리. |
| `checkov --directory infra --framework terraform --skip-check CKV_AWS_144,CKV2_AWS_62,CKV_AWS_145 --compact --quiet` | PASS (exit 0). 기존 CI 예외만 사용했다. |
| `python scripts/preflight.py` / `python scripts/validate-workflows.py` | PASS. 워크플로 바이트 대조도 별도로 통과했다. |
| `python scripts/test-infra-approvals.py` / `python scripts/test-infra-apply-target.py` / `python scripts/test-infrastructure-apply-logs.py` | CI 의존성 환경에서 PASS 9/8/9개. 최초 환경의 target guard 실패는 아래 참조. |
| 합성 `terraform console`에서 `base64gzip(templatefile(...))` | PASS, 압축 후 9,666바이트(한도 16,384). 실제 backend나 파라미터 미사용. |
| README 상태 검사 합성 실행 | PASS 10/10. SSM·Docker 명령을 대체한 합성 응답과 임시 파일로 판정만 확인했다. |
| README Shell 코드 블록 `bash -n` | PASS 2/2. AWS CLI 명령은 구문만 검사했다. |
| `./harness check` / `npm run hooks:validate` / `git diff --check` | PASS |
| `./harness pr-ready --project-tests` | PASS, 마지막에 1회, exit 0. Gradle `check` 성공. 별도 worktree가 체크아웃한 로컬 `main` 갱신은 거절됐지만 현재 브랜치가 `origin/main`과 일치해 게이트를 통과했다. |

최초 target guard는 로컬 Python에 `python-hcl2`가 없어 실패했다. 별도 `origin/main` worktree에서도
같은 실패가 재현됐다. Python 3.13에 저장소의 해시 고정 의존성을 격리 설치한 후 양쪽의 target guard가 통과했다.
저장소 파일이나 CI 의존성 정의는 변경하지 않았다.

별도 검토자는 퇴역 동작 3개, IAM 12개와 OTP 보호, 보호 workflow 3줄 및 운영 절차의 정적 범위를 확인했다.
검토 당시 이 보고서와 시험 보고서가 아직 없어 최종 증거 게이트를 보류했으며, 구현 차단 결함은 보고하지 않았다.
이는 PR, plan, apply 승인이 아니다.

```text
terraform_version: 1.17.1
tflint_version: 0.64.0
checkov_version: 3.3.9
provider_lock_sha256:
  dev/test-server: cae430f2d73b5801824589bbbaa93699ccbc93f57e2b150e959903f4a391713b
  app-server: 22d2f1d8361a9fed31e855021ba7d7ee2659a3fe11c95399221682078632978b
plan_sha256 / state_serial / actual_resource_changes: BLOCKED
```

## 위험 및 사람 인수

- **CRITICAL:** 시드 SSM 세 파라미터의 삭제는 되돌릴 수 없다. 생성/변경/삭제/교체 `0/1/3/0`은
  설계상 허용 목록이지 실측 결과가 아니다. 고정비 증가 없음은 설계 가정이며 실제 비용은 측정하지 않았다.
- **BLOCKED:** 실제 plan·State 차이, apply, OPS-001~003(실제 배포·로그인·권한·보관·삭제),
  GitHub Actions 실행은 이 세션에서 확인하지 않았다. 인프라 정적 CI의 검사 명령만 로컬에서 실행했다.
- 작업 창·중단 담당자·종료 시각을 정한 뒤, 기존 운영자의 로그인 선인수와 보호 workflow 별도 승인을 거친다.
  옛 세트 복구는 인수 전 통제된 비상 복구에 한정한다. 인수 후에는 확인된 깨끗한 세트 또는 수정 PR을 쓴다.
  노출된 OTP 원본은 시드 입력을 삭제해도 폐기되지 않으며, 시드 없는 재등록은 #440 범위다.
- 실제 서버·AWS·backend 접근, 비밀값 조회·생성, Terraform plan·apply, 커밋·푸시·PR·이슈 쓰기는 하지 않았다.
- 적용 계획과 다른 런타임·리소스 변경은 없다. 인프라 빌드 Skill의 `infra-build` 서브커맨드는 현재 하네스에
  없으므로(`./harness --help`에서 확인), 승인 파일 직접 구현과 위 개별 검증으로 실행했다.
