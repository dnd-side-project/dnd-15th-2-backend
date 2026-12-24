# Test Plan: TEST-PLAN-GH-449-AGE-CONFIRMATION

> Created at: `2026-12-24T19:49:10+09:00`
> GitHub Issue: `#449`
> Status: Approved

## 1. Objective

만 14세 이상 확인 없이는 계정이 생기지 않고, 확인한 시각이 계정에 남는지 검증한다. 실패하면 확인 기록 없이 만 14세 미만의 개인정보를 수집할 수 있다.

## 2. Scope

### Included

- 가입 요청 검증과 거부 순서, 확인 시각 저장과 보존, V43 migration, OpenAPI 계약

### Excluded

- 실제 나이 확인, 안드로이드 화면(#56), 약관 버전 판정(#448)

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| GitHub Issue #449 | 필수 필드, 전용 400 코드, 확인 시각 저장, 기존 계정 null |
| `TASK.md` | `AUT-VAL-009`, 약관·닉네임 검사 전 확인, 요청 수신 시각 저장 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 값이 없는 요청이 통과 | 확인 없는 가입 | 중 | P0 | 누락·null·false별 거부와 무저장 |
| 거부 전에 닉네임 외부 검사를 호출 | 불필요한 외부 전송 | 중 | P1 | 호출 없음 |
| 이후 계정 수정이 확인 시각을 지움 | 기록 손실 | 낮음 | P0 | 프로필·상태 변경 후 값 유지 |
| 기존 행이나 이전 이미지의 INSERT가 실패 | 배포·롤백 중 가입 중단 | 낮음 | P0 | 컬럼 없이 INSERT 성공 |
| 이전 앱이 새 필드를 보내지 않음 | 가입 전면 거부 | 높음 | P0 | 병합 순서로 통제. 테스트 대상 아님 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-UNIT-001 | 확인 값이 null 또는 false | 가입 | `AUT-VAL-009`, 필드 `ageOver14Confirmed`. 약관·닉네임 검사와 저장을 호출하지 않는다 | P0 | impl |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-UNIT-002 | 확인 값 true, 처리 중 시계가 움직임 | 가입 | 저장하는 계정의 확인 시각이 요청 시작 시각이다 | P0 | impl |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-UNIT-003 | 확인 시각이 있는 계정 | 프로필·닉네임·이미지·차단·탈퇴 상태 변경과 매핑 | 확인 시각이 그대로다 | P0 | impl |

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-001 | HTTP·가입·DB | 고정 Clock | `true`로 가입한 뒤 닉네임 변경 | 201. 확인 시각이 가입 시각이고 변경 후에도 같다 | 관련 행 삭제 |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-002 | HTTP·가입·DB | 유효한 나머지 요청 | 누락·`null`·`false`로 가입 | 모두 400 `AUT-VAL-009`. 계정·자격증명·약관 이력·위치 동의 이력에 행이 없다 | 관련 행 삭제 |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-003 | Flyway·DB | V42까지 적용하고 계정 추가 | V43 적용 후 새 컬럼 없이 계정을 하나 더 INSERT | 두 행 모두 성공하고 값은 null이다 | 임시 DB 삭제 |
| TEST-PLAN-GH-449-AGE-CONFIRMATION-INT-004 | OpenAPI | 애플리케이션 기동 | 명세 조회 | `ageOver14Confirmed`가 필수 boolean이고 400 설명에 `AUT-VAL-009`가 있다 | 없음 |

## 7. Cross-cutting scenarios

### Database and transactions

- 확인 시각은 계정 INSERT에 포함한다. 가입이 뒤에서 실패하면 기존 롤백 테스트대로 계정과 함께 사라진다.

### Concurrency and idempotency

- 같은 기기의 중복 가입 규칙은 바꾸지 않는다. 기존 회귀 테스트를 실행한다.

### External APIs

- 거부한 요청은 닉네임 검사 서비스를 호출하지 않는다(UNIT-001).

### Failure recovery and reconciliation

- 이전 이미지로 되돌려도 nullable 컬럼이라 가입이 된다(INT-003). 컬럼은 되돌리지 않는다.

## 8. Test data and isolation

- Fixtures: 기존 가입 테스트의 요청 본문에 `ageOver14Confirmed: true`를 추가한다. 기존 단언은 바꾸지 않는다.
- Database isolation: Testcontainers PostGIS
- Clock/randomness: 고정 또는 조정 가능한 Clock
- External API doubles: 닉네임 검사 mock
- Cleanup: 테스트가 만든 행만 삭제

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | impl | `account/**`, V43, migration 단언, 데이터 모델 문서와 해당 테스트 | UNIT-003, INT-003 | 대상 단위·통합 테스트 |
| 2 | impl | `auth/**`, 가입 테스트, `docs/error-codes.md`, OpenAPI 산출물 | UNIT-001~002, INT-001~002, INT-004 | 대상 테스트 후 전체 검증 |

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성

## 11. Human approval

- Reviewer: Byuntil
- Decision: 승인
- Approved at: 2026-12-24T20:46:22+09:00
