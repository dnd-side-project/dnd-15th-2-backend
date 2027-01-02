# Test Plan: TEST-PLAN-GH-479-APP-VERSION-GATE

> Created at: `2027-01-02T14:44:42+09:00`
> GitHub Issue: `#479`
> Status: Approved

## 1. Objective

실행 중인 앱의 최소 지원 버전을 올렸을 때, 재시작이나 토큰 갱신 없이 다음 목록 조회와 질문 등록부터 막히는지 검증한다. 거절된 질문은 저장되지 않아야 하고, 앱은 공개 bootstrap에서 업데이트 정보를 받을 수 있어야 한다. 401로 잘못 응답하면 Android가 재발급 실패로 계정을 지울 수 있다.

## 2. Scope

### Included

- 앱 보안 체인의 요청 검사, 공통 오류 본문, 플랫폼별 정책과 캐시, 기존 인증·업무 동작, 오류 코드 문서와 OpenAPI 생성물.
- 운영자·관리·문서 경로는 기존 동작이 유지되는지만 검증한다.

### Excluded

- 앱 구현·오프라인 화면, 실제 운영 정책·배포·인프라, 스키마·토큰 claim 변경, 다른 인스턴스로의 무효화 전파 구현. 이 문서는 계획이며 테스트 작성·실행 승인이나 배포 승인이 아니다.

## 3. Source requirements

| Source | Requirement / acceptance criterion |
| --- | --- |
| #479 본문 및 댓글 2건 | 최초 두 목록 200, 후속 RC-06 · APP-10(BUG-022)에서 정책 상향 뒤 등록 202 및 1행 저장까지 재현. 후속 절차를 회귀 기준으로 한다. |
| TASK.md Contract decisions 1–8 및 계약 댓글 | 호환 기간 없음. 누락·오류 400, 최소 미만 426, 조회 실패 503, 정책 없음은 형식 검사 후 통과. 인증보다 먼저 적용. Android #98 병합 후에만 서버 배포. |
| SecurityConfiguration, AuthEntryPoints, ApiErrorResponseFactory, ADR-0003(제안) | 실제 체인과 공통 오류 응답을 기준으로 하며 인증·인가 규칙을 바꾸지 않는다. |
| V41__add_app_version_policy_and_notice.sql, AppVersion, VersionPolicyRepository, OperatorAppService | 플랫폼 PK, 음이 아닌 정수 세 성분, 최소 ≤ 최신. 기존 비교와 커밋 후 캐시 무효화를 재사용한다. |

### 계획에서 확정할 검사 규칙

1. `SecurityConfiguration.appApiSecurityFilterChain`(@Order(3))에서만 `new AppVersionGateFilter(...)`를 `addFilterAfter(..., CorsFilter.class)`로 연결한다. 기존 운영자 필터처럼 `OncePerRequestFilter` 자체를 `@Component`나 `@Bean`으로 노출하지 않는다. 서블릿 자동 등록과 이중 실행을 예방한다. 앞선 health·문서·admin·operator 체인과 fallback에는 넣지 않는다.
2. `shouldNotFilter`는 OPTIONS 전체 또는 **GET + 컨텍스트 경로를 제외한 요청 URI가 정확히 `/api/v1/app/bootstrap`**일 때만 참이다. 쿼리는 비교하지 않는다. `permitAll`과 경로 상수를 공유하고, prefix·suffix·슬래시 정리·임의 디코딩을 쓰지 않는다. 예외는 버전 검사만 생략하며 bearer 처리나 MVC 검증까지 건너뛰지 않는다.
3. `getHeaders`로 헤더별 값이 정확히 하나인지 확인한다. `X-App-Platform`부터 `ANDROID`/`IOS` 대소문자 그대로 검사한다. 누락·빈 값·미지원·반복은 신규 `APP-VAL-004`(현재 001~003 사용). 이후 `X-App-Version`은 `AppVersion.parse`로 검사하고 누락·반복·파싱 오류는 `APP-VAL-001`. 동일 값 반복과 쉼표로 합쳐진 값도 거절한다. 둘 다 틀리면 플랫폼 오류 하나만 반환한다. 모두 400, `errorDetail.field`는 해당 헤더명. 형식 실패 시 캐시를 호출하지 않는다.
4. `BootstrapCache.get(platform).versionPolicy()`가 null이면 통과한다. 그 외에는 `compareTo(minimumSupportedVersion) < 0`만 426 `APP-APP-001`이다. 최신 버전은 차단 기준이 아니다. 헤더는 호환성 정보일 뿐 사용자 인증이나 플랫폼 증명이 아니다.
5. `AuthEntryPoints.write`를 `common/web/ApiErrorResponseWriter`로 추출해 인증 진입점과 필터가 함께 사용한다. 기존 factory와 ObjectMapper로 `application/json`, UTF-8, HTTP 상태, `status=ERROR`, `message`, `errorDetail.{code,field,reason}`, ISO 시각 `timestamp`를 검증한다. 필드 없는 오류는 기존 null 직렬화 규칙을 따른다. 원문 헤더·예외 메시지·인증 정보는 반사하지 않는다.
6. MVC advice는 앞단 필터 예외를 처리하지 않는다. **캐시 조회 구간만** 감싸 재시도 소진 `AppException`과 DB·트랜잭션 장애 등 조회 실패를 503 `APP-INFRA-001`로 작성하고 즉시 반환한다. 파싱 오류와 후속 `chain.doFilter`는 이 범위 밖에 둔다. 실패를 정책 없음으로 해석하지 않는다.

## 4. Risk inventory

| Risk | Impact | Likelihood | Priority | Evidence needed |
| --- | --- | --- | --- | --- |
| bearer가 먼저 거절하거나 CORS가 누락됨 | 계정 소실 위험·브라우저 오류 판독 불가 | 높음 | P0 | 만료 토큰 대조, 허용 origin의 426 및 체인 순서 |
| 공개 경로 과다 예외·전역 필터 등록 | 우회 또는 운영자·관리 장애 | 중간 | P0 | 변형 경로, 실제 체인별 필터 수와 무헤더 요청 |
| 문자열 비교·정책 혼선·오래된 값 재사용 | 차단 누락 또는 정상 앱 차단 | 높음 | P0 | 숫자 경계, 정책 변경 전후 동일 토큰과 bootstrap |
| 응답만 차단하고 쓰기가 실행됨 | 질문·계정·이벤트 변경 | 높음 | P0 | 정상 양성 대조, 커밋된 DB 전후 비교 |
| 만료 동시 조회·공지 장애 전파 | 커넥션 고갈·앱 전반 503 | 중간 | P0 | 플랫폼별 로더 횟수, 실패 후 복구 |
| 기본 헤더가 누락 테스트를 가림·문서가 기존 오류를 덮음 | 회귀 미탐지 | 중간 | P1 | 원시 요청, 전체 operation 검사 및 산출물 diff |

## 5. Unit scenarios

| Scenario ID | Given | When | Then | Priority | Owner |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-001 | 최소 1.9.0, 최신 1.11.0 | 1.8.99, 1.9.0, 1.9.1, 1.10.0, 1.11.0, 2.0.0 및 최소 1.10.0에 1.9.0 입력 | 미만만 426·체인 0회, 같음·권장·초과는 체인 1회. 01.09.0은 동등 | P0 | U |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-002 | 원시 요청 | 각 헤더 생략·빈 값·공백, WEB·ios, 버전 1.2·음수·접미사·2147483648, 같은 값/다른 값 중복·쉼표 병합, 동시 오류 | §3 순서의 400·코드·field, 캐시와 체인 0회. 0.0.0과 2147483647.0.0은 유효 | P0 | U |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-003 | Android만 정책 존재 | 같은 버전으로 두 플랫폼 교차 요청, 미설정 쪽에 잘못된 버전도 전송 | 해당 플랫폼만 조회, Android 426·iOS 통과·잘못된 값 400 | P0 | U |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-004 | 캐시가 재시도 소진, DataAccessResourceFailureException, 트랜잭션 시작 실패를 각각 발생 | 유효 헤더로 호출 후 복구, 통과한 체인에서도 별도 예외 발생 | 조회 실패만 503·체인 0회, 복구 시 통과, 하위 예외는 변환하지 않음 | P0 | U |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-005 | 루트 및 비어 있지 않은 contextPath | 정확한 GET+쿼리, OPTIONS와 HEAD·POST·끝 슬래시·하위/유사 경로 비교 | 앞 두 경우만 캐시 없이 통과, 나머지는 헤더 없으면 400 | P0 | U |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-006 | 고정 Clock과 실제 공통 writer | 400·426·503 및 기존 401·403·CSRF·제한 세션 응답 직렬화 | §3 본문·시각·인코딩, 기존 인증 코드 불변, 내부 오류 표식 미노출 | P0 | U |
| TEST-PLAN-GH-479-APP-VERSION-GATE-UNIT-007 | 60초 TTL, 두 플랫폼, 제어 가능한 로더 | 59초 적중 후 60초 정각 동일 플랫폼 동시 8건, 로드 중 반대 플랫폼 요청 및 별도 무효화 경합 | 안정된 세대당 동일 플랫폼 로드 1회, 다른 플랫폼 진행, 이전 세대 결과 폐기. 조기 게시 경계·TTL 0·3회 소진·실패 후 복구 유지 | P0 | C |

## 6. Integration scenarios

| Scenario ID | Components | Setup | Action | Expected result | Cleanup |
| --- | --- | --- | --- | --- | --- |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-001 | P0 G · 실체인+DB | Android 1.0.0, 최소 1.0.1, 유효 USER bearer | GET `/api/v1/direction/inbox`와 GET `/api/v1/direction/posts` | 각각 426 `APP-APP-001`, 본문에 목록 없음. 지원 버전은 같은 토큰으로 각각 200 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-002 | P0 G · 질문 쓰기 | 001 조건, 실제 등록 가능한 본문과 새 Idempotency-Key | POST `/api/v1/direction/posts`를 구버전으로 두 번, 이어 같은 키로 지원 버전 요청 | 매번 426 후 `direction_post` 행 수와 관련 이벤트 불변. 지원 시 202·정확히 1행 증가 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-003 | P0 G · JWT | 실제 서명한 만료 토큰, 무토큰, 잘못된 역할 | 보호된 목록에 구버전과 지원 버전으로 각각 요청 | 구버전 모두 426, 지원 버전은 순서대로 401·401·403. 만료+헤더 누락은 400 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-004 | P0 G · 가입 | 신규 설치와 유효 약관 동의 | POST `/api/v1/auth/devices` 구버전 후 지원 버전 | 426·계정/기기/동의 이력 증가 없음, 동일 입력 지원 시 201 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-005 | P0 G · 재발급 | 유효한 기존 설치 자격 | POST `/api/v1/auth/token` 구버전 후 지원 버전 | 401 아닌 426·발급 데이터 없음·기기 자격 행 전체 불변, 기존 자격 그대로 200 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-006 | P0 G · 탈퇴 | 활성 계정과 푸시·위치·미발송 데이터, 별도 탈퇴 유예 계정 | `/api/v1/users/me/withdrawal`에 각각 POST 요청·DELETE 철회 | 구버전 각각 426, 계정 상태·시각·연관 행 불변. 지원 버전에서 기존 요청·철회 성공 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-007 | P0 G · 운영자+공유 캐시 | 최소 1.0.0, 앱 1.0.0, 두 목록 200으로 예열 | 운영자 PUT `/api/v1/operator/app/version-policies/ANDROID`로 최소 1.0.1 커밋 후 즉시 001·002의 거절 요청, bootstrap 조회, 최소 원복 | 재로그인·수동 invalidate·TTL 대기 없이 같은 토큰으로 426·저장 0건, 정책·스토어 일치, 완화 직후 목록 200·등록 202. 롤백한 상향은 영향 없음 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-008 | P0 G · 정책 분리 | Android만 최소 1.10.0, iOS 미설정 후 최소 1.9.0 설정 | 1.9.0과 1.10.0 교차 조회, 최신은 1.11.0. 무정책 때 무헤더도 전송 | Android만 1.9.0 차단, 나머지 유효 요청 200, 무헤더 400. 반대로 iOS만 상향해 독립성 확인 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-009 | P0 G · 원시 MockMvc | 자동 헤더 없음 | §3 누락·오류·중복·동시 오류를 목록과 가입에서 재현 | 인증·업무 검증보다 앞서 400과 정확한 코드·field, 쓰기 없음 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-010 | P0 F · 조회 장애 | 빈 캐시에서 로더 대역으로 §5 UNIT-004 실패 각각 주입 | 유효한 질문 등록 시도 후 장애 제거, 같은 키 재시도 | 공통 503 `APP-INFRA-001`, 500·401·저장 없음. 복구 후 실제 정책대로 202 또는 426, 실패 결과 미캐싱 | B |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-011 | P0 G · 공개 경계 | 최소 미만 정책, bearer 없음 | 정확한 GET bootstrap에 platform 쿼리와 무헤더/구버전/잘못된 헤더, 쿼리 누락도 비교. POST·HEAD·끝 슬래시·접미 경로는 구버전 | 정상 쿼리는 200·최소/최신/스토어, 쿼리 누락은 기존 MVC 400. 변형은 426, 방화벽 차단 형태는 선행 거절 허용하되 우회 성공 금지 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-012 | P0 H · CORS | 허용·불허 origin, 두 헤더 포함 preflight | 무헤더 OPTIONS와 실제 구버전 GET, 유효 버전 무토큰 GET | 허용 preflight 200·요청 헤더 허용, 일반 OPTIONS도 게이트 미적용. 허용 426·401 모두 Allow-Origin 유지, 불허 origin에는 없음 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-013 | P0 G · 체인 분리 | 실제 FilterChainProxy 및 서블릿 등록 확인 | 앱과 운영자 체인 비교, 앱 헤더 없이 운영자 정책 GET·로그인·관리·문서 기존 회귀 실행 | 앱만 CorsFilter < 게이트 1개 < BearerTokenAuthenticationFilter, 독립 서블릿 등록 0개. 운영자 세션 정상 200·미인증 401·CSRF 거절 유지, 노출 설정 불변 | A |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-014 | P1 H · 기존 호출 | §9의 지원 헤더 적용 | 전체 통합 테스트와 기존 standalone 단위 테스트 실행 | 기존 성공·인증 실패·업무 오류·감사·한도 단언을 바꾸지 않고 통과 | 기존 정리 유지 |
| TEST-PLAN-GH-479-APP-VERSION-GATE-INT-015 | P0 D · springdoc | 문서 활성 테스트 프로필 | 전체 path와 HTTP method 순회 후 생성물 재검사 | §9의 포함·제외, 오류 스키마·설명, 보안 요구·기존 파라미터 보존 | 생성물 diff 검토 |

## 7. Cross-cutting scenarios

### Database and transactions

- `BootstrapSnapshotLoader.load`는 read-only `REQUIRES_NEW` + `REPEATABLE_READ`다. 외부 테스트 트랜잭션의 미커밋 행은 보이지 않는다. 정책과 사용자 픽스처를 먼저 커밋한다. `OperatorAppService`의 `afterCommit` 무효화는 실제 커밋과 별도 강제 롤백 양쪽에서 확인한다.
- 거절 전후 별도 JDBC 조회로 `direction_post`, `post_audience`, `post_recipient`, `outbox_event`, `user_account`, `device_credential`, `terms_consent_history`, `location_consent_history`의 해당 행 수와 수정 가능한 행 내용을 비교한다. 탈퇴는 `push_device`, `notification_delivery`, `active_user_presence`도 포함한다. 응답이나 테스트 종료 롤백만으로 무변경을 판단하지 않는다.

### Concurrency and idempotency

- `AppBootstrapController`와 게이트는 동일한 `BootstrapCache` 빈을 쓴다. 별도 정책 캐시는 426 직후 bootstrap이 다른 최소 버전을 보일 수 있어 제외한다. 적중 시 DB 호출 0회, 미스 시 정책·팝업·다음 팝업 경계 조회와 세 약관 일정 계산이 함께 발생한다. 약관은 설정에서 읽는다. 공지 조회 장애도 게이트에 영향을 준다.
- 현재 `get`은 잠금 밖에서 `loader.load`를 호출해 만료 시 중복 조회가 가능하다. 플랫폼별 로드 잠금 안에서 캐시를 다시 확인해 병합한다. 전역 모니터로 DB I/O를 감싸지 않고 `invalidate()`와 세대 검사, 게시 경계 재시도를 유지한다. latch로 첫 로드를 멈추고 동시 진입·반대 플랫폼 완료·무효화 가능 여부를 제한 시간 안에 확인한다. sleep 대신 Clock을 이동하고 executor를 종료한다.
- TTL 0은 순차 호출도 재조회한다. 동시 1회 기준은 양수 TTL·안정 세대에 한한다. 거절한 쓰기는 멱등 키를 소비하지 않는다.

### External APIs

- 정책 판정은 외부 호출이 없다. 스토어 정보는 픽스처와 응답 값만 비교하고 접속하지 않는다. 거절 경로에서 발송·검수 등 후속 작업이 생성되지 않는지 확인한다.

### Failure recovery and reconciliation

- 재시도 한도 3회 소진과 DB 예외를 구별해 주입한다. 실패 직후 다음 정상 요청이 새로 로드되는지, 대기 요청이 교착하지 않는지 확인한다. 과거 스냅샷으로 허용하거나 부분 저장을 보정하는 경로는 두지 않는다.

## 8. Test data and isolation

- Fixtures: `DeviceAuthIntegrationTest`의 실제 발급·서명 방식, `DirectionMatchingWorkerIntegrationTest`의 질문·위치·동의 조건, `AccountWithdrawalIntegrationTest`의 계정 상태, `OperatorAppPolicyAndNoticeIntegrationTest`의 세션·OTP·CSRF 흐름을 사용한다. 만료는 허용 시차 밖으로 발급·만료 시각을 함께 옮긴다. JWT 후처리기로 인증 순서를 대체하지 않는다.
- Database isolation: 격리 PostGIS 컨테이너와 테스트별 설치·멱등 키 사용. 플랫폼 PK를 공유하므로 정책 변경 테스트는 직렬화하고 워커의 독립 쓰기를 차단한다.
- Clock/randomness: 단위는 고정/가변 Clock, 통합은 발급기와 검증기 기준 시각을 맞춘다. 최신 ≥ 최소를 유지한다.
- External API doubles: 장애 주입은 별도 테스트 컨텍스트의 로더에 한정한다. 실 운영 서비스는 호출하지 않는다.
- Cleanup: A = 각 테스트 전후 정책·공지 픽스처 원복 및 캐시 비우기, 생성한 업무 행을 FK 역순으로 정리하고 세션·시계 복구. 007 도중 직접 캐시를 비우지 않는다. B = A와 로더 대역 초기화. 민감 행은 메모리에서 동등성만 비교하고 실패 출력도 마스킹한다.

실제 자격 증명이나 `.env` 값을 기록하지 않는다.

## 9. Execution contracts

| Order | Executor | Owned files | Scenario IDs | Verification |
| --- | --- | --- | --- | --- |
| 1 | G | 통합 `AppVersionGateIntegrationTest.java` | INT-001~009, 011, 013 | 현재 코드로 정상 대조군부터 확인한 뒤 001·002·007의 200/202 대 기대 426 실패를 먼저 기록한다. 새 클래스 참조 없이 HTTP로 재현한다. |
| 2 | F | 통합 `AppVersionGateFailureIntegrationTest.java` | INT-010 | 로더 실패가 아직 503으로 차단되지 않는 것을 확인한다. |
| 3 | H | 통합 `AppRequestHeaders.java` 및 아래 30개 파일 전담 | INT-012, 014 | 명시적 지원 헤더를 적용하고 CORS 426 실패와 기존 단언의 기준선을 기록한다. |
| 4 | C | 단위 `app/BootstrapCacheTest.java`, 본체 `app/service/BootstrapCache.java` | UNIT-007 | 중복 로드 실패를 먼저 확인하고 플랫폼별 병합 후 기존 캐시 회귀까지 실행한다. |
| 5 | U | 단위 `app/web/AppVersionGateFilterTest.java`, `auth/web/AuthEntryPointsTest.java`; 본체 `app/web/AppVersionGateFilter.java`, `app/error/AppErrorCode.java`, `common/web/ApiErrorResponseWriter.java`, `auth/web/AuthEntryPoints.java`, `auth/config/SecurityConfiguration.java`; `docs/error-codes.md` | UNIT-001~006, INT-001~014 재검증 | 단위 실패를 먼저 작성한다. 새 타입은 최소 골격으로 컴파일 후 동작 실패를 확인하고 writer·검사·체인 순으로 구현한다. |
| 6 | D | 통합 `OpenApiSpecificationIntegrationTest.java`, 본체 `app/config/AppOpenApiConfiguration.java`, `docs/api/openapi.json` | INT-015 | 공통 헤더·응답 부재로 실패하는 단언부터 추가하고 아래 방식으로 생성·검증한다. |
| 7 | 독립 검증자 | 소스 수정 없이 검증 증거와 `templates/test-report.md` 기반 별도 보고서 | 전 항목 | 전체 명령 결과와 미검증 위험을 기록하고 사람에게 전달한다. |

사람 승인 후에만 `omo-479-impl`이 G/F/H/C/U/D 역할을 순서대로 수행한다. 경로 기준은 `src/{integrationTest,test,main}/java/com/dnd/qello/`다. 단계 간 파일을 공유하지 않는다. RED는 의도한 응답·상태·호출 횟수의 단언 실패이며 환경 오류나 컴파일 실패는 증거가 아니다.

### H 소유: 요청 보완 목록

아래 이름은 모두 `IntegrationTest.java`로 끝난다. 공통 지원은 **요청별 선택 적용**한다. MockMvc는 `.with(...)`, 실 HTTP는 같은 값의 builder/HttpHeaders를 사용한다. 플랫폼은 픽스처와 맞추고 버전은 해당 정책 이상으로 둔다. 전역 `defaultRequest`, 필터 비활성화, 누락값 자동 보충은 금지한다. 누락·중복 검증은 지원 함수를 쓰지 않는 요청으로 보낸다.

| 호출 방식 | 파일명에서 공통 접미사를 뺀 목록 | 적용 지점 |
| --- | --- | --- |
| MockMvc 계정·기기 | AccountWithdrawal, AccountWithdrawalSweep, AuthRateLimit, DeviceAuth, NicknameChangeLimit, ProfileImage, PushDeviceRegistration, NotificationPreferenceApi | 가입·재발급·탈퇴·철회 포함 앱 요청만 |
| MockMvc 위치·질문 | ActiveUserPresenceApi, CoordinateProtectionFailure, DirectionMatchingWorker, FeedMediaViewUrl, LocationCollectionGateDisabled, LocationConsentApi, LocationConsentConfiguration, LocationConsentPersistence, direction/LocationUsageRecord | 공통 요청 빌더와 직접 호출 모두. 스토리지 직접 요청은 제외 |
| MockMvc 프로필·지원 | DevModerationScheduledDelivery, DevProfileBoot, QelloLocalProfile | 첫 파일 안의 `DevModerationIntegrationSupport.api()` 한 곳에서 `DevModerationFlowIntegrationTest`까지 처리. 후자 파일은 수정하지 않는다. |
| MockMvc 혼합 체인 | CorsConfiguration, HttpRequestLoggingSecurity, OperatorAccessLog, OperatorAppPolicyAndNotice, OperatorLogin, OperatorSessionLifetime | OPTIONS 제외 실제 앱 요청. GET token, 로깅 probe, `/api/v1/anything`, POST bootstrap과 위치 동의 조회의 기존 인증 단언 유지. 운영자 요청에는 넣지 않는다. |
| JDK HttpClient | ForwardedClientAddress, SignupTermsConsent, TermsRevisionSwitch | 앱 요청만. Signup의 별도 포트 가입도 포함 |
| TestRestTemplate | ObservabilityEndpointExposure | 앱·관리 포트 양쪽 inbox 401 대조에만 적용. actuator는 그대로 |

`ObservabilityMeterContractIntegrationTest`는 상태 무관 타이머 등록용이라 헤더가 필수는 아니다. `AppBootstrapApiIntegrationTest`의 GET, 문서 조회, 운영자 전용 요청은 무헤더 유지. `src/test`의 `MockMvcBuilders.standaloneSetup` 및 `MockMvcTestSupport.standalone`은 보안 체인이 없어 헤더 변경 대상이 아니다.

### D 소유: 문서 계약

- `AppOpenApiConfiguration`의 기존 nullable 처리와 별도 `OpenApiCustomizer` 빈에서 path와 method를 함께 순회한다. 전역 `OpenApiConventionCustomizer`의 JSON·400·500 기본값은 유지한다. `/api/**` 중 operator 경로 세그먼트, 정확한 GET bootstrap, OPTIONS를 제외하고 공개 가입·재발급까지 적용한다.
- 필수 `in: header` 두 개를 각각 한 번만 추가한다. 플랫폼 enum, 버전 세 정수 패턴·범위, 중복 금지와 우선순위를 명시한다. 400 두 코드, 426, 503의 코드·설명·JSON `#/components/schemas/ApiErrorResponse` 참조를 검증한다. 기존 가입 400과 미디어 확인 503 설명에는 덧붙이고 기존 인증 요구·Idempotency-Key·성공 응답은 보존한다. 제외 경로는 게이트 전용 추가분만 없어야 한다. bootstrap 자체의 400·503과 platform 쿼리는 유지한다.
- Docker 준비 후 `./gradlew integrationTest --tests "*OpenApiSpecificationIntegrationTest" --rerun-tasks`로 `writesSpecificationArtifact`를 실행한다. `git diff -- docs/api/openapi.json`과 생성 파일 파싱으로 대상 전체를 대조한다. 기록 후 다시 읽는 기존 단언만으로 계약 검증을 대신하지 않는다. 직접 편집 금지. #480이 먼저 합쳐지면 동기화 후 코드 충돌을 해소하고 재생성한다.

## 10. Completion criteria

- [ ] 모든 P0·P1 시나리오 구현 및 변경 전 실패와 변경 후 성공 증거 확보
- [ ] 모든 테스트 메서드에 `@DisplayName`
- [ ] 테스트 클래스 헤더의 timestamp와 source scenario 검증
- [ ] 승인 후 `harness-test-run` 및 `references/reporting.md` 확인. Java 21, JUnit 5로 `./gradlew test` 통과
- [ ] `./gradlew integrationTest` 및 §9 생성물 검증 통과
- [ ] `./gradlew javaConventionCheck`, `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check` 통과
- [ ] 잠재 문제 분석
- [ ] 테스트 보고서 생성. 응답·DB·캐시·문서 불일치나 필수 검사 실패는 FAIL, 승인·환경 부족은 BLOCKED. 생략을 PASS로 처리하지 않는다.
- [ ] Android #98 병합 뒤 별도 격리 QA에서 RC-06 · APP-10을 같은 세션으로 재검증한다. 이 계획으로 배포하지 않는다.

## 11. Human approval

- Reviewer: Byuntil
- Decision: 승인. 발언 `"테스트 계획과 세 가지 모두 승인, 구현 진행해줘"`
- Approved at: `2027-01-02T14:49:06+09:00`

### 승인된 결정

- 플랫폼 오류 코드 `APP-VAL-004`, 중복 헤더 거절, 공유 캐시의 플랫폼별 동시 조회 병합과 §9의 파일 범위를 승인했다.
- 공유 캐시 미스 때 공지 조회 장애가 앱 API의 503으로 이어지는 영향을 수용한다.
- 브라우저나 API 도구로 앱 API를 직접 호출할 때도 두 헤더가 필요하다.
- “직후”는 같은 인스턴스 기준이다. 다른 인스턴스는 기본 TTL 60초까지 이전 정책을 볼 수 있으며 이번 범위에서 바꾸지 않는다.
