# Test Plan: TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE

> Created at: `2026-12-24T18:03:25+09:00`
> GitHub Issue: `#448`
> Status: Approved

## 1. Objective

약관이 시행 시각에 정확히 바뀌고, 일반 개정이 기존 사용자의 위치 기능을 막지 않는지 검증한다. 실패하면 가입이 막히거나, 재동의가 필요한 사용자의 위치를 동의 없이 수집할 수 있다.

## 2. Scope

### Included

- 약관 일정 계산과 설정 검증, 가입, 위치 동의 판정, bootstrap 응답과 캐시, 프로필 YAML

### Excluded

- 약관 웹, 안드로이드, DB migration, 만 14세 확인(#449), 운영 약관 값

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| GitHub Issue #448 | 시행 경계, 재동의 여부, 가입 중 전환, 잘못된 설정의 기동 실패 |
| 설계 `2026-12-24-terms-effective-date-design.md` | 현재 버전 계산, 위치 이용 검사 4단계, bootstrap `terms`, 기동 검증 |
| V36 / V40 | 이력 테이블은 변경하지 않고 추가만 한다 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 재동의 필요 버전을 건너뛴 사용자를 통과시킴 | 동의 없는 위치 수집 | 중 | P0 | 버전 조합별 판정 |
| 일반 개정이 기존 동의자를 차단 | 위치 기능 중단 | 중 | P0 | 개정 후 실제 위치 갱신 |
| 가입 검증과 저장 사이에 버전이 바뀜 | 가입 실패 또는 이력 불일치 | 낮음 | P0 | 처리 중 시각을 넘긴 가입 |
| bootstrap 캐시가 이전 버전을 반환 | 시행 직후 가입 실패 | 높음 | P1 | 시행 정각의 응답 |
| 잘못된 설정이 그대로 기동 | 전환 누락 | 중 | P0 | 규칙별 기동 실패 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-001 | v1·v2 일정 | v1 시행 전, v2 시행 1ns 전·정각·1ns 후 조회 | 순서대로 없음, v1, v2, v2. 다음 시행 시각도 맞다 | P0 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-002 | v1, v2(재동의 불필요), v3(재동의 필요), v4(재동의 불필요) | 각 시점에 버전별 동의 판정 | v3 시행 전에는 v1·v2 인정. v3부터 v1·v2 거부, v3 인정. v4 시행 후에도 v3 인정. 목록에 없는 버전은 거부 | P0 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-003 | 버전 누락·빈 값·앞뒤 공백·101자·중복, 시행일 누락·동일·역순, https가 아닌 URL, 서비스·개인정보 재동의 필요 | 설정 생성 | `IllegalStateException`이며 메시지에 약관 종류가 있다. 1자·100자 버전과 URL 없음은 허용 | P0 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-004 | 가입 처리 중 닉네임 검사가 시계를 v2 시행 후로 옮김 | v1로 가입 | 성공하고 세 이력이 모두 v1과 요청 시작 시각으로 기록된다 | P0 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-005 | 약관별로 비어 있음 또는 미래 시행만 있음 | 가입 | `AUT-APP-015`, 저장 없음 | P0 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-006 | v1 동의·v1 철회·이력 없음과 v2(재동의 불필요/필요) | 상태 조회와 접근 검사 | 불필요면 v1 동의만 통과, 필요면 모두 거부. 상태의 `consented`와 접근 검사 결과가 같다. 조회는 이력을 추가하지 않는다 | P0 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-007 | 시행 예정 v2 | v2로 위치 동의 | `DIR-APP-010`, 이력 추가 없음 | P1 | impl |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-UNIT-008 | TTL 60초, 30초 뒤 경계 | 29초·30초에 조회 | 29초는 캐시, 30초는 다시 로드 | P1 | impl |

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-001 | HTTP·가입·DB | 조정 가능한 Clock, 세 약관 v1·v2 | 시행 1초 전과 정각에 v1·v2로 각각 가입 | 전: v1 201, v2 400 `AUT-APP-014`. 정각: v1 400, v2 201. 거부 시 네 테이블에 행이 없다 | 네 테이블 삭제 |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-002 | HTTP·위치·DB | v1로 가입, v2 재동의 불필요, v3 재동의 필요 | v2 시행 후, v3 시행 후 위치 갱신. 이어서 v3 동의 후 갱신 | v2 후 2xx, v3 후 403 `DIR-APP-009`, 동의 후 2xx | 이력·presence·계정 삭제 |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-003 | HTTP·bootstrap 캐시 | 응답을 캐시한 뒤 v2 시행까지 60초 미만 | 시행 정각에 조회 | `terms`와 `termsVersions`가 함께 v2로 바뀐다. `effectiveAt`은 UTC, 미게시 약관과 없는 URL은 명시적 null | 캐시·Clock 초기화 |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-004 | 프로필 YAML | default·dev·local·test | 설정 바인딩 | default는 비어 있고 dev·local은 `dev-v1`, test는 `test-v1`이 현재 버전 | context 종료 |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-005 | 기동 | 위치 수집 켜짐/꺼짐 | 위치 약관이 비었거나 미래 시행만 있는 설정으로 기동 | 켜짐이면 실패, 꺼짐이면 기동 | context 종료 |
| TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE-INT-006 | OpenAPI | test 프로필 | 스펙 생성 | `terms`가 필수이고 약관별 null 허용이 표시된다 | 없음 |

## 7. Cross-cutting scenarios

### Database and transactions

- INT-001에서 거부된 가입의 부분 저장이 없는지 확인한다. 기존 `DeviceRegistrationTransactionIntegrationTest`로 중간 실패 롤백을 유지한다. 스키마 변경은 없다.

### Concurrency and idempotency

- 기존 `SignupTermsConsentIntegrationTest` INT-006과 `LocationConsentConcurrencyIntegrationTest`를 그대로 통과해야 한다. 가입 중 시각 전환은 UNIT-004로 재현한다.

### External APIs

- 서버는 약관 URL을 호출하지 않는다. 새 외부 API 경계는 없다.

### Failure recovery and reconciliation

- 잘못된 설정은 기동 단계에서 막는다. 시행 후 이전 이미지로 롤백하면 새 버전 동의자가 403을 받는 위험은 보고서에 남긴다.

## 8. Test data and isolation

- Fixtures: 합성 버전 `v1`~`v4`, 예시 도메인 `https://terms.example/...`
- Database isolation: Testcontainers PostGIS, 테스트마다 사용한 행 삭제
- Clock/randomness: 고정 또는 조정 가능한 Clock. sleep을 쓰지 않는다
- External API doubles: 기존 닉네임 moderation double
- Cleanup: Clock과 bootstrap 캐시를 테스트마다 초기화

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

소유 파일은 구현 계획의 각 Task `Files`를 따른다. 한 담당자가 순서대로 실행하므로 겹치지 않는다.

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | impl | 구현 계획 Task 1 | UNIT-001~003 | `./gradlew test --tests 'com.dnd.qello.terms.*'` |
| 2 | impl | 구현 계획 Task 2 | UNIT-004~007, INT-001, 002, 005 | Task 2에 적은 명령 |
| 3 | impl | 구현 계획 Task 3 | UNIT-008, INT-003, 004, 006 | Task 3에 적은 명령과 전체 검증 |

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
- Approved at: 2026-12-24T18:03:58+09:00
