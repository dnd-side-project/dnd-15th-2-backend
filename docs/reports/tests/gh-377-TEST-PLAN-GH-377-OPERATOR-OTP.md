# Test Report: TEST-PLAN-GH-377-OPERATOR-OTP

> Created at: `2026-12-04T04:30:00+09:00`
> GitHub Issue: `#377`
> Branch: `feat/gh-377-operator-otp`
> Commit: base `6cf8297b`(origin/main). 첫 단위·통합 실행은 미커밋 변경에서 했고, `pr-ready`는 구현 커밋 두 개 뒤에 실행했다

## 1. Executive summary

- Result: `PARTIAL` — #377 시나리오 27개와 회귀 대상은 모두 통과했다. 범위 밖 `PushSecretDeploymentIntegrationTest`가 origin/main에서도 로컬로 실패해 전체 통합 실행은 실패로 끝났다(5절)
- Tested scope:
  - TOTP 계산·검증: RFC 6238 SHA1 벡터, ±1 step 창, 형식 위반 입력.
  - Base32 secret 해독, 160비트 하한, `toString` 가림.
  - 전용 AES-256-GCM key ring: 설정 검증, 독립 JCE 복호화, AAD(user id) 불일치·변조·모르는 key 거절, previous key 회전.
  - V38: `otp_secret_ciphertext`·`otp_last_used_step` 컬럼, 접근 기록 이벤트 CHECK 교체, 기존 자격증명은 미등록 상태.
  - 로그인 2단계: 비밀번호 성공은 실패 횟수를 지우지 않고 OTP 대기 세션만 준다. OTP 성공 때만 세션 ID 재발급과 권한 교체.
  - OTP 대기 세션의 `/admin/**`·`/api/v1/operator/**` 거부(403 `AUT-APP-012`), CSRF 거부는 공통 403 유지.
  - 비밀번호·OTP 실패 합산 5회 잠금, 같은 step 재사용 거부, 같은 코드 동시 제출 중 하나만 통과.
  - secret·코드가 DB 평문·로그·예외·접근 기록에 없음.
  - 접근 기록 `OTP_SUCCEEDED`·`OTP_FAILED`, `/admin/otp`의 `API_CALL` 제외.
  - 시드 등록(이미 있으면 덮어쓰지 않음), 미등록 운영자 로그인 거부(403 `AUT-APP-013`).
  - 비밀번호 → OTP → 비밀번호 변경 순서.
  - dev 프로필 key 필수 기동, OpenAPI 재생성.
  - 운영자 로그인을 쓰는 기존 통합 테스트 회귀(INT-011).
- Unverified scope:
  - 실제 인증 앱(Google Authenticator 등)과의 상호 운용. RFC 벡터와 고정 secret 코드로만 확인했다.
  - test-server·운영 DB에 V38 적용과 실제 OTP key 주입. key 주입은 별도 infra Issue다.
  - 실제 브라우저에서 OTP 화면·세션 쿠키 교체.
  - DBML 파서 검증. 저장소에 도구가 없다.
- Release recommendation: 코드 리뷰와 PR 승인 뒤 병합 가능하다. 단, test-server에 OTP key와 운영자 seed secret을 먼저 주입해야 한다. key가 없으면 dev 프로필이 기동하지 않는다. 프론트는 로그인 응답의 `otpRequired`를 보고 OTP 화면으로 넘어가야 하고, `passwordChangeRequired`는 OTP 응답에서 읽어야 한다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | Gradle toolchain Java 21 |
| Spring Boot | 3.5.16 (Spring Security 6.5, spring-session-jdbc) |
| Database | Testcontainers `postgis/postgis:16-3.5-alpine`(로컬 Docker Desktop), 클래스 시작 전 TRUNCATE(#350) |
| Test runner | JUnit 5, MockMvc, AssertJ, Mockito(seed runner 단위 테스트) |

OTP key와 secret은 테스트 전용 합성 값이다. 실제 운영자 secret이나 key가 아니다.

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test` | PASS | 1,972, 실패·오류·skip 0 | 약 2분 | `build/test-results/test` |
| `./gradlew integrationTest` | FAIL(범위 밖 2건) | 1,045 중 실패 3(전부 `PushSecretDeploymentIntegrationTest`), skip 0 | 26분 52초 | `build/test-results/integrationTest` |
| `./harness check` | PASS(첫 실행의 JUnit 정책 실패 1건 수정 후) | - | - | 콘솔 |
| `./harness pr-ready --project-tests` | FAIL(범위 밖 1건) | 단위 1,972 실패 0 / 통합 1,045 중 실패 1(`PushSecretDeploymentIntegrationTest` INT002), skip 0. 정책·convention·hook 검사 통과 | 25분 37초(Gradle) | 커밋 3개 뒤 실행. PyYAML이 있는 Homebrew Python 3.11과 Docker CLI를 PATH 앞에 두었다(#376과 같은 로컬 조치) |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `TotpCodeVerifierTest` | RFC 6238 부록 B SHA1 여섯 시각 |
| UNIT-002 | PASS | `TotpCodeVerifierTest` | s−1·s·s+1만 일치 |
| UNIT-003 | PASS | `TotpCodeVerifierTest` | null·빈 값·5/7자리·문자·공백·전각 숫자 |
| UNIT-004 | PASS | `TotpSecretTest` | 대소문자·padding, 128비트 거절, `REDACTED` |
| UNIT-005 | PASS | `AesGcmOtpSecretProtectorTest` | 잘못된 key 설정 |
| UNIT-006 | PASS | `AesGcmOtpSecretProtectorTest` | 독립 JCE 복호화, AAD·변조·회전·잘린 envelope |
| UNIT-007 | PASS | `OperatorCredentialTest` | 1회 등록, 사용 step 판정, restore |
| UNIT-008 | PASS | `OperatorLoginServiceTest` | 비밀번호 성공은 실패 3회 유지, 미등록 403 |
| UNIT-009 | PASS | `OperatorOtpVerificationServiceTest` | 잠금·불일치·형식·재사용·경합 패배·성공·비활성·미등록 |
| UNIT-010 | PASS | `OperatorOtpEnrollmentServiceTest`, `OperatorSeedRunnerTest` | 등록·덮어쓰기 없음·잘못된 secret 기동 실패 |
| UNIT-011 | PASS | `AuthEntryPointsTest` | 대기 세션 403 `AUT-APP-012`, CSRF 공통 403 |
| UNIT-012 | PASS | `OperatorAccessContextTest` | 대기 세션 운영자 id |
| UNIT-013 | PASS | `OperatorAccessLogEntryTest` | OTP 엔트리 상태·결과 코드 |
| UNIT-014 | PASS | `OperatorOtpRequestTest` | 코드 `REDACTED` |
| INT-001 | PASS | `FlywayMigrationIntegrationTest`, `FlywayMigrationContractTest` | 최신 38, CHECK 142 |
| INT-002 | PASS | `OperatorOtpIntegrationTest` | 대기 세션 제한 |
| INT-003 | PASS | `OperatorOtpClockIntegrationTest` | 세션 ID 교체, 생성 시각 유지 |
| INT-004 | PASS | `OperatorOtpClockIntegrationTest` | OTP 5회, 비밀번호 2 + OTP 3 합산 잠금 |
| INT-005 | PASS | `OperatorOtpClockIntegrationTest` | 같은 step 재사용 거부 |
| INT-006 | PASS | `OperatorOtpClockIntegrationTest` | 동시 제출 하나만 200 |
| INT-007 | PASS | `OperatorOtpIntegrationTest` | 암호문·로그·접근 기록에 secret·코드 없음 |
| INT-008 | PASS | `OperatorOtpIntegrationTest`, `OperatorOtpClockIntegrationTest` | 접근 기록 이벤트 순서와 결과 코드 |
| INT-009 | PASS | `OperatorOtpIntegrationTest` | 비밀번호 → OTP → 변경 |
| INT-010 | PASS | `OperatorOtpIntegrationTest` | 미등록 403 `AUT-APP-013` |
| INT-011 | PASS | 8절 적용 후보 12개 클래스 | 아래 7절 |
| INT-012 | PASS | `DevProfileBootIntegrationTest` | 합성 key fixture 주입 |
| INT-013 | PASS | `OpenApiSpecificationIntegrationTest` | `/admin/otp` 계약, 예시 값 없음 |

## 5. Failures and diagnostics

- `CoordinateMigrationIntegrationTest`(#388) INT-001~003: 수정 전 첫 실행에서 실패했다. 최신 migration을 V37로 가정한 테스트라 V38을 더하자 적용 수(37)와 checksum 비교가 어긋났다. 승인을 받아 flyway target을 `37`로 고정했고 재실행에서 4개 모두 통과했다.
- `TotpSecretTest`: `./harness check`의 JUnit 정책이 여러 줄 `@ValueSource` 뒤의 `@DisplayName`을 찾지 못했다. `@ParameterizedTest` 바로 뒤로 옮겨 통과했다.
- `PushSecretDeploymentIntegrationTest`(#364·#390, `infrastructure` 패키지) INT002(180초 timeout)·INT012(Python sandbox assertion), 전체 실행에서는 INT011도 실패했다. #377은 이 테스트와 `scripts/`·`infra/`를 바꾸지 않았다. 같은 로컬 환경의 origin/main(`6cf8297b`) 임시 worktree에서도 INT002·INT012가 같은 방식으로 실패했다. #376 보고서의 로컬 조치(PyYAML이 있는 Homebrew Python 3.11과 Docker CLI를 PATH 앞에 둠)로도 같았다. PR #389의 CI `test`는 통과했다. 로컬 환경 의존 문제로 보고 #377에서는 고치지 않는다. 후속 확인이 필요하다.

## 6. Potential issues

### Application code

- OTP 대기 세션은 운영자 세션과 같은 유휴 만료(8시간)를 쓴다. 대기 상태가 오래 남아도 실패 5회 잠금이 시도 상한이다. 대기 세션만 짧게 끊는 것은 후속 검토 대상이다.
- 동시 실패 두 건은 `@Version`이 없어 증가 하나를 잃을 수 있다(V5의 기존 결정). 순차 대입은 잠금으로 막힌다.

### Infrastructure and resource limits

- dev 프로필은 OTP key 기본값이 없어 key가 없으면 기동에 실패한다(의도). test-server 배포 전에 SSM 주입이 필요하다. 별도 infra Issue로 다룬다.

### Database and migrations

- V38 번호는 병행 작업 C6(좌표 파기 인덱스)와 겹칠 수 있다. 먼저 병합되는 쪽이 V38을 쓰고, 나중 쪽이 번호와 고정 개수(Flyway 계약·통합 테스트, NotificationPreference 적용 수)를 올린다.
- `CoordinateMigrationIntegrationTest`(#388)는 최신 migration을 V37로 가정해 V38에서 실패했다. 계획 8절 밖 변경이라 멈추고 질의했고, 승인(2026-12-04, @tkv00)에 따라 기대값은 그대로 두고 flyway target만 `37`로 고정했다.

### Concurrency and idempotency

- 같은 코드 동시 제출은 조건부 UPDATE로 하나만 통과한다. 진 요청은 이긴 요청이 커밋한 행을 다시 읽어 실패를 더한다(INT-006, UNIT-009).

### Transactions and event ordering

- OTP 검증은 `noRollbackFor = AuthException.class`다. 실패 카운터와 `OTP_FAILED` 기록은 예외와 함께 커밋된다.
- 세션 ID 재발급은 검증 트랜잭션 커밋 뒤 컨트롤러에서 한다. 커밋 뒤 세션 저장이 실패하면 OTP step은 소비됐지만 세션은 대기 상태로 남는다. 운영자는 다음 step 코드로 다시 시도하면 된다.

### External APIs

- 없음. 인증 앱은 RFC 6238 표준만 따르면 된다.

### Failure recovery and reconciliation

- 복호화 실패(key 누락·변조)는 500으로 실패하고 세션 권한을 바꾸지 않는다(fail-closed). 운영 대응은 key 주입 확인이다.
- key 회전은 previous key로 읽기만 한다. previous key를 지우기 전에 재등록이 필요하다(`AUTH_DESIGN.md` 5.3).
- secret을 잃은 운영자는 DB 운영 절차로 secret을 비우고 시드로 다시 등록한다. 복구 API는 범위 밖이다.

## 7. Regression and residual risk

- INT-011 기대값 변경은 계획 8절이 허용한 세 가지뿐이다: 로그인 뒤 OTP 요청 추가, `OTP_SUCCEEDED` 접근 기록 행(`OperatorAccessLogIntegrationTest` INT-008·012·014, `OperatorAccessLogFailureIntegrationTest` INT-017), `passwordChangeRequired`의 OTP 응답 이동(`OperatorPasswordChangeIntegrationTest` INT-002·003·009, `OperatorPasswordExpiryIntegrationTest` INT-008).
- `AuthRateLimitIntegrationTest`는 OTP 등록만 더했다. 비밀번호 단계까지만 검증하므로 OTP 요청은 없다.
- `OperatorSessionLifetimeIntegrationTest` INT-006(만료 쿠키로 재로그인)은 비밀번호 단계의 새 세션만 확인하므로 OTP 요청을 더하지 않았다.
- #376 UNIT-009(로그인 응답의 변경 필요 판정) 단위 테스트는 판정이 OTP 단계로 옮겨 `OperatorOtpVerificationServiceTest`로 옮겼다.
- `CoordinateMigrationIntegrationTest` flyway target 고정(5절·6절).

## 8. Artifacts

- Test plan: `docs/test-plans/gh-377-TEST-PLAN-GH-377-OPERATOR-OTP.md`
- CI run: PR 생성 후 GitHub Actions
- Related ADR: `docs/adr/0010-require-totp-second-factor-for-operator-login.md`
- V38 반영 후 문서 해시(2026-12-04, 저장소 파일의 SHA-256):
  - `docs/product/data-model/direction_communication.dbml`: `926ae4d7a72500685c4b719dd966eeab7c18812aa9fafd25533b94fb944ef98c`
  - `docs/product/data-model/DIRECTION_COMMUNICATION_ERD.md`: `94cfb1b1e5ccc64428cf13e7fad7d46a399ac821f91762f78921765d07036279`
- PR: 생성 후 연결

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨(test-server OTP key 주입 infra Issue는 PR 뒤 생성)
- [ ] 실행 결과와 PR 설명이 일치함
