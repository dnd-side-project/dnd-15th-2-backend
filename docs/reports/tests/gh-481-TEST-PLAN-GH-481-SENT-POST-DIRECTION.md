# Test Report: TEST-PLAN-GH-481-SENT-POST-DIRECTION

> Created at: `2026-12-31T17:36:58+09:00`
> GitHub Issue: `#481`
> Branch: `fix/gh-481-sent-post-direction`
> Commit: `d74eb8e6` 기준 미커밋 변경

## 1. Executive summary

- Result: `PASS`
- Tested scope: 보낸 질문 목록·상세의 `segmentKey` 조회와 응답, OpenAPI 스펙, 전체 단위·통합 회귀
- Unverified scope: 배포 환경의 실제 데이터, 새 응답을 받은 Android 앱의 재실행 후 표시
- Release recommendation: 코드 리뷰와 CI 통과 후 병합

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | Temurin 21 |
| Database | Testcontainers PostGIS 16 |
| Test runner | JUnit 5 |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| Unit | PASS | 2184 | 별도 측정 안 함 | `build/test-results/test` |
| Integration (전체) | 48건 환경 실패 | 1233 | 3분 39초 | `./harness test-run` |
| Integration (`PushSecretDeploymentIntegrationTest` 재실행) | PASS | 49 | 별도 측정 안 함 | PyYAML 설치 후 |
| `javaConventionCheck`, `./harness check`, `./harness pr-ready` | PASS | - | - | 로컬 실행 |

## 4. Scenario results

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-UNIT-001 | PASS | `SentPostApiMockMvcTest.exposesSelectedSegmentKeyWithoutOrigin` | 구현 전 실패 확인 |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-UNIT-002 | PASS | `SentPostApiMockMvcTest.keepsCardWhenSegmentKeyIsMissing` | 회귀 방지용. 구현 전에도 통과 |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-INT-001 | PASS | `SentPostQueryIntegrationTest.returnsSelectedSegmentForEveryDirection` | 구현 전 실패 확인 |
| TEST-PLAN-GH-481-SENT-POST-DIRECTION-INT-002 | PASS | `SentPostQueryIntegrationTest.keepsPostsWithoutAudienceWhilePaging` | 구현 전 실패 확인 |

## 5. Failures and diagnostics

- 실패한 명령: `./harness test-run --id TEST-PLAN-GH-481-SENT-POST-DIRECTION`
- 오류 요약: `PushSecretDeploymentIntegrationTest` 48건이 `ModuleNotFoundError: No module named 'yaml'`로 실패
- 재현 조건: `python3`에 PyYAML이 없는 로컬 환경
- 조치: 저장소 밖 임시 가상환경에 PyYAML을 설치하고 해당 클래스를 다시 실행해 49건 통과. 코드는 바꾸지 않았다.
- 미검증 범위: PyYAML이 있는 환경에서 전체 통합 테스트를 한 번에 실행하지는 않았다. CI에서 확인한다.
- 남은 위험: 없음. 실패는 이번 변경 범위와 관련이 없다.

## 6. Potential issues

- Application code: 활성 스킴이 바뀌면 앱이 모르는 키가 내려갈 수 있다. 앱은 모르는 키를 표시하지 않는다.
- Infrastructure and resource limits: 해당 없음.
- Database and migrations: 스키마 변경 없음. `post_audience`의 PK로 조인하므로 행이 늘지 않는다.
- Concurrency and idempotency, transactions: 쓰기 경로 변경 없음.
- External APIs: 해당 없음.
- Failure recovery and reconciliation: 코드 롤백만으로 되돌린다. 앱은 필드가 없는 응답도 허용한다.

## 7. Regression and residual risk

- 기존 응답 필드는 그대로이며 `segmentKey`만 추가된다.

## 8. Artifacts

- Test plan: `docs/test-plans/gh-481-TEST-PLAN-GH-481-SENT-POST-DIRECTION.md`
- CI run: 미실행
- PR: 없음

## 9. Reviewer checklist

- [ ] 보고서에 `.env` 값이나 비밀정보가 없음
- [ ] 미실행 테스트가 명시됨
- [ ] 잠재 문제에 후속 GitHub Issue가 연결됨
- [ ] 실행 결과와 PR 설명이 일치함
