# Test Report: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY

> Created at: `2027-01-02T05:53:10Z`
> Updated at: `2027-01-02T08:14:36Z`
> GitHub Issue: `#480`
> Branch: `fix/gh-480-account-write-eligibility`
> Commit: `3293e19c` (작업 시작 기준), `346668c5` (#479 병합 뒤), `877ee93f` (#497 병합 뒤, 최종 main 반영 기준)

## 1. Executive summary

- Result: `PASS`
- Tested scope: 닉네임·프로필 이미지·미디어·푸시 등록·차단·신고의 11개 쓰기, 푸시 해지,
  토큰 재발급·탈퇴 철회, 닉네임·미디어 저장 직전 재확인, OpenAPI 계약.
- Unverified scope: 실제 애플리케이션 외부 서비스는 검증 범위 밖이다.
- Release recommendation: 로컬 필수 검증과 독립 검토는 완료했다. 커밋·PR과 병합 승인은 별도다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | Eclipse Adoptium 21.0.13.1 |
| Spring Boot | 3.5.16 |
| Database | 로컬 Testcontainers PostgreSQL 16/PostGIS 3.5. DB 통합 task는 순차 실행, 전체 실행은 Gradle 워커 1개. |
| External doubles | MockMvc, 테스트용 moderation·토큰 보호 대역, 저장소 대역 또는 로컬 LocalStack |
| Test runner | JUnit 5 |
| PR 준비 검증 Python | 3.15.3, 로컬 캐시에서 CI와 같은 PyYAML 6.0.3 설치 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test` | PASS | 2,225 | 48초 | `gh-480-full-unit.log`, JUnit XML |
| `./gradlew integrationTest --max-workers=1` | PASS | 1,234 | 4분 27초 | `gh-480-full-integration.log`, JUnit XML |
| `./gradlew integrationTest --tests "*OpenApiSpecificationIntegrationTest"` | PASS | 31 | 11초 | `gh-480-green-openapi.log`; 위 통합 집계에 포함 |
| `./harness check` | PASS | — | — | `gh-480-harness-check-final.log` |
| `./harness pr-ready --project-tests` | PASS | — | Gradle 8분 33초 | `gh-480-pr-ready-final.log`; 원격 기준 확인, Gradle `check`, 하네스 및 diff 검사 통과 |
| PR 준비 검사의 `deploymentTest` | PASS | 61 | — | PyYAML 보완 후 JUnit XML에서 실패·오류·건너뜀 0 |
| PR 준비 검사의 Java 관례 검사 | PASS | 26 | — | 소스 테스트 3건, 아키텍처 테스트 23건, Checkstyle·Spotless·baseline 검증 통과 |
| `npm run hooks:validate` | PASS | — | — | `gh-480-hooks.log` |
| `git diff --check` | PASS | — | — | 추적 변경에 공백 오류 없음 |

### main 반영 후 재검증

#479(앱 버전 게이트)가 병합된 `346668c5` 위로 옮긴 뒤 전체를 다시 실행했다. 위 표는 옮기기 전 결과다.
아래 "최종"이 없는 행은 #497 병합 전, "최종"이 붙은 행은 #497이 병합된 `877ee93f` 위에서 저장소 기본 설정으로 실행한 결과다.

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test javaConventionCheck deploymentTest --continue` | PASS | 단위 2,277, 관례 26, 배포 61 | 7분 7초 | JUnit XML |
| `./gradlew integrationTest --continue` (기본 설정) | FAIL | 1,235건 중 2건 오류 | 6분 53초 | 테스트 클래스 2개가 힙 부족으로 시작하지 못함. §5 참고 |
| `./gradlew integrationTest` (컨텍스트 캐시 상한 16) | PASS | 1,252 | 3분 28초 | JUnit XML의 `maxSize = 16`, 실패·오류·건너뜀 0 |
| push 훅의 `pr-ready --project-tests` (기본 설정) | FAIL | 통합 도중 중단 | 6분 4초 | 테스트 클래스 7개가 힙 부족으로 시작하지 못하고 실행기가 종료됨 |
| 최종 `./gradlew test javaConventionCheck deploymentTest --continue` | PASS | 단위 2,277, 관례 26, 배포 61 | 4분 53초 | JUnit XML, 실패·오류·건너뜀 0 |
| 최종 `./gradlew integrationTest --continue` | PASS | 1,252 | 3분 55초 | JUnit XML, 실패·오류·건너뜀 0. Full GC 9회, Full GC 뒤 힙 최대 305MB |
| 최종 `./harness check`, `npm run hooks:validate`, `git diff --check` | PASS | — | — | 종료 코드 0 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `NicknameRegistrationServiceTest`, `NicknameInvalidInputRejectionTest`, `DeviceRegistrationServiceTest` | 한도 차감 전에 403·404; 정상 복귀 첫 시도와 기존 가입·429 유지 |
| UNIT-002 | PASS | `ProfileServiceTest` | 부적격 변경·삭제의 조회·저장·URL 발급 0회, 읽기 유지 |
| UNIT-003 | PASS | `MediaUploadServiceTest` | 발급·진행 중 confirm·완료 재확인에서 미디어 저장소 접근 0회 |
| UNIT-004 | PASS | `PushDeviceServiceTest` | 보호·지문·저장 0회, 부적격 중 본인 기기 해지 유지 |
| UNIT-005 | PASS | `SafetyServiceTest` | 차단 주체 확인 후에만 차단·해제·수신 슬롯 처리 |
| UNIT-006 | PASS | `SafetyReportServiceTest` | 신고자 잠금·대상 조회·중복 조회·저장·동시 차단 전에 거절 |
| INT-001~002 | PASS | `AccountWriteEligibilityIntegrationTest` (18건) | 기존 유효 토큰, 유예·차단, 동일 요청 복구, 커밋 후 DB 대조 |
| INT-003 | PASS | `PushDeviceRegistrationIntegrationTest` (14건) | 복구 전후 같은 인증으로 해지를 반복해 204 및 소유·타인 기기·전달 불변 확인 |
| INT-004 | PASS | `ReportIntakeApiIntegrationTest` (34건) | 차단·해제·3종 신고·중복·동시 차단, 슬롯 변경 뒤 예외가 나도 전체 원복 |
| INT-005 | PASS | `AccountWithdrawalIntegrationTest` (7건) | 유예 재발급·철회, 차단 재발급 403·해제 후 복구 |
| INT-006 | PASS | `AccountWriteRaceIntegrationTest` (6건) | 외부 호출 대기 중 상태 커밋 뒤 닉네임 업데이트와 READY/REJECTED 전이를 거절 |
| INT-007 | PASS | `OpenApiSpecificationIntegrationTest` (main 반영 후 32건) | 11개 쓰기의 403·404만 변경. 성공 응답·인증·해지 명세 및 스키마 보존 |

## 5. Failures and diagnostics

### 구현 전 실패

| 실행 | 결과 | 확인 내용 |
| --- | --- | --- |
| 계정·프로필·미디어 단위 | 12건 중 11건 실패 | 부적격 유저가 거절되지 않고, 없는 계정의 닉네임 요청은 반복하면 한도를 소모 |
| 푸시·안전 단위 | 33건 중 24건 실패 | 부적격 등록·차단·해제·신고의 새 오류 및 무호출 조건 불충족 |
| 계정·경합·푸시 통합 | 64건 중 21건 실패 | 상태 행렬 12건, 저장 직전 경합 6건, 푸시 등록 제한 3건에서 계정 제한 미적용 |
| 안전 통합 | 34건 중 14건 실패 | 12건은 상태 오류 불일치. 해제 2건은 잘못된 fixture 시각에서 먼저 실패해 이 실행의 직접 RED 증거에서 제외 |
| OpenAPI | 13건 중 11건 실패 | 기존 생성 명세에서 대상 11개 쓰기 응답의 403 누락 |

### 구현 후 진단

- 하네스의 JUnit 정책 검사는 최초에 OpenAPI 매개변수 테이블과 떨어진 `@DisplayName`을
  인식하지 못했다. 단언이나 검사기를 바꾸지 않고 애노테이션을 `@ParameterizedTest` 옆으로 옮겨 통과했다.
- 첫 PR 준비 검사에서 `deploymentTest` 61건 중 55건이 `ModuleNotFoundError: No module named 'yaml'`로
  실패했다. CI에서 고정한 버전을 로컬 캐시로 별도 가상환경에 설치한 뒤 해당 테스트 61건이 모두 통과했다.
  저장소 의존성이나 테스트는 우회하지 않았다.
- 독립 검토는 프로덕션 범위·게이트 순서·오류 계약에 차단 사항을 찾지 않았다.
  지적된 복구 후 푸시 해지 재호출 단언은 보강했고, 최종 PR 준비 검사가 통합 1,234건을 다시 실행해 모두 통과했다.

- main 반영 뒤 기본 설정의 전체 통합 실행에서 `LocationCollectionGateDisabledIntegrationTest`와
  `LocationConsentApiIntegrationTest`가 `OutOfMemoryError: Java heap space`로 컨텍스트를 만들지 못했다.
  테스트 JVM 힙 상한 512MB에서 Spring 컨텍스트 캐시가 상한 32개까지 찬 상태였다. 두 클래스는 이 작업이
  바꾸지 않았다. push 훅에서도 같은 오류가 재현됐다. 같은 커밋에서 `JAVA_TOOL_OPTIONS=-Dspring.test.context.cache.maxSize=16`만 주고 다시 실행해
  모두 통과했다. 이 작업의 새 통합 테스트 클래스 2개도
  컨텍스트를 하나씩 더 만든다. #497이 상한을 16으로 낮춘 뒤 기본 설정에서도 모두 통과했다.
- 앱 API가 버전 헤더를 요구하게 돼 이 작업의 통합 테스트에 `AppRequestHeaders`를 붙였다. 단언은 바꾸지 않았다.

## 6. Potential issues

| 영역 | 남은 확인 |
| --- | --- |
| Application code | 적용 경로의 쓰기 진입에 계정 조회가 추가된다. 미디어와 안전 기능은 대상 조회 전에 요청자를 판단한다. |
| Infrastructure and resource limits | 실제 외부 서비스의 지연·용량은 측정하지 않았으며 인프라 변경은 없다. |
| Database and migrations | 스키마 변경 없음. 상태 커밋 뒤 거절 시 이전에 저장된 행·연관 상태가 그대로임을 확인했다. |
| Concurrency and idempotency | 닉네임·미디어는 재검사 전에 커밋된 상태 변화를 감지한다. 재검사와 커밋 사이를 직렬화하지는 않는다. |
| Transactions and event ordering | 신고와 동시 차단·슬롯 해제는 한 트랜잭션이다. 슬롯 해제 이후 예외를 주입해 원복을 확인했다. |
| External APIs | 진입 거절은 대역 호출 0회다. 이미 시작한 moderation·저장소 작업이나 차감한 시도는 되돌리지 않는다. |
| Failure recovery and reconciliation | 상태가 복구되면 같은 요청을 다시 처리할 수 있다. 미디어 처리본 쓰기 뒤 거절됐으면 DB에 연결되지 않은 객체가 남을 수 있다. |

## 7. Regression and residual risk

푸시 등록이 계정 조회를 이미 통과한 뒤에 탈퇴가 커밋되는 기존 경합은 남는다.
해당 경합의 교착·중복 방지와 정상 미디어 동시 confirm의 조건부 갱신은 기존 회귀로 확인했다.
실제 S3·moderation API·FCM·test-server에는 접속하지 않았다. 토큰 재발급 정책, 읽기 범위,
이의제기 접수(#494), 인증 필터와 DB 마이그레이션은 변경하지 않았다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-480-TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY.md`
- CI run: PR #496의 검사
- Related ADR: `ADR-0002`, `ADR-0003`, `ADR-0006`
- Local evidence: `.harness-local/orchestration/gh-480-*.log`, `build/test-results/`
- API artifact: `docs/api/openapi.json` (Spring 생성 테스트 결과)
- Changed files: `account` 자격 게이트·닉네임·프로필 및 `AccountStatusService.java` 클래스 주석,
  `answer` 미디어 발급·상태 전이,
  `notification` 푸시 등록, `safety` 차단·신고 서비스, 네 모듈 오류 enum과 `*ApiSpec` 5개,
  `docs/error-codes.md`, `docs/product/AUTH_DESIGN.md`, `config/java-conventions/baseline.json`,
  승인 계획이 지정한 단위·통합 테스트 및 이 보고서.
- PR: #496

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [x] 잠재 문제에 후속 GitHub Issue가 연결됨 (#494, #497)
- [x] 실행 결과와 PR 설명이 일치함
