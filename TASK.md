# GitHub Issue #479 Task Contract

> Generated at: `2027-01-02T14:40:53+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `최소 지원 버전 미만 앱의 서비스 API 요청 차단`
- GitHub Issue: `#479`
- Branch: `fix/gh-479-app-version-gate`
- Base branch: `main`
- 테스트 계획 승인: `TEST-PLAN-GH-479-APP-VERSION-GATE`, Byuntil 발언 `"테스트 계획과 세 가지 모두 승인, 구현 진행해줘"` (2027-01-02T14:49:06+09:00). 세 가지는 캐시 동시 조회 병합을 범위에 추가, 공지 조회 장애가 앱 API 503으로 이어지는 영향 수용, 앱 외 직접 호출에도 헤더 요구다. 커밋·push·PR·배포는 포함하지 않는다.
- 커밋·push·PR 승인: Byuntil 발언 `"응 백엔드 커밋하고 PR까지 올려줘"` (2027-01-02). 배포는 포함하지 않는다.

## Objective

최소 지원 버전 미만 앱의 앱 API 요청을 인증 상태와 무관하게 426으로 거절하고, 거절된 요청이 컨트롤러와 저장에 닿지 않게 한다.

## Contract decisions

2027-01-02 사용자 발언 `"아직 사용자들한테 배포하기 전이야"`와, 제안한 계약에 대한 `"진행해줘"`로 확정했다. Issue #479와 Android #98에 댓글로 기록했다. 테스트 계획과 구현의 승인은 아니다.

| # | 결정 |
| --- | --- |
| 1 | 헤더는 `X-App-Platform`(`ANDROID`·`IOS`)과 `X-App-Version`(`major.minor.patch`)이다. |
| 2 | 최소 지원 버전 미만은 426과 새 오류 코드 `APP-APP-001`이다. 권장 업데이트 대상은 허용한다. |
| 3 | 헤더 누락과 형식 오류는 400이다. 호환 기간을 두지 않는다. 버전은 `APP-VAL-001`을 재사용하고, 플랫폼 오류 코드는 테스트 계획에서 확정한다. |
| 4 | 해당 플랫폼 정책이 없으면 헤더 형식만 검사하고 허용한다. |
| 5 | 정책 조회에 실패하면 503이다. |
| 6 | 앱 API 체인(`/api/**`) 전체에 적용하며 가입·토큰 재발급·탈퇴도 포함한다. `GET /api/v1/app/bootstrap`과 `OPTIONS`만 예외다. |
| 7 | 인증보다 먼저 검사한다. Android는 재발급이 401로 실패하면 로컬 계정을 지우므로 버전 거절에 401을 쓰지 않는다. |
| 8 | 배포는 Android #98 병합 뒤에 한다. Android PR #102가 2027-01-02에 병합되어 이 조건은 충족됐다. 실제 배포는 별도 승인을 받는다. |

## Scope

- 앱 API 보안 체인의 버전 검사와 오류 응답. 기존 `AppVersion` 비교와 `BootstrapCache` 정책을 재사용한다.
- `APP-*` 오류 코드와 `docs/error-codes.md`
- OpenAPI의 공통 요청 헤더와 426·400·503 응답, `docs/api/openapi.json`
- 단위·통합 테스트와 앱 API를 호출하는 기존 테스트의 헤더 보완
- `BootstrapCache`의 플랫폼별 동시 조회 병합
- 테스트 계획과 보고서

## Explicit exclusions

- Android·iOS 앱 변경(Android #98), 오프라인 화면과 복구 처리
- 운영자 API(`/api/v1/operator/**`, `/admin/**`)와 actuator·API 문서 경로의 동작 변경
- DB 스키마 변경, 토큰 claim 변경, 실제 운영 버전 정책 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-479-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-479-impl`(승인 후 시작) | 독립 검증, PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).
- 병렬 작업 #480도 오류 코드와 `docs/api/openapi.json`을 바꾼다. 나중에 병합하는 쪽이 rebase 후 OpenAPI를 재생성한다.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 최소 버전 미만이면 유효한 인증 상태에서도 받은 질문·보낸 질문 조회가 426이고, 질문 등록은 426이며 저장되지 않는다.
- 최소 버전과 같거나 높으면 기존 인증·업무 규칙이 유지되고, 권장 업데이트 대상은 차단되지 않는다.
- 차단 대상도 bootstrap에서 정책과 스토어 정보를 받는다. 운영자 API와 다른 플랫폼 정책에 영향이 없다.
- 정책 없음, 헤더 누락·형식 오류, 정책 변경 직후, 정책 조회 실패의 동작이 경계값과 함께 검증된다.
- 병합 후 RC-06 · APP-10(BUG-022) 절차 재검증은 Android #98 병합 뒤 진행한다. 2027-01-02에 격리 환경의 에뮬레이터에서 확인했고 결과는 테스트 보고서 4.1에 있다. 실물 기기와 배포된 서버의 확인은 남아 있다.
