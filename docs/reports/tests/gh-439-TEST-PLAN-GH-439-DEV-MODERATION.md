# Test Report: TEST-PLAN-GH-439-DEV-MODERATION

> Created at: `2026-12-24T04:35:47Z`
> GitHub Issue: `#439`
> Branch: `fix/gh-439-dev-moderation`
> Base commit: `33f21262`

## 1. 요약

- 승인된 dev 판정·매칭·슬롯 sweep과 판정 adapter 세 개의 전역 조건을 구현했다.
  운영 게이트와 다섯 확인 항목, 기존 OpenAI 배선, 닉네임 판정 및 `application.yml`은 그대로다.
- 표적 단위 42개, 통합 80개 통과(실패·skip 0). 승인된 결함 12개를 하나씩 검출하고 원복했다.
- 상태: `PASS` — 구현 세션의 전체 검사는 시간 제한으로 중단됐고, 독립 검증에서 끝까지 실행해 통과했다(§8).
  §3~§6은 구현 세션의 기록이다.
- 개발 서버 배포와 release 승격은 승인되지 않아 하지 않았다.

## 2. 환경

| 항목 | 내용 |
| --- | --- |
| Java / 실행기 | Temurin 21.0.13.1, Gradle Wrapper 8.14.3, JUnit 5 |
| 애플리케이션 | Spring Boot 3.5.16, 통합 시험은 `dev` 단독 프로필 |
| DB·외부 경계 | 로컬 Testcontainers PostGIS. 합성 계정과 격리 데이터. 흐름 시험의 저장소·푸시는 비통신 대역 |

## 3. 실행 결과

| 명령 | 결과 | 근거 |
| --- | --- | --- |
| `./gradlew test --tests '*AnswerModerationExecutionConfigTest' --tests '*WorkerScheduling*Test' --tests '*FilteringProductionGateTest' --console=plain` | PASS | 원복 후 42개, 3초 |
| §8 표적 통합 명령(아래) | PASS | 원복 후 80개, 42초 |
| `./gradlew spotlessApply --console=plain` | PASS | 승인 범위 Java 형식 적용 |
| `./gradlew spotlessCheck checkstyleMain checkstyleTest checkstyleIntegrationTest --console=plain` | PASS / 일부 미실행 | Spotless와 `checkstyleMain` 통과. 테스트 Checkstyle 두 태스크는 기존 `build.gradle`에서 비활성 |
| `./harness check` | PASS | preflight, 정책, workflow, 훅 자체 시험 통과 |
| `./harness pr-ready --project-tests` | BLOCKED | 1회 실행. 전체 단위 2,104개 통과. 전체 통합은 1,180개 완료가 마지막으로 관찰됐으나 400초 제한으로 최종 결과 미생성 |
| `npm run hooks:validate` | PASS | Husky 설정 검증 |
| `git diff --check` | PASS | 원복 뒤 추적 파일 diff 확인 |
| `./harness test-run --id TEST-PLAN-GH-439-DEV-MODERATION` | 미실행 | 표적 명령과 마지막 전체 1회 계약에 따라 별도의 전체 단위·통합 실행을 추가하지 않음 |
| 개발 서버 배포·승격·실기기 인수 | BLOCKED | 별도 승인 및 사람이 수행할 작업 |

```bash
./gradlew integrationTest \
  --tests '*DevModeration*IntegrationTest' \
  --tests '*DevProfileBootIntegrationTest' \
  --tests '*ReceiveSlotReleaseIntegrationTest' \
  --tests '*AnswerSubmissionApiIntegrationTest' \
  --tests '*DirectionPostModerationIntegrationTest' \
  --tests '*AnswerModerationRetryIntegrationTest' \
  --tests '*AnswerModerationPublicationIntegrationTest' \
  --tests '*FilterReleaseRegistryIntegrationTest' \
  --tests '*DirectionMatchingVerticalFlowIntegrationTest' \
  --console=plain
```

## 4. 시나리오 결과

접두사는 `TEST-PLAN-GH-439-DEV-MODERATION-`이다.

| 항목 | 결과와 증거 |
| --- | --- |
| UNIT-001~003 | PASS. `AnswerModerationExecutionConfigTest`와 `FilteringProductionGateTest`: 활성 dev 단독, 모드 상호 배제, 확인 항목 5개, 외부 빈 부재, 닉네임 no-op, 정규화, 모델·참조 불일치에서 decision 미저장 |
| UNIT-004 | PASS. 실행 설정 3그룹, YAML 바인딩, 실제 호출 인수, 예약 12/9/0과 종료. 기존 바인딩 시험으로 deadline 블록 누락도 거절 |
| INT-001~002 | PASS. `DevModerationFlowIntegrationTest`: HTTP 접수→실제 실행·판정→수신·답변·공감과 알림 1회. 판정 전·차단 후 미전달 및 차단 답변 재제출 |
| INT-003 | PASS. 무승격 503 원자성, 다른 snapshot 재시도·소진·수동 결정, deadline 보류. 기존 경합·롤백 시험 재사용 |
| INT-004 | PASS. 운영자 세션·CSRF·권한·단계 검증, 중단 조회·재개·복원, 격리 DB를 그대로 두고 OFF 및 ON 컨텍스트 기동 후 한 번만 반영 |
| INT-005 | PASS. `DevModerationScheduledDeliveryIntegrationTest`: worker 직접 호출 없이 실제 예약으로 질문 한 건 수신 |
| INT-006 | PASS. 사진 단독 질문과 본문 동반 질문·답변, 사진 단독 답변 및 타인·미준비 첨부 거절 |
| INT-007 | PASS. 실제 dev YAML 예산으로 6회 claim을 진행한 뒤 ALLOW/BLOCK, 수동 ALLOW, REVIEW_HELD 이후 ALLOW, TTL 만료 대조군 확인 |
| INT-008 | PASS. 만료·넘김 각각 슬롯 5→4→4→5와 여섯 번째 수신. 판정 중 답변 슬롯 보호 및 중복 해제 회귀 재사용 |

## 5. 실패 진단과 결함 주입

- 수정 전 표적 단위 41개 중 2개 실패. 전역 OFF가 빼는
  `WorkerSchedulingProperties`를 기존 판정 adapter가 요구해 기동 실패를 재현했다.
  다른 한 건은 단위 runner가 누락 placeholder를 해석하지 않은 fixture 문제였다. 둘 다 수정 후 통과했다.
- 첫 표적 통합 79개 중 1개 실패. 미준비 첨부 fixture가 DB에 없는 `PENDING` 상태를
  썼다. 실제 상태 `UPLOADING`으로 바꾸고 최종 80개 통과를 확인했다.
- 전체 통합 실행은 변경하지 않은 `PushSecretDeploymentIntegrationTest`를 진행하던 중
  실행 감시기의 400초 제한으로 종료됐다. 그전까지 실패한 JUnit 단언은 관찰되지 않았다.
  시간 제한 종료는 확인했지만 전체 통합 결과와 남은 Gradle `check` 단계는 확인하지 못했다.
  로컬 `main`은 fast-forward되지 않아 그대로였으며 `origin/main` 기준 검사는 통과해 Gradle이 시작됐다.
  전체 검사 재실행은 이 세션의 1회 제한에 따라 하지 않았다.
- 결함은 한 번에 하나씩 적용했다. 각 열의 대상 `./gradlew <태스크> --tests '<대상>' --console=plain`이
  의도한 JUnit 단언으로 실패했고, 각 원복 후 파일 SHA-256이 주입 전과 일치했다.

| 결함 | 태스크 / 대상(클래스명 접미사부터) | 검출 |
| --- | --- | --- |
| dev 포함 검사 | `test --tests '*AnswerModerationExecutionConfigTest.devModeRejectsEveryProfileExceptActiveDevAlone'` | 혼합 프로필 기동 |
| 두 모드 동시 허용 | `test --tests '*AnswerModerationExecutionConfigTest.devModeRejectsProductionEnabled'` | 동시 기동 |
| dev에서 외부 빈 조립 | `test --tests '*AnswerModerationExecutionConfigTest.devModeUsesNoExternalClient'` | 불필요한 OpenAI 빈 생성 실패 |
| model 대조 삭제 | `test --tests '*AnswerModerationExecutionConfigTest.devPipelineRejectsEveryReleaseMismatchBeforePersisting'` | 잘못된 모델 통과 |
| local ruleset 대조 삭제 | `test --tests '*AnswerModerationExecutionConfigTest.devPipelineRejectsEveryReleaseMismatchBeforePersisting'` | 잘못된 규칙 참조 통과 |
| BLOCK을 ALLOW로 바꿈 | `integrationTest --tests '*DevModerationFlowIntegrationTest.rejectsQuestionsWithOrWithoutPhoto'` | 저장된 BLOCK 0건 |
| verdict adapter 누락 | `test --tests '*WorkerSchedulingConfigurationTest.devSchedulerInvokesEachWorkerWithBoundCommandsAndShutsDown'` | 예약 12→11 |
| deadline 즉시 통과 | `integrationTest --tests '*DevModerationFlowIntegrationTest.deadlineHoldsUntilAllowArrives'` | `REVIEW_HELD` 대신 `PASSED` |
| 멱등 발행 우회 | `integrationTest --tests '*DevModerationFlowIntegrationTest.allowsQuestionAnswerAndReaction'` | 실제 공감 알림 1→2 |
| 매칭 예산 5회 | `integrationTest --tests '*DevModerationFlowIntegrationTest.lateAllowStillDelivers'` | 5회에서 `DEAD` |
| 넘김 sweep 비활성 | `test --tests '*WorkerSchedulingConfigurationTest.devRuleOffLeavesNineSchedulesIncludingBothSweeps'` | 예약 9→8 |
| verdict adapter 전역 조건 제거 | `test --tests '*WorkerSchedulingConfigurationTest.devGlobalOffRollsBackSchedulingWithoutChangingProvider'` | 전역 OFF 기동 실패 재현 |

deadline과 중복 발행 두 결함은 승인 범위 밖 production 파일을 편집하지 않고 통합
시험 컨텍스트에서 해당 처리 경계에만 주입했다. 정상 시험에는 그 대역이 없다.

## 6. 계획과 차이 및 남은 위험

- 계획 §4는 답변 접수 직후를 `SAFETY_CHECKING`으로 표기한다. 실제 기존 제출 서비스는
  `SUBMITTED`를 저장하고 verdict 적용에서 `SAFETY_CHECKING`을 거친다. 새 시험은
  기존 접수 상태를 보존하고 공개 목록·슬롯·알림 관문을 확인한다.
- 전역 OFF 예약 0은 worker 컨텍스트에서 검증했다. 전체 dev 앱에서 위치 수집을
  유지한 채 전역 스케줄링을 끄면 별도의 좌표 파기 게이트가 여전히 기동을 막는다.
  판정만 중단할 때는 `qello.filtering.dev-rule.enabled=false`를 사용한다.
- DB 마이그레이션·API·인프라 변경은 없다. 경합과 트랜잭션 롤백은 기존 PostGIS
  시험을 재사용했다. 실기기의 FCM 전송, 실제 DB 부하와 지연은 이 시험의 증거가 아니다.
- 매칭 예산은 dev 단일 소비자와 12시간 TTL을 전제로 한다. 예산 증가는 DB 장애 때도
  매칭 이벤트의 `DEAD` 판정을 늦춘다. 이미 `DEAD`인 이벤트는 설정 변경으로 복구되지 않는다.
- 배포·승격과 합성 계정 실환경 인수는 별도 승인 뒤 사람이 수행한다. AWS, 개발 서버,
  외부 판정 API에 접근하지 않았다. 커밋·push·PR도 수행하지 않았다.

## 7. 변경 파일

- 실행·설정: `AnswerModerationExecutionConfig.java`, `DevRuleModerationConfig.java`,
  `AnswerModerationExecutionScheduledAdapter.java`, `AnswerModerationDeadlineScheduledAdapter.java`,
  `AnswerModerationVerdictScheduledAdapter.java`, `application-dev.yml`
- 단위: `AnswerModerationExecutionConfigTest.java`, `WorkerSchedulingConfigurationTest.java`,
  `WorkerSchedulingPropertiesTest.java`
- 통합: `DevProfileBootIntegrationTest.java`, `DevModerationFlowIntegrationTest.java`,
  `DevModerationScheduledDeliveryIntegrationTest.java`
- 문서: [dev 운영 절차](../../filtering-dev-moderation.md), 이 보고서.
  `TASK.md`와 [승인된 테스트 계획](../../test-plans/gh-439-TEST-PLAN-GH-439-DEV-MODERATION.md)의
  기존 변경은 보존했다.

## 8. 독립 검증

구현하지 않은 세션이 2026-12-24에 실행했다.

| 항목 | 결과 |
| --- | --- |
| `./gradlew check --continue` | PASS. 8분 28초, 단위 2,104건·통합 1,195건, 실패·skip 0 |
| 변경 파일 대조 | 승인된 목록과 추가 승인된 adapter 세 개만 변경 |
| 추가 결함 11개 | 격리 사본에서 하나씩 주입, 모두 시험 실패로 검출. 구현 세션의 12개와 다른 결함이다 |
| test-server 배포·승격·앱 확인 | 미실행. 병합 승인 뒤 사람이 진행한다 |

추가 결함: mapping 참조 대조 삭제, 활성 프로필이 없을 때 기본 프로필 인정, 운영 모드 조건 누락,
실행·기한 adapter의 전역 조건 각각 제거, 차단 문구 완전 일치로 축소, `차단`만으로 차단,
만료 sweep 비활성, BLOCK을 통과로 반영, 매칭 재시도 6회, 실행 주기 5분.
