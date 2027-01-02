# Test Report: TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY

> Created at: `2027-01-02T18:37:06+09:00`
> GitHub Issue: `#482`
> Branch: `fix/gh-482-block-answer-visibility`
> Commit: `75487fe1` + working tree (최종 검사 기준)

## 1. Executive summary

- Result: `PASS`. 최신 `origin/main` 위에서 PR 준비 게이트를 통과했다. 단위 2,286·통합 1,267·배포 스크립트 61회, 실패와 건너뜀 0.
- Tested scope: 답변 ID·본문, 보낸 질문과 수신함의 목록·상세 전체/미읽음 수, 양방향 차단·해제와 읽음/신고 경계.
- Unverified scope: 별도 성능 테스트, RC-01 및 SAFE-04(BUG-016) 병합 후 실환경 검증.
- Release recommendation: PR 승인과 CI 통과 뒤 병합한다. 배포 뒤 SAFE-04를 다시 확인한다.

## 2. Environment

Java 21.0.13.1, Gradle 8.14.3, Spring Boot 3.5.16, 로컬 PostgreSQL 16/PostGIS 3.5 Testcontainers, JUnit 5.

## 3. Execution results

첫 실행 뒤 `origin/main`의 #499를 반영하고 오케스트레이터가 마지막 행을 실행했다. 그 위의 BLOCKED·FAIL은 반영 전 결과다.

| 명령 / 스위트 | 결과 | 테스트 / 소요 시간 |
| --- | --- | --- |
| 수정 전 전용 `integrationTest` | 의도한 실패 | 10회 중 9회 실패, 1회 통과; 15초 |
| 수정 후 전용 + 조회·신고 통합 | PASS | 46회 통과; 10초 |
| `./harness pr-ready --project-tests` (지정 uv/PyYAML 환경) | BLOCKED | 최신 `origin/main`보다 5커밋 뒤처져 Gradle 실행 전 중단 |
| `./gradlew --console=plain check` | FAIL | `:validateJavaConventionBaseline`에서 중단 |
| `./harness check` (uv/PyYAML), `npm run hooks:validate`, `git diff --check`, `spotlessJavaCheck` | PASS | 저장소 정책·훅·공백·포맷 |
| `./harness test-run --id TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY` | FAIL | 단위 2,277회 중 3회 실패; 36초. 통합 단계/보고서 생성 미도달 |
| `./gradlew --console=plain integrationTest` (별도 전체 통합 실행) | PASS | 155개 클래스, 1,262회 통과, 실패/스킵 없음; 3분 4초 |
| 최신화 후 `./harness pr-ready --project-tests` (uv/PyYAML), `npm run hooks:validate`, `git diff --check` | PASS | 단위 2,286·통합 1,267·배포 스크립트 61; Gradle 7분 28초 |

## 4. Scenario results

각 행은 `BlockAnswerVisibilityIntegrationTest`에서 매개변수별 2회 통과했다. 답변 ID·본문과 목록·상세 카드의 전체/미읽음 수를 같은 픽스처에서 비교했다.

| ID | 결과 | 동작 |
| --- | --- | --- |
| INT-001 | PASS | 질문자↔답변 작성자 차단, 제3자 유지 및 해제 복구 |
| INT-002 | PASS | 수신자끼리 차단 방향 교환, 본인·제3자 답변 보존 및 해제 복구 |
| INT-003 | PASS | 상호 차단 후 마지막 차단을 해제할 때만 복구 |
| INT-004 | PASS | 경계와 동시에 공개된 답변은 읽음 유지; 원본·읽음 시각 불변 |
| INT-005 | PASS | 차단 해제 후에도 신고로 숨긴 답변은 복구되지 않음 |

## 5. Failures and diagnostics

- 수정 전: 역방향 활성 차단을 누락해 본문과 전체/미읽음 수가 함께 남았다. 질문자 카드는 기대 `1/1` 대신 `2/2`, 수신자 카드는 기대 `2/1` 대신 `3/2`였다. 정방향 통제 사례는 통과했다.
- 수정 후 저장소 게이트: fetch한 `origin/main`은 `JAVA-CONV-0038`을 제거했고, 현재 브랜치에는 이 기존 항목이 남아 `QELLO-JAVA-BASELINE-007`이 발생했다. 단위 실패는 이 검사에 의존하는 `JavaConventionBaselineTest` 2건과 `JavaStaticAnalysisRuleTest` 1건이다. baseline과 기존 단언은 수정하지 않았다. 최신화 후 3건 모두 통과했다.
- 보고서 생성 명령은 단위 실패로 스캐폴드 전에 종료됐다. 이 문서는 같은 템플릿 경로에 수동으로 작성했다.

## 6. Potential issues

- 애플리케이션/DB: 읽기 SQL 다섯 지점에만 공통 판정을 적용했다. 기존 차단 인덱스를 사용 가능한 형태이며 스키마·데이터 마이그레이션은 없다. 운영 실행 계획·부하는 측정하지 않았다.
- 인프라/외부 API: PostGIS 테스트 컨테이너에서 실행했다. 외부 저장소·푸시 제공자 실호출, 자원 한계·운영 관측성은 미검증이다.
- 동시성/트랜잭션: 테스트 픽스처는 롤백되며 각 차단 상태에서 본문과 집계를 비교했다. 별개 요청 사이에 차단이 커밋되는 경우까지 동일 스냅샷을 보장하는 변경은 아니다.
- 복구: 마지막 활성 차단의 해제만 가시성을 복원한다. 재발행·읽음 초기화·데이터 대사는 필요하지 않다. 신고 숨김은 유지한다.

## 7. Regression and residual risk

- 슬롯 5/5: 차단자 미종결 슬롯 반환, `SKIP_PENDING` 정리, `ANSWERED`·상대방·제3자 항목 보존.
- 매칭 2/2: 수신 후보의 양방향 차단 제외, 좌표 매칭 차등 테스트 INT-011.
- 알림 3/3: fan-out/수신함 상세 양방향 제한, 알림함 INT-010, 푸시 provider 호출 전 양방향 차단 취소.
- 숨겨진 답변의 공감 자격은 #482 범위 밖이다.

## 8. Artifacts

- 테스트 계획: `docs/test-plans/gh-482-TEST-PLAN-GH-482-BLOCK-ANSWER-VISIBILITY.md`
- 실행 증거: `.harness-local/orchestration/gh-482-evidence.md`
- CI/PR: 미실행/미생성.

## 9. Reviewer checklist

- [x] 비밀정보 없음.
- [x] 미실행 검증 명시.
- [x] 작업 브랜치 최신화 후 PR 준비 게이트 재실행 및 독립 검증.
