# Test Plan: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS

> Created at: `2027-01-02T21:25:16+09:00`
> GitHub Issue: `#487`
> Status: Approved

## 1. Objective

작성자가 상세에 다시 들어와 검토 지연과 거절을 구별하고 거절 답변마다 알림함 한 줄을 받는다. 미공개 본문·사진은 작성자 밖으로 나가지 않는다.

## 2. Scope

### Included

- 수신 상세, 판정부터 알림함·푸시까지의 처리, 설정 7종, Flyway 및 API 문서.

### Excluded

- 소급 알림, 이의제기·복원, 공개 집계 기준 변경, Android #103, 실발송·배포·운영 변경.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #487·TASK 결정 1~3 확정 | `GET /api/v1/direction/inbox/{postRecipientId}`에 최신 내 답변 또는 `null`. 운영자 대기도 검토 중. 사유·`filterDecisionId` 제외. |
| TASK 결정 4~5 확정 | 질문글 대상 거절 알림은 만료 뒤에도 기록. 만료 전 상세 이동을 위해 대상 응답에 `postRecipientId` 추가. |
| TASK 결정 6 확정 | 최신 숨김·삭제는 `null`, 과거 답변으로 대체하지 않음. |
| TASK 결정 7·8 확정 | 질문자 탈퇴·차단 시 기록은 유지하고 푸시만 억제. `postRecipientId`는 본인이 상세를 열 수 있을 때만 반환. |
| 알림함 설계 §7·10, ADR-0001·0002·0008 | 진입 시 재판정, 기록과 푸시 분리, 새 Flyway와 실제 DB 검증. 차단 예외는 §11. |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 재제출 순서·소유자 혼동 | 미공개 내용 유출 | 높음 | P0 | INT-001~004 응답·서명 횟수 |
| 동시 판정·부분 저장 | 중복·유실 | 중 | P0 | INT-005~007 커밋 후 행 수 |
| 대상·actor 오지정 | 기록 누락·오발송 | 높음 | P0 | INT-008~010 대상·발송 결과 |
| 구버전과 7종 혼용 | PUT 400·워커 실패 | 높음 | P0 | INT-011~014 및 §7 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-UNIT-001 | 답변 없음 또는 내부 6상태 | 상세 변환 | 없음→`null`, `SUBMITTED`·`SAFETY_CHECKING`→`UNDER_REVIEW`, `PUBLISHED`·`REJECTED`는 동명, `HIDDEN`·`DELETED`→`null`(제안) | P0 | U |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-UNIT-002 | 최초 BLOCK 또는 이미 거절 | `AnswerNotificationService.reject` | 최초만 거절 저장·`ANSWER_REJECTED` 예약. 재호출은 즉시 반환, 이벤트 없는 과거 건도 보충 안 함. 슬롯 불변 | P0 | U |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-UNIT-003 | 거절 이벤트 | resolver→worker | 작성자 한 명, 질문글 ID만 저장. `withoutPush()`도 대상 유지. 공개 이벤트는 질문자·답변 대상 유지 | P0 | U |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-UNIT-004 | 질문·답변·대상 없음 | 대상과 목록 변환 | `NotificationTargetResponse` 최상위에만 `postRecipientId` 추가. 목록과 공유하는 `NotificationTargetSummaryResponse` 불변 | P0 | U |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-UNIT-005 | 기존 6종 뒤 `ANSWER_REJECTED` 추가 | 설정 검증 | 7종 각 1회만 허용. 누락·중복·미지 값 거부. 알림·outbox 기존 enum 보존 | P0 | U |

## 6. Integration scenarios

모두 P0, 담당 I. 정리 기호는 §8 참조.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-001 | 상세·JDBC | 미제출→거절 전 다른 키로 재제출, 접수 시각 역순·동률 | 매번 재진입 | `data.myAnswer`는 처음 `null`, 이후 `submitted_at DESC, id DESC LIMIT 1`의 `answerId/bodyText/media/submittedAt/status`. 운영자 대기도 유지. 기존 카드·최초 열람 시각 불변 | R |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-002 | 사진 | 이전·최신 사진 구분, 최신 비READY·숨김·삭제 변형 | 재조회·서명 실패 주입 | 최신 READY만 재발급, 없으면 빈 배열. 숨김·삭제 시 발급·과거 대체 없음(제안). 실패는 `STORAGE_UNAVAILABLE` 전파 | R |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-003 | 권한·집계 | 공개 1건과 검토 중·거절 혼재 | 작성자·다른 수신자·질문자로 조회 | 타인 상세 404, 각자 상세에는 자기 것만. 답변 목록·수신/보낸 질문 답변 수·미읽음 답변 수는 공개 1건만 둔 대조군과 동일. 본인 공개 답변은 미읽음 제외 | R |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-004 | 직접 상세 | ACTIVE·미삭제 질문 | 만료 직전/정각/직후 열기 | `ANSWERED`만 정각 이후에도 허용. `AVAILABLE/DISCOVERED/OPENED/SKIP_PENDING`은 직전만 허용. 차단·삭제·비활성 질문 예외 없음 | R |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-005 | 판정·outbox | 자동·운영자 BLOCK, 과거 거절, ALLOW | 판정 재처리 | 신규 거절 답변별 이벤트 1건, 과거 거절·공개에는 거절 이벤트 0건. 거절 시 수신 상태·용량 불변 | C |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-006 | 경합 | 동일 답변·독립 트랜잭션 둘 | 동시 reject 후 워커 재처리 | 최종 거절·이벤트·작성자 알림 각 1건, 기기별 delivery 최대 1건. 패자 재시도도 중복 없음 | C |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-007 | 복구 | 답변·outbox·delivery 저장 각각 실패 | 커밋 결과 확인 후 재시도 | 앞 둘은 답변 원상태·이벤트 0건. 마지막은 거절 유지, 알림·delivery·claim 완료만 롤백. 일시 장애 회복 후 한 줄 | C |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-008 | 알림→상세 | 만료 전 활성 질문의 수신자 둘. 검토 중 넘김을 요청하고 `SKIP_PENDING` 또는 확정된 `SKIPPED`에서 거절 | 거절·기존 `DIRECTION_POST_RECEIVED` 각각 `GET /api/v1/notifications/{id}/target` 후 같은 시각·상태로 상세 호출 | 두 상태 모두 `target.id`는 질문 ID, `AVAILABLE`·`navigable=true` 유지. `SKIP_PENDING`은 본인 `postRecipientId`, `SKIPPED`는 `null`(기존 수신 ID로 직접 조회 시 404). 반환된 모든 ID로 상세 200. 보낸 질문·수신행 없음·비질문 대상은 `null`. 남의 알림 404 | R |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-009 | 만료 | 만료 후 거절 또는 발송 전 만료 | 목록·target·발송 | 기록 1건, `EXPIRED`, 이동 불가·`INBOX`, delivery `CANCELLED`, 발송 0회. 직접 상세 예외와 별개 | C |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-010 | 계정·차단 | 기록 전/후 질문자 탈퇴 또는 어느 방향이든 차단 | fan-out·발송 | §11 제안: 활성 작성자 기록 1건, 발송 0회. 차단은 `BLOCKED`, 삭제 질문은 `GONE` 우선. 작성자 비활성이면 신규 기록·발송 모두 0 | C |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-011 | 설정 API | 설정 없음·기존 6행·전체 OFF | GET→7종 PUT→재조회, 구 6종 PUT | 누락 종 ON, 전부 없으면 전체 ON·quiet 없음. 기존 값 보존, 전체 OFF 우선. 구 요청 400·저장값 불변 | R |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-012 | 푸시 그룹 | 유효 질문·기기 | 기록 전/발송 직전 전체·종별 ON/OFF | 기록 유지. 사전 OFF는 delivery 0, 사후 OFF는 취소. ON이면 단독 그룹으로 기기당 정상 호출 1회. 기존 6종도 설정 로드 성공 | C |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-013 | Flyway | 빈 DB·기존 데이터가 있는 V43 | 최신까지 적용 | 네 제약 모두 기존 값·행 보존, 신규 허용, 미지 값 거부. 질문·답변 동시 참조 거부 | D |
| TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS-INT-014 | 회귀·OpenAPI | 기존 6종과 거절 | 발행·목록·대상·설정·스펙 대조 | 기존 수신자·대상·읽음·푸시 정책 불변. 신규 필드 위치·nullable·상태 3종·설정 7종 일치. 사유·판정 ID·저장 키 비노출 | R |

## 7. Cross-cutting scenarios

### Database and transactions

- `JdbcInboxQueryRepository.findDetail` 성공 시에만 수신행 ID와 인증 작성자 ID를 함께 조건으로 쓴다(`a.post_recipient_id=pr.id`, `a.author_id=:recipientId`, `pr.recipient_id=:recipientId`). 상태·삭제 필터보다 최신 선택이 먼저다. 사진 포함 추가 SELECT 1회, 목록·거부 시 추가 0회로 계측한다.
- V43 다음 새 V44에서 `outbox_event.ck_outbox_event_event_type`, `notification.ck_notification_type`, `notification_preference.ck_notification_preference_type`, `push_dispatch_group.ck_push_dispatch_group_type`에만 `ANSWER_REJECTED` 추가. `ck_notification_target`은 세 참조 중 최대 하나다.
- `FanOutInstruction`에는 질문 ID가 없고 `NotificationFanOutWorker.newNotification`은 그 자리에 `null`을 넣는다. 두 경로 모두 `direction_post_id`를 전달해야 한다. `answer_id`를 쓰면 미공개라 `HIDDEN`·`target_valid=false`다.
- 결정 8 제안: 검토 중에도 `requestSkip`이 가능하고 `confirmSkip`은 검토 중 답변을 확인하지 않는다. 질문 ID와 인증 수신자 ID로 찾은 본인 수신행이 상세와 같은 `FeedScopeSql.ACTIVE_POST_VISIBILITY`와 `RECIPIENT_VIEW_ELIGIBILITY`를 모두 만족할 때만 `postRecipientId`를 반환한다. 아니면 알림은 그대로 두고 이 필드만 `null`로 둔다. `ANSWERED`의 만료 후 열람 예외와 기존 `targetState`·`navigable` 판정은 서로 독립적으로 유지한다.
- `NotificationPreferenceSql`의 기본값과 `PushDispatchGroupSql.FIND_GROUP_CONTEXT`의 종별 집계·`COALESCE` 및 `JdbcPushDispatchGroupRepository.mapPreference`가 같은 7종 값을 내야 한다.

### Concurrency and idempotency

- `reject()` 쓰기 트랜잭션에 답변과 outbox를 묶는다. 선조회만 믿지 않고 `answer-rejected:{answerId}`의 outbox 유일성, 수신자별 dedup과 기기별 중복을 별도 연결에서 확인한다. 같은 질문의 서로 다른 거절은 합치지 않는다.

### External APIs

- `FeedMediaSql`의 답변별 READY·표시 순서와 `FeedMediaViewIssuer`의 서명 GET·만료 시각을 재사용한다. 푸시 데이터는 `type/count/hasRemainingTime`만 허용한다. 한 번 보장은 알림함 기준이며 외부 수락 뒤 응답 유실 시 푸시는 중복될 수 있다.

### Failure recovery and reconciliation

- 구 인스턴스는 새 enum을 읽지 못하거나 거절 이벤트를 만들지 못한다. 제약 확장 → 구 판정 처리 중지·소비자/조회부 교체 → 새 값 쓰기 순서를 검토한다. 새 행 생성 후 구버전 단독 복귀나 CHECK 축소 금지. 발행을 멈추고 호환 버전으로 전진 수정한 뒤 미처리 이벤트와 중복 수를 대조한다.
- Android는 설정 저장 직전에 GET으로 다시 조회한 목록을 그대로 PUT한다. 두 요청 사이에 7종 전환 배포가 끼는 짧은 구간에만 6종 PUT이 400이 될 수 있다. 저장을 재시도하면 7종을 다시 조회해 해소된다.

## 8. Test data and isolation

- 합성 질문자·작성자·다른 수신자와 독립 키를 사용한다. 고정 `Clock`, 만료 경계 ±1µs, 동시성 장벽과 제한 시간으로 재현한다.
- PostgreSQL/PostGIS Testcontainers: R은 테스트 트랜잭션 롤백, C는 독립 커밋 후 전용 스키마 폐기, D는 마이그레이션 전용 컨테이너 폐기. 스케줄러 대신 워커를 직접 호출한다.
- 저장소 서명·FCM은 호출 횟수와 실패를 제어하는 대역만 사용한다. 실제 인증정보나 서명 결과를 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | U | `src/test`의 `InboxApiMockMvcTest`, `AnswerNotificationServiceTest`, `NotificationFanOutResolverTest`, `NotificationFanOutWorkerTest`, `NotificationApiMockMvcTest`, `SafetyNotificationBoundaryTest`, `NotificationPreference{Service,ApiMockMvc}Test` | UNIT-001~005 | `./gradlew test` |
| 2 | I | `src/integrationTest`의 `Inbox{Api,DetailScope}IntegrationTest`, `FeedMediaViewUrlIntegrationTest`, `PostAnswerQueryIntegrationTest`, `AnswerModerationPublicationIntegrationTest`, 신규 `AnswerRejectionIntegrationTest` | INT-001~007 | `./gradlew integrationTest` |
| 3 | I | 같은 소스셋의 `Notification{FanOutExpansion,InboxQuery,PreferenceApi,PreferencePersistence}IntegrationTest`, `PushDispatchSuppressionIntegrationTest`, 신규 `AnswerRejectionMigrationIntegrationTest`, `OpenApiSpecificationIntegrationTest` | INT-008~014 | `./gradlew integrationTest` |

승인 후 `omo-487-impl`이 U→I 순으로 담당한다. 기존 6종 고정 길이·열거·fixture를 7종으로 확장하되 구 6종 회귀와 과거 버전 마이그레이션 기대값은 유지한다.

- 파일 목록 보완(오케스트레이터, 승인된 V44 추가의 직접 결과): `FlywayMigrationContractTest`, `FlywayMigrationIntegrationTest`, `NotificationPreferenceMigrationIntegrationTest`, `CoordinatePurgeMigrationIntegrationTest`, `LocationUsagePurgeIntegrationTest`는 최신 버전 번호와 최신까지의 적용 건수만 V44에 맞춘다. 다른 단언과 과거 버전 기대값은 바꾸지 않는다.
- 기준선: 매핑 변경 파일의 `JdbcPushDispatchGroupRepository#reserveBudget`(JAVA-CONV-0006), 기존 resolver까지 변경 시 `AnswerReactedNotificationResolver`·`AnswerPublishedNotificationResolver`·`QuestionRecommendedNotificationResolver`(0047·0048·0050)를 확인한다. 변경 파일 위반은 해소 후 해당 baseline만 제거한다. 해시 연장 금지. `AnswerNotificationService`는 클래스 읽기 전용 기본값과 쓰기 메서드 경계를 확인한다.
- 갱신 대상: `InboxApiSpec`, `NotificationApiSpec` 및 DTO 설명, `docs/api/openapi.json`, `docs/product/NOTIFICATION_INBOX_DESIGN.md`, `docs/product/data-model/`의 `direction_communication.dbml`, `DIRECTION_COMMUNICATION_ERD.md`, `schema-manifest.md`(체크섬 포함).

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] `./harness check`, `./gradlew javaConventionCheck test`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` 통과
- [ ] 독립 검증 후 `templates/test-report.md` 기반 보고서에 누출·중복·부분 저장·복구·배포 위험 기록. 기대 불일치는 FAIL, 승인·환경 부족은 BLOCKED

## 11. Human approval

- 검토자: 오케스트레이터 검토 후 사람 승인. 결정 6~8과 계획을 2027-01-02T21:32:18+09:00에 승인(사용자 발언 `"승인"`).
- 결정 6: 최신 숨김·삭제 시 과거 답변 대신 `null`로 반환할지 확인한다.
- TASK 결정 7 제안: 거절은 상대방 활동이 아닌 본인 검토 결과이므로 fan-out의 `actorId=null`로 기록한다. 질문자를 넣으면 `isRecordable`이 탈퇴·차단 시 기록까지 막는다. 발송 시에는 질문글에서 질문자를 다시 구해 탈퇴·차단이면 취소한다. 알림함 설계 §10의 차단 시 기록 제외 원칙에 이 예외를 허용할지 확인한다.
- TASK 결정 8 제안: 질문글의 `targetState`·`navigable`은 바꾸지 않고, 본인이 상세를 열 수 있을 때만 `postRecipientId`를 반환하며 넘김 확정 등 열람 불가 시 `null`로 둘지 확인한다.
- 결정 6~8과 계획(새 DB 제약 변경 범위 포함) 승인 전 구현·테스트 작성·실행 금지.
