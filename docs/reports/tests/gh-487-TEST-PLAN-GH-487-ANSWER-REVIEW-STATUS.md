# Test Report: TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS

> Created at: `2027-01-02T21:36:07+09:00`
> GitHub Issue: `#487`
> Branch: `feat/gh-487-answer-review-status`
> Commit: `403b3650` (검토 기준 HEAD)
> Task: `TASK.md`의 #487 계약 · Design ID: 해당 없음

## 1. Executive summary

- Result: `PASS`. 승인 계획 §10의 전체 검증과 독립 검증을 완료했다.
- Tested scope: 본인 상세 투영, 거절 저장·fan-out·발송 억제, 수신 상세 이동, 설정 7종, V44, OpenAPI와 기존 동작 회귀.
- Unverified scope: 실서비스와 모바일 실기기, 운영 롤링 배포 및 실제 발송. 이번 승인 범위에서 제외됐다.
- Release recommendation: 코드 검토를 진행할 수 있다. 운영에서 V44와 신규 유형을 전환할 때는 §6의 배포·복구 순서를 따른다.
- Assumptions / human decisions: `TASK.md` 결정 1~8과 재개 지시의 범위를 적용했다. 구현에 필요한 추가 결정은 없다. 배포·커밋·PR 등은 이번 실행에 포함하지 않는다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | Temurin 21 |
| Spring Boot | 3.5.16 (빌드 선언) |
| Database | Docker 29.7.2, PostgreSQL 16/PostGIS 3.5 Testcontainers; 이미지 검증은 로컬 LocalStack |
| Test runner | Gradle, JUnit 5 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test --tests …` (대상 단위) | PASS | 119 | 6초 | 실패·오류·skip 0. 초기 시도는 §5 참조. |
| `./gradlew integrationTest --tests …` (대상 통합 및 스펙 생성) | PASS | 206 | 1분 20초 | 실패·오류·skip 0. `docs/api/openapi.json`을 실제 Spring 컨텍스트에서 생성. |
| `./harness check` | PASS | — | — | JUnit 파일 454개 검사, 정책 및 훅 자체검사 통과. |
| `npm run hooks:validate` | PASS | — | — | Husky 검사 통과. |
| `git diff --check` | PASS | — | — | 공백 검사. |
| `./gradlew javaConventionCheck test` | PASS | 단위 2,301 + 컨벤션 26 | 45초 | 실패·오류·skip 0. 첫 전체 단위 실행에서 확인한 검사 충돌은 §5 참조. |
| `deploymentTest` (PR 준비 검사 내부) | PASS | 61 | — | 실패·오류·skip 0. 로컬 배포 스크립트 테스트이며 외부 배포는 실행하지 않았다. |
| `./harness pr-ready --project-tests` | PASS | 통합 1,325 포함 | 7분 44초 (Gradle) | 통합·배포·단위·컨벤션 확인, 실패·오류·skip 0. 다른 worktree에 체크아웃된 로컬 `main`은 보존했고, GitHub에서 읽은 원격 `main`은 현재 HEAD와 일치한다. |
| `./harness test-run --id TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS` | 보고서 생성만 거부 (종료 2) | — | — | 단위·통합 Gradle 단계는 모두 성공했다. 하네스가 기존 보고서 덮어쓰기를 거부하므로 재개 지시대로 템플릿 기반의 이 보고서를 직접 갱신했다. |
| 독립 변경 검증 | PASS | — | — | 코드·SQL·스펙·테스트 증거에 대한 독립 검토 결과는 `APPROVE`였다. 전체 PR 준비 결과는 별도다. |

### 검토 수정 1차 재검증

- `myAnswer.bodyText` 설명을 `내 답변 본문`으로 고쳤다. 제출 시 본문은 필수이며, 조회 스키마의 `nullable`은 유지했다. OpenAPI 생성을 다시 실행했고 동작과 테스트 단언은 바꾸지 않았다.
- 한 번의 Gradle 호출에서 `javaConventionCheck`, `InboxApiMockMvcTest` 16개, `OpenApiSpecificationIntegrationTest` 35개가 모두 통과했다. 동시에 실행한 `./harness check`와 `git diff --check`도 통과했다.

### 검토 수정 2차 재검증

- 커밋 훅의 `checkstyleStagedJava`가 50줄 제한으로 `resolvesOnlyOpenableRecipientAfterRejection`, `resetFixtures`, `concurrentGeneralReservesCapAtThreeAndCancelTheRest`를 거부했다. 세 메서드에서만 private 도우미를 추출했으며 단언, 실행 순서, fixture 데이터, 동시성 장벽과 트랜잭션 경계는 그대로 유지했다.
- Gradle 한 번으로 두 파일만 포맷한 뒤 `javaConventionCheck`와 작업 트리의 두 파일에 대한 `checkstyleStagedJava`(위반 0건)를 통과했다. `NotificationFanOutExpansionIntegrationTest` 14개와 `PushDispatchSuppressionIntegrationTest` 28개 모두 실패·오류·skip 없이 통과했다. 기존 staging은 변경하지 않았다.

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `InboxApiMockMvcTest` | 미제출·숨김·삭제는 `null`, 나머지는 공개 상태 세 가지로 변환. |
| UNIT-002 | PASS | `AnswerNotificationServiceTest` | 최초만 거절 이벤트 저장, 종결 재호출과 기존 거절은 부수효과 없음. |
| UNIT-003 | PASS | `NotificationFanOutResolverTest`, `NotificationFanOutWorkerTest` | 거절은 작성자·질문글, 공개는 질문자·답변. 푸시를 만들지 않아도 질문 대상 보존. |
| UNIT-004 | PASS | `NotificationApiMockMvcTest` | 대상 응답 최상위만 상세 ID 포함. 질문 ID 및 공유 요약 불변. |
| UNIT-005 | PASS | `NotificationPreferenceServiceTest`, `NotificationPreferenceApiMockMvcTest`, `SafetyNotificationBoundaryTest` | 기존 enum 보존, 7종 정확히 한 번, 구 6종·누락·중복·미지 값 거부. |
| INT-001 | PASS | `InboxApiIntegrationTest` | 미제출에서 운영자 대기·거절·재제출까지, 시각·ID 정렬 및 최초 열람 유지. |
| INT-002 | PASS | `FeedMediaViewUrlIntegrationTest` | 최신 READY만 서명, 없으면 빈 배열, 숨김·삭제는 미서명 및 대체 없음, 저장소 장애 반영. 허용 상세에만 사진 포함 SELECT 한 번 추가. |
| INT-003 | PASS | `InboxApiIntegrationTest`, `FeedMediaViewUrlIntegrationTest`, `PostAnswerQueryIntegrationTest` | 타인 상세 404, 자기 답변만, 공개 답변만 목록·집계·미읽음에 포함. |
| INT-004 | PASS | `InboxApiIntegrationTest`, `InboxDetailScopeIntegrationTest` | 만료 직전·정각·직후, ANSWERED 직접 열람 예외, 차단·비활성·삭제 우회 불가. |
| INT-005 | PASS | `AnswerModerationPublicationIntegrationTest` | 자동·운영자 BLOCK, 재처리, 과거 거절 및 ALLOW, 수신 상태·용량과 별개. |
| INT-006 | PASS | `AnswerRejectionIntegrationTest` | 독립 트랜잭션 경합과 워커 재처리 후 거절 1건, outbox 1건, 알림 1건, 기기별 최대 1건. |
| INT-007 | PASS | `AnswerRejectionIntegrationTest` | 답변·outbox 실패 시 함께 롤백, delivery 실패 시 거절만 유지, 재시도 후 한 줄 복구. |
| INT-008 | PASS | `NotificationFanOutExpansionIntegrationTest`, `NotificationInboxQueryIntegrationTest` | 기존 수신과 거절 알림 모두 넘김 상태에 따라 상세 ID만 달라짐, 반환 ID로 상세 200, 권한 없는 요청 404. |
| INT-009 | PASS | `PushDispatchSuppressionIntegrationTest` | 만료 후에도 알림 기록 유지, `EXPIRED/INBOX`, delivery 취소와 발송 0회. |
| INT-010 | PASS | `PushDispatchSuppressionIntegrationTest` | 질문자 탈퇴·양방향 차단은 기록 유지 및 미발송, `GONE` 우선, 비활성 작성자 제외. |
| INT-011 | PASS | `NotificationPreferenceApiIntegrationTest`, `NotificationPreferencePersistenceIntegrationTest` | 설정 없음·기존 6행과 기본값, 전체 OFF, 7종 왕복, 구 6종 PUT 거부와 미저장. |
| INT-012 | PASS | `PushDispatchSuppressionIntegrationTest` | 설정 OFF 시점별 미생성·취소, ON 시 답변별 singleton, 기기당 한 번, 전송 데이터 허용 목록. |
| INT-013 | PASS | `AnswerRejectionMigrationIntegrationTest` 및 기존 최신 버전 테스트 | 빈 DB·V43에서 V44까지, 기존 값·행 보존, 미지 값·복수 대상 거부. |
| INT-014 | PASS | `NotificationFanOutExpansionIntegrationTest`, `NotificationInboxQueryIntegrationTest`, `OpenApiSpecificationIntegrationTest` | 기존 6종과 거절의 수신자·대상·읽음·전달 생성 확인, 스펙에 nullable 두 필드 및 7종, 비공개 메타데이터 제외. |

## 5. Failures and diagnostics

### 구현 전 RED (재개 후)

- 관련 단위만 지정한 `./gradlew test --tests …`: `compileTestJava`에서 아직 없는 `InboxAnswer`를 참조해 실패했다. 단위 테스트 단언은 이 실행에서 도달하지 않았다.
- `./gradlew integrationTest --tests '*FlywayMigrationIntegrationTest.appliesAllMigrationsOnApplicationStartup'`: 1개 실행·1개 실패. 실제 로컬 PostgreSQL/PostGIS에 V1~V43만 적용되어 정확한 성공 버전 목록에 V44가 없다는 단언에서 실패했다.
- 관련 통합 클래스와 설정 명세 메서드를 지정한 `./gradlew integrationTest --tests …`: 107개 실행·41개 실패. 기존 상세에 `myAnswer`가 없고, 답변 사진 조회가 보안 경계를 통과한 경우에도 발생하지 않으며, 거절 이벤트가 없고, 6종 설정만 제공하고, V44가 적용 목록에 없음을 확인했다. Docker 또는 DB 기동 실패가 아니었다.
- 알림 진입 및 필드 명세 관련 `./gradlew integrationTest --tests …`: 35개 실행·9개 실패. 거절 알림 및 `postRecipientId` JSON 키가 없고, 두 응답의 nullable 신규 필드가 명세에 없음을 확인했다.

### 구현 중 검증 실패와 조치

- 첫 대상 단위 실행: 범용 `AnswerRepository`에 잠금 메서드를 추가해 미디어 단위 테스트의 메모리 대역이 컴파일되지 않았다. 잠금 능력을 `AnswerModerationRepository`로 분리하여 범용 저장소와 기존 대역은 수정하지 않았다. 재실행 119개 통과.
- 첫 전체 단위 실행: 2,301개 중 `NotificationWebContractTest` 1개 실패. 계정 ID를 막는 이름 패턴이 수신 상세 행 ID까지 일치시켰다. 대상 응답에서 패턴과 일치하는 컴포넌트가 승인된 `postRecipientId` 하나뿐임을 단언하고, 나머지 계정 ID와 모든 다른 응답의 기존 금지 단언은 유지했다.

### 최초 중단 이력

최초 중단 때는 아래 충돌을 읽기 전용 검토와 독립 검증으로 확인했다. 재개 지시로 최신 버전에 연동된 기계적 기대값 갱신을 승인받았다.

| 승인 계획 §9 범위 밖의 기존 테스트 | V44 추가 시 충돌하는 단언 |
| --- | --- |
| `FlywayMigrationContractTest` | 실제 SQL 파일 전체 목록에 V44가 추가되고, 최대 버전은 `43 → 44`가 된다. |
| `FlywayMigrationIntegrationTest` | 최신 버전 상수가 `43 → 44`가 되어야 시작 시 성공 버전 집합, 전체 적용 수, V34·V38에서 최신까지의 적용 수를 계속 정확하게 검증한다. |
| `NotificationPreferenceMigrationIntegrationTest` | V24에서 최신까지 적용 수가 `19 → 20`이다. 기존 설정 6행 보존 단언은 그대로다. |
| `CoordinatePurgeMigrationIntegrationTest` | 빈 DB에서 최신까지 적용 수가 `43 → 44`다. 과거 체크섬과 V38 적용 횟수는 그대로다. |
| `direction/LocationUsagePurgeIntegrationTest` | 빈 DB에서 최신까지는 `43 → 44`, V41에서 최신까지는 `2 → 3`이다. 명시적으로 V41을 적용하는 건수는 그대로다. |

재개 승인 범위는 **정확한 파일 목록과 최신 버전·적용 건수 갱신**이다. 기존 단언 강도, 고정된 과거 버전 기대값, V1~V43 파일과 체크섬은 유지한다.

## 6. Potential issues

### Application code

- 작성자 본인 격리와 사진 서명, 최신 숨김·삭제 시 `null`, 공개 집계 불변을 확인했다. 새 조회 비용은 상세에만 JDBC 조회 한 번이다.

### Infrastructure and resource limits

- 실제 서비스 접속이나 운영 규모 부하·잠금 시간 측정은 하지 않았다. 네 CHECK의 교체가 큰 테이블을 검증하는 동안 쓰기 잠금이 생길 수 있으므로 배포 시점을 별도로 점검한다.
- 테스트 격리는 기존 실행 구조를 따랐다. 일부 fan-out·푸시 통합은 전용 스키마 대신 클래스별 초기화와 합성 fixture 정리를 사용한다. migration 전용 DB는 공유 Testcontainers 안에서 생성 후 폐기한다. 독립 검증에서 이 차이는 비차단 사항이었다.

### Database and migrations

- 로컬 빈 DB 및 V43 업그레이드에서 기존 행·제약 보존, 신규 값 허용, 미지 값 거부를 검증했다. V1~V43과 대상 최대 하나 제약은 바뀌지 않았다.

### Concurrency and idempotency

- 동시 거절과 워커 재처리에서 답변별 이벤트·알림 한 건, 기기별 전달 최대 한 건을 확인했다. 두 트랜잭션의 잠금·원자 커밋·롤백을 축약한 상태 검사도 15개 상태에서 같은 불변식을 확인했다. 모델에는 워커와 외부 발송이 없으며 그 경계는 통합 테스트로 별도 검증했다.

### Transactions and event ordering

- 답변·outbox 각각의 저장 실패 시 두 변경 모두 미반영을 확인했다. delivery 저장 실패에서는 거절은 유지되며 알림·delivery·claim 완료만 롤백되고, 재시도 시 한 줄로 수렴했다.

### External APIs

- 실제 S3·moderation·FCM·테스트 서버에 접속하지 않았다. LocalStack과 대역으로 저장소 장애와 푸시 억제를 확인했다. 알림함 중복 방지와 달리 FCM 수락 뒤 응답이 유실되면 푸시는 재전송될 수 있다.

### Failure recovery and reconciliation

- 제약 확장 후 구 판정 처리 중지, 새 유형을 읽을 수 있는 소비자·조회부 교체, 새 값 기록 순으로 전환해야 한다. 새 유형이 이미 저장됐다면 제약을 줄이거나 이를 모르는 버전으로 단독 복귀하지 않고 발행을 멈춘 뒤 호환 버전으로 전진 복구한다.

## 7. Regression and residual risk

- 배포가 앱의 설정 GET과 PUT 사이에 끼면 기존 6종 PUT은 400이 될 수 있다. 저장을 재시도할 때 7종을 다시 조회한다. 앱 변경과 실제 모바일 수신은 이번 범위가 아니다.
- 기존 알림 대상을 보관 기간 이후 되살리지 않고, 과거 거절을 소급 발행하지 않는다. 배포 전후에는 거절 outbox 적체와 작성자·이벤트별 중복 건수를 대조한다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-487-TEST-PLAN-GH-487-ANSWER-REVIEW-STATUS.md`
- CI run: 없음
- Related ADR: ADR-0001, ADR-0002, ADR-0008
- PR: 생성하지 않음
- Generated specification: `docs/api/openapi.json` (수신 상세, 알림 대상, 알림 설정 및 공개 알림 종류).
- Migration and design: `V44__add_answer_rejected_notification.sql`, `NOTIFICATION_INBOX_DESIGN.md`, `direction_communication.dbml`, `DIRECTION_COMMUNICATION_ERD.md`, `schema-manifest.md`.
- Java (답변): `AnswerModerationRepository`, `JpaAnswerRepository`, `SpringDataAnswerRepository`, `AnswerNotificationService`.
- Java (수신 상세): `JdbcInboxQueryRepository`, `InboxQuerySql`, `InboxAnswer`, `InboxDetail`, `InboxDetailResponse`, `InboxApiSpec`.
- Java (알림): `AnswerRejectedNotificationResolver`, `FanOutInstruction`, `NotificationFanOutPayloads`, `NotificationFanOutWorker`, `NotificationType`, `OutboxEventType`, `JdbcNotificationInboxQueryRepository`, `NotificationInboxQuerySql`, `NotificationRowMappers`, `NotificationTargetDecision`, `NotificationTargetResponse`, `NotificationApiSpec`.
- Java (푸시 설정): `JdbcPushDispatchGroupRepository`, `PushDispatchGroupSql`, `NotificationPreferenceSnapshot`, `UpdateNotificationPreferencesRequest`, `NotificationTypePreferenceRequest`, `NotificationTypePreferenceResponse`, `NotificationPreferenceResponse`, `NotificationCardResponse`.
- Tests: §4의 시나리오별 파일, §5의 최신 migration 기대값 5개 및 `NotificationWebContractTest`. 이전 6종의 기대값은 유지하고 7종 전체 입력·출력의 목록과 건수만 확장했다.
- Java baseline: `reserveBudget` 입력 검증을 분리해 길이 위반을 제거하고 `JAVA-CONV-0006`만 삭제했다. 다른 resolver 및 기존 기준선 해시는 손대지 않았다.

## 9. Reviewer checklist

- [x] 보고서에 `.env` 값이나 비밀정보가 없음
- [x] 미실행 테스트가 명시됨
- [x] 최초 차단 근거를 독립 검증했고 재개 승인 범위를 반영함
- [x] 최종 구현 독립 검증 완료
- [x] 전체 프로젝트 검증 완료
