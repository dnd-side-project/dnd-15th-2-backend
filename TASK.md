# GitHub Issue #436 Task Contract

> Generated at: `2026-12-24T01:19:34+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `test-server 운영자 시드 비활성화와 시드 비밀 정리`
- GitHub Issue: `#436`
- Branch: `infra/gh-436-operator-seed-deactivation`
- Base branch: `main` (`origin/main` `cbd670a8`)
- Project: Qello Backend Roadmap #141 · P1 · In Progress · Infrastructure · Sprint 미지정
- 이슈·착수 승인: 2026-12-24 Byuntil
- DESIGN-ID: `D-13` (`docs/reports/infrastructure/gh-436-D-13.md`)
- 설계 승인 상태: `APPROVED_FOR_BUILD` (개정 1, 2026-12-24T01:35:17+09:00 Byuntil). PR 1개, 배포·로그인 확인 뒤 apply 1회, 확인 배포 1회.
- 보호 workflow 수정 승인: `.github/workflows/infrastructure-apply.yml`의 시드 입력 연결 3줄 제거만 허용한다(2026-12-24T01:35:17+09:00 Byuntil). 승인 게이트는 바꾸지 않는다.
- 시험 계획 승인 상태: `APPROVED` (개정 1, 2026-12-24T01:48:03+09:00 Byuntil, `docs/test-plans/gh-436-TEST-PLAN-GH-436-SEED-OFF.md`). 자동 시험 12개, 사람 인수 3개, 옛 배포 시험 5개 삭제.
- 후속 이슈: #440 (시드 없는 운영자 OTP 재등록)
- 기한: 2027-01-06 (D-9 3단계)

## Objective

첫 운영자 계정을 만드는 데 쓴 시드 설정을 test-server에서 끄고, 시드 비밀을 배포 runtime과 저장 위치에서 없앤다.

## Scope

- 배포 runtime의 `QELLO_AUTH_OPERATOR_SEED_ENABLED`를 `false`로 되돌린다.
- 시드 아이디·초기 비밀번호·TOTP secret을 배포 runtime 조회 목록, IAM, 앱 환경변수에서 뺀다.
- 관련 SSM 파라미터와 `infrastructure-apply` Environment secret의 삭제 범위와 순서를 설계에서 정한다.
- 서버의 이전 설정 보관본에서 시드 비밀을 없애는 방법과 이후 rollback 기준을 정한다.
- 시드를 끈 뒤 운영자가 OTP를 분실했을 때의 복구 방법을 정한다.

## Explicit exclusions

- OTP 암호화 key 교체, 운영자 추가·정지 기능
- 운영자 계정, 비밀번호, OTP 등록 상태, 접근 기록의 변경
- 운영(prod) 환경, #429 B(DB 비밀번호)
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 검토 | 오케스트레이터(Claude 세션) | 사람 승인 |
| 설계 보고서, 시험 계획 | 계획 터미널 `omo-436-plan` | 사람의 설계·시험 계획 승인 |
| 구현·시험 | 구현 터미널 `omo-436-impl` | 독립 검증, PR 승인 |
| plan·apply·배포 확인 | 사람 | 보호된 workflow와 Environment 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
terraform fmt -check -recursive
terraform init -backend=false
terraform validate
```

## Completion criteria

- 설계 보고서 상태가 `APPROVED_FOR_BUILD`이다.
- 사람이 실행한 plan에 승인된 삭제·변경만 있다.
- 배포 뒤 앱 환경변수와 이전 설정 보관본에 시드 비밀이 없다.
- 배포 뒤 기존 운영자가 비밀번호와 OTP로 로그인할 수 있다.
- 운영자 계정, OTP 암호화 key, 접근 기록이 그대로 남아 있다.
- Validation 명령이 통과한다.
