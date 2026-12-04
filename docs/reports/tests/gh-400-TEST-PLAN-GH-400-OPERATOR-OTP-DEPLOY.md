# Test Report: TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY

> Created at: `2026-12-04T07:17:14Z`
> GitHub Issue: `#400`
> DESIGN-ID: `D-9`
> Branch: `infra/gh-400-dev-operator-otp-ssm`
> Base: `origin/main` `e68fa0d4`(#397) 위로 rebase한 브랜치. 전체 통합 테스트는 직전 base `4cd6fbc6`(#398)에서 실행했다
> Test plan: `docs/test-plans/gh-400-TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY.md`(`APPROVED`, @tkv00, 2026-12-04)

## 1. Executive summary

- Result: `FAIL` (로컬 환경). 새 실패는 없다. `PushSecretDeploymentIntegrationTest` INT002가 로컬 macOS에서 실행 시간 예산
  180초를 넘는다. 같은 실패가 origin/main 기준선에도 있고 #399가 다루는 문제다. 이번 계획의 UNIT-001~008과
  INT-001~007은 모두 통과했다.
- Tested scope: 실제 배포 runtime(`user_data.sh.tftpl`의 `QELLO RUNTIME` 구간), Terraform `templatefile`/`base64gzip`
  부팅 payload, raw workflow shell, 실제 Docker Compose `config`, 합성 SSM double, Spring `Binder` 환경변수 binding.
- Unverified scope: GitHub Actions, 실제 AWS(SSM·KMS·실효 IAM), 실행 중 컨테이너, 앱의 OTP 암복호화(#397 범위),
  시드 활성화(후속 PR), 사람의 plan.
- Release recommendation: INT002 시간 초과는 PR에 기록하고 CI 결과로 판단한다. 표적 통과를 실제 배포 인수로 해석하지 않는다.

## 2. Environment

| Item | Version / safe description |
| --- | --- |
| Java | Gradle Java 21 toolchain; shell Java 17.0.8 |
| Spring Boot | 3.5.16 |
| Python | 3.12.1, PyYAML 6.0.3 |
| Docker Compose | v2.37.1-desktop.1, 실제 config/interpolation |
| Terraform | 1.15.8, fixture는 backend 없는 console/templatefile/base64gzip |
| Test runner | JUnit 5 |
| Host | macOS + Docker Desktop. 같은 머신에서 다른 세션의 Gradle·Docker 작업이 함께 돌았다(load average 6~18) |

합성 값만 쓰고 실제 AWS 실행 파일·metadata·SSM·ECR·서버에 접근하지 않았다.

## 3. Execution results

| Command / suite | Result | Tests | Duration | Evidence |
| --- | --- | --- | --- | --- |
| `./gradlew test --tests ...PushSecretEncodingTest --tests ...OperatorSeedEnvironmentBindingTest --rerun` (#397 rebase 후) | PASS | 15 + 9, 실패·오류·skip 0 | - | 표적 실행 직후 JUnit XML |
| `./gradlew integrationTest --tests ...PushSecretDeploymentIntegrationTest --rerun` (2회) | FAIL | 17, 실패 1, 오류·skip 0 | 1차: INT012 실패, INT002 167.2초 통과. 2차: INT002 180.666초 초과 | JUnit XML |
| `./harness pr-ready --project-tests` (base `4cd6fbc6`) | FAIL, exit 1 | 단위 1,920 실패 0 / 통합 1,048 실패 1(INT002 180.298초) | Gradle 18분 33초 | 로그·XML. 통합 실패로 뒤 task는 실행되지 않음 |
| `./gradlew check -x integrationTest --rerun-tasks` (base `4cd6fbc6`) | PASS, exit 0 | 단위 1,920 / 아키텍처 23 / 소스 관례 3, 실패·오류·skip 0 | 3분 28초 | 실행 후 XML |
| `./gradlew check -x integrationTest --rerun-tasks` (#397 rebase 후) | PASS, exit 0 | 단위 2,004 / 아키텍처 23 / 소스 관례 3, 실패·오류·skip 0 | - | 실행 후 XML |
| `./harness check` | PASS | 정책 검사 | - | Harness checks passed |
| `npm run hooks:validate` | PASS | hook 계약 | - | Husky validation passed |
| `git diff --check origin/main...HEAD` | PASS | 공백 검사 | - | exit 0 |
| `terraform -chdir=infra/modules/app-server test` | PASS | 3 passed | - | mock provider, 독립 검증자 실행 |

`--rerun`은 캐시 우회이며 실패 자동 재시도가 아니다. `check -x integrationTest`는 pr-ready에서 실행되지 못한 아키텍처·소스
관례 task를 돌리기 위해 별도로 실행했다. 통합 테스트를 제외했다는 점을 결과와 함께 기록한다.

### 기준선(origin/main `ce66349d`, 같은 머신)

`PushSecretDeploymentIntegrationTest` 13개 중 1개 실패: INT002 180.271초 시간 초과. 이번 브랜치 실패와 종류가 같다.

## 4. Scenario results

아래 ID 접두사는 `TEST-PLAN-GH-400-OPERATOR-OTP-DEPLOY`다.

| Scenario ID | Result | Owner 메서드 | 관찰한 계약 |
| --- | --- | --- | --- |
| UNIT-001 | PASS | `D9 UNIT001` | OTP key ID UTF-8 255바이트 경계, 필수 값 규칙 |
| UNIT-002 | PASS | `D9 UNIT002` | canonical Base64 32바이트만 수용, 오류 원문 미노출 |
| UNIT-003 | PASS | `D9 UNIT003` | push AES·push HMAC·좌표 key와 같으면 각각 거부 |
| UNIT-004 | PASS | `D9 UNIT004` | login ID 소문자·앞뒤 공백 없음·50 UTF-16 단위 |
| UNIT-005 | PASS | `D9 UNIT005` | `OperatorPasswordPolicy`와 같은 문자·길이·종류 경계 |
| UNIT-006 | PASS | `D9 UNIT006` | 20바이트 이상 Base32, 끝 padding·대소문자 무시 |
| UNIT-007 | PASS | `D9 UNIT007` | 중복 할당만 교체, CRLF·무관한 multiline 보존, 멱등 |
| UNIT-008 | PASS | `OperatorSeedEnvironmentBindingTest` 9개 | 환경변수 8개(#397의 `totpSecret` 포함)가 `OperatorSeedProperties` 각 필드에 binding, 이름별 대조군 |
| INT-001 | PASS | INT001 | 새 5값과 상수 5개(`ENABLED=false`) effective 일치, `.env` 1회 할당, override 키 집합, SSM 조회 14개 |
| INT-002 | PASS | INT014·INT015·INT016 | 필드별 ParameterNotFound·빈 값·NUL·형식 오류 17종에서 게시 세트·백업 보존, `up` 없음, 정상 세트로 회복 |
| INT-003 | PASS | INT005·INT008 | 부팅·workflow 경로 effective 값 동일(새 5 + 상수 5), gzip 16 KiB 이하 |
| INT-004 | PASS | INT010·INT007·INT003 | `image_sha` rollback 보관 세트 복원, legacy 세트 복원 시 새 키 부재, get-parameter 증가 0 |
| INT-005 | PASS | INT004 | 새 5값이 모두 다른 B 세트로 갱신, 직전 성공 세트 하나만 보관 |
| INT-006 | PASS | INT006 | 운영자 실패 4건 추가, 출력·payload에 OTP key·비밀번호·TOTP sentinel 없음 |
| INT-007 | PASS | INT001 | 부모 환경 오염값(`ENABLED=true` 포함)이 쓰이지 않음 |

기존 단위 8개와 통합 13개는 삭제·skip·약화하지 않았다. 통합 클래스는 구조만 바꿨다.
- INT002·INT009의 기존 checkstyle 메서드 길이 위반을 helper 문자열로 나눴다.
- INT009 거부 후보를 INT009(형식 오류·round-trip)와 INT009B(누락·빈 값)로 나눴다. 배포당 SSM 조회가 9개에서 14개로 늘어서다.
  검증 항목은 줄이지 않았다.
- 누출 sentinel 목록 이름을 `coordinate_sentinels`에서 `secret_sentinels`로 바꿨다.

통합 실행자는 runtime scratch 사본을 일부러 망가뜨린 변형 4개(`ENABLED=true`, `RUNTIME_KEYS`에서 상수 제거, 부팅 map에서
TOTP 제거, OTP·좌표 key 동일 허용)를 돌려 모두 실패로 잡혔다고 보고했다. 실행자 보조 증거이며 Gradle 결과가 아니다.

## 5. Failures and diagnostics

| 실패 | 분류 | 근거 |
| --- | --- | --- |
| INT002 `TimeoutException`(180초 예산) | 테스트 환경 | origin/main 기준선도 180.271초로 실패. #399 진단: CI(Linux) 41초, 로컬 macOS 단독 173~198초. 케이스마다 성공 기준 배포를 반복하는 fixture 구조가 원인 |
| INT012 가상 시각 불일치(1차 실행만) | 테스트 환경(플래키) | 단독 재실행 통과. #399 진단: `workflow_runner`가 전역 `time.sleep`을 바꿔 `subprocess` 대기 루프가 가상 시계를 민다. #364부터 있음 |

- 재현 조건: 로컬 macOS + Docker Desktop, 다른 Gradle·Docker 부하.
- 미검증 범위: INT002가 끝까지 돈 결과(이번 브랜치에서는 1차 실행 167.2초 통과 1회).
- 남은 위험: 이번 변경으로 배포당 SSM 조회가 5개 늘어 INT002가 더 느려진다. CI 여유가 줄지만 41초 수준이면 예산 안이다.
- 후속: #399(fixture 수정)가 병합되면 같은 파일이므로 나중에 병합되는 쪽이 rebase한다.

민감값이 담길 수 있는 원격 오류 원문·전체 config는 보고서에 첨부하지 않는다.

## 6. Potential issues

- Application: 앱의 OTP 암복호화는 #397 범위다. #397이 먼저 병합되어 UNIT-008에 `totpSecret` binding을 더했다.
  #397 병합 후 base에서 전체 통합 테스트는 다시 돌리지 않았다. 배포 fixture 파일은 #397이 바꾸지 않았고, 나머지는 CI로 확인한다.
- Infrastructure: IAM·KMS 실효 권한, inline 정책 크기, `user_data` 변경에 따른 인스턴스 교체 여부는 사람의 plan에서 확인한다.
- Database: fixture는 DB에 접속하지 않는다. DB 서비스 정의 보존과 app만 재생성하는지만 확인했다.
- Concurrency/idempotency: 기존 lock 충돌·재실행 시나리오를 새 값과 함께 회귀 실행했다.
- Failure recovery: 조회·형식 오류는 게시 전 실패, rename·health 오류는 기존 복구 경계를 그대로 따른다.

## 7. Artifacts

- Build report: `docs/reports/infrastructure/gh-400-D-9-build.md`
- Unit XML: `build/test-results/test/TEST-com.dnd.qello.infrastructure.PushSecretEncodingTest.xml`,
  `build/test-results/test/TEST-com.dnd.qello.auth.config.OperatorSeedEnvironmentBindingTest.xml`
- Integration XML: `build/test-results/integrationTest/TEST-com.dnd.qello.infrastructure.PushSecretDeploymentIntegrationTest.xml`
- Design/approval: D-9, Issue #400 comments `7402762169`(설계), `7402822429`(테스트 계획)

## 8. Reviewer checklist

- [x] 실제 key·secret·계정·서버 식별자 없이 작성
- [x] 기준선과 이번 브랜치 실패를 구분
- [x] 실행하지 못한 범위(아키텍처·소스 관례를 별도 실행한 이유 포함)를 기록
- [ ] CI에서 `PushSecretDeploymentIntegrationTest` 통과 확인
- [ ] 사람이 plan·운영 인수를 완료함
