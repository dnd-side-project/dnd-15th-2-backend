# GitHub Issue #405 Task Contract

> Generated at: `2026-12-08T20:14:49+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `스플래시용 앱 버전 정책·공지 조회 API와 운영자 관리 API`
- GitHub Issue: `#405`
- Branch: `feat/gh-405-app-bootstrap-notice`
- Base branch: `main` (`origin/main` `67d7b19f`, 선행 Flyway migration `V40__add_terms_consent_history.sql`)
- 최종 Migration 번호: `V41` (`V41__add_app_version_policy_and_notice.sql`, 병합 순서 #404 `V40` → #405 `V41`)
  - 병렬 구현 전략(D-405-2 안 A 확정, 2026-12-08T20:50:13+09:00): #404 병합 전에는 임시 V40으로 전체 테스트를 수행했다. `67d7b19f` 기준 rebase에서 앱 migration을 V41로 승격하고 `TermsProperties`와 `LocationConsentProperties` 빈을 연결했다.
- 소유 파일 표 승인 상태: `APPROVED` — 사용자 발언 `"모두 추천안으로 승인"` (2026-12-08T20:50:13+09:00); 보고서 경로 `docs/reports/tests/gh-405-*.md` 정정 승인 `"승인"` (2026-12-08T21:32:34+09:00); `CoordinatePurgeMigrationIntegrationTest.java` 소유 추가 승인 `"승인"` (2026-12-08T21:51:50+09:00); `AccountPersistenceIntegrationTest.java`·`NotificationPreferenceMigrationIntegrationTest.java` 소유 추가 승인 `"승인"` (2026-12-08T22:00:38+09:00)
- 테스트 계획 승인 상태: `APPROVED` — `TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE` (`docs/test-plans/gh-405-TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE.md`), 사용자 발언 `"승인"` (§3 세부 규칙 포함 확정, 2026-12-08T21:21:11+09:00), Issue 댓글 `https://github.com/dnd-side-project/dnd-15th-2-backend/issues/405#issuecomment-7516763918`

## Objective

- 앱 스플래시에서 강제·권장 업데이트 판단, 팝업 공지 노출, 약관 현재 버전 확인을 `GET /api/v1/app/bootstrap?platform=` 비인증 GET 1회로 제공한다.
- 플랫폼별 앱 버전 정책(`app_version_policy`)과 공지(`notice`)를 백엔드 DB와 운영자 세션 기반 API(`/api/v1/operator/**`)로 관리하고, 짧은 인메모리 캐시와 수정 시 즉시 무효화를 적용한다.

## Scope

- Flyway migration으로 `app_version_policy` 테이블(플랫폼 `IOS`·`ANDROID`별 1행, `minimum_supported_major/minor/patch`, `latest_major/minor/patch`, `store_url`, `updated_at`, `minimum ≤ latest` row 비교 CHECK 제약)과 `notice` 테이블(`id`, `category`(`POLICY`·`GENERAL`), `title`, `body`, `show_as_popup`, `starts_at`, `ends_at`, `link_url`, `active`, `created_at`, `updated_at`, `starts_at < ends_at` 제약) 추가.
- 버전 표기 계약(확정, 2026-12-08): API는 `^\d+\.\d+\.\d+$` (`major.minor.patch`) 문자열만 허용(두 자리 `1.0`, 접미사 `-beta` 거부), 자리별 정수 비교(`1.10.0 > 1.9.0`), DB는 정수 컬럼 3개씩 저장.
- `GET /api/v1/app/bootstrap?platform=` 비인증 API: 해당 플랫폼의 버전 정책(행이 없으면 `null`), 현재 시각이 게시 기간 안이고 `show_as_popup=true`이며 활성 상태인 공지 목록, 약관 현재 버전(`SERVICE`·`PRIVACY`는 #404 `TermsProperties`, `LOCATION`은 `LocationConsentProperties`) 반환.
- `SecurityConfiguration`의 `appApiSecurityFilterChain`에서 `GET /api/v1/app/bootstrap`만 `permitAll`로 개방.
- 운영자 API(`/api/v1/operator/**`): 플랫폼별 버전 정책 조회·수정, 공지 생성·수정·비활성화·목록. 기존 `operatorReportCaseSecurityFilterChain`(운영자 세션 + CSRF + `hasRole("OPERATOR")` + `OperatorAccessLogFilter` → `operator_access_log` V34) 그대로 적용.
- bootstrap 조회 결과의 인스턴스 내 인메모리 TTL 캐시 및 운영자 수정 직후 즉시 무효화(외부 의존성 추가 없이 `Clock` 주입 기반 구현).
- OpenAPI 명세(`docs/api/openapi.json`), 오류 코드(`docs/error-codes.md` — `APP` 도메인 약어), 데이터 모델 문서(`DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `schema-manifest.md`) 갱신.

### 착수 확정 결정 (`CONFIRMED` — 사용자 승인 2026-12-08T20:50:13+09:00, `"모두 추천안으로 승인"`)

- **D-405-1 (bootstrap 캐시 TTL)**: `PT60S` (60초, 설정 키 `qello.app.bootstrap.cache-ttl`, 허용 범위 `PT0S`~`PT60S`). 운영자 수정 직후 같은 인스턴스 캐시는 즉시 무효화한다.
- **D-405-2 (#404 병합 전 #405 migration 검증 전략 — 안 A)**: 병렬 구현 동안 임시 `V40__add_app_version_policy_and_notice.sql`으로 로컬·통합 테스트를 모두 통과시키고, #404(`V40`) 병합 직후 `./harness sync` rebase에서 `V41__add_app_version_policy_and_notice.sql`로 승격하며 #404 약관 설정(`qello.terms.service-current-version`, `qello.terms.privacy-current-version`)을 최종 연결한다.
- **D-405-3 (PR #407 CodeRabbit 리뷰 A그룹 반영 — 사용자 승인 2026-12-09T01:52:57+09:00, `"A만 반영"`)**: CodeRabbit 인라인 리뷰 10건 중 A그룹 4묶음만 반영하고 B그룹 4건은 반영하지 않는다.
  - `BootstrapCache` 재조회 시도 횟수를 3회(`MAX_LOAD_ATTEMPTS = 3`)로 제한하고, 한도 소진 시 구값을 캐싱하지 않은 채 재시도 가능한 `503 Service Unavailable`(`APP-INFRA-001`, `ErrorCategory.INFRA`)를 반환한다.
  - `BootstrapProperties`에서 `qello.app.bootstrap.cache-ttl`의 허용 범위를 `PT0S`~`PT60S`로 제한해 60초 초과 설정을 기동 시 거부한다.
  - `INT-006`의 예열된 캐시 테스트를 유지하고 빈 캐시 상태의 별도 연결·쓰기 스레드 `REQUIRES_NEW` 롤백 격리 테스트 2건을 추가한다.
  - `VersionPolicyRequest`(성분 범위 `0..2147483647` 및 선행 0 정규화), `AppBootstrapApiSpec`(503 `APP-INFRA-001`), `OperatorAppApiSpec`(400 `CMN-VAL-001`·`APP-VAL-003` 구분) 설명을 보강해 `docs/api/openapi.json`을 런타임 재생성한다.
  - 테스트 추적성: 승인된 테스트 계획(`TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE`)의 기존 시나리오 ID(`UNIT-003`, `UNIT-005`, `INT-005`, `INT-006`, `INT-010`)를 위 A그룹 계약 범위로 확장해 검증하며, 테스트 보고서에 확장 근거를 함께 기록한다.

## Explicit exclusions

- 공지사항 목록 앱 API(`GET /api/v1/notices`)와 화면.
- 운영자 웹 콘솔 화면.
- 공지 다국어.
- 버전 정책·공지 변경 내용 전용 이력 테이블(호출 기록은 기존 `operator_access_log` V34로 갈음, `operator_action_audit` V20 미사용).
- "다시 보지 않기" 서버 저장(앱 로컬에 공지 `id` 저장).
- 안드로이드 저장소 변경(`versionName` `"1.0.0"` 변경 및 bootstrap 호출은 사용자에게 보고만 수행).
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Files | Owner | Required review |
| --- | --- | --- | --- |
| 작업 계약·범위 | `TASK.md` | 오케스트레이터 (`t3f`) | 사용자 소유 파일·결정 승인 |
| 테스트 계획 | `docs/test-plans/gh-405-*.md` | 계획 에이전트 (`omo-405-plan`) | 사용자 테스트 계획 승인 |
| Flyway migration (`V41`) | `src/main/resources/db/migration/V41__add_app_version_policy_and_notice.sql` (임시 V40 전략 채택 시 rebase 전까지 `V40__add_app_version_policy_and_notice.sql`) | 구현 에이전트 (`omo-405-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 서버 설정 | `src/main/resources/application.yml`, `src/main/resources/application-dev.yml`, `src/main/resources/application-local.yml`, `src/integrationTest/resources/application-test.yml` | 구현 에이전트 (`omo-405-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 앱 정책·공지·bootstrap production Java | `src/main/java/com/dnd/qello/app/**`, `src/main/java/com/dnd/qello/auth/config/SecurityConfiguration.java` | 구현 에이전트 (`omo-405-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| API·오류·데이터 모델·테스트 보고 문서 | `docs/error-codes.md`, `docs/product/data-model/schema-manifest.md`, `docs/product/data-model/DIRECTION_COMMUNICATION_ERD.md`, `docs/product/data-model/direction_communication.dbml`, `docs/api/openapi.json`, `docs/reports/tests/gh-405-*.md` | 구현 에이전트 (`omo-405-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 단위 테스트 | `src/test/java/com/dnd/qello/FlywayMigrationContractTest.java`, `src/test/java/com/dnd/qello/app/**` | 구현 에이전트 (`omo-405-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |
| 통합 테스트 | `src/integrationTest/java/com/dnd/qello/FlywayMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/CoordinatePurgeMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AccountPersistenceIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/NotificationPreferenceMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/OpenApiSpecificationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AppBootstrapApiIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/OperatorAppPolicyAndNoticeIntegrationTest.java` | 구현 에이전트 (`omo-405-impl`) | 독립 리뷰(`qello-review`) + PR 백엔드 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(clean working tree, `origin/main` `de1447bc`).
- 병행 작업 #404와 공통 수정 가능 파일: `docs/product/data-model/schema-manifest.md`, `DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `docs/error-codes.md`, `FlywayMigrationContractTest.java`, `FlywayMigrationIntegrationTest.java`, `docs/api/openapi.json`, `application*.yml`. 병합 순서는 #404 → #405이며 #404 병합 후 `./harness sync`로 rebase해 충돌 해결 및 약관 현재 버전 설정 연결을 완료한다.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 플랫폼별 정책이 다른 상태에서 `platform=IOS`와 `platform=ANDROID` 요청이 각 플랫폼 값을 반환한다(통합 테스트).
- 게시 기간 밖, 비활성, `show_as_popup=false` 공지는 bootstrap 응답에 없다(통합 테스트).
- 정책 행이 없는 플랫폼 요청은 버전 정책을 `null`로 반환한다(통합 테스트).
- 토큰 없는 bootstrap 호출은 200이고, 운영자 세션 없는 운영자 API 호출은 거부된다(통합 테스트).
- 세 자리 숫자 형식이 아닌 버전(`1.0`, `1.0.0-beta`)은 거부되고, `1.10.0`이 `1.9.0`보다 큰 버전으로 비교된다(단위·통합 테스트).
- `minimum_supported_version`이 `latest_version`보다 큰 정책과 `starts_at`이 `ends_at` 이후인 공지는 거부된다(통합 테스트).
- 운영자 수정 직후 같은 인스턴스의 bootstrap 응답에 새 값이 반영된다(통합 테스트).
- `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`가 통과한다.
- 독립 리뷰(`qello-review`) 통과 및 사용자 승인 절차를 준수한다.
