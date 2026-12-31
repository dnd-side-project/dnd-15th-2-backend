variable "aws_region" {
  description = "리소스를 생성할 AWS Region. Infrastructure Design Report D-3(GitHub Issue #229/#233)에서 ap-northeast-2로 확정되었다."
  type        = string
  default     = "ap-northeast-2"
}

variable "project_prefix" {
  description = "infra/bootstrap의 infra-apply 역할이 관리 권한 범위로 사용하는 것과 동일한 접두사여야 한다."
  type        = string
  default     = "qello-dev"
}

variable "name" {
  description = "이 스택이 만드는 리소스를 식별하는 짧은 이름."
  type        = string
  default     = "test-server"
}

# --- 네트워크 -----------------------------------------------------------------

variable "vpc_cidr" {
  description = "테스트 서버 전용 VPC CIDR."
  type        = string
  default     = "10.60.0.0/16"
}

variable "public_subnet_cidr" {
  description = "퍼블릭 서브넷 CIDR."
  type        = string
  default     = "10.60.0.0/24"
}

variable "availability_zone" {
  description = "단일 AZ 배치 대상 가용 영역."
  type        = string
  default     = "ap-northeast-2a"
}

# --- 컴퓨트 -------------------------------------------------------------------

variable "instance_type" {
  description = "EC2 인스턴스 타입. Infrastructure Design Report D-3 §11에서 t3.small로 확정되었다."
  type        = string
  default     = "t3.small"
}

variable "app_port" {
  description = "부팅 compose가 app 컨테이너의 8080에 연결하는 호스트 포트. 인바운드로 열지 않는다. TLS를 적용한 호스트의 배포 runtime은 app을 127.0.0.1:8080에만 게시하므로 이 값이 반영되지 않는다. TLS를 적용한 적 없는 호스트의 rollback은 이 값의 전체 주소 게시를 유지한다."
  type        = number
  default     = 8080
}

variable "root_volume_size" {
  description = "루트 EBS 볼륨 크기(GiB)."
  type        = number
  default     = 8
}

variable "data_volume_size" {
  description = "PostGIS 데이터 전용 EBS 볼륨 크기(GiB). D-3 §6에서 10 GiB로 확정되었다."
  type        = number
  default     = 10
}

variable "spring_profiles_active" {
  description = "컨테이너에 전달할 Spring 프로파일. dev 프로파일 자체는 #230 범위다."
  type        = string
  default     = "dev"
}

variable "app_image_tag" {
  description = "user_data가 pull할 백엔드 이미지 태그. #231 배포 workflow가 새 태그를 밀어넣기 전까지 고정값을 쓴다."
  type        = string
  default     = "latest"
}

variable "compose_version" {
  description = "설치할 Docker Compose CLI plugin 버전(GitHub Release 태그)."
  type        = string
  default     = "v2.29.7"
}

# --- 자동 정지 가드레일 --------------------------------------------------------

# 자동 정지는 결정 항목 H-1(#233)로 승인된 예산 통제 수단이었다. 매일 03:00에
# 정지되지만 자동 시작이 없어 쓸 때마다 수동 시작이 필요한 운영 마찰 때문에
# 끄기로 재결정했다(#276). 상시 구동은 월 약 24.37 USD로 Issue #229의 월 10 USD
# 상한을 2.4배 초과하므로, 이 기본값을 false로 두는 것은 상한 재설정을 전제한다.
# 다시 켜려면 true로 되돌리고 apply하면 스케줄러 리소스가 재생성된다.
variable "enable_auto_stop" {
  description = "EventBridge Scheduler 자동 정지 활성화 여부. H-1(#233)로 승인되었다가 #276에서 비활성화로 재결정되었다."
  type        = bool
  default     = false
}

variable "auto_stop_schedule_expression" {
  description = "인스턴스를 정지할 cron 표현식. 결정 항목 H-1과 완료 조건은 매일 정지를 요구한다."
  type        = string
  default     = "cron(0 3 ? * * *)"
}

variable "auto_stop_schedule_timezone" {
  description = "auto_stop_schedule_expression을 해석할 시간대."
  type        = string
  default     = "Asia/Seoul"
}

# --- ECR ----------------------------------------------------------------------

variable "ecr_image_tag_mutability" {
  description = "ECR 이미지 태그 변경 가능 여부. 배포 추적성을 위해 IMMUTABLE을 기본값으로 둔다."
  type        = string
  default     = "IMMUTABLE"
}

variable "ecr_max_image_count" {
  description = "ECR에 보존할 최근 이미지 개수. 저장 비용을 고정하기 위한 lifecycle policy 기준값이다(D-3 §6 비용 증가 요인)."
  type        = number
  default     = 5
}

# --- 이미지 버킷 (#63) ----------------------------------------------------------

variable "media_bucket_name" {
  description = "#63에서 생성한 dev 이미지 S3 버킷 이름. 인스턴스 Role에 이 버킷 객체 권한만 부여한다."
  type        = string
  default     = "qello-dev-post-images"
}

variable "media_bucket_kms_key_arn" {
  description = "위 버킷을 암호화하는 전용 KMS Key ARN. #63 storage 스택의 post_image_kms_key_arn output 값을 그대로 넣는다."
  type        = string
}

# --- 비밀값 (SSM SecureString, value_wo) ---------------------------------------
# 값 자체는 Terraform이 생성하지 않는다. apply 시 -var 또는 TF_VAR_* 환경
# 변수로 사람이 직접 제공하고, value_wo를 쓰므로 State에도 저장되지 않는다
# (D-3 §5 S-5, 결정 항목 H-9).

# D-14: write-only 속성 외에 저장 plan의 입력에도 비밀값을 남기지 않는다.
variable "db_password" {
  description = "보호된 입력 경로로만 제공하는 PostGIS 역할의 무작위 ASCII 비밀번호."
  type        = string
  sensitive   = true
  ephemeral   = true
  nullable    = false

  validation {
    condition     = can(regex("^[A-Za-z0-9_-]{32,64}$", var.db_password))
    error_message = "db_password는 영문자, 숫자, 밑줄과 하이픈으로 구성된 32–64자여야 한다."
  }
}

variable "db_password_version" {
  description = "D-14에서 승인된 db_password의 Terraform 쓰기 버전."
  type        = number
  default     = 2

  validation {
    condition     = var.db_password_version == 2
    error_message = "db_password_version은 D-14에서 2만 허용한다."
  }
}

# D-12 A: 서명 키를 저장 plan에 남기지 않고 보호된 실행에서만 전달한다.
variable "auth_token_secret" {
  description = "QELLO_AUTH_ACCESS_TOKEN_SECRET 값. 보호된 입력 경로로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "auth_token_secret_version" {
  description = "D-12 A에서 승인된 auth_token_secret의 value_wo_version."
  type        = number
  default     = 2

  validation {
    condition     = var.auth_token_secret_version == 2
    error_message = "auth_token_secret_version은 D-12 A에서 2만 허용한다."
  }
}

# D-5: sensitive만으로는 plan 입력 보존을 막지 못하므로 새 비밀은 ephemeral로 제한한다.
variable "push_token_current_key_id" {
  description = "현재 push token 암호화 key ID. 보호된 입력 경로로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "push_token_current_key_id_version" {
  description = "push_token_current_key_id 갱신 시 증가시키는 value_wo_version."
  type        = number
  default     = 1

  validation {
    condition     = var.push_token_current_key_id_version > 0 && floor(var.push_token_current_key_id_version) == var.push_token_current_key_id_version
    error_message = "push_token_current_key_id_version은 양의 정수여야 한다."
  }
}

variable "push_token_current_encryption_key_base64" {
  description = "현재 push token 암호화 key의 Base64 값. 보호된 입력 경로로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "push_token_current_encryption_key_base64_version" {
  description = "push_token_current_encryption_key_base64 갱신 시 증가시키는 value_wo_version."
  type        = number
  default     = 1

  validation {
    condition     = var.push_token_current_encryption_key_base64_version > 0 && floor(var.push_token_current_encryption_key_base64_version) == var.push_token_current_encryption_key_base64_version
    error_message = "push_token_current_encryption_key_base64_version은 양의 정수여야 한다."
  }
}

variable "push_token_fingerprint_key_base64" {
  description = "Push token fingerprint key의 Base64 값. 보호된 입력 경로로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "push_token_fingerprint_key_base64_version" {
  description = "push_token_fingerprint_key_base64 갱신 시 증가시키는 value_wo_version."
  type        = number
  default     = 1

  validation {
    condition     = var.push_token_fingerprint_key_base64_version > 0 && floor(var.push_token_fingerprint_key_base64_version) == var.push_token_fingerprint_key_base64_version
    error_message = "push_token_fingerprint_key_base64_version은 양의 정수여야 한다."
  }
}

variable "push_fcm_project_id" {
  description = "Dev FCM project ID. 보호된 입력 경로로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "push_fcm_project_id_version" {
  description = "push_fcm_project_id 갱신 시 증가시키는 value_wo_version."
  type        = number
  default     = 1

  validation {
    condition     = var.push_fcm_project_id_version > 0 && floor(var.push_fcm_project_id_version) == var.push_fcm_project_id_version
    error_message = "push_fcm_project_id_version은 양의 정수여야 한다."
  }
}

variable "push_fcm_credential_json" {
  description = "Dev FCM 서비스 계정 credential JSON. 보호된 입력 경로로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "push_fcm_credential_json_version" {
  description = "D-12 A에서 승인된 push_fcm_credential_json의 value_wo_version."
  type        = number
  default     = 2

  validation {
    condition     = var.push_fcm_credential_json_version == 2
    error_message = "push_fcm_credential_json_version은 D-12 A에서 2만 허용한다."
  }
}

# Credential 크기만으로 tier를 추론하면 ephemeral 값이 영속 속성으로 전파된다.
# D-5 H-4에 따라 4 KiB 초과 시 credential만 검토된 구성에서 Advanced로 선택한다.
variable "push_fcm_credential_json_tier" {
  description = "FCM credential 파라미터 tier. Standard가 기본이며 4 KiB 초과 시 승인된 Advanced 구성을 사용한다."
  type        = string
  default     = "Standard"

  validation {
    condition     = contains(["Standard", "Advanced"], var.push_fcm_credential_json_tier)
    error_message = "push_fcm_credential_json_tier는 Standard 또는 Advanced여야 한다."
  }
}

variable "coordinate_current_key_id" {
  description = "현재 좌표 암호화 key ID. 보호된 Environment 입력으로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "coordinate_current_key_id_version" {
  description = "좌표 current key ID의 value_wo_version. 첫 회전 설계 승인 전에는 초기 버전만 허용한다."
  type        = number
  default     = 1

  validation {
    condition     = var.coordinate_current_key_id_version == 1
    error_message = "좌표 key ID version은 첫 회전 설계 승인 전까지 1이어야 한다."
  }
}

variable "coordinate_current_key_base64" {
  description = "Push key와 독립적인 좌표 AES-256 key의 standard Base64 값. 보호된 Environment 입력으로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "coordinate_current_key_base64_version" {
  description = "좌표 current key의 value_wo_version. 첫 회전 설계 승인 전에는 초기 버전만 허용한다."
  type        = number
  default     = 1

  validation {
    condition     = var.coordinate_current_key_base64_version == 1
    error_message = "좌표 key version은 첫 회전 설계 승인 전까지 1이어야 한다."
  }
}

variable "operator_otp_current_key_id" {
  description = "현재 운영자 TOTP secret 암호화 key ID. 보호된 Environment 입력으로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "operator_otp_current_key_id_version" {
  description = "운영자 OTP current key ID의 value_wo_version. D-11 개정 1의 등록 전 교체 버전만 허용한다."
  type        = number
  default     = 2

  validation {
    condition     = var.operator_otp_current_key_id_version == 2
    error_message = "operator_otp_current_key_id_version은 다음 교체를 승인하는 설계 변경 전까지 2여야 한다."
  }
}

variable "operator_otp_current_key_base64" {
  description = "운영자 TOTP secret AES-256 key의 standard Base64 값. push·좌표 key와 독립된 값이며 보호된 Environment 입력으로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true
}

variable "operator_otp_current_key_base64_version" {
  description = "운영자 OTP current key의 value_wo_version. D-11 개정 1의 등록 전 교체 버전만 허용한다."
  type        = number
  default     = 2

  validation {
    condition     = var.operator_otp_current_key_base64_version == 2
    error_message = "operator_otp_current_key_base64_version은 다음 교체를 승인하는 설계 변경 전까지 2여야 한다."
  }
}

# D-7: 값 자체는 비밀이 아니지만 repository variable은 로그에서 마스킹되지 않는다(#255).
# 호스트명은 runtime이 Caddy 환경변수로 쓰므로 소문자 LDH 형식만 받는다. 오류 메시지에 값을 싣지 않는다.
variable "tls_domain" {
  description = "test-server의 HTTPS 호스트명(소문자 LDH, 점 1개 이상, 253자 이하, label 63자 이하). 와일드카드와 IP 주소는 허용하지 않는다. 보호된 Environment 입력으로만 제공한다."
  type        = string
  sensitive   = true
  ephemeral   = true

  validation {
    condition = (
      length(var.tls_domain) <= 253
      && can(regex("^([a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?$", var.tls_domain))
      && !can(regex("\\.[0-9]+$", var.tls_domain))
    )
    error_message = "tls_domain은 소문자 LDH label 2개 이상의 호스트명이어야 하며 전체 253자, label 63자 이하이고 마지막 label이 숫자뿐이면 안 된다."
  }
}

variable "tls_domain_version" {
  description = "tls_domain 갱신 시 증가시키는 value_wo_version."
  type        = number
  default     = 1

  validation {
    condition     = var.tls_domain_version >= 1 && floor(var.tls_domain_version) == var.tls_domain_version
    error_message = "tls_domain_version은 1 이상의 정수여야 한다."
  }
}

variable "tags" {
  description = "이 스택이 생성하는 리소스에 공통으로 적용할 태그. infra-apply 역할의 IAM 권한 조건(aws:ResourceTag/Project)이 이 태그를 전제로 한다."
  type        = map(string)
  default = {
    Project     = "qello"
    ManagedBy   = "terraform"
    Environment = "dev"
  }
}
