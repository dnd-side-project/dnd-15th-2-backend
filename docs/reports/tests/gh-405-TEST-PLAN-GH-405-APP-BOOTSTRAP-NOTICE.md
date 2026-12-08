# Test Report: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE

> Created at: `2026-12-08T22:10:58+09:00`
> GitHub Issue: `#405`
> Branch: `feat/gh-405-app-bootstrap-notice`
> Base commit: `de1447bc` (미커밋 작업 트리에서 검증)

## 1. Executive summary

- Result: `PASS` — 임시 V40 기준 모든 승인 시나리오와 최종 로컬 검증이 통과했다.
- Tested scope: 플랫폼별 버전 정책, 공개 부트스트랩, 운영자 공지·정책 관리, PostgreSQL 제약, 실제 운영자 보안 필터, 캐시 정합성, OpenAPI 생성.
- Unverified scope: #404 병합 후 V41로 승격한 스키마, 실제 #404 약관 설정 연결, CI 및 배포.
- Release recommendation: 임시 V40은 배포하지 않는다. #404 병합 후 V41 재검증과 독립 리뷰를 거쳐 릴리스한다.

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

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `AppRulesTest` | 세 정수 성분의 파싱, 오버플로 거부, 정규화 및 버전 순서 |
| UNIT-002 | PASS | `AppRulesTest` | 범주, 공백 제목·본문, 게시 기간 및 HTTPS 링크 |
| UNIT-003 | PASS | `BootstrapCacheTest` | 플랫폼별 적중, TTL 직전과 정각, 설정 TTL |
| UNIT-004 | PASS | `FlywayMigrationContractTest` | 기존 SQL 보존, V40 인벤토리와 제약 |
| UNIT-005 | PASS | `BootstrapCacheTest` | 조회 실패를 캐싱하지 않고 재시도에서 복구 |
| INT-001 | PASS | `AppBootstrapApiIntegrationTest` | 실제 익명 HTTP 200, 두 플랫폼 격리, 정책 없음 `null`, 플랫폼 잘못 입력 시 400 |
| INT-002 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 운영자 수정, 정수 6열 저장, 잘못된 버전과 숫자 JSON 거부 |
| INT-003 | PASS | `AppBootstrapApiIntegrationTest` | TTL 안의 `[startsAt, endsAt)` 경계, 동률 정렬 및 빈 배열 |
| INT-004 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 인접 POST/앱 경로, 세션·JWT·CSRF·권한 제한, V34 접근 기록, V20 무변경 |
| INT-005 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | TTL 경계 및 모든 운영자 변경의 커밋 직후 반영 |
| INT-006 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 다른 연결의 미커밋 값 격리, 롤백 뒤 원본 유지, 커밋 뒤 새 값 |
| INT-007 | PASS | `FlywayMigrationIntegrationTest` | 연속 V1–V40, 재적용 0, DB 직접 입력 제약과 카탈로그 |
| INT-008 | PASS | `OperatorAppPolicyAndNoticeIntegrationTest` | 동시 upsert 값 일관성, commit 전 구값을 읽은 느린 조회의 캐시 덮어쓰기 방지 |
| INT-009 | PASS | `AppBootstrapApiIntegrationTest` 및 세 `Missing*Terms` 독립 컨텍스트 | 세 버전의 설정값을 분리하고 각각의 설정을 실제로 생략했을 때 해당 키만 명시적 `null` |
| INT-010 | PASS | `OpenApiSpecificationIntegrationTest` | 익명 GET, 운영자 세션·오류, nullable 스키마 및 `docs/api/openapi.json` 생성 |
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

- 임시 V40에서 검증했다. #404가 사용하는 V40과 번호가 겹치므로 병합 전에는 배포하지 않는다. 새 migration만 추가했고 이전 SQL은 바꾸지 않았다.

### Concurrency and idempotency

- 플랫폼을 PK로 하여 한 SQL 문으로 upsert하고, 이전 generation에서 시작한 로더는 커밋 뒤의 캐시에 저장하지 않는다.

### Transactions and event ordering

- 무효화는 `afterCommit`에서만 수행한다. 롤백 시 기존 값이 유지되며 로딩 트랜잭션의 정책·팝업·경계는 동일한 DB 스냅샷에서 읽는다.

### External APIs

- 외부 호출을 추가하지 않았다. 팝업 링크 및 스토어 주소는 이 API를 호출할 때 서버가 가져오지 않는다.

### Failure recovery and reconciliation

- 조회 장애는 성공으로 저장되지 않아 다음 요청에서 다시 읽는다. 프로세스를 재시작하면 캐시가 비워지며 DB가 기준이다.

## 7. Regression and residual risk

- #404 병합 후 `./harness sync`로 rebase하고 앱 마이그레이션을 V41로 승격한다. 최신 migration 수를 단언하는 회귀 테스트와 약관 설정을 맞추고, 새 DB에서 Flyway 연속·재적용, 전체 단위·통합 테스트, OpenAPI 및 모든 하네스 검증을 다시 실행한다.
- `POST /api/v1/app/bootstrap`, 인접 앱 인증, 운영자 세션·CSRF 및 기존 V34 접근 기록을 회귀 검증했다. 클라이언트 배포, 운영자 UI 및 외부 인프라는 이 실행의 대상이 아니다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-405-TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE.md`
- JUnit XML: `build/test-results/test/`, `build/test-results/integrationTest/`
- 익명 HTTP 증거: `TEST-com.dnd.qello.AppBootstrapApiIntegrationTest.xml`의 `system-out`.
  `GET /api/v1/app/bootstrap?platform=IOS` → `200 OK`, `Content-Type: application/json`;
  응답에 합성 IOS 정책(`1.9.0`, `1.10.0`), 활성 공지 1건, 서로 다른 세 약관 버전이 들어갔다.
- OpenAPI: `docs/api/openapi.json`
- 정리: Gradle 테스트 프로세스 종료 후 이번 실행의 Testcontainers가 남아 있지 않음을 확인했다.
- Related ADR: `docs/adr/0001-database-schema-ownership.md`, `docs/adr/0006-split-operator-and-device-authentication.md`
- CI run / PR: 없음 (로컬 검증, 미커밋 인계)

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미검증 범위가 명시됨
- [x] V41 승격과 설정 연동 재검증은 선행 #404 병합에 의존함
- [ ] PR 설명과 대조 (아직 PR 없음)
