# Test Plan: TEST-PLAN-GH-494-APPEAL-ELIGIBILITY

> Created at: `2027-01-02T16:20:56+09:00`
> GitHub Issue: `#494`
> Status: Approved

## 1. Objective

탈퇴 유예·차단 전에 받은 유효한 앱 토큰으로도 이의제기를 접수할 수 없어야 한다.
거절 시 대상 조회와 저장이 없고, 복구 후 접수 기간 안에는 같은 요청이 성공해야 한다.

## 2. Scope

### Included

`POST /api/v1/filtering/appeals` → `AppealCaseService.file`의 자격 확인, 오류 응답과 명세, 인증 정책 설명.

### Excluded

내 목록·운영자 심사·기간 연장은 회귀 확인만 한다. 계정 차단 자체나 신고로 숨겨진 답변에 대한
이의제기, 접수 기간·스키마·인증 필터·다른 쓰기 API 변경은 제외한다.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #494·TASK.md 결정 1 **확정** | ACTIVE USER만 접수 허용. 유예·차단은 403, 철회·해제 후 기한 내 재접수 허용 |
| AUTH_DESIGN.md §4.6·4.7 | 기존 접수 예외를 제거한다. 답변 비공개 판정용이지 계정 차단 구제 수단이 아니며, 차단 중 재발급 불가로 허용해도 최대 30분만 가능하다. 유예 30일보다 접수 기간 184일이 길지만 복구가 기한을 연장하지는 않는다. |
| TASK.md 결정 2 **확정** | `filtering.moderation.AppealFilingEligibilityChecker.requireEligible(long appellantUserId)`를 `account.service.AccountAppealFilingEligibilityChecker`가 구현하고 `AccountEligibilityGate.requireActiveUser`에 두 `FilteringException` 공급자를 전달한다. |

`AnswerAppealOwnershipChecker`처럼 포트는 filtering, 구현은 응답 도메인에 둔다. 기존 닉네임 검사와
같은 account → filtering 방향만 사용한다. 포트는 `void`로 계정 타입을 노출하지 않고, 구현 빈은
게이트 → `AccountRepository`로 끝나 접수 서비스로 돌아오지 않는다. `AccountPersistenceBoundaryTest`가
금지하는 타 기능의 `account.repository.jpa` 참조 없이 단일 구현 빈 주입과 컨텍스트 기동을 확인한다.

`file` 순서: 미지원 유형 400 → 요청자 자격 → 소유권 → 판정·작업 → 중복 → 기한 → 저장.
유형 검사는 대상 조회 없이 가능한 입력 검사이므로 기존 400을 보존한다. 자격이 있어도 소유권 확인 전 판정 존재를 노출하지 않는다.

`FilteringErrorCode` 신규 제안(`message`와 `errorDetail.reason` 모두 확인):

- 404 `APPEAL_ACCOUNT_NOT_FOUND` (`FLT-APP-001`): “이의제기를 접수할 계정을 찾을 수 없습니다.”
- 403 `APPEAL_ACCOUNT_NOT_ELIGIBLE` (`FLT-APP-002`): “현재 계정 상태로는 이의제기를 접수할 수 없습니다.”
- 기존 비소유 403 `APPEAL_NOT_OWNED` (`FLT-DOM-015`), 판정 없음 404 `FLT-DOM-017`과 구별한다.

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 소유권 거절이나 롤백을 자격 차단으로 오인 | 높음 | 높음 | P0 | 전용 코드·호출 0회·커밋 후 행 수 |
| 잘못된 대상 또는 만료된 인증으로 복구 실패 | 높음 | 중간 | P0 | 정상 대조와 동일 요청 재시도 |
| 403·404 사유 누락 | 중간 | 중간 | P1 | 생성 명세와 응답 대조 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-UNIT-001 | 실제 구현·게이트와 계정 저장소 대역 | 접수자 ID로 자격 확인 | ACTIVE USER 통과, 유예·차단 USER와 ACTIVE OPERATOR는 전용 403, 계정 부재는 전용 404. 해당 ID 조회 각 1회 | P0 | 계정 |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-UNIT-002 | NICKNAME·DIRECTION_POST 또는 자격 포트가 403·404를 던지는 ANSWER | `file` 호출 | 미지원은 `UNSUPPORTED_APPEAL_TARGET`과 포트 0회, ANSWER는 접수자 검사 1회와 원래 오류. 모두 소유권·판정·작업·접수 저장소(중복 조회와 save 포함)·outbox 호출 0회 | P0 | 접수 |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-UNIT-003 | 자격 통과, 본인 또는 타인 답변 | `file` 호출 순서 검증 | 본인은 자격 → 소유권 → 판정·작업 → 중복 조회 → 저장 1회. 타인은 기존 403, 판정 이하 0회 | P0 | 접수 |

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-INT-001 | HTTP·DB P0 | ACTIVE USER | 본인 접수 후 반복, 별도 대상으로 타인·판정 불일치·비BLOCK·기한 초과·미지원·무인증 요청 | 201 OPEN 1행, 반복 409. 각각 기존 403·404·409·409·400·401, 추가 행 없음 | §8 |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-INT-002 | HTTP·DB P0 | `AccountWithdrawalService.request`로 WITHDRAWAL_PENDING | 접수 → 유예 내 `cancel` → 같은 요청 | 전용 403·0행 → ACTIVE 복구 후 201 OPEN 1행 | §8 |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-INT-003 | HTTP·DB P0 | `AccountStatusService.block`으로 BLOCKED | 접수 → `unblock` → 같은 요청 | 전용 403·0행 → ACTIVE 복구 후 201 OPEN 1행 | §8 |
| TEST-PLAN-GH-494-APPEAL-ELIGIBILITY-INT-004 | OpenAPI P1 | Spring 생성 명세 | `AppealApiSpec`·`docs/api/openapi.json`·`docs/error-codes.md` 대조 | POST 403·404에 각 두 사유, `ApiErrorResponse`와 앱 인증·201·400·401·409 및 GET 계약 유지 | 생성물 차이 검토 |

## 7. Cross-cutting scenarios

### Database and transactions

상태 변경 커밋 후 기준값을 읽고 요청 종료 뒤 별도 JDBC 조회로 대상·판정별 `appeal_case` 수와 접수자를 확인한다.
답변·작업 상태와 복원 outbox는 불변이다. 롤백으로 가려질 저장 시도는 UNIT-002로 잡는다.

### Concurrency and idempotency

V10 유일 인덱스와 #112 INT-003·004로 중복·동시 접수 1행을 확인한다. 진입 후 상태 변경까지 직렬화한다고 가정하지 않는다.

### External APIs

외부 호출은 없다. 공급자 호출 없이 판정을 준비하고 MockMvc에서 실제 앱 보안 체인을 통과한다.

### Failure recovery and reconciliation

INT-002·003은 재발급 없이 동일 토큰·대상·판정·본문으로 재시도한다. 인증 실패나 비소유 403은 통과가 아니다.

## 8. Test data and isolation

`AccountWriteEligibilityIntegrationTest`처럼 상태 전환 전 `POST /api/v1/auth/devices`로 가입한다.
가입자를 수신자 겸 답변 작성자로 두고 #112의 질문·글·수신 슬롯·답변·승격 릴리스를 준비한다.
같은 답변을 가리키는 ANSWER 작업과 최근 BLOCK 판정을 저장하고 기존 접수는 비워 둔다.
고정 Clock으로 토큰·유예·접수 기한을 지킨다. 격리된 PostgreSQL/PostGIS에서 경우별 고유 데이터를
직렬로 사용하고 전체 롤백 없이 접수부터 기기·동의·계정까지 합성 행만 FK 역순으로 정리한다.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | 계정 | `U/account/service/AccountAppealFilingEligibilityCheckerTest.java`(신규) | UNIT-001 | 오류 매핑·구조 검사 |
| 1 | 접수 | `U/filtering/moderation/AppealCaseServiceTest.java` | UNIT-002~003 | 순서·무호출 및 기존 단언 |
| 2 | HTTP | `I/AppealEligibilityIntegrationTest.java`(신규) | INT-001~003 | 상태별 응답·DB·복구 |
| 3 | 명세 | `I/OpenApiSpecificationIntegrationTest.java` | INT-004 | 생성 명세 대조 |

`U`/`I`는 `src/test`/`src/integrationTest` 아래 `java/com/dnd/qello`. 승인 후 `omo-494-impl`이 담당한다.
직접 생성은 `AppealCaseServiceTest` 한 곳이다. `@RequiredArgsConstructor` 필드 순서에 맞춰 포트를
주입하고 `config/java-conventions/baseline.json`에서 `JAVA-CONV-0038`만 제거한다(해시 갱신 금지).
`AppealCaseIntegrationTest`는 Spring 주입 그대로 실행한다. #112 INT-016 `findMine` 본인 한정,
INT-008~011·015 및 UNIT-018~020 `decide` 심사·복원, INT-012 `extendExpiry` 연장만 허용을 재확인한다.

사람 승인 후 실행 스킬과 보고 계약을 읽고 Java 21에서 `./gradlew test`, `./gradlew integrationTest`,
`./gradlew javaConventionCheck`, `./harness check`, `./harness pr-ready --project-tests`,
`npm run hooks:validate`, `git diff --check`를 실행한다.

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] P1 명세 및 인증 설계 두 절의 정책·이유 확인
- [ ] 애플리케이션·인프라·DB·트랜잭션·동시성·외부 API·복구 위험 분석 및 `templates/test-report.md` 기반 보고
- [ ] 오류 불일치·거절 시 대상 접근이나 저장·복구 실패는 FAIL, 승인·환경·필수 증거 부족은 BLOCKED로 구분

## 11. Human approval

- 검토자: 오케스트레이터 검토 완료, Byuntil 승인
- 승인 시각: 2027-01-02T16:31:10+09:00, 사용자 발언 `"둘다 승인"`
- 결정 1·2 확정. `JAVA-CONV-0038` 정리를 구현 범위에 포함한다.
- #479 병합으로 앱 API 통합 테스트에는 `AppRequestHeaders` 헤더가 필요하다.
