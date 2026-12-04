# Test Plan: TEST-PLAN-GH-377-OPERATOR-OTP

> Created at: `2026-12-04T02:57:54+09:00`
> GitHub Issue: `#377`
> Status: Approved — 사람 승인 완료

## 1. Objective

운영자가 비밀번호에 더해 TOTP 코드를 통과해야 `ROLE_OPERATOR` 세션을 받는지 검증한다.
이 검증이 실패하면 위치기반서비스 운영 배포 전 점검표 첨부 2 1항의 "비밀번호 외 추가 인증"(C5)을 채우지 못한다.
OTP 대기 세션이 운영자 API에 닿거나, OTP 실패가 잠금에 묶이지 않거나, 같은 코드를 다시 쓸 수 있거나, secret이 평문으로 저장·출력되면 2차 인증이 이름만 남는다.

설계 근거는 `docs/adr/0010-require-totp-second-factor-for-operator-login.md`(D1~D9)다.

## 2. Scope

### Included

- `auth/security/otp`: RFC 6238 TOTP 계산·검증(±1 step), Base32 secret 값 객체, 전용 AES-256-GCM key ring과 envelope.
- `auth/config/OperatorOtpProperties`(`qello.auth.operator-otp.*`)와 local·test·dev 설정.
- V39(착수 시 V38, #395 병합 후 변경): `operator_credential.otp_secret_ciphertext`, `otp_last_used_step`, `operator_access_log` 이벤트 CHECK 교체.
- `OperatorCredential`의 OTP 등록·성공 기록과, 비밀번호 성공이 실패 횟수를 지우지 않도록 바꾼 로그인.
- `POST /admin/otp`, `ROLE_OPERATOR_OTP_PENDING` 권한, OTP 성공 시 세션 ID 재발급과 권한 교체.
- 시드 설정 `qello.auth.operator-seed.totp-secret`으로 최초 등록(`OperatorOtpEnrollmentService`).
- 새 오류 코드 `AUT-VAL-006`, `AUT-APP-011`~`013`과 접근 기록 이벤트 `OTP_SUCCEEDED`, `OTP_FAILED`.
- `docs/error-codes.md`, `docs/api/openapi.json` 재생성, ERD·DBML·schema manifest, `AUTH_DESIGN.md`.
- 운영자 로그인 뒤 운영자 API를 호출하는 기존 통합 테스트의 회귀(OTP 단계 helper 적용).

### Excluded

- OTP 분실 복구·재등록 API, WebAuthn·패스키, 이메일·SMS OTP.
- test-server SSM 파라미터 등 Terraform 변경(별도 infra Issue).
- 운영자 경로 허용 IP·VPN 제한(B3).
- OTP 대기 세션 전용 만료 시간. 세션 유휴 만료와 잠금이 상한이다(ADR 단점).
- `/admin/otp` IP 단위 요청 한도. 계정 잠금이 시도 수를 막는다(ADR D5).

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| Issue #377 완료 조건 1 | 비밀번호만 통과한 세션으로 OTP API 외의 `/admin/**`, `/api/v1/operator/**`는 거부 → UNIT-011, INT-002·009 |
| Issue #377 완료 조건 2 | 올바른 TOTP면 세션 ID가 바뀌고 운영자 API 호출(`Clock` 고정) → UNIT-001·009, INT-003 |
| Issue #377 완료 조건 3 | 틀린 코드 5회째 잠금, 같은 time step 재사용 거부 → UNIT-002·007·009, INT-004·005·006 |
| Issue #377 완료 조건 4 | DB secret이 평문과 다르고 로그에 secret이 없다 → UNIT-004·006, INT-007 |
| Issue #377 완료 조건 5 | OTP 성공·실패가 #375 접근 기록에 남는다 → UNIT-013, INT-008 |
| Issue #377 완료 조건 6 | `./harness pr-ready --project-tests` 통과 → 10절 |
| ADR-0010 D1 | 시드 등록, 이미 있으면 덮어쓰지 않음, 미등록 운영자 로그인 거부 → UNIT-010, INT-010 |
| ADR-0010 D2 | key 설정 검증, 회전, dev key 필수 → UNIT-005·006, INT-012 |
| ADR-0010 D3 | 비밀번호 → OTP → 비밀번호 변경 순서 → INT-009 |
| ADR-0010 D5 | 비밀번호 성공은 실패 횟수를 지우지 않음, 비밀번호·OTP 실패 합산 → UNIT-008, INT-004 |
| ADR-0010 D7 | 로그인 응답 `otpRequired`, OTP 응답 `passwordChangeRequired`, 오류 코드 → INT-002·003·013 |
| RFC 6238 부록 B | SHA1 테스트 벡터 → UNIT-001 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 비밀번호 재로그인으로 실패 횟수가 지워져 OTP를 무제한 대입한다 | 2차 인증 무력화 | High(현재 코드 그대로면) | P0 | UNIT-008, INT-004 |
| OTP 대기 세션이 운영자 API·비밀번호 변경 API를 통과한다 | 2차 인증 우회 | Medium | P0 | INT-002·009 |
| 같은 코드를 동시에 보내 두 세션이 모두 통과한다 | 재사용 방지 우회 | Medium | P0 | UNIT-007, INT-006 |
| OTP 실패 카운터 증가가 예외와 함께 롤백된다 | 잠금이 걸리지 않음 | Medium | P0 | `noRollbackFor`, INT-004 |
| secret·코드·key가 로그·예외·응답·접근 기록에 실린다 | 비밀값 유출 | Low | P0 | UNIT-004~006·014, INT-007·008 |
| 다른 운영자 행으로 옮긴 암호문이 복호화된다 | secret 바꿔치기 | Low | P0 | UNIT-006(AAD user_id) |
| OTP 단계 추가로 운영자 API를 쓰는 기존 통합 테스트가 403으로 실패한다 | 대량 회귀, 기대값 수정 유혹 | High | P0 | 8절 helper. 기대값은 OTP 접근 기록 행 추가 외에 바꾸지 않는다. INT-011 |
| 고정 `Clock` 컨텍스트와 실제 시각 컨텍스트에서 helper 코드가 어긋난다 | 간헐 실패 | Medium | P1 | helper가 컨텍스트의 `Clock`으로 코드를 만든다. ±1 step 창 |
| 같은 30초 안에 같은 운영자가 여러 번 OTP를 통과해야 하는 기존 테스트가 재사용 거부에 걸린다 | 간헐 실패 | High | P1 | helper가 코드를 만들기 전에 `otp_last_used_step`을 비운다(테스트 전용) |
| test-server에 OTP key가 없어 배포 후 기동 실패 | dev 중단 | High | P1 | 테스트로 막지 않는다. PR 본문과 후속 infra Issue로 다룬다 |
| V38 번호가 병행 작업(C6 좌표 파기)과 겹친다 | migration 충돌 | Medium | P1 | PR 전에 `origin/main`과 병행 브랜치를 확인해 번호·고정 개수를 맞춘다 |
| OTP 대기 세션이 유휴 만료까지 남는다 | 시도 창 확대 | Medium | P2 | 잠금이 상한이다. 보고서에 적는다 |

## 5. Unit scenarios

담당자는 9절의 실행자다. A는 otp-crypto-persistence-executor, B는 otp-auth-flow-executor다.

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-001 | RFC 6238 부록 B SHA1 secret `12345678901234567890` | 시각 59, 1111111109, 1111111111, 1234567890, 2000000000, 20000000000초의 6자리 코드 | 부록 B 8자리 값의 끝 6자리(`287082`, `081804`, `050471`, `005924`, `279037`, `353130`). 앞자리 0이 보존된다 | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-002 | 같은 secret, 현재 step s | step s−2, s−1, s, s+1, s+2의 코드 검증 | s−1, s, s+1만 일치하고 일치한 step을 돌려준다. s±2는 불일치 | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-003 | 같은 secret | `null`, 빈 값, 5자리, 7자리, 숫자 아닌 문자, 앞뒤 공백, 전각 숫자 | 예외 없이 불일치 | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-004 | Base32 입력 | 대소문자 혼합, `=` padding 유무 / 허용 밖 문자, 128비트, 빈 값 | 같은 바이트로 해독 / `AUT-VAL-006`. 예외 메시지·`toString`에 입력값이 없다(`REDACTED`) | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-005 | key 설정 | current 없음, previous id만 있음, current와 previous id 같음, Base64 아님, 32바이트 아님 / 정상 current·previous | 설정 오류 / key ring 생성. `toString`에 key가 없다 | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-006 | AES-GCM protector, user 7 | 암호화 → 복호화 / 두 번 암호화 / 암호문을 user 8로 복호화 / 1바이트 변조 / 모르는 key id / current를 previous로 내린 key ring으로 예전 암호문 복호화 | 원래 secret / 서로 다른 암호문 / 인증 실패 / 인증 실패 / 알 수 없는 key / 원래 secret. 암호문에 secret 원문 바이트·Base32 문자열이 없고 예외 메시지에 secret·key가 없다 | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-007 | `OperatorCredential` | secret 없는 자격증명에 등록 / 이미 있는 자격증명에 등록 / `recordOtpSuccess(step, at)` / 마지막 step 이하 판정 / `restore` | 등록됨 / 거절(덮어쓰지 않음) / 실패 0·잠금 해제·마지막 로그인 = at·마지막 step = step / step ≤ 마지막이면 사용됨 / 넘긴 값 보존 | P0 | A |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-008 | `Clock.fixed`, fake 저장소, 실패 3회 자격증명 | 올바른 비밀번호 로그인 / secret 없는 운영자 로그인 | 실패 3회·잠금이 그대로, `LOGIN_SUCCEEDED` 기록, userId 반환 / `AUT-APP-013`, `LOGIN_FAILED(AUT-APP-013)` 기록, 실패 횟수 불변. 기존 계정 없음·불일치·잠금·비활성 판정은 그대로 | P0 | B |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-009 | `Clock.fixed`, fake 저장소·protector | OTP 검증: 잠김 / 틀린 코드 / 형식 위반 / 마지막 step 이하 코드 / 조건부 갱신 0행 / 올바른 코드(변경 필요·불필요) / 비활성 계정 / secret 없음 | 423 `AUT-APP-002`, 코드 비교 없음 / `AUT-APP-011`, 실패 1 증가 / 같음 / 같음 / 같음 / `OTP_SUCCEEDED`, 결과의 변경 필요 true·false / `AUT-APP-003` / `AUT-APP-013`. 각 거절은 `OTP_FAILED`와 그 코드로 기록된다 | P0 | B |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-010 | 등록 서비스·시드 runner | secret 없는 운영자 등록 / 이미 등록된 운영자 / 시드 켜짐 + secret 빈 값 / 형식 위반 secret / 설정 `toString` | 암호문 저장 / 변화 없음 / 기동 실패 / `AUT-VAL-006` 기동 실패 / `totpSecret=REDACTED` | P0 | B |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-011 | 접근 거부 핸들러 | OTP 대기 권한 + `AccessDeniedException` / OTP 대기 + CSRF 예외 / 기존 비밀번호 변경·정상 운영자 경우 | 403 `AUT-APP-012` / 공통 403 / 기존과 같음 | P0 | B |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-012 | `SecurityContext` | OTP 대기 권한(principal `"42"`) | 운영자 id 42(접근 기록 대상), OTP 대기 세션 판정 true. 비밀번호 변경 세션 판정은 false | P0 | B |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-013 | 접근 기록 엔트리 | `otpSucceeded`, `otpFailed(code)` / 운영자 없는 `OTP_FAILED` | 이벤트·상태·결과 코드 / 거절 | P0 | B |
| TEST-PLAN-GH-377-OPERATOR-OTP-UNIT-014 | OTP 요청 DTO | `toString` | 코드가 `REDACTED` | P1 | B |

## 6. Integration scenarios

테스트 클래스:

- P: 신규 `OperatorOtpIntegrationTest`. `@ActiveProfiles({"test", "account-persistence"})`, `@Import` 없음(기존 로그인 테스트와 컨텍스트 공유).
- C: 신규 `OperatorOtpClockIntegrationTest`. 고정 `Clock`을 `@Import`해 컨텍스트를 따로 쓴다.
- M: 기존 `FlywayMigrationIntegrationTest`.
- O: 기존 `OpenApiSpecificationIntegrationTest`(재생성, 필요하면 `/admin/otp` 문서 검사 추가).
- D: 기존 `DevProfileBootIntegrationTest`.
- R: 운영자 로그인 뒤 운영자 API를 호출하는 기존 통합 테스트(8절).

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-001 | M | 빈 DB에 전체 migration | V39 카탈로그 조회, CHECK 위반 insert | 최신 버전 39. 두 컬럼 nullable, `otp_last_used_step < 0` 거절. 이벤트 CHECK가 `OTP_SUCCEEDED`·`OTP_FAILED`를 받고 미정의 값은 거절. 운영자 없는 `OTP_FAILED` 거절. V37까지 있던 자격증명 행의 secret은 NULL. CHECK·인덱스 총계 고정값을 갱신한다 | 기존 lifecycle |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-002 | P | 시드 + OTP 등록 + 변경 완료 운영자 | 로그인 → `GET /api/v1/operator/report-cases` → `POST /admin/password` → `POST /admin/logout` | 로그인 200, `data.otpRequired` true. 운영자 API 403 `AUT-APP-012`. 비밀번호 변경 403 `AUT-APP-012`. 로그아웃 200, 이후 같은 쿠키 401 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-003 | C | 같은 운영자 | 로그인 → 고정 시각의 올바른 코드로 `POST /admin/otp` → 이전·새 쿠키로 운영자 API | 200, `data.passwordChangeRequired` false. `SESSION` 값이 바뀐다. 이전 쿠키 401, 새 쿠키 200. DB `otp_last_used_step` = 고정 시각 step, 실패 0, `last_login_at` = 고정 시각 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-004 | C | 같은 운영자 | 틀린 코드 5회 → 올바른 코드 → 비밀번호 로그인 / 별도 운영자: 틀린 비밀번호 2회 → 로그인 → 틀린 코드 3회 | 1~5회 400 `AUT-APP-011`, 5회째 `locked_until` 설정. 올바른 코드 423 `AUT-APP-002`. 로그인 423 / 합산 5회로 잠김. 중간의 비밀번호 성공 뒤에도 실패 2회가 남아 있다 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-005 | C | OTP 성공 1회 뒤 재로그인 | 같은 코드 / 이전 step 코드 | 둘 다 400 `AUT-APP-011`, 실패 횟수 증가. 세션 권한은 OTP 대기 그대로 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-006 | C | 같은 운영자로 로그인한 대기 세션 두 개 | 같은 올바른 코드를 두 스레드에서 동시에 제출(`CountDownLatch`) | 정확히 하나만 200, 다른 하나는 400 `AUT-APP-011`. `otp_last_used_step`은 한 번만 갱신 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-007 | P + 출력 캡처 | 알려진 fixture secret으로 등록 | DB 암호문 조회, key ring으로 복호화 / 시드 등록·로그인·OTP 성공·실패 동안 로그 캡처 | 암호문 ≠ secret 바이트, 암호문에 secret 바이트·Base32 문자열이 없다, 복호화하면 같은 secret. 캡처한 출력에 Base32 secret과 제출한 코드가 없다 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-008 | P/C + `operator_access_log` | INT-002~005 흐름 | 접근 기록 조회 | `OTP_SUCCEEDED POST /admin/otp 200`, `OTP_FAILED 400 AUT-APP-011`, `OTP_FAILED 423 AUT-APP-002`가 운영자 id와 함께 남는다. `/admin/otp`의 `API_CALL` 중복 행이 없다. 대기 세션의 거부된 운영자 API는 `API_CALL 403`. 행 어디에도 코드·secret이 없다 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-009 | P | 시드 + OTP 등록(변경 필요 true) | 로그인 → OTP → 운영자 API → 비밀번호 변경 → 운영자 API | OTP 200 `passwordChangeRequired` true. 운영자 API 403 `AUT-APP-008`. 변경 200. 운영자 API 200 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-010 | P | 시드만 하고 OTP 미등록 | 로그인 → 운영자 API | 로그인 403 `AUT-APP-013`, `LOGIN_FAILED(AUT-APP-013)` 기록, 실패 횟수 불변. 운영자 API 401 | TRUNCATE |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-011 | R | 8절 helper 적용 | `./gradlew integrationTest` 전체 | 전부 통과. 기대값 변경은 OTP 단계 추가로 생기는 접근 기록 행과 로그인 응답 필드 이동뿐이다. `OperatorLoginIntegrationTest`의 계정 열거 방지 검사는 그대로 통과 | 기존 |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-012 | D | dev 프로필 | 합성 OTP key fixture를 `DynamicPropertySource`로 넣고 기동 | 기동 성공. production dev 설정에 기본값을 넣지 않는다 | 기존 |
| TEST-PLAN-GH-377-OPERATOR-OTP-INT-013 | O | 구현 완료 | 스펙 재생성 후 diff | `POST /admin/otp`와 400·401·403·423 응답, 로그인 응답 `otpRequired`, OTP 응답 `passwordChangeRequired`가 들어간다. 예시 코드·secret이 없다 | 없음 |

## 7. Cross-cutting scenarios

### Database and transactions

- OTP 검증 서비스는 로그인과 같이 `@Transactional(noRollbackFor = AuthException.class)`다. 실패 카운터와 `OTP_FAILED` 기록은 예외와 함께 커밋된다(INT-004·008).
- 성공은 조건부 UPDATE 하나로 `otp_last_used_step`, 실패 0, 잠금 해제, `last_login_at`을 바꾼다. 0행이면 재사용으로 보고 실패를 기록한다(UNIT-009, INT-006).
- 세션 ID 재발급과 권한 교체는 검증 트랜잭션이 커밋된 뒤 컨트롤러에서 한다. `changeSessionId`라 세션 생성 시각(절대 만료 기준)이 유지된다.
- 시드 등록은 secret이 NULL일 때만 쓰는 조건부 UPDATE다. 두 인스턴스가 동시에 기동해도 하나만 쓰고 다른 하나는 변화 없음이다.

### Concurrency and idempotency

- 같은 코드 동시 제출은 INT-006이 검증한다.
- 동시 실패 두 건은 `@Version`이 없어 증가 하나를 잃을 수 있다(V5의 기존 결정). INT-004는 순차 요청으로 검증한다.

### External APIs

- 외부 연동은 없다. 인증 앱은 RFC 6238 표준만 맞으면 된다.

### Failure recovery and reconciliation

- 복호화 실패(key 누락·변조)는 OTP 검증을 500으로 실패시키고 세션 권한을 바꾸지 않는다. fail-closed다. 보고서에 운영 대응(key 주입 확인)을 적는다.
- key 회전은 previous key로 읽기만 하고, 재암호화는 #377 범위 밖이다. previous key를 지우기 전에 재등록이 필요하다는 점을 `AUTH_DESIGN.md`에 적는다.
- secret을 잃은 운영자는 DB 운영 절차로 secret을 비우고 시드로 다시 등록한다(범위 밖 절차).

## 8. Test data and isolation

- Fixtures: OTP secret은 RFC 6238 테스트 벡터와 별개의 합성 Base32 값을 테스트 helper 상수로 둔다. 실제 운영자 secret이 아니다. key는 `application-test.yml`·`application-default.yml`(integrationTest)의 합성 32바이트 값이며 좌표·push key와 다르다.
- 기존 통합 테스트 helper(`OperatorTestAccounts`):
  - `enrollOtp(OperatorOtpEnrollmentService, loginId)`: 시드 직후 fixture secret을 등록한다.
  - `otpCode(JdbcTemplate, loginId, Clock)`: `otp_last_used_step`을 비우고 컨텍스트 `Clock`의 현재 step 코드를 만든다. 같은 30초 안의 반복 로그인 때문에 비운다. 테스트 전용이다.
  - 적용 후보: `AppealCaseIntegrationTest`, `FilterReleaseRegistryIntegrationTest`, `ManualReviewPriorityIntegrationTest`, `OperatorAccessLogFailureIntegrationTest`, `OperatorAccessLogIntegrationTest`, `OperatorPasswordChangeIntegrationTest`, `OperatorPasswordExpiryIntegrationTest`, `OperatorReportCaseIntegrationTest`, `OperatorSessionLifetimeIntegrationTest`, `SnapshotHealthMigrationIntegrationTest`, `AuthRateLimitIntegrationTest`, `OperatorLoginIntegrationTest`. 첫 실행에서 실패하는 클래스만 고친다.
  - 허용하는 기대값 변경: 로그인 뒤 OTP 요청 추가, OTP로 생기는 `OTP_SUCCEEDED` 접근 기록 행, 로그인 응답의 `passwordChangeRequired` → OTP 응답 이동. 그 밖의 기대값을 바꿔야 하면 멈추고 보고한다.
  - 추가 승인(2026-12-04, @tkv00, Claude Code 세션 질의 응답): `CoordinateMigrationIntegrationTest`(#388)가 최신 migration을 V37로 가정해 V38에서 실패한다. 기대값은 그대로 두고 flyway target만 `37`로 고정한다.
- Database isolation: 공유 컨텍스트와 클래스별 TRUNCATE(#350). C는 고정 `Clock` 때문에 컨텍스트를 따로 쓴다.
- Clock/randomness: C는 `@Primary Clock.fixed`(실제 현재 시각을 초 단위로 자른 값. 세션 절대 만료와 충돌하지 않게 #376 E와 같은 방식). nonce는 `SecureRandom` 그대로 두고 결과의 상등만 비교하지 않는다.
- External API doubles: 없음.
- Cleanup: 기존 lifecycle.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | 부모 오케스트레이터 | `TASK.md`, ADR-0010, 이 계획 | 계약 | Issue·branch·TASK 일치, `git diff --check` |
| 2 | otp-crypto-persistence-executor (A, 승인 후) | 아래 A 파일 | UNIT-001~007, INT-001 | 실패 테스트 확인 → 구현 → `./gradlew test --tests '*otp*' --tests '*OperatorCredential*'`, `./gradlew integrationTest --tests '*FlywayMigrationIntegrationTest'` |
| 3 | otp-auth-flow-executor (B, A 완료 후) | 아래 B 파일, 테스트 보고서 | UNIT-008~014, INT-002~013 | 실패 테스트 확인 → 구현 → `./gradlew test`, `./gradlew integrationTest`, `./harness check` |
| 4 | otp-verifier (구현 후 독립) | 소스 수정 권한 없음 | 전체 | 실제 diff, JUnit 결과, 범위 밖 파일 불변, `./harness pr-ready --project-tests`, `git diff --check` |

Java 경로 접두사는 `src/main/java/com/dnd/qello/`, 테스트는 `src/test/java/com/dnd/qello/`·`src/integrationTest/java/com/dnd/qello/`다. 이름은 제안이며 바뀌면 이 표를 먼저 고친다.

A 소유 파일:

- 신규 production: `auth/security/otp/TotpSecret.java`, `auth/security/otp/TotpCodeVerifier.java`, `auth/security/otp/OtpSecretKeyRing.java`, `auth/security/otp/OtpSecretProtector.java`, `auth/security/otp/AesGcmOtpSecretProtector.java`, `auth/security/otp/OtpSecretProtectionException.java`, `auth/config/OperatorOtpProperties.java`
- 신규 production: `src/main/resources/db/migration/V39__add_operator_otp.sql`
- 신규 production: `auth/repository/OperatorOtpCredentialRepository.java`(조건부 갱신 두 개. 기존 `OperatorCredentialRepository`에 더하면 범위 밖 테스트 fake가 깨져 나눴다)
- 수정 production: `auth/domain/OperatorCredential.java`, `auth/repository/jpa/OperatorCredentialJpaEntity.java`, `auth/repository/jpa/OperatorCredentialJpaMapper.java`, `auth/repository/jpa/JpaOperatorCredentialRepository.java`, `auth/repository/jpa/SpringDataOperatorCredentialRepository.java`
- 설정: `src/main/resources/application.yml`, `application-local.yml`, `application-dev.yml`(`qello.auth.operator-otp`, `qello.auth.operator-seed.totp-secret` 자리), `src/integrationTest/resources/application-test.yml`, `application-default.yml`
- 문서: `docs/product/data-model/DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `schema-manifest.md`
- 신규 테스트: `auth/security/otp/TotpCodeVerifierTest.java`(UNIT-001~003), `TotpSecretTest.java`(UNIT-004), `AesGcmOtpSecretProtectorTest.java`(UNIT-005~006)
- 수정 테스트: `auth/domain/OperatorCredentialTest.java`(UNIT-007), `FlywayMigrationContractTest.java`, `FlywayMigrationIntegrationTest.java`(INT-001), `NotificationPreferenceMigrationIntegrationTest.java`(V25~V38 적용 수 13 → 14)

B 소유 파일:

- 신규 production: `auth/service/OperatorOtpVerificationService.java`, `auth/service/OperatorOtpEnrollmentService.java`, `auth/web/OperatorOtpRequest.java`, `auth/web/OperatorLoginResponse.java`
- 수정 production: `auth/error/AuthErrorCode.java`, `auth/domain/OperatorAccessEvent.java`, `auth/domain/OperatorAccessLogEntry.java`, `auth/service/OperatorLoginService.java`, `auth/service/OperatorLoginResult.java`, `auth/config/OperatorSeedProperties.java`, `auth/config/OperatorSeedRunner.java`, `auth/config/SecurityConfiguration.java`, `auth/web/OperatorLoginController.java`, `auth/web/OperatorLoginApiSpec.java`, `auth/web/OperatorSessionResponse.java`, `auth/web/OperatorAccessContext.java`, `auth/web/AuthEntryPoints.java`
- 문서: `docs/error-codes.md`, `docs/api/openapi.json`(재생성), `docs/product/AUTH_DESIGN.md`, `docs/adr/README.md`(목록)
- 수정 테스트: `auth/service/OperatorLoginServiceTest.java`(UNIT-008), `auth/web/AuthEntryPointsTest.java`(UNIT-011), `auth/web/OperatorAccessContextTest.java`(UNIT-012), `auth/domain/OperatorAccessLogEntryTest.java`(UNIT-013)
- 신규 테스트: `auth/service/OperatorOtpVerificationServiceTest.java`(UNIT-009), `auth/service/OperatorOtpEnrollmentServiceTest.java`·`auth/config/OperatorSeedRunnerTest.java`(UNIT-010), `auth/web/OperatorOtpRequestTest.java`(UNIT-014)
- 신규 통합 테스트: `OperatorOtpIntegrationTest.java`(INT-002·007~010), `OperatorOtpClockIntegrationTest.java`(INT-003~006)
- 수정 통합 테스트: `OperatorTestAccounts.java`(8절 helper), 8절 적용 후보(INT-011), `DevProfileBootIntegrationTest.java`(INT-012, 합성 key fixture 주입만), `OpenApiSpecificationIntegrationTest.java`(INT-013)
- 보고서: `docs/reports/tests/gh-377-TEST-PLAN-GH-377-OPERATOR-OTP.md`

INT-011에서 helper 적용 외의 이유로 기존 테스트가 실패하면 기대값을 고치지 않고 원인을 보고한다. 테스트 삭제·skip·suppression은 하지 않는다.

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성
- [ ] `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` 통과

## 11. Human approval

가정(ASSUMED, 승인 시 함께 확정):

- 검사 순서는 잠금 → secret 존재 → 계정 활성 → 코드(형식·창·재사용) → 조건부 갱신이다.
- OTP 대기 세션은 `POST /admin/otp`, `POST /admin/logout`만 통과하고 `POST /admin/password`도 막힌다.
- OTP 단계에서 잠겨도 대기 세션을 끊지 않는다. 잠금이 풀리면 같은 세션으로 다시 시도할 수 있다.
- 로그인 응답의 `userId`는 유지한다.

승인할 결정: ADR-0010의 D4~D9(추천안). D1~D3은 2026-12-04 사용자 질의로 정해졌다.

- Reviewer: `tkv00`
- Decision: 승인. ADR-0010 D4~D9를 추천안대로 확정하고 위 가정도 함께 확정한다.
- Approved at: `2026-12-04T03:01:19+09:00`
