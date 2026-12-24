# GitHub Issue #448 Task Contract

> Generated at: `2026-12-24T18:01:33+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `약관 버전의 시행일 기준 자동 전환`
- GitHub Issue: `#448`
- Branch: `feat/gh-448-terms-effective-date`
- Base branch: `main` (`origin/main` `50906275`)
- Project: Qello Backend Roadmap #141 · P1 · In Progress · Feature
- 설계: `docs/superpowers/specs/2026-12-24-terms-effective-date-design.md`
- 구현 계획: `docs/superpowers/plans/2026-12-24-terms-effective-date.md`
- 테스트 계획: `TEST-PLAN-GH-448-TERMS-EFFECTIVE-DATE`
- 설계·구현 계획·테스트 계획 승인: 2026-12-24T18:03:58+09:00 Byuntil
- 병합·배포 승인: 없음. 병합하면 test-server에 자동 배포되므로 따로 승인받는다.

## Objective

새 약관 버전을 미리 배포하고 시행일에 자동 전환한다. 일반 개정에서는 기존 사용자의 위치 기능을 막지 않는다.

## Scope

- 약관 설정을 `qello.terms.{service,privacy,location}`의 버전·시행일·URL 목록으로 바꾸고 기존 키 3개를 제거한다.
- 가입은 요청 시각 하나로 현재 버전을 검증하고 기록한다.
- 위치 동의는 이전 버전도 인정하고, `requires-reconsent: true`인 버전이 시행되면 그 버전 이후 동의만 인정한다.
- bootstrap 응답에 `terms`를 추가하고 캐시가 다음 시행 시각에 만료되게 한다.
- API 문서와 OpenAPI 산출물을 갱신한다.

## Explicit exclusions

- 약관 본문·웹, 운영 버전과 시행일, 서비스·개인정보 재동의 API, 만 14세 확인(#449)
- DB migration, 기존 동의 이력 변경, 안드로이드 저장소 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 설계, 계획, 오케스트레이션, 독립 검토 | Claude 세션 | 사람 승인 |
| production 코드, 테스트 | OmO 구현 세션(`gpt-6.2-sol`, high) | 독립 검증, PR 승인 |

## Existing user-owned changes

- `origin/main`에서 분기한 새 worktree라 시작 시 변경이 없었다. 설계 문서는 main checkout에서 복사했다.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 테스트 계획의 P0 시나리오가 통과한다.
- 기존 설정 키와 이를 읽는 코드가 남아 있지 않다.
- `docs/api/openapi.json`이 재생성한 결과와 같다.
- Validation 명령이 통과한다.
