# Test Plan: TEST-PLAN-GH-394-TEST-SERVER-HTTPS

> Created at: `2026-12-04T03:20:49+09:00`
> GitHub Issue: `#394`
> Design: `D-7` (`docs/reports/infrastructure/gh-394-D-7.md`, `APPROVED_FOR_BUILD`, H-6)
> Status: Approved — 테스트 작성·실행 승인(@tkv00, 2026-12-04).

## 1. Objective

D-7 1단계가 test-server 배포 런타임(`user_data.sh.tftpl`의 `QELLO RUNTIME` 블록)에 Caddy TLS 종단을
넣고, dev 프로필에서 Caddy가 보낸 `X-Forwarded-For`만 믿도록 바꾼다. 이 계획은 다음을 확인한다.

- 도메인 값이 셸·Compose·Caddyfile 주입 통로가 되지 않는다. 출력이나 로그에도 남지 않는다.
- TLS 단계가 실패해도 배포 상태(`pending.json`, rollback 세트)가 잠기지 않는다. 기존 평문 경로(1단계의 8080)도
  끊기지 않는다.
- rollback과 부팅 경로가 같은 TLS 구성으로 수렴한다. db 정의는 바뀌지 않는다.
- IP 단위 요청 한도(#315)와 운영자 접근 기록(#375)이 Caddy 뒤에서도 실제 클라이언트 주소를 쓴다.
  Caddy가 아닌 연결이 보낸 위조 XFF는 무시한다.

실패하면 생기는 일:

- 배포가 잠기거나 test-server가 내려간다.
- 공격자가 XFF로 IP 한도를 우회하거나 접근 기록을 위조한다.
- 도메인이 공개 로그에 남는다.

## 2. Scope

### Included

- 단위: 런타임 Python의 도메인 검증, `tls-domain` 키 분리, 설정 파일 간 Caddy 주소 일치.
- 통합(배포 런타임): 가짜 docker/aws/curl을 쓰는 기존 sandbox로 정상 배포, TLS 실패, rollback,
  SSM 조회 실패, 부팅 경로, 출력 비노출을 확인한다.
- 통합(클라이언트 주소): 내장 Tomcat(`RANDOM_PORT`)과 실제 HTTP 연결로 RemoteIpValve의 신뢰 경계를 확인한다.

### Excluded

- 실제 Let's Encrypt 발급, 실제 TLS 핸드셰이크 버전·cipher 측정. 이 항목은 apply 뒤 D-7 §10 절차로 사람이 확인한다.
- 실제 EC2, SSM, Docker daemon iptables 동작. 기존 sandbox의 대체(double) 범위만 확인한다.
- 2단계 항목(8080 규칙 삭제, `127.0.0.1:8080` 게시, 쿠키 `secure`). 2단계 PR에서 이 계획을 확장한다.
- Terraform 정적 검증(`fmt`·`validate`·`tflint`·checkov). `infrastructure-static`과 실행 에이전트 보고서가 맡는다.
- Java production 코드 변경. 이번 작업은 설정만 바꾼다.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| GitHub Issue #394 | test-server 앱-서버 구간 HTTPS(TLS 1.2 이상), app_port 평문 공개 예외 종료(2단계) |
| D-7 §2, §5 SEC-D7-01~05 | Caddy LE TLS-ALPN-01, TLS 1.2/1.3, admin off, h3 off, digest 고정, 도메인 형식 검증 |
| D-7 §8 R-1~R-9, §13 SEC-R-01, SEC-R2-01~04, SEC-R3-01~02 | 클라이언트 주소 신뢰 경계, `pending.json` 잠김 방지, app `default`+`edge` 네트워크, anchored 정규식, Caddy 1회 재기동 |
| D-7 §9 파일 목록 | 테스트 소유 파일 2개 + 클라이언트 주소 테스트 1개 |
| D-7 §11 | rollback이 SSM을 다시 조회하지 않고 TLS 구성을 유지 |
| #315, #375 | `ClientAddressKey`, `ClientAddress`가 `remoteAddr`를 쓴다 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 도메인 값의 개행·중괄호·공백이 Caddyfile·Compose에 주입 | 상 | 중 | P0 | UNIT-001, INT-002 |
| TLS 단계 실패 뒤 `pending.json`이 남아 다음 배포 거부 | 상 | 중 | P0 | INT-003 |
| 첫 probe 실패마다 Caddy 재기동, 또는 재생성 직후에도 재기동 | 중 | 중 | P1 | INT-004 |
| rollback이 SSM을 다시 조회하거나 Caddy·`tls.env`를 지움 | 상 | 중 | P0 | INT-005 |
| `tls-domain` 조회 실패가 publish 뒤에 드러나 반쯤 바뀐 상태 | 상 | 중 | P0 | INT-006 |
| app이 `edge`만 붙어 db에 닿지 못함, 또는 db 정의 변경 | 상 | 중 | P0 | INT-001 |
| `internal-proxies`와 Caddy 고정 주소 불일치(XFF 전부 무시 또는 전부 신뢰) | 상 | 중 | P0 | UNIT-003, INT-009 |
| 정규식의 점 escape 누락·범위 확장으로 Caddy 외 주소도 신뢰. (2026-12-04 실행 정정: Tomcat 10.1.61 `RemoteIpValve`는 전체 일치 `matches()`로 비교하므로 anchor 누락만으로는 `10.255.250.20`을 신뢰하지 않는다. anchor는 방어 계층으로 유지) | 상 | 하 | P0 | UNIT-003 |
| 신뢰 주소가 아닌 연결의 위조 XFF가 IP 한도 키가 됨 | 상 | 중 | P0 | INT-010 |
| 도메인이 stdout·진단 파일에 남음 | 중 | 중 | P0 | INT-007 |
| 부팅 경로와 workflow 경로가 다른 구성을 만듦, gzip 16 KiB 초과 | 중 | 중 | P1 | INT-008 |
| 기존 push·좌표 비밀 보장 회귀 | 상 | 하 | P0 | 기존 단위·통합 전체 재실행 |

## 5. Unit scenarios

소유 파일: `src/test/java/com/dnd/qello/infrastructure/PushSecretEncodingTest.java`(기존 Python sandbox 방식).
UNIT-003만 저장소 설정 파일을 읽는 순수 Java 검사다. 같은 클래스에 두기 어려우면 같은 패키지의
새 단위 테스트 파일로 두고 보고서에 위치를 적는다.

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-001 | 런타임에서 추출한 도메인 검증 함수. 합성 값: 정상 서브도메인, 대문자 섞인 값, 끝 점, 와일드카드, IPv4, IPv6, 빈 값, 공백, 개행·CR, `{`/`}`, `$`, 따옴표, 253자 초과, 63자 초과 label, 하이픈으로 시작·끝나는 label, `example.com\n:80 {` 같은 주입 문자열 | 각 값을 검증 | 정상 호스트명만 통과. 나머지는 오류. 오류 메시지와 stdout·stderr에 입력 원문이 나오지 않음 | P0 | 단위 실행 에이전트 U |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-002 | 런타임의 SSM 키 상수(`RUNTIME_KEYS`, push·좌표 suffix 묶음)와 `tls-domain` 이름 생성 | 상수와 이름 생성 결과 비교 | `tls-domain`은 `.env`로 가는 키 묶음에 들어가지 않음. prefix 아래 정확한 이름 하나로 만들어짐. 기존 키 수·순서 불변 | P0 | 단위 실행 에이전트 U |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-003 | `src/main/resources/application-dev.yml`의 `server.tomcat.remoteip.internal-proxies`, 런타임 상수 `EDGE_CADDY`·`EDGE_SUBNET`과 생성된 `compose.tls.yaml`의 Caddy `ipv4_address`·`edge` subnet(두 값은 수동 동기화 대상이다) | 정규식 컴파일 후 비교 | Caddy 주소에 정확히 맞음. 같은 subnet의 다른 주소, 접두·접미가 붙은 주소(`10.255.250.20`, `110.255.250.2`), `127.0.0.1`, RFC1918 대표 주소는 불일치. `server.forward-headers-strategy`가 `native` | P0 | 단위 실행 에이전트 U |

| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-UNIT-004 | 기존 `OperatorSessionDefaultsTest` UNIT-006(#342)이 dev·local 모두 `server.forward-headers-strategy` 미설정을 단정한다. D-7 뒤 dev만 `native`다 | dev·local 설정을 읽음 | dev: 쿠키 `secure` false 유지(1단계), `forward-headers-strategy`가 `native`, `internal-proxies`가 설정됨. local: 기존 단정(미설정) 그대로. 기존 메서드를 dev·local로 나누되 local 보장은 약화하지 않는다 | P0 | 단위 실행 에이전트 U |

기존 `PushSecretEncodingTest`의 모든 시나리오는 그대로 둔다. 삭제·skip·약화하지 않는다.
`OperatorSessionDefaultsTest` UNIT-006은 1단계 구현 뒤 dev 쪽 단정이 실패한다(2026-12-04 독립 검증 F-2). 의도된 설정 변경에 맞춰 dev 기대값만 바꾸고, 헤더에 새 source scenario 줄을 더한다.

## 6. Integration scenarios

소유 파일:

- INT-001~008, INT-011: `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java`. 기존 가짜
  docker/aws control dict와 sandbox를 확장한다.
- INT-009~010: 새 파일 `src/integrationTest/java/com/dnd/qello/ForwardedClientAddressIntegrationTest.java`.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-001 | 런타임 deploy(), 실제 Compose `config` | 합성 도메인을 가짜 SSM에 둔다. 가짜 curl은 TLS probe에 성공한다 | 정상 배포 | `Caddyfile`, `compose.tls.yaml`, `tls.env`가 생성되고 권한이 0600/0700 범위다. effective 구성에서 caddy는 `edge`만, app은 `default`+`edge`, db 정의는 배포 전과 같다. Caddy 443 게시, 80 미게시, image가 digest 고정이다. `edge` IPAM의 동적 할당 범위(`ip_range`)가 Caddy 고정 주소를 포함하지 않는다(독립 검증 F-1). `env_file`은 위치별 절대 경로라 staging 검증이 ROOT의 `tls.env`를 읽지 않는다. Caddyfile에 TLS 1.2~1.3, `admin off`, h3 비활성, LE 발급자 고정, p256 키가 있다. 1단계라 app 8080 게시는 유지된다 | 시나리오 `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-002 | 런타임 deploy() | 가짜 SSM `tls-domain`에 주입 문자열·IP·빈 값을 차례로 둔다 | 배포 | publish 전에 실패한다. Caddyfile·compose override·`.env`·`pending.json`이 만들어지거나 바뀌지 않는다. 출력에 원문이 없다 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-003 | deploy(), tls 단계 | 가짜 curl이 TLS probe에 계속 실패한다 | 배포 → 같은 조건에서 일반 배포를 한 번 더 | 첫 배포는 app 커밋 뒤 `runtime tls FAILED`로 exit 1, `pending.json` 없음, `previous.json` 갱신, app health 성공. 두 번째 배포는 `pending.json` 거부 없이 진행. 1단계 8080 게시는 그대로 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-004 | tls 단계 재기동 규칙 | (a) Caddy 컨테이너가 이번 배포에서 재생성되지 않음 + 첫 probe 실패 뒤 성공, (b) 재생성됨 + 첫 probe 실패 뒤 성공, (c) 재생성 없음 + 계속 실패 | 배포 | (a) Caddy 재기동 1회 후 성공. (b) 재기동 0회. (c) 재기동 1회 뒤 한도까지 probe 후 실패. probe 대기는 테스트에서 짧게 주입하고 횟수는 호출 기록으로 센다 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-005 | rollback | 정상 배포 2회로 previous를 만든 뒤 가짜 SSM 조회를 실패로 바꾼다 | `rollback=true` 배포 | SSM 호출 0회. `tls.env`, Caddyfile, Caddy 서비스, `edge` 네트워크가 유지된다. app image만 이전 값으로 돌아간다 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-006 | deploy(), SSM 조회 | `tls-domain`만 없음(ParameterNotFound), `tls-domain`만 권한 오류 | 배포 | image pull·compose up·`.env` 쓰기 전에 실패한다. 기존 `.env`·previous가 바이트 단위로 같다 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-007 | 전체 출력 | 고유 표식을 넣은 합성 도메인으로 INT-001·003·006 경로를 실행 | stdout·stderr·remote-output·진단 파일 검색 | 합성 도메인 원문이 허용 파일(`tls.env`, Caddyfile, 가짜 SSM 저장소) 밖에서 나오지 않는다 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-008 | Terraform console 렌더, 부팅 경로 | 기존 방식으로 템플릿을 렌더한다(backend 없음) | 부팅 parameters map 경로와 workflow 경로의 산출물 비교, gzip 크기 측정 | 두 경로의 `compose.tls.yaml`·Caddyfile 구조가 같다. 부팅 map에 `tls-domain` 이름이 들어 있다. 렌더 결과 gzip이 16 KiB 이하다 | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-011 | rollback, TLS 미적용 호스트 | 기존(D-6) 형태로 배포된 상태, `tls.env` 없음, previous 있음 | `rollback=true` 배포 | SSM 호출 0회, app만 이전 image로 돌아가고 `runtime tls SKIPPED`가 출력된다. Caddy·TLS 파일을 만들지 않는다(H-9 결정으로 확정) | `@TempDir` |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-009 | 내장 Tomcat(`RANDOM_PORT`), RemoteIpValve, `ClientAddressKey` | `internal-proxies=^127\.0\.0\.1$`(테스트용 신뢰 주소). 인증 없는 한도 경로의 한도를 낮게(2회) 주입 | `TestRestTemplate`/`HttpClient`로 서로 다른 XFF(203.0.113.0/24)를 붙여 같은 경로를 3회, 같은 XFF로 3회 호출 | 서로 다른 XFF는 각자 다른 키로 세져 429가 없다. 같은 XFF는 세 번째에서 429다. XFF가 실제 클라이언트 주소로 반영된다는 증거 | Spring 컨텍스트, 문서용 주소 대역으로 키 격리 |
| TEST-PLAN-GH-394-TEST-SERVER-HTTPS-INT-010 | 같은 구성, dev 값 | `internal-proxies`를 `application-dev.yml`의 값(Caddy 주소)으로 둔다. 연결은 127.0.0.1에서 온다 | 서로 다른 위조 XFF로 같은 경로를 3회 호출 | 위조 XFF를 무시하고 한 키(연결 주소)로 세어 세 번째에서 429다. 접근 기록 경로가 있으면 기록 주소가 XFF가 아니다 | 위와 같음 |

INT-009·010은 MockMvc를 쓰지 않는다. MockMvc는 Tomcat valve를 거치지 않으므로 이 경계를 증명하지 못한다.
dev 프로필 전체를 켜지 않고 `test` 프로필에 두 속성만 `@TestPropertySource`로 덮는다. dev 값은 UNIT-003과 같은
방식으로 파일에서 읽어 주입해, 값이 하드코딩된 복사본과 어긋나지 않게 한다.

기존 `PushSecretDeploymentIntegrationTest` INT001~INT013과 GH-390 시나리오, `AuthRateLimitIntegrationTest`의 보장은 그대로 둔다.
1단계 구현 뒤 기존 fixture가 `tls-domain`을 몰라 13개 중 12개가 `runtime secrets FAILED`로 실패한다(2026-12-04 실행 에이전트 보고).
fixture의 가짜 SSM과 curl double에 TLS 값을 더해 복구하고, 기대값을 낮추지 않는다.

## 7. Cross-cutting scenarios

### Database and transactions

- 런타임 시나리오는 db 서비스 정의 불변만 확인한다(INT-001). 실제 DB는 쓰지 않는다.
- INT-009·010은 기존 통합 테스트의 Testcontainers DB를 쓴다. 한도 카운터는 컨텍스트에 하나뿐이므로 시나리오마다 다른 문서용 주소를 쓴다.

### Concurrency and idempotency

- 같은 입력으로 정상 배포를 두 번 하면 TLS 파일 내용이 같고, Caddy는 불필요하게 재생성되지 않는다(INT-001 확장).
- TLS 실패 뒤 재배포가 막히지 않는다(INT-003).

### External APIs

- SSM, docker, curl은 기존 control dict double을 쓴다. 실제 AWS·Let's Encrypt·네트워크에는 연결하지 않는다.

### Failure recovery and reconciliation

- INT-003(TLS 실패), INT-005(rollback), INT-006(SSM 실패), INT-002(형식 오류)가 맡는다.
- Caddy 1회 재기동 규칙(INT-004)을 확인한다.

## 8. Test data and isolation

- Fixtures: 합성 도메인만 쓴다(`example.test` 아래 고유 label, 보고서에는 형식만 기록). 실제 도메인과 placeholder
  치환 값은 쓰지 않는다. XFF와 연결 주소는 문서용 대역 203.0.113.0/24, 192.0.2.0/24만 쓴다.
- Database isolation: INT-009·010은 기존 `test` 프로필 Testcontainers를 쓰고, 주소 대역으로 카운터를 격리한다.
- Clock/randomness: TLS probe 간격·횟수는 테스트에서 짧게 주입한다. 실제 5초×36회를 기다리지 않는다.
- External API doubles: 기존 가짜 docker/aws에 curl double을 더한다. `AWS_CONFIG_FILE`·`AWS_SHARED_CREDENTIALS_FILE`
  격리를 유지하고 실제 AWS 실행 파일을 호출하지 않는다.
- Cleanup: 시나리오별 JUnit `@TempDir`를 쓰고 자식 프로세스를 종료한다. 저장소·사용자 파일은 정리 대상이 아니다.

실제 자격 증명, `.env` 값, 실제 도메인, 주소를 기록하지 않는다.

### 실행 의존성과 시간 한도

- 단위: Java 21/JUnit 5, Python 3 표준 라이브러리. Docker·Terraform이 필요 없다.
- 런타임 통합: 기존과 같이 Python 3/PyYAML, Terraform console(backend 없음), 실제 Compose `version`/`config`가 필요하다.
  도구가 없으면 skip하지 않고 이유와 함께 실패한다.
- 클라이언트 주소 통합과 전체 `pr-ready --project-tests`: 로컬 Docker daemon(Testcontainers)이 필요하다.
  2026-12-04 현재 로컬 daemon이 꺼져 있다. 켤 수 없으면 해당 항목을 `BLOCKED`로 보고하고 CI 결과로 대체 근거를 남긴다.
- 기존 unit child 90초, integration child 180초 한도를 유지한다. 통과시키려고 한도를 늘리거나 재시도로 실패를 숨기지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 0 | 오케스트레이터 | 이 계획 | 전체 | 사람 승인, D-7 1단계 구현 diff 확인 |
| 1 | 단위 실행 에이전트 U | `src/test/java/com/dnd/qello/infrastructure/PushSecretEncodingTest.java`(UNIT-003을 분리하면 같은 패키지 새 파일 1개), `src/test/java/com/dnd/qello/config/OperatorSessionDefaultsTest.java` | UNIT-001~004, 기존 회귀 | 표적 JUnit 단위 실행 |
| 2 | 통합 실행 에이전트 I | `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java` | INT-001~008, INT-011, 기존 fixture 갱신과 회귀 | 표적 통합 실행 |
| 3 | 통합 실행 에이전트 C | `src/integrationTest/java/com/dnd/qello/ForwardedClientAddressIntegrationTest.java`(신규) | INT-009~010 | 표적 통합 실행(Docker daemon 필요) |
| 4 | 독립 검증 에이전트 | 읽기 전용, 별도 보고서 | 전체 | 실제 diff·실행 결과·미실행 항목 대조 |

실행 전에 `.agents/skills/harness-test-run/SKILL.md`와 보고 계약을 읽는다.

- 세 실행자의 소유 파일은 겹치지 않는다.
- 런타임·설정(`user_data.sh.tftpl`, `application-dev.yml`)은 인프라 실행 에이전트의 범위다.
  테스트 실행자가 이 파일을 고쳐서 테스트를 통과시키지 않는다. 고칠 일이 생기면 실패 증거와 함께 오케스트레이터에 돌려보낸다.
- 기존 테스트 헤더의 `Created at`과 이전 source scenario 이력은 보존한다. 새 source scenario 줄만 추가한다.
- 새 메서드에는 `@DisplayName`을 붙인다. 새 파일 헤더에는 생성 시각(ISO 8601)과 source scenario를 적는다.

승인 후 실행 명령:

```bash
./gradlew test --tests com.dnd.qello.infrastructure.PushSecretEncodingTest --tests com.dnd.qello.config.OperatorSessionDefaultsTest --rerun
./gradlew integrationTest --tests com.dnd.qello.infrastructure.PushSecretDeploymentIntegrationTest --rerun
./gradlew integrationTest --tests com.dnd.qello.ForwardedClientAddressIntegrationTest --rerun
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

`--rerun`은 캐시를 건너뛰기 위한 것이다. 실패 자동 재시도가 아니다.
새 케이스는 의도한 회귀에서 실제로 실패하는지 격리 환경에서 확인한다(예: anchor 제거, 재기동 조건 반전).
확인 후 production 바이트를 원상 복원하고 증거를 남긴다.

보고 경로: `docs/reports/tests/gh-394-TEST-PLAN-GH-394-TEST-SERVER-HTTPS.md`(승인 후 실행 단계에서 만든다).

## 10. Completion criteria

- [x] 사람이 이 계획과 테스트 작성·실행을 승인함
- [x] UNIT-001~004, INT-001~011(P0·P1) 구현
- [x] 기존 `PushSecretDeploymentIntegrationTest` fixture에 `tls-domain`을 더해, 1단계 구현 뒤 실패하는 기존 12개를 보장 약화 없이 복구
- [x] 기존 push·좌표·인증 한도 테스트를 삭제·skip·약화하지 않음
- [x] 모든 새 테스트 메서드에 `@DisplayName`
- [x] 테스트 클래스 헤더의 timestamp와 source scenario 확인(기존 이력 보존)
- [x] 단위 테스트 통과
- [x] 통합 테스트 통과(Docker daemon 없이 실행하지 못한 항목은 `BLOCKED`와 이유)
- [x] 회귀 감지력(mutation) 증거
- [x] 잠재 문제 분석(앱, 인프라, 동시성, 외부 API, 장애 복구)
- [x] 테스트 보고서 생성

## 11. Human approval

- Reviewer: @tkv00
- Decision: 계획 승인(세션 대화에서 "계획 승인"). 테스트 작성·실행 허용
- Approved at: `2026-12-04T03:55:26+09:00`
- H-9 결정(@tkv00, 2026-12-04): TLS 미적용 호스트 rollback은 `runtime tls SKIPPED`로 통과시킨다. INT-011 기대값 확정.
- 기존 INT002 분할 결정(@tkv00, 2026-12-04): TLS 단계로 배포가 느려져 전체 통합 실행 중 INT002가 child 180초 한도를
  넘었다(assertion 실패 아님). 한도와 단정은 그대로 두고 케이스 39개와 동시 잠금 시나리오를 두 메서드로 나눈다
  (`prepublicationAndRenameFailures` 15개+잠금, `coordinateKeyParameterLookupFailures` 24개).
- 메서드 길이 분할 결정(@tkv00, 2026-12-04): 커밋 훅의 checkstyle `QELLO-JAVA-SIZE-001`(메서드 50줄)이
  새 `PushSecretEncodingTest.tlsDomainParameterSeparation`(83줄)과 main에 이미 70줄로 있던 기존 INT009
  `validationAndComposeRoundTrip`을 막았다. suppression 없이 단정은 그대로 두고 두 메서드를 각각 나눈다.
