# 약관 시행일 전환 Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 미리 배포한 약관 버전이 시행 시각에 자동으로 현재 버전이 되고, 일반 개정은 기존 사용자의 위치 기능을 막지 않는다.

**Architecture:** 새 패키지 `com.dnd.qello.terms`가 YAML 일정과 시각 계산을 맡는다. 가입(`auth`), 위치 동의(`direction`), bootstrap(`app`)은 이 패키지만 참조한다. 시각은 호출자가 넘긴다.

**Tech Stack:** Java 21, Spring Boot 3, JUnit 5, Testcontainers PostGIS

**Spec:** `docs/superpowers/specs/2026-12-24-terms-effective-date-design.md`
**Test plan:** `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE`

## Global Constraints

- 테스트 계획의 사람 승인 전에는 시작하지 않는다.
- 현재 버전 조건은 `effective-at <= now`이다.
- 버전은 앞뒤 공백 없는 1~100자다. 공백 판정은 현재 `SignupTerms.whitespace`와 같다.
- DB migration, 오류 코드, 가입·위치 동의 API의 요청·응답 형식은 바꾸지 않는다.
- 같은 서비스의 트랜잭션 메서드를 서로 호출하지 않는다(`QELLO-JAVA-TX-003`).
- 모든 테스트 메서드에 `@DisplayName`, 새 테스트 클래스에 생성 시각과 시나리오 ID 헤더를 쓴다.
- 커밋 형식은 `<type>(<scope>): <summary> (#448)`이다. `Co-Authored-By`를 넣지 않는다.

## Review Focus

- 재동의 필요 버전 다음에 일반 개정이 이어진 경우: 재동의 필요 버전 이전 동의는 계속 거부한다. → Task 1 `acceptsConsentFromLatestRequiredRevision`
- 가입 처리 중 시행 시각이 지난 경우: 화면에서 본 버전으로 가입이 끝난다. → Task 2 `keepsOneInstantAcrossSignup`
- 목록에서 빠진 버전에 동의한 사용자: 위치 이용을 거부한다. → Task 1 같은 테스트
- 시행 예정 버전으로 미리 동의한 경우: 거부하고 이력을 남기지 않는다. → Task 2 `rejectsConsentToUpcomingRevision`
- 시행 직전에 캐시된 bootstrap: 시행 정각부터 새 버전을 준다. → Task 3 `switchesTermsAtEffectiveInstant`

---

### Task 1: 약관 일정과 설정 검증

**Files:**
- Create: `src/main/java/com/dnd/qello/terms/{package-info,TermsRevision,TermsSchedule,TermsProperties,TermsConfiguration}.java`
- Test: `src/test/java/com/dnd/qello/terms/{TermsScheduleTest,TermsPropertiesTest}.java`

**Interfaces:**
- Produces:
  - `record TermsRevision(String version, Instant effectiveAt, String url, boolean requiresReconsent)`
  - `record TermsSchedule(List<TermsRevision> revisions)`
    - `Optional<TermsRevision> currentAt(Instant now)`
    - `Optional<Instant> nextEffectiveAfter(Instant now)`
    - `boolean acceptsConsent(String version, Instant now)`
  - `@ConfigurationProperties("qello.terms") record TermsProperties(List<TermsRevision> service, List<TermsRevision> privacy, List<TermsRevision> location)`
    - `TermsSchedule serviceSchedule()`, `privacySchedule()`, `locationSchedule()`
    - `Optional<Instant> nextEffectiveAfter(Instant now)`: 세 약관 중 가장 이른 시각
- `TermsConfiguration`의 bean 이름은 기존 클래스와 겹치지 않게 `termsScheduleConfiguration`으로 지정한다. Task 3에서 기존 클래스를 지운다.

- [ ] **Step 1: 실패하는 테스트를 쓴다**

`TermsScheduleTest` (UNIT-001, UNIT-002). `T1 < T2 < T3 < T4`, v3만 `requiresReconsent = true`.

```java
void resolvesCurrentRevisionAtBoundaries() {
	assertThat(schedule.currentAt(T1.minusNanos(1))).isEmpty();
	assertThat(schedule.currentAt(T2.minusNanos(1))).map(TermsRevision::version).contains("v1");
	assertThat(schedule.currentAt(T2)).map(TermsRevision::version).contains("v2");
	assertThat(schedule.nextEffectiveAfter(T2.minusNanos(1))).contains(T2);
	assertThat(schedule.nextEffectiveAfter(T2)).contains(T3);
	assertThat(schedule.nextEffectiveAfter(T4)).isEmpty();
}

void acceptsConsentFromLatestRequiredRevision() {
	assertThat(accepted(T3.minusNanos(1))).containsExactly("v1", "v2");
	assertThat(accepted(T3)).containsExactly("v3");
	assertThat(accepted(T4)).containsExactly("v3", "v4");
	assertThat(schedule.acceptsConsent("removed", T4)).isFalse();
}
// accepted(now): v1~v4 중 acceptsConsent가 true인 버전
```

시행 전 버전에 대한 동의는 인정하지 않는다(위 첫 두 줄의 v3·v4).

`TermsPropertiesTest` (UNIT-003):
- `rejectsInvalidRevisions`: 테스트 계획 UNIT-003의 각 사례와 세 약관 종류를 매개변수로 하여 `IllegalStateException`과 메시지의 `qello.terms.<종류>`를 확인한다.
- `rejectsReconsentForServiceAndPrivacy`: 두 종류는 거부하고 위치는 허용한다.
- `acceptsBoundaryVersionsAndMissingUrl`: 1자·100자 버전, `url == null`을 허용한다.
- `treatsMissingListsAsEmpty`: `new TermsProperties(null, null, null)`의 세 일정이 비어 있다.

- [ ] **Step 2: 실패를 확인한다**

Run: `./gradlew test --tests 'com.dnd.qello.terms.*'`
Expected: 새 타입이 없어 컴파일 실패

- [ ] **Step 3: 네 타입을 구현한다**

검증은 `TermsProperties` 생성자에서 한다. 오류 메시지에 URL 값은 넣지 않는다. `acceptsConsent`는 시행된 목록에서 동의한 버전의 위치가 가장 최근 재동의 필요 버전의 위치 이상인지 비교한다.

- [ ] **Step 4: 통과를 확인하고 커밋한다**

Run: `./gradlew test --tests 'com.dnd.qello.terms.*'` → PASS

```bash
git commit -m "feat(terms): 약관 버전 일정 계산과 설정 검증을 추가한다 (#448)"
```

### Task 2: 가입과 위치 동의에 일정 적용

**Files:**
- Modify: `src/main/java/com/dnd/qello/auth/terms/SignupTerms.java`, `auth/service/DeviceRegistrationService.java`, `direction/consent/{LocationConsent,LocationConsentService}.java`
- Modify: `src/main/java/com/dnd/qello/direction/web/{LocationConsentApiSpec,ActiveUserPresenceApiSpec,DirectionPostApiSpec}.java`, `direction/web/response/LocationConsentResponse.java` (설명만)
- Modify: `src/main/resources/application-{dev,local}.yml`, `src/integrationTest/resources/application-test.yml`
- Test(수정): `DeviceRegistrationServiceTest`, `LocationConsentServiceTest`, `LocationConsentTest`, `DirectionPostApplicationServiceTest`, `DirectionPresenceServiceTest`, `LocationConsentControllerMockMvcTest`, `SignupTermsConsentIntegrationTest`, `LocationConsentConfigurationIntegrationTest`, `LocationConsentApiIntegrationTest`
- Test(생성): `src/integrationTest/java/com/dnd/qello/TermsRevisionSwitchIntegrationTest.java`

**Interfaces:**
- Consumes: Task 1의 `TermsProperties`, `TermsSchedule`
- Produces:
  - `SignupTerms.validate(List<TermsAgreement> agreements, Instant now): CurrentVersions`
  - `LocationConsentService.consentAt(long userId, String termsVersion, Instant at): CurrentConsent` (`@Transactional`). 기존 `consent(userId, termsVersion)`은 유지한다. 둘은 private 메서드를 공유한다.
  - `LocationConsentService` 생성자의 `LocationConsentProperties` 자리는 `TermsProperties`로 바뀐다.

- [ ] **Step 1: 실패하는 단위 테스트를 쓴다**

- `DeviceRegistrationServiceTest.keepsOneInstantAcrossSignup` (UNIT-004): 닉네임 moderation double이 시계를 v2 시행 후로 옮긴다. v1 가입이 성공하고 세 이력의 버전이 v1, 시각이 요청 시작 시각인지 확인한다.
- `DeviceRegistrationServiceTest.failsClosedWithoutEffectiveRevision` (UNIT-005): 기존 `failsClosedOnInvalidConfiguration`을 대체한다. 형식 오류는 Task 1이 맡는다.
- `LocationConsentServiceTest.appliesReconsentRequirement` (UNIT-006): 조합별로 `current().consented()`와 `ensureConsented` 결과가 같은지 확인한다. 기존 `resolvesLatestStateAndEnforcesConsent`에서 v1 동의를 거부하던 기대값은 v2가 재동의 필요일 때로 한정한다.
- `LocationConsentServiceTest.rejectsConsentToUpcomingRevision` (UNIT-007): `DIR-APP-010`, 이력 0건.

- [ ] **Step 2: 실패를 확인한다**

Run: `./gradlew test --tests '*DeviceRegistrationServiceTest' --tests '*LocationConsent*'`
Expected: 바뀐 생성자와 메서드가 없어 컴파일 실패

- [ ] **Step 3: 구현한다**

- `register`는 첫 줄에서 `Instant now = Instant.now(clock)`을 한 번 구해 `validate`, 자격증명 발급, 세 이력에 쓴다. 위치 이력은 `consentAt`으로 저장한다.
- `LocationConsentService`의 각 메서드는 시각을 한 번만 구한다. 계정 잠금이 있는 메서드는 잠금 뒤에 구한다.
- `LocationConsent.isConsentedTo`는 제거한다. `action == CONSENT && schedule.acceptsConsent(termsVersion, now)`로 판정한다.
- `@PostConstruct`는 수집 게이트가 켜졌는데 현재 위치 약관이 없으면 `qello.terms.location`이 들어간 메시지로 `IllegalStateException`을 던진다.
- 현재 위치 약관이 없을 때 `consent`와 이력 없는 `withdraw`는 지금처럼 `IllegalStateException`이다.
- YAML에 새 목록을 추가한다. dev·local은 `dev-v1`과 `"2026-12-10T00:00:00+09:00"`, test는 `test-v1`과 `"2000-01-01T00:00:00Z"`다. `url`은 넣지 않는다. 기존 키는 bootstrap이 아직 쓰므로 Task 3에서 지운다.
- API 설명에서 "현재 버전 동의"를 "현재 약관에서 유효한 동의"로 고친다. 동의 요청이 현재 버전만 받는다는 설명은 유지한다.

- [ ] **Step 4: 단위 테스트 통과를 확인한다**

Run: `./gradlew test`
Expected: PASS

- [ ] **Step 5: 통합 테스트를 쓰고 통과를 확인한다**

- `TermsRevisionSwitchIntegrationTest`: INT-001, INT-002. `AppBootstrapApiIntegrationTest`의 `AdjustableClock` 방식을 쓴다. JWT 만료가 결과에 섞이지 않게 약관 시행 간격은 토큰 유효 시간 안에 둔다.
- `LocationConsentConfigurationIntegrationTest`: INT-005. 기존 형식 오류 시나리오는 새 키로 옮긴다.
- `SignupTermsConsentIntegrationTest.defaultSignupServer`: 새 키를 쓴다.

Run: `./gradlew integrationTest --tests '*TermsRevisionSwitch*' --tests '*SignupTermsConsent*' --tests '*LocationConsent*' --tests '*DeviceRegistrationTransaction*'`
Expected: PASS

- [ ] **Step 6: 커밋한다**

```bash
git commit -m "feat(terms): 가입과 위치 동의를 약관 시행일 기준으로 판정한다 (#448)"
```

### Task 3: bootstrap 반영과 기존 설정 제거

**Files:**
- Modify: `src/main/java/com/dnd/qello/app/service/{BootstrapSnapshot,BootstrapSnapshotLoader,BootstrapCache}.java`, `app/web/{AppBootstrapResponse,AppBootstrapApiSpec}.java`
- Delete: `src/main/java/com/dnd/qello/auth/terms/{TermsProperties,TermsConfiguration}.java`, `src/main/java/com/dnd/qello/direction/consent/LocationConsentProperties.java`, `src/test/java/com/dnd/qello/direction/consent/LocationConsentPropertiesTest.java`
- Modify: `src/main/resources/application{,-dev,-local}.yml`, `src/integrationTest/resources/application-test.yml`
- Generate: `docs/api/openapi.json`
- Test(수정): `BootstrapCacheTest`, `AppBootstrapApiIntegrationTest`, `SignupTermsConsentIntegrationTest`, `QelloLocalProfileIntegrationTest`, `OpenApiSpecificationIntegrationTest`

**Interfaces:**
- Consumes: Task 1의 `TermsProperties`, `TermsRevision`
- Produces:
  - `BootstrapSnapshot(VersionPolicy versionPolicy, List<Notice> notices, CurrentTerms terms, Optional<Instant> nextBoundary)`
  - `BootstrapSnapshot.CurrentTerms(TermsRevision service, TermsRevision privacy, TermsRevision location)`: 미게시는 null
  - 응답 `terms.{SERVICE,PRIVACY,LOCATION}`: null 또는 `{version, effectiveAt, url}`. 기존 `termsVersions`는 `terms`에서 만든다.

- [ ] **Step 1: 실패하는 테스트를 쓴다**

- `BootstrapCacheTest.expiresAtNextBoundaryInsideTtl` (UNIT-008)
- `AppBootstrapApiIntegrationTest.switchesTermsAtEffectiveInstant` (INT-003):

```java
clock.set(V2_AT.minusSeconds(1));
assertThat(bootstrap("IOS").at("/terms/LOCATION/version").asText()).isEqualTo("v1");
clock.set(V2_AT);
JsonNode after = bootstrap("IOS");
assertThat(after.at("/terms/LOCATION/version").asText()).isEqualTo("v2");
assertThat(after.at("/terms/LOCATION/effectiveAt").asText()).isEqualTo(V2_AT.toString());
assertThat(after.at("/termsVersions/LOCATION").asText()).isEqualTo("v2");
```

- 같은 클래스의 기존 INT-009 미게시 시나리오를 새 키로 옮기고, `terms`의 약관별 null과 `url` null이 응답에 명시되는지 추가한다.
- `SignupTermsConsentIntegrationTest.profileFilesBindCurrentVersions`를 새 `TermsProperties` 기준으로 바꾼다(INT-004).

- [ ] **Step 2: 실패를 확인한다**

Run: `./gradlew test --tests '*BootstrapCacheTest'`
Expected: `CurrentTerms`가 없어 컴파일 실패

- [ ] **Step 3: 구현하고 기존 설정을 지운다**

- `nextBoundary`는 다음 팝업 경계와 `TermsProperties.nextEffectiveAfter(now)` 중 이른 값이다. `BootstrapCache`의 로딩 중 경계 재시도도 이 값을 쓴다.
- `application.yml`의 약관 주석을 새 키와 다음 규칙으로 바꾼다: 시행된 버전은 고치거나 지우지 않는다, 운영 약관은 `url`과 함께 넣는다, 비어 있으면 가입을 거부한다.

Run: `git grep -nE 'service-current-version|privacy-current-version|current-terms-version|LocationConsentProperties' -- src`
Expected: 출력 없음

- [ ] **Step 4: 테스트를 통과시키고 OpenAPI를 재생성한다**

Run: `./gradlew test`
Run: `./gradlew integrationTest --tests '*AppBootstrapApi*' --tests '*SignupTermsConsent*' --tests '*QelloLocalProfile*' --tests '*DevProfileBoot*' --tests '*OpenApiSpecification*'`
Expected: 모두 PASS. `docs/api/openapi.json` diff는 `terms` 추가와 위치 동의 설명 변경뿐이다.

- [ ] **Step 5: 전체 검증과 보고서**

Run: `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`
Expected: 모두 통과. `/harness-test-run`의 보고 계약에 따라 테스트 보고서를 만든다.

- [ ] **Step 6: 커밋한다**

```bash
git commit -m "feat(app): bootstrap에 시행 중인 약관 정보를 추가한다 (#448)"
```
