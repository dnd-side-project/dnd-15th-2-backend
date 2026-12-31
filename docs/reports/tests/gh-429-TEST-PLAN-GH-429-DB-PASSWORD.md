# 시험 보고서 · TEST-PLAN-GH-429-DB-PASSWORD

2026-12-31 · #429 B / D-14 개정 3 · `infra/gh-429-db-password-rotation` · 기준 `d74eb8e6`

**전체 판정: 로컬 시험 PASS, 저장 plan 비노출과 `OPS-01`은 BLOCKED(사람 전용).**

**중단 경위:** 초기 구현에서 HBA가 SCRAM이어도 저장 방식이 MD5면 교체와 복구가 실패할 수 있어 중단했다.
개정 3 승인 후 세션 고정 옵션과 서버 기본값이 MD5인 PostGIS의 옵션 유무 대조를 추가했다.

## 범위와 환경

JUnit 5 / Java 21, 로컬 Docker Compose 5.4.0, production과 동일한 고정 PostGIS 이미지의 격리 프로젝트·볼륨,
Terraform 1.17.3 mock provider를 사용했다. 실제 비밀값·AWS 계정·배포 서버에는 접근하지 않았다.

## 실행 결과

| 검사 | 결과 |
| --- | --- |
| 변경 전 Terraform mock | 10 통과, 2 실패, 5 미실행. 기본 표식·ephemeral과 옛 표식 거절 실패를 재현했다. |
| 변경 전 배포 sandbox | 기존 배포가 DB SSM 입력을 조회하지 않는 전달 회귀 2건 실패를 관찰했다. 해당 클래스 전체 시도는 시간 제한으로 중단됐다. |
| 최종 test-server 및 app-server mock | 26 + 7건 통과. `antivirus-access`의 IAM 검증·기대값은 그대로다. |
| 수정 1 D-14 전용 JUnit | 7건 통과. 종료 코드 실패의 자동 보상 누락을 변경 전 재현했다. |
| 수정 2 PostGIS 음성 대조 | 옵션 적용 전, 실제 고정 이미지에서 `md5` 기본값을 상속한 교체·복구가 SCRAM 인증에 실패했다. |
| `PushSecretEncodingTest.tlsDomainParameterSeparation` | suffix 한 줄만 반영한 재시험은 실패. 추가 승인받은 조회 키 기대값과 합성 SSM 데이터 두 줄을 반영한 뒤 통과. |
| `./gradlew integrationTest` 전체 | 1,238건 중 1,236건 통과(최종 runtime 및 D-14 전용 7건 포함), 기존 배포의 옛 SSM 조회 목록 단언 2건 실패. |
| 기존 배포 `terraformGzipAndBothDeliveryPaths`, `existingHostDeployment` | D-14에서 바뀐 DB 조회 기대값 두 곳만 수정한 뒤 2/2 재실행 통과. 적용된 runtime이나 다른 통합 시험의 입력은 바꾸지 않았다. |
| `./gradlew check` | 두 줄 반영 전 FAIL(단위 2,182건 중 D-7 1건). 반영한 코드의 독립 실행은 PASS. 아래 독립 검증 참조. |
| `./harness pr-ready --project-tests` | 두 줄 반영 전 FAIL. 하네스 정적 검사는 통과했고 내부 Gradle 검사가 같은 D-7 실패를 재현했다. 최종 실행 결과는 PR에 기록한다. |
| Java `checkstyleFixture` / `spotlessJavaCheck` | 수정 1 Checkstyle 두 파일 및 최종 Spotless 통과. |

## 독립 검증

구현자가 아닌 오케스트레이터가 최종 코드와 승인받은 fixture 두 줄을 담은 별도 사본에서 실행했다.

- `./gradlew check` 통과. 단위 2,182건, 통합 1,238건, 실패 0. Spotless와 Java 규약 검사도 실제로 실행됐다.
- Terraform `fmt`, `init -backend=false`, `validate`, test-server mock 26건 통과.
- 배포 스크립트에 결함 7종을 하나씩 넣고 시험을 강제로 다시 실행했다. 모두 시험이 실패해 결함을 검출했다.

| 넣은 결함 | 결과 |
| --- | --- |
| 옛 비밀번호가 계속 통해도 무시 | 검출 |
| 복구 때 DB 역할을 되돌리지 않음 | 검출 |
| 바뀌지 않은 값에도 새 형식을 강제 | 검출 |
| SCRAM 저장 방식 고정 제거 | 검출 |
| 종료가 확인된 실패의 자동 복구 제거 | 검출 |
| 옛 비밀번호로 rollback 허용 | 검출 |
| 모든 TCP 오류를 인증 거절로 간주 | 검출 |

Gradle은 `user_data.sh.tftpl`을 시험 입력으로 추적하지 않는다. 템플릿만 바꾼 뒤에는 `--rerun`으로 다시 실행해야 한다.

## 승인 시나리오

| 시나리오 | 결과와 증거 |
| --- | --- |
| DB-01 | PASS. 서버 기본값이 MD5여도 세션을 SCRAM으로 고정하면 교체·복구 후 TCP 인증이 정상이다. 고정 옵션을 빼면 교체·복구 명령이 종료 코드 0이어도 인증이 실패한다. HBA 불일치·소켓 fallback 차단과 열린 세션·데이터 보존도 확인했다. |
| DB-02 | PASS. 격리 로그에서 합성 실패 구문의 양성 대조군 검출, 보호 세션에서 원문·SCRAM 검증자 미검출. 합성 sandbox에서 자식 인자·추가 환경·runtime 출력 누출 검사. |
| INT-01 | PASS. 불변 O·특수문자 round-trip, 형식·조회·비밀번호 외 DB 차이·동시 TLS 변경 거절, pending/게시 fsync와 ALTER·app·검사·삭제 순서, 다음 불변 배포. |
| INT-03 | PASS. 두 fsync·게시 중단, ALTER 종료 실패(변경 전후), 앱 종료 실패, 시간 초과·보상 중단·TLS 사후 실패를 주입했다. 종료가 확인된 실패는 O로 자동 복구하고 종결 불명은 pending을 남긴다. |
| INT-04 | PASS. N으로 바꾼 뒤 O 성공이나 DNS 오류는 커밋하지 않고 pending을 보존한다. 장애 제거 후 원 SHA로 복구한다. 잠금 경합을 차단하고 소켓 ALTER에 짧은 statement/lock timeout을 전달한다. |
| REG-01 | A+B 정리, 기존 A 단독·fresh·TLS 및 실제 gzip 부팅과 workflow 전달 회귀 통과(전체 시험과 수정한 2건의 재검증에서 확인). 최대 메타데이터의 최종 gzip **15,725 B / 16,384 B**. |
| TF-01 | mock 및 runtime PASS. 입력 경계·표식 2·write-only 비표시·전달 불가 O의 교체 거절. 격리 저장 plan 바이너리 비노출은 **BLOCKED**. |
| OPS-01 | **BLOCKED / 사람 검증 전용**. 실제 MATCH·HBA·소켓·로그/수집·서버 수렴·재부팅 후 판단은 확인하지 않았다. |

## 남은 위험과 인계

- 인증: 브리지 시험에서 N/O를 대조했지만 실제 앱 주소가 같은 SCRAM 규칙을 타는지는 배포 직전에 확인한다.
- 입력: 공백만 있는 값은 기존 공통 SSM 검증의 범위다. 지시에 따라 추가했던 회귀 시험을 제거하고 기존 검증을 유지했다.
- 복구·동시성: 잠금만으로 중단된 원격 작업 종결을 증명하지 않는다. `UNKNOWN`과 재부팅에는 동결 및 사람 확인이 필요하다.
- 데이터와 외부 연동: DB 컨테이너와 데이터의 보존을 격리 시험에서 확인했다. 실제 볼륨 손상·호스트 상실 복구, AWS 수렴과 실제 로그 수집기 비노출은 시험 범위 밖이다.
- 관련 문서: [승인 시험 계획](../../test-plans/gh-429-TEST-PLAN-GH-429-DB-PASSWORD.md), [빌드 보고서](../infrastructure/gh-429-D-14-build.md).
