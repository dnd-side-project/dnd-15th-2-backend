# Test Report: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE

> Created at: `2026-12-24T18:52:26+09:00`
> GitHub Issue: `#448`
> Branch: `feat/gh-448-terms-effective-date`
> Commit: `93e75c5c`
>
> 검증 대상: 위 Task 2 커밋에 Task 3 미커밋 변경을 적용한 작업 트리.

## 1. Executive summary

- Result: **PASS**. 승인된 Task 1~3 시나리오 14개와 최종 로컬 검증이 모두 통과했다.
- Tested scope: 약관 일정·설정, 가입과 이력 저장, 위치 동의·재동의, bootstrap 응답·캐시, 프로필 기동 및 OpenAPI 계약.
- Unverified scope: 별도 성능 테스트, GitHub CI, 배포 환경, 약관 웹과 안드로이드·운영 약관 값. 로컬 하네스 검증은 배포 승인으로 간주하지 않는다.
- Release recommendation: 독립 검토와 CI를 진행할 수 있다. 실제 약관 전환은 게시 주소와 출시 순서를 확인한 뒤 별도로 승인한다.

## 2. Environment

| 항목 | 버전 또는 환경 |
| --- | --- |
| Java / Gradle | Java 21.0.13.1 / Gradle Wrapper 8.14.3 |
| Spring Boot | 3.5.16 |
| Database | Testcontainers PostGIS; 전체 테스트에서 LocalStack S3 fixture도 사용 |
| Test runner | JUnit 5 |
| 배포 테스트 fixture | CI와 동일한 Python 3.13, PyYAML 6.0.3, Terraform 1.17.1. 시스템 도구 대신 임시 로컬 환경을 사용했다. |

## 3. Execution results

| 명령 / 검증 | 최종 결과 | 테스트 수 | 증거 |
| --- | --- | --- | --- |
| Task 1 `./gradlew test --tests 'com.dnd.qello.terms.*'` | PASS | 48 | 일정 2, 설정 검증 46. |
| Task 2 `./gradlew test` 및 대상 `integrationTest` | PASS | 2,166 / 96 | 가입·위치 동의·등록 롤백 회귀. Task 3에서 폐기한 설정 테스트가 포함된 당시 건수다. |
| Task 3 `./gradlew test` 및 대상 `integrationTest` | PASS | 2,149 / 74 | bootstrap, 가입 동의, local·dev 기동, OpenAPI. |
| `./harness test-run --id TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE` | PASS, 종료 0 | 단위 2,149 / 통합 1,203 | 최종 단위 실행은 동일 입력의 검증 결과 재사용, 전체 통합 실행 8분 6초. 실패·오류·건너뜀 0. |
| `./harness pr-ready --project-tests` | PASS, 종료 0 | Java 컨벤션 26; 단위·통합은 위 결과 재사용 | `./gradlew check` 6초, Spotless·Checkstyle 통과. |
| `./harness check`, `npm run hooks:validate`, `git diff --check` | PASS | 해당 없음 | 별도 하네스 정책 검사, 훅 계약, 패치 공백 검사. |
| `git grep` 레거시 키·타입 검색 | PASS | 해당 없음 | `src`에서 레거시 키 3개와 `LocationConsentProperties`가 0건. |

JUnit 근거: `build/test-results/{test,integrationTest,javaConventionArchitectureTest,javaConventionSourceTest}/TEST-*.xml`.

## 4. Scenario results

| 시나리오 ID | 결과 | 테스트 | 확인 내용 |
| --- | --- | --- | --- |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-001` | PASS | `TermsScheduleTest.resolvesCurrentRevisionAtBoundaries` | 미게시, 시행 1ns 전·정각·1ns 후, 다음 경계. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-002` | PASS | `TermsScheduleTest.acceptsConsentFromLatestRequiredRevision` | 일반 개정 후 유지, 필수 재동의 이후 제한 및 유지, 미래·미등록 버전 거부. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-003` | PASS | `TermsPropertiesTest` | 세 종류의 누락·형식·중복·시행 순서·URL 검증. 서비스·개인정보 재동의 요구 거부, 1자·100자와 URL 생략 허용. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-004` | PASS | `DeviceRegistrationServiceTest.keepsOneInstantAcrossSignup` | 닉네임 검사 중 시각 전환에도 시작 시각 1회와 당시 버전으로 자격증명 및 이력 3건 저장. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-005` | PASS | `DeviceRegistrationServiceTest.failsClosedWithoutEffectiveRevision` | 세 약관별 빈 일정·미래 일정은 `AUT-APP-015`, 무저장. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-006` | PASS | `LocationConsentServiceTest.appliesReconsentRequirement` | 재동의 필요 여부와 이력 상태에 따라 조회·접근 결과 일치, 추가 쓰기 없음. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-007` | PASS | `LocationConsentServiceTest.rejectsConsentToUpcomingRevision` | 미래 버전 직접 동의는 `DIR-APP-010`, 무저장. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-008` | PASS | `BootstrapCacheTest.expiresAtNextBoundaryInsideTtl` | TTL 60초일 때 29초는 캐시 적중, 30초 정각은 새 버전 재조회. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-001` | PASS | `TermsRevisionSwitchIntegrationTest.switchesSignupAtEffectiveInstant` | 시행 1초 전·정각의 두 버전 교차 요청. 거부 시 `AUT-APP-014`, 네 테이블에 무저장. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-002` | PASS | `TermsRevisionSwitchIntegrationTest.keepsLocationAccessUntilRequiredRevision` | 일반 개정 후 실제 위치 갱신 성공, 필수 재동의 후 `DIR-APP-009`, 새 동의 후 복구. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-003` | PASS | `AppBootstrapApiIntegrationTest.switchesTermsAtEffectiveInstant` 및 미게시 INT-009 회귀 | 팝업·TTL보다 먼저 시행되는 정각에 `terms`와 `termsVersions` 동시 전환. UTC와 URL·미게시 값의 명시적 null. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-004` | PASS | `SignupTermsConsentIntegrationTest.profileFilesBindCurrentVersions` | default 빈 일정, dev/local `dev-v1`, test `test-v1`. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-005` | PASS | `LocationConsentConfigurationIntegrationTest.missingEffectiveVersionDependsOnCollectionGate` | 위치 약관이 비었거나 미래 일정뿐이면 수집 OFF에서만 기동. |
| `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-006` | PASS | `OpenApiSpecificationIntegrationTest.documentsBootstrapTermsDetails` | `terms`와 세 종류 필수, 객체 또는 null, URL null 허용, `effectiveAt`은 date-time. |

## 5. Failures and diagnostics

- 구현 전 RED: Task 1은 일정 타입 없음, Task 2는 새 생성자 및 `consentAt` 없음, Task 3은 `CurrentTerms` 없음으로 각각 테스트 컴파일 단계에서 예상대로 실패했다.
- 첫 Task 3 대상 통합 실행(74개 중 2개 실패): 미게시 중첩 컨텍스트가 실제 시각에서 시작해 이미 v2를 반환했다. 테스트용 가변 시계 초기값을 고정하고 동일 단언으로 재실행해 74개 모두 통과했다. Spotless가 지적한 줄바꿈도 고친 뒤 최종 검증을 통과했다.
- 첫 `harness test-run` 및 `pr-ready --project-tests`: 기본 Python에서 `yaml`을 import할 수 없어 배포 fixture 37개가 실패했다. CI 고정 버전의 Python 의존성과 Terraform을 로컬 가상 환경에 마련한 뒤 대표 2개와 최종 전체 1,203개가 통과했다.
- 첫 전체 실행에서 개인정보 약관 미게시 HTTP 테스트 1개가 예상한 JSON 대신 `text/plain`을 받아 실패했다. 원인은 확정하지 못했다. 다음 전체 실행들과 최종 실행에서는 재현되지 않았으며 단언 완화나 재시도 코드는 추가하지 않았다.
- `pr-ready`의 로컬 `main` 갱신 시도는 `main`이 다른 worktree에 체크아웃되어 있어 Git이 거부했다. 원격 `main`과 추적 참조가 동일함을 읽기 전용으로 확인했고, 브랜치 변경 없이 `pr-ready`가 완료됐다.

## 6. Potential issues

### Application code

- `termsVersions`는 같은 스냅샷의 `terms`에서 파생된다. 이전 호환 필드는 그대로지만 실제 운영 URL은 게시 전 확인이 필요하다.

### Infrastructure and resource limits

- 전체 테스트는 Docker와 CI 버전의 Python·Terraform fixture에 의존한다. 별도 부하·성능 및 배포 환경 검증은 실행하지 않았다.

### Database and migrations

- 스키마 변경 없음. 시행 전후 가입·위치 접근의 원장 및 거부 시 무저장을 PostGIS에서 검증했다.

### Concurrency and idempotency

- 동시 가입과 위치 동의·철회 경합 회귀가 통과했다. 캐시 무효화 및 로딩 중 게시 경계 재시도도 기존 테스트로 확인했다.

### Transactions and event ordering

- `DeviceRegistrationTransactionIntegrationTest`로 저장 지점별 실패 후 전체 롤백·재가입을 확인했다. 위치 접근은 최신 이력 순서를 유지한다.

### External APIs

- 서버는 약관 본문 주소에 요청을 보내지 않는다. 약관 웹이나 앱의 실제 접근성·호환성은 검증 범위 밖이다.

### Failure recovery and reconciliation

- 잘못된 일정은 기동을 막고, 게시 경계가 연속으로 바뀐 조회는 재시도 가능 오류 후 복구된다. 이미 시행된 버전을 제거하거나 이전 이미지로 되돌리면 새 버전의 위치 동의가 거부될 수 있으므로 수정 배포를 우선한다.

## 7. Regression and residual risk

- `LocationConsentPropertiesTest`는 레거시 설정과 함께 제거했다. 형식 검증은 `TermsPropertiesTest`, 수집 게이트의 미게시 기동 조건은 `LocationConsentConfigurationIntegrationTest`에서 검증한다.
- 일반 개정과 필수 재동의를 실제 운영에서 적용하기 전, 앱이 bootstrap 버전을 사용하도록 먼저 출시하고 공지·재동의 기준을 확인해야 한다.
- 최초 전체 실행의 비JSON 응답은 재현되지 않은 상태이므로 재발 시 응답 상태와 콘텐츠 타입을 수집해 별도로 추적한다.

## 8. Artifacts

- Test plan: [TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE](../../test-plans/gh-448-TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE.md)
- Design: [약관 버전 시행일 전환](../../superpowers/specs/2026-12-24-terms-effective-date-design.md)
- OpenAPI: [재생성된 사양](../../api/openapi.json). 생성 테스트와 결정성 테스트를 통과했다.
- Related ADR: [JPA/JDBC 경계](../../adr/0002-jpa-jdbc-boundary.md), [성공 응답 계약](../../adr/0005-api-success-response-contract.md).
- CI run / PR: 이 작업에서 실행·생성하지 않았다.

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트와 범위가 명시됨
- [ ] 후속 이슈: 비JSON 응답이 재발해 원인이 확인되면 등록
- [ ] PR 설명 대조: PR 생성 후 검토자가 확인
