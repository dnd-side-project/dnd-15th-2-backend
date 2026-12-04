# Test Plan: TEST-PLAN-GH-395-COORDINATE-PURGE

> Created at: `2026-12-04T03:04:05+09:00`
> GitHub Issue: `#395`
> Status: APPROVED — 2026-12-04, 사용자 채팅 승인(D1~D3 추천안)
> Task: `TASK.md`, `feat/gh-395-coordinate-purge-sweep`
> Base: `origin/main` `6cf8297b`(V37까지)
> 단위 9개 / 통합 11개 / 별도 성능 1개 시나리오.
> 표의 축약 ID 앞에는 `TEST-PLAN-GH-395-COORDINATE-PURGE-`를 붙인다.

## 1. Objective

신고서 관리지침 4.4의 파기 정책이 코드로 지켜지는지 검증한다.

- 위치 갱신 좌표: `active_user_presence.expires_at`(관측 시각 + 24h)이 지난 행을 주기 작업으로 삭제한다.
- 글 발송 원점: `direction_post.expires_at`(제출 + 12h)이 지난 글의 `post_audience.origin_position_ciphertext`를 NULL로 바꾼다.

실패하면 신고서에 적은 보관 기간을 넘겨 정확 좌표가 남는다. 반대로 너무 넓게 지우면 유효한 위치가 사라지고,
멱등 재생이나 거리 표시가 깨진다. 이 계획은 두 방향을 모두 검증하고, 최종 보고에 쓸 최대 잔존 시간의 근거를 남긴다.

## 2. Scope

### Included

- 파기 repository SQL의 경계 조건(`<=`), 대상 컬럼, 보존 컬럼.
- batch 반복(가득 찬 batch면 다음 batch, 실행당 최대 batch 수), 재실행 멱등성, 다중 인스턴스 경합.
- 위치 갱신 UPSERT와 파기의 경합에서 새 위치 보존.
- 원점 파기 후 멱등 재생, 수신함·답변 거리 표시, 만료 글 매칭 경로의 동작 불변.
- scheduled adapter의 등록 조건과 지표, 설정 검증.
- 위치 수집 환경의 파기 sweep 필수 기동 가드.
- V38 인덱스 catalog와 기존 migration 테스트의 최신 버전 기대 갱신.
- 실행 1회 소요 시간 측정(최대 잔존 시간 계산 근거).

### Excluded

- `post_recipient` 거리·방위 파생값 보호(ADR-0009 D9), 운영자 접근 기록·백업 파기.
- 글 삭제 시 즉시 원점 파기, 운영 환경 설정(Terraform/SSM), 배포.
- 실제 dev·운영 DB 조회나 파기. 테스트는 Testcontainers PostGIS만 사용한다.
- 무관한 기존 테스트 리팩터링, CI workflow 변경.

## 3. Source requirements

| Source | Requirement / acceptance criterion | Scenario |
| --- | --- | --- |
| Issue #395 범위 표 | presence `expires_at <= now` 행 삭제, 만료 글 원점 NULL·메타데이터 보존 | UNIT-001~003, INT-001~004 |
| Issue #395 완료 조건 | 만료 전 행 보존, 수신을 끈 사용자 행도 삭제 | INT-001 |
| Issue #395 완료 조건 | 원점 파기 후 멱등 재생·거리 표시 불변 | INT-005, INT-006, INT-007 |
| Issue #395 완료 조건 / TASK 결정 | 파기 sweep이 꺼진 위치 수집 환경 기동 거부(local·test 제외) | UNIT-007, INT-010 |
| TASK 결정 | `PT1M`, batch 500, 최대 20 batch, `SKIP LOCKED`, dev 활성화 | UNIT-005, UNIT-006, UNIT-008, INT-003, INT-008, INT-011 |
| 신고서 4.4 / 사용자 요청 | 최대 잔존 시간 보고 | PERF-001, 보고서 |
| ADR-0009 D7 | 원점 NULL audience 복원 허용 | INT-002, INT-005 |
| ADR-0001 | Flyway 이력 불변, 새 버전만 추가 | INT-009 |

### 관찰한 코드

- `DirectionMatchingWorker`는 `isEligibleForMatching`(내부에서 `canMatchAt`)을 `loadPreciseAudience`보다 먼저 호출한다.
  만료 글은 원점을 읽기 전에 `PermanentMatchingException("post is not eligible for matching")`로 끝난다.
- `DirectionPostService.replayIfExists`와 `restoreOrValidateFingerprint`는 scheme, segment, 거리 범위, 본문, 미디어만 쓴다.
- `InboxQuerySql`, `PostAnswerQuerySql`의 거리는 `post_recipient.distance_m`에서 나온다.
- `ActiveUserPresenceSql.UPSERT_IF_NEWER`는 `location_at`이 더 새로울 때만 갱신한다. 행이 지워진 뒤에는 INSERT로 들어간다.
- `active_user_presence_expiry_idx`는 `receive_allowed = TRUE` 부분 인덱스라 수신을 끈 행을 담지 않는다.
- `qello.worker.scheduling.enabled` 기본값은 `false`, `test` 프로필은 위치 수집 게이트를 켠다.
- `DevProfileBootIntegrationTest`는 dev 프로필 context에서 sweep adapter가 없음을 단정한다. dev에서 파기 sweep을 켜면 이 기대가 바뀐다.
  이 클래스는 `@DirtiesContext(AFTER_CLASS)`라 다른 테스트 클래스로 scheduler가 새지 않는다.
- V38 추가로 최신 버전 37을 단정하는 `FlywayMigrationContractTest`(2곳), `CoordinateMigrationIntegrationTest`(INT-001의 실행 수 37),
  `NotificationPreferenceMigrationIntegrationTest`(V25~V37 13개)가 stale해진다.

### 테스트 계획의 사람 결정 항목

| ID | 항목·선택지 | 추천 | 이유 |
| --- | --- | --- | --- |
| D1 | 통합 테스트 구동: 실제 scheduler tick 대기 / worker·adapter를 고정 `at`으로 직접 호출 | 직접 호출. scheduler 등록은 bean 존재와 `@Scheduled` 설정값으로 확인 | 시간 대기 없이 결정적이다. 저장소 테스트 규칙의 `Thread.sleep` polling 금지와도 맞다. |
| D2 | 기존 테스트 수정 범위 | §9의 4개 파일, 적힌 범위만 | V38과 dev 활성화로 stale해지는 기대만 바꾼다. 검증 삭제·skip은 하지 않는다. |
| D3 | 실행 시간 측정: 일반 integrationTest 안에서 / 기존 `performanceTest` 태그로 별도 | `performanceTest` 태그로 별도 1회. 결과는 보고서의 참고값 | 일반 CI 시간을 늘리지 않는다. 판정 기준이 아니라 잔존 시간 계산 근거로 쓴다. |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 경계 비교 오류(`<` vs `<=`, 다른 시각 컬럼 사용) | 보관 기간 초과 또는 유효 위치 삭제 | 중 | P0 | INT-001, INT-002 경계 행 |
| 수신을 끈 사용자 행 누락(부분 인덱스·조건 복사) | 좌표 무기한 보관 | 중 | P0 | INT-001 |
| 원점 파기 범위 오류(만료 전 글, 다른 컬럼까지 NULL) | 매칭 실패, 멱등 재생 실패 | 중 | P0 | INT-002, INT-005 |
| 위치 갱신과 파기 경합으로 새 위치 삭제 | 사용자가 갱신 직후 후보에서 빠짐 | 낮음 | P0 | INT-008 |
| batch 한 번만 처리해 backlog 잔존 | 최대 잔존 시간 보장 실패 | 중 | P0 | UNIT-001, INT-003 |
| 한 대상 실패가 다른 대상 파기를 막음 | 원점 또는 presence 잔존 | 낮음 | P1 | UNIT-003 |
| 운영에서 scheduling이나 파기 sweep을 끈 채 수집 | 파기 정책 미이행 | 중 | P0 | UNIT-007, INT-010 |
| 다중 인스턴스 동시 실행 deadlock·중복 처리 | sweep 실패, 지표 왜곡 | 낮음 | P1 | INT-008 |
| 로그에 좌표·암호문 노출 | 개인위치정보 유출 | 낮음 | P0 | UNIT-004 |
| V38 번호 충돌(다른 세션 migration) | 기동 실패 | 중 | P1 | INT-009, rebase 시 재확인 |
| dev scheduler가 다른 테스트 데이터를 지움 | flaky 테스트 | 낮음 | P1 | INT-011과 `@DirtiesContext` 유지 확인 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| UNIT-001 | repository stub이 presence 500, 500, 120건과 원점 500, 3건을 차례로 반환 | `processBatch(limit 500, maxBatches 20, at)` | presence 3회, 원점 2회 호출 후 멈춘다. 결과는 presence 1,120, 원점 503, `capped=false` | P0 | E1 |
| UNIT-002 | 두 stub 모두 매번 500건 반환 | `maxBatches 2`로 실행 | 각각 2회만 호출하고 `capped=true`. WARN 요약 한 줄 | P0 | E1 |
| UNIT-003 | presence 삭제가 `DataAccessException`을 던짐 | 실행 | 원점 파기는 계속 수행된다. presence `failed=true`, 원점 결과 정상. 예외는 첫 실패 하나만 로그에 붙인다 | P1 | E1 |
| UNIT-004 | 실패 예외 메시지에 위도·경도 문자열을 넣은 stub | 실행 후 로그 캡처 | 요약 로그에 좌표 값, 암호문 hex, key가 없다. 개수와 대상 이름만 있다 | P0 | E1 |
| UNIT-005 | `BatchCommand(limit ≤ 0)` 또는 `maxBatches ≤ 0`, `command == null`, `at == null` | 생성·실행 | 잘못된 값은 `DirectionException`. `at == null`이면 주입된 `Clock` 시각을 두 대상에 같게 넘긴다 | P1 | E1 |
| UNIT-006 | adapter에 worker stub과 `WorkerMetrics`(SimpleMeterRegistry) | `runOnce()` 성공 / worker 예외 | 성공 시 `coordinate_purge_sweep`의 scanned·purged·failed 기록. 예외 시 `BATCH_FAILED` 1 기록 후 재던짐 | P1 | E2 |
| UNIT-007 | `ApplicationContextRunner`로 프로필·속성 조합 | context 시작 | 수집 on + 프로필 없음 또는 `dev` + (전역 scheduling off 또는 purge off)면 시작 실패, 메시지에 필요한 속성 이름만 있다. 수집 off, `local`·`test` 프로필, 둘 다 on이면 성공 | P0 | E2 |
| UNIT-008 | `WorkerSchedulingProperties`에 `coordinatePurgeSweep` 설정 | enabled이면서 fixedDelay 없음·0, batchSize ≤ 0, maxBatches ≤ 0 / disabled | enabled일 때만 각 오류를 던지고, disabled면 검증하지 않는다. 전역·개별 flag가 모두 true일 때만 adapter bean이 생긴다 | P1 | E2 |
| UNIT-009 | `application.yml`, `application-dev.yml` 원문 | YAML 파싱 | 기본 파일은 `coordinate-purge-sweep`이 enabled, `PT1M`, 500, 20. dev는 전역 scheduling과 purge가 켜져 있다 | P1 | E2 |

## 6. Integration scenarios

모두 `@ActiveProfiles("test")`, `PostgisContainerIntegrationTestSupport`, 실제 V1~V38 스키마를 쓴다.
좌표는 `CoordinateProtector`로 만든 암호문이며 합성 값만 쓴다.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| INT-001 | `JdbcCoordinatePurgeRepository`, presence 테이블 | 고정 `at` 기준 `expires_at` = at−1s, at, at+1s 행을 `receive_allowed` TRUE·FALSE로 각각 저장(6행) | presence 파기 1회 | at−1s, at 4행 삭제, at+1s 2행 남음. 남은 행은 복호화 결과가 저장값과 같다 | 사용자·presence 삭제 |
| INT-002 | repository, `post_audience`·`direction_post` | `expires_at` = at−1s, at, at+1s 글을 MATCHING·ACTIVE·EXPIRED·MATCH_FAILED 상태로 저장, 원점 암호문과 `origin_cell_id` 포함 | 원점 파기 1회 | 만료(≤ at) 글만 원점 NULL. scheme, segment, 중심·폭, 거리 범위, `origin_cell_id`, `snapshotted_at`은 그대로. 만료 전 글은 `findByPostId`로 원점이 복원된다 | 글·사용자 삭제 |
| INT-003 | `CoordinatePurgeSweepWorker` | 만료 presence 1,201행, 만료 원점 1,201행 | (a) limit 500, maxBatches 20 (b) limit 500, maxBatches 2 후 한 번 더 | (a) 한 번에 모두 처리, `capped=false` (b) 1회차 1,000건과 `capped=true`, 2회차 201건 | 일괄 삭제 |
| INT-004 | worker | INT-001과 같은 데이터 | 같은 `at`으로 두 번 실행 | 2회차 처리 0건, 예외 없음, 남은 행 불변 | 동일 |
| INT-005 | `DirectionPostService.replayIfExists`, 원점 파기 | 멱등키로 제출한 글(원점 암호문 있음, fingerprint 저장)과 fingerprint가 NULL인 과거 글 각각 | 글 만료 후 원점 파기 → 같은 요청으로 replay | 두 경우 모두 같은 post id와 audience(원점 NULL)를 반환하고 새 글·새 매칭 이벤트가 없다. 다른 본문이면 기존과 같이 `IDEMPOTENCY_KEY_REUSED` | 글·outbox 삭제 |
| INT-006 | `JdbcInboxQueryRepository`, `JdbcPostAnswerQueryRepository` | 수신자·답변이 있는 글, `post_recipient.distance_m` 원거리·근거리 각각 | 파기 전 조회 → 만료 후 원점 파기 → 같은 조회 | 거리·`distance_band`·방향 표시가 파기 전과 같다 | 글·수신·답변 삭제 |
| INT-007 | `DirectionMatchingWorker` | MATCHING·PASSED 상태로 만료된 글, 원점 파기 완료, 매칭 outbox 이벤트 | worker 처리 | 원점 누락 오류가 아니라 기존과 같은 "not eligible" 영구 실패 경로로 끝난다. 수신자 0명 | outbox·글 삭제 |
| INT-008 | worker 2개, presence UPSERT | (a) 만료 행 1,000개 (b) 만료 presence 1행 | (a) 두 스레드가 같은 `at`으로 동시 실행(`CountDownLatch` 동시 시작) (b) 파기 트랜잭션이 대상 행을 잠근 상태에서 같은 사용자의 새 위치 `saveIfNewer` 시작, 파기 commit 후 진행 / 반대 순서로 새 위치 commit 후 파기 | (a) 합계 1,000건, deadlock·예외 없음 (b) 두 순서 모두 새 `expires_at`의 행이 남는다 | 동일 |
| INT-009 | Flyway | 빈 DB | V38까지 migrate, validate, 재실행 | V38 1회 성공. `pg_indexes`에 presence `expires_at` 전체 인덱스와 `post_audience(post_id) WHERE origin_position_ciphertext IS NOT NULL` 부분 인덱스. V1~V37 checksum 불변 | 별도 DB |
| INT-010 | Spring Boot 기동 | 프로필 없음, 수집 on, 신고 참조 fixture, 합성 좌표 key, 전역 scheduling on + purge off | `SpringApplication.run` | 기동 실패, 원인 메시지에 필요한 속성 이름. purge on으로 바꾸면 기동 성공하고 `CoordinatePurgeSweepScheduledAdapter` bean 1개 | context 닫기 |
| INT-011 | dev 프로필 context(`DevProfileBootIntegrationTest` 확장) | 기존 fixture | context 시작 | `CoordinatePurgeSweepScheduledAdapter` 1개, fixed-delay `PT1M` 등록. 기존 비활성 sweep 기대는 유지 | 기존 `@DirtiesContext` |

### 성능

| Scenario ID | Setup | Action | Record |
| --- | --- | --- | --- |
| PERF-001 | `performanceTest`, 만료 presence 10,000행 + 만료 전 10,000행, 만료 원점 10,000건 + 만료 전 10,000건 | worker 1회(limit 500, maxBatches 20)를 5번 반복(매번 재시드) | 실행 시간 중앙값·최대, batch 수. 보고서에 머신 사양과 함께 참고값으로 기록. 판정 기준이 아니다 |

## 7. Cross-cutting scenarios

### Database and transactions

- 각 batch는 독립 트랜잭션이다. batch 하나가 실패해도 앞선 batch의 삭제는 되돌리지 않는다(UNIT-003, INT-003).
- 외부 DELETE·UPDATE에도 만료 조건을 다시 건다. 잠금 대기 뒤 갱신된 행을 지우지 않는다(INT-008b).

### Concurrency and idempotency

- `FOR UPDATE SKIP LOCKED`로 여러 인스턴스가 같은 행을 중복 처리하지 않는다(INT-008a).
- 재실행은 아무것도 바꾸지 않는다(INT-004). 원점 파기 후 멱등 재생 불변(INT-005).
- 동시성 테스트는 `CountDownLatch`/`CyclicBarrier`와 트랜잭션 경계로 순서를 만든다. `Thread.sleep` polling을 쓰지 않는다.

### External APIs

- 없음. 파기는 DB만 다룬다.

### Failure recovery and reconciliation

- 실패한 행은 다음 실행에서 다시 대상이 된다. 별도 보정 작업이 필요 없다(UNIT-003, INT-004).
- `capped=true`면 WARN을 남기고 다음 실행이 이어서 처리한다(UNIT-002, INT-003b).

## 8. Test data and isolation

- Fixtures: `CoordinateEncryptionTestFixture.user`·`post`, 합성 좌표(예: 37.0, 127.0 근처), test 프로필 fixture key.
- Database isolation: 공유 PostGIS 컨테이너, 테스트 클래스 시작 시 초기화. migration 시나리오(INT-009)는 별도 DB.
- Clock/randomness: worker에 고정 `at`을 넘긴다. 단위 테스트는 `Clock.fixed`.
- External API doubles: 없음.
- Cleanup: 각 테스트가 만든 글·수신·답변·outbox·presence·사용자를 FK 역순으로 지운다.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | E1 | 신규 `src/test/java/com/dnd/qello/direction/sweep/CoordinatePurgeSweepWorkerTest.java` | UNIT-001~005 | `./gradlew test --tests '*CoordinatePurgeSweepWorkerTest'` |
| 2 | E2 | 신규 `src/test/java/com/dnd/qello/scheduling/adapter/CoordinatePurgeSweepScheduledAdapterTest.java`, `src/test/java/com/dnd/qello/direction/gate/CoordinatePurgeRequirementTest.java`, `src/test/java/com/dnd/qello/direction/gate/CoordinatePurgeConfigurationFilesTest.java`. 수정 `src/test/java/com/dnd/qello/scheduling/WorkerSchedulingConfigurationTest.java`(coordinatePurgeSweep 검증·bean 조건 추가만) | UNIT-006~009 | `./gradlew test --tests '*CoordinatePurge*' --tests '*WorkerSchedulingConfigurationTest'` |
| 3 | E3 | 신규 `src/integrationTest/java/com/dnd/qello/CoordinatePurgeSweepIntegrationTest.java`, `CoordinatePurgeConcurrencyIntegrationTest.java`, `CoordinatePurgeBehaviorIntegrationTest.java`(INT-005~007), `CoordinatePurgeBootIntegrationTest.java`(INT-010), `CoordinatePurgePerformanceIntegrationTest.java`(`@Tag("performance")`) | INT-001~008, INT-010, PERF-001 | `./gradlew integrationTest --tests '*CoordinatePurge*'`, `./gradlew performanceTest --tests '*CoordinatePurgePerformance*'` |
| 4 | E3 | 수정(기재 범위만) `src/test/java/com/dnd/qello/FlywayMigrationContractTest.java`: 기대 목록에 V38 추가, 최신 버전 37→38. `src/integrationTest/java/com/dnd/qello/CoordinateMigrationIntegrationTest.java`: INT-001을 V37 target으로 고정(V37 단독 검증 유지). `src/integrationTest/java/com/dnd/qello/NotificationPreferenceMigrationIntegrationTest.java`: V25~V38 13→14와 설명. `src/integrationTest/java/com/dnd/qello/DevProfileBootIntegrationTest.java`: 파기 adapter 존재·주기 단정 추가. 신규 `src/integrationTest/java/com/dnd/qello/CoordinatePurgeMigrationIntegrationTest.java` | INT-009, INT-011 | `./gradlew test integrationTest` |
| 5 | E3 | `docs/reports/tests/gh-395-TEST-PLAN-GH-395-COORDINATE-PURGE.md` | 전체 | `./harness pr-ready --project-tests` |

기존 테스트의 검증 삭제, skip, suppression, 기대값 완화는 하지 않는다. 위 범위를 넘는 수정이 필요하면 멈추고 보고한다.

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] PERF-001 측정값과 최대 잔존 시간 계산을 보고서에 기록
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성

## 11. Human approval

- Reviewer: 사용자(세션 채팅)
- Decision: APPROVED. D1 직접 호출, D2 §9의 4개 기존 파일 기재 범위만 수정, D3 `performanceTest` 별도 1회 측정
- Approved at: 2026-12-04
