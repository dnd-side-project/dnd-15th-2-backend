# GitHub Issue #404 Task Contract

> Generated at: `2026-12-08T20:14:28+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `가입 요청에 필수 약관 3종 동의 이력 저장`
- GitHub Issue: `#404`
- Branch: `feat/gh-404-signup-terms-consent`
- Base branch: `main` (`origin/main` `de1447bc`, 최신 Flyway migration `V39__add_operator_otp.sql`)
- Migration 번호: `V40` (`V40__add_terms_consent_history.sql`)
  - 참고: 인계 문서 초안은 `origin/main`을 V37로 가정해 V38을 적었으나, 실제 `origin/main`에 V38(`V38__add_coordinate_purge_indexes.sql`)·V39(`V39__add_operator_otp.sql`)가 이미 병합되어 있어 `V40`으로 조정한다.
- 소유 파일 표 승인 상태: `APPROVED` — 사용자 발언 `"모두 추천안으로 승인"` (2026-12-08T20:50:13+09:00); 보고서 경로 `docs/reports/tests/gh-404-*.md` 정정 승인 `"승인"` (2026-12-08T21:32:34+09:00); `CoordinatePurgeMigrationIntegrationTest.java` 소유 추가 승인 `"승인"` (2026-12-08T21:51:50+09:00); `AccountPersistenceIntegrationTest.java`·`NotificationPreferenceMigrationIntegrationTest.java` 소유 추가 승인 `"승인"` (2026-12-08T22:00:38+09:00)
- 테스트 계획 승인 상태: `APPROVED` — `TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT` (`docs/test-plans/gh-404-TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT.md`), 사용자 발언 `"승인"` (2026-12-08T21:21:11+09:00), Issue 댓글 `https://github.com/dnd-side-project/dnd-15th-2-backend/issues/404#issuecomment-7516760854`

## Objective

- 가입 API(`POST /api/v1/auth/devices`) 요청에 서비스 이용약관(`SERVICE`)·개인정보처리방침(`PRIVACY`)·위치기반서비스 이용약관(`LOCATION`) 필수 동의 3종을 묶어, 계정 생성·기기 자격증명 발급·약관 동의 이력 저장을 단일 트랜잭션으로 처리한다.
- 가입 직후 위치 수집 게이트가 켜진 환경에서도 위치 갱신·미리보기·발송이 `LOCATION_CONSENT_REQUIRED`로 막히지 않도록 `location_consent_history`에 초기 `CONSENT` 이력을 함께 기록한다.

## Scope

- `DeviceRegistrationRequest`에 필수 필드 `agreements`(약관 종류 `SERVICE`·`PRIVACY`·`LOCATION`과 약관 버전 목록) 추가.
- `DeviceRegistrationService.register`에서 세 약관 종류가 모두 포함되고 중복이 없으며 각각 서버의 현재 약관 버전과 일치하는지 검증. 하나라도 누락·중복·버전 불일치 시 4xx로 거부하고 `user_account`·`device_credential`·동의 이력을 저장하지 않음.
- 서비스·개인정보 약관 동의 이력 append-only 테이블을 Flyway `V40__add_terms_consent_history.sql`로 추가(사용자, 약관 종류, 버전, 서버 기록 시각).
- 위치 약관 동의는 기존 `location_consent_history`에 `LocationConsentService` 계약을 통해 `CONSENT` 행으로 기록.
- 서비스·개인정보 약관 현재 버전을 서버 설정에 추가(제안 프로퍼티: `qello.terms.service-current-version`, `qello.terms.privacy-current-version`; #405와 설정 이름 공유). 위치 약관은 기존 `qello.location.consent.current-terms-version` 사용.
- `DeviceAuthApiSpec`, `docs/error-codes.md`, 데이터 모델 문서(`DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `schema-manifest.md`), `docs/api/openapi.json` 갱신.
- 기존 가입 호출 테스트 픽스처(`agreements` 포함) 보정 및 신규 단위·통합 테스트 추가.

### 착수 확정 결정 (`CONFIRMED` — 사용자 승인 2026-12-08T20:50:13+09:00, `"모두 추천안으로 승인"`)

- **D-404-1 (위치 약관 현재 버전 미설정 환경 가입 처리 — 안 A, Fail-closed)**: `qello.location.consent.current-terms-version`(또는 `service`/`privacy` 현재 버전)이 비어 있는 환경에서는 가입 요청을 거부(계정·자격증명·이력 미생성)해 필수 약관 3종 동의 이력 저장 불변식을 유지한다. 단, `default` 프로필의 애플리케이션 기동 자체는 기존(`LocationConsentConfigurationIntegrationTest`)처럼 허용한다.
- **D-404-2 (약관 설정 프로퍼티 이름)**: `qello.terms.service-current-version`, `qello.terms.privacy-current-version` (`dev`/`local`=`dev-v1`, `test`=`test-v1`, `default`=미설정). 위치 약관은 기존 `qello.location.consent.current-terms-version` 유지. `#405`와 동일 키를 공유한다.

## Explicit exclusions

- 약관 문서 작성과 게시.
- 약관 버전 변경 시 서비스·개인정보 약관 재동의 API.
- 위치 동의 철회 화면(서버 철회 API는 #381에 이미 존재).
- 만 14세 미만 법정대리인 동의.
- 기존 dev 계정의 동의 이력 일괄 생성.
- 안드로이드 저장소 변경(영향 사항만 사용자에게 보고).
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Files | Owner | Required review |
| --- | --- | --- | --- |
| 작업 계약·범위 | `TASK.md` | 오케스트레이터 (`t3f`) | 사용자 소유 파일·결정 승인 |
| 테스트 계획 | `docs/test-plans/gh-404-*.md` | 계획 에이전트 (`omo-404-plan`) | 사용자 테스트 계획 승인 |
| Flyway migration (`V40`) | `src/main/resources/db/migration/V40__add_terms_consent_history.sql` | 구현 에이전트 (`omo-404-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 서버 설정 | `src/main/resources/application.yml`, `src/main/resources/application-dev.yml`, `src/main/resources/application-local.yml`, `src/integrationTest/resources/application-test.yml`, `src/integrationTest/resources/application-default.yml` | 구현 에이전트 (`omo-404-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 가입·약관 동의 production Java | `src/main/java/com/dnd/qello/auth/terms/**`, `src/main/java/com/dnd/qello/auth/error/AuthErrorCode.java`, `src/main/java/com/dnd/qello/auth/service/DeviceRegistrationService.java`, `src/main/java/com/dnd/qello/auth/web/DeviceRegistrationRequest.java`, `src/main/java/com/dnd/qello/auth/web/DeviceAuthController.java`, `src/main/java/com/dnd/qello/auth/web/DeviceAuthApiSpec.java`, `src/main/java/com/dnd/qello/direction/consent/LocationConsentService.java` | 구현 에이전트 (`omo-404-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| API·오류·데이터 모델·테스트 보고 문서 | `docs/error-codes.md`, `docs/product/data-model/schema-manifest.md`, `docs/product/data-model/DIRECTION_COMMUNICATION_ERD.md`, `docs/product/data-model/direction_communication.dbml`, `docs/api/openapi.json`, `docs/reports/tests/gh-404-*.md` | 구현 에이전트 (`omo-404-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 단위 테스트 | `src/test/java/com/dnd/qello/FlywayMigrationContractTest.java`, `src/test/java/com/dnd/qello/auth/service/DeviceRegistrationServiceTest.java`, `src/test/java/com/dnd/qello/auth/terms/**` | 구현 에이전트 (`omo-404-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 통합 테스트 (신규·기존 가입 픽스처 보정) | `src/integrationTest/java/com/dnd/qello/FlywayMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/CoordinatePurgeMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AccountPersistenceIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/NotificationPreferenceMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/OpenApiSpecificationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/DevProfileBootIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/DeviceAuthIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/DeviceRegistrationTransactionIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/NicknameDuplicateModerationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AccountWithdrawalIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AccountWithdrawalSweepIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/NicknameChangeLimitIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AuthRateLimitIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/ForwardedClientAddressIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/SignupTermsConsentIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/TestTermsAgreements.java` | 구현 에이전트 (`omo-404-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(clean working tree, `origin/main` `de1447bc`).
- 병행 작업 #405와 공통 수정 가능 파일: `docs/product/data-model/schema-manifest.md`, `DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `docs/error-codes.md`, `FlywayMigrationContractTest.java`, `FlywayMigrationIntegrationTest.java`, `docs/api/openapi.json`, `application*.yml`. 병합 순서는 #404 → #405이며 #405가 rebase에서 충돌을 해결한다.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 세 약관을 현재 버전으로 보낸 가입이 약관 이력 2행과 `location_consent_history` `CONSENT` 1행을 남긴다(통합 테스트).
- 약관 누락·중복·이전 버전 요청은 4xx로 거부되고 `user_account`·`device_credential`·이력 행이 생기지 않는다(통합 테스트).
- 가입 응답의 액세스 토큰으로 보낸 위치 갱신 요청이 동의 검사를 통과한다(통합 테스트).
- `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`가 통과한다.
- 독립 리뷰(`qello-review`) 통과 및 사용자 승인 절차를 준수한다.
