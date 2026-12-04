# GitHub Issue #377 Task Contract

> Generated at: `2026-12-04T02:54:20+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `운영자 로그인 OTP 2차 인증`
- GitHub Issue: `#377`
- Branch: `feat/gh-377-operator-otp`
- Base branch: `main`

## Objective

- 위치기반서비스 운영 배포 전 점검표 첨부 2 1항의 작업 C5. 운영자 로그인을 비밀번호 → TOTP 두 단계로 나눠, OTP를 통과한 세션만 `ROLE_OPERATOR`(또는 #376의 `ROLE_OPERATOR_PASSWORD_CHANGE`)를 받게 한다.
- 확인된 사실(2026-12-04, `origin/main` 6cf8297b):
  - `OperatorLoginService.login`은 비밀번호 성공 시 `recordSuccess`로 실패 횟수와 잠금을 지운다.
  - #375(PR #378) 접근 기록 `operator_access_log`의 이벤트는 V34 CHECK로 네 가지만 허용한다.
  - #376(PR #392) `ROLE_OPERATOR_PASSWORD_CHANGE`는 `POST /admin/password`, `POST /admin/logout`만 통과한다.
  - 최신 migration은 `V37__encrypt_exact_coordinates.sql`이다. C6(좌표 파기) 병행 세션도 migration을 더할 수 있어 PR 전에 번호를 다시 확인한다.
  - 2026-12-04 #395(PR #398)가 `V38__add_coordinate_purge_indexes.sql`로 먼저 병합돼, main 병합 시 OTP migration을 `V39__add_operator_otp.sql`로 올렸다(SQL 내용은 그대로).
  - 좌표(`direction/security`)와 push 토큰(`notification/push/security`)에 AES-GCM key ring 구현이 있다.
  - 로컬 `feat/gh-377-operator-otp`는 고유 커밋 없이 예전 main을 가리키고 있어 `origin/main`으로 fast-forward했다.
- 결정(2026-12-04, 사용자 질의 응답):
  - D1 최초 OTP 등록은 시드 설정(`qello.auth.operator-seed.totp-secret`)으로 한다. 등록 API는 두지 않는다.
  - D2 secret 암호화 key는 좌표와 같은 방식의 별도 key ring(`qello.auth.operator-otp.*`)이다. local·test는 fixture, dev는 환경변수 이름만 두고 key가 없으면 기동 실패. test-server SSM 주입은 별도 infra Issue.
  - D3 단계 순서는 비밀번호 → OTP → (필요하면) 비밀번호 변경이다.
- ADR: `docs/adr/0010-require-totp-second-factor-for-operator-login.md`, `accepted`. D4~D9 승인자 @tkv00, 2026-12-04(Claude Code 세션 질의 응답).
- Test plan: `docs/test-plans/gh-377-TEST-PLAN-GH-377-OPERATOR-OTP.md`, `APPROVED`. 단위 14·통합 13. 승인자 @tkv00, 2026-12-04(Claude Code 세션 질의 응답).

## Scope

- ADR-0010 작성과 승인 기록.
- TOTP 계산·검증, Base32 secret, 전용 AES-256-GCM key ring과 설정.
- V39 migration(OTP 컬럼 2개, 접근 기록 이벤트 CHECK 교체).
- `POST /admin/otp`, OTP 대기 세션 권한, 로그인 응답 변경, 시드 등록.
- 오류 코드(`AuthErrorCode`, `docs/error-codes.md`), `docs/api/openapi.json` 재생성, ERD·DBML·schema manifest, `AUTH_DESIGN.md`.
- 승인된 테스트 계획에 따른 단위·통합 테스트와 보고서.

## Explicit exclusions

- OTP 분실 복구·재등록 API, WebAuthn·패스키, 이메일·SMS OTP.
- 운영 SSM 파라미터 등 Terraform 변경.
- 운영자 경로 허용 IP·VPN 제한(B3).
- 테스트 계획 승인 전 production 코드와 migration 변경.
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.
- `~/Downloads`의 신고서 파일은 건드리지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `TASK.md`, 범위 | @tkv00 | 사람의 범위 승인 |
| ADR, 테스트 계획 | 계획 에이전트(Claude Code) | 사람의 ADR·계획 승인 |
| migration, 인증·암호화 코드, 테스트 | 실행 에이전트(Claude Code) | PR에서 작성자가 아닌 백엔드 한 명 승인 |

## Implementation file ownership

테스트 계획 9절의 A·B 소유 파일 목록을 따른다(승인 @tkv00, 2026-12-04).

허용하지 않는다. 필요하면 멈추고 보고한다.

- `direction/**`, `notification/**`(구조 참고만 하고 공통화하지 않는다).
- `config/java-conventions/baseline.json`, `.github/workflows/**`, `infra/**`, 다른 도메인 코드.
- 테스트 계획 8절에 없는 기존 테스트의 기대값 변경, 테스트 삭제·skip·suppression.

## Existing user-owned changes

- 작업 시작 시 `git status --short` 출력은 비어 있었다(task-init 전).
- `gh`와 `harness`는 `env -u SSL_CERT_FILE -u SSL_CERT_DIR`로 시스템 CA를 사용한다.

## Validation

```bash
./harness check
./gradlew test
./gradlew integrationTest
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- #377 완료 조건 6개(테스트 계획 3절 대응표)를 만족한다.
- ADR-0010 D4~D9와 테스트 계획에 사람 승인 기록이 있다.
- PR 본문에 test-server OTP key 주입 선행 필요와 프론트 로그인 응답 변경을 적는다.
