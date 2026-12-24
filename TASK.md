# GitHub Issue #449 Task Contract

> Generated at: `2026-12-24T19:48:16+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `가입 시 만 14세 이상 확인 검증과 기록`
- GitHub Issue: `#449`
- Branch: `feat/gh-449-age-confirmation`
- Base branch: `main` (`origin/main` `cd87bbdb`)
- Project: Qello Backend Roadmap #141 · P1 · In Progress · Feature
- 착수 승인: 2026-12-24 Byuntil
- 테스트 계획: `docs/test-plans/gh-449-TEST-PLAN-GH-449-AGE-CONFIRMATION.md` (2026-12-24 Byuntil 승인)
- 병합·배포 승인: 없음. 병합하면 test-server에 자동 배포되므로 따로 승인받는다.

## Objective

만 14세 이상이라고 확인한 사람만 가입하게 하고, 확인한 시각을 계정에 남긴다.

## Scope

- 가입 요청에 필수 필드 `ageOver14Confirmed`를 추가한다.
- 값이 없거나 `null`·`false`면 새 코드 `AUT-VAL-009`(400)로 거부한다. 이미 등록된 기기 검사 다음, 약관·닉네임 검사 전에 확인한다.
- V43에서 `user_account.age_over_14_confirmed_at TIMESTAMPTZ NULL`을 추가한다. 가입 요청을 받은 서버 시각을 계정 INSERT에 함께 저장하고 이후 바꾸지 않는다.
- API 설명, OpenAPI 산출물, `docs/error-codes.md`, 데이터 모델 문서를 갱신한다.

## Explicit exclusions

- 생년월일 수집, 본인인증, 법정대리인 동의, 기존 계정의 확인 시각 소급 입력
- 약관 동의 형식(`agreements`)과 약관 버전 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 테스트 계획, 독립 검토 | 오케스트레이터(Claude 세션) | 사람 승인 |
| 소스, 테스트, migration, 문서 | 구현 터미널 | 독립 검토, PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## 병합 조건

- dnd-side-project/dnd-15th-2-android#56이 병합되고, 시험에 쓰는 앱이 그 버전으로 바뀐 뒤 병합한다. 먼저 병합하면 이전 앱의 가입이 모두 400으로 거부된다.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- `true`로 가입하면 확인 시각이 저장된다.
- 누락·`null`·`false`는 400이고 계정·자격증명·동의 이력이 생기지 않는다.
- migration 후 기존 계정의 값은 null이다.
- Validation 명령이 통과한다.
