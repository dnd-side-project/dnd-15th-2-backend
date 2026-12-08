# Test Plan: TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT

> Created at: `2026-12-08T20:57:45+09:00`
> GitHub Issue: `#404`
> Status: Approved

## 1. Objective

가입이 성공했다면 같은 사용자의 현재 약관 동의 3건이 커밋되어야 한다. 사용자는 재동의 없이 위치를 갱신할 수 있어야 하며, 실패한 가입은 로그인 가능한 계정도 동의 이력도 남기지 않아야 한다.

## 2. Scope

### Included

- 공개 가입 API, 버전 설정, 가입 트랜잭션, 위치 게이트, V40, 기존 가입 호출자와 API·데이터 모델 문서.

### Excluded

- 약관 작성·게시, 재동의 API, 위치 동의 철회 화면, 만 14세 미만 법정대리인 동의, 기존 dev 계정의 이력 일괄 생성, 안드로이드 저장소 변경. 이전 앱은 필수 필드가 없어 가입할 수 없으므로 dev 배포 순서는 별도 조율한다. *(정오 반영 2026-12-08T22:25:37+09:00, R1-4 사용자 승인: "가입할 수 있으므로" → "가입할 수 없으므로")*

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #404 / `POST /api/v1/auth/devices` | `agreements`에 SERVICE·PRIVACY·LOCATION을 현재 버전으로 각 한 번 제출. 공개 등록(`permitAll`)과 IP 단위 요청 제한 유지. |
| `TASK.md` D-404-1/2 (2026-12-08 확정) | `qello.terms.service-current-version`, `qello.terms.privacy-current-version`, `qello.location.consent.current-terms-version`. dev/local=`dev-v1`, test=`test-v1`, default=미설정. 하나라도 비면 가입 거부, default 기동 허용. `TermsProperties`는 별도 `@Configuration`으로 바인딩하고 `SecurityConfiguration.java`는 변경하지 않는다. |
| V36 / V39 / V40 | 기존 위치 원장과 V39까지의 migration은 유지하고 `V40__add_terms_consent_history.sql` 추가. |

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 일부 이력만 커밋 | 미동의 계정 생성 | 중 | P0 | 저장 지점별 예외 후 별도 연결 조회 |
| 서버 버전 결손·입력 검증 누락 | 구버전 또는 미동의 가입 | 높음 | P0 | 프로필 바인딩, 오류별 코드와 행 수 |
| 위치 이력 귀속 오류 | 가입 직후 위치 사용 불가 | 중 | P0 | 발급 토큰으로 실제 위치 갱신 |
| 경합·재전송 | 중복 계정·고아 이력 | 중 | P0 | 동시 응답 쌍과 전체 행 수 |
| DDL·기존 앱 계약 불일치 | 배포 실패·기존 기능 회귀 | 높음 | P0 | V39 업그레이드, 생성 스펙, 기존 호출자 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-UNIT-001 | 종류별로 다른 현재 버전, 고정 Clock | 순서를 바꿔 register | 신규 사용자에 SERVICE·PRIVACY가 각 버전과 연결되고 LOCATION은 위치 CONSENT 경로로 전달 | P0 | impl |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-UNIT-002 | §8 결손·중복·버전 행렬 | 매개변수별 검증 후 register | 위반은 저장·토큰 발급 없이 거부. 1자·100자의 현재 버전은 허용 | P0 | impl |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-UNIT-003 | 현재 버전 하나씩 미설정·빈 값·공백 | 형식상 정상 가입 | 다른 종류의 버전이나 기본값으로 대체하지 않고 저장·발급 거부 | P0 | impl |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-UNIT-004 | V39까지의 migration 계약 | V40 SQL 및 파일 목록 검사 | 새 원장의 필수 열·FK·CHECK·조회 인덱스 정의 확인. DB 강제 여부는 INT-007에서 검증 | P0 | impl |

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-001 | MVC→서비스→DB | 고정 Clock, 인증 헤더 없음 | 세 현재 버전 가입 | 201, N=(1,1,2,1). 같은 신규 사용자에 SERVICE·PRIVACY 각 1행과 위치 CONSENT 1행. 세 버전과 각 recorded_at이 서버 Clock과 일치 | §8 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-002 | JSON·검증·DB | §8 행렬에서 한 조건만 변경 | 새 설치로 POST | 각 사례가 문서화된 4xx 및 해당 `errorDetail.code`로 실패, 매번 N=(0,0,0,0). 429 등 무관한 오류는 실패 | 사례별 격리 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-003 | 인증 필터·위치 게이트·DB | 위치 수집 ON, INT-001 방식 가입 | 응답 액세스 토큰으로 유효한 `PUT /api/v1/direction/presence`; 별도 위치 동의 호출 금지 | 2xx 및 해당 사용자 presence 저장. 기존 미동의 사용자 대조군은 `LOCATION_CONSENT_REQUIRED`로 거부 | presence 먼저 정리 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-004 | YAML·설정 bean·가입 | 실제 프로필별 기동과 세 키 각각의 결손 환경을 분리 | 실제 바인딩 조회 및 결손 환경에서 정상 본문 가입 | §3 값 일치. default(위치 수집 OFF)는 기동하지만 가입 거부·N=(0,0,0,0). 서비스·개인정보·위치 단독 결손도 같은 결과. 위치 수집 ON에서 위치 버전 없는 기존 기동 실패 계약 유지 | 컨텍스트 폐기 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-005 | 실제 트랜잭션·DB | 자격증명, 일반 약관 첫째/둘째, 위치 동의 저장에 차례로 예외 주입 | 프록시를 통해 register; 실패 관측 후 장애 제거·같은 설치 재시도 | 매 실패 직후 N=(0,0,0,0). 복구 후 한 번만 INT-001 결과. 늦은 실패 사례에서 앞선 쓰기는 실제 DB 사용 | double 복원, §8 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-006 | 독립 요청·DB unique | 같은 installationId, 닉네임 생략, 독립 연결 및 시작 barrier | 동시 가입 후 같은 본문 재전송 | 201 하나와 409 `AUT-APP-005` 하나. 재전송도 409. 전체 N=(1,1,2,1)이고 모든 행이 승자 계정에 귀속 | 스레드 종료, §8 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-007 | Flyway·PostgreSQL | 빈 DB와 기존 계정이 있는 V39 DB | V40 migrate/validate, catalog 및 직접 SQL 검사 | 최신 버전 40, §7 제약 강제, 기존 행 보존·소급 이력 없음. 재실행 시 중복 적용 없음 | 임시 DB 폐기 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-008 | 기존 가입 호출자·보안 | §9 공용 정상 agreements 픽스처 | 기존 성공·실패·탈퇴·재발급·닉네임·IP 제한 테스트 실행 | 본래 상태·코드 유지, IP 한도 초과 429 `AUT-APP-007`, 전달 주소 처리 유지. 거부 요청의 새 행 없음 | §8 |
| TEST-PLAN-GH-404-SIGNUP-TERMS-CONSENT-INT-009 | OpenAPI·오류·모델 | 구현 후 생성 스펙 및 V40 catalog | 필수 배열·종류 enum·버전 제한·오류·익명 접근을 실제 API와 대조 | `docs/api/openapi.json`과 생성 결과 일치. `docs/error-codes.md`가 INT-002와 일치. ERD·DBML·manifest가 V40 열·FK·제약·인덱스와 일치 | 출력 비식별화 |

모두 P0. N은 격리된 DB에서 가입 전후 `user_account`, `device_credential`, `terms_consent_history`, `location_consent_history` 순서의 행 수 차이다. 요청 종료 후 별도 트랜잭션에서 조회한다.

## 7. Cross-cutting scenarios

### Database and transactions

- V40: 존재하지 않는 사용자 참조 및 이력이 있는 부모 삭제(`ON DELETE RESTRICT`)는 실패해야 한다. `terms_type`은 SERVICE·PRIVACY만 허용하며 LOCATION·미지 값·NULL을 거부한다. `terms_version` 1·100자는 성공, NULL·0·101자·공백만·앞뒤 공백/탭은 실패해야 한다.
- 같은 사용자·종류의 후속 행을 추가해 최초 행의 버전·기록 시각이 보존되는지 확인한다. catalog에서 append-only 이력 조회 인덱스의 키 순서·정렬을 대조한다. 인덱스 존재 자체가 UPDATE 방지를 보장하지 않는다.

### Concurrency and idempotency

- INT-006은 sleep 대신 barrier와 제한시간을 쓴다. 두 요청 종료 후 전체 증분과 사용자별 귀속을 함께 확인해 패자의 고아 계정도 찾는다.

### External APIs

- 새 외부 연동 없음. 닉네임 moderation은 기존 double 사용. INT-003에서는 토큰 검증·위치 게이트를 대역으로 바꾸지 않는다.

### Failure recovery and reconciliation

- 커밋 전 실패는 INT-005의 재가입으로, 커밋 후 응답 유실은 INT-006의 재전송으로 검증한다. 운영 이력을 삭제하거나 누락된 동의를 추정하여 복구하지 않는다.

## 8. Test data and isolation

- 지원 국가 시드와 사례별 합성 설치값을 사용한다. 오류 행렬: 필드 생략/null/빈 목록, 한 종류 또는 두 종류 누락(모든 조합), SERVICE 중복으로 한 종류 대체 및 정상 세 건에 중복 추가, 미지 종류. 각 종류의 버전을 이전/불일치/null/빈 문자열/공백만/101자/선행·후행 공백으로 교체한다.
- 오류 이외의 조건은 정상으로 두고 rate limiter를 사례별 격리한다. 역직렬화 오류와 도메인 오류는 각각 문서화된 고정 코드로 단언한다.
- 테스트 전용 PostGIS 컨테이너·격리 스키마와 DB 정밀도에 맞춘 고정 시각을 쓴다. 테스트 전체를 감싸는 롤백으로 서비스 커밋 경계를 숨기지 않는다. 정리는 presence·자식 이력·자격증명 먼저, 계정 마지막으로 한다.
- 토큰·기기 secret은 메모리에서만 전달한다. 성공 응답 원문을 출력하지 않고, 오류 응답·로그에 합성 비밀값이 없는지 값 자체를 출력하지 않고 검사한다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | omo-404-impl | `src/test/java/com/dnd/qello/` 아래 `auth/terms/**`, `auth/service/DeviceRegistrationServiceTest.java`, `FlywayMigrationContractTest.java` | UNIT-001~004 | `./gradlew test` |
| 2 | omo-404-impl | 통합 경로의 `SignupTermsConsentIntegrationTest.java`, `TestTermsAgreements.java`, `DevProfileBootIntegrationTest.java`, `DeviceRegistrationTransactionIntegrationTest.java`, `FlywayMigrationIntegrationTest.java`, `CoordinatePurgeMigrationIntegrationTest.java`, `AccountPersistenceIntegrationTest.java`, `NotificationPreferenceMigrationIntegrationTest.java` | INT-001~007 | 실제 DB·기동·경합·롤백 확인 |
| 3 | omo-404-impl | 통합 경로의 `DeviceAuthIntegrationTest.java`, `NicknameDuplicateModerationIntegrationTest.java`, `AccountWithdrawalIntegrationTest.java`, `AccountWithdrawalSweepIntegrationTest.java`, `NicknameChangeLimitIntegrationTest.java`, `AuthRateLimitIntegrationTest.java`, `ForwardedClientAddressIntegrationTest.java`, `OpenApiSpecificationIntegrationTest.java` | INT-008~009 | `./gradlew integrationTest` 전체 |
| 4 | omo-404-impl | `docs/api/openapi.json`, `docs/error-codes.md`, `docs/product/data-model/` 아래 `DIRECTION_COMMUNICATION_ERD.md`, `direction_communication.dbml`, `schema-manifest.md`; `docs/reports/tests/gh-404-*.md` | 전체 | 스펙·DDL 대조 및 보고 |

통합 경로는 `src/integrationTest/java/com/dnd/qello/`. `LocationConsentConfigurationIntegrationTest`는 수정 없이 실행하고 추가 프로필 검증은 2단계 소유 파일에 둔다. 사람 승인 후 실행자는 `harness-test-run` 및 보고 계약을 먼저 읽는다. `qello-review`는 독립 검증만 수행한다.

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] JUnit 5 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` 모두 통과
- [ ] 스펙 불일치, 틀린 오류 코드, 고아 행, 비밀 노출은 FAIL. 필수 환경이 없으면 BLOCKED로 기록하고 성공으로 대체하지 않음
- [ ] `templates/test-report.md`로 시나리오별 증거·미실행 항목·잔여 위험 및 복구 방법 기록, 독립 리뷰 요청

## 11. Human approval

- Reviewer: 사용자 (대화 세션 t3f)
- Decision: Approved (`"승인"`)
- Approved at: `2026-12-08T21:21:11+09:00`
