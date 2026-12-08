# Test Plan: TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE

> Created at: `2026-12-08T20:57:49+09:00`
> GitHub Issue: `#405`
> Status: Approved

## 1. Objective

스플래시 GET 한 번으로 앱이 자기 플랫폼의 업데이트 기준, 지금 표시할 팝업, 현재 약관 버전을 받는지 검증한다. 잘못된 강제 업데이트와 게시 종료 공지 노출은 응답이 200이어도 실패다.

## 2. Scope

### Included

- 비인증 bootstrap, 운영자 정책 조회·수정 및 공지 생성·수정·비활성화·목록, DB 제약, 인스턴스 내 캐시, 문서 계약.

### Excluded

- `GET /api/v1/notices`, 운영자 웹 콘솔, 다국어, 변경 이력 전용 테이블, “다시 보지 않기” 서버 저장, 안드로이드 저장소, 배포. 인스턴스 간 즉시 무효화는 보장하지 않는다.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| GitHub Issue #405 | 플랫폼별 정책(없으면 null), 활성 팝업 목록, 약관 버전. API 버전은 빌드 번호가 아닌 세 자리 문자열. |
| TASK.md D-405-1/2 | `qello.app.bootstrap.cache-ttl` 기본 `PT60S`. #404 V40 병합 전후 검증을 분리한다(§7). |
| DevicePlatform / SecurityConfiguration / V34·V39 | IOS·ANDROID만 허용. 앱 체인과 OPERATOR 세션 체인을 분리하고 V34에 호출을 남긴다. |
| LocationConsentProperties / #404 | SERVICE=`qello.terms.service-current-version`, PRIVACY=`qello.terms.privacy-current-version`, LOCATION=`qello.location.consent.current-terms-version`. |

승인 시 함께 확정할 세부 규칙: `^\d+\.\d+\.\d+$`에 맞고 각 성분이 0~2147483647인 문자열만 허용한다. 선행 0은 허용하고 출력은 정규화한다(`01.0.0` → `1.0.0`). 팝업은 `[starts_at, ends_at)`에만 보이고 `starts_at DESC, id DESC` 순이다. 제목·본문은 공백만으로 구성할 수 없고 선택 링크는 null 또는 호스트가 있는 절대 HTTPS 주소만 허용한다.

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| 익명 권한 확대 / 호출 기록 누락 | 무단 변경·추적 불가 | 중 | P0 | INT-004에서 응답, DB, 로그 대조 |
| 잘못된 버전 비교·플랫폼 혼선 | 잘못된 업데이트 유도 | 중 | P0 | UNIT-001, INT-001/002/007 |
| 게시 경계·롤백·경합 뒤 오래된 캐시 | 잘못된 공지·정책 노출 | 높음 | P0 | INT-003/005/006/008 |
| migration 충돌·설정 누락 | 기동 실패·약관 표시 오류 | 높음 | P0 | INT-007/009를 rebase 후 반복 |
| 실제 API와 명세 불일치 | 클라이언트 연동 실패 | 중 | P1 | INT-010 및 문서 대조 |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-001 | `1.0`, `1.0.0-beta`, 음수, 앞뒤 공백, `2147483648.0.0` 및 정상 입력 | 파싱·비교 | 잘못된 문자열 거부. `01.0.0` 정규화, `1.9.0 < 1.10.0`, 최소=최신 허용, 역전 거부 | P0 | impl |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-002 | POLICY·GENERAL 및 미등록 카테고리, 동일·역전 기간, 빈 제목·본문, 선택 링크 | 생성·수정 검증 | §3 정상 입력과 null 링크 허용, 잘못된 입력 거부 | P0 | impl |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-003 | 가변 Clock, 호출 횟수를 세는 저장소, 게시 경계 없는 두 플랫폼 | 최초 조회, +59초 반복, +60초 재조회, 다른 플랫폼 조회 | 같은 키 적중 시 추가 호출 0, 만료·다른 키는 새로 로드. TTL 설정 변경 시 새 경계 적용 | P0 | impl |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-004 | 기존 SQL 계약과 해당 단계 신규 migration | FlywayMigrationContractTest 실행 | 기존 승인 SQL 보존, 신규 파일명·정수 6열·키·CHECK 및 트랜잭션 계약 확인 | P0 | impl |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-UNIT-005 | 빈 캐시의 저장소가 첫 조회만 실패 | 같은 키로 재시도 | 실패가 빈 성공값으로 저장되지 않고 두 번째 조회가 정상 복구 | P1 | impl |

## 6. Integration scenarios

아래 검사는 P0(010만 P1)이며 JUnit 5, 실제 필터 체인과 격리된 PostgreSQL을 사용한다.

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-001 | HTTP→DB→JSON | 두 플랫폼에 서로 다른 최소·최신·스토어 값 | 토큰 없이 IOS/ANDROID 번갈아 GET; 별도 빈 정책 fixture로 GET; 플랫폼 누락·미등록 요청 | 각각 200과 자기 값, 행이 없으면 `versionPolicy: null`(키 생략 아님); 누락·오입력 400 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-002 | 운영자 HTTP→DB | 정상 세션+CSRF | 최소/최신 `1.9.0`/`1.10.0`, 같은 값, 역순 및 UNIT-001 입력과 숫자 JSON 전송 | 정상 수정·조회는 정규 문자열과 대응하는 정수 6열, 역순·형식·타입 오류는 400이며 이전 행 유지 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-003 | 게시 쿼리·캐시 | 미래/게시 중/종료/비활성/비팝업 및 시작 시각 동률 공지 | GET 후 TTL 내에서 Clock을 다음 시작·종료 경계로 이동해 다시 GET | 매번 active와 show_as_popup이 모두 true이고 `starts_at <= now < ends_at`인 ID만 §3 순서로 반환; 없으면 빈 배열 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-004 | appApiSecurityFilterChain·operatorReportCaseSecurityFilterChain·V34 | 익명·사용자 JWT·권한 부족 세션·정상 운영자 세션 | `/api/v1/app/bootstrap` GET/POST와 보호된 인접 경로, `/api/v1/operator/**` 조회 및 변경을 신원·CSRF별 호출 | 익명 공개는 해당 GET만. 운영자 조회 익명 401, 변경도 유효 CSRF만 주면 401, JWT만으로 401/403, 역할 부족·정상 세션의 CSRF 누락 변경 403. 거부 시 업무 행 불변. 정상 호출마다 OperatorAccessLogFilter가 `operator_access_log`에 운영자·method·path·status가 맞는 호출 1건 기록; `operator_action_audit`(V20) 미사용 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-005 | HTTP·캐시·실제 저장소 | 경계 없는 공지로 양 플랫폼 예열, 조회 호출 계측 | TTL 직전·정각 GET; 이어서 정책 수정과 공지 생성→수정→비활성화를 각각 커밋한 직후 GET | 적중 시 DB 재조회 0, 만료 시 증가. 시계를 더 진행시키지 않아도 변경 정책은 해당 플랫폼에, 공지 변경은 양쪽에 반영. 운영자 목록에는 비활성 행이 남음 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-006 | 서비스 트랜잭션·캐시 | 커밋된 정책·공지를 예열 | 별도 쓰기 트랜잭션에서 수정·flush 후 롤백, 다른 연결에서 커밋 전후와 동일한 방식으로 롤백 전후 GET | 미커밋 값 노출 없음. 롤백 후 DB와 응답은 원본, 다음 정상 커밋 직후에는 새 값 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-007 | Flyway·PostgreSQL | §7 단계별 새 DB | migrate 2회, catalog 검사, JDBC 직접 삽입 | 1..N 연속·재실행 적용 0. 플랫폼 중복·미등록, 최소 tuple > 최신 tuple, 잘못된 category, 시작=종료·역전은 제약 위반. 두 플랫폼, 최소=최신, 1.9.0→1.10.0 정상 삽입 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-008 | 두 쓰기 연결·지연된 캐시 로더 | 동일 플랫폼, 구별되는 정책 두 세트 | §7 barrier로 동시 수정과 구값 재채움 순서를 각각 강제 | 커밋 종료 후 1행, 완전한 한 세트이며 새 GET과 DB 일치; 지연된 구값이 캐시에 남지 않음 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-009 | 환경 설정→bootstrap | §3 세 키에 서로 다른 값, 별도 컨텍스트에서 하나씩 제거(프로필 기본값도 제거, 위치 수집 비활성) | 첫 GET의 세 키 검사 | 설정값 그대로, 미지정 키만 명시적 null. #404 병합 후 실제 바인딩으로 반복 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-010 | 생성 OpenAPI·문서 | 런타임 명세와 체크인 스냅샷 | 공개 GET 및 운영자 작업별 경로·보안·요청·nullable 응답·오류 대조 | 공개 GET 인증 불필요, 운영자는 세션 보호, 목록 앱 API 없음. `docs/api/openapi.json`과 일치; APP 오류·모델은 §10 검토 | §8 |
| TEST-PLAN-GH-405-APP-BOOTSTRAP-NOTICE-INT-011 | 운영자 공지 API·DB | 정상 운영자, 기존 공지 | 생성과 수정 각각에 UNIT-002 행렬 적용 | 유효한 두 카테고리와 선택 링크 저장·목록 조회, 나머지 400 및 APP 코드, 거부 시 행 수·내용 불변 | §8 |

## 7. Cross-cutting scenarios

### Database and transactions

- `FlywayMigrationIntegrationTest`는 #404 병합 전 임시 `V40__add_app_version_policy_and_notice.sql`로 1..40, 병합 후 `./harness sync`에서 `V41__add_app_version_policy_and_notice.sql`로 승격해 #404 V40 → #405 V41 순의 1..41을 검사한다. 각 단계에서 전체 단위·통합 테스트 실행. 임시 V40은 배포하지 않고 최종 검증에 임시 DB를 재사용하지 않는다.
- `app_version_policy`의 플랫폼 PK/UNIQUE와 `(minimum_supported_major, minimum_supported_minor, minimum_supported_patch) <= (latest_major, latest_minor, latest_patch)` CHECK, `notice`의 category 및 `starts_at < ends_at` CHECK를 API 밖에서도 검증한다. 실패할 insert마다 트랜잭션을 분리한다.

### Concurrency and idempotency

- INT-008: 시작 latch로 정책 수정 두 건을 동시에 풀고 각 결과를 수집한다. 최소·최신·스토어 값이 서로 섞이면 실패다. 별도 케이스에서 첫 GET의 구값 읽기 이후 캐시 저장 직전에 멈추고 운영자 변경 커밋·무효화 후 로더를 재개한다. 이후 새 요청이 구값을 받으면 실패다. 읽기/쓰기를 직렬화하는 설계라면 실제 허용 순서를 관측하고 양쪽 완료 후 같은 판정을 한다.

### External APIs

- 외부 호출·공유 캐시 없음. 링크와 store_url은 값만 검증하며 접속하지 않는다.

### Failure recovery and reconciliation

- UNIT-005·INT-006으로 조회 장애와 롤백 이후 DB를 기준으로 복구하는지 확인한다. 커밋 이후 무효화하거나 동등한 정합성을 보장해야 한다. 다른 인스턴스의 구값은 TTL까지 남을 수 있다.

## 8. Test data and isolation

- Fixtures: 두 플랫폼, 고정 시각의 공지, 기존 운영자 통합 테스트와 동일한 테스트 전용 세션·CSRF 흐름.
- Database isolation: 일회용 테스트 DB만 사용. HTTP와 다른 연결에서도 읽도록 fixture를 먼저 커밋한다. V34는 독립 커밋되므로 테스트 트랜잭션 롤백에만 의존하지 않는다.
- Clock/randomness: 인스턴스별 가변 Clock, sleep 없이 경계 재현. 경합은 제한 시간 있는 latch/future, 시간 초과 자체도 실패.
- External API doubles: 불필요. 캐시 단위 테스트만 가짜 저장소, 통합 조회 계측은 실제 저장소 호출을 위임한다.
- Cleanup: 커밋된 fixture와 감사 기록은 격리 DB 폐기로 정리. 테스트마다 Clock·캐시·계측·세션 초기화, 경합 worker는 finally에서 해제·종료한다.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | omo-405-impl | `src/test/java/com/dnd/qello/app/**`, `src/test/java/com/dnd/qello/FlywayMigrationContractTest.java` | UNIT-001~005 | `./gradlew test` |
| 2 | omo-405-impl | `src/integrationTest/java/com/dnd/qello/FlywayMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/CoordinatePurgeMigrationIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/AccountPersistenceIntegrationTest.java`, `src/integrationTest/java/com/dnd/qello/NotificationPreferenceMigrationIntegrationTest.java` | INT-007 | `./gradlew integrationTest` |
| 3 | omo-405-impl | `src/integrationTest/java/com/dnd/qello/AppBootstrapApiIntegrationTest.java` | INT-001/003/005/009 | `./gradlew integrationTest` |
| 4 | omo-405-impl | `src/integrationTest/java/com/dnd/qello/OperatorAppPolicyAndNoticeIntegrationTest.java` | INT-002/004/006/008/011 | `./gradlew integrationTest` |
| 5 | omo-405-impl | `src/integrationTest/java/com/dnd/qello/OpenApiSpecificationIntegrationTest.java`, `docs/api/openapi.json`, `docs/error-codes.md`, `docs/product/data-model/schema-manifest.md`, `docs/product/data-model/DIRECTION_COMMUNICATION_ERD.md`, `docs/product/data-model/direction_communication.dbml`, `docs/reports/tests/gh-405-*.md` | INT-010 및 전체 증거 | §10 |

위 순서는 사람 승인 후에만 실행한다. 독립 리뷰(qello-review)는 수정 없이 증거를 검토한다. #404 병합 시 공통 파일의 기존 계약을 보존한다.

## 10. Completion criteria

- [ ] 모든 P0 시나리오 구현
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 단위 테스트 통과
- [ ] 통합 테스트 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성
- [ ] P1 포함 모든 ID의 결과를 기록한다. 테스트 클래스 헤더는 정확한 ISO 8601 생성 시각·원본 시나리오 ID를 사용한다. 실행 전 harness-test-run 및 reporting 계약 확인.
- [ ] `docs/error-codes.md`의 APP 약어·고유 코드·HTTP 상태가 실제 오류 응답과 일치. ERD·DBML·manifest의 두 테이블, 타입, 키, null 허용 및 제약이 최종 catalog와 일치.
- [ ] 임시 V40과 최종 V41 실행 증거를 구분하고 최종 약관 설정 확인. `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` 통과.
- [ ] 실패는 FAIL, 환경 미비·#404 미병합으로 최종 검증 불가는 BLOCKED로 기록한다. 실행하지 않은 항목은 통과로 집계하지 않는다. 보고서는 앱·DB·인프라·동시성·트랜잭션·외부 API·복구 위험을 구분한다.

## 11. Human approval

- Reviewer: 사용자 (대화 세션 t3f)
- Decision: Approved (`"승인"`, §3 세부 규칙 포함 확정)
- Approved at: `2026-12-08T21:21:11+09:00`
