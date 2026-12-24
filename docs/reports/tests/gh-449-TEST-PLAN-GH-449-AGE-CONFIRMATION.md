# Test Report: TEST-PLAN-GH-449-AGE-CONFIRMATION

> Created at: `2026-12-24T21:22:21+09:00`
> GitHub Issue: `#449`
> Branch: `feat/gh-449-age-confirmation`
> Commit: `d8f48424` (1단계 커밋 위의 미커밋 2단계 변경으로 검증)

## 1. Executive summary

- Result: `PASS`. 승인 시나리오 7개와 필수 로컬 검사를 모두 통과했다.
- Tested scope: 가입 거부 순서, 기존 요청 시작 시각의 저장과 보존, V42→V43 호환, OpenAPI, 기존 가입·동시성·롤백 회귀.
- Unverified scope: Android 실기기·시험 앱 교체, 운영 DB 적용, PR CI. 나이 자체의 검증은 요구 범위가 아니다.
- Release recommendation: 이전 앱의 가입 본문에는 새 필드가 없다. `TASK.md`에 따라 Android #56을 병합하고 시험 앱을 해당 버전으로 바꾼 뒤에만 백엔드 병합을 검토한다. 병합·배포는 별도 승인 대상이다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| OS | macOS arm64 |
| Java | Eclipse Temurin 21.0.13.1 |
| Spring Boot | 3.5.16 |
| Database | PostgreSQL 16/PostGIS 3.5, 로컬 Testcontainers |
| Test runner | JUnit 5, Gradle wrapper |
| 보조 도구 | 사용자 지정 검증 PATH: Python 3.13.18, PyYAML 6.0.3, Terraform 1.17.1, 로컬 Docker Compose |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | ---: | --- | --- |
| `./gradlew integrationTest --tests '*OpenApiSpecificationIntegrationTest'` (구현 전 기준 생성) | PASS | 18 | 9초 | 재생성 결과가 기존 산출물과 동일 |
| `./gradlew --continue test … integrationTest …` (구현 전 실패 확인) | 예상대로 실패 | 통합 5 | 13초 | 단위는 새 서비스 인자 부재로 컴파일 실패, 통합 5건은 5절 참조 |
| `./gradlew spotlessApply … test … integrationTest …` (변경 Java만 포맷, 대상 테스트와 OpenAPI 생성) | PASS | 단위 79 / 통합 126 | 30초 | Spotless 및 관련 가입·계정·OpenAPI 회귀 |
| `./harness check` | PASS | — | — | JUnit 메서드·클래스 헤더 정책, 관례, 라벨, 워크플로, 훅 검사 |
| `./harness pr-ready --project-tests` 첫 시도 | 제한 시간 종료 | 단위 2,154 / 전체 통합 미완료 | 5분 | 감시 도구 제한; 이 시도를 전체 통과로 집계하지 않음 |
| `./harness pr-ready --project-tests` 재실행 | PASS | 단위 2,154 / 통합 1,209 / Java 관례 26 | Gradle 8분 21초 | `BUILD SUCCESSFUL`, `Local PR readiness checks passed.` |
| `npm run hooks:validate` | PASS | — | — | `Husky validation passed.` |
| `git diff --check` | PASS | — | — | 최종 래퍼 종료 코드 `project=0 hooks=0 diff=0`; 보고서 작성 후 변경 공백도 확인 |

최종 집계는 `build/test-results/{test,integrationTest,javaConventionArchitectureTest,javaConventionSourceTest}`의 JUnit XML 기준이다. 실패·오류·스킵은 모두 0이다. 독립 단위·통합 전체 실행과 보고서를 중복 생성하는 `./harness test-run` 대신, 지정된 `pr-ready --project-tests`로 동일 Gradle 테스트와 Java 관례 검사를 한 번에 실행하고 이 표준 양식에 기록했다.

## 4. Scenario results

아래 ID의 접두사는 모두 `TEST-PLAN-GH-449-AGE-CONFIRMATION-`이다.

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `DeviceRegistrationServiceTest.rejectsMissingAgeConfirmationBeforeSignupChecks`, `rejectsReRegistrationOfActiveInstallation` | `null`·`false`는 `AUT-VAL-009`와 필드명. 약관·닉네임 검사와 저장 없음. 이미 등록된 기기는 `false`여도 기존 기기 오류 우선. |
| UNIT-002 | PASS | `DeviceRegistrationServiceTest.keepsOneInstantAcrossSignup` | 닉네임 검사에서 시계를 전진시켜도 저장하는 확인 시각은 요청 시작 시각이다. 기존 약관·자격증명 시각 단언 유지. |
| UNIT-003 | PASS | `AccountAgeConfirmationTest`, `AccountJpaMapperTest` | 프로필·닉네임·이미지·상태 변화와 매핑 시 보존. 기록 없는 계정은 NULL. |
| INT-001 | PASS | `NicknameChangeLimitIntegrationTest.nicknameChangePreservesSignupAgeConfirmation` | 확인한 요청은 201. DB에서 시작 시각을 읽고, 시계를 전진시키고 닉네임 변경 후에도 같은 값임을 확인. |
| INT-002 | PASS | `SignupTermsConsentIntegrationTest.rejectsUnconfirmedAgeWithoutWrites` | 누락·`null`·`false` 각각 400 `AUT-VAL-009`. 네 테이블 모두 0행. |
| INT-003 | PASS | `AccountAgeConfirmationMigrationIntegrationTest.upgradesFromV42WithoutRequiringAgeConfirmation` | 임시 DB에서 V42 당시 행, V43 뒤 이전 방식 INSERT 모두 NULL. 컬럼 타입·nullable·기본값 없음 확인. |
| INT-004 | PASS | `OpenApiSpecificationIntegrationTest.documentsSignupAgeConfirmation`, `writesSpecificationArtifact` | 실행 중인 앱의 스펙에 필수 boolean과 400 오류 코드. 공식 테스트로 산출물 재생성. |

## 5. Failures and diagnostics

- 구현 전: 확인 값 누락·`null`·`false`가 모두 201을 반환했다. `true` 요청은 201이지만 DB 확인 시각이 NULL이었다. OpenAPI 필수 목록에 확인 필드가 없었다. 단위 테스트는 새 `register` 인자가 없어 컴파일 단계에서 실패했으며 본문은 실행되지 않았다.
- 최초 전체 검증은 감시 도구 5분 제한으로 통합 테스트 도중 종료됐다. 동일 코드와 도구로 제한을 20분으로 늘려 전체 검증을 다시 실행했다. 1단계에서 PyYAML이 없어 실패했던 배포 테스트 클래스는 지정된 PATH에서 38개 모두 통과했다.
- 하네스가 로컬 `main` 갱신을 시도했지만 다른 worktree에 체크아웃돼 Git이 거부했다. 기존 `origin/main` 조상 검사는 통과했고 브랜치는 바뀌지 않았다. 성공한 실행의 마지막 `git diff --check` 두 건은 PTY 페이저만 닫아 종료 코드 0을 확인했다.

## 6. Potential issues

### Application code

- 다른 유효성 규칙을 통과한 이전 앱의 신규 가입은 필드가 없으므로 400이다. 기존 로그인·토큰 재발급 계약은 그대로다.

### Infrastructure and resource limits

- 인프라 변경 없음. 전체 테스트는 로컬 실행 도구 의존성이 있으므로 지정 환경을 사용했다. CI와 운영 배포는 미실행이다.

### Database and migrations

- V43은 nullable 컬럼 추가만 한다. 2단계에서 SQL을 수정하지 않았다. 운영 DB의 적용 시간과 잠금은 확인하지 않았다.

### Concurrency and idempotency

- 이미 등록된 설치의 409와 동시 요청에서 단일 계정만 커밋되는 기존 계약을 회귀 검증했다.

### Transactions and event ordering

- 계정 INSERT에 시각을 함께 저장하므로 계정과 확인 기록이 분리 커밋되지 않는다. 기존 자격증명·동의·토큰 단계의 롤백 테스트 5개가 통과했다.

### External APIs

- 확인이 없으면 닉네임 외부 검사를 호출하지 않는다. 유효 요청의 외부 연동과 재시도 규칙은 변경하지 않았다.

### Failure recovery and reconciliation

- V43을 유지한 채 이전 형식의 INSERT가 가능한 것을 확인했다. 컬럼 제거와 기존 계정 소급은 하지 않는다.

## 7. Regression and residual risk

- 신규 필드가 포함된 Android 앱의 배포·호환 확인이 병합 게이트다. 로컬 PASS는 그 승인이나 운영 환경 검증을 대체하지 않는다.
- 기존 승인 단언을 제거·완화하지 않았다. 가입 테스트의 정상 fixture에 `ageOver14Confirmed: true`만 추가하고, 재등록 오류 우선순위와 요청 시작 시각 단언을 보강했다.

## 8. Artifacts

- 테스트 계획: [TEST-PLAN-GH-449-AGE-CONFIRMATION](../../test-plans/gh-449-TEST-PLAN-GH-449-AGE-CONFIRMATION.md)
- 생성 OpenAPI 문서: [openapi.json](../../api/openapi.json)
- 오류 코드: [docs/error-codes.md](../../error-codes.md)
- 관련 ADR: [ADR-0001](../../adr/0001-database-schema-ownership.md), [ADR-0003](../../adr/0003-global-exception-handling.md)
- CI run / PR: 생성하지 않음.

## 9. Reviewer checklist

- [x] 모든 P0 승인 시나리오 구현 및 검증
- [x] 테스트 메서드 `@DisplayName`, 클래스 생성 시각과 원본 시나리오 검사
- [x] 전체 단위·통합 테스트 통과
- [x] 잠재 문제 분석 및 테스트 보고서 생성
- [x] 비밀정보 없이 미실행 검증 명시
- [ ] 독립 검토 및 PR 설명과 대조 — 이 단계에서 하지 않음
