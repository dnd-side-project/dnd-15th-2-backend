# TEST-PLAN-GH-429-DB-PASSWORD · DB 비밀번호 교체

**APPROVED · 미실행 · #429 / D-14 개정 3 · 작성 2026-12-30T23:11:38+09:00**

목표는 두 가지다. 새 앱이 건강해도 옛 암호가 통하면 실패해야 한다. 게시 도중 중단돼도 역할·파일·앱을 같은 세트로 복구해야 한다. 근거: `TASK.md:20–36,65–70`, D-14 개정 3의 중단 표, `user_data.sh.tftpl:714–784,824–886,913–920`. 아래 ID의 접두사는 `TEST-PLAN-GH-429-DB-PASSWORD-`, 우선순위는 모두 P0다.

### 실제 PostGIS — 인증·비노출 두 시험

| ID | 준비와 실행 | 통과 기준 |
|---|---|---|
| DB-01 | 고정 이미지와 합성 O/N으로 실제 전달 함수를 호출한다. 소켓에서 무TTY `\password` 두 줄 불일치 → 일치 순으로 실행한다. TCP는 DB 컨테이너 안의 `psql -X -W -h db`와 stdin, 같은 역할·DB로 매번 새 연결을 연다. | 불일치면 변경 없이 실패. 일치하면 N 질의 성공·O 인증 거부, O로 복구하면 반대다. `LC_ALL=C`에서 대상 역할의 인증 실패 메시지만 거부로 인정한다. loopback에서 틀린 값이 통하거나 DNS/timeout으로 실패한 결과는 증거가 아니다. ALTER 전 열린 연결은 살아 있고 DB 컨테이너와 데이터는 유지된다. |
| DB-01 · HBA 대조 | DB 자기 주소는 SCRAM, 앱 출발 주소는 trust인 HBA를 격리 DB에 적용한다. 같은 DB·역할·TLS 조건으로 `pg_hba_file_rules`에서 첫 일치 행을 대조한다. | `-h db`의 옛 암호 거부만으로 통과하지 않는다. SQL 점검이 서로 다른 행과 non-loopback trust를 찾아 교체 전 중단해야 한다. |
| DB-01 · 소켓 대조 | 암호를 요구하는 소켓에 유효한 합성 `PGPASSWORD`·`PGPASSFILE`·`PGSERVICE`·기본 `.pgpass`를 준비한다. 사전 점검·변경·복구의 공통 `-X -w -h <소켓-디렉터리>` 경로를 실행한다. | 세 경우 모두 암호를 빌려 쓰거나 TCP로 전환하지 않고 접속에 실패한다. 역할 암호는 바뀌지 않는다. |
| DB-01 · 저장 방식 | 서버 기본값을 `password_encryption=md5`로 바꾼 격리 DB에서 실제 변경·복구 경로를 실행한다. | N 교체 뒤 N 성공·O 거부, O 복구 뒤 반대다. 옵션을 빼면 이 시험이 실패해야 한다. |
| DB-02 | 격리 DB에서 합성 표식으로 실패한 ALTER의 오류 로그를 양성 대조한다. 같은 실패와 정상 `\password`를 변경·복구용 세션 설정으로 반복한다. | 대조군에서 원문을 탐지하고 보호 세션에서는 원문·SCRAM 검증자가 DB 로그에 없다. 자식 argv/추가 환경, runtime stdout/stderr, 예외·시험 결과에도 없다. 원문 대신 검출 여부만 단언한다. |

### 합성 sandbox — 순서·중단·복구

| ID | 준비와 실행 | 통과 기준 |
|---|---|---|
| INT-01 | B 병합 후 apply 전, 새 형식에 맞지 않는 O가 SSM과 게시본에서 같은 경우로 일반 배포한다. 같은 비규격 값을 변경 후보로도 넣고, 정상 변경·조회 실패·허용 외 DB 차이·TLS 변경을 대조한다. | 불변 O는 형식 검사·ALTER 없이 성공하고 비규격 변경 후보는 게시 전 거절된다. 정상 변경은 pending 동기화 → 파일 쌍 게시·디렉터리 fsync → ALTER → app 재생성 → health·TCP → previous·pending 삭제·디렉터리 fsync 순이다. 조회 실패·허용 외 차이·동시 TLS 변경은 게시 전 거절. 다음 일반 배포는 DB 환경에 O가 남아도 성공. |
| INT-03 | D-14 중단 표 한 행당 한 지점: 배포 전, 게시 디렉터리 fsync 실패, ALTER 응답 유실, app 시작 중, 두 삭제 후 상태 디렉터리 fsync 실패, 커밋 후 TLS 실패, 보상 중단. 파일·역할·앱을 따로 관찰한다. | 게시 fsync 실패면 ALTER 없음, 삭제 fsync 실패면 정리 실패·커밋 성공 보고 없음. 재부팅 없는 프로세스 중단에서만 검증된 pending과 게시 전 SHA로 O를 복원한다(공란/다른 SHA 거절). O 성공·N 거부와 옛 앱 health 후 정리한다. 커밋 후 DB 암호가 다른 옛 SHA는 거절하고 TLS 실패에도 N을 유지한다. |
| INT-04 | health만 성공시키고 O도 성공하거나 네트워크 오류를 반환한다. ALTER 세션 지연·상태 UNKNOWN, 복구 재시도와 잠금 경합도 구분한다. | 단순 비정상 종료로 인수하지 않는다. ALTER/보상에 짧은 statement·lock timeout이 적용된다. 미종결 작업과 겹쳐 복구하지 않고, 종결 확인 후 같은 원본으로 수렴한다. |
| REG-01 | 기존 A rotating, 단일/dual/api TLS, `api-tls.pending`, fresh 부팅·workflow 추출·gzip 렌더 시험을 유지한다. A+B는 OR 조건, A 단독은 health 뒤 정리 실패를 주입한다. | A 단독 정리 실패는 실패로 보고하되 새 앱·서명/FCM 구성을 유지하고 DB 보상을 호출하지 않는다. 정상 교체는 구 previous 제거, 불변은 일반 보관. TLS pending은 거절. TLS·fresh 동작 불변, 최대 메타데이터의 Base64 디코딩 후 gzip ≤16,384 B(기준 약 13,217 B). |
| TF-01 | mock provider에서 표식 2/이전/이후/소수, 새 입력 31/32/64/65자·금지 문자 검사. runtime에서 특수문자 포함 O의 dotenv 왕복과 전달 불가 입력 거절 확인 | 기본·허용 표식 2, 새 값은 허용 범위만 수용. 입력 sensitive+ephemeral, write-only 속성 비표시. 격리 저장 plan의 합성 표식 비노출은 별도 확인한다. 변경 해시로 실제 값의 일치를 단정하지 않는다. |

### 사람이 확인할 사항 — OPS-01

1. 병합 전 동결(과거 run 재실행 포함), 예약 정지 전 복구 시간, Environment 입력 등록, 단독 plan과 보호 apply를 확인한다. 실패·UNKNOWN은 반영 상태 확인 전 재실행하지 않는다.
2. 의도한 N과 SSM이 MATCH이고 A 값도 실행 앱·게시본·SSM에서 비공개로 일치해야 한다. 직전 실제 소켓 복구 권한·HBA 대조·로그/수집 설정을 확인한 뒤에만 승인된 main에서 새 공란 배포를 한다.
3. 실제 변경, N 성공·O 거부, app/TLS health, 구 보관 파일 부재 후에만 저장소 secret을 제거한다. 날짜·성패만 기록한다. 실제 서버 조건은 **UNKNOWN**이며 확인 전 인수는 **BLOCKED**다.
4. 재부팅 후 pending이 남은 경우는 README 사람 절차로 검토한다. 어떤 복구 명령도 보내기 전에 역할이 받는 값부터 확인하며, pending만 보고 O로 되돌리지 않는다.

**실행 계약:** TF 담당은 `infra/environments/dev/test-server/tests/secret-rotation.tftest.hcl`, 통합 담당은 `src/integrationTest/java/com/dnd/qello/infrastructure/PushSecretDeploymentIntegrationTest.java`(기존 sandbox·렌더: 67–75,506–512,658–683)를 소유한다. 실제 DB 시험은 전용 볼륨·네트워크와 임시 합성 암호만 쓰고 생성한 자원만 정리한다. sandbox에서는 SSM/ECR/TLS를 대체한다. 새 Java 단위 시험 클래스(기존 `PushSecretEncodingTest`의 조회 목록 기대값 수정은 포함), fresh 기능, 백업·복원 시험, 실서비스 시험 자동화는 범위 밖이다.

**승인 후에만 실행:** JUnit 5 `@DisplayName`·클래스 생성 시각·계획 ID, `./gradlew integrationTest`, Terraform fmt·backend 없는 init·validate·mock test, 구성된 인프라 검사, `./harness check`, `./harness pr-ready --project-tests`, `npm run hooks:validate`, `git diff --check`. 독립 검증자가 P0별 결과와 잔여 위험을 `templates/test-report.md`에 따라 보고한다. 불일치·누출은 FAIL, 도구나 필수 사람 증거가 없으면 BLOCKED다. 승인: Byuntil, 2026-12-31T14:36:59+09:00, 발언 `"설계와 테스트 계획 승인"`. 개정 3 추가분 승인: Byuntil, 2026-12-31T15:16:47+09:00, 발언 `"두 가지 승인"`.
