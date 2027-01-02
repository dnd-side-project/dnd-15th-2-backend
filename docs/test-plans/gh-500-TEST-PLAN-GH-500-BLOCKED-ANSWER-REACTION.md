# Test Plan: TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION

> Created at: `2027-01-02T19:10:19+09:00`
> GitHub Issue: `#500`
> Status: Approved

## 1. Objective

답변 ID를 알아도 작성자와 어느 한쪽이 차단한 동안에는 공감과 알림용 이벤트를 새로 남길 수 없어야 한다. 기존 공감은 본인이 취소하기 전까지 보존한다.

## 2. Scope

### Included

- 답변 PUT·내부 `toggle`의 자격, DELETE 회귀, 목록과 단건 SQL, HTTP 오류 및 명세, PostgreSQL 저장 결과.

### Excluded

- 질문글 공감, 기존 공감 일괄 삭제·집계 변경, 차단·신고 API, 알림 처리, 인프라·배포. DB 변경은 별도 승인 전 제외.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #500, TASK.md 결정 1–5 (확정) | 활성 차단 양방향 거절, 기존 403 재사용·차단 비노출, 최종 해제 후 허용, 취소·기존 행·제3자 유지, #482 `AnswerVisibilitySql` 재사용 |
| ADR-0001·0002, V8 | JDBC 조회와 JPA 저장, 복합 PK `(answer_id, reactor_id)` 및 지연 트리거 검증. 적용된 이력 수정 금지 |
| `AnswerReactionApiSpec`, `AnswerErrorCode` | PUT 미존재 400 `ANS-VAL-001`, 부적격 403 `ANS-DOM-004`, 성공·취소 200 |

**코드 관찰과 승인된 구현안** — `FeedInteractionApplicationService`의 계정 검사 뒤 `react`와 내부 `toggle`은 모두 `requireEligibleReactor`를 먼저 호출한다. `cancel`은 건너뛴다. 현재 `canView`는 질문자와의 차단만 검사한다. `JpaAnswerRepository.findById`와 `Answer.restore`는 유효한 삭제·비공개 행도 반환하고 신고를 검사하지 않는다. 따라서 질문글 자격이 있는 타인은 이들 및 본인이 신고한 답변에도 공감할 수 있다(코드 추적, API 미실행).

`PostAnswerQueryRepository`와 `PostAnswerQueryService`에 단건 판정을 두고 기존 마지막 `canView` 호출을 **대체**한다. 답변·수신 항목 조회 및 자기 답변 분기는 유지한다. JDBC `EXISTS` 한 번에 답변→수신 항목→질문글을 연결하고 해당 답변·질문 ID를 한정한다. `CAN_VIEW_ANSWERS_SQL`의 질문 자격(발신자 차단·만료 포함)과 `SELECT_ANSWERS`의 답변 조건을 조각으로 공유한다. 정상 경로 자격 조회는 기존 3회 → 3회(계정·저장 제외), 별도 차단 조회를 붙이면 4회다. 목록 전체를 읽지 않는다.

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 한 방향 또는 수신자 누락 | 숨긴 상대와 상호작용 | 높음 | P0 | INT-001~003의 HTTP와 DB |
| 재요청·취소 혼동 | 기존 행 삭제 또는 중복 이벤트 | 중간 | P0 | INT-004~005 전후 차이 |
| 이유로 차단 노출 | 관계 추론 | 중간 | P0 | INT-006 응답 대조 |
| 판정 후 차단 커밋 | 공감·이벤트 잔존 | 미측정 | P1 | §7 시점별 분석과 승인 기록 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION-UNIT-001 | 타인 답변 단건 자격 없음 | react·toggle 각각 호출 | INELIGIBLE_REACTOR, 공감 조회·저장·취소와 outbox 호출 모두 없음 | P0 | impl |
| UNIT-002 | 답변 없음 / 본인 / 부적격 | react | 각각 INVALID_ID(answerId) / 자기 답변 사유 / 기존 일반 사유(reactorId), 쓰기 없음 | P0 | impl |
| UNIT-003 | 자격 있음 / 차단 후 취소 | 최초·반복 react, 정상 toggle 왕복, cancel 반복 | 최초 생성에만 이벤트, 반복 PUT 수 유지, toggle true→false, cancel은 단건 조회 없이 0까지 | P0 | impl |

이하 축약 ID 앞에는 `TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION-`을 붙인다. `AnswerReactionServiceTest`의 `canView` 스텁과 취소 검증을 새 메서드로 옮긴다. 성공 픽스처 `Answer.submit`은 SUBMITTED이므로 공개 상태로 맞춘다. 기존 FeedReadInteractionApi·InboxSentPostWrite·NotificationFanOutExpansion·DevModerationFlow 통합 성공 사례는 공개 답변이다. 자기 답변 및 외부인 사유 단언은 유지한다.

## 6. Integration scenarios

모두 impl, P0. 실제 MockMvc→서비스→PostgreSQL 경로. `R/E`는 해당 답변·공감자의 `answer_reaction` 행 수와 `outbox_event`의 `ANSWER_REACTED` 건수(aggregate와 payload의 reactorId로 한정)다.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION-INT-001 | HTTP·DB | 질문자 Q→작성자 A / A→Q 각각 차단 | Q가 목록 확인 후 PUT | 질문 열람 가능, 답변 숨김, 403 ANS-DOM-004, R/E=0/0 | §8 |
| INT-002 | HTTP·DB | 다른 수신자 B→A / A→B 각각 차단 | B로 동일 요청 | INT-001과 동일, 내부 toggle도 거절 후 0/0 | §8 |
| INT-003 | HTTP·DB | Q 또는 B와 A 상호 차단 | 양쪽 활성→한쪽만 해제→모두 해제마다 PUT, 마지막 재시도 | 앞 두 번 403·0/0, 최종 목록 복구·200 reacted=true·1/1, 반복해도 1/1 | §8 |
| INT-004 | HTTP·DB | B가 먼저 공감 후 A가 B 차단 | 차단 직후 조회→PUT→DELETE 두 번 | 기존 행·시각·수와 이벤트 1/1 유지, PUT 403, DELETE 각각 200 false·수 0, 0/1 | §8 |
| INT-005 | HTTP·DB | B의 공감 보존 중 A와 B 차단 | 무관한 수신자 C가 PUT 후 B가 DELETE | C 200·1/1, 총수 2→1, C 행·이벤트 유지 | §8 |
| INT-006 | HTTP 오류 | 네 차단 조합, 외부인, 없는 답변 | PUT 응답 비교 | 차단과 외부인은 시각 제외 동일한 403 본문(§7), 미존재만 400, 신규 저장 없음 | §8 |
| INT-007 | 목록·PUT·DB | 차단 없이 삭제·숨김·심사 중·반려·본인 신고 각각, 타인 신고 대조 | 목록과 PUT 비교 | 전자는 목록 제외, 403·0/0. 타인 신고만 있으면 공개 답변 200·1/1 | §8 |

## 7. Cross-cutting scenarios

### Database and transactions

- PUT의 판정은 외부 트랜잭션에서, 공감과 outbox 삽입은 같은 `REQUIRES_NEW`에서 수행한다. 거절 시 내부 트랜잭션 진입 전 중단하고 요청 종료 후 별도 조회로 두 테이블을 검사한다. `toggle`은 자체 쓰기 트랜잭션이다.

### Concurrency and idempotency

- 기존 PUT은 차단 전에 공감했다면 차단 후에도 질문 자격이 남아 200이다. 변경 후 기존 행 조회보다 판정이 먼저라 403이고 행은 그대로다. 내부 toggle도 제거 분기 전에 거절한다. DELETE만 자격과 무관하게 본인 행을 취소한다.
- V8은 본인 금지·질문자/수신자 소속만 검사한다. 판정 성공→다른 트랜잭션 차단 커밋→삽입이면 공감과 이벤트가 함께 남고 집계에 포함될 수 있다. 판정 전 커밋은 INT-001~002로 검증한다. 엄격한 보장이 필요하면 두 연결과 래치로 위 순서를 고정해 검증하고 양쪽 쓰기의 직렬화를 별도 설계한다. 지연 트리거 재조회만으로 동시 커밋을 완전히 막지 못한다.

### External APIs

- 외부 전송은 호출하지 않는다. `ApiErrorResponseFactory`는 코드의 `message`와 예외의 `errorDetail.reason`을 그대로 쓴다. 일반 거절과 동일한 403·`ANS-DOM-004`·`reactorId`, 메시지 “그 질문글을 볼 수 있는 사람만 답변에 공감할 수 있습니다.”와 기존 ‘수신 자격자’ 사유를 대조한다. 차단·방향·상대 식별자를 드러내지 않는다. 미존재 400과 달라 존재 여부는 추론 가능하다.
- `AnswerReactionApiSpec` PUT 설명·403을 “자기 답변이거나 해당 답변에 공감할 자격이 없습니다.” 취지로 보강한다. 코드 메시지를 유지하면 `docs/error-codes.md` 변경은 없다. Docker에서 `./gradlew integrationTest --tests '*OpenApiSpecificationIntegrationTest'` 후 `git diff -- docs/api/openapi.json`으로 확인한다. 직접 편집 금지.

### Failure recovery and reconciliation

- 동시 PUT은 기존 NotificationFanOutExpansion 통합 테스트로 1/1 수렴 확인. 무결성 예외 후 행이 없으면 원래 오류를 전파하고 성공으로 간주하지 않는다. 차단 중 재시도는 0/0 유지, 해제 후 정상 재요청으로 복구한다.

## 8. Test data and isolation

- Fixtures: ACTIVE USER Q·A·B·C와 외부인, 유효한 질문 하나, A의 공개 답변. 신고·차단 외 자격은 유지한다.
- Database isolation: `PostgisContainerIntegrationTestSupport` + Flyway. #482의 클래스 단위 롤백은 복사하지 않는다. 내부 트랜잭션이 보도록 준비 데이터와 각 차단·해제를 먼저 커밋한다.
- Clock/randomness: 고정 Clock, 만료 전 단계별 시각, 케이스별 고유 키.
- External API doubles: 테스트 인증 사용, 실제 자격 서비스·DB 사용, 푸시 대신 outbox만 관찰.
- Cleanup: 실패해도 `@AfterEach`에서 생성 키로만 이벤트·공감·신고·차단, 답변·수신 항목·질문·계정 순 정리.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | omo-500-plan | 이 계획만 | 전체 | 오케스트레이터 검토 후 사람 승인 전 중단 |
| 2 | omo-500-impl | `src/integrationTest/java/com/dnd/qello/BlockedAnswerReactionIntegrationTest.java` 신규 | INT-001~007 | 기존 API로 먼저 작성, `./gradlew integrationTest --tests '*BlockedAnswerReactionIntegrationTest'`에서 예상 403 대신 200과 저장 증거 확인 |
| 3 | 같은 impl | `src/test/java/com/dnd/qello/answer/service/AnswerReactionServiceTest.java` | UNIT-001~003 | 단건 조회 계약 도입 후 연결 전 실패 확인, `./gradlew test --tests '*AnswerReactionServiceTest'` |
| 4 | 같은 impl | `config/java-conventions/baseline.json`(0045 제거만), `AnswerReactionService.java`, `PostAnswerQueryService.java`, `PostAnswerQueryRepository.java`, `JdbcPostAnswerQueryRepository.java`, `PostAnswerQuerySql.java` | 전체 | 승인안 연결 후 위 두 대상만 재실행, SQL 호출 수 대조 |
| 5 | 같은 impl | `AnswerReactionApiSpec.java`, `docs/api/openapi.json` | INT-006 | §7 재생성·차이 확인 |
| 6 | 독립 검증자 | 코드 수정 없이 검증, impl이 `templates/test-report.md` 기반 보고서 작성 | 전체 | `./harness check`, `npm run hooks:validate`, `git diff --check`, 마지막에만 `./harness pr-ready --project-tests`로 전체 `check` 1회 |

승인 후 실행·보고 지침을 먼저 읽는다. 컴파일·환경 오류는 기대한 실패가 아니다. 필수 단언·검사 실패는 FAIL, 승인·Docker 등 전제 미충족은 BLOCKED로 기록한다.

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 ISO 8601 생성 시각과 source scenario 검증(기존 출처 보존)
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성

## 11. Human approval

### 승인된 결정

아래 세 항목 모두 권고안으로 확정했다. 3번은 예외 항목을 제거하고 생성자를 관례에 맞추는 것까지 포함한다.

1. **답변 범위:** 목록과 동일하게 `PUBLISHED`·미삭제·양방향 미차단·본인 미신고(신고 종결 무관)를 공유하는 안을 권한다. 보이지 않는 답변의 공감 우회를 함께 막지만 #500의 차단 외 동작도 바뀐다. 차단만 추가하면 호환성은 유지하되 다른 숨김 사유는 계속 공감 가능하다.
2. **경합:** V8 유지와 판정 시점 기준을 권한다. §7의 잔여 위험을 수용할지 결정한다. 커밋 시점 보장이 필요하면 새 Flyway 이력·잠금·403 매핑과 별도 승인 필요.
3. **변경 파일:** `AnswerReactionService`는 `config/java-conventions/baseline.json`의 LEGACY `JAVA-CONV-0045` 대상이다. 변경 시 관례 검사에 필요한 해당 항목 정리까지 소유 범위에 포함할지 확인한다. 해시 갱신으로 우회하지 않는다.

- Reviewer: 오케스트레이터 검토, Byuntil 승인
- Decision: 승인. `"추천대로 승인"`
- Approved at: 2027-01-02T19:15:41+09:00
