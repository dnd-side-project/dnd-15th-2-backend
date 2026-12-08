# Test Report: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT

> Created at: `2026-12-08T22:09:06+09:00`
> GitHub Issue: `#404`
> Branch: `feat/gh-404-signup-terms-consent`
> Commit: `de1447bc` 기준 미커밋 작업 트리

## 1. Executive summary

- Result: `PASS` (필수 로컬 검증).
- Tested scope: UNIT-001~004, INT-001~009, 기본 단위·통합 스위트 및 로컬 PR 준비 게이트.
- Unverified scope: 운영 배포, Android 실제 클라이언트, 별도 성능 태스크 및 원격 CI.
- Release recommendation: 독립 검토와 사용자 승인 후 배포한다. `agreements`를 보내는 앱과 서버의 배포 순서를 먼저 합의한다.

## 2. Environment

런타임과 도구 버전만 기록한다. `.env` 값, 토큰, 서버 주소, 계정/IAM 식별자는
기록하지 않는다.

| Item | Version / safe description |
| --- | --- |
| Java | OpenJDK 21.0.13.1 |
| Spring Boot | 3.5.16 |
| Database | 격리된 PostgreSQL 16 / PostGIS 3.5 테스트 컨테이너 |
| Test runner | Gradle 8.14.3 / JUnit 5 |
| Python | PyYAML 6.0.3 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./harness test-run --id TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT` — 단위 | PASS | 2,047 / 2,047 | JUnit 합계 50.56초 | `build/test-results/test/` |
| 같은 명령 — 통합 | PASS | 1,122 / 1,122 | JUnit 합계 345.16초 | `build/test-results/integrationTest/` |
| `./gradlew spotlessApply` | PASS | — | — | `BUILD SUCCESSFUL` |
| `./harness check` | PASS | — | — | `Harness checks passed.` |
| `./harness pr-ready --project-tests` | PASS | — | Gradle `check` 10초 | `Local PR readiness checks passed.` |
| `npm run hooks:validate` | PASS | — | — | `Husky validation passed.` |
| `git diff --check`, `git status --short` | PASS | — | — | 공백 오류 없음; 작업 트리 미커밋 |

하네스 명령에서 `SSL_CERT_FILE`, `SSL_CERT_DIR`을 해제했다. 전체 스위트를 격리 환경에서
실행한 뒤 지정 Python 경로로 하네스를 재실행했다. 지정 경로 재실행에서 Gradle은 앞선
성공 실행의 테스트 산출물을 `UP-TO-DATE`로 확인했다. JUnit 시간은 개별 스위트 시간의 합이다.

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `DeviceRegistrationServiceTest.recordsConsentsForNewAccount` | 종류별 서버 버전과 기록 시각을 올바른 원장에 전달 |
| UNIT-002 | PASS | `DeviceRegistrationServiceTest.rejectsInvalidAgreements`, `acceptsVersionBoundaries` | 누락·중복·불일치·형식 오류는 무기록, 1자·100자 허용 |
| UNIT-003 | PASS | `DeviceRegistrationServiceTest.failsClosedOnInvalidConfiguration` | 각 서버 버전의 결손·공백·형식 오류 거부 |
| UNIT-004 | PASS | `FlywayMigrationContractTest.v40DefinesSignupTermsHistory` | V40 목록·열·FK·CHECK·조회 인덱스 |
| INT-001 | PASS | `SignupTermsConsentIntegrationTest.anonymousSignupPersistsAllConsents` | 익명 가입 POST: `201`, `application/json`, 계정·기기·일반 약관·위치 원장 증분 `(1,1,2,1)`; 같은 사용자와 서버 시각 |
| INT-002 | PASS | `SignupTermsConsentIntegrationTest.rejectsInvalidAgreements` | 가입 POST: 빈 목록 `400/AUT-VAL-007`, 이전 버전 `400/AUT-APP-014`, 버전 형식 오류 `400/AUT-VAL-008`, 미지 종류 `400/CMN-VAL-001`; 모두 증분 `(0,0,0,0)` |
| INT-003 | PASS | `SignupTermsConsentIntegrationTest.signupTokenPassesLocationConsentGate` | 발급 토큰으로 위치 PUT 2xx 및 presence 저장; 미동의 대조군 `403/DIR-APP-009` |
| INT-004 | PASS | `SignupTermsConsentIntegrationTest.profileFilesBindCurrentVersions`, `missingCurrentVersionFailsClosedWithoutPreventingBoot`; `LocationConsentConfigurationIntegrationTest` | 실제 YAML 바인딩; default 및 버전 단독 결손은 기동 후 `503/AUT-APP-015`, 무기록; 기존 위치 ON 기동 가드 유지 |
| INT-005 | PASS | `DeviceRegistrationTransactionIntegrationTest.rollsBackEachWriteAndRetries` | 실제 DB 쓰기 네 지점에 각각 실패를 주입하면 `(0,0,0,0)`; 제약 제거 후 같은 설치 재시도 `(1,1,2,1)` |
| INT-006 | PASS | `SignupTermsConsentIntegrationTest.concurrentSignupAndReplayHaveOneWinner` | 동시 `201`/`409`, 재전송 `409/AUT-APP-005`; 커밋은 승자에게만 귀속 |
| INT-007 | PASS | `FlywayMigrationIntegrationTest.upgradesV39ToV40WithoutBackfill`, `v40EnforcesTermsHistoryContract`; `CoordinatePurgeMigrationIntegrationTest` | 빈 DB, V39 업그레이드, 카탈로그·제약, 기존 행 보존과 멱등 재실행 |
| INT-008 | PASS | `DeviceAuthIntegrationTest`, `AuthRateLimitIntegrationTest`, `ForwardedClientAddressIntegrationTest`, 탈퇴·닉네임 회귀 스위트 | 기존 응답·재발급·탈퇴·닉네임 및 `429/AUT-APP-007`, 전달 주소 처리 유지 |
| INT-009 | PASS | `OpenApiSpecificationIntegrationTest.documentsSignupTermsContract`, `generationIsDeterministic`; 모델 문서 대조 | 생성 스펙 필수 배열·종류·길이·공개 접근·400/503, V40 카탈로그와 모델 문서 일치 |

## 5. Failures and diagnostics

오류의 유형, 재현 조건, 안전하게 정리한 메시지만 기록한다. 로그 원문에
민감정보가 있을 가능성이 있으면 첨부하지 않는다.

- 첫 집중 실행: INT-003 대조군 SQL의 상태 열 오기와 픽스처 헤더 누락을 보정한 뒤 재검증했다.
- 첫 전체 실행: V40이 바꾼 총 테이블 수와 잔여 마이그레이션 수를 승인된 회귀 검증에 반영했다.
- 같은 실행에서 PyYAML 누락으로 기존 배포 테스트 28건이 실패했다. CI와 동일한 버전으로 환경을 복구했다. 최종 단위·통합 테스트의 실패·오류·건너뜀은 모두 0건이다.

## 6. Potential issues

### Application code

- default는 기동할 수 있지만 유효한 현재 버전 설정 없이는 가입이 503을 반환한다.

### Infrastructure and resource limits

- 운영 부하에서 커넥션 풀 지연과 가입 오류율은 측정하지 않았다.

### Database and migrations

- V40은 백필하지 않는다. 외래키가 부모 물리 삭제를 제한하므로 이력 보존 및 파기 정책은 별도 운영 결정이 필요하다.

### Concurrency and idempotency

- 활성 기기 유일성 제약이 동시 가입을 한 건으로 제한한다. 응답을 잃은 뒤 재전송해도 409이며 이미 발급한 평문 자격증명은 다시 노출하지 않는다.

### Transactions and event ordering

- 네 저장 지점 각각에서 부분 커밋이 없었다. 새 이벤트 발행 경로는 없다.

### External APIs

- 새 외부 호출은 없다. 기존 닉네임 moderation은 테스트 대역으로 확인했다.

### Failure recovery and reconciliation

- 커밋 전 실패는 같은 설치로 재시도할 수 있다. 약관 설정 결손은 현재 버전 설정을 복구한 뒤 재시도한다. 기존 계정의 동의를 추정해서 소급 생성하지 않는다.

## 7. Regression and residual risk

- `agreements`를 보내지 않는 구버전 앱은 신규 가입할 수 없다. Android와 서버의 배포 순서를 별도로 확인해야 한다.
- 운영 장애 시 원장을 제거하지 않고 올바른 설정을 복구하거나 새 Flyway migration으로 전진 수정한다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-404-TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT.md`.
- JUnit: `build/test-results/test/`, `build/test-results/integrationTest/` (원문 로그 미첨부).
- API / schema: `docs/api/openapi.json`, `docs/error-codes.md`, `docs/product/data-model/`의 ERD·DBML·manifest.
- Related ADR: ADR-0001, ADR-0002.
- CI run / PR: 미생성. 독립 검토는 오케스트레이터 인계 후 별도 진행.

## 9. Reviewer checklist

- [x] 보고서에 실제 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [ ] 별도 후속 Issue는 생성하지 않음. 배포·보존 정책 위험은 #404에 인계.
- [ ] PR은 미생성 상태이며 인계 후 대조 필요.
