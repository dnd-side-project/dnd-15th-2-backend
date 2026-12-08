# Test Report: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE

> Created at: `2026-12-08T22:10:58+09:00`
> GitHub Issue: `#405`
> Branch: `feat/gh-405-app-bootstrap-notice`
> Rebase base: `67d7b19f`
> Temporary V40 evidence base: `de1447bc`

## 1. Executive summary

- Result: 임시 V40 `PASS`, 최종 V41 `PASS`, CodeRabbit A그룹 반영 후 로컬 재검증 `PASS` (단위 2,065개 / 통합 1,143개).
- PR #407의 V41 기준 커밋 `6afa6c06`에서 원격 CI가 통과했다. 독립 `qello-review` 2차(V41)와 3차(A그룹 반영 작업 트리)도 모두 `PASS`이며 차단 지적은 0건이다.
- Tested scope: 플랫폼별 버전 정책, 공개 부트스트랩, 운영자 공지·정책 관리, PostgreSQL 제약, 실제 운영자 보안 필터, 캐시 정합성, OpenAPI 생성.
- Unverified scope: A그룹 추가 커밋의 원격 CI, Android/iOS 클라이언트 연동, 배포.
- Release recommendation: 임시 V40은 배포하지 않는다. A그룹 추가 커밋의 원격 CI와 클라이언트 연동을 확인한 뒤 V41을 배포한다.

## 2. Environment

런타임과 도구 버전만 기록한다. `.env` 값, 토큰, 서버 주소, 계정/IAM 식별자는
기록하지 않는다.

| Item | Version / safe description |
| --- | --- |
| Java | Gradle Java 21 toolchain |
| Spring Boot | 3.5.16 |
| Database | Testcontainers의 PostgreSQL 16 / PostGIS 3.5 |
| Test runner | JUnit 5 |

## 3. Execution results

### 임시 V40 — rebase 전 실행 기록

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./harness test-run --id TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE` — 단위 | PASS | 2,022, 실패·오류·건너뜀 0 | 1m 3s | `build/test-results/test/` |
| 같은 명령 — 통합 (임시 V40) | PASS | 1,091, 실패·오류·건너뜀 0 | 6m 53s | `build/test-results/integrationTest/` |
| `./gradlew integrationTest --tests "*AppBootstrapApiIntegrationTest*"` — 독립 약관 컨텍스트 포함 | PASS | 7, 실패·오류·건너뜀 0 | — | `TEST-com.dnd.qello.AppBootstrapApiIntegrationTest*.xml` |
| `./gradlew spotlessApply` | PASS | — | — | 종료 0 |
| `./harness check` | PASS | — | — | 종료 0 |
| `./harness pr-ready --project-tests` | PASS | 단위 2,022 / 통합 1,094, 실패·오류·건너뜀 0 | Gradle check 6m 51s | 최종 작업 트리: 독립 약관 컨텍스트 포함, Java Convention 검사 통과 |
| `npm run hooks:validate` | PASS | — | — | 종료 0 |
| `git diff --check` / `git status --short` | PASS | — | — | 종료 0, 변경은 승인 경로와 선행 사용자 작업에 한정, staging·commit 없음 |

하네스 명령에서 `SSL_CERT_FILE`, `SSL_CERT_DIR`을 제거하고, PyYAML을
찾을 수 있는 승인된 로컬 Python 경로를 `PATH` 앞에 두었다.

### 최종 V41 — `67d7b19f` rebase 직후 (A그룹 반영 전)

- #404 `V40__add_terms_consent_history.sql`은 upstream과 동일하다.
- #405 `V41__add_app_version_policy_and_notice.sql`의 SHA-256은
  `e7cbad812567e2acd8cb753523ca9defb59a4e2e9b4d0bd54547c151b2486ff2`로 임시 V40 SQL과 동일하다.
- `./gradlew integrationTest --tests "*OpenApiSpecificationIntegrationTest"`로 충돌 중인
  산출물을 런타임에서 재생성했다. 기존 71개 경로와 #405 신규 6개 경로가 각각 이전 계약과 같고 가입 `agreements`가 유지됐다.

| 명령 | 상태 | 결과 및 증거 |
| --- | --- | --- |
| `./gradlew spotlessApply` | PASS | 종료 0 |
| `./gradlew test` | PASS | 2,061개, 실패·오류·건너뜀 0; 56초; `build/test-results/test/` |
| `./gradlew integrationTest` | PASS | 1,140개, 실패·오류·건너뜀 0; 6분 23초; `build/test-results/integrationTest/` |
| `./harness check` | PASS | 종료 0 |
| `./harness pr-ready --project-tests` | PASS | 종료 0; Gradle `check` 및 Java Convention 통과 |
| `npm run hooks:validate` | PASS | 종료 0 |
| `git diff --check` | PASS | 종료 0 |
| `git rev-parse --is-bare-repository` | PASS | `false` |

최종 V41의 핵심 회귀 증거:

- `FlywayMigrationContractTest`와 `FlywayMigrationIntegrationTest`에서 V40·V41 계약을 모두 확인했다.
  새 PostgreSQL의 V1–V41 연속 적용 및 재적용 0, V39→V40 단독 업그레이드의 기존 행 보존,
  V41 PK·CHECK·인덱스 카탈로그를 검증했다.
- `SignupTermsConsentIntegrationTest` 38개에서 #404 가입 동의 동작이 유지됐다.
- `AppBootstrapApiIntegrationTest` 및 독립 `Missing*Terms` 컨텍스트 8개에서 실제 익명 GET과
  `TermsProperties`·`LocationConsentProperties`의 설정값, 하나씩 생략한 응답, 기본 프로필의 세 `null` 바인딩을 확인했다.
- `OperatorAppPolicyAndNoticeIntegrationTest`에서 V34 접근 기록·보안 및 커밋/롤백에 따른 캐시 정합성을 확인했다.
- `OpenApiSpecificationIntegrationTest` 17개에서 생성 결정성과 #404 가입·#405 부트스트랩/운영자 계약을 확인했다.

### CodeRabbit A그룹 반영 후 재검증

| 명령 / 검증 범위 | 결과 | 최종 로컬 증거 |
| --- | --- | --- |
| `./gradlew test` | PASS | **2,065개**, 실패·오류·건너뜀 0; `build/test-results/test/` |
| `./gradlew integrationTest` | PASS | **1,143개**, 실패·오류·건너뜀 0; `build/test-results/integrationTest/` |
| 대상 단위·통합 검증 | PASS | `BootstrapCacheTest` 7개와 부트스트랩·운영자 API·OpenAPI 대상 통합 35개 통과 |
| `./gradlew spotlessApply` | PASS | 종료 0 |
| `./harness check` | PASS | 종료 0 |
| `./harness pr-ready --project-tests` | PASS | 종료 0 |
| `npm run hooks:validate` | PASS | 종료 0 |
| `git diff --check` 및 `git status --short` | PASS | 모두 종료 0; B그룹 변경 없음 |

## 4. Scenario results

D-405-3(사용자 승인 `2026-12-09T01:52:57+09:00`, “A만 반영”)에 따라 기존 시나리오 ID를 유지하고 A그룹 검증을 해당 행에 추가했다. B그룹은 반영하지 않았다.

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `AppRulesTest` | 세 정수 성분의 파싱, 오버플로 거부, 정규화 및 버전 순서 |
| UNIT-002 | PASS | `AppRulesTest` | 범주, 공백 제목·본문, 게시 기간 및 HTTPS 링크 |
| UNIT-003 | PASS | `BootstrapCacheTest` | 플랫폼별 적중, TTL 직전과 정각. TTL 0..60초 경계: 0·5·60초 허용, −1·61·120초 거부. 로딩 중 게시 경계를 한 번 넘으면 새 기준으로 재조회 |
| UNIT-004 | PASS | `FlywayMigrationContractTest` | 기존 SQL 보존, V40 약관과 V41 앱 마이그레이션 목록 및 제약 |
| UNIT-005 | PASS | `BootstrapCacheTest` | 조회 실패를 캐싱하지 않고 재시도에서 복구. 세 번 연속 무효화되면 `503 APP-INFRA-001`; 오래된 스냅샷을 반환하거나 캐싱하지 않음 |
| INT-001 | PASS | `AppBootstrapApiIntegrationTest` | 실제 익명 HTTP 200, 두 플랫폼 격리, 정책 없음 `null`, 플랫폼 잘못 입력 시 400 |
| INT-002 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 운영자 수정, 정수 6열 저장, 잘못된 버전과 숫자 JSON 거부 |
| INT-003 | PASS | `AppBootstrapApiIntegrationTest` | TTL 안의 `[startsAt, endsAt)` 경계, 동률 정렬 및 빈 배열 |
| INT-004 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 인접 POST/앱 경로, 세션·JWT·CSRF·권한 제한, V34 접근 기록, V20 무변경 |
| INT-005 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest`, `AppBootstrapApiIntegrationTest` | TTL 경계 및 운영자 변경의 커밋 직후 반영. 실제 익명 GET은 세 번 연속 무효화 시 `503 APP-INFRA-001`, 다음 요청은 `200`으로 복구 |
| INT-006 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 예열 캐시의 롤백·커밋 검증 유지. 빈 캐시 추가 2건: (1) 별도 연결 GET, (2) 쓰기 스레드의 `REQUIRES_NEW` 조회. 둘 다 미커밋 정책·공지를 노출하거나 캐싱하지 않고 롤백 뒤 커밋된 원본을 반환 |
| INT-007 | PASS | `FlywayMigrationIntegrationTest` | 연속 V1–V41, 재적용 0, DB 직접 입력 제약과 카탈로그 |
| INT-008 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 동시 upsert 값 일관성, commit 전 구값을 읽은 느린 조회의 캐시 덮어쓰기 방지 |
| INT-009 | PASS | `AppBootstrapApiIntegrationTest` 및 세 `Missing*Terms` 독립 컨텍스트 | 세 버전의 설정값을 분리하고 각각의 설정을 실제로 생략했을 때 해당 키만 명시적 `null` |
| INT-010 | PASS | `OpenApiSpecificationIntegrationTest` | 익명 GET, 운영자 세션·오류, nullable 스키마 및 OpenAPI 재생성. `503 APP-INFRA-001` 오류 스키마, 버전 성분 `0..2147483647` 및 선행 0 정규화, 공지 생성·수정 400의 JSON 파싱 오류 `CMN-VAL-001`과 도메인 검증 오류 `APP-VAL-003` 구분 |
| INT-011 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 공지 생성·수정 검증 및 실패 뒤 DB 행 보존 |

## 5. Failures and diagnostics

- 초기 단위 실행은 문자열 정렬에서 `V40`을 `V4__` 뒤에 배치해 실패했다. 순서를 바로잡은 뒤 대상 22개와 전체 단위 테스트가 통과했다.
- 첫 통합 컴파일의 AssertJ 타입 오류를 수정했다. 이후 대상 통합 테스트의 OpenAPI 단언에서 정상 응답이 누락된 것을 확인해, 정상·오류 응답 스키마와 OpenAPI 3.1 nullable 참조를 수정했다. 전체 통합 재실행에서 통과했다.
- 독립 위치 약관 컨텍스트에서 YAML 원본 값을 일반 맵으로 복제해 초기화가 실패했다. 설정 읽기 API로 값을 꺼내도록 고친 뒤 세 독립 컨텍스트를 포함한 대상 7개가 통과했다.
- 최신 데이터베이스 구성을 세는 기존 좌표 파기·계정·알림 설정 테스트는 승인된 범위에서 임시 V40 기준으로만 보정했다.

## 6. Potential issues

### Application code

- 다수의 활성 팝업이 동시에 게시되면 응답 크기가 증가한다. 운영자가 동시 게시 수를 관리하고 실제 트래픽에서 응답 크기를 관찰한다.

### Infrastructure and resource limits

- 캐시는 프로세스 로컬이다. 다른 인스턴스의 운영자 변경은 해당 인스턴스의 TTL 또는 더 이른 게시 경계 전에는 보이지 않을 수 있다.

### Database and migrations

- 최종 마이그레이션 순서는 #404 V40 → #405 V41이다. 임시 앱 V40은 배포하지 않는다. 기존 V1–V40 SQL은 바꾸지 않았다.

### Concurrency and idempotency

- 플랫폼을 PK로 하여 한 SQL 문으로 upsert하고, 이전 generation에서 시작한 로더는 커밋 뒤의 캐시에 저장하지 않는다.

### Transactions and event ordering

- 무효화는 `afterCommit`에서만 수행한다. 롤백 시 기존 값이 유지되며 로딩 트랜잭션의 정책·팝업·경계는 동일한 DB 스냅샷에서 읽는다.

### External APIs

- 외부 호출을 추가하지 않았다. 팝업 링크 및 스토어 주소는 이 API를 호출할 때 서버가 가져오지 않는다.

### Failure recovery and reconciliation

- 조회 장애는 성공으로 저장되지 않아 다음 요청에서 다시 읽는다. 프로세스를 재시작하면 캐시가 비워지며 DB가 기준이다.

## 7. Regression and residual risk

- #404 병합본을 기준으로 rebase했고, 새 DB의 V1–V41 연속 적용과 재적용 0, #404 가입 동의, #405 익명 부트스트랩과 약관 빈 바인딩을 다시 검증했다.
- `POST /api/v1/app/bootstrap`, 인접 앱 인증, 운영자 세션·CSRF 및 기존 V34 접근 기록을 회귀 검증했다. 클라이언트 배포, 운영자 UI 및 외부 인프라는 이 실행의 대상이 아니다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-405-TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE.md`
- JUnit XML: `build/test-results/test/`, `build/test-results/integrationTest/`
- 익명 HTTP 증거: `TEST-com.dnd.qello.AppBootstrapApiIntegrationTest.xml`의 `system-out`.
  `GET /api/v1/app/bootstrap?platform=IOS` → `200 OK`, `Content-Type: application/json`;
  응답에 합성 IOS 정책(`1.9.0`, `1.10.0`), 활성 공지 1건, 서로 다른 세 약관 버전이 들어갔다.
  같은 XML의 A그룹 케이스에는 실제 `503 APP-INFRA-001` 응답의 상태·헤더·본문과 다음 요청의 `200` 복구 단언이 있다.
- 빈 캐시의 롤백 격리 두 케이스: `TEST-com.dnd.qello.OperatorAppPolicyAndNoticeIntegrationTest.xml`.
- OpenAPI: `docs/api/openapi.json`
- 정리: Gradle 테스트 프로세스 종료 후 이번 실행의 Testcontainers가 남아 있지 않음을 확인했다.
- Related ADR: `docs/adr/0001-database-schema-ownership.md`, `docs/adr/0006-split-operator-and-device-authentication.md`
- PR: [#407](https://github.com/dnd-side-project/dnd-15th-2-backend/pull/407). V41 기준 커밋 `6afa6c06`에서 [CI 통과](https://github.com/dnd-side-project/dnd-15th-2-backend/pull/407/checks). A그룹 추가 커밋의 원격 CI는 미검증.
- 독립 리뷰: `qello-review` 2차(V41) 및 3차(A그룹 반영 작업 트리) `PASS`, 차단 0건.

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미검증 범위가 명시됨
- [x] 임시 V40과 최종 V41의 실행 근거를 구분함
- [x] PR #407의 V41 CI 및 독립 리뷰 현황을 A그룹 로컬 재검증과 구분함
