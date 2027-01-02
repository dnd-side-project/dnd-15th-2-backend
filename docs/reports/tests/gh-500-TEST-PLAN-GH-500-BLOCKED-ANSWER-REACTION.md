# Test Report: TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION

> Created at: `2027-01-02T19:34:25+09:00`
> GitHub Issue: `#500`
> Branch: `fix/gh-500-blocked-answer-reaction`
> Commit: `3654894e` + 미커밋 작업 변경

## 1. Executive summary

- Result: `PASS`. 답변 목록과 같은 가시성 규칙을 적용한 PUT·내부 toggle, DELETE 회귀, outbox 저장, OpenAPI 및 전체 로컬 검사를 검증했다.
- Unverified scope: 자격 판정 직후 차단이 커밋되는 경합은 강제 재현하지 않았다. 운영 배포와 별도 성능 태스크는 범위 밖이다.
- Release recommendation: 독립 검증과 PR 승인 단계로 인계한다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | 21.0.13.1 |
| Spring Boot | 3.5.16 |
| Database | Docker 29.7.2 / PostgreSQL 16 + PostGIS 3.5 Testcontainers |
| Test runner | JUnit 5 / Gradle |

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | ---: | --- | --- |
| 운영 코드 변경 전 `integrationTest --tests '*BlockedAnswerReactionIntegrationTest'` | 예상 RED | 15 (실패 13) | 10초 | 차단 네 조합에서 403 대신 200, 공감·이벤트 1/1 |
| 서비스 연결 전 `test --tests '*AnswerReactionServiceTest'` | 예상 RED | 10 (실패 6) | 5초 | 자격 거절 4, 새 단건 스텁 미사용 2 |
| 대상 단위·통합 검사 | PASS | 54 | 16초 | 단위 10, 신규 통합 15, 기존 목록·차단·알림 회귀 29 |
| `integrationTest --tests '*OpenApiSpecificationIntegrationTest'` | PASS | 33 | 10초 | PUT 설명과 PUT 403 설명만 변경 |
| `git fetch origin main` → `git log HEAD..origin/main` | PASS | — | — | 선행 커밋 없음 |
| `./harness pr-ready --project-tests` (지정 uv/PyYAML 환경, 1회) | PASS | 3,657 | 7분 55초 (Gradle) | 단위 2,288, 통합 1,282, 배포 스크립트 61, Java 관례 26; 실패·오류·건너뜀 0 |
| `./harness check`, `npm run hooks:validate`, `git diff --check` | PASS | — | — | 전체 검사 이후 각 종료 코드 0 |

## 4. Scenario results

아래 ID의 앞부분은 `TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION-`이다.

| Scenario ID | Result | Test class / method | Notes |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `AnswerReactionServiceTest` / `reactRejectsViewerWithoutEligibility`, `toggleRejectsViewerWithoutEligibility` | 공감 조회·쓰기와 outbox 호출 없음 |
| UNIT-002 | PASS | `AnswerReactionServiceTest` / `reactRejectsMissingAnswer`, `reactRejectsOwnAnswer`, `reactRejectsViewerWithoutEligibility` | 기존 식별자 오류와 두 거절 사유 보존 |
| UNIT-003 | PASS | `AnswerReactionServiceTest` / PUT·toggle·cancel 기존 성공 테스트 | 최초 이벤트, 반복 PUT, toggle 왕복, DELETE 멱등과 자격 조회 생략 |
| INT-001 | PASS | `BlockedAnswerReactionIntegrationTest#rejectsPutInBothBlockDirections` | 질문자 양방향 403, 공감·이벤트 0/0 |
| INT-002 | PASS | 위 PUT 테스트, `rejectsToggleForBlockedRecipient` | 다른 수신자 양방향 403 및 toggle 거절, 0/0 |
| INT-003 | PASS | `restoresReactionOnlyAfterBothBlocksAreReleased` | 한쪽만 해제하면 거절, 최종 해제 이후 반복 PUT도 1/1 |
| INT-004 | PASS | `preservesExistingReactionUntilDelete` | 차단 후 기존 행·시각·집계 유지, 반복 DELETE 이후 0/1 |
| INT-005 | PASS | `preservesThirdPartyReaction` | 제3자 공감·이벤트 유지, 전체 공감 수 2→1 |
| INT-006 | PASS | `rejectsPutInBothBlockDirections`, `preservesMissingAnswerError` | 차단·외부인 403 본문 동일(시각 제외), 미존재 400 |
| INT-007 | PASS | `rejectsUnlistedAnswerStates`, `suppressesOnlyReportersReaction` | 삭제·숨김·심사·반려·본인 신고는 목록 제외 및 0/0, 타인 신고 대조군 1/1 |

## 5. Failures and diagnostics

초회 통합 테스트의 JSON matcher 컴파일 오류를 수정한 뒤 운영 코드 변경 전 RED를 다시 확보했다. 최종 RED 실패는 누락된 공감 자격 판정에 해당한다. 운영 코드 연결 후 대상 및 전체 검사에서 실패·차단 항목은 없다.

## 6. Potential issues

- **애플리케이션:** 목록·단건이 같은 가시성 SQL 조건을 공유한다. 정상 공감 자격 조회는 기존 3회(답변·수신 항목·단건 `EXISTS`)를 유지한다. 없는 답변만 400이므로 존재 여부는 여전히 추론 가능하다.
- **인프라·DB:** 인프라, 스키마, V8 지연 트리거를 바꾸지 않았다. V8은 자기 답변 금지와 질문자·수신자 집합 소속만 보장한다.
- **동시성·트랜잭션:** 공감과 이벤트는 같은 `REQUIRES_NEW`에서 커밋한다. 동시 PUT의 1/1 수렴은 기존 통합 테스트가 검증했다. 판정 직후 차단이 커밋되면 이미 승인된 공감과 이벤트가 남을 수 있다.
- **외부 API·복구:** 실제 푸시 전송은 검증 범위 밖이다. 무결성 오류 뒤 재조회에 행이 없으면 기존 오류를 전파한다. 최종 차단 해제 후 재요청은 정상 처리된다.

## 7. Regression and residual risk

기존 목록 커서·정렬, DELETE, 제3자 공감과 집계 동작은 유지한다. 승인된 판정 시점 정책은 커밋 시점까지 차단 상태를 보장하지 않는다. 더 강한 보장이 필요하면 별도 설계와 검증이 필요하다.

## 8. Artifacts

- 테스트 계획: `docs/test-plans/gh-500-TEST-PLAN-GH-500-BLOCKED-ANSWER-REACTION.md`
- 로컬 증거: `.harness-local/orchestration/gh-500-evidence.md`
- 관련 ADR: `0001`(DB 소유권), `0002`(JPA/JDBC 경계)
- CI/PR: 생성하지 않음

## 9. Reviewer checklist

- [x] 보고서에 비밀정보 없음
- [x] 검증 범위 밖 및 미실행 항목 명시
- [x] 잔여 경합은 #500의 승인 범위로 기록
- [ ] 독립 검증 및 PR 설명 대조: 구현 세션 범위 밖
