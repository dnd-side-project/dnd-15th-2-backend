# D-8 SEC-X-01 보완 통제: association 대상이 이 모듈의 인스턴스 ID 하나로 고정되는지 plan 단계에서 확인한다.
# AWS 접근 없이 mock provider로 실행한다. 아래 값은 형식만 맞춘 placeholder이며 실제 리소스가 아니다.

# aws_iam_policy_document의 mock 기본값은 무작위 문자열이라 aws_iam_role이 JSON 검증에서 거부한다.
mock_provider "aws" {
  mock_data "aws_iam_policy_document" {
    defaults = {
      json = "{}"
    }
  }
}

variables {
  project_prefix                                   = "example"
  name                                             = "server"
  vpc_id                                           = "vpc-00000000"
  subnet_id                                        = "subnet-00000000"
  ecr_repository_arn                               = "arn:aws:ecr:ap-northeast-2:123456789012:repository/example-server"
  ssm_parameter_arns                               = ["arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/value"]
  ssm_kms_key_arn                                  = "arn:aws:kms:ap-northeast-2:123456789012:key/00000000-0000-0000-0000-000000000000"
  image_bucket_arn                                 = "arn:aws:s3:::example-media"
  image_bucket_kms_key_arn                         = "arn:aws:kms:ap-northeast-2:123456789012:key/00000000-0000-0000-0000-000000000001"
  ecr_registry                                     = "123456789012.dkr.ecr.ap-northeast-2.amazonaws.com"
  ecr_repository_name                              = "example-server"
  db_password_parameter_name                       = "/example/server/db-password"
  auth_token_secret_parameter_name                 = "/example/server/auth-token-secret"
  push_token_current_key_id_parameter_name         = "/example/server/push-key-id"
  push_token_current_encryption_key_parameter_name = "/example/server/push-key"
  push_token_fingerprint_key_parameter_name        = "/example/server/push-fingerprint"
  push_fcm_project_id_parameter_name               = "/example/server/fcm-project"
  push_fcm_credential_json_parameter_name          = "/example/server/fcm-credential"
  coordinate_current_key_id_parameter_name         = "/example/server/coordinate-key-id"
  coordinate_current_key_parameter_name            = "/example/server/coordinate-key"
  operator_otp_current_key_id_parameter_name       = "/example/server/operator-otp-key-id"
  operator_otp_current_key_parameter_name          = "/example/server/operator-otp-key"
  operator_seed_login_id_parameter_name            = "/example/server/operator-seed-login-id"
  operator_seed_password_parameter_name            = "/example/server/operator-seed-password"
  operator_seed_totp_secret_parameter_name         = "/example/server/operator-seed-totp-secret"
  tls_domain_parameter_name                        = "/example/server/tls-domain"
  media_bucket_name                                = "example-media"
}

run "association_targets_are_pinned_to_the_instance" {
  command = plan

  assert {
    condition     = length(aws_ssm_association.antivirus) == 1
    error_message = "enable_antivirus 기본값에서 association이 1개 만들어져야 한다."
  }

  assert {
    condition     = length(aws_ssm_association.antivirus[0].targets) == 1
    error_message = "association targets는 정확히 하나여야 한다."
  }

  assert {
    condition     = aws_ssm_association.antivirus[0].targets[0].key == "InstanceIds"
    error_message = "association targets key는 InstanceIds여야 한다. 태그 대상은 계정 안 다른 노드로 범위가 넓어진다."
  }

  assert {
    condition     = length(aws_ssm_association.antivirus[0].targets[0].values) == 1
    error_message = "association targets는 인스턴스 ID 하나만 담아야 한다."
  }
}

run "document_is_a_command_document" {
  command = plan

  assert {
    condition     = aws_ssm_document.antivirus[0].document_type == "Command"
    error_message = "백신 문서는 Command 유형이어야 한다. bootstrap 정책이 ssm:DocumentType=Command만 허용한다."
  }

  assert {
    condition     = aws_ssm_document.antivirus[0].name == "example-server-antivirus"
    error_message = "문서 이름은 project_prefix 접두사를 따라야 한다. bootstrap 정책이 이 접두사로 범위를 제한한다."
  }
}

run "antivirus_resources_are_absent_when_disabled" {
  command = plan

  variables {
    enable_antivirus = false
  }

  assert {
    condition     = length(aws_ssm_document.antivirus) == 0
    error_message = "enable_antivirus=false면 문서가 없어야 한다."
  }

  assert {
    condition     = length(aws_ssm_association.antivirus) == 0
    error_message = "enable_antivirus=false면 association이 없어야 한다."
  }
}
