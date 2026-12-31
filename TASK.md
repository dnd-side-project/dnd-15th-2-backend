# GitHub Issue #429 Task Contract

> Generated at: `2026-12-30T23:08:27+09:00`
>
> 이 파일은 현재 작업 브랜치의 계약이다. 저장소 전역 정책은 `AGENTS.md`를
> 따른다.

## Work gate

- Title: `test-server access token 서명 키·FCM 발송 계정 키·DB 비밀번호 교체`
- GitHub Issue: `#429`
- Branch: `infra/gh-429-db-password-rotation-v2`
- Base branch: `main` (#483을 되돌린 PR의 병합 이후)
- DESIGN-ID: `D-14` · Terraform · 설계 상태 `APPROVED_FOR_BUILD`(개정 3, 개정 2 독립 검토 보안·비용 PASS). D-12의 B(DB 비밀번호)를 이어받는다.
- 방향 결정: 2026-12-30 Byuntil 발언 `"전부 추천으로 진행해줘"`. (1) 배포 스크립트가 교체한다. (2) 백업·복원 시험 대신 교체 직전 실제 서버의 소켓 복구 경로 확인을 필수 조건으로 둔다. (3) 이 세션이 조율하고 OmO가 설계·구현한다. **이 결정은 설계 승인이 아니다.**
- 설계 승인: `D-14` 개정 2, Byuntil 발언 `"설계와 테스트 계획 승인"` (2026-12-31T14:36:59+09:00).
- 테스트 계획 승인: `TEST-PLAN-GH-429-DB-PASSWORD`, 같은 발언. plan·적용·배포와 커밋·PR은 포함하지 않는다.
- 수정 범위 추가 승인: `infra/environments/dev/test-server/tests/antivirus-access.tftest.hcl`의 합성 `db_password` 한 줄, Byuntil 발언 `"시험 파일 한 줄 수정 승인"` (2026-12-31T14:46:56+09:00). 시험 내용과 기대값은 바꾸지 않는다.
- 설계 개정 3과 시험 추가 승인: 교체·복구 세션의 `password_encryption=scram-sha-256` 고정과 서버 기본값 `md5` 회귀 시험, `PushSecretEncodingTest`의 조회 목록 기대값에 `"db-password"` 추가. Byuntil 발언 `"두 가지 승인"` (2026-12-31T15:16:47+09:00).
- 단위 시험 fixture 추가 승인: `PushSecretEncodingTest`의 별도 조회 키 기대값과 합성 SSM 데이터에 DB 항목을 넣는 두 줄. Byuntil 발언 `"세 가지 승인"` (2026-12-31T17:06:38+09:00).
- 커밋·push·PR 생성 승인: 커밋 4개 분할, push, `infra: test-server DB 비밀번호 교체` PR. 같은 발언. plan·적용·배포는 포함하지 않는다.
- 재제출: #483은 승인 리뷰 없이 병합돼 되돌렸고, 같은 변경을 이 브랜치로 다시 올린다. 2026-12-31 Byuntil 발언 `"#483 되돌린후에 실제 변경을 담은 PR 다시 올려줘 KiriKoo02가 PR 올리도록 하고 Byuntil이 승인할게"`. 설계와 코드는 #483과 같고, #488이 더한 배포 시험 태그와 실행 잠금만 추가로 포함한다. plan·적용·배포는 포함하지 않는다.
- 교체 사유와 실제 값은 저장소·이슈·PR에 적지 않는다.

## Objective

test-server의 DB 비밀번호를 새 값으로 바꾸고 옛 값으로 접속할 수 없게 한다.

## Scope

- `db_password`의 쓰기 버전 상향과 입력 보호
- 정상 배포가 SSM의 새 값을 읽어 PostgreSQL 역할 비밀번호와 앱 구성을 함께 바꾸는 runtime 변경
- 중단·실패 때의 복구와 옛 값이 든 보관 세트의 rollback 제한
- 새 값의 Environment secret 등록과 저장소 수준 `TF_VAR_DB_PASSWORD` 제거 순서
- 필요한 테스트·README 변경(파일 목록은 설계에서 확정)

## Explicit exclusions

- 앱 서명 키·dev FCM 키(A, 완료), 좌표 key·push token key(#430), 운영자 OTP key, 운영(prod) 환경
- DB 역할 분리, RDS 이전, 백업 체계 신설
- 실제 비밀값 생성·등록·조회와 서버 접속. 사람이 직접 한다.
- 인프라 apply, 배포, 프로덕션 변경은 별도 승인 없이는 실행하지 않는다.
- Secret, 계정 식별자, 토큰, `.env` 값은 기록하지 않는다.

## Ownership

| Area | Owner | Required review |
| --- | --- | --- |
| 작업 계약, 검토, 커밋·PR | 오케스트레이터(Claude 세션) | 사람 승인 |
| 설계 보고서, 시험 계획 | 설계 터미널 `omo-429b-plan` | 독립 보안·비용 검토, 사람 승인 |
| 구현·테스트 | 구현 터미널 `omo-429b-impl` | 독립 검증, PR 승인 |
| PR 작성자 확인 | KiriKoo02 | 병합 전 변경 전체 직접 검토와 PR 댓글 |
| 비밀값 준비, plan·적용·배포, 서버 확인 | Byuntil | 작성자가 아닌 PR 승인, Environment 승인 |

## Existing user-owned changes

- 작업 시작 시 `git status --short` 결과: 비어 있음(`origin/main`에서 분기한 새 worktree).

## Validation

```bash
./harness check
./harness pr-ready --project-tests
npm run hooks:validate
terraform fmt -check -recursive
terraform init -backend=false
terraform validate
git diff --check
```

## Completion criteria

- 설계 상태가 `APPROVED_FOR_BUILD`이고 사람의 승인 증거가 있다.
- 사람이 실행한 plan이 `aws_ssm_parameter.db_password` 제자리 갱신 1건만 포함한다.
- 배포 뒤 app health와 DB 연결이 정상이고, 앱과 같은 TCP 경로에서 옛 DB 비밀번호가 거부된다.
- 결과는 성공 여부와 날짜만 기록한다.
