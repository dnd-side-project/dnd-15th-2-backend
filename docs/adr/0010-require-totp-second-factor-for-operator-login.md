---
id: ADR-0010
title: 운영자 로그인에 TOTP 2차 인증을 두고 secret을 앱에서 암호화한다
status: accepted
category: SECURITY
date: 2026-12-04
tags: [auth, operator, otp, totp, encryption, key-rotation]
related: ["#377", "#375", "#376", "#388", "ADR-0006", "ADR-0009"]
---

# ADR-0010. 운영자 로그인에 TOTP 2차 인증을 두고 secret을 앱에서 암호화한다

> **요약**
> - **무엇을**: 운영자 로그인을 비밀번호 → TOTP 두 단계로 나눈다. 비밀번호만 통과한 세션은 OTP 검증과 로그아웃만 할 수 있다.
> - **왜**: 위치기반서비스 운영 배포 전 점검표 첨부 2 1항(작업 ID C5)이 외부 접속에 비밀번호 외 추가 인증을 요구한다.
> - **채택안**: RFC 6238 TOTP(HMAC-SHA1, 30초, 6자리). secret은 시드 설정으로 등록하고, 좌표와 같은 형식의 별도 AES-256-GCM key ring으로 암호화해 `operator_credential`에 저장한다.
> - **승인 상태**: D1(등록 시점)·D2(key 주입)·D3(단계 순서)는 2026-12-04 사용자 질의에서 정해졌다. D4~D9는 @tkv00이 2026-12-04 추천안대로 승인했다. 설계는 `accepted`다.

## 배경

### 1. 왜 지금 하는가

운영자 로그인은 `OperatorLoginService.login`이 login_id와 비밀번호만 확인한다.
점검표 첨부 2 1항은 외부(인터넷망)에서 위치정보시스템에 접속할 때 비밀번호 외 추가 인증(OTP 등)을 요구한다.
운영자 경로는 위치정보 관련 운영 API(`/api/v1/operator/**`)로 이어지므로 이 요구의 대상이다.

이 ADR은 법적 적합성 판정이 아니다. 심사기관이 TOTP를 수용하는지는 확인하지 않았다(`UNKNOWN`).

### 2. 이미 있는 흐름

| 근거 | 지금 동작 |
| --- | --- |
| `auth/web/OperatorLoginController` | `POST /admin/login`이 비밀번호를 확인하면 세션 ID를 새로 만들고 `ROLE_OPERATOR` 또는 `ROLE_OPERATOR_PASSWORD_CHANGE`를 준다. |
| `auth/domain/OperatorCredential` (#376) | 실패 5회면 15분 잠근다. 비밀번호 성공은 실패 횟수와 잠금을 지운다. 초기 비밀번호·변경 주기 만료면 변경 필요다. |
| `auth/config/SecurityConfiguration` (#376) | `ROLE_OPERATOR_PASSWORD_CHANGE`는 `POST /admin/password`, `POST /admin/logout`만 통과한다. 거부는 `AUT-APP-008`이다. |
| `operator_access_log` (#375, V34) | 로그인 성공·실패, 로그아웃, 운영자 API 호출을 남긴다. 이벤트는 CHECK로 네 가지만 허용한다. |
| `OperatorSeedRunner` | `qello.auth.operator-seed.enabled=true`일 때만 환경변수로 운영자를 만든다. 운영자 가입 API는 없다(ADR-0006). |
| `direction/security` (ADR-0009) | 좌표를 AES-256-GCM envelope(버전·key id·nonce·암호문)로 암호화하고 current·previous 두 key로 회전한다. key는 환경변수로 받고 test-server는 SSM으로 주입한다(#390, #391). |

### 3. 설계를 제약하는 사실

- **비밀번호 성공이 실패 횟수를 지운다.** 그대로 두면 비밀번호를 아는 공격자가 OTP를 4번 틀리고 다시 로그인해 횟수를 지우는 일을 반복해 OTP를 무제한 대입할 수 있다.
- **세션은 spring-session-jdbc가 관리한다.** 세션 ID 재발급은 `changeSessionId`로 하면 생성 시각이 유지되어 절대 만료(12시간)의 기준이 바뀌지 않는다(#376).
- **TOTP secret은 비밀번호와 달리 해시로 저장할 수 없다.** 서버가 검증할 때 원래 값이 필요하므로 가역 암호화가 필요하다.

## 고려한 선택지

### OTP 방식

1. **TOTP(RFC 6238)** — 인증 앱(Google Authenticator 등)이 30초마다 코드를 만든다. 외부 발송 연동이 없다.
2. 이메일·SMS OTP — 발송 연동, 발송 실패 처리, 비용, 수신 채널 탈취 위험이 생긴다.
3. WebAuthn·패스키 — 피싱 저항성이 가장 높지만 프론트·브라우저 연동이 크다. #377 범위 밖이다.

### secret 등록 시점(D1)

1. **시드 설정으로 등록** — 운영자가 오프라인에서 만든 secret을 비밀번호처럼 시드 환경변수로 넣는다.
2. 비밀번호 인증 직후 등록 — 비밀번호만 아는 사람이 먼저 등록하면 2차 인증이 무력해진다.
3. 직후 등록 + 초기 비밀번호일 때만 — 위험 창을 줄이지만 없애지 못한다.

### secret 암호화 key(D2)

1. **좌표와 같은 형식의 별도 key ring** — 용도별 key 분리. test-server에는 key 주입이 새로 필요하다.
2. 좌표 key 재사용 — 인프라 작업이 없지만 용도 분리가 깨지고 좌표 key 회전에 OTP가 묶인다.
3. 별도 key + key가 없으면 OTP 생략 — 설정 누락으로 보호조치가 조용히 꺼진다.

## 결정

### D1. 최초 등록은 시드 설정으로 한다 (사용자 결정, 2026-12-04)

- `qello.auth.operator-seed.totp-secret`(Base32, RFC 4648)을 받는다. 운영자는 같은 값을 인증 앱에 직접 입력한다.
- 시드 실행 시 secret이 비어 있는 운영자에게만 등록한다. 이미 등록된 secret은 덮어쓰지 않는다(재등록은 #377 제외 범위인 분실 복구 절차로 다룬다).
- 시드가 켜져 있는데 secret이 없거나 형식이 틀리면(Base32가 아니거나 160비트 미만) 기동을 실패시킨다.
- secret이 없는 운영자는 비밀번호가 맞아도 로그인할 수 없다(`AUT-APP-013`). 등록 API는 두지 않는다.
- 평문 secret은 설정값으로만 들어오고 응답·로그·예외 메시지에 나가지 않는다. #377 본문의 "등록 응답 1회"는 등록 API가 없어 해당하지 않는다.

### D2. 암호화 key는 좌표와 같은 방식의 별도 key ring으로 주입한다 (사용자 결정, 2026-12-04)

- 설정 prefix `qello.auth.operator-otp`, 키 `current-key-id`, `current-key-base64`, `previous-key-id`, `previous-key-base64`. 환경변수는 `QELLO_OPERATOR_OTP_CURRENT_KEY_ID` 등이다.
- key는 32바이트(AES-256)다. 좌표 key와 같은 값을 쓰지 않는다.
- local·test는 합성 fixture key를 둔다. dev는 환경변수 이름만 두고 값이 없으면 기동에 실패한다. 기본값으로 대체하지 않는다.
- test-server SSM 파라미터 추가는 별도 infra Issue로 한다(#377 제외 범위). **그 작업 전에 이 변경을 test-server에 배포하면 기동에 실패하므로, 배포 전에 key를 주입해야 한다.**
- envelope는 좌표와 같은 형식(버전 1바이트, key id 길이·값, 12바이트 nonce, 암호문+16바이트 tag)이다. AAD는 header, 용도 문자열 `operator-otp-secret`, 운영자 user_id다. 다른 운영자의 행으로 암호문을 옮기면 복호화가 실패한다.
- 구현은 `auth/security/otp`에 둔다. 좌표·push 토큰 구현과 공통화하지 않는다(#388과 같은 방침).

### D3. 단계 순서는 비밀번호 → OTP → (필요하면) 비밀번호 변경이다 (사용자 결정, 2026-12-04)

| 단계 | 세션 권한 | 통과하는 경로 |
| --- | --- | --- |
| 비밀번호 성공 | `ROLE_OPERATOR_OTP_PENDING` | `POST /admin/otp`, `POST /admin/logout` |
| OTP 성공, 비밀번호 변경 필요 | `ROLE_OPERATOR_PASSWORD_CHANGE` | `POST /admin/password`, `POST /admin/logout` |
| OTP 성공 | `ROLE_OPERATOR` | 운영자 경로 전체 |

- `GET /admin/csrf`와 `POST /admin/login`은 지금처럼 인증 없이 열려 있다.
- 비밀번호 변경 필요 여부는 OTP 성공 시점에 다시 판정한다.
- OTP 대기 세션의 다른 `/admin/**`, `/api/v1/operator/**` 호출은 403 `AUT-APP-012`로 거부한다. 프론트는 이 코드로 OTP 화면을 띄운다.

### D4. TOTP 매개변수 (승인)

- HMAC-SHA1, time step 30초, T0 = Unix epoch, 6자리. 대부분의 인증 앱 기본값이다.
- 허용 창은 현재 step과 앞뒤 한 step(±30초)이다. RFC 6238 5.2절이 권하는 시계 차 허용이다.
- 코드 비교는 상수 시간 비교를 쓴다. 시각은 주입된 `Clock`에서 얻는다.
- 외부 라이브러리를 더하지 않는다. HMAC은 JDK `javax.crypto.Mac`, Base32 해독은 저장소 안에 둔다.

### D5. 실패 횟수와 잠금 (승인)

- OTP 실패는 비밀번호와 같은 `failed_attempt_count`에 더하고 5회째 15분 잠근다.
- **비밀번호 성공은 실패 횟수와 잠금을 지우지 않는다.** OTP 성공만 지운다. 배경 3절의 무제한 대입을 막는다. 마지막 로그인 시각도 OTP 성공 때 기록한다.
- 잠긴 자격증명의 OTP 요청은 코드를 비교하지 않고 423 `AUT-APP-002`다.
- 형식이 틀린 코드(6자리 숫자가 아님)도 실패로 센다. 형식 검사를 먼저 해 카운터를 건너뛰면 대입 통로가 생긴다(#376의 검사 순서와 같은 이유).
- 대입 확률: 허용 창 3개면 한 번 시도의 성공 확률은 3/10⁶이다. 잠금 때문에 하루 최대 약 480회이므로 하루 성공 확률은 약 0.14%다. 요청 IP 한도는 더하지 않는다.

### D6. 같은 time step 재사용 거부 (승인)

- `operator_credential.otp_last_used_step`에 마지막으로 통과한 step을 둔다. 그 step 이하의 코드는 거부한다.
- 갱신은 `... WHERE otp_last_used_step IS NULL OR otp_last_used_step < :step` 조건부 UPDATE다. 같은 코드로 동시에 두 요청이 와도 하나만 통과한다.
- 재사용은 틀린 코드와 같은 `AUT-APP-011`로 응답하고 실패로 센다. 원인을 구분하면 코드가 맞았다는 사실이 드러난다.

### D7. API와 오류 코드 (승인)

- `POST /admin/otp`, 본문 `{ "code": "123456" }`. 성공 응답은 `OperatorSessionResponse(userId, passwordChangeRequired)`이고 세션 ID를 `changeSessionId`로 재발급한다. 절대 만료 기준인 로그인 시각은 유지한다.
- `POST /admin/login` 성공 응답은 `{ userId, otpRequired: true }`(`OperatorLoginResponse`)로 바꾼다. `passwordChangeRequired`는 OTP 응답으로 옮긴다. 프론트 계약이 바뀐다.
- 새 오류 코드:

| 코드 | HTTP | 뜻 |
| --- | --- | --- |
| `AUT-VAL-006` | 400 | TOTP secret 형식 위반(시드 설정 검증. API로는 나가지 않는다) |
| `AUT-APP-011` | 400 | 인증 코드 불일치(틀림·형식 위반·재사용). 401을 쓰면 세션 만료로 오해한다 |
| `AUT-APP-012` | 403 | OTP 검증이 필요한 세션 |
| `AUT-APP-013` | 403 | OTP가 등록되지 않은 운영자. 비밀번호가 맞을 때만 나가므로 계정 열거에 쓰이지 않는다 |

### D8. 접근 기록 (승인)

- `operator_access_log`에 `OTP_SUCCEEDED`, `OTP_FAILED` 이벤트를 더한다. 두 이벤트 모두 운영자 id가 있다. 실패는 `result_code`에 오류 코드를 남긴다.
- OTP 판정 기록은 로그인과 같이 판정 트랜잭션 안에서 남긴다. 기록이 실패하면 판정 전체를 롤백한다. 기록 필터는 `POST /admin/otp`를 제외한다(로그인과 같은 처리).
- 비밀번호 단계 성공은 지금처럼 `LOGIN_SUCCEEDED`다. 뜻은 "1차 인증 성공"으로 좁아진다. OTP 대기 세션의 거부된 호출도 운영자 세션 호출로 `API_CALL`에 남긴다.
- V34의 `ck_operator_access_log_event_type` CHECK를 교체한다. 다른 CHECK와 append-only 성격은 바꾸지 않는다.

### D9. 저장 스키마 (승인)

새 migration(착수 시 `main` 기준 V38, #395가 V38을 먼저 병합해 V39로 변경) 하나로 다음을 더한다.

- `operator_credential.otp_secret_ciphertext BYTEA NULL` — 비어 있으면 미등록이다.
- `operator_credential.otp_last_used_step BIGINT NULL`, `CHECK (otp_last_used_step IS NULL OR otp_last_used_step >= 0)`.
- `operator_access_log` 이벤트 CHECK 교체(D8).

별도 테이블을 두지 않는다. 실패 횟수와 잠금이 같은 애그리거트(`OperatorCredential`)에 있어야 "비밀번호·OTP 실패 합산 5회 잠금"을 한 객체가 지킨다.
기존 운영자 행은 secret이 비어 있어 시드로 등록하기 전까지 로그인할 수 없다. 의도한 동작이다.

## 선택 이유

- 외부 발송 없이 점검표의 "비밀번호 외 추가 인증"을 채우는 가장 작은 변경이다.
- 운영자 생성이 이미 시드 설정 하나로만 이뤄지므로, secret도 같은 경로로 넣으면 비밀번호만 아는 사람이 등록할 틈이 없다.
- 좌표에서 검증된 envelope·회전 구조를 그대로 따라 리뷰와 운영 절차가 같아진다.
- OTP 성공만 실패 횟수를 지우게 해 두 요소가 같은 잠금 안에 있다.

## 결과

### 장점

- 비밀번호가 새어도 OTP 없이는 운영자 API에 닿지 못한다.
- DB와 백업이 새어도 key 없이 secret을 복원하지 못한다.
- OTP 성공·실패가 접근 기록에 남아 점검표 증빙(첨부 2 ①)에 쓸 수 있다.

### 단점

- 운영자를 만들거나 secret을 넣을 때마다 시드 환경변수를 다뤄야 한다. secret을 잃으면 복구 경로가 없고 DB 운영 절차로 비워야 한다(#377 제외 범위).
- test-server는 OTP key 주입 전까지 기동하지 못한다. 별도 infra Issue가 먼저 또는 함께 필요하다.
- 로그인 응답이 바뀌어 프론트(백오피스) 수정이 필요하다.
- OTP 대기 세션은 OTP 단계 전용 만료가 없어 세션 유휴 만료까지 남는다. 시도 횟수는 잠금이 막는다.
- TOTP는 피싱 저항성이 없다. 실시간 중계 피싱은 막지 못한다.

## 관련 자료

- GitHub Issue: #377
- 선행: #375(접근 기록), #376(비밀번호 정책), ADR-0006(운영자 세션 인증), ADR-0009(좌표 암호화 envelope)
- RFC 6238(TOTP), RFC 4226(HOTP, secret 최소 160비트 권고), RFC 4648(Base32)

## 사람 결정 항목

| ID | 내용 | 상태 |
| --- | --- | --- |
| D1 | 시드 설정으로 최초 등록 | 결정(2026-12-04, 사용자 질의) |
| D2 | 좌표와 같은 방식의 별도 key ring, dev는 key 필수 | 결정(2026-12-04, 사용자 질의) |
| D3 | 비밀번호 → OTP → 비밀번호 변경 | 결정(2026-12-04, 사용자 질의) |
| D4 | TOTP SHA1·30초·6자리, ±1 step | 승인(2026-12-04, @tkv00) |
| D5 | 실패 합산 5회 잠금, 비밀번호 성공은 횟수를 지우지 않음 | 승인(2026-12-04, @tkv00) |
| D6 | 조건부 UPDATE로 step 재사용 거부, 재사용도 `AUT-APP-011` | 승인(2026-12-04, @tkv00) |
| D7 | `POST /admin/otp`, 로그인 응답 변경, 오류 코드 4개 | 승인(2026-12-04, @tkv00) |
| D8 | `OTP_SUCCEEDED`·`OTP_FAILED` 이벤트 추가 | 승인(2026-12-04, @tkv00) |
| D9 | `operator_credential` 컬럼 2개 + CHECK 교체, V39(착수 시 V38) | 승인(2026-12-04, @tkv00) |
