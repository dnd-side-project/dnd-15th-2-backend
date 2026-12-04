# GitHub Issue #394 Task Contract

> Generated at: `2026-12-04T03:00:14+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `test-server 앱-서버 구간 HTTPS(TLS 1.2 이상) 적용`
- GitHub Issue: `#394`
- Branch: `infra/gh-394-test-server-https`
- Base branch: `main`
- DESIGN-ID: `D-7`
- Design report: `docs/reports/infrastructure/gh-394-D-7.md`
- Design status: `APPROVED_FOR_BUILD` — 승인자 @tkv00, 2026-12-04, H-1~H-8 추천안 승인.
  `https://github.com/dnd-side-project/dnd-15th-2-backend/issues/394#issuecomment-7387934728`
- 구현 범위: 설계 보고서 §9 파일 목록. 테스트 파일은 별도 테스트 계획 승인(H-6) 후 변경한다.
- 적용은 2단계다. 1단계(443·SSM·IAM·Caddy·앱 설정)와 2단계(8080 규칙 삭제·루프백 게시·쿠키 secure)를 별도 PR로 낸다.

## Objective

- 위치기반서비스사업 신고서에 적은 "앱-서버 간 HTTPS(TLS 1.2 이상)"를 dev test-server에 적용하고,
  app_port 평문 전체 공개 예외(`SECURITY-EXCEPTION`, #229 D-3 S-1, 만료 2026-12-31)를 닫는다.
- 운영 환경의 TLS 구성은 설계 결정까지만 기록한다.
- 확인된 사실(2026-12-04, `origin/main` `6cf8297b`):
  - test-server는 EC2 `t3.small` 1대에서 Docker Compose로 app과 PostGIS를 실행한다.
  - 보안 그룹 인바운드는 app_port 하나를 `0.0.0.0/0`로 연다. 아웃바운드는 443만 허용한다.
  - 기존 인스턴스는 `user_data`를 `ignore_changes`로 두고, 호스트 구성은 `deploy-test-server.yml`이
    템플릿의 `QELLO RUNTIME` 블록을 SSM으로 실행해 갱신한다(D-5 H-2).
  - 인프라만 바뀐 경우 배포 workflow는 자동 실행되지 않는다(`workflow_dispatch`).
- 결정(2026-12-04, 사용자):
  - 도메인은 등록을 마쳤다. 저장소·Issue·PR에는 실제 이름 대신 `<dev-api-domain>`, `<api-domain>`
    placeholder를 쓴다. test-server는 `dev-api`, 운영은 `api` 서브도메인을 쓴다.
  - 대상은 test-server 구현과 운영 TLS 설계다. 운영 인프라 구현·apply는 제외한다.
  - test-server의 HTTPS 추가 월 비용 상한은 0 USD다. DNS는 도메인 등록 기관에서 관리한다.
  - Priority P0, Status In Progress.

## Scope

- Infrastructure Design Report `D-7`: ALB+ACM / EC2 리버스 프록시+Let's Encrypt / CloudFront 비교,
  운영 TLS 설계, 보안·비용 독립 검토, apply 후 확인 절차.
- 설계 승인(`APPROVED_FOR_BUILD`) 뒤에만: 승인된 파일 목록 안의 Terraform·배포 런타임·문서 변경.

## Explicit exclusions

- 도메인 결제, DNS 레코드(A·CAA) 등록. 사람이 수행한다.
- 운영 환경 인프라 구현과 apply.
- `terraform apply`, 배포 workflow 실행, AWS CLI 변경 명령.
- 테스트 계획 승인 전 테스트 파일 변경.
- §9 목록 밖 파일 변경(필요하면 멈추고 보고).
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값, 실제 도메인·주소는 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `TASK.md`, 범위, 도메인·DNS | 사용자(@tkv00) | 사람의 범위 승인 |
| 설계 보고서 D-7 | 계획 에이전트 | 사람의 설계 승인(`APPROVED_FOR_BUILD`) |
| Terraform·런타임·테스트 | 실행 에이전트 | PR에서 작성자가 아닌 `@Byuntil` 또는 `@tkv00` 승인 |
| apply·배포 | 사람 | 보호된 `infrastructure-apply` Environment, 배포 workflow dispatch |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 출력은 비어 있었다(`./harness task-init` 전).
- 서버 백신 작업(D-8)은 `infra/modules/app-server/main.tf`, `variables.tf`, `infra/environments/dev/test-server/*`를 바꿀 예정이다.
- 서버 백신 작업 세션이 `infra/modules/app-server`(user_data 등)를 바꿀 수 있다. 같은 파일을 바꾸면
  PR에 충돌 가능성과 병합 순서를 적는다.
- `gh`와 `harness`는 `SSL_CERT_FILE`, `SSL_CERT_DIR`를 해제한 셸에서 시스템 CA로 실행한다.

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

- 설계 보고서 D-7이 `APPROVED_FOR_BUILD`이고 사람 승인 기록이 있다.
- 승인 범위의 인프라 PR이 열려 있고, apply 후 확인 절차(TLS 버전, 인증서 유효기간, 평문 포트 차단)가
  문서에 있다.
- `infrastructure-static`과 위 검증 명령이 통과한다. 실행하지 못한 검증은 PR에 이유와 함께 적는다.
