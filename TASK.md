# GitHub Issue #369 Task Contract

> Generated at: `2026-12-24T16:00:08+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `런타임 JDK CVE-2026-114938(java4shell) 대응: Temurin 21.0.13.1 이미지 반영`
- GitHub Issue: `#369`
- Branch: `fix/gh-369-temurin-pin`
- Base branch: `main` (`origin/main` `21356598`)
- Project: Qello Backend Roadmap #141 · P1 · In Progress · Bug
- 착수 승인: 2026-12-24 Byuntil
- 테스트 계획: 해당 없음. 애플리케이션 코드와 테스트를 바꾸지 않는다. 이미지 빌드와 `java -version`으로 확인한다.
- 병합·배포 승인: 없음. 병합하면 `Dockerfile` 변경으로 test-server에 자동 배포되므로 따로 승인받는다.

## Objective

test-server 이미지가 CVE-2026-114938이 수정된 Temurin 21.0.13.1 이상으로 빌드되도록 버전 태그를 고정한다.

## Scope

- `Dockerfile`의 build·runtime base 이미지를 `21.0.13.1_2` 태그로 고정하고 갱신 기준을 주석에 남긴다.
- test-server CPU의 `avx512vbmi` 지원 여부, 인증 전 Base64 디코딩 경로, CI JDK 버전을 확인해 이슈에 기록한다.
- 수정 이미지를 바로 쓰므로 `-XX:-UseBASE64Intrinsics` 임시 완화는 추가하지 않는다.

## Explicit exclusions

- base 이미지 digest 고정과 자동 갱신 도구, 로컬 개발 JDK, prod 런타임
- `.github/workflows/*.yml` 수정. CI는 이미 Temurin 21.0.13.1+2를 쓰고 있어 버전을 지정하지 않는다.
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 조사, 검증 | 오케스트레이터(Claude 세션) | 사람 승인 |
| `Dockerfile` | 구현 터미널 `omo-369-impl` | 독립 검증, PR 승인 |
| 서버 확인 | 사람 | - |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
git diff --check
docker build .
```

## Completion criteria

- 이미지 빌드가 통과하고 runtime의 `java -version`이 21.0.13.1 이상이다.
- emSign 루트 제거 검사가 새 이미지에서도 통과한다.
- CPU 플래그, Base64 경로, CI JDK 버전 확인 결과가 #369에 있다.
- 배포된 test-server 컨테이너의 `java -version`이 21.0.13.1 이상이다.
- Validation 명령이 통과한다.
