# #429 B 인프라 빌드 보고서 · D-14 개정 3

2026-12-31 · `infra/gh-429-db-password-rotation` · 기준 `d74eb8e6`

**상태: 로컬 구현·검증 PASS, 실제 plan·적용·운영 검증은 BLOCKED(사람 전용).** 승인받은 D-7 단위 시험 fixture까지 반영했다.

**중단 경위:** 개정 2는 SCRAM HBA와 저장 방식이 별개여서 서버 기본값이 `md5`일 때 교체와 복구가 모두 인증을 막을 수 있었다.
개정 3 승인을 받은 후 교체·복구 소켓 세션의 저장 방식만 SCRAM으로 고정했다. 실제 서버 설정은 확인하지 않았다.

## 구현 범위

| 파일 | 변경 |
| --- | --- |
| `infra/environments/dev/test-server/variables.tf` | DB 입력 sensitive·ephemeral, 새 값 형식 검증, 쓰기 버전 2만 허용. 기존 `value_wo` 배선 유지. |
| `infra/modules/app-server/user_data.sh.tftpl` | 기존 호스트의 SSM DB 값 조회, 소켓의 SCRAM 저장 방식 고정 및 새 TCP 양방향 확인. 커밋 전 명시적 종료 실패는 자동 보상하고, 시간 초과 등 종결 불명은 pending을 유지한다. 구 비밀번호 rollback은 거절한다. |
| `infra/environments/dev/test-server/README.md` | 사람의 보호 적용, 동결, 동일 HBA·소켓·로그 사전 확인, 커밋 경계 및 복구 절차. |
| test-server mock, `PushSecretDeploymentIntegrationTest.java`, `DbPasswordRotationIntegrationTest.java`, `PushSecretEncodingTest.java` | Terraform 입력 경계, 실제 PostGIS의 MD5 기본값 대조, 합성 장애·복구와 gzip 회귀, D-7의 새 DB 조회 항목 반영. 백신 시험은 승인한 합성 입력 한 줄만 바꾸고 IAM 기대값은 유지. |

일반 불변 배포에 새 비밀번호 형식을 소급하지 않는다. fresh 초기화와 A 단독·TLS 동작의 경계는 유지한다.
기존 리소스·IAM·workflow·backend는 변경하지 않았다. 상세 시험 결과는 [시험 보고서](../tests/gh-429-TEST-PLAN-GH-429-DB-PASSWORD.md)를 참조한다.

## 로컬 검증

- Terraform 1.17.3: `fmt -check -recursive infra`, `init -backend=false`·`validate`·TFLint 0.64.0은 각각 적용 가능한 여섯 경로 통과. mock은 test-server 26건, app-server 7건 통과.
- Checkov 3.3.9: 525건 통과, 실패 0, 기존 예외 9건. 인프라 보호 workflow 합성 검사 26건 통과.
- 최종 runtime으로 D-14 전용 JUnit 7건 통과. 고정 옵션을 제거한 MD5 기본값 제어 경로의 TCP 실패도 확인했다.
  최대 메타데이터의 최종 Terraform 렌더는 Base64 디코딩 후 gzip **15,725 B / 16,384 B**이고, 해제된 셸은 `bash -n` 통과.
- `./harness check`, `npm run hooks:validate`, `git diff --check`, `spotlessJavaCheck` 및 두 통합 Java 파일의 `checkstyleFixture` 통과.
- 독립 정적 검토에서 종료 코드와 시간 초과의 보상 경계, MD5 음성 대조, 게시 순서에서 추가 안전 결함을 찾지 못했다. 실행 검증은 별도로 집계한다.
- 전체 통합 1,238건 중 기존 조회 목록 단언 두 건만 실패했고, 해당 두 기대값을 수정한 뒤 2/2 재검증을 통과했다.
  당시 `./gradlew check`는 D-7 단위 시험 1건이 실패했고, 승인받은 fixture 두 줄을 더한 코드에서 통과했다. 독립 검증을 포함한 결과는 [시험 보고서](../tests/gh-429-TEST-PLAN-GH-429-DB-PASSWORD.md)를 참조한다.
- test-server provider lock SHA-256: `cae430f2d73b5801824589bbbaa93699ccbc93f57e2b150e959903f4a391713b`.

## 적용·운영 위험

- **CRITICAL (DB 역할 변경)**: 앱 재생성 동안 요청 실패가 가능하다. ALTER는 열린 세션을 끊지 않고 실행 DB 환경에는 O가 남을 수 있다.
  권한·접근을 제한하고 점검 창과 단독 DB 소비를 확인한다. 커밋 뒤에는 O 복구를 금지한다.
- 실제 plan/State 수치는 **미관측**이다. 검토할 사람 plan의 허용 범위는 대상 SSM 제자리 변경 1건, tier 불변, 그 외 갱신·생성·교체·삭제 0건이다.
  저장 plan 비노출, 실제 비용·수렴, 보호 apply 및 `OPS-01`은 승인된 사람 환경에서 별도 검증한다.
- 새 고정 리소스는 없다. 일반 배포당 SSM 조회 한 건이 늘며 실제 청구액은 측정하지 않았다.
- 실제 AWS·서버·비밀값에 접근하지 않았고, backend plan·apply·State 조작을 하지 않았다.
