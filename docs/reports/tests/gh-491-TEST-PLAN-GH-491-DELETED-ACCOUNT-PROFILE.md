# Test Report: TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE

> Created at: `2027-01-02T23:43:07+09:00`
> GitHub Issue: `#491`
> Branch: `fix/gh-491-deleted-account-profile`
> Commit: `edabe53b` + 미커밋 변경

## 1. 요약

- 결과: `PASS`. 계획의 8개 시나리오와 기존 탈퇴·인증·쓰기 회귀가 통과했다.
- 실제 정리 워커 실행 전후에 같은 유효한 토큰으로 조회했다. 정리 전에는 닉네임과 이미지 주소가 포함된 200, 정리 후에는 프로필 데이터 없이 401 `ACC-APP-006`이었다.
- 백엔드 로컬 검증은 완료했다. Android #101의 안내·초기 화면 복귀와 운영 환경은 별도 검증 대상이다.

## 2. 환경

| 항목 | 버전 또는 환경 |
| --- | --- |
| Java | Temurin 21.0.13.1 |
| Spring Boot | 3.5.16 |
| DB | Docker Testcontainers, PostgreSQL 16 / PostGIS 3.5 |
| 테스트 실행기 | Gradle, JUnit 5, MockMvc |

## 3. 실행 결과

| 명령 또는 스위트 | 결과 | 근거 |
| --- | --- | --- |
| 수정 전 `./gradlew --continue test … integrationTest …` | 예상 실패, exit 1 | 대상 단위 21건 중 3건 실패, 대상 통합 53건 중 2건 실패. 원인은 §4에 기록했다. |
| 수정 후 대상 `./gradlew test … integrationTest …` | PASS | 대상 단위 21건, 통합 88건 통과. OpenAPI 클래스 전체 36건을 포함해 명세도 재생성했다. |
| `DeviceAuthIntegrationTest.rejectsInvalidProfileTokensWithoutDeletedAccountError` 재실행 | PASS | 관찰용 출력을 제거한 최종 단언으로 1건 통과. |
| `./gradlew javaConventionCheck test` 및 `checkstyleStagedJava -PqelloConventionManifest=<manifest>` | PASS | 전체 단위 2,306건. 수정 Java 8개에 커밋 훅과 같은 Checkstyle을 적용했고, 인덱스는 변경하지 않았다. |
| `./harness check`, `npm run hooks:validate`, `git diff --check` | PASS | Gradle 검증과 병행해 각각 exit 0을 확인했다. |
| `./harness pr-ready --project-tests` | PASS | exit 0. Gradle `check` 7분 42초. 전체 통합 1,329건과 배포 스크립트 61건이 통과했고, 단위 2,306건 결과를 재사용했다. |

전체 `integrationTest`는 마지막 `pr-ready --project-tests`에서만 한 번 실행했다. 전체 통합 테스트를 다시 실행하는 `harness test-run`과 별도의 필터 없는 `./gradlew integrationTest`는 실행하지 않았다.

## 4. 시나리오별 결과

| 시나리오 | 수정 전 | 최종 | 테스트와 근거 |
| --- | --- | --- | --- |
| UNIT-001 | FAIL (2건) | PASS | `ProfileServiceTest.rejectsDeletedProfileBeforeResolvingImage`: 두 경우 모두 예외 없이 이미지 주소를 발급했고, 본인 이미지가 있으면 소유권 조회도 했다. 수정 후 401 `ACC-APP-006`과 이미지 조회·발급 0회를 확인했다. |
| UNIT-002 | PASS | PASS | `ProfileServiceTest.rejectsMissingProfile` / `rejectsDeletedProfileImageWrites`: 계정 없음 404 `ACC-APP-001`, 삭제 계정 쓰기 403 `ACC-APP-005`, 이미지 부작용 없음. |
| UNIT-003 | FAIL | PASS | `AccountErrorCodeTest.documentsUniqueDeletedAccountError`: 수정 전 `ACC-APP-006` 일치 항목 0개. 수정 후 중복이 없고 해당 코드는 `APP`·401로 1개다. |
| INT-001 | FAIL | PASS | `AccountWithdrawalSweepIntegrationTest.hidesProfileAfterSweepWithSameValidToken`: 수정 전 작업 완료 1건·실패 0건과 DB `DELETED` 확인 후에도 401 대신 200. 수정 후 같은 유효 토큰에 401 `ACC-APP-006`이며 데이터·프로필 필드·이전 닉네임과 이미지 주소가 없다. |
| INT-002 | PASS | PASS | `AccountWithdrawalSweepIntegrationTest.keepsProfileAvailableForNonDeletedAccounts`: 활성·유예·차단에서 전이 전 토큰으로 200, 기존 닉네임·이미지 주소 유지. |
| INT-003 | PASS | PASS | `AccountWithdrawalSweepIntegrationTest.rejectsCancelAfterDeadlineBeforeSweepAndSweepCompletes`: 예정 시각과 1초 뒤에 GET 200, 철회 409 `ACC-DOM-004`, 상태·버전 불변, 후속 정리 완료. |
| INT-004 | PASS | PASS | `DeviceAuthIntegrationTest.rejectsInvalidProfileTokensWithoutDeletedAccountError`: 만료 및 서명 불일치 토큰 모두 수정 전후 401, 응답 본문 각각 0바이트. `ACC-APP-006`과 프로필 노출 없음만 단언했으며, 본문 길이는 관찰 결과로만 기록했다. |
| INT-005 | FAIL | PASS | `OpenApiSpecificationIntegrationTest.documentsDeletedAccountProfileResponse`: 수정 전 401 명세에 삭제 완료 사유가 없었다. 재생성 후 토큰 무효와 삭제 완료를 구분하고 앱 인증·200·404·503을 유지한다. 산출물의 유일한 변경은 프로필 GET의 401 설명이다. |

## 5. 실패 및 진단

- 수정 전 위 5건은 테스트 환경이 아니라 기존 구현·명세에서 예상한 실패였다. 나머지 단위 18건과 대상 통합 51건은 수정 전에도 통과했다.
- 중간 `spotlessJavaCheck`에서 기존 단언을 분리한 헬퍼의 선언 줄바꿈 한 곳이 검출됐다. 줄바꿈만 수정한 뒤 컨벤션과 staged Checkstyle을 재실행해 통과했다. 검사 예외와 baseline은 변경하지 않았다.
- 최종 하네스가 로컬 `main`을 fast-forward하지 못했으나 `origin/main`이 현재 브랜치의 조상임을 확인했고, 하네스는 성공했다.

## 6. 잠재 문제

- 애플리케이션: 삭제 판정은 프로필 조회에만 적용된다. 다른 읽기의 기존 토큰 수명, 인증 필터, 차단·재발급 동작은 변경하지 않았다.
- 인프라·외부 API: 실제 PostGIS를 사용했고 이미지 주소 발급만 테스트 대역으로 분리했다. 운영 저장소·배포 환경은 검증하지 않았다.
- DB·동시성·트랜잭션: 스키마 변경이 없다. 정리 커밋 뒤 별도 조회에서 `DELETED`를 확인했고, 철회·정리 경합, 배치 재실행, 실패 롤백 기존 회귀도 통과했다.
- 장애 복구: 실패한 정리를 삭제 완료로 판정하지 않는다. 롤백 시 데이터 보정 없이 기존 프로필 응답으로 돌아간다.

## 7. 회귀 및 잔여 위험

- 계획 §7의 유예 중 재발급·철회 복귀, 차단 중 재발급 403, 삭제 뒤 재발급 401, 정상 계정 저장소 장애 처리와 프로필 이미지 쓰기 회귀가 통과했다.
- 만료·서명 불일치 토큰의 빈 401 본문은 기존 인증 경로의 동작이다. 본문 표준화가 필요하면 앱 API 공통 계약을 별도 이슈로 다룬다.
- Android #101 검증과 운영 배포는 수행하지 않았다. 독립 검토 및 커밋·PR 승인은 구현 실행 결과와 별개다.

## 8. 산출물

- [승인 테스트 계획](../../test-plans/gh-491-TEST-PLAN-GH-491-DELETED-ACCOUNT-PROFILE.md)
- [생성된 OpenAPI](../../api/openapi.json)
- [오류 응답 ADR](../../adr/0003-global-exception-handling.md)
- CI / PR: 미실행 / 미생성

## 9. 검토 체크리스트

- [x] 비밀값, 요청·응답 원문 및 로컬 경로 미기록
- [x] 미실행 범위와 남은 위험 기록
- [ ] 오케스트레이터 독립 검토 및 향후 PR 설명과 대조
