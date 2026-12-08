# GitHub Issue #409 Task Contract

> Generated at: `2026-12-08T23:18:55+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `spring-webmvc 6.2.19 의존성 스캔 예외 만료일 30일 연장`
- GitHub Issue: `#409`
- Branch: `chore/gh-409-renew-spring-webmvc-exception`
- Base branch: `main` (`origin/main` `de1447bc`)
- 사용자 승인: `2026-12-08T23:15:36+09:00`, `"승인"`, `"A로 승인"` (추적 이슈 `#408`, 만료일 `2027-01-06`)

## Objective

- 만료된(`2026-12-07`) `spring-webmvc 6.2.19` 의존성 스캔 예외 2건(`GHSA-j9f9-w8pj-32f8`, `GHSA-pc63-qcmh-9cmg`)을 30일 이내(`2027-01-06`)로 연장하고 추적 이슈를 Spring Boot 4 마이그레이션 이슈 `#408`로 연결해 `Dependency Scan / dependency-scan` CI 차단을 해소한다.

## Scope

- `config/security/dependency-exceptions.json`: 두 항목의 `expires_at`을 `2027-01-06`, `issue`를 `408`로 갱신.
- `docs/security/dependency-scan.md`: 예외 만료일·추적 이슈 설명 동기화.

## Explicit exclusions

- Spring Boot 4.x / Spring Framework 7.x 마이그레이션(`#408`).
- `scripts/check-dependency-scan.py` 만료 검증 정책 완화.
- 프로덕션 Java·테스트 코드·인프라 변경.
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Files | Owner | Required review |
| --- | --- | --- | --- |
| 작업 계약 | `TASK.md` | 에이전트 | 사용자 승인 |
| 예외 설정 및 문서 | `config/security/dependency-exceptions.json`, `docs/security/dependency-scan.md` | 에이전트 | PR 백엔드 리뷰어(`@tkv00`) |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(clean working tree, `origin/main` `de1447bc`).

## Validation

```bash
python3 scripts/test-dependency-scan.py
./harness check
npm run hooks:validate
git diff --check
```

## Completion criteria

- `python3 scripts/test-dependency-scan.py` 통과 및 `config/security/dependency-exceptions.json` 파싱·만료일(`2027-01-06`) 검증 통과.
- `./harness check`, `npm run hooks:validate`, `git diff --check` 통과.
- PR의 `Dependency Scan / dependency-scan` CI 체크 통과.
