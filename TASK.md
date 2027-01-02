# GitHub Issue #480 Task Contract

> Generated at: `2027-01-02T14:39:12+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `탈퇴 유예·차단 계정의 쓰기 권한 검사를 일관되게 적용`
- GitHub Issue: `#480`
- Branch: `fix/gh-480-account-write-eligibility`
- Base branch: `main`

## Objective

탈퇴 유예 계정과 차단 계정의 일반 쓰기를 모든 앱 API에서 같은 기준으로 403 거절하고, 거절된 요청이 저장이나 외부 작업을 시작하지 않게 한다.

## Policy decisions

| # | 결정 | 상태 |
| --- | --- | --- |
| 1 | 탈퇴 유예와 차단 모두 `account.service.AccountEligibilityGate`로 쓰기 시점에 즉시 거절한다. 토큰 재발급 정책은 바꾸지 않고, 반영 시점을 `AUTH_DESIGN.md` §4.6에 적는다. | 확정. 2027-01-02 사용자 발언 `"추천대로 정하고"` |
| 2 | 푸시 기기 해지는 정리 동작이므로 유예·차단 중에도 허용한다. 푸시 기기 등록은 거절한다. | 확정. 같은 발언 |
| 3 | 사용자 차단·차단 해제와 신고 접수는 Issue 범위의 일반 쓰기로 보고 거절한다. | 확정. 2027-01-02T14:49:08+09:00 사용자 발언 `"추천대로 진행해 승인할게 구현시작"` |
| 4 | 이의제기 접수는 Issue 범위에 없으므로 이번 작업에서 제외하고 별도 Issue로 다룬다. | 확정. 2027-01-02T14:49:08+09:00 사용자 발언 `"추천대로 진행해 승인할게 구현시작"` |

## Scope

- `NicknameRegistrationService.changeNickname`: 시도 한도 차감, 중복 조회와 moderation 호출보다 먼저 확인하고 저장 트랜잭션에서 다시 확인
- `ProfileService`: 프로필 이미지 변경·삭제
- `MediaUploadService`: 업로드 URL 발급과 confirm. 저장과 저장소 호출보다 먼저 확인
- `PushDeviceService.registerOrTransferDevice`: token 보호와 저장보다 먼저 확인
- `SafetyService.block`·`releaseBlock`, `SafetyReportService`의 신고 접수(결정 3)
- 필요한 모듈별 403·404 오류 코드, 해당 `*ApiSpec`과 `docs/api/openapi.json`
- `docs/product/AUTH_DESIGN.md` §4.6·§4.7와 같은 내용을 설명하는 `AccountStatusService` 주석
- `config/java-conventions/baseline.json`: 이번에 수정하는 `SafetyService`·`SafetyReportService`·`PushDeviceService` 항목만. 생성자를 규칙에 맞추고 항목을 지우는 것을 우선하며 해시만 갱신하지 않는다
- 위 변경의 단위·통합 테스트, 테스트 계획과 보고서

## Explicit exclusions

- 이의제기 접수(결정 4), 운영자 API
- 읽기 API의 허용 범위 변경, 프로필 조회 제한
- 토큰 재발급 정책, 차단 캐시, 인증 필터의 계정 상태 조회
- DB 스키마 변경, 운영 계정 변경, 앱 화면 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-480-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-480-impl` | 독립 검증, PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 탈퇴 유예·차단 계정의 범위 내 쓰기가 403이고 DB 행, moderation 호출과 저장소 호출이 생기지 않는다.
- 유예 중 재인증과 기한 내 철회, 유예·차단 중 푸시 기기 해지는 유지된다.
- 차단 중 재인증은 계속 403이다.
- 실제 유효한 합성 대상으로 정상 계정은 성공하고, 철회·차단 해제 뒤 같은 쓰기가 다시 성공한다.
- 차단의 쓰기 반영 시점과 재인증 반영 시점이 `AUTH_DESIGN.md`에 구분돼 있다.

## Approval status

- 브랜치, `TASK.md`, 테스트 계획 준비: 승인됨(2027-01-02)
- 테스트 계획 `TEST-PLAN-GH-480-ACCOUNT-WRITE-ELIGIBILITY`: 승인됨(2027-01-02T14:49:08+09:00, 사용자 발언 `"추천대로 진행해 승인할게 구현시작"`)
- 구현과 테스트 작성·실행: 승인됨(같은 발언)
- 커밋 4개 분할, push, PR 생성: 승인됨. 2027-01-02 사용자 발언 `"커밋, push, PR 생성까지 진행하고 이의제기 이슈 초안도 준비해줘"`. 이의제기 Issue는 초안까지만 승인됨
