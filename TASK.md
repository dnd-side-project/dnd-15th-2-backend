# GitHub Issue #494 Task Contract

> Generated at: `2027-01-02T16:18:06+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `탈퇴 유예·차단 계정의 이의제기 접수를 403으로 거절`
- GitHub Issue: `#494`
- Branch: `fix/gh-494-appeal-eligibility`
- Base branch: `main` (#480이 PR #496으로 병합된 뒤 전환)

- Stacked: #480 위에서 시작했고, 2027-01-02 #480 병합 뒤 `main` 기준으로 옮겼다.

## Objective

탈퇴 유예·차단 계정의 이의제기 접수를 403으로 거절하고, 거절된 요청이 대상 조회나 저장을 시작하지 않게 한다.

## Policy decisions

| # | 결정 | 상태 |
| --- | --- | --- |
| 1 | 탈퇴 유예와 차단 모두 접수를 403으로 거절한다. 계정이 복구되면 접수 기간 안에서 다시 접수할 수 있다. | 확정. 2027-01-02 사용자 발언 `"승인"`(#494 초안과 추천 정책) |
| 2 | `filtering`은 계정 도메인을 직접 참조하지 않는다는 기존 경계를 지킨다. `filtering`이 소유한 인터페이스로 자격을 묻고 구현체가 `account.service.AccountEligibilityGate`를 호출한다. Issue의 "게이트로 확인"을 이 방식으로 구현한다. | 확정. 2027-01-02T16:31:10+09:00 사용자 발언 `"둘다 승인"` |

## Scope

- `AppealCaseService.file`: 소유권·판정 조회와 저장보다 먼저 접수자 자격 확인
- 자격 확인 인터페이스와 구현체(결정 2)
- 접수 거절 오류 코드, `AppealApiSpec`, `docs/api/openapi.json`, `docs/error-codes.md`
- `docs/product/AUTH_DESIGN.md` §4.6·§4.7의 이의제기 설명과 정책 이유
- `config/java-conventions/baseline.json`: `AppealCaseService` 항목만. 생성자를 규칙에 맞추고 항목을 지우는 것을 우선하며 해시만 갱신하지 않는다
- 위 변경의 단위·통합 테스트, 테스트 계획과 보고서

## Explicit exclusions

- 내 이의제기 목록 조회, 운영자 심사·기간 연장
- 계정 차단 자체와 신고로 숨겨진 답변의 이의제기
- 접수 기간 변경, DB 스키마 변경, #480이 바꾼 다른 쓰기 API
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 계획 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 테스트 계획 | 계획 터미널 `omo-494-plan` | 오케스트레이터 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-494-impl` | 독립 검증, PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(#480 브랜치에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 유예·차단 계정의 접수가 403이고 `appeal_case` 행이 생기지 않는다.
- 정상 계정의 접수와 기존 오류 응답은 그대로다.
- 철회나 차단 해제 뒤 접수 기간 안이면 같은 요청이 성공한다.
- 정책과 이유가 `AUTH_DESIGN.md`에 있다.

## Approval status

- 브랜치, `TASK.md`, 테스트 계획 준비: 승인됨. 2027-01-02 사용자 발언 `"바로 이어서 #494 진행해줘"`
- 테스트 계획 `TEST-PLAN-GH-494-APPEAL-ELIGIBILITY`: 승인됨(2027-01-02T16:31:10+09:00, 사용자 발언 `"둘다 승인"`)
- 구현과 테스트 작성·실행: 승인됨(같은 발언). #480이 main을 반영한 뒤 시작한다
- 커밋 4개 분할, push, PR 생성: 승인됨(2027-01-02T18:09:15+09:00, 사용자 발언 `"승인"`)
