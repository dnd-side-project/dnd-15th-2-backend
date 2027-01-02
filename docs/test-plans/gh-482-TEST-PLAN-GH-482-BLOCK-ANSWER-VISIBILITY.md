# Test Plan: TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY

> Created at: `2027-01-02T18:22:38+09:00`
> GitHub Issue: `#482`
> Status: Approved

## 1. Objective

누가 차단해도 상대의 기존 답변이 본문·전체 수·미읽음 수에서 함께 사라지고, 무관한 사용자의 화면은 그대로인지 검증한다.

## 2. Scope

### Included

- `feed/repository/jdbc/sql/AnswerVisibilitySql.notBlockedBetween(viewerExpr, authorExpr)` 신설안. `ContentSuppressionSql`처럼 코드에 고정된 식별자 표현식만 받아 `AND NOT EXISTS` 안에서 `released_at IS NULL AND (정방향 OR 역방향)`을 검사한다.
- 작성자는 `a.author_id`. 조회자는 `PostAnswerQuerySql.SELECT_ANSWERS`의 `:viewerId` 1곳, `SentPostQuerySql.SELECT_CARD`의 `dp.sender_id` 2곳, `InboxQuerySql.SELECT_CARD`의 `:recipientId` 2곳이다.

### Excluded

- 질문 열람 자격, 신고·삭제·만료 조건, 공감, 차단 API, 슬롯·매칭·알림 동작, 계정·원본·스키마 변경 제외.
- 추가 수정 경로 없음. 알림함은 본문 미리보기 없이 대상 상태를 양방향 판정하고 배지는 알림 수다. 첨부 열람 주소는 조회된 답변 행에서만 새로 발급한다. `ReportTargetSql`은 답변 작성자와 이미 양방향 검사한다.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #482 · TASK.md 결정 1–4 | 양방향 숨김, 본인·제3자 보존, 마지막 차단 해제 후 복구, 다섯 곳 공통 조건 |
| #97 · V1/V8 | 질문자와 조회자의 차단은 기존 질문 자격에서 처리. `user_block_reverse_idx` 존재. 읽음 기준은 질문자 `direction_post`, 수신자 `post_recipient`별로 독립 |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 역방향 누출·집계 불일치 | 높음 | 높음 | P0 | INT-001~002 수정 전 실패와 수정 후 통과 |
| 과잉 숨김·해제 시 신고 무효화 | 높음 | 중간 | P0 | INT-003~005 상태별 비교 |

## 5. Unit scenarios

신규 단위 테스트 없음. SQL 문자열 비교로는 별칭·바인딩과 실제 집계를 검증할 수 없어 PostgreSQL에서 확인한다. 기존 단위 테스트는 마지막 전체 검사에 포함한다.

## 6. Integration scenarios

모두 P0, ID 앞에 `TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY-`를 붙인다. Q는 질문자, A·B·C는 같은 질문의 수신자다. 화살표는 차단자→상대다.
각 단계에서 `PostAnswerQueryService.answers`의 정확한 ID·본문과 `SentPostQueryService`(Q) 또는 `InboxQueryService`(수신자)의 목록·상세 양쪽 카드에서 같은 질문의 **전체/미읽음**을 함께 단언한다. 본인 답변은 미읽음에서만 뺀다.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| INT-001 | 보낸 질문 | A·C 답변, Q는 둘 다 미읽음 | A→Q, Q→A 각각 독립 실행 | Q: A·C 2/2 → C 1/1 → 해제 후 2/2. B는 계속 A·C 2/2 | §8 |
| INT-002 | 수신함 | A·B·C 답변 | A→B, B→A 각각 실행하고 양쪽 조회 | 질문 유지. B는 B·C, A는 A·C로 각각 3/2 → 2/1 → 해제 후 3/2. C는 계속 A·B·C 3/2 | §8 |
| INT-003 | 양쪽 카드 | A·C 답변, V=Q 또는 B | A↔V 후 V→A만 해제, 이어 A→V 해제 | V: 상호·부분 해제 모두 C 1/1, 최종 A·C 2/2 | §8 |
| INT-004 | 읽음 경계 | V=Q 또는 B, C 공개 시각=V 읽음 기준, 이후 A 공개 | A→V 후 해제 | V: A·C 2/1 → C 1/0 → A·C 2/1. 원본과 읽음 시각 불변 | §8 |
| INT-005 | 신고 결합 | V=Q 또는 B가 C 답변 신고, A는 미신고 | A→V 후 해제 | V: A 1/1 → 빈 목록 0/0 → A 1/1. C 답변은 복구되지 않음 | §8 |

## 7. Cross-cutting scenarios

### Database and transactions

- PostgreSQL에 차단·해제를 반영한 뒤 같은 데이터 상태에서 읽기 전용 조회를 비교한다. 질문 자격 상실과 답변 필터를 혼동하지 않도록 V의 `canView`는 참이어야 한다.

### Concurrency and idempotency

- 같은 상태에서 재조회해도 동일해야 한다. 서로 다른 요청 사이 차단이 커밋되는 경우까지 동일 스냅샷을 요구하지 않는다.

### External APIs

- 첨부 없는 합성 답변을 사용한다. 외부 저장소·푸시 호출이나 신규 연동은 없다.

### Failure recovery and reconciliation

- 해제는 행 삭제 대신 `released_at` 갱신으로 재현한다. 복구에 재발행·읽음 초기화가 필요하거나 한쪽 활성 차단이 남아도 복구되면 실패다.

## 8. Test data and isolation

- `PostgisContainerIntegrationTestSupport`와 JUnit 5 사용. 매 사례별 별도 활성 질문, 자격 있는 수신자, 작성자마다 구별되는 `PUBLISHED` 본문 한 건. 답변 작성 수신자는 `ANSWERED` 및 슬롯 반환 시각을 채운다.
- 고정 시각으로 매칭 < 공개 < 차단 < 해제 < 만료를 보장한다. INT-004 외 읽음 기준은 NULL. 외부 대역 추가 없음.
- 테스트별 트랜잭션 롤백으로 신고·차단·답변·수신·질문 데이터를 격리한다. 실계정과 비밀값은 쓰지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | 승인 후 `omo-482-impl` | `src/integrationTest/java/com/dnd/qello/BlockAnswerVisibilityIntegrationTest.java` 신설 | INT-001~005 | SQL 변경 전 `./gradlew integrationTest --tests '*BlockAnswerVisibilityIntegrationTest'`로 역방향 본문·두 집계 실패 확인(단언 묶음 사용) |
| 2 | 같은 구현자 | §2의 SQL 클래스 4개만 | INT-001~005 | 동일 필터 재실행 후 통과 |
| 3 | 같은 구현자 | #482 테스트 보고서 | 전부 | §10 실행과 결과 기록 |
| 4 | 오케스트레이터 | 소스 수정 없음 | 전부 | 변경과 결과 파일을 독립 확인 |

세 조회를 같은 픽스처로 비교하므로 기존 `PostAnswerQueryIntegrationTest`, `SentPostQueryIntegrationTest`, `InboxQueryIntegrationTest`를 각각 확장하지 않는다. 기존 단언과 `ReportSuppressionIntegrationTest`를 그대로 유지한다.

## 10. Completion criteria

`./harness check`, `npm run hooks:validate`, `git diff --check` 후 마지막에 `./harness pr-ready --project-tests`로 전체 검사를 한 번만 실행한다. 다음 기존 회귀도 결과에서 확인한다.

- 슬롯: `ReceiveSlotReleaseIntegrationTest`의 차단 5건. 차단자 미종결 건만 반환하고 SKIP_PENDING을 정리하며 ANSWERED·상대방·제3자 건은 유지한다.
- 매칭: `DirectionRecipientSelectionIntegrationTest.excludesInactiveAndBidirectionallyBlockedCandidates`, `CoordinateMatchingDifferentialIntegrationTest` INT-011.
- 알림: `RecipientNotificationFanOutWorkerIntegrationTest.appliesBilateralBlockToNotificationAndInboxVisibility`, `NotificationInboxQueryIntegrationTest` INT-010, `PushDeliveryDispatchIntegrationTest.cancelsBothBlockDirectionsBeforeProviderCall`.

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성

## 11. Human approval

- Reviewer: 오케스트레이터 검토, Byuntil 승인
- Decision: 승인. `"둘 다 승인, 구현 진행해줘"`
- Approved at: 2027-01-02T18:26:56+09:00

### 승인된 결정

계약과 충돌하는 요구는 발견하지 못했다. 숨긴 답변의 공감 제한은 별도 이슈로 다룬다. 코드상 계정 자격을 갖춘 질문자·수신자가 질문을 볼 수 있고 남의 답변 ID를 알면 차단으로 숨긴 답변에도 공감할 수 있다. `AnswerReactionService.requireEligibleReactor`는 본인 여부와 질문 열람만, V8 지연 트리거는 본인 여부와 질문자·수신자 소속만 검사한다. #482에서는 변경하지 않는다.
