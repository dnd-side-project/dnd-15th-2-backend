# GitHub Issue #481 Task Contract

> Generated at: `2026-12-31T17:18:56+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `fix: 보낸 질문 목록과 상세에 발송 당시 선택한 방향 제공`
- GitHub Issue: `#481`
- Branch: `fix/gh-481-sent-post-direction`
- Base branch: `main`

## Objective

- 보낸 질문 목록과 상세 응답에서 발송 당시 선택한 방향 구간을 식별할 수 있게 한다.

## Scope

- `SentPostQuerySql`, `JdbcSentPostQueryRepository`, `SentPostCard`, `SentPostListingResponse.Card`
- 응답 필드 `segmentKey`(nullable). 원본은 `post_audience.selected_segment_key`
- 관련 단위·통합 테스트, `docs/api/openapi.json`
- 테스트 계획: `docs/test-plans/gh-481-TEST-PLAN-GH-481-SENT-POST-DIRECTION.md`

## Explicit exclusions

- 매칭 계산, 스키마, 과거 데이터 변경. 좌표 및 타인의 위치 정보 응답
- Android 완료 문구와 화면 표시(Android #71)
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 조회와 응답 매핑 | 구현 담당 | 코드 리뷰 |
| 단위·통합 테스트 | 테스트 실행 담당 | 테스트 계획의 사람 승인 |

## Existing user-owned changes

- 최신 `origin/main` 기준 독립 worktree에 기존 변경 없음.

## Validation

```bash
./harness check
./harness pr-ready --project-tests
./gradlew test integrationTest
git diff --check
```

## Completion criteria

- 방향별 발송 후 목록과 상세가 같은 선택 구간을 반환한다.
- 선택값이 없는 질문도 누락되지 않고 건수, 페이지 순서, 작성자 조회 권한이 유지된다.
- 기존 응답 필드는 그대로이며 `segmentKey`만 추가된다.
