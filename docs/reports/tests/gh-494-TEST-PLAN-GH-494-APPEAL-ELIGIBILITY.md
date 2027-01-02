# Test Report: TEST-PLAN-GH-494-APPEAL-ELIGIBILITY

> Created at: `2027-01-02T17:43:56+09:00`
> GitHub Issue: `#494`
> Branch: `fix/gh-494-appeal-eligibility`
> Commit: `873a9659`

## 1. Executive summary

- Result: `PASS` — 구현과 로컬 검증을 완료했고, 검토 반영에서 오류 코드 카탈로그 갱신 차단을 해소했다.
- Tested scope: 접수자 자격·오류 매핑, 차단과 유예 중 접수 거절 및 복구, 기존 접수·조회·심사·연장 회귀,
  Spring OpenAPI 생성, Java 컨벤션, 하네스·배포 스크립트의 로컬 검증.
- Unverified scope: 실제 외부 서비스와 배포 환경은 접속하지 않았다. 검토 반영 후 전체 통합·배포 테스트의
  독립 재실행은 오케스트레이터가 담당한다. 아래 전체 통합·배포 결과는 검토 반영 전 실행이다.
- Release recommendation: 독립 재검증과 PR 검토를 받은 뒤 병합한다.

## 2. Environment

런타임과 도구 버전만 기록한다. `.env` 값, 토큰, 서버 주소, 계정/IAM 식별자는
기록하지 않는다.

| Item | Version / safe description |
| --- | --- |
| Java | Temurin 21.0.13.1 |
| Gradle / Spring Boot | 8.14.3 / 3.5.16 |
| Database | 격리된 PostgreSQL 16 / PostGIS 3.5 Testcontainers |
| Test runner | JUnit 5 |
| Deployment test support | 지정 Python 가상환경, PyYAML 6.0.3 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| 구현 전 집중 단위 테스트 (`AccountAppealFilingEligibilityCheckerTest`, `AppealCaseServiceTest`) | RED | 미실행 | 5초 | 접수 포트와 구현체가 없어 `compileTestJava` 실패 |
| 구현 전 집중 통합·명세 테스트, 1차 | RED / fixture 오류 | 5건 중 5건 실패 | 15초 | 차단 접수 201 및 명세 누락 재현. 정리 SQL 때문에 다른 3건은 설정 단계에서 실패 |
| 구현 전 집중 통합·명세 테스트, 정리 SQL 수정 후 | RED | 5건 중 3건 실패 | 10초 | 유예·차단 접수 201, 신규 명세 코드 누락. 기존 동작 2건 통과 |
| 범위 지정 `spotlessJavaApply` 및 집중 재검증·OpenAPI 생성 | PASS | 단위 20건, 통합·명세 52건 | 포맷 2초, 테스트 16초 | 새 테스트, 기존 이의제기, 계정 persistence 경계와 생성 명세 |
| `./gradlew test` | PASS | 2,286건 | 39초 | 실패·오류·건너뜀 0 |
| `./gradlew integrationTest` | PASS | 1,257건 | 3분 4초 | 실패·오류·건너뜀 0 |
| `./gradlew javaConventionCheck` | PASS | 컨벤션 JUnit 26건 | 6초 | Spotless, Checkstyle, baseline, Java 소스·아키텍처 검사 |
| `./gradlew deploymentTest` | PASS | 61건 | 3분 37초 | 로컬 합성 배포 fixture, 실패·오류·건너뜀 0 |
| `./harness test-run --id TEST-PLAN-GH-494-APPEAL-ELIGIBILITY` | PASS | 전체 단위·통합 결과 재사용 | — | 이 보고서의 템플릿 생성 |
| `./harness check` | PASS | — | — | 비밀정보·JUnit·워크플로·라벨·Husky 등의 정적 검사 |
| `./harness pr-ready --project-tests` | PASS | — | — | Gradle `check` 및 로컬 readiness 통과. 로컬 `main` 갱신 경고는 §5 참조 |
| `npm run hooks:validate`, `git diff --check` | PASS | — | — | Husky 설정과 공백 검사 |
| `git fetch origin main` 및 `git merge-base --is-ancestor origin/main HEAD` | PASS | — | — | `origin/main` 최신 기준이 검증한 HEAD인 `873a9659`와 일치 |
| 검토 반영: `OpenApiSpecificationIntegrationTest`, `AppealEligibilityIntegrationTest` | PASS | 37건 | 10초 | 실패·오류·건너뜀 0. OpenAPI 재생성 후 접수 기간과 복구 안내, GET 불변 확인 |
| 검토 반영: `./gradlew test javaConventionCheck` | PASS | 단위 2,286건, 컨벤션 JUnit 26건 | 44초 | 실패·오류·건너뜀 0 |
| 검토 반영: `./harness check`, `git diff --check` | PASS | — | — | 하네스 정책 검사와 변경 공백 검사 통과 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `AccountAppealFilingEligibilityCheckerTest` | ACTIVE USER 허용, 유예·차단 USER 및 ACTIVE OPERATOR 403, 미존재 404. 각 요청자 ID 1회 조회 |
| UNIT-002 | PASS | `AppealCaseServiceTest.rejectsUnsupportedTargetType`, `rejectsBeforeLookingUpTarget` | 미지원 유형은 자격 포트를 호출하지 않는다. 자격 거절은 원래 예외를 전달하며 소유권·판정·작업·접수 저장소·outbox를 호출하지 않는다. |
| UNIT-003 | PASS | `AppealCaseServiceTest.filesAfterCheckingEligibilityOwnershipAndDecision`, `rejectsFilingByNonOwner` | 자격→소유권→판정→작업→중복 검사→저장 순서. 비소유 403은 판정 조회 전에 종료 |
| INT-001 | PASS | `AppealEligibilityIntegrationTest.acceptsActiveAuthorOnlyOnce`, `preservesExistingFilingErrors` | 본인 201/OPEN 1행·중복 409. 비소유 403, 판정 불일치 404, 비BLOCK·기한 만료 409, 미지원 400, 무인증 401 및 추가 행 없음 |
| INT-002 | PASS | `AppealEligibilityIntegrationTest.refusesDuringWithdrawalAndAcceptsAfterCancellation` | 상태 전이 커밋 후 기존 토큰으로 403 `FLT-APP-002`/0행. 철회 뒤 같은 요청 201/OPEN 1행 |
| INT-003 | PASS | `AppealEligibilityIntegrationTest.refusesWhileBlockedAndAcceptsAfterUnblocking` | 상태 전이 커밋 후 기존 토큰으로 403 `FLT-APP-002`/0행. 해제 뒤 같은 요청 201/OPEN 1행 |
| INT-004 | PASS | `OpenApiSpecificationIntegrationTest.documentsAppealFilingEligibility`, 생성물 및 오류 코드 표 대조 | POST 403·404 각각 두 사유와 `ApiErrorResponse`, 앱 인증·기존 응답·GET 계약 유지. 신규 오류 두 행은 enum의 코드·HTTP·분류·메시지와 일치 |

## 5. Failures and diagnostics

오류의 유형, 재현 조건, 안전하게 정리한 메시지만 기록한다. 로그 원문에
민감정보가 있을 가능성이 있으면 첨부하지 않는다.

- **제품 RED**: 구현 전에는 유예·차단 상태 전이 후 기존 앱 토큰으로 접수하면 기대한 403 대신
  201을 반환했다. 기존 활성 사용자 시나리오는 통과했다. 같은 시나리오에서 구현 후 403과 오류 코드·메시지·
  상세 사유, DB 0행 및 복구 후 201과 1행을 확인했다.
- **테스트 설정 오류**: 1차 통합 실행에서 정리 SQL이 판정 테이블의 릴리스 열을 잘못 참조했다.
  트랜잭션 밖 정리가 중단돼 다음 테스트의 단일 승격 릴리스 제약도 실패했다.
  `requested_release_id`로 고친 뒤 구현 전 재실행에서는 정리 오류 없이 제품·명세 RED만 남았다.
- **PR readiness 경고**: 로컬 `main`이 다른 워크트리에서 체크아웃되어 하네스의 로컬 ref 갱신이 거절됐다.
  하네스는 0으로 종료했다. 로컬 브랜치를 변경하지 않는 별도 fetch와 조상 확인도 통과했다.
- **오류 코드 카탈로그 차단 해소**: 최초 지시서가 수동 관리 문서를 생성물로 잘못 분류해 갱신이 막혔으나, 검토 반영에서 문서 §4에 따라 수정했다.

## 6. Potential issues

### Application code

- 포트는 `filtering`이 소유하고 계정 adapter만 `AccountEligibilityGate`를 호출한다.
  계정 타입이나 JPA 구현을 `filtering`에 노출하지 않는다. 앱 인증 필터·조회·운영자 경로는 변경하지 않았다.

### Infrastructure and resource limits

- 접수당 계정 조회 1회가 추가된다. 로컬 기능 검증을 완료했으며 운영 부하나 지연은 측정하지 않았다.

### Database and migrations

- 스키마·마이그레이션 변경 없음. 거절과 복구 후 커밋된 접수 행·작성자를 별도 JDBC 연결 경로에서 확인했다.

### Concurrency and idempotency

- 기존 유일 인덱스와 #112 INT-003·004에서 중복 및 동시 접수가 1행으로 제한됨을 확인했다.
  접수 진입 이후 동시 계정 상태 변경까지 직렬화하지는 않는다.

### Transactions and event ordering

- 계정 상태 변경을 커밋한 후 호출했다. 거절 시 단위 테스트에서 하위 호출 0회,
  통합 테스트에서 답변·작업 상태 및 복원 outbox 불변을 확인했다.

### External APIs

- 새 외부 호출은 없다. 실제 S3·moderation·FCM·test-server에는 연결하지 않았다.

### Failure recovery and reconciliation

- 철회·해제 후 유효한 동일 토큰과 동일 본문으로 다시 접수할 수 있다. 복구가 접수 기간을 새로 시작하거나 연장하지 않는다.

## 7. Regression and residual risk

- 기존 #112 INT-008~011·015(운영자 심사), INT-012(기간 연장), INT-016(내 접수 한정) 및
  UNIT-018~020(운영자 결정·복원) 통과. 생성 OpenAPI의 변경은 POST 설명과 403·404 응답에 한정되며,
  접수 기한 경과 시 접수할 수 없다는 기존 문장과 복구 후 재접수 안내를 모두 확인했다.
- `docs/error-codes.md` §16에 추가한 `FLT-APP-001`·`FLT-APP-002`는 enum 및 생성 명세와 대조했다.
  나머지 FLT 오류는 `FilteringErrorCode`가 기준이다.
- `baseline.json`에서 `JAVA-CONV-0038`만 제거했다. 나머지 항목 및 해시의 바이트 변경은 없다.

## 8. Artifacts

- Test plan: [TEST-PLAN-GH-494-APPEAL-ELIGIBILITY](../../test-plans/gh-494-TEST-PLAN-GH-494-APPEAL-ELIGIBILITY.md)
- CI run: 미실행 — 로컬 검증만 수행.
- Related ADR: [ADR-0003](../../adr/0003-global-exception-handling.md)
- PR: 미생성. `TASK.md`와 승인된 테스트 계획, 스테이징 상태를 변경하지 않았다.

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 검증과 해소된 차단 이력이 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨
- [ ] 실행 결과와 PR 설명이 일치함
