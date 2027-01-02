# Test Report: TEST-PLAN-GH-479-APP-VERSION-GATE

> Created at: `2027-01-02T15:24:50+09:00`
> GitHub Issue: `#479`
> Branch: `fix/gh-479-app-version-gate`
> Commit: `3293e19c` (기준 HEAD; 검증 대상은 미커밋 작업 트리)

## 1. Executive summary

- Result: `PASS` (로컬 구현 및 검증)
- Tested scope: 앱 API 버전 게이트, 실제 JWT·가입·재발급·탈퇴·질문, PostGIS 무변경 증거,
  정책 변경과 캐시 동시성·실패 공유, CORS·보안 체인 분리, 오류 로그 및 OpenAPI.
- Unverified scope: 실물 기기와 배포된 서버, 인스턴스 간 무효화 전파 및 별도 성능 부하.
- Release recommendation: Android #98은 PR #102로 병합됐고, 격리 환경의 에뮬레이터에서
  APP-10(BUG-022) 절차를 확인했다(§4.1). 배포는 별도 승인 뒤에 한다.

## 2. Environment

런타임과 도구 버전만 기록한다. `.env` 값, 토큰, 서버 주소, 계정/IAM 식별자는
기록하지 않는다.

| Item | Version / safe description |
| --- | --- |
| Java | Temurin 21.0.13.1 |
| Spring Boot | 3.5.16 |
| Database | 로컬 Testcontainers의 격리 PostgreSQL 16/PostGIS 3.5 |
| Test runner | JUnit 5 |
| Docker | Engine 29.7.2, Compose 5.4.0 |
| 배포 스크립트 검사 | 격리 Python 3.14 / CI와 동일한 PyYAML 6.0.3 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test integrationTest` — 단위 | PASS | 2,234 / 실패 0 / 건너뜀 0 | 두 단계 합계 4분 43초 | `build/test-results/test` |
| `./gradlew test integrationTest` — 통합 | PASS | 1,195 / 실패 0 / 건너뜀 0 | 위와 같음 | `build/test-results/integrationTest` |
| `./gradlew javaConventionCheck` | PASS | 관례 JUnit 26 / 실패 0, Spotless·Checkstyle 포함 | 10초 | `build/test-results/javaConvention*Test` |
| `./gradlew integrationTest --tests "*OpenApiSpecificationIntegrationTest" --rerun-tasks` | PASS | 20 / 실패 0 / 건너뜀 0 | 13초 | `docs/api/openapi.json`, 전체 operation 구조 비교 |
| `./harness check` | PASS | 저장소·JUnit·워크플로·Husky 정책 및 Hook 회귀 | — | 하네스 종료 0 |
| `npm run hooks:validate`, `git diff --check` | PASS | — | — | 두 명령 종료 0 |
| `./harness test-run --id TEST-PLAN-GH-479-APP-VERSION-GATE` | PASS | 앞선 전체 테스트 결과 재사용 및 보고서 생성 | — | 이 보고서 |
| `./harness pr-ready --project-tests` (CI와 같은 PyYAML 환경) | PASS | 추가 배포 스크립트 테스트 61 / 실패 0 / 건너뜀 0 | Gradle 3분 49초 | `build/test-results/deploymentTest`, 검사 종료 0 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `AppVersionGateFilterTest.enforcesNumericMinimumOnly` | 최소값·권장 버전·숫자 경계·선행 0 |
| UNIT-002 | PASS | `rejectsInvalidHeaders`, `acceptsVersionComponentBounds` | 형식·누락·중복·검사 우선순위 |
| UNIT-003 | PASS | `separatesPlatformsAndStillValidatesMissingPolicy` | 플랫폼별 정책 및 무정책 |
| UNIT-004 | PASS | `returnsUnavailableOnlyForLookupErrors`, `leavesDownstreamExceptionAlone` | 조회 장애만 503, 다음 요청 복구 |
| UNIT-005 | PASS | `bypassesOnlyTheUnconditionalRequests`, `doesNotWidenBootstrapExemption` | 정확한 GET bootstrap·OPTIONS |
| UNIT-006 | PASS | `AppVersionGateFilterTest`, `AuthEntryPointsTest` | UTF-8 JSON·고정 시각·기존 401·403·CSRF, 오류 로그 |
| UNIT-007 | PASS | `BootstrapCacheTest` | 동시 8건 성공·실패 공유, 다른 플랫폼 및 다음 세대 진행, TTL·게시 경계·3회 한도 |
| INT-001 | PASS | `AppVersionGateIntegrationTest.blocksBothListsBelowMinimum` | 두 목록 426, 지원 앱의 같은 토큰은 200 |
| INT-002 | PASS | `blocksQuestionWithoutConsumingItsKey`, `supportedQuestionControlsTheReproduction` | 거절 시 무저장, 지원 버전·같은 키에서 정확히 1행 |
| INT-003 | PASS | `evaluatesVersionBeforeBearerAuthentication` | 만료·무토큰·역할보다 게이트 우선 |
| INT-004 | PASS | `blocksSignupBeforeAnyWrites` | 구버전 가입 무변경, 지원 버전 201 |
| INT-005 | PASS | `preservesDeviceCredentialOnBlockedReissue` | 기기 자격 행 전체 불변, 이후 토큰 발급 |
| INT-006 | PASS | `blocksWithdrawalAndCancellationBeforeMutations` | 양쪽 계정·푸시·전달·위치 불변, 지원 버전 정상 전이 |
| INT-007 | PASS | `appliesCommittedPolicyToExistingSession` | 커밋 직후 기존 토큰 차단·복구, 롤백 보존, 스토어 응답 |
| INT-008 | PASS | `isolatesPoliciesByPlatform` | 플랫폼별 최소값·권장 업데이트·무정책 분리 |
| INT-009 | PASS | `rejectsRawHeadersBeforeAuthOrSignup` | 원시 헤더 오류와 가입 쓰기 차단 |
| INT-010 | PASS | `AppVersionGateFailureIntegrationTest.rejectsWritesWhilePolicyIsUnavailable` | 실패 3종 503, 무저장·같은 키 복구 |
| INT-011 | PASS | `AppVersionGateIntegrationTest.limitsBootstrapExemptionToExactGet` | 정확 경로의 응답·쿼리·bearer 유지 |
| INT-012 | PASS | `CorsConfigurationIntegrationTest` | preflight·일반 OPTIONS, 426·401 CORS 유지 |
| INT-013 | PASS | `AppVersionGateIntegrationTest.keepsVersionGateLocalToAppChain` | CORS < 필터 < bearer, 서블릿 독립 등록 0개 |
| INT-014 | PASS | 승인 계획 §9의 기존 클래스와 전체 단위·통합 테스트 | 기존 업무·인증 단언과 운영자 과거 세대 경합 유지 |
| INT-015 | PASS | `OpenApiSpecificationIntegrationTest.documentsVersionGateAcrossAppOperations`, `writesSpecificationArtifact` | 전체 89개 중 55개 적용, 34개 제외, 의도하지 않은 구조 차이 0개 |

### 4.1 APP-10 에뮬레이터 확인

2027-01-02에 병합된 Android `main`(`add91c7`)의 debug 앱 1.0.0과 이 작업 트리의 서버를 격리 DB에 연결해
확인했다. 정책과 질문 데이터는 DB에 직접 넣었고, 정책 변경은 캐시 만료(최대 60초) 뒤에 반영됐다.
운영자 화면을 통한 즉시 반영은 이 절차가 아니라 INT-007이 확인한다.

| 확인 | 결과 |
| --- | --- |
| 최소 1.0.0: 가입, 받은·보낸 목록 | 가입 완료, 두 목록 200 |
| 최소 1.0.0: 질문 발송 | 202, 질문 1건 저장 |
| 같은 세션에서 최소 1.0.1로 상향 후 질문 발송 | 426, 질문 수 변화 없음, 업데이트 안내 표시 |
| 최소 1.0.1: 받은·보낸 목록 | 둘 다 426, 업데이트 안내 표시 |
| 최소 1.0.1: bootstrap | 200 |
| 안내 표시 중 뒤로 가기 | 닫히지 않음 |
| 최소 1.0.0으로 복구 후 앱 재시작 | 로그인 유지, 메인 진입 |

격리 환경에는 푸시 provider가 없어 기기 등록이 500이었고, 승격된 moderation release를 넣기 전에는
지원 버전의 질문 발송이 503이었다. 둘 다 게이트를 통과한 뒤의 환경 설정 문제이며 release를 넣은 뒤 202를 확인했다.

## 5. Failures and diagnostics

- 구현 전: 두 목록과 등록이 각각 200·200·202, 정책 커밋 직후도 동일했다.
  조회 장애 3종의 요청은 202, CORS 구버전 요청은 401, 만료 정각의 Android 8건에 로더가 5번 호출됐다.
- 첫 전체 실행에서 정책 커밋 뒤의 새 요청이 이전 로더에 막혀 기존 운영자 회귀의 200 단언이 실패했다.
  1차 리뷰 재현에서는 8건 중 1건만 원래 실패를 받았고 503 원인 로그는 0건이었다.
  기존 단언은 유지하고, 무효화와 결과 공유를 분리해 세대별 진행 중 조회로 수정했다.
- 첫 `pr-ready --project-tests`는 배포 스크립트 테스트 61개 중 55개가
  `ModuleNotFoundError: No module named 'yaml'`로 실패했다. 앱 코드가 아니라 실행기 의존성이다.
  CI의 고정 버전을 임시 uv 환경에 넣어 같은 검사를 재실행했고 61개 모두 통과했다.
  시스템 Python과 저장소 의존성은 변경하지 않았다.

## 6. Potential issues

### Application code

- 두 헤더는 호환성 정보이며 인증이나 플랫폼 증명이 아니다. 누락·중복은 인증 전 400이므로
  브라우저와 직접 호출 도구도 헤더를 보내야 한다. 공개 bootstrap과 OPTIONS에는 이 요건이 없다.

### Infrastructure and resource limits

- 다른 인스턴스까지 정책 변경을 전파하지 않는다. 다른 인스턴스는 TTL(기본 60초)까지 이전 정책을
  사용할 수 있다. 부하 테스트나 운영 커넥션 수요의 실측은 포함하지 않았다.

### Database and migrations

- 새 스키마나 마이그레이션은 없다. PostGIS에서 거절된 가입·질문·탈퇴 요청과 기기 자격 행을 비교했다.

### Concurrency and idempotency

- 같은 플랫폼·세대의 진행 중 조회만 공유한다. 실패 결과는 저장하지 않는다.
  지속 장애 시 새 요청 묶음은 다시 조회하며, 차단한 질문은 멱등 키를 소비하지 않는다.

### Transactions and event ordering

- 정책 커밋 뒤에만 캐시를 무효화한다. 새 세대는 이전 로드를 기다리지 않고, 이전 로드는 새 캐시를 덮지 못한다.

### External APIs

- 버전 판정과 캐시 재시도는 외부 API를 호출하지 않는다. 실제 스토어 접속, FCM 발송, 운영 배포는 미실행.

### Failure recovery and reconciliation

- 정책·공지 조회 장애는 앱 API 503으로 이어진다. 예외를 API 응답에 반사하지 않고
  503 처리 시 `APP_ERROR`로 기록한다. 400·426 게이트 응답은 기록하지 않는다.

## 7. Regression and residual risk

- 계획의 `ERROR`는 enum 이름이며 기존 Jackson wire 값 `"error"`를 유지했다.
- 기존 테스트 단언을 바꾸거나 기본 헤더를 전역 적용하지 않았다.
- 실물 기기 QA, 운영·다중 인스턴스 확인, 배포는 미수행이다.

## 8. Artifacts

- Test plan: [TEST-PLAN-GH-479-APP-VERSION-GATE](../../test-plans/gh-479-TEST-PLAN-GH-479-APP-VERSION-GATE.md)
- Evidence: `.harness-local/orchestration/gh-479-evidence.md` (로컬 전용)
- Generated API: [OpenAPI](../../api/openapi.json)
- Related ADR: [ADR-0003](../../adr/0003-global-exception-handling.md) (proposed)
- CI run / PR: 미생성
- Changed files: production Java 7개 (`AppVersionGateFilter`, `ApiErrorResponseWriter`, `BootstrapCache`,
  `AppErrorCode`, `AuthEntryPoints`, `SecurityConfiguration`, `AppOpenApiConfiguration`), 단위 3개
  (`AppVersionGateFilterTest`, `AuthEntryPointsTest`, `BootstrapCacheTest`), 통합 테스트·지원 34개
  (승인 계획 §9 H의 30개와 `AppRequestHeaders`, `AppVersionGateIntegrationTest`,
  `AppVersionGateFailureIntegrationTest`, `OpenApiSpecificationIntegrationTest`),
  `docs/error-codes.md`, `docs/api/openapi.json`, 이 보고서 및 로컬 증거. `TASK.md`와 계획서는 그대로 두었다.

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨
- [ ] 실행 결과와 PR 설명이 일치함
