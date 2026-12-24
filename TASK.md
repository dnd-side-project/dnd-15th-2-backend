# GitHub Issue #439 Task Contract

> Generated at: `2026-12-24T13:17:53+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `dev test-server에서 질문 발송이 503으로 거절되는 문제 해결`
- GitHub Issue: `#439`
- Branch: `fix/gh-439-dev-moderation`
- Base branch: `main` (`origin/main` `33f21262`)
- Project: Qello Backend Roadmap #141 · In Progress · Sprint 미지정
- 이슈·착수 승인: 2026-12-24 Byuntil
- 판정 방식: `APPROVED` — dev 전용 규칙 판정(2026-12-24 Byuntil). 외부 판정 API는 쓰지 않고, 시험용 문구가 있으면 차단하고 나머지는 허용한다. 운영 프로필에서는 켤 수 없어야 한다.
- 테스트 계획 승인 상태: `APPROVED` — `TEST-PLAN-GH-439-DEV-MODERATION` 개정 1(`docs/test-plans/gh-439-TEST-PLAN-GH-439-DEV-MODERATION.md`). Byuntil 발언 `"#439 테스트 계획 승인, 추천대로 진행하고 PR까지 올려줘"` (2026-12-24T13:32:14+09:00)
- 추가 승인 범위: dev 매칭 재시도 10,000회·최대 지연 1분, dev의 만료·넘김 정리 작업 켜기
- 소유 파일 승인 상태: `APPROVED` — 테스트 계획 §8의 파일. 목록 밖의 파일을 고쳐야 하면 멈추고 보고한다.
- 추가 파일 승인: `src/main/java/com/dnd/qello/scheduling/adapter/`의 `AnswerModerationExecutionScheduledAdapter.java`, `AnswerModerationVerdictScheduledAdapter.java`, `AnswerModerationDeadlineScheduledAdapter.java` 등록 조건에 전역 스케줄링 설정을 더한다. Byuntil 발언 `"파일 3개 추가 승인, PR까지 진행해줘"` (2026-12-24T13:41:55+09:00)
- 병합·배포·release 승격: 미승인. 건별로 다시 확인한다.

## Objective

test-server에서 앱으로 보낸 질문이 판정을 거쳐 수신자에게 전달되고, 답변과 공감까지 이어서 확인할 수 있게 한다.

## Scope

- 정한 방식에 맞춰 dev의 판정 구성과 판정 worker를 켠다.
- moderation release를 등록하고 승격하는 운영 절차를 문서로 남긴다.
- 판정이 늦어도 질문이 만료 전에는 전달되도록 dev 매칭 재시도 횟수를 늘리고, 만료·넘김 뒤 수신 한도가 풀리도록 dev에서 정리 작업 두 개를 켠다.
- 판정 대기나 실패로 질문이 멈췄을 때 확인하는 방법을 정한다.

## Explicit exclusions

- 운영(prod) 환경의 판정 활성화와 `FilteringProductionGate` 확인 항목 완화
- 이미지 판정(#355), 닉네임 보조 판정기(#298)
- 배포와 release 승격은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약 | 오케스트레이터(Claude 세션) | 사용자 승인 |
| 테스트 계획 | 계획 터미널 `omo-439-plan` | 사용자 승인 |
| 구현·시험 | 구현 터미널 `omo-439-impl` | 독립 검증(Claude 세션), PR 승인 |
| 배포·release 승격 | 사람 | 건별 승인 |

수정할 파일 목록은 승인된 테스트 계획 §8을 따른다.

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- test-server에서 보낸 질문이 판정을 통과해 수신자에게 전달된다.
- 막아야 할 질문은 전달되지 않는다.
- 답변과 공감이 저장되고 각각의 알림이 만들어진다.
- 운영 프로필의 활성화 게이트가 그대로 유지된다.
- release 승격 절차가 문서에 있고 실제로 한 번 실행했다.
- Validation 명령이 통과한다.
