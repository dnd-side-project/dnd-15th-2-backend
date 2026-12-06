# Dev Test Server

프론트엔드가 실제 백엔드에 붙어 테스트할 dev 서버 한 대를 만든다.
Infrastructure Design Report `docs/reports/infrastructure/gh-229-D-3.md`
(DESIGN-ID `D-3`, GitHub Issue #229 설계, #233 구현)를 따른다.
Push secret 주입은 승인된 `docs/reports/infrastructure/gh-364-D-5.md`(D-5, #364)를 따른다.
좌표 key 주입은 승인된 `docs/reports/infrastructure/gh-390-D-6.md`(D-6, #390)를 따른다.
HTTPS(TLS 종단)는 승인된 `docs/reports/infrastructure/gh-394-D-7.md`(D-7, #394)를 따른다.

## 리소스

| 리소스 | 설명 |
| --- | --- |
| VPC + 퍼블릭 서브넷 1개 | 단일 AZ. NAT Gateway 없음(예산 제약) |
| EC2 `t3.small`(x86_64) | IMDSv2 필수, Docker Compose로 백엔드+PostGIS 컨테이너 구동 |
| Elastic IP | 프론트엔드가 접근하는 고정 공인 IP |
| 데이터 EBS 볼륨(gp3, 10 GiB) | PostGIS 데이터 전용. 인스턴스와 분리, `prevent_destroy` |
| ECR 리포지토리 | 백엔드 이미지. 최근 `ecr_max_image_count`개만 보존 |
| SSM SecureString 파라미터 15개 | 기존 DB·access token 2개, D-5 push 설정 5개, D-6 좌표 current 설정 2개, D-9 운영자 OTP key 2개·시드 비밀 3개, D-7 TLS 호스트명 1개. `value_wo`로 값을 전달한다 |
| EventBridge Scheduler | 매일 새벽 3시 EC2 자동 정지(H-1). 자동 시작은 없다 |
| SSM 문서 + State Manager association | D-8 서버 백신. ClamAV 1.4를 설치·구성하고 매일 06:00 KST(State Manager cron을 UTC로 해석한다는 가정, apply 후 첫 정기 실행 시각으로 확인)에 다시 적용·판정한다. 모듈의 `enable_antivirus`(기본 true) |

## 예산

월 약 9.55 USD(평일 업무 시간 160시간 구동 가정). 예산 상한 10 USD 대비
여유 4.5%. 인스턴스를 끄지 않고 방치하면 초과한다(설계 보고서 §6, §8).
이 수치는 D-3의 과거 스케줄 구동 가정이다. 상시 구동 이후의 전체 서버 예산 재확인은
D-5 범위 밖 후속 항목이며, 이번 변경으로 예산 준수를 확인한 것은 아니다.

## 적용 절차

### 1. 사전 준비

`infra/environments/dev/storage`(#63)가 먼저 적용되어 있어야 한다. 그
스택의 `post_image_kms_key_arn` output 값을 이 스택의
`media_bucket_kms_key_arn` 변수에 넣는다.

### 2. terraform.tfvars 작성

```bash
cp terraform.tfvars.example terraform.tfvars
# media_bucket_kms_key_arn만 채운다. db_password/auth_token_secret은
# 이 파일에 적지 않는다.
```

### 3. 비밀값 준비

Terraform은 DB 비밀번호와 `QELLO_AUTH_ACCESS_TOKEN_SECRET` 값을 생성하지
않는다(D-3 §5 S-5). apply 시점에 별도로 제공한다.

```bash
export TF_VAR_db_password="<DB 비밀번호>"
export TF_VAR_auth_token_secret="<QELLO_AUTH_ACCESS_TOKEN_SECRET 값>"
```

### 4. init과 plan

```bash
terraform init \
  -backend-config="bucket=<bootstrap state_bucket_name output>" \
  -backend-config="region=ap-northeast-2"
terraform plan -lock-timeout=5m -out=tfplan
```

`apply`는 이 저장소의 정책상 보호된 `infrastructure-apply` GitHub
Environment workflow에서만 실행한다(AGENTS.md 4.8). 로컬이나 Claude Code
세션에서 apply하지 않는다.

## Push secret 준비와 입력

Secret owner·장애 담당은 `@Byuntil`, 백업 담당은 `@tkv00`다. dev 전용 Firebase 프로젝트와
발송 전용 서비스 계정만 사용하며 prod 프로젝트·기본 관리자 계정 credential을 넣지 않는다.
key 발급과 AES/HMAC 난수 생성·입력은 사람이 수행한다. secret 원문, 실제 프로젝트·계정 ID,
ARN과 `.env` 값은 저장소·Issue·로그·CLI 인자에 기록하지 않는다.

| Terraform 입력 | 보호된 workflow secret | 의미 |
| --- | --- | --- |
| `push_token_current_key_id` | `TF_VAR_PUSH_TOKEN_CURRENT_KEY_ID` | 현재 암호화 key ID |
| `push_token_current_encryption_key_base64` | `TF_VAR_PUSH_TOKEN_CURRENT_ENCRYPTION_KEY_BASE64` | standard Base64의 32-byte AES key |
| `push_token_fingerprint_key_base64` | `TF_VAR_PUSH_TOKEN_FINGERPRINT_KEY_BASE64` | AES와 독립적인 standard Base64의 32-byte HMAC key |
| `push_fcm_project_id` | `TF_VAR_PUSH_FCM_PROJECT_ID` | dev Firebase 프로젝트 식별자 |
| `push_fcm_credential_json` | `TF_VAR_PUSH_FCM_CREDENTIAL_JSON` | dev 발송 서비스 계정 JSON |

위 다섯 입력은 `sensitive`와 `ephemeral`이며 `value_wo`에만 전달한다. secret을 담은
Terraform data source나 output을 추가하지 않는다. saved plan의 write-only 입력은 apply 때도
동일한 보호된 입력 경로로 제공해야 한다. 기존 두 입력의 plan 취급이 바뀌었다는 뜻은 아니다.
값은 `infrastructure-apply`의 보호된 secret 입력으로 등록하며 SSM을 콘솔·CLI로 선생성하지 않는다.
다른 GitHub gate, Environment, dispatch 확인 문구와 트리거는 변경하지 않는다.

발급 후 compact UTF-8 JSON의 바이트 수만 기록한다. 기본은 Standard(4 KiB 이하)이며,
4 KiB 초과~8 KiB 이하일 때 credential 하나만 Advanced 비용이 승인되어 있다.
`push_fcm_credential_json_tier` 설정은 사람의 plan과 보호 workflow가 같은 값으로 실행되도록
검토된 Terraform 설정에 반영한 뒤 진행한다. ephemeral JSON에서 tier를 자동 계산하지 않는다.
8 KiB도 넘으면 저장 방식을 재설계할 때까지 중단한다.

새 값에는 각각 대응하는 `_version` 입력이 있다. 새 값 갱신 시 해당 version을 증가시키며
검토된 설정과 사람의 plan 증거에 반영한다. workflow에는 다섯 secret binding만 추가되어
version이나 tier가 secret 등록만으로 자동 변경되지는 않는다.
key ID·AES·HMAC을 배포마다 재생성하지 않는다. 암호화·fingerprint key 회전은 기존 기기
데이터의 복호화·매칭을 손상할 수 있어 별도 계획이 필요하다. 회전 재검토일은 `2027-05-20`이다.

## Push 적용 순서와 권한

1. 사람이 기존 MFA 인프라 역할로 정상 refresh를 사용하는 plan을 실행하고 plan SHA-256,
   normalized resource_changes SHA-256, 리소스 수를 구분해 검토 증거를 만든다.
   현재 plan 역할의 권한은 늘리지 않으며 `-refresh=false` 우회는 금지한다.
2. 인프라 PR·Environment 게이트를 통과한 보호 workflow에서 사람이 apply한다.
   AI 세션은 plan·apply·State/import/taint/force-unlock과 AWS 리소스 변경을 실행하지 않는다.
3. 기존 호스트는 user_data 변경만으로 갱신되지 않으므로 승인된 애플리케이션 배포의 SSM
   명령으로 `.env`와 `compose.push.yaml`을 staging·검증·게시한다. 인스턴스를 교체하거나
   user_data 전체를 재실행하지 않는다.
4. 새 다섯 설정의 존재·형식·JSON 파싱, app health, 기존 DB·access token과 데이터 볼륨 보존,
   SSM Agent Run Command 배포 경로, 허용 목록(현재 15개) 밖 read/decrypt 거부 및 기존 S3 key 접근을
   승인된 환경에서 검증한다. 값·실제 식별자·전체 Compose config를 로그에 출력하지 않는다.
5. #364의 apply와 기존 인스턴스 다섯 설정 주입 검증이 끝난 뒤에만 #365를 main에 병합한다.
   provider와 worker 활성화는 #366의 별도 범위다.

`AmazonSSMManagedInstanceCore`는 유지한다. 그 정책의 광역 파라미터 read를 좁은 Allow만으로
제한할 수 없어 runtime role에 허용 15개 밖 `GetParameter`·`GetParameters`의 명시적 Deny를
둔다. 복호화 Deny는 SSM 기본 key와 그 15개 encryption context에만 적용하며 S3 key는
건드리지 않는다. 실제 IAM·Run Command 동작은 정적 validate만으로 증명되지 않는다.

부팅 정의는 EC2 user data의 16 KiB 제한 때문에 `base64gzip`으로 압축해
`user_data_base64`로 전달한다. secret 값은 포함하지 않는다.
`user_data_replace_on_change = false`와 기존 AMI 무시 정책을 유지하며,
`lifecycle.ignore_changes`에 `user_data`와 `user_data_base64`를 추가한다.
최초 부팅에만 실행되는 user data의 gzip 전환 때문에 기존 인스턴스를 stop/start하지 않기
위한 예외다. 기존 호스트 설정은 D-5 H-2의 deploy workflow가 갱신한다.
추가 승인 증거는 https://github.com/dnd-side-project/dnd-15th-2-backend/issues/364#issuecomment-7037762767 이다.
이 예외로 기존 인스턴스의 부팅 정의 변경은 Terraform에서 반영되지 않으므로,
인스턴스 교체를 다루는 별도 Issue에서 예외 제거를 재검토한다. 실제 변경 효과는 사람의 plan으로 확인한다.

애플리케이션 배포에는 기존 설정에 더해 GitHub variable
`TEST_SERVER_SSM_PARAMETER_PATH_PREFIX`가 필요하다. 기존 root의 파라미터 경로 prefix를
`ssm_parameter_path_prefix` output으로 secret owner가 확인해 설정하며, 실제 값은 문서나 로그에 복사하지 않는다.
runner는 파라미터 이름만 SSM 명령에 넣고 값은 EC2 identity로 호스트 안에서 조회한다.

배포 fixture 테스트는 `docs/test-plans/gh-364-TEST-PLAN-GH-364-PUSH-SECRET-DEPLOY.md`에
추가 승인을 받아 가짜 fixture로만 작성·실행한다. 실제 AWS/GCP 호출과 live 검증은 제외한다.

## Push 배포 실패와 롤백

기존 호스트의 배포는 `.env`와 `compose.push.yaml`을 동일한 staging 작업에서 준비한다.
입력과 effective Compose config의 5개 값·이미지·기존 DB 설정을 메모리에서 비교한 후
파일별 rename으로 게시한다. shell의 `APP_IMAGE`를 상속하지 않으며 app만 재생성한다.
실패 메시지는 단계와 고정 코드만 반환하고 AWS·JSON·Compose 오류 원문은 출력하지 않는다.

호스트의 `/opt/qello/.runtime/previous.json`은 이전 `.env`와 override의 일치하는 한 세트를
담은 root-only 파일이다. override가 없었던 경우도 함께 기록한다.
H-4a에 따라 다음 성공 배포에서만 교체하고 날짜별 사본이나 기간별 보존은 만들지 않는다.
동일 구성 재실행은 기존 백업을 그대로 유지한다.
실패한 배포는 기존 성공 백업을 덮어쓰지 않는다.
파일 게시 중 강제 중단의 복구 정보는 별도 `pending.json`에 남으며 정상 배포는 이 상태를
조용히 무시하지 않는다. 이 파일도 secret이므로 출력하거나 일반 로그에 복사하지 않는다.

게시 이후 app 시작·health가 실패하면 workflow는 실패하고 active env/override를
이전 조합으로 복구한다. 이전 app 컨테이너의 재기동까지 자동으로 성공했다고 보장하지 않는다.
운영자는 기존 배포 workflow의 `image_sha`에 복구할 성공 이미지의 SHA를 지정해 수동 재배포한다.
이 경로는 현재 복구 구성 또는 보관된 직전 성공 세트와 SHA가 일치해야 하며, 최신 SSM을
재조회해 복구본을 덮어쓰지 않는다. 해당 세트가 없는 임의의 과거 이미지로 롤백하면 실패한다.
중단된 게시의 pending 복구본이 있으면 이를 우선하고, 없으면 보관된 이전 성공 세트를 먼저
확인하므로 같은 이미지 SHA에서 secret만 바꾼 배포도 이전 구성으로 복구할 수 있다.
health와 설정 존재/형식을 확인한 뒤 복구 완료로 판단한다. 실제 배포·복구는 사람이 수행한다.

## 좌표 current key 준비와 적용

current ID/key만 추가하고 previous 슬롯과 첫 회전은 별도 설계 전까지 사용하지 않는다.
발급·장애·병합 동결 담당은 `@Byuntil`, 복구본 담당은 `@tkv00`이며 회전 재검토일은
`2027-05-25`다. 사람이 독립적인 32-byte AES key를 생성하고 canonical standard Base64로
보호 저장한다. push AES/HMAC과 같은 key는 runtime에서 거부한다.
ID는 비공백·NUL 없는 문자열이고 UTF-8 255 bytes 이하여야 한다.

| Terraform 입력 | infrastructure-apply Environment secret | app 환경변수 |
| --- | --- | --- |
| `coordinate_current_key_id` | `TF_VAR_COORDINATE_CURRENT_KEY_ID` | `QELLO_COORDINATE_CURRENT_KEY_ID` |
| `coordinate_current_key_base64` | `TF_VAR_COORDINATE_CURRENT_KEY_BASE64` | `QELLO_COORDINATE_CURRENT_KEY_BASE64` |

새 두 secret은 repository/organization 수준에 등록하지 않는다. 사람이 scope·접근자·보호
규칙을 확인한 뒤 보호 Environment에만 등록한다. 값 변수는 sensitive/ephemeral이며
`value_wo`로만 전달한다. 이름 output을 공개 로그에 복사하거나 값 data source를 만들지 않는다.
SSM은 Terraform이 생성하므로 수동 선생성하지 않는다.

두 `_version` 변수는 current-only 기간 `1`만 허용하고, 두 리소스에는 `prevent_destroy`를 둔다.
이는 관리자 변경이나 리소스 블록 제거까지 막는 보호가 아니다. owner는 입력을 동결하고
사람 plan에서 삭제·교체·EC2 변경 0을 확인한다. 실제 key를 로컬 plan의 shell/tfvars/인자에
넣지 않으며 새 입력에는 형식에 맞는 공개 합성 fixture만 사용한다.
normalized plan hash는 write-only 실제 key 동일성의 증거가 아니다.

1. 사람이 실제 MFA·secret scope·IAM을 확인하고 원본과 복구본을 대조한다.
2. 인프라 PR 병합 직전 기존 배포가 끝났는지 확인한다. `@Byuntil`은 apply·주입 검증까지
   자동 deploy trigger 경로의 main 병합과 임의 dispatch를 동결한다. 유지할 수 없으면 병합을 보류한다.
3. 승인된 PR과 보호 Environment 게이트를 통과한 workflow에서 사람이 apply한다.
4. `image_sha`를 비운 정상 `workflow_dispatch`로 기존 앱에 먼저 주입한다.
   image_sha를 지정하면 보관 세트를 쓰는 rollback 모드여서 새 SSM 값을 읽지 않는다.
   문서/infra-only 병합은 자동 배포 trigger가 아니므로 명시적 정상 dispatch가 필요하다.
5. `@Byuntil`이 실제 SSM과 실행 중 컨테이너의 두 값을 원본·복구본과 fingerprint로 대조하고
   app health, DB/auth/push 보존과 범위 밖 read/decrypt 거부를 확인한다.
   실제 값·ID·전체 config/inspect·오류 원문을 출력하지 않는다.
6. 네 대상이 MATCH이고 #389 자체 gate도 충족한 뒤에만 #389를 병합하고 동결을 해제한다.

대조 규칙과 사람 로컬 MFA/Run Command 접근은 D-6 §7을 따른다.
UTF-8 ID와 strict decode한 key 각각에 byte 길이의 uint32 big-endian을 앞에 붙여 결합한
bytes의 SHA-256을 사용한다. 원본/복구본/SSM은 사람 로컬 메모리에서 비교하며,
컨테이너는 기대 fingerprint만 받은 Run Command가 MATCH/MISMATCH만 반환한다.
실제 key는 에이전트나 대조용 CI runner로 전달하지 않는다. 기대 fingerprint도 공개 로그·문서에
남기지 않고 명령 이력 접근을 제한한다. 비교 불능은 실패이며 #389 병합을 차단한다.

좌표도 기존 공용 runtime의 `.env`/`compose.push.yaml` staging·게시·previous/pending 복구를
사용한다. 실패 시 위 수동 rollback 경로로 요청 이미지와 맞는 세트만 복구한다.
#389 migration 이후에는 pre-#389 이미지로만 되돌리거나 좌표 key를 제거하지 않는다.
암호문과 백업이 요구하는 key는 보존하고, DB rollback은 #388 담당과 별도 승인한다.
첫 회전은 previous 인프라·reader-first 배포·기술적 배포/부팅 동결을 별도 승인받은 뒤에만 한다.

## 운영자 OTP key와 시드 비밀 준비와 적용(D-9)

`docs/reports/infrastructure/gh-400-D-9.md`(D-9, #400)에 따라 운영자 TOTP secret 암호화 key 2개와 시드 비밀 3개를
같은 SSM SecureString + `value_wo` 경로로 주입한다. 이 단계에서 시드는 꺼져 있다
(`QELLO_AUTH_OPERATOR_SEED_ENABLED=false`는 배포 runtime 상수). 운영자 계정은 새로 생기지 않는다.
시드 활성화는 #397 배포, test-server HTTPS(#394)와 평문 운영자 경로 차단 확인, TOTP secret 재발급 뒤 별도 PR로 한다.
OTP key는 current만 두며 previous 슬롯과 회전은 별도 설계 전까지 쓰지 않는다. 회전 재검토일은 `2027-06-04`다.
담당(key 발급·병합 동결 `@Byuntil`, 복구본 보관·TOTP 등록 운영자 `@tkv00`)은 H-7을 따른다.

| Terraform 입력 | infrastructure-apply Environment secret | app 환경변수 | 삭제 보호 |
| --- | --- | --- | --- |
| `operator_otp_current_key_id` | `TF_VAR_OPERATOR_OTP_CURRENT_KEY_ID` | `QELLO_OPERATOR_OTP_CURRENT_KEY_ID` | `prevent_destroy` |
| `operator_otp_current_key_base64` | `TF_VAR_OPERATOR_OTP_CURRENT_KEY_BASE64` | `QELLO_OPERATOR_OTP_CURRENT_KEY_BASE64` | `prevent_destroy` |
| `operator_seed_login_id` | `TF_VAR_OPERATOR_SEED_LOGIN_ID` | `QELLO_AUTH_OPERATOR_SEED_LOGIN_ID` | 없음 |
| `operator_seed_password` | `TF_VAR_OPERATOR_SEED_PASSWORD` | `QELLO_AUTH_OPERATOR_SEED_PASSWORD` | 없음 |
| `operator_seed_totp_secret` | `TF_VAR_OPERATOR_SEED_TOTP_SECRET` | `QELLO_AUTH_OPERATOR_SEED_TOTP_SECRET` | 없음 |

새 다섯 secret은 repository/organization 수준에 등록하지 않고 `infrastructure-apply` Environment secret에만 등록한다.
값 변수는 sensitive/ephemeral이며 `value_wo`로만 전달한다. SSM 파라미터는 Terraform이 만들므로 수동 선생성하지 않는다.
`_version` 변수는 1만 허용한다. 값을 바꿀 때는 승인된 코드 변경으로 제한을 풀고 version을 올린다.

준비할 값의 형식은 배포 runtime이 staging 전에 검사하고, 어긋나면 기존 `.env`·`compose.push.yaml`·실행 중 app을
보존한 채 배포를 멈춘다. 원문은 출력하지 않는다.

- OTP key ID: 비공백, NUL 없음, UTF-8 255 bytes 이하. 좌표·push key ID와 겹치지 않는 값으로 정한다.
- OTP key: 신뢰한 로컬 CSPRNG로 만든 32 bytes를 canonical standard Base64 한 줄로 만든다. push AES/HMAC key, 좌표 key와 같으면 거부한다.
- 시드 login ID: 앞뒤 공백 없음, 소문자, 50자 이하.
- 시드 초기 비밀번호: #376 규칙(출력 가능 ASCII, 72자 이하, login ID와 대소문자 무시 동일 금지, 영문 대문자·소문자·숫자·특수문자 중
  2종이면 10자 이상, 3종 이상이면 8자 이상). 첫 로그인 뒤 변경이 강제된다.
- 시드 TOTP secret: 20 bytes 이상 CSPRNG 값을 RFC 4648 Base32로 만든다. 같은 값을 운영자가 인증 앱에 직접 입력하며
  QR 이미지·메신저·에이전트에 보내지 않는다.

닉네임·지역 코드·locale·timezone은 비밀이 아니므로 SSM에 두지 않고 runtime 상수로 둔다. 바꾸려면 코드 리뷰를 거친다.

초기 적용 순서(이 순서를 지킨다).

1. 사람이 위 다섯 값을 만들어 Environment secret으로 등록하고, 원본과 복구본을 별도 보호 저장소에 보관한다.
2. 인프라 PR을 승인·병합한다. 병합 직전 기존 배포가 끝났는지 확인하고, `@Byuntil`은 apply·주입 검증이 끝날 때까지
   자동 deploy trigger 경로의 main 병합과 임의 dispatch를 동결한다. 새 runtime이 아직 없는 파라미터를 조회하면 배포가 실패한다.
3. 승인된 PR과 보호 Environment 게이트를 통과한 workflow에서 사람이 apply한다.
4. `image_sha`를 비운 정상 `workflow_dispatch`로 기존 앱에 주입한다. `image_sha`를 지정하면 보관 세트를 쓰는 rollback
   모드여서 새 SSM 값을 읽지 않는다.
5. OTP key ID·key를 좌표 key와 같은 방식(D-6 §7)의 fingerprint 대조로 원본·복구본·SSM·실행 중 컨테이너에서 확인한다.
   MATCH/MISMATCH만 남기고 하나라도 MISMATCH이거나 비교할 수 없으면 #397 병합을 막는다. 시드 비밀 세 개는 형식 검사만 한다.
   실제 값·ID·전체 config/inspect·오류 원문은 출력하지 않는다.
6. app health, DB·auth·push·좌표 값 보존, 실행 중 컨테이너에 다섯 변수와 `ENABLED=false`가 전달됐는지(값 출력 없이 존재 여부만),
   허용 목록 밖 파라미터 read/decrypt 거부를 확인한다.
7. 대조가 끝난 뒤에만 #397을 병합·배포하고 동결을 해제한다.

이 단계에서는 시드를 켜지 않는다. 시드가 켜지면 비밀번호와 TOTP secret이 있는 운영자가 새로 만들어지므로
후속 Issue의 전제 조건(HTTPS 적용, 평문 운영자 경로 차단 확인, TOTP secret 재발급)을 모두 충족한 뒤 상수를
`true`로 바꾸는 PR로만 활성화한다.

비밀 재등록 순서(TOTP secret 분실·노출 시). 반드시 이 순서를 지킨다.

1. SSM의 TOTP secret을 새 값으로 바꾸기 위해 Environment secret을 갱신하고 `_version`을 올리는 승인된 변경을 적용한다.
2. 정상 `workflow_dispatch`로 재배포해 새 값을 컨테이너에 주입한다.
3. 그 다음에 DB의 저장된 secret을 비운다. DB부터 비우면 재기동 때 노출된 옛 secret이 자동으로 다시 등록된다.

운영자 credential 행 자체를 지우지 않는다. 행을 지우면 알려진 초기 비밀번호로 운영자가 다시 만들어진다.

롤백은 위 Push 배포 롤백과 같은 경로를 쓴다. #397 병합 뒤에는 OTP key 설정을 제거하지 않는다.
OTP key 파라미터를 삭제하려면 `prevent_destroy` 해제를 별도로 승인받는다.

## HTTPS 적용 (D-7)

호스트의 Caddy 컨테이너가 443에서 TLS 1.2 이상을 종단하고 app 컨테이너로 프록시한다.
인증서는 Let's Encrypt가 TLS-ALPN-01로 발급·갱신하며 ACME 계정 키와 인증서는 데이터 볼륨의
`/data/caddy`(root 전용)에 저장한다. 80은 열지 않는다. 비용 증분은 0 USD다.
적용은 두 단계 PR로 나눈다. 이 문서는 1단계 구현을 다룬다. 2단계(8080 인바운드 규칙과
`SECURITY-EXCEPTION` 삭제, app 루프백 게시, dev 세션 쿠키 `secure`)는 1단계의 HTTPS 확인 뒤 별도 PR로 낸다.

1단계가 바꾸는 것은 443 인바운드 규칙 1개, `tls-domain` SSM 파라미터 1개, 인스턴스 Role의
SSM 조회 목록(14개에서 15개), 배포 runtime과 `application-dev.yml`의 프록시 설정이다. 8080 규칙과
app 게시 범위는 그대로라서 TLS가 실패해도 기존 평문 경로로 서비스가 이어진다.

### 사전 준비 (사람)

1. 도메인 등록 기관 DNS에 `<dev-api-domain>` A 레코드(Elastic IP)와 CAA 레코드
   `0 issue "letsencrypt.org"`, `0 issuewild ";"`를 둔다. AAAA 레코드는 두지 않는다. AAAA가 있으면
   Let's Encrypt가 IPv6로 검증을 시도해 실패한다. `dig`로 전파를 확인한다.
2. SSM 세션에서 `docker compose version`이 v2.24.4 이상인지, `docker info`의 daemon `iptables`가 기본값(true)인지
   확인한다(2단계 `!override`와 프록시 신뢰 전제).
3. `infrastructure-apply` Environment secret `TF_VAR_TLS_DOMAIN`에 호스트명을 등록한다.
   repository variable은 로그에서 마스킹되지 않으므로 쓰지 않는다. 형식은 소문자 LDH 호스트명이며
   와일드카드와 IP 주소는 `tls_domain` validation과 runtime 검사가 모두 거부한다.

| Terraform 입력 | infrastructure-apply Environment secret | 의미 |
| --- | --- | --- |
| `tls_domain` | `TF_VAR_TLS_DOMAIN` | HTTPS 호스트명. `sensitive`와 `ephemeral`이며 `value_wo`로만 전달 |
| `tls_domain_version` | 없음(기본값 1) | 값을 바꿀 때 증가시키는 `value_wo_version` |

### 적용 순서

1. 사전 준비 1~3을 끝낸다.
2. 1단계 PR을 병합하고 보호 workflow로 apply한다. 병합 직후 main push 자동 배포가 한 번 실행되는데,
   apply 전이라 `tls-domain` 조회가 publish 전에 실패하고 기존 구성은 그대로 유지된다. 예상된 실패다.
3. apply 뒤 배포 workflow를 `image_sha` 없이 수동 dispatch한다. runtime이 app 배포를 커밋한 다음 Caddy를 기동하고
   `https://<dev-api-domain>/actuator/health`가 CA 검증을 통과해야 성공한다.
4. D-7 §10 확인 절차 1~5, 8을 수행하고 클라이언트 base URL을 `https://<dev-api-domain>`으로 전환하도록 공지한다.
5. 2단계 PR로 8080 규칙을 삭제하고 배포 dispatch로 app을 루프백 게시로 전환한다. 확인 절차 6~7을 수행한다.
   `SECURITY-EXCEPTION` 만료일 2026-12-31 전에 끝낸다.

확인 절차의 명령과 판정 기준은 `docs/reports/infrastructure/gh-394-D-7.md` §10에 있다.
결과에는 성공 여부와 날짜만 남기고 실제 도메인·IP는 저장소에 기록하지 않는다.

### 배포 실패와 롤백

- TLS 단계(`runtime tls FAILED`)가 실패해도 app 배포는 이미 커밋되어 `pending.json`이 남지 않는다. DNS·CAA를
  고치고 `dig`로 전파를 확인한 뒤 일반 배포를 다시 실행한다. Let's Encrypt의 실패 검증 한도(같은 계정·호스트명
  시간당 5회)가 있어 확인 없이 반복 배포하지 않는다. 설정이 같아 Caddy가 재생성되지 않았다면 첫 probe가 실패할 때만
  runtime이 Caddy를 한 번 재기동한다.
- 이미지 rollback(`image_sha` 지정)은 SSM을 조회하지 않고 기존 `tls.env`를 그대로 쓰며 TLS 파일을 템플릿에서 다시
  만든다. rollback 세트(`.env`, `compose.push.yaml`)와 분리되어 있어 Caddy 구성이 TLS 이전으로 되돌아가지 않는다.
  TLS를 적용한 적 없는 호스트의 rollback은 `runtime tls SKIPPED`로 끝난다.
- TLS 자체를 철회하려면 1단계 revert PR과 보호 apply, 이어서 runtime을 되돌린 배포를 실행하고 사람이
  `docker compose rm -sf caddy`로 컨테이너를 내린다. 8080 규칙이 남아 있는 동안에는 평문 경로로 돌아간다.
  2단계 이후 평문 복귀는 2단계 revert와 `SECURITY-EXCEPTION` 재승인이 필요하다.

### 월간 점검

자동 만료 알림은 없다(비용 상한). 월 1회 SSM 세션 또는 로컬에서 남은 기간이 10일 미만인지 확인한다.

```bash
openssl s_client -connect <dev-api-domain>:443 -servername <dev-api-domain> </dev/null 2>/dev/null \
  | openssl x509 -noout -checkend 864000
```

`Certificate will not expire`가 나와야 한다. Caddy는 남은 수명의 약 1/3에서 갱신하므로 30일 기준은 정상 상태에서도
오탐한다. 인스턴스가 꺼져 있던 기간에 갱신 창이 지났다면 시작 후 `docker compose logs caddy`를 확인하고 필요하면
Caddy를 재시작한다.

## 값 갱신

`db_password`나 `auth_token_secret`을 바꿀 때는 같은 값을 다시 넣어도
`value_wo_version`(`db_password_version`, `auth_token_secret_version`)을
반드시 증가시켜야 Terraform이 갱신을 인식한다(`value_wo` 인자의 요구사항).

## 운영

- 접속은 SSM Session Manager로만 한다. 22번 포트는 열려 있지 않다.

  ```bash
  aws ssm start-session --target <instance_id output 값>
  ```

- 인스턴스가 꺼져 있으면 콘솔 또는 CLI로 수동 시작한다. 자동 시작은
  구현하지 않았다(자동 정지만 H-1 범위).
- 컨테이너 로그는 인스턴스 안에서 `docker compose -f /opt/qello/compose.yaml logs`로 확인한다.
- 데이터 초기화가 필요하면 데이터 볼륨을 재생성한다. Flyway가 빈 DB에
  스키마를 다시 적용한다(V1~V27).

## 서버 백신(D-8)

`docs/reports/infrastructure/gh-393-D-8.md`(D-8, #393)에 따라 모듈이 ClamAV 1.4 구성 SSM 문서와
State Manager association을 만든다. association 대상은 모듈이 이 인스턴스 ID 하나로 고정하며
스택 변수로 바꿀 수 없다. 이 스택은 `enable_antivirus`를 넘기지 않아 기본값(켜짐)을 쓴다.

association 일정 `cron(0 21 * * ? *)`은 06:00 KST이며, State Manager cron을 UTC로 해석한다는 가정(D-8 §1 ASSUMED)에 기댄다.
apply 후 콘솔에서 첫 정기 실행 시각이 06:00 KST인지 확인하고 다르면 표현식을 고친다.

첫 검사는 자동으로 시작하지 않는다. 낮 시간 apply 직후 2 GiB 서버에서 검사가 메모리를 쓰는 것을 피하기 위해서다.
apply 후 `sudo systemctl start qello-clamscan.service`를 한 번 실행하고 **끝난 뒤** 아래 화면을 캡처한다
(검사 시간은 최대 4시간이며 `systemctl is-active qello-clamscan.service`가 `inactive`가 되면 끝난 것이다).
검사 결과가 없으면 `sudo qello-av-status`에 마지막 검사 결과가 나오지 않는다.

apply 후 신고서 증빙은 다음 순서로 캡처한다. 상세 절차와 실패 코드 대응은
`docs/security/antivirus-operations.md`를 따른다.

1. Systems Manager → State Manager → `antivirus_document_name` output과 같은 이름의 association.
   상태 Success, 일정, 최근 실행 이력.
2. Session Manager에서 `sudo qello-av-status`. 엔진·시그니처 버전, 마지막 업데이트 성공, 다음 업데이트·검사 시각, 마지막 검사 결과.
3. `systemctl list-timers 'qello-*'`와 `sudo tail -n 20 /var/log/clamav/freshclam.log`.

캡처에서 계정 ID, 인스턴스 ID, IP와 ARN은 가린다. 문서는 콘솔에서 고치지 않고 PR로만 바꾼다.

## 알려진 제약

- 8080은 TLS 없이 평문 HTTP로 전체 공개된다(`SECURITY-EXCEPTION`,
  설계 보고서 §5 S-1). 테스트 계정과 테스트 데이터만 사용한다. D-7 2단계가 적용되면 이 규칙을 닫는다(만료 2026-12-31).
- 이 스택만으로는 애플리케이션이 정상 기동하지 않을 수 있다.
  `application.yml`의 알림(FCM) 관련 설정 등 기본값이 없는 속성이
  남아 있으면 컨테이너가 크래시 루프에 빠진다. dev 프로파일로 이 속성들을
  완화하는 작업은 #230 범위다.
