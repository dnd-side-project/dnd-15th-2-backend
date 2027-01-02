# Test Plan: TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY

> Created at: `2027-01-02T14:44:19+09:00`
> GitHub Issue: `#480`
> Status: Approved

## 1. Objective

탈퇴 유예·차단 전에 받은 유효한 앱 인증으로도 일반 쓰기를 시작할 수 없어야 한다.
진입 시 부적격이면 403과 함께 저장·외부 작업·시도 차감이 모두 0인지 확인한다.
반대로 정상 계정과 복구된 계정은 같은 유효한 요청을 처리할 수 있어야 한다.
외부 작업이 이미 시작된 뒤 상태가 바뀌는 경우는 §7에서 따로 판정한다.

## 2. Scope

### Included

`fix/gh-480-account-write-eligibility`의 앱 쓰기 37개를 HTTP 메서드별로 집계했다.
아래와 §6의 경로는 `/api/v1` 기준이다. 운영자·관리자 경로는 제외한다.

| 구분 | 메서드와 경로 | 현재 확인 방식 |
| --- | --- | --- |
| 변경 대상 11개 | §6 행렬의 일반 쓰기 전부(안전 기능 5개는 결정 3 조건부) | 닉네임·프로필은 계정 존재만 확인. 미디어는 소유권, 푸시는 입력, 안전 기능은 대상·관계 등을 검사하나 요청자의 ACTIVE USER 여부는 확인하지 않음 |
| 기존 보호 5개 | POST `direction/posts`, POST `direction/inbox/{postRecipientId}/answers`, PUT `direction/presence`, POST `location-consents` 및 `location-consents/withdrawals` | DirectionPostApplicationService·AnswerSubmissionApplicationService가 직접 역할·상태 확인. DirectionPresenceService·LocationConsentService는 계정 잠금 후 확인 |
| 기존 보호 8개 | PUT·DELETE `direction/inbox/{postRecipientId}/skip`, PUT `direction/posts/{postId}/answers/read` 및 `direction/inbox/{postRecipientId}/answers/read`, PUT·DELETE `direction/posts/{postId}/reaction` 및 `direction/answers/{answerId}/reaction` | InboxApplicationService·FeedInteractionApplicationService가 feed 어댑터를 통해 공통 게이트 호출. 공감 취소 두 건은 현재 명세에 403이 없지만 코드에는 검사 있음 |
| 기존 보호 4개 | DELETE `notifications`, PUT `notifications/preferences`, `notifications/seen`, `notifications/{notificationId}/read` | NotificationInboxService·NotificationPreferenceService가 공통 게이트 호출 |
| 기존 보호 3개 | POST `questions/proposals`, DELETE `questions/proposals/{proposalId}`, PUT `questions/proposals/{proposalId}/notification` | QuestionProposalApplicationService가 직접 역할·상태 확인 |
| 생명주기 4개 | POST `auth/devices`, `auth/token`, POST·DELETE `users/me/withdrawal` | 신규 가입은 기존 계정 전제 없음. 재발급은 기기와 계정 상태, 탈퇴 요청·철회는 계정 전이와 기한을 확인 |
| 정리 1개 | POST `notifications/devices/revoke` | 소유 기기만 해지. ACTIVE 조건 없음(유지) |
| 범위 밖 누락 1개 | POST `filtering/appeals` | AppealCaseService.file은 답변 소유·판정·중복·기한을 확인하지만 AnswerAppealOwnershipChecker도 계정 상태는 확인하지 않음 |

### Excluded

결정 4에 따른 이의제기 제외는 제안이다. 그 외 추가로 확인된 일반 쓰기 누락은 없다.
읽기(프로필 포함), 운영자 API, 필터·캐시·재발급 정책, 기존 보호 경로, DB 구조,
실사용자 데이터, 앱 화면, 인프라·배포는 변경하지 않는다.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #480 REG-11·12 | 정상 대조군과 실제 열람·변경 가능한 합성 대상을 사용한다. 잘못된 대상의 404나 인증 실패를 차단 증거로 인정하지 않는다. |
| #337, AUTH_DESIGN.md §4.6·4.7 | 기존 세션의 TTL과 재발급 판정은 별개다. 유예 중 재발급·기한 내 철회, 차단 중 재발급 거절, 해제 후 같은 기기 복구를 유지한다. |
| TASK.md 결정 1·2 **확정** | 일반 쓰기는 `account.service.AccountEligibilityGate.requireActiveUser`로 즉시 판정한다. 푸시 등록·이전은 제한하고 해지는 허용한다. §4.6에 쓰기와 재발급 시점 차이, §4.7에 유예 중 예외를 명시한다. |
| TASK.md 결정 3·4 **제안** | 사용자 차단·해제와 신고 3종을 일반 쓰기로 포함하고 이의제기 접수는 제외한다. 승인 전에는 정책으로 간주하지 않는다. |
| V33, ADR-0003, ApiErrorResponseFactory | 유예일 때만 `withdrawal_requested_at`이 존재한다. 계정 부재와 부적격은 모듈별로 구분한다. `message`는 enum 문구이고 `errorDetail.reason`만 바꿔서는 잘못된 문구가 남는다. |

**오류 매핑 제안** — 아래 신규 이름은 구현 후보이며 일련번호는 기존 배포 번호를 보존하고 충돌 없이 배정한다.
응답의 HTTP 상태·`errorDetail.code`·기능에 맞는 `message`와 `reason`을 함께 확인한다.

| 모듈 / 명세 | 요청자 없음 404 | 부적격 403 및 주의점 |
| --- | --- | --- |
| account / AccountApiSpec·ProfileApiSpec | `ACCOUNT_NOT_FOUND`(ACC-APP-001) 재사용 | `ACCOUNT_NOT_ELIGIBLE` 신설. 변경 불가 계정임을 안내. 상태 전이 409와 구별 |
| answer / MediaAssetApiSpec | `MEDIA_ACCOUNT_NOT_FOUND` 신설 | `MEDIA_ACCOUNT_NOT_ELIGIBLE` 신설. ANS-APP-002·003은 이름은 일반적이나 문구가 답변 제출 전용. 미디어 없음 ANS-DOM-007·소유 불일치 ANS-DOM-008과 구별 |
| notification / NotificationApiSpec | `ACCOUNT_NOT_FOUND`(NOT-APP-001) 재사용 | `PUSH_DEVICE_ACCOUNT_NOT_ELIGIBLE` 신설 제안. NOT-APP-002는 알림함 전용 문구라 등록 거절에 부적합 |
| safety / SafetyApiSpec(결정 3) | `ACCOUNT_NOT_FOUND` 신설 | `ACCOUNT_NOT_ELIGIBLE` 신설. 차단·신고 공통 문구 사용. 활성 차단 없음 SAF-APP-001·신고 대상 없음 SAF-APP-002와 구별 |

대상 11개에 403을 추가하고 발급·푸시 등록·사용자 차단에는 404도 추가한다. 기존 404는
요청자와 대상 부재를 함께 설명한다. `docs/api/openapi.json`은 명세에서 재생성하고
`ApiErrorResponse`, 앱 인증, 기존 성공 응답과 해지 계약을 대조한다.

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 만료 전 세션으로 저장·외부 작업 수행 | 높음 | 높음 | P0 | 서비스 호출 횟수와 커밋 전후 DB 대조 |
| 대상 부재·잘못된 역할로 거짓 성공 | 높음 | 높음 | P0 | 동일 조건의 정상 성공 및 모듈별 오류 |
| 외부 대기 중 자격 상실·고아 객체 | 높음 | 중간 | P0 | 별도 커밋 후 저장 차단, 저장소 기록 |
| 신고 일부 저장·기기 소유권 이전·복구 실패 | 높음 | 중간 | P0 | 연관 행·슬롯·전달 상태, 같은 요청 재시도 |
| 명세와 실제 오류 불일치 | 중간 | 중간 | P1 | 생성 명세와 HTTP 오류 비교 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-001 | 고정 창 한도 1, 변경 가능한 닉네임 | `changeNickname` 진입에서 한도보다 먼저 판정. 거절을 반복하고 같은 창에서 ACTIVE로 복원 | 거절 시 중복 조회·moderation·updateProfile·쓰기 트랜잭션 0회. 복원 첫 시도 성공으로 미차감 증명. 한도 소진 후에도 부적격이면 429 대신 403. 가입용 `ensureAvailable`은 영향 없음 | P0 | 계정 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-002 | 본인 READY 자산과 기존 이미지 | ProfileService 변경·삭제 진입에서 조회용 `findAccount` 대신 게이트 반환 계정 사용 | 거절 시 자산 조회·updateProfileImage·이미지 해석 0회. getProfile은 기존 조회 유지 | P0 | 계정 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-003 | 유효한 발급 명령, 본인 UPLOADING 및 완료 자산 | 발급은 요청자 기준으로 저장·서명 전, confirm은 ID 검증 후 소유 조회·완료 조기 반환 전 판정 | 거절 시 save·전이·저장소 전 메서드 0회. ACTIVE의 소유 불일치·완료 재확인 동작 보존 | P0 | 미디어 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-004 | 유효한 기기 명령과 타 소유 기기 | `registerOrTransferDevice` 입력 확인 후 protect 전 판정, `revokeOwnedDevice`는 분리 | 등록 거절 시 protect·fingerprint·저장·이전 0회. 해지는 fingerprint와 본인 해지만 호출 | P0 | 푸시 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-005 | 유효한 상대와 기존 활성 차단 | SafetyService.block·releaseBlock 첫 단계에서 차단 주체 검사 | 거절 시 block·releaseBlock·blockAllPendingFor 0회. 상대의 계정으로 판정하지 않음 | P0 | 안전 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-UNIT-006 | 답변·질문글·사용자 신고, 동시 차단 선택 | SafetyReportService 공통 `submit`에서 신고자 잠금 전 판정 | 거절 시 잠금·대상 조회·중복 반환·한도 조회·사건 병합·신고/증거/이벤트 저장·동시 차단·자동 억제 0회 | P0 | 안전 |

각 행은 실제 게이트와 계정 저장소 대역으로 유예·차단 USER 및 ACTIVE OPERATOR(403),
없는 요청자(404)를 매개변수화한다. 정상 대조에서는 같은 대역이 실제로 호출되는지 확인한다.
게이트 자체를 무조건 성공/실패로 고정하지 않는다. 안전 행은 결정 3 승인 조건부다.

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-001 | 계정·프로필 P0 | 주기 경과, 미사용 닉네임, 기존 및 교체용 이미지 | 아래 행렬 1~2행 실행 | 닉네임·변경 시각·이미지 참조·version 및 검사 횟수 대조 | 계정·자산 정리 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-002 | 미디어 P0 | 본인 UPLOADING, 메타데이터와 일치하는 유효 이미지 | 행렬 3~4행 실행 | 행 수·상태·키·저장소 기록 대조. 완료 자산도 부적격 재확인은 403 | 객체·자산 정리 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-003 | 푸시 P0 | 신규 및 타인 소유 기기, 미발송 전달, 본인 해지 대상 | 행렬 5행과 해지 실행 | 거절 시 소유자·보호값·상태·최근 시각·전달 불변. 해지는 본인만 처리 | 전달·기기 정리 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-004 | 안전 P0, 결정 3 조건부 | §8 대상별 독립 관계 | 행렬 6~7행, 동시 차단 및 중복 신고 실행 | 차단·슬롯·신고·사건·증거·이벤트 검증. 정상 중복은 200, 비활성 중 중복은 403 | 사건·관계 역순 정리 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-005 | 인증·탈퇴 P0 | 가입 후 같은 기기와 기존 세션 유지 | 유예 중 재발급 후 철회, 별도 계정 차단·해제 후 재발급 | 유예 200 및 상태 표시, 철회 후 ACTIVE. 차단 403 AUT-APP-003, 자격증명 유지, 해제 후 200. #337 INT-005·007·016 재사용 | 기기·계정 정리 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-006 | 외부 호출·DB P0 | ACTIVE 요청, §7의 중단점 | moderation 또는 저장소 응답 대기 중 다른 트랜잭션으로 상태 변경 | 저장 직전 403, 닉네임·미디어 전이 없음. 이미 수행한 외부 작업은 별도 집계 | 대기 해제·객체·행 정리 |
| TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY-INT-007 | OpenAPI P1 | Spring 생성 명세 | §3의 메서드별 응답 스키마 대조 | 403·404와 기존 오류·성공 계약 유지, 해지에 계정 제한 미추가 | 생성물 차이 검토 |

**상태 행렬** — 묶은 경로도 각각 독립 실행한다. 마지막 열은 두 복구 경로 각각의 결과다.
상태 전환 전에 발급받은 유효한 인증을 그대로 사용한다. 정상 대조는 동등한 별도 계정으로,
거절 후에는 동일 계정·대상·본문으로 재시도한다. 403은 §3의 모듈 오류와 §5의 무호출을 뜻한다.

| 메서드·경로 | ACTIVE USER | WITHDRAWAL_PENDING | BLOCKED | 기한 내 철회 / 계정 차단 해제 후 |
| --- | --- | --- | --- | --- |
| PATCH `users/me/nickname` | 200 변경 | 403 | 403 | 200 변경 |
| PUT·DELETE `me/profile/image` | 200 교체·삭제 | 403 | 403 | 200 교체·삭제 |
| POST `media-assets/upload-requests` | 201 UPLOADING | 403 | 403 | 201 신규 행 |
| POST `media-assets/{mediaId}/confirm` | 200 READY | 403 | 403 | 200 READY |
| POST `notifications/devices` | 204 등록·이전 | 403 | 403 | 204 등록·이전 |
| POST·DELETE `users/{userId}/blocks` (제안) | 200 생성·해제 | 403 | 403 | 200 생성·해제 |
| POST `answers/{answerId}/reports`, `direction-posts/{postId}/reports`, `users/{userId}/reports` (제안) | 201 신규 접수 | 403 | 403 | 201 신규 접수 |
| POST `notifications/devices/revoke` | 204 | 204 | 204 | 204 멱등 |

유예 요청 자체가 기기를 해지한다. 이미 해지된 행의 204만 보지 않고 유예 중 잔존 ACTIVE 기기를
저장소로 별도 준비해 실제 REVOKED 전이와 미발송 취소를 확인한다. 타인 기기는 그대로여야 한다.

## 7. Cross-cutting scenarios

### Database and transactions

상태 변경 커밋 **후** 기준값을 찍고 요청 종료 후 새 트랜잭션으로 재조회한다.
롤백으로 가려진 저장 시도는 단위 호출 검증으로 구분한다. 신고는 `blockAuthor=true`에서
`SafetyReportService.submit → SafetyService.block → blockAllPendingFor`가 같은 트랜잭션에
참여한다. 정상 시 신고자 기준으로 둘 다 성공하고 차단 실패 주입 시 신고·사건·증거·이벤트·
차단·수신 상태·슬롯 수가 모두 원복되는지 기존 ReportIntakeApiIntegrationTest와 함께 확인한다.
운영자 처리는 OperatorReportCaseService·SafetyCaseResolutionService가 저장소를 직접 사용하며
앱 block 호출자가 아니다. SafetyService.report는 현재 앱 신고 진입점이 아니다.
운영자 심사·복구와 읽기에는 게이트를 추가하지 않는다.

### Concurrency and idempotency

INT-006은 외부 대역에서 래치로 멈추고 별도 연결에서 `AccountStatusService.block` 또는
탈퇴 요청을 커밋한 뒤 재개한다. 각 상태를 독립 반복하며 제한 시간과 `finally` 해제를 둔다.
두 서비스 모두 외부 구간은 `NOT_SUPPORTED`다. 외부 대기 중 DB 잠금을 잡지 않는다.

- 닉네임: 허용 판정 반환 직전에 멈춘다. 기존 `writeTransaction`에서 최신 계정의 자격과
  변경 주기를 다시 확인한다. 처음 읽은 객체를 재사용하면 실패해야 한다.
- confirm: 정상 이미지 `putObject` 직후와 메타데이터 불일치로 거절될 `headObject` 응답에서
  멈춘다. `MediaAssetStatusTransitionService.transitionFromUploading` 쓰기 트랜잭션 안에서
  소유 요청자의 자격을 다시 확인하는 방안을 시험한다. READY·REJECTED 어느 쪽도 저장되지
  않고 UPLOADING이어야 한다. 정상 동시 confirm의 조건부 갱신과 재조회는 유지한다.
- 일반 `findById`는 잠금이 아니다. 마지막 조회와 커밋 사이의 변경까지 직렬화하지 못한다.
  계정의 `@Version`은 타 테이블 쓰기를 보호하지 않는다. 동일 영속성 컨텍스트의 반복 조회도
  최신 상태 보장이 아니다. 푸시 등록이 먼저 검사된 뒤 탈퇴가 커밋되는 경합은 별도로 남는다.
  기존 AccountWithdrawalConcurrencyIntegrationTest는 양쪽이 시계 지점에 도달해 등록까지
  성공하는 경합이다. 이미 유예로 커밋된 뒤 시작하는 등록과 구분하고 교착·중복 방지 단언을 유지한다.

### External APIs

대상 준비 후 호출 기록을 초기화한다. 닉네임 checker, ObjectStoragePort의 `issuePutUrl`·
`headObject`·`readObjectPrefix`·`putObject`, PushTokenProtector와 저장소 대역으로 횟수를 센다.
진입 거절만 모두 0이다. INT-006에서는 이미 소비된 시도·moderation·객체 쓰기를 취소했다고
간주하지 않는다. 실제 S3·moderation·푸시 인프라에는 접속하지 않는다.

### Failure recovery and reconciliation

상태 복구 후 같은 자산을 다시 확인해 조건부 전이 1회와 중복 요청 결과를 비교한다.
S3 쓰기 후 거절되면 DB에 연결되지 않은 제공용 객체가 남을 수 있다. 잔존 여부를 기록하고
테스트 객체만 정리한다. 경쟁 요청이 사용하는 객체를 임의로 삭제하거나 운영 보상 정책을 만들지 않는다.
저장소 장애 후 재시도, 변경 한도·주기, 만료 후 철회 거절은 기존 회귀로 확인한다.

## 8. Test data and isolation

- Spring Boot·MockMvc와 격리 PostgreSQL에서 앱 보안 체인을 통과시킨다. 앱은 `ROLE_USER`를
  요구하므로 OPERATOR 인증의 필터 403만으로 게이트를 증명하지 않는다. 단위에서 실제 DB 역할에
  대응하는 OPERATOR 객체를 사용한다. 기존 정상 요청자 중 비USER 의존은 찾지 못했다.
  신고·슬롯 테스트의 OPERATOR는 질문 출처이며 요청자가 아니다. Feed170·Inbox124 기본 계정도 ACTIVE USER다.
- `ReportTargetSql` 기준으로 서로 다른 계정과 양방향 차단 없는 관계를 만든다. 질문글은 미삭제
  ACTIVE·미만료, 신고자는 AVAILABLE 수신자, 답변은 같은 글의 타인 미삭제 PUBLISHED 답변,
  사용자 신고는 같은 글에서 접점이 있는 ACTIVE 상대를 쓴다. 직접 차단에는 해제할 수신 슬롯,
  해제에는 미해제 차단 행을 미리 만든다. 동시 차단과 중복 검증은 별도 관계에서 실행한다.
- 테스트별 고유 합성 데이터와 고정 Clock을 사용한다. 유예 기한·세션 만료·시도 창을 넘기지 않는다.
  외부 대역은 정상 성공을 먼저 증명하고 경쟁 시점만 제어한다. 전체 테스트를 단일 롤백
  트랜잭션으로 감싸지 않는다. 병렬 데이터 공유 없이 실행하고 작업 스레드 종료 뒤 FK 역순으로 정리한다.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | 계정 | U/account/service/{NicknameRegistrationServiceTest,NicknameInvalidInputRejectionTest,ProfileServiceTest}.java, U/auth/service/DeviceRegistrationServiceTest.java | UNIT-001~002 | 가입·한도·프로필 회귀 |
| 1 | 미디어 | U/answer/MediaUploadServiceTest.java | UNIT-003 | 발급·전이 생성자와 소유자 fixture |
| 1 | 푸시 | U/notification/service/PushDeviceServiceTest.java, I/PushDeviceRegistrationIntegrationTest.java | UNIT-004, INT-003 | 등록·이전·해지·동시성 |
| 1 | 안전(조건부) | U/safety/service/{SafetyServiceTest,SafetyReportServiceTest}.java(신규), I/ReportIntakeApiIntegrationTest.java | UNIT-005~006, INT-004 | 신고·동시 차단·원복 |
| 2 | 상태 전이 | I/AccountWriteEligibilityIntegrationTest.java, I/AccountWriteRaceIntegrationTest.java(둘 다 신규) | INT-001~002, INT-006 | 상태 행렬·외부 대기 |
| 2 | 인증 회귀 | I/AccountWithdrawalIntegrationTest.java(기존 실행만) | INT-005 | 같은 기기 재발급·철회 |
| 3 | 명세 | I/OpenApiSpecificationIntegrationTest.java | INT-007 | 생성 명세 응답 대조 |

`U` = `src/test/java/com/dnd/qello`, `I` = `src/integrationTest/java/com/dnd/qello`.
중괄호는 파일별로 펼친다. 담당은 승인 후 `omo-480-impl`의 작업 단위이며 한 파일은 한 담당만 수정한다.
동일 순서라도 DB 통합 실행은 직렬로 한다. 인계 시 이 문서 경로·전체 ID·소유 파일·검증 명령을 전달한다.

- 계정 세 테스트와 가입 테스트는 서비스 직접 생성에 게이트를 연결한다. `rejectsWhenAttemptLimitExceeded`의
  기존 조회 0회 기대는 결정 1과 충돌한다. 게이트 조회 정확히 1회, 추가 조회·중복 검사·moderation·저장
  0회로 구분하고 기존 429 검증은 보존한다. 순차 조회 fixture는 첫 판정과 저장 직전 판정을 구별한다.
- 미디어 테스트는 서비스와 전이 서비스 모두 직접 생성한다. 유효한 요청자 계정을 준비한다.
  푸시 두 테스트의 `newService`는 인자 3개만 찾고 통합에는 직접 생성도 있다. 두 방식 모두
  게이트를 주입하고 이전 전후 소유자를 준비한다. 검사를 생략하는 호환 생성자를 두지 않는다.
- 기존 ProfileImage·MediaAssetStorage·ExifStrip·FeedMediaViewUrl·InboxCommandConcurrency·
  ReceiveSlotRelease·RecipientSweepConcurrency·ReportCaseSeverity·ReportCaseCriticalAutoSuppression
  통합 테스트는 정상 USER라 일괄 fixture 변경 대상이 아니다. #337 sweep의 잔존 기기는 저장소로 만든다.
  기존 운영자 사건 처리, 푸시 경합, 게이트 단위·통합도 실행만 한다.
- 구현 전 별도 검토: 변경 시 Java 관례가 적용되는 SafetyService·SafetyReportService·PushDeviceService의
  명시적 생성자 baseline(0026·0027·0032)과 클래스 읽기 전용 기본값을 확인한다. 필요한 baseline
  정리는 구현 소유 범위를 먼저 확인하고 해시만 갱신하지 않는다.

사람 승인 후 실행·보고 스킬과 `references/reporting.md`를 읽고 Java 21에서
`./gradlew test`, `./gradlew integrationTest`, `./harness check`,
`./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`를 실행한다.
계획 단계에서는 실행하지 않는다.

## 10. Completion criteria

- [ ] 승인 범위의 모든 P0 구현 및 P1 명세 대조. 정책 결정이 다르면 해당 행과 소유권부터 재검토
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] 애플리케이션·인프라·DB·동시성·트랜잭션·외부 API·복구 위험과 §4.6·4.7 반영 확인
- [ ] `templates/test-report.md` 기반 보고서 생성. 정상 대조 실패, 잘못된 오류, 부수효과 또는 복구 실패는 FAIL, 승인·환경·증거 부족은 BLOCKED

## 11. Human approval

- 검토자: 오케스트레이터 검토 완료, Byuntil 승인
- 결정 3 확정: 사용자 차단·해제와 신고 3종을 일반 쓰기로 거절한다
- 결정 4 확정: 이의제기 접수는 이번 범위에서 제외하고 별도 Issue로 다룬다
- baseline: 수정하는 세 서비스의 생성자 예외 항목 정리를 구현 범위에 포함한다
- 승인 상태: 승인됨. 사용자 발언 `"추천대로 진행해 승인할게 구현시작"`
- 승인 시각: 2027-01-02T14:49:08+09:00
