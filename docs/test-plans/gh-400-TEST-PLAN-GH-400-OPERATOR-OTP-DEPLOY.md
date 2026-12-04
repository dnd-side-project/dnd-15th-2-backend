# Test Plan: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY

> Created at: `2026-12-04T15:20:00+09:00`
> GitHub Issue: `#400`
> DESIGN-ID: `D-9`
> Status: `APPROVED` — 2026-12-04, @tkv00 (T1~T5 추천안). 테스트 코드 작성·실행 승인.
> Approval evidence: https://github.com/dnd-side-project/dnd-15th-2-backend/issues/400#issuecomment-7402822429
> Design approval: @tkv00, 2026-12-04, Issue #400 comment 7402762169. 설계 승인은 테스트 계획 승인을 대신하지 않는다.

## 1. Objective

운영자 OTP key 2개와 시드 비밀 3개가 가짜 SSM에서 기존 배포 runtime을 거쳐 `.env`와 app Compose environment까지
정확히 전달되는지, 1단계 시드 상수(`QELLO_AUTH_OPERATOR_SEED_ENABLED=false` 등)가 두 배포 경로에 같이 들어가는지,
형식이 틀린 값이면 게시 전에 멈추는지, 기존 push·좌표·DB·auth 값이 보존되는지, rollback이 SSM을 다시 읽지 않는지,
비밀값이 출력·payload로 새지 않는지를 검증한다. 또 `QELLO_AUTH_OPERATOR_SEED_*` 환경변수 이름이 실제로
`qello.auth.operator-seed.*`에 묶이는지 확인한다(SEC-D9-06).

D-5·D-6 구조를 재사용한다. JUnit 5가 실제 `user_data.sh.tftpl` runtime과 `deploy-test-server.yml` deploy step을
격리된 Python subprocess로 실행한다.

## 2. Scope

### Included

- 기존 `PushSecretEncodingTest`, `PushSecretDeploymentIntegrationTest` 확장.
- 새 binding 단위 테스트 1개(`src/test/java/com/dnd/qello/auth/config/OperatorSeedEnvironmentBindingTest.java`).
- OTP key·key ID 형식, OTP key와 push AES/HMAC·좌표 key 분리, 시드 login ID·비밀번호(#376 규칙)·TOTP secret 형식.
- 시드 상수 다섯 개의 두 경로 전달과 effective Compose 값 일치.
- 두 번째 정상 갱신, rollback·pending·previous, 비밀 비노출 회귀.

### Excluded

- 실제 AWS·SSM·서버·실제 key 접근, Terraform plan/apply·State.
- 앱의 OTP 암복호화·TOTP 검증·운영자 로그인(#397), 시드 runner의 계정 생성 동작(앱 테스트 몫).
- 실효 IAM·Environment secret scope·OTP key fingerprint 대조(D-9 §7의 사람 절차).
- Terraform version validation·`prevent_destroy`·14개 IAM 목록은 정적 검증과 독립 검증 몫이다. Java fixture에 Terraform
  source-grep 테스트를 넣지 않는다.
- 2단계(`ENABLED=true`) 동작. 후속 Issue에서 다룬다.

## 3. Source requirements

| Source | Requirement |
| --- | --- |
| Issue #400, TASK | OTP key 2개 + 시드 비밀 3개 전달, 기존 값 보존, #397 선행 |
| D-9 §2 | SecureString 5개, 1단계 `ENABLED=false`, 비밀 아닌 시드 값은 runtime 상수 |
| D-9 §2 runtime 3 | key ID 비공백·NUL 없음·UTF-8 255바이트 이하, key canonical Base64 32바이트, push·좌표 key와 다른 값 |
| D-9 §2 runtime 3 | login ID: 앞뒤 공백 없음·소문자·50자 이하. 비밀번호: `OperatorPasswordPolicy`와 같은 규칙. TOTP secret: Base32, 끝 `=` 선택, 20바이트 이상 |
| PR #397 `application-dev.yml` | `QELLO_OPERATOR_OTP_CURRENT_KEY_ID`, `QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64` 필수 |
| `OperatorSeedProperties`(main) | prefix `qello.auth.operator-seed`, 필드 enabled·loginId·password·nickname·coarseRegionCode·locale·timezone. `totpSecret`은 #397에서 추가 |
| D-5·D-6 테스트 계획 | 기존 UNIT 4 + D6 UNIT 4, INT 13 보존 |

환경변수 이름 7개(OTP 2개, 시드 비밀 3개)와 시드 상수 이름 5개는 앱 계약에서 독립적으로 정의한 기대값이다. production의
`RUNTIME_KEYS` 목록을 그대로 기대값으로 쓰지 않는다. 목록에서 하나가 빠져도 테스트가 통과하는 일을 막기 위해서다.

## 4. Risk inventory

| Risk | Impact | Priority | Evidence |
| --- | --- | --- | --- |
| runtime 목록만 늘리고 부팅 map이나 override를 빠뜨림 | #397 배포 시 기동 실패 | P0 | 두 경로에서 새 값 exact equality |
| 시드 상수가 deploy 경로에 안 들어감(settings에 defaults 없음) | 시드 설정 누락·기동 실패 | P0 | deploy 경로 effective 환경에 상수 5개 |
| 1단계인데 `ENABLED`가 `true`로 들어감 | #397 전 비밀번호만으로 로그인하는 운영자 생성 | P0 | 두 경로 모두 `false` |
| 형식 검사가 느슨함 | 앱 기동 실패(dev 중단) | P0 | 경계값 matrix |
| OTP key가 push·좌표 key와 같아도 통과 | 목적별 key 분리 훼손 | P0 | 세 key 각각 동일 시 거부 |
| 새 관리 key가 보존 검사에 걸림 | 두 번째 정상 배포 실패 | P0 | 다른 값 세트로 재배포 성공 |
| rollback이 SSM을 다시 읽음 | 보관 세트가 아닌 최신값 주입 | P0 | get-parameter 증가 0 |
| 출력·payload에 TOTP secret·비밀번호 노출 | 2차 인증 무력화 | P0 | sentinel 미노출 |
| 환경변수 legacy 이름이 binding 안 됨 | 2단계에서 시드가 꺼지거나 필수 값 누락 | P1 | Spring Binder로 실제 binding |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-UNIT-001 | OTP key ID의 ASCII·다중 바이트 255/256바이트 경계, 빈 값·공백·NUL | 실제 OTP 입력 검증 | 255바이트 이하만 수용, 문자 수로 판정하지 않음 | P0 | U |
| ...-UNIT-002 | canonical Base64 32바이트 정상, decoded 0/16/31/33바이트, 잘못된 alphabet·padding·noncanonical pad bit·공백 | 실제 OTP key 검증 | 정상만 수용, 오류 원문 미노출 | P0 | U |
| ...-UNIT-003 | OTP key가 push AES·push HMAC·좌표 key 각각과 같은 경우와 모두 다른 대조군 | 실제 key 분리 검증 | 세 경우 모두 거부, 대조군 수용 | P0 | U |
| ...-UNIT-004 | login ID: 대문자 포함, 앞뒤 공백, 51자, 빈 값 / 50자 소문자 정상 | 실제 시드 검증 | 정상만 수용 | P0 | U |
| ...-UNIT-005 | 비밀번호: 비ASCII, 73자, login ID와 대소문자만 다름, 1종, 2종 9자/10자, 3종 7자/8자, 72자 정상 | 실제 시드 검증 | `OperatorPasswordPolicy` 경계와 같은 판정 | P0 | U |
| ...-UNIT-006 | TOTP secret: 19바이트/20바이트 경계, 소문자, 끝 `=` 있음·없음, 알파벳 밖 문자(`0`, `1`, `8`, 공백), 중간 `=` | 실제 시드 검증 | 20바이트 이상 Base32만 수용 | P0 | U |
| ...-UNIT-007 | 기존 `.env`에 새 다섯 비밀·시드 상수 중복 할당·CRLF·무관한 multiline | 실제 `update_env` 두 번 실행 | 해당 할당만 교체, 무관한 값 보존, 재실행 결과 동일 | P0 | U |
| ...-UNIT-008 | `QELLO_AUTH_OPERATOR_SEED_ENABLED`·`_LOGIN_ID`·`_PASSWORD`·`_NICKNAME`·`_COARSE_REGION_CODE`·`_LOCALE`·`_TIMEZONE`만 든 환경변수 형식 property source | Spring `Binder`로 `OperatorSeedProperties` binding | 각 필드에 같은 값, `enabled`는 boolean으로. 이름 하나를 틀리면 해당 필드가 비는 대조군 | P1 | B |

UNIT-001~007은 `PushSecretEncodingTest`가, UNIT-008은 새 binding 테스트가 소유한다. 새 검증 함수 이름을 계획에서
강제하지 않는다. UNIT-008은 실제 환경변수를 바꾸지 않고 `SystemEnvironmentPropertySource`에 합성 map을 넣는다.
`totpSecret` 필드는 #397 병합 후 rebase 때 같은 테스트에 더한다(지금 main에는 필드가 없다).

## 6. Integration scenarios

모두 `PushSecretDeploymentIntegrationTest`(Owner I). 실제 Compose `config`를 쓰고 AWS·pull·up·health만 double로 대체한다.

| Scenario ID | Setup | Action | Expected | Priority |
| --- | --- | --- | --- | --- |
| TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY-INT-001 | 기존 env/DB/auth, push 5, 좌표 2, 새 5 유효 | 기존 호스트 정상 배포 | `.env`·override·effective 환경에 새 다섯 값과 시드 상수 다섯 개(`ENABLED=false`) 정확 일치, 기존 값·DB 서비스 보존 | P0 |
| ...-INT-002 | 정상 세트 뒤 새 다섯 응답 각각 ParameterNotFound·빈 값·NUL·형식 오류 | 정상 배포 시도 | 실패, active·backup 파일 바이트 보존, app 재생성 없음. 다섯 필드를 하나씩 바꿔 검사 | P0 |
| ...-INT-003 | 같은 합성 SSM map, 부팅 template 변수에 새 이름 5개 | Terraform 렌더 부팅 경로와 raw workflow 경로 실행 | runtime 정의 AST 일치, 렌더 payload 16 KiB 이하 유지, 두 경로 effective 환경 동일(새 5 + 상수 5) | P0 |
| ...-INT-004 | 새 값이 든 이전·현재 세트, 현재 SSM은 변경 또는 실패 | `image_sha` 지정 workflow rollback | 보관 세트 정확 복원, get-parameter 증가 0. 새 값이 없는 legacy 세트도 복원 | P0 |
| ...-INT-005 | A 세트 정상 배포 후 B 세트(새 다섯 값 모두 다름) | 정상 갱신과 같은 입력 재배포 | B로 갱신 성공, 중복 할당 없음, 직전 성공 세트 하나만 보관 | P0 |
| ...-INT-006 | 새 OTP key·TOTP secret·비밀번호 sentinel, AWS·JSON·Compose 오류 double | 정상과 각 오류 경로 | stdout·stderr·원격 출력·SSM payload·진단 파일에 sentinel 없음 | P0 |
| ...-INT-007 | 부모 환경에 새 다섯 변수와 시드 상수 오염값 | 정상 배포 | runtime이 정한 값 사용, 부모 값으로 채워지지 않음 | P0 |

기존 INT001~013은 primary owner를 유지하고 필요한 입력 행·assertion을 더한다. 위 7개 ID는 계약 수이며 새 메서드
7개를 강제하지 않는다.

## 7. Cross-cutting scenarios

- Database: fixture는 DB에 접속하지 않는다. DB Compose 정의 보존과 app만 재생성하는지 확인한다.
- Transaction: `.env`·override 두 rename은 원자적이지 않다. 기존 INT002·INT007의 중간 실패 복구를 새 값과 함께 회귀 실행한다.
- Concurrency: 기존 lock 충돌 시나리오를 새 값과 함께 회귀 실행한다. sleep·polling을 새로 넣지 않는다.
- External API: aws double은 argv·응답·exit code만 흉내 낸다. 검증 결과를 double이 대신 만들지 않는다.
- Failure recovery: 조회·형식 오류는 게시 전 실패, rename·health 오류는 게시 후 복구로 구분한다.

## 8. Test data and isolation

- 고정 합성 바이트 배열로 만든 서로 다른 32바이트 key(OTP, push AES, push HMAC, 좌표)만 쓴다.
- TOTP secret, 비밀번호, login ID도 합성 값이다. 실제 운영자 정보나 Environment secret 값을 복사하지 않는다.
- 시나리오별 `@TempDir` sandbox, 격리된 child 환경. 실제 AWS 실행 파일을 부르지 않는다.
- 합성 비밀을 둘 수 있는 파일은 `.env`, fixture 응답 저장소, previous/pending JSON뿐이다.
- 실패 메시지가 합성 비밀 원문을 다시 출력하지 않게 요약한다.

### 실행 의존성

- 단위: Java 21/JUnit 5, Python 3 표준 라이브러리. binding 테스트는 Spring Boot 테스트 의존성만 쓴다(컨텍스트 기동 없음).
- 통합: Python 3/PyYAML, Terraform console, Docker Compose. 미설치면 skip하지 않고 실패로 보고한다.
- 형제 세션 기록에 따르면 로컬 `PushSecretDeploymentIntegrationTest` INT002·INT012가 origin/main에서도 실패한다(시간 초과,
  로컬 Docker 부하 추정). 실행 전에 origin/main 기준선을 같은 환경에서 측정해 회귀와 구분하고 보고서에 둘 다 남긴다.
  기준선에서도 실패하는 테스트를 skip·약화하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs |
| --- | --- | --- | --- |
| 0 | 오케스트레이터 | 이 계획, 보고서 | 전체 |
| 1 | 단위 실행 에이전트 U | `src/test/java/com/dnd/qello/infrastructure/PushSecretEncodingTest.java` | UNIT-001~007 + 기존 8개 회귀 |
| 2 | binding 실행 에이전트 B | `src/test/java/com/dnd/qello/auth/config/OperatorSeedEnvironmentBindingTest.java`(신규) | UNIT-008 |
| 3 | 통합 실행 에이전트 I | `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java` | INT-001~007 + 기존 13개 회귀 |
| 4 | 독립 검증 에이전트 | 읽기 전용 | 전체 |

runtime·Terraform을 고쳐야 테스트가 통과하면 테스트 실행자가 고치지 않고 오케스트레이터에 증거와 함께 돌려준다.
기존 header의 Created at·source scenario 이력은 보존하고 D-9 source scenario를 더한다. 새 메서드에는 `@DisplayName`을 붙인다.

```bash
./gradlew test --tests com.dnd.qello.infrastructure.PushSecretEncodingTest --tests com.dnd.qello.auth.config.OperatorSeedEnvironmentBindingTest --rerun
./gradlew integrationTest --tests com.dnd.qello.infrastructure.PushSecretDeploymentIntegrationTest --rerun
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

보고서: `docs/reports/tests/gh-400-TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY.md`.

## 10. Completion criteria

- [ ] 이 계획을 사람이 승인함
- [ ] UNIT 8개·INT 7개 계약을 구현하거나 기존 owner에 확장함
- [ ] 기존 push·좌표 단위 8개, 통합 13개 보장을 삭제·skip·약화하지 않음
- [ ] 두 전달 경로, 실제 Compose, `image_sha` rollback 증거
- [ ] 1단계 `ENABLED=false` 증거
- [ ] 표적·전체 검사 결과를 실제 수치로 보고, origin/main 기준선과 구분
- [ ] 실행 보고서와 독립 검증

## 11. Human approval

- Reviewer: @tkv00
- Decision: `APPROVED` — T1~T5 추천안대로 승인
- Approved at: 2026-12-04
- Approval evidence: https://github.com/dnd-side-project/dnd-15th-2-backend/issues/400#issuecomment-7402822429

| ID | 결정 | 추천 |
| --- | --- | --- |
| T1 | 테스트 소유 범위 | 기존 fixture 2개 확장 + binding 테스트 1개 신규 |
| T2 | 필수 시나리오 | UNIT-001~007·INT-001~007 P0, UNIT-008 P1 전부 구현 |
| T3 | 격리 경계 | 실제 runtime·Compose·template + AWS double. live 검증은 사람 절차 |
| T4 | 기존 로컬 실패(INT002·INT012) 처리 | origin/main 기준선을 같이 측정해 보고, 기준선에서도 실패하면 PR에 기록하고 pre-push 우회 여부는 사람이 정함 |
| T5 | 실행 명령 | §9 전체 |

승인 범위에 실제 key 생성·등록, AWS 조회·배포, Terraform plan/apply는 들어가지 않는다.
