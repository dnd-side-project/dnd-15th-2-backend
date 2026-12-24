# Test Plan: TEST-PLAN-GH-439-DEV-MODERATION

> Created at: `2026-12-24T13:22:53+09:00`
> GitHub Issue: `#439`
> Status: Approved — 2026-12-24T13:32:14+09:00 Byuntil (개정 1)
> 개정 1 — 늦은 ALLOW도 만료 전 전달되도록 dev 매칭 재시도 예산을 늘리고, 만료·넘김 뒤 수신 슬롯을 돌려주는 두 sweep을 추가한다. 시험 문구는 `차단시험`, 실제 예약 시험은 질문 한 건으로 줄인다.

## 1. 목적과 경계

#439의 503에는 두 관문이 있다. 승격된 release가 없으면 본문 있는 질문은 저장되지 않는다(`FLT-DOM-006`). 승격만 하고 실행 워커를 끄면 저장은 되지만 전달되지 않는다. **합격은 HTTP 접수 성공이 아니라 수신함·답변·공감 알림까지 실제로 생기는 것**이다. 차단 질문은 반대로 수신함에 한 건도 없어야 한다.

`TASK.md`에서 승인한 것은 dev 전용 무통신 규칙 판정이다. 운영 설정·다섯 확인 항목·외부 판정 배선의 동작·닉네임 no-op은 바꾸지 않는다. 이하 새 이름·수치·조립 방법은 개정 1에서 승인되었다. API, DB 스키마, 인프라, 이미지 판정, 실기기 푸시 수신은 변경 대상이 아니다. 마이그레이션이나 인프라 변경이 필요하다는 증거가 나오면 구현을 멈추고 별도 승인을 받는다.

## 2. 어디를 바꿀 것인가

현재 `AnswerModerationExecutionConfig`의 모든 빈은 production 플래그에 묶여 있다. 공급자도 빈이 아니라 pipeline 생성 안에서 `new` 한다. 접수는 별도 `AnswerModerationIntakeConfig`이고 job에 접수 당시 release가 고정된다. 따라서 공급자 하나를 `@Primary`로 덮거나 스케줄만 켜서는 안 된다.

| 선택 | 장점 | 비용·판정 |
| --- | --- | --- |
| dev에 worker 이하를 통째로 복제 | 운영 조립에 손대지 않음 | retry·lease·수동 검토가 두 벌이 되어 제외 |
| 실행 executor·worker·retry·우선순위 빈만 두 모드 공통으로 열고 pipeline 조립만 분리 | 같은 worker가 같은 job과 outbox를 소비 | **추천.** 기존 운영 RestClient·pipeline은 production 전용 그대로. dev 전용 설정에서 같은 타입의 pipeline 하나만 공급. 새 worker·포트·외부 키 없음 |
| 새 `filtering/rulesets/<ref>.rules`에서 차단하고 공급자는 비매칭만 허용 | `ruleId=term`과 기존 구분자 접기 재사용 | 로컬 적중은 공급자 전 단락되어 `actual_model=null`. 잘못된 snapshot도 그 단계 전 검사해야 함. 이 계약에는 비추천 |
| 시험 문구 하나를 dev `ModerationProviderClient`에서 판정 | ALLOW/BLOCK 모두 실제 dev 모델 표식이 남음 | **추천.** dev pipeline 안의 작은 구현으로 한정. 운영 `local-rules-v1.rules`와 `loadDefault()`는 수정하지 않음 |

제안 release 튜플: `normalization-v1 / dev-provider-rules-v1 / dev-flagged-v1 / dev-rule-model-v1` (순서: normalization, local rules, category mapping, model). dev rules ref는 파일 경로가 아니라 공급자 안의 규칙 버전이다. dev 로컬 단계는 자기 ref만 받아 `noMatch`, 나머지는 예외다. 공급자는 정확한 snapshot만 받고 `UnicodeTextNormalizer`로 정규화된 본문에 **`차단시험`이 연속해서 포함되면 BLOCK**한다. `차단 시험`은 가운데 공백이 남으므로 ALLOW다. dev 정책 단계도 mapping ref를 확인한 뒤 기존 `FlaggedCategoryPolicyEngine`으로 판정한다. release 등록 때만이 아니라 매 job에서 검사한다. 틀린 ref/snapshot은 decision을 남기지 않고 기존 재시도→수동 검토 경로로 간다. 정상 두 결과에는 모두 `filter_decision.requested_release_id`와 `actual_model=dev-rule-model-v1`이 남는다. 규칙 변경 시 버전과 release를 새로 만든다.

## 3. 기동 게이트와 워커 fixture

`qello.filtering.dev-rule.enabled` 기본 OFF, `application-dev.yml`에서만 ON을 제안한다. 플래그가 true이면 **활성 프로필 집합이 정확히 `{dev}`이고 production.enabled=false**일 때만 기동한다. `acceptsProfiles("dev")`나 `@Profile("dev")`만으로 검사하지 않는다. 금지 프로필에서도 검증 빈이 사라지지 않아야 한다. 기본 프로필을 활성 목록 대신 쓰지 않는다. local·test 단독도 불허하고 통합 시험만 격리된 dev 컨텍스트로 실행한다.

| dev 전용 설정 접두사 | 제안값 (운영 기본값 아님) |
| --- | --- |
| `qello.worker.scheduling` | `enabled=true`, `pool-size=5` 유지. `answer-moderation.enabled`는 `${qello.filtering.dev-rule.enabled}`와 연결해 한 번에 끈다 |
| 위 `direction-matching` | `fixed-delay=PT5S` 유지. 이 워커만 `retry.base-delay=PT5S`, `retry.max-delay=PT1M`, `retry.max-attempts=10000`. 판정 자체의 시도 횟수는 늘리지 않는다 |
| 위 `recipient-expiration-sweep` / `skip-confirmation-sweep` | 각각 `enabled=true`, `fixed-delay=PT5S`, `batch-size=20`. 판정 OFF여도 켠다. `account-withdrawal-sweep`은 계속 OFF |
| 위 `answer-moderation.execution` / `.verdict` | 각각 `fixed-delay=PT5S`, `batch-size=3`, `lease-duration=PT1M` |
| 위 `answer-moderation.deadline` | `fixed-delay=PT5S`, `batch-size=10`. 스캔이므로 lease 없음 |
| `qello.filtering.answer-moderation` | 기존 `deadline-window=PT5M`; `executor-pool-size=1`, `pipeline-timeout=PT5S`, `gate-defer-delay=PT2S`. 실행 배치 3건의 timeout 합 15초보다 lease가 길다 |
| 위 `retry-gate` (기본값 없음) | `degrade-threshold=3`, `min-limit=1`, `ramp-step=1`, `recovery-streak=3`, `healthy-limit=10` |
| 위 `retry-policy` (기본값 없음) | `fast-backoff-base=PT1S`, `fast-backoff-max=PT30S`, `slow-backoff-base=PT30S`, `slow-backoff-max=PT10M`, `max-attempts=5`, `max-retry-lifetime=P1D` |
| 위 `manual-review-priority` (기본값 없음) | `high-band-report-signal-threshold=3`, `aging-threshold=PT1H`, `policy-version=dev-v1` |

**매칭 예산의 근거.** `DirectionMatchingWorker`는 `PENDING`/`REVIEW_HELD`에서 `RetryableMatchingException`을 던진다. claim으로 늘어난 `attempt_count`가 `maxAttempts` 이상이면 `OutboxRetryPolicy`가 이벤트를 `DEAD`로 끝낸다. 기존 5회면 첫 claim 뒤 최단 약 20초, 네 backoff 상한 합도 5+10+20+40=75초다(예약 지연·실행 시간 제외). `passModeration`은 이벤트를 재발행하지 않는다.

dev 매칭 스케줄러 **한 인스턴스, 수동 병행 소비 없음**을 가정한다. jitter가 최소 1ms여도 한 이벤트의 재시도 간격은 fixed-delay 5초 이상이다. 첫 claim을 즉시 해도 TTL 12시간(43,200초) 안에 최대 8,640회, 만료 경계 claim까지 8,641회다. **10,000회**면 1,359회 여유가 있다. DB가 정상이면 만료 경계 이후 첫 claim은 판정 대기보다 만료를 먼저 검사해 `EXPIRED`/이벤트 `PROCESSED`로 끝난다. 여러 인스턴스가 동시에 소비하면 이 계산이 성립하지 않으므로 dev 인수에서 소비자 수를 확인한다.

`outbox_event.attempt_count`는 `INTEGER NOT NULL DEFAULT 0`, 제약은 `>= 0`(V1), 표현 상한은 2,147,483,647이다. Java 정책은 양수 `int`다. 스키마 변경은 없다. **비용:** 처리 중 `DataAccessException`도 같은 예산을 써 DB 장애가 오래가면 재시도·부하가 늘고 DEAD 탐지가 늦어진다. 영구 오류는 즉시 DEAD다. 대기와 실제 실패를 worker에서 분리하는 변경은 운영에도 영향을 주므로 별도 후속 이슈 후보로 남긴다.

예약 작업은 기존 7개에서 **판정 ON 12개, 판정 OFF 9개**, 전역 OFF 0개다. scheduler 풀 5와 DB 풀은 바꾸지 않는다. INT-005는 실제 예약으로 질문 한 건이 전달되는지만 약 1분 안에 본다. 개발 서버의 체감 지연은 사용자가 인수할 때 확인한다.

## 4. 사용자 흐름: 합격 오라클

합성 발신자와 위치 동의·수신 허용·유효 presence가 있는 수신자 한 명을 준비한다. 판정 전에도 매칭 요청 **자체는 있어야** 한다. 금지하는 것은 확정·전달이다.

| 단계 | 상태와 같은 단계의 outbox | 사용자에게 보이는 결과 |
| --- | --- | --- |
| 본문 질문 발송 | `MATCHING/PENDING`, audience, `AUTOMATED` job, `MODERATION_EXECUTION_REQUESTED`와 `RECIPIENT_MATCH_REQUESTED` 각 1. 판정 전 매칭 실행 | 수신자·슬롯·수신 알림 0 |
| 질문 ALLOW | 실행→`RESOLVED`와 `MODERATION_VERDICT_READY`→verdict 소비 후 `PASSED`→매칭 후 `ACTIVE`, `RECIPIENTS_CONFIRMED` 1 | `post_recipient` 1, 슬롯 +1, fan-out 뒤 수신자에게 `DIRECTION_POST_RECEIVED` 1 |
| 질문 BLOCK **P0** | 같은 실행/판정 경로, `MATCHING/REJECTED`. 매칭 이벤트는 `PROCESSED`, 확정 이벤트 0 | 반복 매칭·fan-out 후에도 수신함·슬롯·수신 알림 0. 답변 단계 없음 |
| 수신자가 답변 제출 | `SAFETY_CHECKING`, 별도 ANSWER job·실행 요청 1, 아직 슬롯 유지 | 공개 목록·답변 알림 없음 |
| 답변 ALLOW | 실행·판정 이벤트 후 `PUBLISHED`, recipient `ANSWERED`, 슬롯 −1, `ANSWER_PUBLISHED` 1 | fan-out 후 질문자에게 `ANSWER_RECEIVED` 1 |
| 답변 BLOCK | `REJECTED`, recipient·슬롯 그대로. `ANSWER_PUBLISHED` 0 | 공개 목록·답변 알림 0, 새 키 재제출 가능 |
| 질문자가 공개 답변에 공감 | `answer_reaction`과 `ANSWER_REACTED` 각 1. 같은 PUT 반복 후 fan-out 재실행 | 답변자에게 `ANSWER_REACTED` 1. 실제 FCM 전송은 합격 근거가 아님 |

사진: 본문+사진 질문은 본문만 판정한다. 사진만 있는 질문은 현재 job 없이 `PASSED`로 매칭된다. 이는 이미지 안전 판정이 아니다. 답변은 본문 필수라 사진 단독은 거절하고, 본문+사진은 본문 판정 후 공개한다. 유효한 본인 READY 첨부 최대 한 개 조건은 유지하며 타인/미준비 첨부는 부분 저장 없이 실패해야 한다. 텍스트 차단을 사진으로 우회하지 못하는지도 본다. 실제 이미지 안전 확인은 #355에 남긴다.

## 5. 멈춘 질문을 판별하는 방법

아래는 dev 읽기 전용 집계다. 가능하면 합성 시험 전후 건수 차이를 비교한다. join에만 내부 키를 쓰며 본문·payload·식별자·사유 원문은 출력하지 않는다.

```sql
SELECT count(*) AS promoted FROM filter_release WHERE status = 'PROMOTED';
SELECT p.status, p.moderation_status, j.status AS job_status,
       j.logical_attempt_count, (j.deadline_at <= CURRENT_TIMESTAMP) AS overdue,
       count(*) AS jobs
FROM direction_post p JOIN filter_job j
  ON j.target_type = 'DIRECTION_POST' AND j.target_id = p.id
GROUP BY 1,2,3,4,5 ORDER BY 1,2,3,4,5;
SELECT event_type, status, count(*) FROM outbox_event
WHERE event_type IN ('MODERATION_EXECUTION_REQUESTED','MODERATION_VERDICT_READY',
 'MODERATION_DEADLINE_ELAPSED','RECIPIENT_MATCH_REQUESTED','RECIPIENTS_CONFIRMED',
 'ANSWER_PUBLISHED','ANSWER_REACTED') GROUP BY 1,2 ORDER BY 1,2;
SELECT count(*) AS direction_post_cases FROM manual_review_case
WHERE target_type = 'DIRECTION_POST';
SELECT count(DISTINCT p.id) AS passed_but_matching_dead
FROM direction_post p JOIN outbox_event e
  ON e.aggregate_type = 'DIRECTION_POST' AND e.aggregate_id = p.id
WHERE p.status = 'MATCHING' AND p.moderation_status = 'PASSED'
  AND e.event_type = 'RECIPIENT_MATCH_REQUESTED' AND e.status = 'DEAD';
```

| 관측 | 질문 상태 | 다음 행동 |
| --- | --- | --- |
| 승격 0, 본문 제출 503 | 질문·audience·job·첨부·outbox 증가 모두 0 | 운영자 절차 후 원래 요청 재시도 |
| 실행 요청 미처리 또는 verdict 미소비 | `MATCHING/PENDING`; 전자는 AUTOMATED, 후자는 이미 RESOLVED일 수 있음 | 세 adapter 등록과 해당 이벤트 소비를 구분해 확인 |
| 실행 실패, 자동 재시도 | `MATCHING/PENDING`(기한 신호 반영 전), AUTOMATED. 실제 시도 수와 실패 이벤트 확인 | 다음 예약/lease 및 release 짝 확인. 게이트 보류는 실제 시도 수를 올리지 않음 |
| retry 소진, 수동 case 생성 | `RETRY_EXHAUSTED` 경유 `MANUAL_REVIEW_REQUIRED`; 그 자체로 질문은 PENDING | 담당 운영자가 case를 검토. 임의 재전송·DB 상태 변경 금지 |
| 판정 기한 초과 | 시계만 지나서는 불변. deadline 신호 소비 후 `MATCHING/REVIEW_HELD`, 전달 0. retry budget은 초기화되지 않음 | 이후 ALLOW도 질문 TTL 안이고 매칭 이벤트가 살아 있어야 전달된다. 질문 만료 뒤에는 재개하지 않음 |
| `MATCHING/PASSED`인데 매칭 이벤트 `DEAD` | 판정 완료, 수신자 0. 판정 재실행이나 재기동으로는 전달되지 않음 | 위 집계와 dev retry 설정을 확인. 설정 변경은 기존 DEAD를 살리지 않는다. 사용자에게 보고하고 새 합성 질문으로 확인한다. DB 직접 재큐잉 금지 |

## 6. 운영자 절차와 되돌리기 (문서 제안: `docs/filtering-dev-moderation.md`)

1. dev 전용 DB인지, 이전 PROMOTED가 있는지 확인한다. `GET /admin/csrf` 응답의 `headerName`과 `token`을 같은 쿠키 세션의 POST에 사용한다. `/admin/login`과 OTP, 필요한 초기 비밀번호 변경을 완료한 **ROLE_OPERATOR** 세션만 쓴다. 세션 교체 후 CSRF를 다시 받는다. 쿠키나 값을 복사해 기록하지 않는다.
2. 기준 경로 `/admin/filtering/releases`에 GET으로 목록 확인. 같은 튜플이 없을 때만 POST로 `normalizationRef`, `localRulesetRef`, `categoryMappingRef`, `modelSnapshot`을 §2 값으로 보낸다. 201 `CANDIDATE`. 자동 등록·자동 승격·DB seed는 금지한다.
3. 후보에 대해 `POST /{releaseId}/offline-evaluation` → `/shadow` → `/canary` → `/promote` (모두 기준 경로 아래 같은 release). 각 POST에 `reasonCode`(1~30자), `reasonText`(1~500자)로 **실제 확인 근거**를 보낸다. 각각 `OFFLINE_EVALUATED → SHADOW → CANARY → PROMOTED` 확인. 단계 표시는 평가 통과 증거 자체가 아니다. 합성 허용·차단 결과와 승인 근거 없이 다음 단계로 넘어가지 않는다.
4. 응답 유실·중단 시 GET 목록/`/{releaseId}`로 튜플과 현재 상태 확인 후 다음 단계만 수행한다. 둘 이상 구분되지 않으면 중지한다. 이미 PROMOTED이면 재호출하지 않는다. 잘못된 순서 409, 미인증·권한 부족·CSRF 누락은 상태 전이 0을 시험한다.
5. **배포 먼저가 추천**이다. 승격 전에는 무승격 503이 정상이며 기동 실패나 자동 ALLOW가 아니다. 기존 다른 release가 있으면 그 job은 짝 불일치로 보류한다. 반대로 승격 먼저면 구버전 dev는 접수만 하고 멈출 수 있다. 두 순서 모두 텍스트 미전달은 안전하지만 무중단을 보장하지 않는다. 합성 트래픽만 열고 다른 모드 소비자가 같은 DB를 읽지 않는지 확인한다. 병합 자동 배포와 운영자 승격은 별개 승인이다.
6. 배포·승격 담당은 사용자다. 최초 승격 뒤 문제가 생기면 **발송 시험을 중지하고 dev 판정을 끈다.** 재시작 뒤 판정 adapter 3개가 없고 두 sweep을 포함한 9개 예약이 유지되는지 본다. 진행 중 커밋은 남고 미완료 claim은 lease 뒤 재수집 대상이다. OFF 동안 미처리 판정 이벤트는 보존되고 새 기한 신호는 발행되지 않는다. 매칭은 계속되지만 PENDING/REVIEW_HELD는 미전달이다. PASSED여도 매칭 이벤트가 DEAD면 전달되지 않으며, 살아 있고 만료 전이어야 매칭 가능하다. 승격이 남으면 새 본문도 접수될 수 있어 OFF는 접수 차단이 아니다.
7. 이전 정상 release가 `ROLLED_BACK`일 때만 **그 이전 release**의 `/{releaseId}/rollback`에 같은 사유 필드로 POST한다. 현재 것은 내려가고 이전 것이 다시 PROMOTED가 된다. 최초 승격이면 ‘승격 없음’으로 되돌리는 API가 없다. 삭제하지 말고 OFF와 발송 중지를 유지한다. 어느 경우든 기존 job의 release는 바뀌지 않는다. 호환되는 모드로 재개하거나 승인된 수동 검토로 처리하고, 늦은 이벤트의 중복 전달이 없는지 확인한다.

## 7. 실행 시나리오

ID 접두사는 `TEST-PLAN-GH-439-DEV-MODERATION-`이다. §4의 각 행은 독립적인 기대값이다. P0는 한 건이라도 어긋나면 병합 금지다.

| ID / 위험 | 준비 → 실행 | 합격 증거 |
| --- | --- | --- |
| UNIT-001 P0 운영 노출 | dev ON에서 `dev`, `prod`, `local`, `test`, 미지 프로필, 활성 없음(기본 dev 포함), `dev+prod/local/test/미지` 양 순서, 양 모드 동시 ON으로 context 시작 | dev 단독·production OFF만 성공. 나머지는 명시적 구성 오류로 기동 실패. 양 모드 시험은 운영 필수값도 채워 우연한 실패 배제 |
| UNIT-002 P0 운영 회귀·외부 호출 | 두 모드 OFF / production만 ON / dev만 ON 비교. production 다섯 근거를 하나씩 제거 | OFF는 기존 동작. 운영은 DPA·처리 국가·보관·콘텐츠 안전·비밀 관리 각각 누락 시 실패. 운영 키 검증 유지. dev는 키 없이 실행 빈 하나, OpenAI 클라이언트 없음, 닉네임 no-op. `FilteringProductionGateTest`와 기존 배선 시험 재사용 |
| UNIT-003 P0 판정 오인 | 올바른 튜플로 `앞차단시험뒤`, `차단 시험`, 일반 본문, 정규화 후 문구가 되는 입력을 판정. 이어 model/ref 각각 단독 및 동시 불일치에 일반/차단 본문 모두 입력 | 차례로 BLOCK·ALLOW·ALLOW·BLOCK, actualModel 일치. 틀린 짝은 예외, decision 저장 0. 기존 운영 ruleset은 dev 문구를 로드하지 않음 |
| UNIT-004 P1 설정 누락 | dev 설정 바인딩, 필수 retry 세 그룹과 각 adapter 필수값 누락, 전역 OFF/판정 OFF 비교 | 누락은 실패; 정상은 §3 값으로 호출. 전역 OFF 0개, 판정 OFF 9개, ON 12개. account-withdrawal 부재와 종료 검증 유지 |
| INT-001 P0 전달·알림 | dev DB에 운영자 API로 §2 튜플 승격, 텍스트 질문→매칭→답변→공감→fan-out 실제 호출 | §4 허용 행의 DB·API·outbox·알림 수신 주체·건수 모두 일치. 질문 PASSED SQL, 가짜 verdict 주입 금지 |
| INT-002 P0 미전달 | 같은 설정에서 차단 질문(사진 유무), 일반 질문+차단 답변, 판정 전 매칭·처리 후 재실행 | §4 차단 행과 음성 대조군 확인. 수신함/공개 목록을 실제 조회. 차단 질문 뒤 recipient·확정·알림이 하나라도 생기면 실패 |
| INT-003 P1 중단·회복 | 무승격, 짝이 틀린 승격, 일시 실패, retry 소진, deadline 전후, 중복·경쟁 claim | §5 표, 수동 case 1, 조기 공개 0. `DirectionPostModerationIntegrationTest`, `AnswerModerationRetryIntegrationTest`, `AnswerModerationPublicationIntegrationTest`의 원자성·경합·늦은 판정·롤백 재사용 |
| INT-004 P1 운영 절차 | 등록 중단→GET 후 재개, 잘못된 권한/CSRF/순서, 두 release 승격·복원, 배포/승격 순서 교환, job 접수 후 OFF→ON | §6 결과. `FilterReleaseRegistryIntegrationTest` 재사용. OFF 중 원본 보존과 ON 이후 호환 job의 1회 반영을 DB로 대조 |
| INT-005 P1 실제 예약 | 격리 dev 설정·정상 release·수신자 한 명으로 시작해 일반 질문 한 건 발송. 실제 scheduler를 사용하고 worker 직접 호출·예약 캡처 금지 | 발송 후 약 1분 이내 수신함에 정확히 한 건. 외부 판정·OAuth/FCM 호출 0. 기존 `DevProfileBootIntegrationTest`의 예약 수 검사는 별도 배선 증거 |
| INT-006 P1 사진 회귀 | 질문 사진 단독/본문 동반, 답변 사진 단독/본문 동반, 타인 또는 미준비 첨부 | §4 사진 계약. 기존 `DirectionPostModerationIntegrationTest`, `AnswerSubmissionApiIntegrationTest` 재사용. 첨부 검사와 이미지 판정을 혼동하지 않음 |
| INT-007 **P0 늦은 판정** | dev의 실제 매칭 retry 설정을 바인딩하고 결정적 시계로 due 시각마다 매칭한다. 판정 전 **5번 이상 실제 claim** 후 이벤트가 DEAD가 아님을 확인. ① 지연 ALLOW ② 지연 BLOCK ③ retry 소진 후 운영자 수동 ALLOW ④ 판정 기한 5분을 지나 REVIEW_HELD 후 ALLOW를 각각 질문 만료 전 처리 | ①③④는 수신자·확정 이벤트·수신 알림 각 1, ②는 모두 0. 재처리해도 동일. 별도 대조군은 TTL까지 대기 후 EXPIRED/매칭 PROCESSED·미전달. 수신 가능 presence는 판정 시각에도 유효하게 유지 |
| INT-008 P1 여섯 번째 질문 | 수신 한도 5를 채운 뒤 별도 사례에서 ① 한 건만 만료 ② 한 건만 넘김 유예 종료. 각 sweep 실행·재실행 후 여섯 번째 질문을 새로 발송 | 5→4→4→5, 여섯 번째 수신함 항목 1. `ReceiveSlotReleaseIntegrationTest`와 `DirectionMatchingVerticalFlowIntegrationTest`의 중복 해제 검사를 재사용. `AnswerSubmissionApiIntegrationTest` INT-009로 SAFETY_CHECKING 답변은 만료 sweep이 슬롯을 빼앗지 않고 미응답 대조군만 만료됨을 확인 |

기존 `DirectionMatchingVerticalFlowIntegrationTest`는 위치·수신함 fixture를 참고하되 질문 PASSED 직접 갱신과 답변 verdict 주입이 있어 INT-001의 대체 증거가 아니다. 답변 공개 outbox 실패 시 공개·슬롯 변경도 롤백되는 기존 시험, 공감 PUT 중복, 재기동 뒤 한 번의 fan-out도 확인한다.

**일부러 넣을 결함(승인 후 로컬에서 하나씩, 검출 후 원복):** 활성 목록 검사를 dev 포함 여부로 축소(UNIT-001), 운영·dev 중복 허용(001), 외부 빈을 dev에서도 생성(002), 모델 비교/로컬 ref 비교 각각 삭제(003), BLOCK을 ALLOW로 전환하거나 매칭이 PENDING을 받게 함(INT-002), verdict adapter 누락(004/005), deadline으로 곧바로 공개(INT-003), 멱등 처리 제거로 알림 중복(INT-001), **매칭 재시도를 5회로 되돌림(INT-007)**, 두 sweep 중 하나 비활성화(UNIT-004). 해당 시험이 실패하지 않으면 계획 미충족이다.

## 8. 격리·소유 파일·완료

JUnit 5, 메서드별 `@DisplayName`, 클래스 헤더에 실제 ISO 8601 생성/확장 시각과 시나리오 ID를 쓴다. 단위는 고정 Clock·결정적 backoff·메모리 대역, 통합은 전용 PostGIS 컨테이너·합성 계정/지역·승격 상태를 격리한다. 수동 배치 시험에서는 백그라운드 예약과 경쟁하지 않게 하고 실제 예약 시험은 별도 컨텍스트에서 한다. 푸시·스토리지는 대역으로 차단한다. 각 사례가 새 DB 또는 기존 fixture의 FK 역순 정리를 소유한다. 공유 dev DB 정리 SQL, 실제 키·본문·식별자 로그는 사용하지 않는다.

승인 후 변경 파일 전체 제안이다. 아래 `M`, `U`, `I`는 각각 `src/main/java/com/dnd/qello/`, `src/test/java/com/dnd/qello/`, `src/integrationTest/java/com/dnd/qello/`이다. 재사용만 하는 시험은 수정하지 않는다.

| 순서·담당 | 소유 파일 | 담당 증거 |
| --- | --- | --- |
| 1 구현 | `M/filtering/config/AnswerModerationExecutionConfig.java`, 새 `M/filtering/config/DevRuleModerationConfig.java`, `src/main/resources/application-dev.yml` | §2·3; dev 공급자와 검증은 새 설정 안에 한정 |
| 1-1 구현(추가 승인 2026-12-24T13:41:55+09:00 Byuntil) | `M/scheduling/adapter/`의 `AnswerModerationExecutionScheduledAdapter.java`, `AnswerModerationVerdictScheduledAdapter.java`, `AnswerModerationDeadlineScheduledAdapter.java` | 전역 스케줄링과 판정 설정이 모두 켜졌을 때만 등록. 전역 OFF에서 정상 기동·예약 0개(UNIT-004) |
| 2 단위 | `U/filtering/config/AnswerModerationExecutionConfigTest.java`, `U/scheduling/WorkerSchedulingConfigurationTest.java`, `U/scheduling/config/WorkerSchedulingPropertiesTest.java` | UNIT-001~004. 기존 7개/판정 adapter 미등록 기대를 모드별로 분리하고 실제 호출 인수도 확인 |
| 3 통합 | `I/DevProfileBootIntegrationTest.java`, 새 `I/DevModerationFlowIntegrationTest.java`, 새 `I/DevModerationScheduledDeliveryIntegrationTest.java` | ON 12개/OFF 9개 목록 검증. INT-005만 실제 예약 전용 컨텍스트; 나머지 INT-001~008은 수동 배치·기존 시험 재사용 |
| 4 문서·독립 검증 | 새 `docs/filtering-dev-moderation.md`, `docs/reports/tests/gh-439-TEST-PLAN-GH-439-DEV-MODERATION.md`; `TASK.md`에는 사람이 승인한 뒤 계약·증거만 연결 | 운영 절차, 실패/잔여 위험, 독립 결과. 이 단계 산출물은 현재 계획 파일 하나뿐 |

**승인 후 표적 시험** (변경 중 해당 범위만):

```bash
./gradlew test --tests '*AnswerModerationExecutionConfigTest' --tests '*WorkerScheduling*Test'
./gradlew integrationTest --tests '*DevModeration*IntegrationTest' --tests '*DevProfileBootIntegrationTest' --tests '*ReceiveSlotReleaseIntegrationTest' --tests '*AnswerSubmissionApiIntegrationTest'
```

**최종 전체 검증:** `./harness check` → `./harness pr-ready --project-tests` → `npm run hooks:validate` → `git diff --check`. `pr-ready --project-tests`가 `./gradlew check`를 실행하며 그 안에서 전체 `test`와 `integrationTest`를 각각 한 번 수행한다. 전체 태스크를 별도로 다시 실행하지 않는다. 결과·실패·미실행은 `templates/test-report.md` 기준으로 구분한다. 계획 단계에서는 Gradle·Docker를 실행하지 않는다.

**완료 조건:** 모든 P0와 나머지 필수 시험 통과, 결함 검출 확인, 중요 경로의 DB·트랜잭션·동시성·외부 호출·복구 증거, 독립 검증 보고서. 별도 승인 후 사람이 dev에서 한 번 승격하고 합성 기기로 질문 미전달 대조군과 허용 질문→답변→공감 알림을 확인해야 이슈 완료다. 자동 시험 통과나 병합만으로 실제 승격을 완료 처리하지 않는다.

## 9. 사람이 정한 항목 — 모두 추천안으로 승인

1. **매칭 예산:** dev 단일 소비자 기준 10,000회·최대 지연 1분을 적용하고 운영 worker는 바꾸지 않는 안을 추천한다.
2. **슬롯 회수 범위 추가:** dev에서 만료·넘김 sweep만 각각 5초·20건으로 켜는 안을 추천한다.
3. **개정 계획 승인:** 위 범위와 P0 지연 판정 시험을 함께 승인하고 배포·승격은 별도 승인으로 유지하는 안을 추천한다.
