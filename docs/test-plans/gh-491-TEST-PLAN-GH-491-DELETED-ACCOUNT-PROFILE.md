# Test Plan: TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE

> Created at: `2027-01-02T23:15:12+09:00`
> GitHub Issue: `#491`
> Status: Approved

## 1. 목적

탈퇴가 완료되면 기존 세션으로도 삭제를 판별할 수 있어야 한다. 삭제된 프로필을 노출하거나 토큰 만료·차단을 삭제로 오인하지 않도록 한다.

## 2. 범위

- 포함: `GET /api/v1/me/profile`(이하 GET), 계정 오류 코드 1개, 문서와 JUnit 5 회귀 검증.
- 제외: 다른 조회, JWT 즉시 폐기·차단 캐시, 탈퇴·재발급·쓰기 로직 및 DB 변경. Android 안내와 초기 화면 복귀는 Android #101에서 별도 검증한다.

## 3. 근거와 승인된 결정

| 근거 | 요구사항 또는 제안 |
| --- | --- |
| #491, `AUTH_DESIGN.md` §4.6~4.7 | 실제 정리 전후 같은 토큰으로 비교한다. 삭제 예정 시각은 철회 기한이며 삭제 완료의 증거는 아니다. |
| TASK 결정 1 · 승인됨 | `DELETED`는 401 `ACC-APP-006`. 앱은 401 후 재발급도 401일 때만 계정 정보를 지운다. |
| TASK 결정 2 · 승인됨 | GET만 변경한다. 필터에서 계정을 조회하지 않고 다른 조회의 기존 토큰 수명(최대 30분)을 유지한다. |
| TASK 결정 3 · 승인됨 | `BLOCKED`는 GET 200, 재발급 403이다. |
| TASK 결정 5 · 승인됨 | 만료·위조 토큰 401의 본문 유무는 이번에 바꾸지 않는다. 삭제는 `ACC-APP-006`으로만 구분한다. |
| TASK 결정 4 · 승인됨 | 기한이 지나도 정리 전에는 GET 200, 철회 409 `ACC-DOM-004`다. |

## 4. 위험

| 위험 | 영향 | 가능성 | 우선순위 | 필요한 증거 |
| --- | --- | --- | --- | --- |
| 토큰 만료로도 401 검증 통과 | 삭제 판정 누락 | 높음 | P0 | 유효 시각과 `$.errorDetail.code` 대조 |
| 삭제 후에도 이미지 참조 잔존 | 주소 노출·저장소 장애로 503 | 높음 | P0 | 조회·발급 0회와 오류 본문 |
| 쓰기 자격 조건을 읽기에 재사용 | 유예·차단을 삭제로 오인 | 중간 | P0 | 상태별 GET과 쓰기 비교 |

## 5. 단위 시나리오

| 시나리오 ID | 준비 | 실행 | 기대 결과 | 우선순위 | 담당 |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-UNIT-001 | 기본 이미지 또는 본인 READY 이미지가 있는 탈퇴 완료 계정 | `getProfile` | 401 `ACC-APP-006` 예외. `ownerLookups` 0, `requestedKeys` 비어 있음 | P0 | 구현 |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-UNIT-002 | 행 없음 / 삭제 계정 | 각각 조회 / 이미지 변경·삭제 | 행 없음은 404 `ACC-APP-001`, 삭제 계정 쓰기는 모두 403 `ACC-APP-005`. 이미지 조회·갱신·주소 발급 없음 | P0 | 구현 |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-UNIT-003 | `AccountErrorCode.values()` | 전체 코드 비교 | 중복 없음, `ACC-APP-006`은 APP·401로 한 번만 등장 | P1 | 구현 |

## 6. 통합 시나리오

| 시나리오 ID | 구성 | 준비 | 실행 | 기대 결과 | 정리 |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-INT-001 | P0 · MockMvc·PostGIS·실제 워커 | 기기 등록 후 탈퇴 요청 | 같은 실제 토큰으로 GET → `AccountWithdrawalSweepWorker.processBatch(new BatchCommand(10, at))` → GET | 200과 닉네임·이미지 주소 → 완료 1·실패 0 및 DB `DELETED` → 401 `$.errorDetail.code=ACC-APP-006`. `data`와 모든 프로필 필드, 이전 닉네임·이미지 주소가 본문 어디에도 없음 | §8 |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-INT-002 | P0 · 상태 서비스 | 별도 등록 계정, 전이 전 토큰 | ACTIVE, 탈퇴 요청 직후, 차단 직후 GET | `ACTIVE`·`WITHDRAWAL_PENDING`·`BLOCKED` 모두 200, 본인 닉네임과 이미지 주소 유지 | §8 |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-INT-003 | P0 · #337 INT-012 확장 | 정리 전 예정 시각과 1초 후 | 각 시점 GET 후 철회 | GET 200, 철회 409 `ACC-DOM-004`, 상태·버전 불변. 기존 후속 정리 검증 유지 | §8 |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-INT-004 | P0 · 실제 보안 체인 | 허용 오차보다 오래전에 만료된 서명 토큰 / 서명이 잘못된 토큰 | 각각 GET | 둘 다 401이고 `ACC-APP-006`과 프로필이 없음. 현재 본문 유무는 단언하지 않고 보고서에 기록 | §8 |
| TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE-INT-005 | P1 · springdoc | 명세 재생성 | GET 응답과 인증 확인 | 401 설명에서 유효하지 않은 토큰과 삭제 완료 `ACC-APP-006`을 원인별로 구분. 앱 인증·200·404·503 유지 | 생성물 차이 검토 |

## 7. 경계와 기존 회귀 근거(중복 작성 금지)

- DB·트랜잭션: V33의 유예 상태와 요청 시각을 확인한다. 테스트 전체를 한 트랜잭션으로 감싸지 않고 계정별 정리 커밋 후 별도 조회한다. 직접 상태 UPDATE로 대체하지 않는다.
- 동시성·멱등성: 철회와 정리 경합은 `AccountWithdrawalConcurrencyIntegrationTest`, 재실행은 `AccountWithdrawalSweepIntegrationTest` #337 INT-011로 확인한다. 실패한 정리를 삭제 완료로 간주하지 않는다.
- 인증·복구: `AccountWithdrawalIntegrationTest` #337 INT-005·007·016(유예 중 재발급 200, 기한 내 철회로 ACTIVE 복귀, 차단 중 재발급 403), `AccountWithdrawalSweepIntegrationTest` INT-010(정리 후 자격증명 폐기·재발급 401 `AUT-APP-006`) 재사용.
- 외부 저장소: `ProfileServiceTest.translatesStorageFailure`의 정상 계정 장애 처리와 `AccountWriteEligibilityIntegrationTest.replaceImage/removeImage`의 유예·차단 403 및 복귀 후 성공을 유지한다.

## 8. 데이터와 격리

- 기존 `register`와 앱 헤더를 사용한다. 인증·계정·워커는 실제 경로를 쓰고 외부 이미지 주소 발급만 테스트 대역으로 격리한다. 매번 기존 fixture로 DB·시계·호출 기록·실패 주입을 초기화한다.
- INT-001은 `MutableClock.reset()` 후 요청 시각에 유예 30일을 더해 **배치의 `at`만** 지정한다. 재발급 없이 두 GET 모두 실제 JWT 검증 시각이 `exp` 전인지 확인한다. INT-003만 기존처럼 앱 시계를 전진시킨다. 기본 JWT 검증기는 이 시계를 주입받지 않는다.
- 토큰·계정 식별자·주소·비밀값은 기록하지 않는다.

## 9. 실행 계약

사람 승인 후 `omo-491-impl`이 아래 순서로 소유한다. Java 경로는 각 소스셋의 `java/com/dnd/qello/` 기준이다.

| 순서 | 소스셋 | 수정 파일 | 시나리오 | 확인 |
| --- | --- | --- | --- | --- |
| 1 | `src/test` | `account/service/ProfileServiceTest.java`, `account/error/AccountErrorCodeTest.java`(신규) | UNIT-001~003 | 기존 유일성 검사는 direction 전용이므로 계정 enum 별도 검증 |
| 2 | `src/integrationTest` | `AccountWithdrawalSweepIntegrationTest.java`(001~003), `DeviceAuthIntegrationTest.java`(004), `OpenApiSpecificationIntegrationTest.java`(005) | INT-001~005 | 수정 전 실패 근거 확보 |
| 3 | `src/main` | `account/service/ProfileService.java`, `account/error/AccountErrorCode.java`, `account/web/ProfileApiSpec.java` | 전체 | 이미지 해석 전 삭제 판정 |
| 4 | 문서 | `docs/error-codes.md`, `docs/product/AUTH_DESIGN.md` §4.7, `docs/api/openapi.json`(생성 전용) | INT-005 | `./gradlew integrationTest --tests "*OpenApiSpecificationIntegrationTest"` |
| 5 | 보고 | `docs/reports/tests/gh-491-TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE.md` | 전체 | §10 결과 기록 |

`config/java-conventions/baseline.json`에 위 대상 항목이 없어 수정하지 않는다. 새 예외나 해시 갱신 없이 검증한다. §7의 나머지 테스트는 실행만 한다.

## 10. 완료 기준

- [ ] 8개 시나리오와 §7 회귀 통과. 상태·본문·부작용·명세 중 하나라도 다르면 실패다.
- [ ] 모든 테스트 메서드에 `@DisplayName`, 클래스 헤더에 ISO 8601 생성 시각과 원본 시나리오 ID 명시. 기존 출처 보존.
- [ ] `./gradlew javaConventionCheck test`, `./gradlew integrationTest`, `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` 통과.
- [ ] 실행·보고 지침에 따라 잔여 위험과 미실행 검사를 보고한다. Docker 등 필수 환경이나 승인이 없으면 BLOCKED.

## 11. 사람 승인

- 검토자·승인 시각: 사용자, 2027-01-02T23:23:58+09:00. TASK 결정 1~5, 계획과 구현 승인.
- 확인 사항: 만료·위조 토큰은 Bearer 필터의 기본 처리기가 응답하므로 401 본문이 비어 있을 수 있다. 모든 앱 API에 걸친 기존 동작이라 `SecurityConfiguration`은 바꾸지 않는다. INT-004에서 빈 본문이 확인되면 별도 이슈로 제안한다.
