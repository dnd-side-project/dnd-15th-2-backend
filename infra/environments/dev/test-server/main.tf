locals {
  media_bucket_arn = "arn:aws:s3:::${var.media_bucket_name}"

  ssm_parameter_path_prefix                        = "/${var.project_prefix}/${var.name}"
  db_password_parameter_name                       = "${local.ssm_parameter_path_prefix}/db-password"
  auth_token_secret_parameter_name                 = "${local.ssm_parameter_path_prefix}/auth-token-secret"
  push_token_current_key_id_parameter_name         = "${local.ssm_parameter_path_prefix}/push-token-current-key-id"
  push_token_current_encryption_key_parameter_name = "${local.ssm_parameter_path_prefix}/push-token-current-encryption-key"
  push_token_fingerprint_key_parameter_name        = "${local.ssm_parameter_path_prefix}/push-token-fingerprint-key"
  push_fcm_project_id_parameter_name               = "${local.ssm_parameter_path_prefix}/push-fcm-project-id"
  push_fcm_credential_json_parameter_name          = "${local.ssm_parameter_path_prefix}/push-fcm-credential-json"
  coordinate_current_key_id_parameter_name         = "${local.ssm_parameter_path_prefix}/coordinate-current-key-id"
  coordinate_current_key_parameter_name            = "${local.ssm_parameter_path_prefix}/coordinate-current-key"
  operator_otp_current_key_id_parameter_name       = "${local.ssm_parameter_path_prefix}/operator-otp-current-key-id"
  operator_otp_current_key_parameter_name          = "${local.ssm_parameter_path_prefix}/operator-otp-current-key"
  operator_seed_login_id_parameter_name            = "${local.ssm_parameter_path_prefix}/operator-seed-login-id"
  operator_seed_password_parameter_name            = "${local.ssm_parameter_path_prefix}/operator-seed-password"
  operator_seed_totp_secret_parameter_name         = "${local.ssm_parameter_path_prefix}/operator-seed-totp-secret"
  tls_domain_parameter_name                        = "${local.ssm_parameter_path_prefix}/tls-domain"
}

# --- 네트워크 -----------------------------------------------------------------

module "network" {
  source = "../../../modules/network"

  project_prefix     = var.project_prefix
  name               = var.name
  vpc_cidr           = var.vpc_cidr
  public_subnet_cidr = var.public_subnet_cidr
  availability_zone  = var.availability_zone
  tags               = var.tags
}

# --- ECR ------------------------------------------------------------------

resource "aws_ecr_repository" "app" {
  name                 = "${var.project_prefix}-${var.name}"
  image_tag_mutability = var.ecr_image_tag_mutability

  image_scanning_configuration {
    scan_on_push = true
  }

  # 전용 CMK는 쓰지 않는다. 월 1 USD 고정 비용이 발생해 예산 여유
  # 4.5%(D-3 §6)를 넘어선다. 이미지는 이미 서명·스캔되고 리포지토리
  # 정책으로 접근이 인스턴스 Role 하나로 한정되어 있어 기본 AES256
  # 암호화로 충분하다고 판단했다.
  # 담당 팀: 백엔드팀(tkv00). 재검토: 2027-03-31 또는 프로덕션 전환 시점 중 먼저 오는
  # 시점. 추적: #229 D-3 §6, #233.
  # checkov:skip=CKV_AWS_136:dev 테스트 서버 예산 제약으로 전용 CMK 대신 기본 AES256 암호화를 쓴다. D-3 §6 참고.
  encryption_configuration {
    encryption_type = "AES256"
  }

  tags = var.tags
}

resource "aws_ecr_lifecycle_policy" "app" {
  repository = aws_ecr_repository.app.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "최근 이미지 ${var.ecr_max_image_count}개만 보존해 저장 비용을 고정한다(D-3 §6)."
        selection = {
          tagStatus   = "any"
          countType   = "imageCountMoreThan"
          countNumber = var.ecr_max_image_count
        }
        action = {
          type = "expire"
        }
      }
    ]
  })
}

# --- 비밀값 (SSM SecureString, value_wo) ---------------------------------------
# 명시적으로 key_id를 지정해 이 파라미터가 계정 기본 AWS 관리형 SSM 키
# (alias/aws/ssm)를 쓴다는 것을 코드로 드러낸다. 전용 CMK는 월 1 USD
# 고정 비용이 발생해 예산 여유 4.5%를 넘기므로 쓰지 않는다(D-3 §6).
resource "aws_ssm_parameter" "db_password" {
  name             = local.db_password_parameter_name
  type             = "SecureString"
  key_id           = "alias/aws/ssm"
  value_wo         = var.db_password
  value_wo_version = var.db_password_version

  tags = var.tags

  # 알려진 Terraform AWS Provider 제약(hashicorp/terraform-provider-aws#42849):
  # value_wo를 쓰는 SecureString도 apply 시 provider가 내부적으로
  # GetParameter(WithDecryption=true)를 호출해 kms:Decrypt 없이는 apply가
  # 실패한다. State에는 값이 저장되지 않으므로 원래 목표(State 평문 노출
  # 방지)는 유지된다(D-3 §5 S-5).
}

resource "aws_ssm_parameter" "auth_token_secret" {
  name             = local.auth_token_secret_parameter_name
  type             = "SecureString"
  key_id           = "alias/aws/ssm"
  value_wo         = var.auth_token_secret
  value_wo_version = var.auth_token_secret_version

  tags = var.tags
}

# D-5: 새 비밀 입력은 write-only로만 전달하고 기존 AWS 관리형 SSM key를 공유한다.
resource "aws_ssm_parameter" "push_token_current_key_id" {
  name             = local.push_token_current_key_id_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.push_token_current_key_id
  value_wo_version = var.push_token_current_key_id_version

  tags = var.tags
}

resource "aws_ssm_parameter" "push_token_current_encryption_key" {
  name             = local.push_token_current_encryption_key_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.push_token_current_encryption_key_base64
  value_wo_version = var.push_token_current_encryption_key_base64_version

  tags = var.tags
}

resource "aws_ssm_parameter" "push_token_fingerprint_key" {
  name             = local.push_token_fingerprint_key_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.push_token_fingerprint_key_base64
  value_wo_version = var.push_token_fingerprint_key_base64_version

  tags = var.tags
}

resource "aws_ssm_parameter" "push_fcm_project_id" {
  name             = local.push_fcm_project_id_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.push_fcm_project_id
  value_wo_version = var.push_fcm_project_id_version

  tags = var.tags
}

resource "aws_ssm_parameter" "push_fcm_credential_json" {
  name             = local.push_fcm_credential_json_parameter_name
  type             = "SecureString"
  tier             = var.push_fcm_credential_json_tier
  key_id           = "alias/aws/ssm"
  value_wo         = var.push_fcm_credential_json
  value_wo_version = var.push_fcm_credential_json_version

  tags = var.tags
}

resource "aws_ssm_parameter" "coordinate_current_key_id" {
  name             = local.coordinate_current_key_id_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.coordinate_current_key_id
  value_wo_version = var.coordinate_current_key_id_version

  tags = var.tags

  # 복호화에 필요한 ID의 우발적 삭제·교체를 막는다. 폐기는 키 보존 검토와 별도 승인이 필요하다(D-6 H-1).
  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_ssm_parameter" "coordinate_current_key" {
  name             = local.coordinate_current_key_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.coordinate_current_key_base64
  value_wo_version = var.coordinate_current_key_base64_version

  tags = var.tags

  # DB 백업만으로 복구할 수 없는 키의 우발적 삭제·교체를 막는다. 폐기는 별도 승인한다(D-6 H-1).
  lifecycle {
    prevent_destroy = true
  }
}

# D-9(#400): 운영자 OTP key는 prevent_destroy로 보호하고, 시드 비밀 3개는 최초 등록에만 쓰여 삭제 보호를 두지 않는다.
resource "aws_ssm_parameter" "operator_otp_current_key_id" {
  name             = local.operator_otp_current_key_id_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.operator_otp_current_key_id
  value_wo_version = var.operator_otp_current_key_id_version

  tags = var.tags

  # 저장된 TOTP 암호문 복호화에 필요한 ID의 우발적 삭제·교체를 막는다. 폐기는 별도 승인이 필요하다(D-9 H-1).
  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_ssm_parameter" "operator_otp_current_key" {
  name             = local.operator_otp_current_key_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.operator_otp_current_key_base64
  value_wo_version = var.operator_otp_current_key_base64_version

  tags = var.tags

  # 분실하면 저장된 TOTP secret을 읽지 못해 운영자 전원이 로그인할 수 없다. 폐기는 별도 승인이 필요하다(D-9 H-1).
  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_ssm_parameter" "operator_seed_login_id" {
  name             = local.operator_seed_login_id_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.operator_seed_login_id
  value_wo_version = var.operator_seed_login_id_version

  tags = var.tags
}

resource "aws_ssm_parameter" "operator_seed_password" {
  name             = local.operator_seed_password_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.operator_seed_password
  value_wo_version = var.operator_seed_password_version

  tags = var.tags
}

resource "aws_ssm_parameter" "operator_seed_totp_secret" {
  name             = local.operator_seed_totp_secret_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.operator_seed_totp_secret
  value_wo_version = var.operator_seed_totp_secret_version

  tags = var.tags
}

# D-7: TLS 종단 Caddy가 쓰는 호스트명이다. 비밀값은 아니지만 repository variable은 로그에서
# 마스킹되지 않아(#255) Environment secret으로 받는다. 기존 파라미터와 같은 SecureString과
# 같은 AWS 관리형 SSM 키를 써서 인스턴스 Role의 조회·복호화 조건을 그대로 공유한다.
resource "aws_ssm_parameter" "tls_domain" {
  name             = local.tls_domain_parameter_name
  type             = "SecureString"
  tier             = "Standard"
  key_id           = "alias/aws/ssm"
  value_wo         = var.tls_domain
  value_wo_version = var.tls_domain_version

  tags = var.tags
}

# --- 컴퓨트 --------------------------------------------------------------------

module "app_server" {
  source = "../../../modules/app-server"

  project_prefix = var.project_prefix
  name           = var.name

  vpc_id    = module.network.vpc_id
  subnet_id = module.network.public_subnet_id

  instance_type        = var.instance_type
  app_port             = var.app_port
  allowed_ingress_cidr = var.allowed_ingress_cidr
  root_volume_size     = var.root_volume_size
  data_volume_size     = var.data_volume_size

  ecr_repository_arn  = aws_ecr_repository.app.arn
  ecr_registry        = "${data.aws_caller_identity.current.account_id}.dkr.ecr.${var.aws_region}.amazonaws.com"
  ecr_repository_name = aws_ecr_repository.app.name
  app_image_tag       = var.app_image_tag
  compose_version     = var.compose_version

  ssm_parameter_arns = [
    aws_ssm_parameter.db_password.arn,
    aws_ssm_parameter.auth_token_secret.arn,
    aws_ssm_parameter.push_token_current_key_id.arn,
    aws_ssm_parameter.push_token_current_encryption_key.arn,
    aws_ssm_parameter.push_token_fingerprint_key.arn,
    aws_ssm_parameter.push_fcm_project_id.arn,
    aws_ssm_parameter.push_fcm_credential_json.arn,
    aws_ssm_parameter.coordinate_current_key_id.arn,
    aws_ssm_parameter.coordinate_current_key.arn,
    aws_ssm_parameter.operator_otp_current_key_id.arn,
    aws_ssm_parameter.operator_otp_current_key.arn,
    aws_ssm_parameter.operator_seed_login_id.arn,
    aws_ssm_parameter.operator_seed_password.arn,
    aws_ssm_parameter.operator_seed_totp_secret.arn,
    aws_ssm_parameter.tls_domain.arn,
  ]
  ssm_kms_key_arn                                  = data.aws_kms_alias.ssm_default.target_key_arn
  db_password_parameter_name                       = local.db_password_parameter_name
  auth_token_secret_parameter_name                 = local.auth_token_secret_parameter_name
  push_token_current_key_id_parameter_name         = local.push_token_current_key_id_parameter_name
  push_token_current_encryption_key_parameter_name = local.push_token_current_encryption_key_parameter_name
  push_token_fingerprint_key_parameter_name        = local.push_token_fingerprint_key_parameter_name
  push_fcm_project_id_parameter_name               = local.push_fcm_project_id_parameter_name
  push_fcm_credential_json_parameter_name          = local.push_fcm_credential_json_parameter_name
  coordinate_current_key_id_parameter_name         = local.coordinate_current_key_id_parameter_name
  coordinate_current_key_parameter_name            = local.coordinate_current_key_parameter_name
  operator_otp_current_key_id_parameter_name       = local.operator_otp_current_key_id_parameter_name
  operator_otp_current_key_parameter_name          = local.operator_otp_current_key_parameter_name
  operator_seed_login_id_parameter_name            = local.operator_seed_login_id_parameter_name
  operator_seed_password_parameter_name            = local.operator_seed_password_parameter_name
  operator_seed_totp_secret_parameter_name         = local.operator_seed_totp_secret_parameter_name
  tls_domain_parameter_name                        = local.tls_domain_parameter_name

  image_bucket_arn         = local.media_bucket_arn
  image_bucket_kms_key_arn = var.media_bucket_kms_key_arn
  media_bucket_name        = var.media_bucket_name

  spring_profiles_active = var.spring_profiles_active

  enable_auto_stop              = var.enable_auto_stop
  auto_stop_schedule_expression = var.auto_stop_schedule_expression
  auto_stop_schedule_timezone   = var.auto_stop_schedule_timezone

  tags = var.tags
}

data "aws_kms_alias" "ssm_default" {
  name = "alias/aws/ssm"
}
