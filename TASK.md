# GitHub Issue #393 Task Contract

> Generated at: `2026-12-04T02:59:37+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `위치정보시스템 서버 백신 설치·운영과 관리자 PC 백신 절차`
- GitHub Issue: `#393`
- Branch: `infra/gh-393-server-antivirus`
- Base branch: `main`
- DESIGN-ID: `D-8` (`docs/reports/infrastructure/gh-393-D-8.md`)
- Design status: `APPROVED_FOR_BUILD` — 승인자 @tkv00, 2026-12-04, `https://github.com/dnd-side-project/dnd-15th-2-backend/issues/393#issuecomment-7387936740`

## Objective

- 위치기반서비스사업 신고서 관리지침 8장·첨부 2 ④(보안 프로그램 설치·운영)를 충족한다.
- 확인된 사실(2026-12-04):
  - dev test-server는 EC2 `t3.small`(x86_64, 2 GiB), Amazon Linux 2023이다. SSM Session Manager로만 접속하고 아웃바운드는 TCP 443만 허용한다.
  - 서버에 백신이 없다. 운영 환경(C7)은 없다.
  - AL2023 기본 `clamav`는 0.103.12(EOL)다. ClamAV는 0.105 이하 버전의 시그니처 다운로드를 차단한다. `clamav1.4`(LTS, EOL 2027-08-15, DB 다운로드 2028-08-15까지)가 AL2023 저장소에 있다.
  - `user_data`는 `ignore_changes` 대상이라 기존 인스턴스에 다시 실행되지 않는다.
  - infra-apply·infra-plan 역할에는 SSM 문서·association 권한이 없다.
- 결정(2026-12-04, 사용자 답변, Issue #393 생성 시):
  - Priority P0, Status In Progress, Sprint 미지정(활성 iteration 없음).
  - 서버 백신은 ClamAV 1.4만 쓴다. GuardDuty Malware Protection은 쓰지 않는다.
  - 대상은 dev test-server. 운영 환경(C7) 구축 때 적용할 체크리스트를 설계에 남긴다.
  - 기존 서버 적용 경로는 SSM State Manager(Terraform `aws_ssm_document` + `aws_ssm_association`)다. bootstrap 역할 권한 추가가 따른다.
- 결정(2026-12-04, D-8 승인): H-1~H-6 추천안대로. 운영·예외 소유 @tkv00, 감염 대응 승인 @Byuntil, 관리자 PC macOS 2대.

## Scope

- 설계 보고서 D-8(`docs/reports/infrastructure/gh-393-D-8.md`).
- 승인 후: `infra/modules/app-server`에 ClamAV 설치·업데이트·정기 검사를 구성하는 SSM 문서와 association.
- 승인 후: `infra/bootstrap`의 infra-apply·infra-plan 역할에 이 문서·association 관리 권한.
- 관리자 PC 백신 운영 절차와 서버 백신 운영 Runbook(`docs/security/`).
- apply 후 캡처할 화면과 신고서 "보안소프트웨어 운영 현황" 값 정리.

## Explicit exclusions

- GuardDuty, 상용 백신, 인스턴스 타입 변경.
- 운영 환경(C7) 구축과 적용.
- 관리자 PC에 직접 설치.
- `user_data.sh.tftpl` 변경(설계에서 필요성을 다시 판단하기 전까지).
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `TASK.md`, 범위 | 사람(@tkv00, @Byuntil) | 사람의 범위 승인 |
| 설계 보고서 D-8 | 설계 에이전트 | 사람의 `APPROVED_FOR_BUILD` 승인 |
| Terraform·운영 문서 | 실행 에이전트 | PR에서 작성자가 아닌 백엔드 한 명 승인 |
| bootstrap apply | 사람(로컬 자격 증명) | 설계 승인과 PR 승인 후 |
| test-server apply | 보호된 `infrastructure-apply` workflow | Environment 승인 |

## Implementation file ownership

승인자 @tkv00, 2026-12-04(D-8 §9, 위 승인 댓글). 이 목록 밖 파일은 수정하지 않는다.

| 구분 | 파일 | 용도 |
| --- | --- | --- |
| 신규 | `infra/modules/app-server/antivirus.tf` | `aws_ssm_document`, `aws_ssm_association` |
| 신규 | `infra/modules/app-server/antivirus/configure.sh` | 호스트 구성 스크립트 |
| 신규 | `infra/modules/app-server/tests/antivirus.tftest.hcl` | targets 고정 검사(Terraform 버전이 지원할 때만) |
| 수정 | `infra/modules/app-server/variables.tf`, `outputs.tf` | `enable_antivirus`, 출력 |
| 수정 | `infra/environments/dev/test-server/outputs.tf`, `README.md` | 출력 전달, 증빙 절차 |
| 수정 | `infra/bootstrap/oidc.tf`, `infra/bootstrap/deployer.tf` | D-8 §5.2·§5.3 권한 |
| 신규 | `docs/security/antivirus-operations.md` | 운영 절차 |
| 신규 | `docs/reports/infrastructure/gh-393-D-8-build.md` | 구현·검증 보고 |
| 수정 | `TASK.md`, `docs/reports/infrastructure/gh-393-D-8.md` | 승인·결과 반영 |

수정하지 않는다: `user_data.sh.tftpl`, `infra/modules/app-server/main.tf`, `.github/workflows/**`, `CLAUDE.md`, `AGENTS.md`, `.claude/**`, `agents/**`.

## Existing user-owned changes

- 작업 시작 시 `git status --short` 출력은 비어 있었다(task-init 전).
- `gh`와 `harness`는 `env -u SSL_CERT_FILE -u SSL_CERT_DIR`로 시스템 CA를 사용한다.
- HTTPS 작업 세션이 `infra/modules/app-server`를 동시에 바꿀 수 있다. 같은 파일을 고치면 PR에 충돌 가능성을 적는다.

## Validation

```bash
./harness check
terraform fmt -check -recursive infra
terraform -chdir=infra/modules/app-server init -backend=false && terraform -chdir=infra/modules/app-server validate
terraform -chdir=infra/environments/dev/test-server init -backend=false && terraform -chdir=infra/environments/dev/test-server validate
terraform -chdir=infra/bootstrap init -backend=false && terraform -chdir=infra/bootstrap validate
tflint, checkov (infrastructure-static workflow와 같은 버전)
bash -n, shellcheck (호스트 스크립트)
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- D-8이 사람 승인(`APPROVED_FOR_BUILD`)을 받았다.
- 승인된 파일 범위의 Terraform 변경이 `infrastructure-static`을 통과한 PR로 올라왔다(병합·apply 제외).
- ClamAV 1.4 설치, 시그니처 자동 업데이트(일 1회 이상), 일일 검사, 결과 로그가 코드로 관리된다.
- 관리자 PC 백신 운영 절차 문서가 `docs/security/`에 있다.
- 최종 보고에 운영 현황표 값과 apply 후 캡처할 화면이 있다.
