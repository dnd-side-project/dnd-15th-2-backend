# Infrastructure Build Report: D-7 (1단계)

> Created at: `2026-12-04`
> GitHub Issue: `#394`
> DESIGN-ID: `D-7`
> Branch: `infra/gh-394-test-server-https`
> Baseline commit: `7e66c4f9`
> Rebased onto: `085d8644` (#397 운영자 TOTP, #401 운영자 OTP key·시드 비밀 SSM 주입, #402 배포 테스트 안정화 병합 뒤, 2026-12-04). #402는 테스트 파일만 바꿔 Terraform 재검증 결과는 `e874557b` 기준과 같다
> 범위: 설계 §9의 1단계(443·SSM·IAM·Caddy·앱 설정·문서). 2단계는 구현하지 않았다.
> Status: 로컬 정적 검증 PASS. Caddyfile 실행 검증, 고정 Compose 버전 검증, 사람 plan·실환경 확인은 미실행.

## 0. 최종 상태 (AGENTS.md §11)

```yaml
status: BLOCKED   # 구현과 필수 정적 검사는 완료. 미실행 검증이 남았다.
local_validation_status: PASS
issue_number: 394
design_id: D-7
changed_files:
  - infra/modules/app-server/main.tf
  - infra/modules/app-server/variables.tf
  - infra/modules/app-server/user_data.sh.tftpl
  - infra/environments/dev/test-server/main.tf
  - infra/environments/dev/test-server/variables.tf
  - infra/environments/dev/test-server/terraform.tfvars.example
  - infra/environments/dev/test-server/README.md
  - .github/workflows/infrastructure-apply.yml   # TF_VAR_tls_domain 한 줄
  - src/main/resources/application-dev.yml
  - docs/product/AUTH_DESIGN.md
  - docs/reports/infrastructure/gh-394-D-7-build.md
terraform_version: 1.15.8 (로컬)
provider_lock_sha256: cae430f2d73b5801824589bbbaa93699ccbc93f57e2b150e959903f4a391713b  # test-server root, 변경 없음
plan_sha256: NOT_GENERATED
created_resources: NOT_PLANNED (설계 예상: SSM 1, 443 rule 1)
updated_resources: NOT_PLANNED (설계 예상: 인스턴스 Role 정책 in-place 1)
replaced_resources: NOT_PLANNED (설계 목표 0)
deleted_resources: NOT_PLANNED (설계 목표 0)
```

## 1. 설계 요구사항 추적표

| 설계 절 | 요구사항 | 구현 위치 |
| --- | --- | --- |
| §2 Network, §9 main.tf | 443/tcp `0.0.0.0/0` 인바운드 추가, CIDR 축소 시 TLS-ALPN-01 갱신 실패 주석, 8080 규칙 유지 | `modules/app-server/main.tf` `aws_vpc_security_group_ingress_rule.https` |
| §2 Security, R-7 | SG description 유지(ForceNew), 현재 의미와 다르다는 주석 | `modules/app-server/main.tf` SG 위 주석, description 문자열 불변 |
| §9 main.tf | templatefile 인자 1개 | `tls_domain_parameter_name` |
| §9 variables.tf | `tls_domain_parameter_name` 추가, `ssm_parameter_arns` "10개" | `modules/app-server/variables.tf` (`allowed_ingress_cidr` 설명에 443 미적용 명시) |
| §2 도메인 주입, H-2 | `tls_domain`(기본값 없음, sensitive, ephemeral, validation) → SSM → runtime | `test-server/variables.tf`, `test-server/main.tf` `aws_ssm_parameter.tls_domain`, 이름 전달 |
| §5 IAM | ARN 목록 10개. Allow/Deny 구조 재사용 | `test-server/main.tf` `ssm_parameter_arns`(module 정책은 변경 없음) |
| §2 도메인 조회·검증, SEC-R-05 | app의 `RUNTIME_KEYS`와 분리 조회, 소문자 LDH·점 1개 이상·253/63자·와일드카드/IP/공백/중괄호/제어문자 거부 | runtime `validate_domain`, `ssm_value`, secrets 단계. 부팅은 settings의 `tls_domain_parameter`, workflow는 `prefix + "/tls-domain"` |
| SEC-R2-04 | 조회 실패는 publish 전 실패 | secrets 단계에서 조회·검증(시뮬레이션으로 확인) |
| §2 Deployment, SEC-R-02 | TLS 파일을 rollback 세트와 분리, 정상 배포는 재생성, rollback은 SSM 미조회·기존 `tls.env` 재사용 | `tls_files`, `stage_tls`, `publish_tls`, `stored_domain`. `compose()`·`effective()`가 `tls` 위치를 받음 |
| §2 compose.tls.yaml | caddy(이미지 고정, 443 하나, env_file, 볼륨, edge 고정 IP, 로그 10m×3, restart), app `default`·`edge`, edge 고정 subnet | `tls_files()["compose.tls.yaml"]`. subnet `10.255.250.0/29`, caddy `10.255.250.2` |
| §2 Caddyfile | `admin off`, `key_type p256`, `auto_https disable_redirects`, h1 h2, TLS 1.2/1.3, acme issuer 하나(LE production, HTTP challenge 비활성), `reverse_proxy app:8080`, `trusted_proxies`·접근 로그 없음 | `CADDYFILE` 상수 |
| SEC-R2-01, SEC-R3-01 | app 커밋 후 별도 `tls` 단계, `up -d --no-deps caddy`, CA 검증 curl 5초×36회, 새로 만들어지지 않았고 첫 probe 실패 시 restart 1회, 실패 시 1 반환·커밋 유지 | `start_tls`, `deploy()` 말미. `pending.json`은 그 전에 삭제 |
| §2 | pull 단계 caddy pull, `/data/caddy` root 0700, 출력에 도메인 미출력 | `pull app caddy`, `start_tls`, 단계명만 출력 |
| §2 effective 검증 | caddy image·ports·networks(ip)·volumes·environment, app networks, edge 네트워크, db 불변(기존 비교 유지) | `verify_tls`와 기존 `db` 비교 |
| §9, H-2 | `TF_VAR_tls_domain: ${{ secrets.TF_VAR_TLS_DOMAIN }}` 한 줄 | `.github/workflows/infrastructure-apply.yml` |
| §2 클라이언트 주소, H-8 | `forward-headers-strategy: native`, `internal-proxies`를 Caddy 고정 주소 하나의 anchored 정규식으로, 쿠키 `secure` 불변 | `application-dev.yml` |
| §9 AUTH_DESIGN | 8.2절의 프록시 없음 서술을 dev 구성으로 갱신 | `docs/product/AUTH_DESIGN.md` 최소 수정 |
| §9 README, §10 | DNS·CAA, secret, 적용 순서, 확인 절차 링크, 월간 점검, 롤백 | `test-server/README.md` HTTPS 절 |

## 2. 설계 대비 변경

| 항목 | 설계 | 구현 | 이유 |
| --- | --- | --- | --- |
| `tls-domain` 파라미터 타입 | `String`, `tier = "Standard"` | `SecureString`, `key_id = "alias/aws/ssm"`, `tier = "Standard"`, `value_wo`/`value_wo_version` | CKV2_AWS_34(SSM 암호화)를 suppression 없이 통과하려고 기존 파라미터와 같은 패턴으로 맞췄다. 사람이 승인했고 설계 D-7 §5·§9·H-2를 갱신했다(@tkv00, 2026-12-04). 월 비용은 변하지 않는다. 설계 §5의 "String이라 KMS 권한이 바뀌지 않는다"는 이 파라미터에는 해당하지 않는다. 기존 `kms:Decrypt` 조건이 ARN 목록과 함께 10개로 확장되어 이 파라미터의 복호화도 허용된다(키는 같은 `alias/aws/ssm`, 새 IAM statement 없음) |
| env_file 경로 | 설계에 없음 | `compose.tls.yaml`의 `env_file`을 위치별 절대 경로로 생성한다 | Compose는 상대 경로를 `--project-directory`(`/opt/qello`) 기준으로 해석한다. 상대 경로면 staging 검증이 아직 없는 `/opt/qello/tls.env`를 찾거나 이전 파일을 읽는다. 로컬 Compose 2.37.1에서 확인했다. config 출력은 env_file을 `environment`로 풀어 쓰므로 staged와 게시 후 effective가 같다 |
| rollback 시 `tls.env` 없음 | 설계에 명시 없음 | TLS를 적용한 적 없는 호스트의 rollback은 TLS 단계를 `runtime tls SKIPPED`로 건너뛰고 app만 복원한다 | rollback 실패를 막으려는 선택이다. 사람이 승인했다(H-9, 2026-12-04) |
| edge 네트워크 동적 할당 풀 | 설계에 명시 없음(subnet만) | `ipam.config`에 `ip_range: 10.255.250.4/30`을 추가하고 subnet `/29`는 유지. `verify_tls`의 ipam 비교도 갱신 | 독립 검증 F-1(HIGH): app이 Caddy보다 먼저 새 edge 네트워크에 붙어 Docker가 동적 할당으로 첫 주소 `.2`를 주면 Caddy의 고정 주소와 충돌해 기동이 실패할 수 있다. 동적 풀을 `.4-.6`으로 제한해 게이트웨이 `.1`과 Caddy `.2`를 풀 밖에 둔다. Caddy 주소는 불변이라 `application-dev.yml` 정규식은 그대로다 |
| `allowed_ingress_cidr` 설명 | 설계 §9에 "설명 갱신" | "443 인바운드에는 적용되지 않는다" 한 문장 추가 | 설계 목록에 포함된 갱신이다. `app_port` 설명은 1단계에서 여전히 사실이라 바꾸지 않았다 |
| SSM 조회 목록 개수 | 9개 → 10개 | 14개 → 15개 | 설계 이후 #401(D-9)이 운영자 OTP key 2개·시드 비밀 3개를 같은 목록에 먼저 넣었다. `tls-domain` 1개를 더하는 변경과 IAM in-place 1건이라는 성격은 같다. rebase에서 양쪽 항목을 모두 유지했고 module 설명·README 개수를 15개로 맞췄다. 설계 본문의 "9개에서 10개"는 승인 당시 기준이라 고치지 않았다 |
| runtime 조회 순서 | `tls-domain`을 app 키 묶음과 분리해 먼저 조회 | 같음. app 키 묶음은 #401의 `PARAMETER_KEYS`(push 5, 좌표 2, 운영자 5)와 시드 상수 5개로 바뀌었다 | `tls-domain`은 여전히 `PARAMETER_KEYS`·`RUNTIME_KEYS`·`.env`에 들어가지 않는다. UNIT-002 기대값을 병합 뒤 키 묶음으로 갱신했다 |

## 3. Caddy 이미지 고정 근거

레지스트리 API(`public.ecr.aws` 익명 토큰)로 2026-12-04에 조회했다.

- 이미지: `public.ecr.aws/docker/library/caddy:2.11.9@sha256:4851e54a46b206517c574821bb5cc67f170d2156041e9fbc4c9193b45e84a75b`
- 태그 목록에서 `X.Y.Z` 형식의 2.x 중 가장 높은 값이 2.11.9이고 `latest`·`2`·`2.11`·`2.11.9` 태그의 인덱스 본문 SHA-256이 모두 같은 값이다. 이 값은 digest로 요청한 매니페스트의 SHA-256과도 일치한다.
- 인덱스(`application/vnd.oci.image.index.v1+json`)에 `linux/amd64`가 포함된다(arm, arm64, ppc64le, riscv64, s390x, windows 포함).
- 상류 릴리스: GitHub API 기준 `v2.11.9`가 최신 정식 릴리스이고 prerelease가 아니다(published 2026-11-05).
- 응답에 `Docker-Content-Digest` 헤더가 없어 digest는 본문 SHA-256으로 확인했다.

## 4. 실행한 검증

| 명령/검사 | 결과 |
| --- | --- |
| `terraform fmt -check -recursive infra` | PASS, exit 0 |
| `terraform init -backend=false` 및 `terraform validate` (`dev/test-server`, `modules/app-server`) | PASS. Backend와 AWS 접근 없음. lockfile 변경 없음 |
| `tflint --chdir=<dir>` v0.64.0 (infra의 여섯 Terraform 디렉터리 전체) | PASS, 출력·finding 없음 |
| Checkov 3.3.9 (`--framework terraform`, CI와 같은 `--skip-check CKV_AWS_144,CKV2_AWS_62,CKV_AWS_145`) | PASS: Passed 501, Failed 0, Skipped 9(기존 `checkov:skip` 9건). Prisma guideline 조회 SSL 오류 로그가 있었으나 검사 결과에는 영향이 없었다 |
| `tls_domain` validation 표본(15개) | 정상 3개(일반, `a.b`, punycode) 통과. 대문자, IPv4, 와일드카드, 공백, 끝 점, 연속 점, 선행·후행 하이픈, 숫자 TLD 없는 `localhost`, 64자 label, 253자 초과, 개행 포함은 모두 거부. 63자 label은 통과 |
| runtime 렌더링 | `terraform console`로 `templatefile`을 렌더링. 렌더 결과의 `QELLO RUNTIME` 블록이 템플릿 원문과 동일(workflow 추출 방식과 호환). `${`·`%{` 신규 삽입 없음 |
| runtime 문법 | 렌더된 python 전체를 `ast.parse` 통과, `bash -n` 통과 |
| user data 크기 | 렌더 25,398 B, gzip 후 8,489 B(base64 11,540자). 16 KiB 한도 이내 |
| F-1 수정 후 재검증 | 렌더(`terraform console`) 템플릿 원문과 동일, `ast.parse`·`bash -n` 통과, gzip 8,630 B(base64 11,736자). 시뮬레이션에서 실제 Compose 2.37.1 `config` 출력에 `ip_range`가 반영되고 `verify_tls`가 통과했으며 TLS 실패 경로도 그대로 동작. 실제 IP 할당(주소 충돌 해소)은 Docker daemon이 없어 BLOCKED |
| runtime 시뮬레이션(scratchpad, 저장소 밖) | 로컬 Compose 2.37.1의 실제 `config`와 가짜 `aws`·`curl`·`docker up` 사용. 부팅 fresh 배포 성공, 일반 배포 2회, `tls` 실패 시 36회 probe와 Caddy restart 정확히 1회 후 `runtime tls FAILED`, 실패 뒤 `pending.json` 없음·다음 일반 배포 성공, 11개 불량 도메인 및 파라미터 누락·64자 label이 모두 `runtime secrets FAILED`로 끝나고 `tls.env`와 `.env` 불변, rollback이 `tls-domain`을 조회하지 않고 기존 `tls.env` 유지, TLS 없는 호스트의 rollback이 `tls SKIPPED` |
| `./gradlew test --tests '*PushSecretEncodingTest'` | PASS(변경 없는 기존 단위 테스트) |
| `git diff --check` | PASS |
| `unset SSL_CERT_FILE SSL_CERT_DIR; ./harness check` | PASS("Harness checks passed.") |
| rebase(`e874557b`) 뒤 재실행 | `terraform fmt -check -recursive`, 두 디렉터리 `validate`, app-server `terraform test` 3/3, tflint 전체 디렉터리, Checkov 3.3.9(CI 옵션) Passed 527·Failed 0·Skipped 9 모두 PASS. 테스트 결과는 테스트 보고서 §3.1 |

## 5. 미실행 또는 실패한 검증

| 항목 | 상태 | 이유와 영향 |
| --- | --- | --- |
| `caddy validate` (Caddyfile) | BLOCKED | Docker daemon이 꺼져 있다. 릴리스 바이너리를 내려받아 실행하는 방법은 권한 검사에서 거부되어 시도하지 않았다. Caddyfile 지시어(`key_type`, `servers.protocols`, `issuer acme`, `disable_http_challenge`)는 문서 기준이고 실측하지 않았다. 배포 시 Caddy가 설정 오류로 기동하지 않으면 `tls` 단계가 실패한다. 후속: 고정 이미지로 `caddy validate`를 실행(테스트 계획 또는 사람) |
| 고정 Compose v2.29.7 동작 | BLOCKED | 같은 이유로 v2.29.7 바이너리를 받지 못했다. 시뮬레이션은 로컬 v2.37.1이다. env_file 경로 해석, config JSON 형태(`networks`, `ports`, `volumes`)와 `$$` 직렬화는 v2.29.7에서 확인되지 않았다. `verify_tls`는 버전 차이에 덜 민감하도록 필요한 필드만 비교한다. 후속: 기존 호스트에서 `docker compose version`과 첫 배포 결과 |
| edge 네트워크 실제 IP 할당 | BLOCKED | Docker daemon이 없어 `ip_range`가 Docker IPAM에서 의도대로 `.4-.6`만 할당하는지 확인하지 못했다. 후속: 첫 배포 후 `docker network inspect`로 app 주소가 Caddy 주소와 다른지 확인 |
| 기존 fixture 테스트 | FAIL(예상) | `PushSecretDeploymentIntegrationTest` 13개 중 12개가 `runtime secrets FAILED`로 실패한다. fixture가 `tls-domain` 파라미터와 `tls_domain_parameter`를 모르기 때문이다. 테스트 파일은 금지 범위(H-6 테스트 계획 승인 전)라 수정하지 않았다. 구현 결함이 아니라 계획된 fixture 갱신 대상이다. 같은 파일에 대해 PushSecretEncodingTest는 통과 |
| `./harness pr-ready --project-tests`, `npm run hooks:validate`, 전체 단위·통합 | 미실행 | 위 fixture 실패 때문에 통과할 수 없고, 테스트 계획 승인 후 fixture 갱신과 함께 실행한다 |
| Terraform plan | 미실행 | 승인된 Plan 환경과 자격 증명이 없다. 예상 변경은 설계 §9(생성 2, in-place 1) |
| 실환경 확인(§10), 기존 호스트 Compose 버전·`iptables`, Caddy 인증서 발급, 위조 XFF 관찰, 내장 Tomcat 클라이언트 주소 테스트 | 미실행 | apply와 배포는 AI 범위 밖. 테스트는 테스트 계획 승인 후 |
| 독립 검증 에이전트 위임 | 미실행 | 이 실행 에이전트는 위임하지 않았다. 독립 검증으로 보고하지 않는다 |

## 6. 위험과 사람의 결정

- 고위험 변경 없음: 삭제 0, 교체 0 예상. SG description을 바꾸지 않았다(R-7). 단 plan에서 SG replace가 0인지 사람이 확인해야 한다.
- 1단계 병합 직후 `application-dev.yml` 변경으로 main push 자동 배포가 돌고, apply 전이므로 `tls-domain` 조회가 publish 전에 실패한다(예상된 실패, SEC-R2-04).
- 최초 부팅(`user_data`) 중 DNS 또는 EIP가 준비되지 않으면 TLS probe가 3분 안에 실패해 부팅 스크립트의 마지막 echo가 생략된다. app은 이미 커밋되어 실행 중이다. 기존 인스턴스는 `user_data` 변경이 반영되지 않으므로 해당 없다.
- 위조 방어 전제: Docker daemon `iptables=true`와 직접 연결의 출발지 보존. 1단계 배포 전에 사람이 확인한다(D-7 §9 2번).
- Caddy 이미지 2.11.9와 digest는 보안 업데이트 시 별도 PR로 올린다(D-7 §7).
- 결정 1(H-9, 해결): TLS 미적용 호스트의 rollback은 `tls SKIPPED`로 통과시킨다. @tkv00가 2026-12-04에 승인했다.
- 결정 2(해결): `tls-domain` SecureString(`alias/aws/ssm`) 전환을 @tkv00가 2026-12-04에 승인했다. 설계 D-7에 Amendment로 기록했다.
- 결정 3(해결): `application-dev.yml` 정규식과 `user_data.sh.tftpl`의 `EDGE_CADDY`는 수동으로 맞춰야 한다. 테스트 계획 UNIT-003(`edgeProxyAddressConsistency`)이 두 값의 일치를 검증한다.
