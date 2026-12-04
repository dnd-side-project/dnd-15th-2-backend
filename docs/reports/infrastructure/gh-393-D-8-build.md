# Infrastructure Build Report: D-8

> Created at: `2026-12-04`
> GitHub Issue: `#393`
> DESIGN-ID: `D-8` (`docs/reports/infrastructure/gh-393-D-8.md`)
> Branch: `infra/gh-393-server-antivirus`
> Design status: `APPROVED_FOR_BUILD` (승인 증거: Issue #393 댓글 `7387936740`)
> Status: 로컬 정적 검증 PASS, plan·IAM Simulator·apply 후 실측 미실행(BLOCKED 항목은 §5)

`harness infra-build`는 현재 CLI에 없다(`infra-design`까지만 있음). 그래서 지정 명령을 직접 실행하고 이 문서를 직접 작성했다.
이 보고서는 구현 에이전트의 자체 검사 결과이며 독립 검증을 대체하지 않는다.

## 0. 최종 상태 (AGENTS.md §11)

```yaml
status: BLOCKED
local_validation_status: PASS
issue_number: 393
task_id: GH-393
design_id: D-8
terraform_version: 1.15.8
provider_lock_sha256:
  infra/bootstrap: e856b99b1460e4b58b47bf96ef57e016a4ab21a777aea11fbdb80b12207275e7
  infra/modules/app-server: 22d2f1d8361a9fed31e855021ba7d7ee2659a3fe11c95399221682078632978b
  infra/environments/dev/test-server: cae430f2d73b5801824589bbbaa93699ccbc93f57e2b150e959903f4a391713b
plan_sha256: NOT_GENERATED
created_resources: NOT_PLANNED (설계 기대: SSM 문서 1, association 1, IAM policy 1, attachment 2)
updated_resources: NOT_PLANNED (설계 기대: infra_plan 인라인 정책 1)
replaced_resources: NOT_PLANNED (기대 0)
deleted_resources: NOT_PLANNED (기대 0)
cost_delta: D-8 §6 그대로(기대 0 USD, 범위 0 ~ 약 3.40 USD). 코드로 바뀐 비용 요인 없음
security_findings: Checkov 510 PASS / 0 FAIL / 9 기존 SKIP. 신규 skip 없음. SEC-X-01 예외가 코드 주석에 기록됨
```

BLOCKED는 구현 실패가 아니라 승인된 plan 환경이 없고 apply 후 실측이 남았다는 뜻이다.

## 1. 구현 파일과 설계 추적

| 설계 | 구현 |
| --- | --- |
| §2 SSM 문서, 입력 파라미터 없음 | `infra/modules/app-server/antivirus.tf` `aws_ssm_document.antivirus` (Command, JSON, schemaVersion 2.2, runShellScript 1단계, timeoutSeconds 3600) |
| §2·§9 association, 인스턴스 ID 고정 | 같은 파일 `aws_ssm_association.antivirus`. `targets` key `InstanceIds` 하나, 값은 `aws_instance.this.id` 하나. 변수로 노출하지 않음. `document_version = latest_version`, `cron(0 21 * * ? *)`, `apply_only_at_cron_interval=false`, `max_concurrency="1"`, `max_errors="0"`, `compliance_severity="HIGH"`, 출력 위치·태그 없음 |
| §2 호스트 구성, §4.3~4.5, §5.4, §7.2, §7.3 | `infra/modules/app-server/antivirus/configure.sh` (독립 검증 반영 후 478줄, 18,024바이트) |
| §9 `enable_antivirus` | `variables.tf`(기본 true), 두 리소스 `count`, `outputs.tf`의 문서 이름·association ID(비활성 시 null) |
| §9 출력 전달·증빙 절차 | `infra/environments/dev/test-server/outputs.tf`, `README.md` |
| §9 targets 정적 검사 | `infra/modules/app-server/tests/antivirus.tftest.hcl` (mock_provider, 3개 run) |
| §5.2 대안 B | `infra/bootstrap/oidc.tf` `data.aws_iam_policy_document.test_server_antivirus`(7 statement), `aws_iam_policy.test_server_antivirus`, `infra_apply` attachment. `deployer.tf`에 `infra_deployer` attachment(기존 test_server_network 등과 같은 방식) |
| §5.3 plan 읽기 | `oidc.tf` `infra_plan_permissions`에 `ReadTestServerAntivirusDocument`, `ReadTestServerAntivirusAssociation` 추가 |

수정하지 않은 파일: `user_data.sh.tftpl`, `main.tf`, `.github/workflows/**`, `CLAUDE.md`, `AGENTS.md`, `.claude/**`, `agents/**`.
`TASK.md`, 설계 보고서와 `docs/security/antivirus-operations.md`(Runbook)는 구현 에이전트가 아니라 오케스트레이터가 수정했다.
test-server 스택의 `main.tf`는 소유 목록 밖이라 모듈 호출에 `enable_antivirus`를 넘기지 않았다. 스택에서는 기본값(켜짐)을 쓴다.

### 대안 B 적용

association에 태그를 붙이지 않고 association 태깅 권한(`AddTagsToResource`, `RemoveTagsFromResource` on association)을 주지 않았다.
`UpdateAssociation`, `DeleteAssociation`, `DescribeAssociation`은 `association/*`에 조건 없이 허용하고 `document/<prefix>-*`를 함께 리소스로 둔다.
`CreateAssociation`은 `document/<prefix>-*`, `association/*`, EC2 `instance/*`를 리소스로 둔다. 인스턴스 태그 조건은 넣지 않았다.
`ListDocumentVersions`와 `iam:PassRole`은 넣지 않았다. 이 범위는 `oidc.tf`와 `antivirus.tf`의 SECURITY-EXCEPTION 주석(소유자 tkv00, 만료 2027-05-15, 추적 #393 SEC-X-01)으로 남겼다.

### 주석

코드 번역 주석은 쓰지 않았다. 주석은 다음 항목만 담는다. `antivirus.tf`의 SEC-X-01 예외, cron UTC 가정(ASSUMED)과 확인 조건, 문서 버전 고정 이유, association 비태깅 이유, `compact` 사용 이유. `oidc.tf`의 statement별 설계 근거와 SEC-X-01 예외, 태그 키 고정 목록이 test-server `var.tags` 키와 같아야 한다는 제약. `configure.sh`는 설계 의도와 제약만 적었고 실제 ID, ARN, 주소는 없다.

## 2. 실행한 검증

| 명령 | 결과 |
| --- | --- |
| `terraform fmt -check -recursive infra` | PASS (exit 0) |
| `terraform -chdir=<dir> init -backend=false -input=false -lockfile=readonly` + `validate`, `.tf`가 있는 6개 디렉터리(bootstrap, dev/storage, dev/test-server, modules/app-server, modules/network, modules/s3-private-bucket) | 6개 모두 PASS. lock 파일 변경 없음 |
| `terraform -chdir=infra/modules/app-server test` | PASS, 3 passed / 0 failed. targets key를 `tag:Project`로 바꿔 보면 실패하는 것도 확인(원복함) |
| `tflint --chdir=<각 dir>` (설치본 0.64.0, CI v0.64.0과 같음) | 6개 디렉터리 모두 exit 0, finding 없음 |
| Checkov 3.3.9 (`--skip-check CKV_AWS_144,CKV2_AWS_62,CKV_AWS_145`) | PASS, 510 passed / 0 failed / 9 skipped(기존 resource별 skip). 신규 skip 없음. 외부 mapping endpoint 인증서 오류 경고만 있었고 검사는 완료(D-6 보고서와 같은 경고) |
| `bash -n configure.sh` | PASS |
| `shellcheck` 0.11.0 `configure.sh` | PASS, finding 없음. suppression 없음 |
| 문서 내용 검사: 빈 줄 0, `{{` 0(SSM이 파라미터 치환으로 해석), `set -x`·환경 변수 덤프 없음, 최장 줄 185자 | PASS |
| `git diff --check` | PASS |
| `env -u SSL_CERT_FILE -u SSL_CERT_DIR ./harness check` | PASS |

문서 크기: runCommand 478줄, JSON 인코딩 18,779자(독립 검증 반영 후)(SSM 문서 한도 64 KB 안).

### 정책 크기 측정

`terraform console`은 data source를 계획 전에는 unknown으로 두어 `json` 길이를 못 구한다. scratch 디렉터리에서 HCL을 `python-hcl2`로 읽어
IAM JSON을 직접 조립해 공백 없는 문자 수를 쟀다. 실제 Terraform 출력과 소수 문자 차이는 있을 수 있다.

| 정책 | 변경 전 | 변경 후 | 한도 |
| --- | --- | --- | --- |
| `infra_plan` 인라인 정책(Role당 인라인 합계) | 2,664자, 11 statement | 3,048자, 13 statement | 10,240자 합계 |
| `test_server_antivirus` managed policy | 없음 | 1,429자, 7 statement | 6,144자 |

한도에 가깝지 않아 plan 정책을 managed policy로 분리하지 않았다. `infra_apply`·`infra_deployer` 인라인 합계는 변경하지 않았다.

## 3. 설계와 다르게 한 점

1. **association `ListTagsForResource` 읽기 권한 추가.** 설치된 provider 스키마에서 `aws_ssm_association`이 `tags`/`tags_all`을 지원한다.
   refresh가 association 태그를 읽을 가능성이 있어 apply 정책에 `ListAntivirusAssociationTags`, plan 정책에 `ReadTestServerAntivirusAssociation`의 `ListTagsForResource`를 넣었다.
   읽기 action이라 대안 B의 태그 쓰기 금지와 충돌하지 않는다. provider가 실제로 호출하는지는 확인하지 못했다. 첫 plan·apply에서 불필요함이 확인되면 제거한다.
2. **freshclam 성공 시각 파일 위치.** 설계는 `/var/lib/qello-av/freshclam-ok`를 말한다. `qello-clamscan.service`의 `StateDirectory=qello-av`가
   디렉터리 소유권을 `qello-av`로 되돌려 freshclam 사용자가 쓸 수 없게 된다. 그래서 `qello-freshclam.service`는 `StateDirectory=qello-freshclam`을 쓰고
   `/var/lib/qello-freshclam/ok`에 기록한다. `qello-av-status`와 판정이 이 경로를 읽는다.
3. **실패 코드 추가.** 설계 6종 외에 `DNF_FAILED`(패키지 계산·설치 실패, 해석 불가는 닫는 쪽으로 실패), `SWAP_SETUP_FAILED`, `CLAM_BINARY_MISSING`, `CLAM_DB_OWNER_MISSING`,
   `LOGROTATE_MISSING`을 두었다. 설계의 "없으면 실패" 조건을 구분 가능한 코드로 표현한 것이다. 예상 못 한 명령 실패는 `SCRIPT_ERROR rc=<> line=<>`로 출력하고 종료한다.
4. **freshclam 즉시 실행 조건 확장.** 시그니처 파일이 없을 때뿐 아니라 성공 기록 파일이 없을 때도 한 번 실행한다. DB가 이미 있는 서버에서 첫 실행이
   `SIGNATURE_STALE`로 보고되는 것을 막는다.
5. **`SCAN_STALE` 판정 예외.** `qello-clamscan.service`가 실행 중이면 마지막 정상 검사 시각이 26시간을 넘어도 지연으로 보지 않는다. 03:30 검사가 06:00 판정과 겹치는 경우를 피한다. 실행 시간은 `TimeoutStartSec=4h`가 제한한다.
6. **검사 임시 경로.** 검사 서비스는 `ProtectSystem=strict`라 `/tmp`에 쓸 수 없어 `--tempdir`을 `/var/lib/qello-av/tmp`로 돌리고 그 경로를 검사에서 제외했다.
   `--database`와 `--log`도 명시했다.
7. **logrotate 설치.** `logrotate`가 없으면 고정 릴리스에서 `dnf install`한다(추가 패키지, 같은 릴리스). 로그 보존 12주 요건을 지키기 위해서다. 있으면 건드리지 않는다.
8. **참고 출력.** 문서 출력에 `NOTE`를 낸다. `system.slice`에 `MemorySwapMax=0`이 적용되지 않았거나 Docker cgroup driver가 `systemd`가 아니면 알린다(후자는 컨테이너가
   `system.slice` 밖에 있어 SEC-R-08 통제가 약해질 수 있다). 실패 코드로는 만들지 않았다.
9. **`freshclam` 설정 추가 항목.** `LogFileMaxSize 0`(logrotate가 관리), `ConnectTimeout 30`, `ReceiveTimeout 120`, timer에 `RandomizedDelaySec=5min`을 두었다.
10. **association 리소스의 `instance` ARN 형식.** `CreateAssociation`의 인스턴스 리소스는 SSM 서비스 ARN이 아니라 EC2 인스턴스 ARN(`arn:aws:ec2:*:*:instance/*`, 기존 `local.test_server_instance_arn`)으로 썼다.

## 4. 설계 §13과 SEC-X 항목 상태

| 항목 | 상태 |
| --- | --- |
| SEC-X-01 | 코드 주석(`antivirus.tf`, `oidc.tf`)에 이유·범위·보완 통제·소유자·만료·추적 기록. targets 고정은 `terraform test`로 검사 |
| SEC-X-02 | association이 `latest_version`에 고정. CloudTrail 주간 확인은 Runbook 몫 |
| SEC-X-03 | systemd 지시어 동작은 실호스트 확인이 필요해 미검증(§5). 로컬에서는 지시어 철자와 문서 구조만 확인 |
| TestDatabases no | `freshclam.conf`에 설정. 서명 검증 유지 여부는 ASSUMED. apply 후 freshclam 로그로 확인 필요 |
| SEC-R-12 freshclam 443 | apply 후 로그로 확인 필요 |

## 5. 실행하지 못한 검증

| 검증 | 이유 | 영향 | 후속 |
| --- | --- | --- | --- |
| `terraform plan`(test-server, bootstrap) | 승인된 Plan 환경과 자격 증명 없음. 지시에 따라 실행하지 않음 | 리소스 수·IAM 평가·provider가 호출하는 API가 미확인 | 사람이 bootstrap 로컬 plan(MFA 역할), 보호 workflow에서 test-server plan |
| IAM Policy Simulator·policy_sentry 평가 | AWS 접근 없음. `ssm:DocumentType` 조건이 CreateDocument·UpdateDocument에 실제로 적용되는지, `CreateAssociation`이 요구하는 리소스 유형, provider 호출 API 전체가 미확인 | apply 중 AccessDenied 가능성 | bootstrap plan 검토 때 Simulator로 확인. 부족하면 설계 승인 범위 안에서 action 추가가 필요하고 설계 갱신이 선행됨 |
| State Manager cron 기준 시간대 | 외부 문서 확인 수단 없음. `cron(0 21 * * ? *)`는 UTC 가정(06:00 KST)이며 ASSUMED 유지 | 가정이 틀리면 실행 시각이 달라지고 03:30 검사와 판정 간격이 어긋남 | apply 후 첫 정기 실행 시각을 콘솔에서 확인하고 필요하면 expression 수정 |
| 호스트에서의 `configure.sh` 실행 | 서버 접속·AWS 호출 금지, 로컬에 AL2023·systemd 없음. dnf 트랜잭션 파싱만 샘플 출력으로 확인 | 패키지 이름(`clamav1.4` 실제 바이너리 위치, freshclam 사용자), systemd 지시어(`MemorySwapMax`·`PrivateNetwork`+`AmbientCapabilities` 조합), `OnCalendar ... Asia/Seoul`, 스왑 생성, Docker cgroup driver, dnf4 출력 형식 가정이 미검증 | apply 후 §7.4 증빙 캡처와 첫 association 출력으로 확인. 실패 시 `SCRIPT_ERROR`·실패 코드로 드러남 |
| 메모리·소요 시간 실측 | apply 후에만 가능 | `MemoryMax=1536M`·스왑 2 GiB 충분성 미확인 | D-8 §10 마지막 항목 |
| 독립 검증 에이전트 | 이 세션에서 위임하지 않음 | 구현자 자체 검사만 수행 | 리뷰어 지정 |
| Conftest, Infracost, terraform-docs | 저장소에 구성되어 있지 않음 | 해당 없음 | 없음 |

## 6. 위험

- HIGH: infra-apply·plan 권한 확대와 운영 중 호스트 변경(설계 §8과 같음). 대안 B로 association/* 조건 없는 Update·Delete가 남는다(SEC-X-01).
- `dnf` 출력 형식이 dnf5로 바뀌면 트랜잭션 파싱이 실패한다. 이 경우 실행하지 않고 `DNF_FAILED`를 보고하는 쪽으로 닫힌다.
- 문서가 root로 실행되므로 문서 변경은 PR 승인 대상이다. 콘솔 변경은 association이 고정 버전을 쓰는 한 실행되지 않는다.
- Runbook과 구현의 불일치(제거 절차의 잔여 파일, freshclam 상태 위치)는 오케스트레이터가 Runbook을 고쳐 해소했다.
- freshclam이 HTTPS만 쓰도록 강제하는 설정은 넣지 않았다(독립 검증 m-3). 보안 그룹이 TCP 443만 허용해 HTTP 시도는 실패하고,
  업데이트가 멈추면 `SIGNATURE_STALE`로 드러난다. apply 후 freshclam 로그로 확인한다(SEC-R-12).
- 첫 검사는 자동으로 시작하지 않는다(§8). apply 직후 증빙 캡처 전에 사람이 한 번 실행해야 한다.

## 7. 롤백

설계 §8.1 그대로다. `enable_antivirus=false` PR로 association·문서를 지우고 호스트 잔여물은 Runbook으로 정리한다. bootstrap 권한은 PR revert 후 사람이 로컬 apply한다.
apply 순서는 bootstrap 권한, 그다음 test-server다.

## 8. 독립 검증 결과와 반영

독립 검증 결과는 BLOCKED였다. 사유는 승인된 plan 환경이 없어 plan을 실행하지 못한 것이다. major 1건과 minor 몇 건이 있었고 아래와 같이 고쳤다.

| id | 지적 | 조치 |
| --- | --- | --- |
| M-1 (major) | `dnf_guarded`가 트랜잭션은 해석했는데 패키지 목록이 비면 가드를 통과해 dnf가 실행됨(fail-open) | 목록이 비면 `DNF_FAILED`를 기록하고 실행하지 않는다. 스텁 dnf로 확인: 빈 목록 → `DNF_FAILED`, 실행 0회 / 허용 패키지만 → 코드 없음, 실행 1회 / 허용 밖 패키지 → `DNF_UNEXPECTED_DEPS`, 실행 0회 |
| m-4 | 검사 제외 정규식에 끝 앵커가 없어 형제 경로가 함께 빠짐 | 일곱 개 `--exclude-dir` 모두 `(/|$)`를 붙임(예: `^/data/postgres(/|$)`). `--exclude='^/swapfile$'`는 이미 앵커가 있음 |
| m-5 | `systemctl enable --now`가 실패하면 `set -e`로 종료되어 판정이 없음 | `daemon-reload`, timer `enable --now`, `try-restart` 실패를 새 코드 `TIMER_ENABLE_FAILED`로 기록하고 `evaluate`까지 진행해 association이 실패로 끝난다. 판정 순서의 마지막에 추가 |
| m-1 | 첫 구성 때 검사 서비스를 시작할지 | 시작하지 않기로 했다(아래) |
| m-2 | README의 06:00 KST 서술에 UTC 가정 단서 없음 | 리소스 표와 백신 절에 UTC 해석 가정과 apply 후 첫 정기 실행 시각 확인 단서를 추가 |
| m-6 | 이 보고서의 서술 오류 | §1·§6 수정, 이 절 추가 |
| m-3 | freshclam HTTPS 강제 | 이번에 고치지 않음(§6) |
| info | 테스트의 예시 계정 번호 | 유지. mock이 ARN 형식을 검증할 수 있어 바꾸지 않음 |

### 첫 검사를 자동 시작하지 않는 이유

- 검사는 최대 1.5 GiB(가정)를 쓰고 서버는 2 GiB다. 첫 association 실행은 apply 직후 낮 시간에 일어나므로 앱·DB와 겹치면 메모리 압박 위험이 가장 크다.
  `--no-block`으로 시작해도 같은 시각에 freshclam 첫 다운로드와 dnf가 함께 돌아 부하가 겹친다.
- 문서 타임아웃은 3,600초인데 검사는 `CPUQuota=50%`로 최대 4시간이다. 동기 실행은 타임아웃을 넘고, `--no-block`은 association이 검사 결과 없이 성공으로 끝나 증빙 의미가 약하다.
- 첫 정기 검사는 다음 03:30 KST에 돌고 `SCAN_STALE`은 설치 후 26시간 유예가 있어 거짓 실패는 없다.
- 증빙 캡처에 마지막 검사 결과가 필요하므로 README 증빙 절차에 "apply 후 `sudo systemctl start qello-clamscan.service`를 한 번 실행하고 끝난 뒤 캡처"를 추가했다.
  사람이 업무 시간을 피해 시작할 수 있다.

### 재실행한 검사 (수정 후)

| 명령 | 결과 |
| --- | --- |
| `terraform fmt -check -recursive infra` | PASS |
| `terraform -chdir=infra/modules/app-server validate` | PASS |
| `terraform -chdir=infra/modules/app-server test` | PASS, 3 passed / 0 failed |
| `bash -n`, `shellcheck` `configure.sh` | PASS, suppression 없음. 빈 줄 0, `{{` 0 |
| 스텁 dnf로 `dnf_guarded` 동작 | 위 M-1 세 경우 확인 |
| `git diff --check` | PASS |
| `./harness check` | PASS |

plan, IAM Simulator, 호스트 실행, cron 시간대 확인은 여전히 실행하지 못했다(§5).
