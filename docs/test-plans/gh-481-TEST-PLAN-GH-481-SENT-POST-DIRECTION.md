# Test Plan: TEST-PLAN-GH-481-SENT-POST-DIRECTION

> Created at: `2026-12-31T17:18:57+09:00`
> GitHub Issue: `#481`
> Status: Approved

## 1. Objective

작성자가 보낸 질문을 다시 열어도 발송 당시 고른 방향을 확인할 수 있는지 검증한다. 실패하면 앱이
방향을 복원하지 못하거나, 선택값이 없는 질문이 목록에서 사라진다.

## 2. Scope

### Included

- 보낸 질문 목록·상세의 `segmentKey` 조회와 응답 매핑, OpenAPI 스펙

### Excluded

- 매칭 계산, 스키마와 과거 데이터 변경, Android 화면

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| GitHub Issue | 목록과 상세가 동일한 발송 시점 구간을 반환하고, 선택값이 없는 질문도 누락되지 않는다 |
| ADR / API / schema | `post_audience.post_id`는 PK이므로 LEFT JOIN해도 행이 늘지 않는다. 필드명은 발송 요청과 받은함의 `segmentKey`를 따른다 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| INNER JOIN으로 선택값 없는 질문 누락 | 높음 | 중간 | P0 | INT-002 |
| 목록과 상세의 값 불일치 | 높음 | 낮음 | P0 | INT-001 |
| 좌표 등 비공개 값 노출 | 높음 | 낮음 | P0 | UNIT-001 |
| 스펙과 실제 응답 불일치 | 중간 | 중간 | P1 | OpenAPI 재생성 diff |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-UNIT-001 | `segmentKey`가 NW인 카드 | 목록·상세 API 호출 | 두 응답 모두 `segmentKey`는 NW이고 원점 좌표 필드는 없다 | P0 | Test Executor |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-UNIT-002 | `segmentKey`가 null인 카드 | 목록·상세 API 호출 | 200이고 방향 값이 없으며 카드의 나머지 값은 유지된다 | P0 | Test Executor |

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-INT-001 | 조회 Service, PostgreSQL | 8방향(N~NW) 질문과 `post_audience` | 목록·상세 조회 | 각 질문의 목록·상세 값이 저장된 구간과 같다 | `resetFixtures` |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-INT-002 | 조회 Service, PostgreSQL | `post_audience`가 있는 질문과 없는 질문을 섞음 | limit보다 많은 건을 커서로 끝까지 조회 | 누락·중복 없이 제출 시각 역순이고 없는 질문은 null | `resetFixtures` |

작성자 조회 권한은 `SentPostQueryIntegrationTest`의 기존 시나리오로 회귀 확인한다.

## 7. Cross-cutting scenarios

### Database and transactions

- 읽기 전용 조회에 PK 조인 하나를 더한다. 스키마와 트랜잭션 경계는 바꾸지 않는다.

### Concurrency and idempotency

- 해당 없음. 쓰기 경로를 바꾸지 않는다.

### External APIs

- 해당 없음.

### Failure recovery and reconciliation

- 코드 롤백만으로 되돌릴 수 있다. 앱은 필드가 없는 응답도 허용한다.

## 8. Test data and isolation

- Fixtures: 기존 `SentPostQueryIntegrationTest`의 질문 fixture에 `post_audience`를 추가
- Database isolation: Testcontainers PostGIS
- Clock/randomness: 고정 시각
- External API doubles: 기존 설정
- Cleanup: `resetFixtures`

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | Test Executor | `SentPostApiMockMvcTest.java`, `FeedInteractionApplicationServiceTest.java`(생성자 인자만) | UNIT-001, UNIT-002 | `./gradlew test` |
| 2 | Test Executor | `SentPostQueryIntegrationTest.java` | INT-001, INT-002 | `./gradlew integrationTest` |

## 10. Completion criteria

- [x] 모든 P0 시나리오 구현
- [x] 모든 테스트 메서드에 `@DisplayName`
- [x] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [x] 단위 테스트 통과
- [x] 통합 테스트 통과
- [x] 잠재 문제 분석
- [x] 테스트 보고서 생성

## 11. Human approval

- Reviewer: @Byuntil
- Decision: 승인 (필드명 `segmentKey`)
- Approved at: `2026-12-31T17:19:33+09:00`
