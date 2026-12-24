# GitHub Issue #445 Task Contract

> Generated at: `2026-12-24T16:09:59+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `dev test-server 푸시 하루 한도를 시험용으로 상향`
- GitHub Issue: `#445`
- Branch: `chore/gh-445-dev-push-limit`
- Base branch: `main` (`origin/main` `21356598`)
- Project: Qello Backend Roadmap #141 · P2 · In Progress · Chore
- 착수·PR 승인: 2026-12-24 Byuntil
- 테스트 계획: 해당 없음. dev 설정값 하나만 바꾸고 정책 코드와 테스트는 바꾸지 않는다. 한도 정책은 기존 시험이 확인한다.
- 병합·배포 승인: 없음. 병합하면 test-server에 자동 배포되므로 따로 승인받는다.

## Objective

test-server에서 푸시를 시험할 때 하루 한도에 걸리지 않게 한다.

## Scope

- `src/main/resources/application-dev.yml`의 푸시 `daily-limit`을 5에서 100으로 바꾼다.
- 배포 뒤 공감 푸시의 실제 수신을 확인한다.

## Explicit exclusions

- 한도 정책 코드, 운영 한도 값, 묶음 시간, 방해 금지 시간, 질문 추천 간격
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 검증 | 오케스트레이터(Claude 세션) | 사람 승인 |
| `application-dev.yml` | 구현 터미널 | 독립 검증, PR 승인 |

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

- dev 프로필의 하루 한도가 100이고 질문 도착용 예약은 2건 그대로다.
- 한도 정책 코드와 운영 설정이 바뀌지 않는다.
- test-server에서 일반 푸시를 이미 3건 받은 계정이 공감 푸시를 받는다.
- Validation 명령이 통과한다.
