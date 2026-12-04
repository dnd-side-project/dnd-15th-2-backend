# Test Report: TEST-PLAN-GH-394-TEST-SERVER-HTTPS

> Created at: `2026-12-04T14:46:44+09:00`
> GitHub Issue: `#394`
> Branch: `infra/gh-394-test-server-https`
> Commit: `7e66c4f9`(작업 트리의 D-7 1단계 변경을 포함해 실행, 커밋 전)
> Rebased onto: `085d8644`(#397, #401, #402 병합 뒤). 재실행 결과는 §3.1에 있다.

## 1. Executive summary

- Result: `PASS`
- Tested scope:
  - D-7 1단계 런타임(Caddy TLS 단계, edge 네트워크, `tls-domain` 조회·검증, rollback)과 dev 프로필 신뢰 프록시 설정
  - 계획의 UNIT-001~004, INT-001~011 전체
  - 기존 push·좌표 배포 회귀(fixture에 `tls-domain` 추가 후 보장 약화 없이 복구)
  - 전체 단위·통합 스위트
- Unverified scope:
  - 실제 Caddy 바이너리(`caddy validate`)와 실제 Docker IPAM의 고정 주소 할당. 테스트는 Compose `config` 해석까지만 실제 바이너리를 쓰고 daemon 효과는 모사한다.
  - 호스트 Compose v2.29.7 동작(로컬은 2.37.1)
  - Let's Encrypt 실제 발급, TLS 버전·인증서 확인 등 apply 후 확인(D-7 §10). 사람이 apply·배포 후 수행한다.
- Release recommendation: 1단계 PR 병합 가능. 실제 환경 확인 항목은 apply 후 체크리스트로 남긴다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | 21 |
| Spring Boot | 3.5.16 (embedded Tomcat 10.1.61) |
| Database | Testcontainers PostGIS(로컬 Docker daemon) |
| Test runner | JUnit 5, Gradle `test`·`integrationTest` (`./harness test-run`) |
| 배포 런타임 테스트 도구 | Python 3.12.1, PyYAML 6.0.3, Terraform 1.15.8(console, backend 없음), Docker Compose 2.37.1(`config`만 실행) |

## 3. Execution results

`./harness test-run --id TEST-PLAN-GH-394-TEST-SERVER-HTTPS` 한 번 실행(2026-12-04, BUILD SUCCESSFUL, 19분 36초).

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| Unit (전체) | PASS | 1892 / 0 실패 / 0 skip | 클래스 합계 약 188초 | `build/test-results/test` |
| Integration (전체) | PASS | 1046 / 0 실패 / 0 skip | 클래스 합계 약 768초 | `build/test-results/integrationTest` |
| `PushSecretEncodingTest` | PASS | 12(길이 분할 후 재실행) | 1.8초 | 위와 같음 |
| `OperatorSessionDefaultsTest` | PASS | 3 | 0.04초 | 위와 같음 |
| `PushSecretDeploymentIntegrationTest` | PASS | 25(길이 분할 후 재실행) | 475.6초 | 가장 긴 메서드 89.4초(한도 180초), 1분 load 약 6~19 |
| `ForwardedClientAddressIntegrationTest` | PASS | 4(중첩 클래스 2개 × 2) | 1.7초 | 위와 같음 |

### 3.1 rebase 뒤 재실행 (2026-12-04)

`origin/main`에 #397(운영자 TOTP)과 #401(운영자 OTP key 2개·시드 비밀 3개 SSM 주입)이 병합되어 rebase했다.
배포 runtime, Terraform, 두 배포 테스트 파일에서 충돌이 나서 양쪽 변경을 모두 유지했다.
이어서 #402(배포 테스트 안정화)가 병합되어 한 번 더 rebase했다(통합 테스트 파일 충돌, §5). 아래 `pr-ready` 행은 마지막 rebase 기준이다.

| Command / suite | Result | Tests | Notes |
| --- | --- | --- | --- |
| `PushSecretEncodingTest` | PASS | 19 | #401 UNIT 7개 포함. UNIT-002 기대값을 병합 뒤 키 묶음으로 갱신 |
| `OperatorSessionDefaultsTest` | PASS | 3 | |
| `PushSecretDeploymentIntegrationTest` | 27 PASS, 1 FAIL → 수정 후 PASS | 28 | 실패 1건은 아래 §5. 수정 후 그 메서드만 재실행해 통과. 클래스 합계 478.4초, 가장 긴 메서드 87.0초(한도 180초) |
| `ForwardedClientAddressIntegrationTest` | PASS | 4 | |
| `./harness pr-ready --project-tests` | PASS | 단위 2008 / 통합 1077, 0 실패 / 0 skip | #402 rebase 뒤 전체, BUILD SUCCESSFUL 13분 54초. `PushSecretDeploymentIntegrationTest` 28개 435.0초. INT002 본 메서드 28.8초(#402 기준 배포 복제), 좌표 조회 메서드 90.6초(한도 180초) |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `PushSecretEncodingTest.tlsDomainValidation` | 대문자·끝 점·와일드카드·IP·길이 초과·주입 문자열 거부, 출력에 원문 없음 |
| UNIT-002 | PASS | `PushSecretEncodingTest.tlsDomainParameterSeparation`, `tlsDomainBootParameterSeparation` | `tls-domain`이 app `.env` 키 묶음과 분리, workflow·부팅 경로 이름 일치 |
| UNIT-003 | PASS | `PushSecretEncodingTest.edgeProxyAddressConsistency` | `internal-proxies` 정규식이 Caddy 고정 주소 하나와만 맞고 동적 풀 밖임 |
| UNIT-004 | PASS | `OperatorSessionDefaultsTest.devProfileBehindCaddy`, `localHttpProfile` | 기존 UNIT-006을 local·dev로 분리. local은 프록시 헤더를 계속 읽지 않음 |
| INT-001 | PASS | `PushSecretDeploymentIntegrationTest.tlsNormalDeploymentArtifactsAndEffectiveConfig` | TLS 파일 권한, caddy edge 단독, app default+edge, db 불변, 443 단독 게시 |
| INT-002 | PASS | `malformedDomainRejectedOnFreshHost`, `malformedDomainRejectedOnAppliedHost` | publish 전 거부, 기존 TLS·app 파일 불변 |
| INT-003 | PASS | `tlsFailureKeepsCommittedAppAndUnlocksNextDeploy` | app 커밋 뒤 `tls FAILED`, pending 없음, 다음 배포 진행 |
| INT-004 | PASS | `caddyRestartsOnceOnlyWhenNotRecreated` | 재생성 안 됨 + 첫 probe 실패일 때만 1회 재기동 |
| INT-005 | PASS | `rollbackKeepsTlsWithoutSsm` | SSM 0회, TLS 구성 유지, app만 되돌림 |
| INT-006 | PASS | `tlsDomainLookupFailureBeforePublish` | ParameterNotFound·권한 오류 시 pull·up·`.env` 쓰기 전 실패, 바이트 동일 |
| INT-007 | PASS | `syntheticDomainNeverLeaks` | 합성 도메인 표식이 출력·진단 파일에 없음 |
| INT-008 | PASS | `bootAndWorkflowConvergeOnTls` | 부팅 map과 workflow 경로가 같은 구성, 렌더 gzip 16 KiB 이하 |
| INT-009 | PASS | `ForwardedClientAddressIntegrationTest$TrustedLoopbackProxy` 2개 | 신뢰 연결의 X-Forwarded-For가 기기 등록 한도 키와 운영자 접근 기록 주소가 됨 |
| INT-010 | PASS | `ForwardedClientAddressIntegrationTest$DevProfileProxyBoundary` 2개 | dev 값에서 Caddy가 아닌 연결의 위조 헤더는 버림 |
| INT-011 | PASS | `rollbackOnHostWithoutTlsSkipsTls` | H-9 결정대로 `runtime tls SKIPPED`, TLS 파일 생성 안 함 |
| 기존 회귀 | PASS | `PushSecretDeploymentIntegrationTest` 기존 INT001~INT013 | fixture에 `tls-domain`·Caddy 데이터 경로·docker `ps`/`restart` 모사 추가. 단정 약화 없음 |

### 회귀 감지력(mutation)

격리 복사본에서 production 바이트를 바꿔 실행하고 원본 해시로 복원을 확인했다.

- 단위 M01~M20: 20개 모두 해당 테스트가 실패했다. 예: 대문자 허용·fullmatch를 prefix match로 바꿈 → UNIT-001, `tls-domain`을 `.env`에 씀 → UNIT-002, `internal-proxies` anchor 제거·subnet으로 확대 → UNIT-003/004, local이 프록시 헤더를 읽음 → 기존 UNIT-006.
- 통합 17개: 모두 해당 테스트가 실패했다. 예: 재기동 조건 반전·매번 재기동 → INT-004, TLS 단계를 커밋 전으로 이동 → INT-003, rollback이 SSM 조회 → INT-005, edge `ip_range` 제거·admin 켬·h3 켬·app을 edge 전용으로 → INT-001, 도메인 출력 → INT-007, SKIPPED를 FAILED로 → INT-011, 조회 실패 허용 → INT-006.
- INT-009~010은 별도 변이 기록이 없다. 같은 설정 회귀(anchor 제거, 신뢰 범위 확대, 설정 제거)는 단위 M14~M18이 잡는다.
- 기존 INT002 분할 후, 한 케이스의 기대 stage를 바꾸면 실패하고 되돌리면 통과함을 확인했다.

## 5. Failures and diagnostics

- 첫 전체 실행(같은 날)에서 기존 INT002 `prepublicationAndRenameFailures`가 자식 프로세스 180초 한도를 넘었다(180.4초, `TimeoutException`). assertion 실패는 아니다.
  - 원인: 케이스 39개와 잠금 시나리오가 한 메서드에서 차례로 돌고, TLS 단계로 배포 1회가 약 25% 느려졌다. 단독·저부하에서는 140초로 통과했다.
  - 조치(사용자 승인): 한도·단정·케이스는 그대로 두고 두 메서드로 나눴다. `prepublicationAndRenameFailures`(15개+잠금)와 `coordinateKeyParameterLookupFailures`(24개). 분할 전후 (controls, stage) 묶음이 정확히 같음을 비교했다.
  - 재실행 결과: 65.7초, 78.9초.
- 커밋 훅의 checkstyle `QELLO-JAVA-SIZE-001`(메서드 50줄)이 새 UNIT-002 메서드(83줄)와 main에 이미 70줄로 있던 기존 INT009를 막았다.
  사용자 승인으로 단정은 그대로 두고 각각 두 메서드로 나눴다(UNIT-002 workflow·부팅 경로, INT009 입력 거부·round-trip). 단정 줄 비교로 보존을 확인했고 각 1회 변이로 실패를 확인했다.
  같은 커밋 검사에서 `PushSecretEncodingTest` 헤더가 31행으로 밀린 것(이번 import 증가)과 새 `ForwardedClientAddressIntegrationTest`의 spotless 서식도 고쳤다.
- 분할 후 첫 통합 재실행에서 INT002 두 메서드가 다시 180초를 넘었다(15분 load average 약 40, 8코어, 다른 VM·세션 부하). 재시도 없이 부하가 내려간 뒤 한 번 실행해
  INT002 57.4초·89.4초, INT009 41.9초·11.4초로 통과했다(1분 load 약 6~19).
- rebase(#397, #401) 뒤 조정.
  - INT009: main(#401)이 같은 이유로 INT009를 이미 `validationAndComposeRoundTrip`과 `missingPushValuesRejected`(INT009B)로 나눠 두었다.
    이 브랜치의 INT009 분할은 버리고 main 구조를 그대로 썼다. 위의 INT009 분할 설명은 rebase 전 기록이다.
  - INT002: main은 케이스 목록만 helper로 뺐고 한 메서드였다. 병합 결과는 main helper에 좌표 조회 오류 24개를 뺀 15개+잠금, 좌표 조회 오류 24개는 이 브랜치의 별도 메서드다. 케이스가 겹치거나 빠지지 않았음을 확인했다.
  - UNIT-002: runtime 키 묶음이 push 5·좌표 2에서 `PARAMETER_KEYS`(push 5·좌표 2·운영자 5)와 시드 상수 5개로 바뀌어 기대값을 갱신했다. 기대 키 이름은 runtime 목록이 아니라 테스트에 따로 적은 값이며 `tls-domain`이 `.env`·override에 없다는 단정은 그대로다.
  - GH394-INT008이 실패했다(`AssertionError`). 부팅 parameters 비교 기준이 `RUNTIME_KEYS`였는데 병합 뒤 여기에 SSM 조회 대상이 아닌 시드 상수가 들어갔다. 기준을 `PARAMETER_KEYS`로 바꿨고(별도 커밋) 그 메서드만 다시 실행해 통과했다.
- 기존 INT011의 가상 시계 경합(간헐 실패)을 고쳤다. timeout이 있는 `subprocess.run`이 자식 종료를 `time.sleep`으로 기다릴 때, 그 대기를 workflow 백오프로 세지 않게 했다.
  #402가 같은 문제를 workflow 코드에만 가상 `time` 모듈을 주는 방식으로 main에서 고쳤다. rebase에서 이 브랜치의 수정(`real_sleep` 교체)을 버리고 #402 방식을 그대로 썼다.
  두 방식을 함께 두면 이 브랜치 쪽 `finally`가 실제 `time` 모듈에 가상 sleep을 넣어 #402의 격리를 깨기 때문이다. #402의 INT002 기준 배포 1회 복제 방식도 그대로 받았다.

## 6. Potential issues

### Application code

- dev 프로필은 1단계 동안 Secure 쿠키를 끈 상태를 유지한다(8080 평문 경로가 남아 있음). 2단계 PR에서 8080 규칙 삭제와 함께 켠다.
- `server.forward-headers-strategy: native`는 신뢰 프록시가 보낸 `X-Forwarded-Proto`도 반영한다. Caddy가 아닌 연결의 헤더는 버린다(INT-010).

### Infrastructure and resource limits

- 실제 Caddy 설정 검증과 Docker IPAM 고정 주소 할당은 로컬에서 실행하지 않았다(이미지 다운로드 승인 대기). 배포 시 `runtime tls FAILED`로 드러나며 app 커밋은 유지된다.
- 호스트 Compose는 v2.29.7로 고정되어 있다. env_file 절대 경로 등은 v2.24.4 이상이 필요하다. 로컬 검증은 2.37.1로 했다.

### Database and migrations

- 해당 없음. db 서비스와 네트워크는 바뀌지 않음을 INT-001이 확인한다.

### Concurrency and idempotency

- 배포 잠금은 기존과 같다(기존 INT002 잠금 시나리오 통과). TLS 단계는 커밋 뒤에 실행되어, 실패해도 pending이 남지 않고 다음 배포가 진행된다(INT-003).

### Transactions and event ordering

- 순서: app 커밋 → `pending.json` 삭제 → Caddy 기동과 probe. 이 순서를 뒤집는 변이를 INT-003이 잡는다.

### External APIs

- Let's Encrypt 발급(TLS-ALPN-01, 443)은 DNS A 레코드와 CAA가 준비되어야 한다. 발급 실패는 probe 실패(5초 × 36)로 드러난다. 실제 발급은 apply 후 확인한다.
- SSM `tls-domain` 조회 실패는 publish 전에 배포를 멈춘다(INT-006).

### Failure recovery and reconciliation

- rollback은 SSM을 조회하지 않고 기존 `tls.env`를 재사용한다(INT-005). TLS 미적용 호스트에서는 `tls SKIPPED`로 app만 되돌린다(INT-011).

## 7. Regression and residual risk

- 분할한 INT002 두 메서드는 정상 부하에서 57~89초다(#402 rebase 뒤 본 메서드 28.8초, 좌표 조회 메서드 90.6초, 1분 load 약 6). 15분 load average가 40 수준인 과부하에서는 두 메서드 모두 180초 한도를 넘었다. CI나 로컬이 크게 붐비면 timeout이 날 수 있다. 근본 대책(배포 fixture 속도 개선 또는 케이스 재배분)은 후속 과제로 남긴다.
- 실제 환경 확인(TLS 1.2 이상만 협상, 인증서 발급자·키·유효기간, 평문 포트 차단)은 D-7 §10 절차로 apply 후 사람이 수행한다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-394-TEST-PLAN-GH-394-TEST-SERVER-HTTPS.md`
- CI run: PR 생성 후 기록
- Related ADR: 설계 보고서 `docs/reports/infrastructure/gh-394-D-7.md`, 구현 보고서 `docs/reports/infrastructure/gh-394-D-7-build.md`
- PR: 생성 후 기록

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음(합성 도메인과 placeholder만 사용)
- [x] 미실행 테스트가 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨(2단계 PR로 처리 예정, Issue #394 범위)
- [ ] 실행 결과와 PR 설명이 일치함
