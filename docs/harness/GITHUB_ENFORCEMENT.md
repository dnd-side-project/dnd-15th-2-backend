# GitHub Enforcement Setup

저장소 파일만 추가해도 GitHub 설정이 자동으로 활성화되지는 않는다. 저장소
관리자가 아래 항목을 한 번 설정해야 한다.

## 1. Default branch Ruleset

GitHub 저장소의 `Settings → Rules → Rulesets`에서 `main-ruleset`이 `main`에
적용된다.

- 병합에는 PR이 필요하다. 필수 승인 수는 0명이며, Code Owner 리뷰와
  새 커밋 push 시 기존 승인 해제는 요구하지 않는다.
- 필수 검사는 `policy`, `test`, `deployment-test`다.
- force push와 브랜치 삭제를 차단한다. 우회 대상은 없다.

일반 PR은 필수 검사를 통과하면 승인 없이 병합할 수 있다. 인프라 적용에 필요한
승인은 apply workflow와 `infrastructure-apply` Environment가 별도로 강제한다.

`sync-labels`는 PR 이벤트에서 실행되지 않고, `classify-pull-request`는
`pull_request_target`이 차단되면 검사 결과를 보고하지 않는다. 필수 검사로
지정하면 결과를 기다리느라 모든 PR의 병합이 막힐 수 있어 둘 다 제외한다.

## 2. Infrastructure approval reality

`.github/CODEOWNERS`는 `@Byuntil`, `@tkv00`에게 리뷰를 요청하지만 두 사람의
승인을 모두 보장하지 않는다.

이 저장소의 apply workflow는 GitHub Review API를 확인해 두 사람이 현재 PR
head를 승인했는지 검증한다. 새 커밋이 push되면 예전 승인은 인정하지 않는다.

## 3. Protected Environment

`Settings → Environments → New environment`:

- Name: `infrastructure-apply`
- Required reviewers: 백엔드 승인 책임자
- Prevent self-review: 활성화
- Deployment branches: 보호된 정책에 맞게 제한

Environment 승인 하나만으로 두 명 승인을 대체하지 않는다. workflow 내부의
exact-head 두 명 승인 검사가 함께 필요하다.

## 4. Repository variables

`Settings → Secrets and variables → Actions → Variables`:

| Variable | Purpose |
| --- | --- |
| `INFRA_APPLY_ENABLED` | 평소에는 만들지 않거나 `false`; 적용 창에서만 `true` |
| `AWS_REGION` | 승인된 AWS region |
| `AWS_INFRA_DEPLOY_ROLE_ARN` | GitHub OIDC가 assume할 배포 role |

실제 값은 이 문서, Issue, PR, 로그에 복사하지 않는다.

## 5. AWS OIDC

- GitHub Actions OIDC provider를 사용한다.
- 장기 access key를 GitHub Secret으로 저장하지 않는다.
- 신뢰 정책은 저장소, branch/environment, workflow 조건으로 제한한다.
- 배포 role은 IaC에 필요한 최소 action/resource만 허용한다.
- plan과 runtime role을 가능하면 분리한다.

## 6. Apply 실행

`Actions → Infrastructure Apply → Run workflow`에서 입력한다.

```text
PR: 123
Terraform dir: infra/environments/dev
Confirmation: APPLY PR-<PR-NUMBER>
```

다음 중 하나라도 없으면 workflow가 실패해야 한다.

- `INFRA_APPLY_ENABLED == true`
- 열린 non-draft PR
- 두 명의 정확한 head 승인
- `infra/` 아래 유효한 Terraform root
- 정확한 확인 문구
- protected Environment 승인
- OIDC role

## 7. Label policy

라벨 정의와 자동 분류 규칙은
[`LABELS.md`](./LABELS.md)와 `.github/label-catalog.json`을 기준으로 한다.

- 모든 Issue와 PR은 `type: *` 라벨을 정확히 하나 가져야 한다.
- PR의 type은 branch 접두사에서 자동 산출한다.
- GitHub Project가 우선순위와 스프린트의 원본이므로 우선순위 라벨은 만들지
  않는다.
- label sync는 기존 라벨을 삭제하지 않고 canonical 라벨만 생성·갱신한다.

라벨 분류는 §1의 병합 필수 검사가 아니다. GitHub는 공개 저장소에서
`pull_request_target`을 기본 차단하므로, PR 라벨 자동화에는 이 이벤트를
명시적으로 허용하는 정책이 필요하다.

저장소의 `Settings → Actions → Policies`에서 다음 이벤트 정책을 설정한다.

- 이름: `label-policy-events`
- 대상: `.github/workflows/label-policy.yml`만
- 허용 이벤트: `push`, `issues`, `pull_request_target`, `workflow_dispatch`

이 정책은 허용 목록이므로 워크플로에 트리거를 추가할 때 정책도 함께 갱신한다.
`pull_request_target`은 PR 코드를 checkout하거나 실행하지 않는 조건으로만
허용한다. PR 라벨 분류는 checkout 없이 GitHub API만 호출한다.

GitHub 공식 문서: [기본 차단과 보안 조건](https://docs.github.com/en/actions/reference/security/securely-using-pull_request_target),
[Actions 정책 API](https://docs.github.com/en/rest/actions/policies).
