# GitHub Issue #497 Task Contract

> Generated at: `2027-01-02T16:34:50+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `통합 테스트 Spring 컨텍스트 캐시 상한 16 설정으로 Full GC 반복 해소`
- GitHub Issue: `#497`
- Branch: `build/gh-497-test-context-cache-size`
- Base branch: `main`
- 작업 범위·이슈 초안 승인: 2027-01-02 Byuntil 발언 `"승인"`. 이 세션의 `build.gradle` 직접 수정을 포함하고, 커밋·push·PR 생성은 포함하지 않는다.
- 커밋·push·PR 생성 승인: 2027-01-02 Byuntil 발언 `"승인, 커밋하고 PR까지 올려줘"`.

## Objective

`integrationTest`의 Spring 컨텍스트 캐시 상한을 16으로 낮춰 힙 512MB에서 반복되는 Full GC를 줄인다.

## Scope

- `build.gradle`의 `integrationTest`에 `spring.test.context.cache.maxSize` 16 지정과 이유 주석

## Explicit exclusions

- 테스트 힙 상한(`maxHeapSize`) 변경
- 테스트 코드 변경과 테스트별 `Clock` 설정 통합
- `deploymentTest`, `performanceTest` 설정 변경
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| `build.gradle`, `TASK.md` | Claude 세션 | 작성자가 아닌 PR 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
git diff --check
```

## Completion criteria

- `./gradlew integrationTest`가 실패 0건이고, 테스트 수와 건너뜀 수가 변경 전과 같다.
- 테스트 결과 XML의 캐시 통계에 `maxSize = 16`이 기록된다.
- `build/gc` 로그의 Full GC가 20회 이하다.
- `./harness check`와 `./harness pr-ready --project-tests`가 통과한다.
