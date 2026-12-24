# GitHub Issue #443 Task Contract

> Generated at: `2026-12-24T14:36:56+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `Spring Framework 6.2.19 취약점 2건 의존성 스캔 한시 예외 등록`
- GitHub Issue: `#443`
- Branch: `chore/gh-443-spring-scan-exceptions`
- Base branch: `main` (`origin/main` `33f21262`)
- Project: Qello Backend Roadmap #141 · In Progress · Chore · Sprint 미지정
- 이슈·예외 승인: Byuntil 발언 `"취약점 2건 예외 승인 이슈랑 PR 올려줘"` (2026-12-24T14:37:16+09:00)
- 테스트 계획: 해당 없음. 애플리케이션 코드와 테스트를 바꾸지 않고 기존 스캔 정책 시험과 CI로 확인한다(#409와 같은 방식).
- 병합: 미승인. 별도로 확인한다.

## Objective

Spring Framework 6.2.19에서 새로 검출된 취약점 2건을 한시 예외로 등록해 `dependency-scan`이 다시 통과하게 한다.

## Scope

- `config/security/dependency-exceptions.json`에 두 항목을 추가한다. 만료일은 `2027-01-06`, 추적 이슈는 `408`이다.
  - `GHSA-96vf-qc2m-7q49` · `org.springframework:spring-beans` · `6.2.19`
  - `GHSA-cqhh-73qg-8434` · `org.springframework:spring-webmvc` · `6.2.19`
- `docs/security/dependency-scan.md`에 두 항목의 노출 판단을 추가한다.

## Explicit exclusions

- Spring Boot 4.x / Spring Framework 7.x 마이그레이션(#408)
- 기존 예외의 내용·만료일 변경, 스캔 정책과 workflow 변경
- 배포와 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Files | Owner | Required review |
| --- | --- | --- | --- |
| 작업 계약 | `TASK.md` | 오케스트레이터(Claude 세션) | 사용자 승인 |
| 예외·문서 | `config/security/dependency-exceptions.json`, `docs/security/dependency-scan.md` | 구현 터미널 `omo-443-impl` | 독립 검증(Claude 세션), PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(새 worktree).

## Validation

```bash
python3 scripts/test-dependency-scan.py
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
```

## Completion criteria

- 두 항목만 추가되고 기존 예외 5건은 그대로다.
- Validation 명령이 통과한다.
- PR의 `Dependency Scan / dependency-scan` 검사가 통과한다.
