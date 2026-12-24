# D-7 TEST-PLAN-GH-424-CLOSE-PLAINTEXT-8080-TF-001: 8080 규칙을 지운 뒤에도 443 인바운드가 그대로인지 확인한다.
# AWS 접근 없이 mock provider로 실행한다. 아래 값은 형식만 맞춘 placeholder이며 실제 리소스가 아니다.

# aws_iam_policy_document의 mock 기본값은 무작위 문자열이라 aws_iam_role이 JSON 검증에서 거부한다.
mock_provider "aws" {
  mock_data "aws_iam_policy_document" {
    defaults = {
      json = "{}"
    }
  }

  mock_data "aws_region" {
    defaults = {
      region = "ap-northeast-2"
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
  tls_domain_parameter_name                        = "/example/server/tls-domain"
  media_bucket_name                                = "example-media"
}

run "https_ingress_stays_public_on_443" {
  command = plan

  assert {
    condition = (
      aws_vpc_security_group_ingress_rule.https.ip_protocol == "tcp"
      && aws_vpc_security_group_ingress_rule.https.from_port == 443
      && aws_vpc_security_group_ingress_rule.https.to_port == 443
    )
    error_message = "HTTPS 인바운드 규칙은 443/tcp 하나여야 한다."
  }

  assert {
    condition     = aws_vpc_security_group_ingress_rule.https.cidr_ipv4 == "0.0.0.0/0"
    error_message = "443을 좁히면 TLS-ALPN-01 발급과 갱신이 실패한다(D-7 §2)."
  }
}

# TEST-PLAN-GH-436-SEED-OFF-TF-002(M): mock의 json 결과가 아니라 정책 문서에 설정한 입력을 검사한다.
# 고정 목록을 걸러내도록 서로 다른 12개 입력 두 벌로 평가한다.
run "ssm_read_and_decrypt_follow_the_twelve_inputs" {
  command = plan

  variables {
    ssm_parameter_arns = [
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/db-password",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/auth-token-secret",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/push-token-current-key-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/push-token-current-encryption-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/push-token-fingerprint-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/push-fcm-project-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/push-fcm-credential-json",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/coordinate-current-key-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/coordinate-current-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/operator-otp-current-key-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/operator-otp-current-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/example/server/tls-domain",
    ]
  }

  assert {
    condition     = length(toset(var.ssm_parameter_arns)) == 12
    error_message = "합성 입력은 서로 다른 ARN 12개여야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "ReadOwnSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "ReadOwnSsmParameters"] :
      s.effect == "Allow" &&
      toset(s.actions) == toset(["ssm:GetParameter", "ssm:GetParameters"]) &&
      toset(s.resources) == toset(var.ssm_parameter_arns)
    ])
    error_message = "ReadOwnSsmParameters는 한 건이며 Allow 조회 action과 resources의 12개 ARN이 정확해야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyReadOtherSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyReadOtherSsmParameters"] :
      s.effect == "Deny" &&
      toset(s.actions) == toset(["ssm:GetParameter", "ssm:GetParameters"]) &&
      toset(s.not_resources) == toset(var.ssm_parameter_arns)
    ])
    error_message = "DenyReadOtherSsmParameters는 한 건이며 Deny 조회 action과 not_resources의 12개 ARN이 정확해야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DecryptOwnSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DecryptOwnSsmParameters"] :
      s.effect == "Allow" &&
      toset(s.actions) == toset(["kms:Decrypt"]) &&
      toset(s.resources) == toset([var.ssm_kms_key_arn]) &&
      length(s.condition) == 2 &&
      length([
        for c in s.condition : c
        if c.test == "ForAnyValue:StringLike" && c.variable == "kms:EncryptionContext:PARAMETER_ARN" &&
        toset(c.values) == toset(var.ssm_parameter_arns)
      ]) == 1 &&
      length([
        for c in s.condition : c
        if c.test == "StringEquals" && c.variable == "kms:ViaService" &&
        toset(c.values) == toset(["ssm.ap-northeast-2.amazonaws.com"])
      ]) == 1
    ])
    error_message = "DecryptOwnSsmParameters는 한 건이며 지정 SSM key의 Allow 복호화를 12개 PARAMETER_ARN 조건으로 제한해야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyDecryptOtherSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyDecryptOtherSsmParameters"] :
      s.effect == "Deny" &&
      toset(s.actions) == toset(["kms:Decrypt"]) &&
      toset(s.resources) == toset([var.ssm_kms_key_arn]) &&
      length(s.condition) == 1 &&
      length([
        for c in s.condition : c
        if c.test == "StringNotEquals" && c.variable == "kms:EncryptionContext:PARAMETER_ARN" &&
        toset(c.values) == toset(var.ssm_parameter_arns)
      ]) == 1
    ])
    error_message = "DenyDecryptOtherSsmParameters는 한 건이며 지정 SSM key의 Deny 복호화를 12개 PARAMETER_ARN 조건으로 제한해야 한다."
  }
}

run "ssm_read_and_decrypt_follow_a_different_twelve_inputs" {
  command = plan

  variables {
    ssm_parameter_arns = [
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/db-password",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/auth-token-secret",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/push-token-current-key-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/push-token-current-encryption-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/push-token-fingerprint-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/push-fcm-project-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/push-fcm-credential-json",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/coordinate-current-key-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/coordinate-current-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/operator-otp-current-key-id",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/operator-otp-current-key",
      "arn:aws:ssm:ap-northeast-2:123456789012:parameter/other/runtime/tls-domain",
    ]
  }

  assert {
    condition     = length(toset(var.ssm_parameter_arns)) == 12
    error_message = "합성 입력은 서로 다른 ARN 12개여야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "ReadOwnSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "ReadOwnSsmParameters"] :
      s.effect == "Allow" &&
      toset(s.actions) == toset(["ssm:GetParameter", "ssm:GetParameters"]) &&
      toset(s.resources) == toset(var.ssm_parameter_arns)
    ])
    error_message = "ReadOwnSsmParameters는 한 건이며 Allow 조회 action과 resources의 12개 ARN이 정확해야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyReadOtherSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyReadOtherSsmParameters"] :
      s.effect == "Deny" &&
      toset(s.actions) == toset(["ssm:GetParameter", "ssm:GetParameters"]) &&
      toset(s.not_resources) == toset(var.ssm_parameter_arns)
    ])
    error_message = "DenyReadOtherSsmParameters는 한 건이며 Deny 조회 action과 not_resources의 12개 ARN이 정확해야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DecryptOwnSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DecryptOwnSsmParameters"] :
      s.effect == "Allow" &&
      toset(s.actions) == toset(["kms:Decrypt"]) &&
      toset(s.resources) == toset([var.ssm_kms_key_arn]) &&
      length(s.condition) == 2 &&
      length([
        for c in s.condition : c
        if c.test == "ForAnyValue:StringLike" && c.variable == "kms:EncryptionContext:PARAMETER_ARN" &&
        toset(c.values) == toset(var.ssm_parameter_arns)
      ]) == 1 &&
      length([
        for c in s.condition : c
        if c.test == "StringEquals" && c.variable == "kms:ViaService" &&
        toset(c.values) == toset(["ssm.ap-northeast-2.amazonaws.com"])
      ]) == 1
    ])
    error_message = "DecryptOwnSsmParameters는 한 건이며 지정 SSM key의 Allow 복호화를 12개 PARAMETER_ARN 조건으로 제한해야 한다."
  }

  assert {
    condition = length([for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyDecryptOtherSsmParameters"]) == 1 && alltrue([
      for s in [for s in data.aws_iam_policy_document.instance_permissions.statement : s if s.sid == "DenyDecryptOtherSsmParameters"] :
      s.effect == "Deny" &&
      toset(s.actions) == toset(["kms:Decrypt"]) &&
      toset(s.resources) == toset([var.ssm_kms_key_arn]) &&
      length(s.condition) == 1 &&
      length([
        for c in s.condition : c
        if c.test == "StringNotEquals" && c.variable == "kms:EncryptionContext:PARAMETER_ARN" &&
        toset(c.values) == toset(var.ssm_parameter_arns)
      ]) == 1
    ])
    error_message = "DenyDecryptOtherSsmParameters는 한 건이며 지정 SSM key의 Deny 복호화를 12개 PARAMETER_ARN 조건으로 제한해야 한다."
  }
}
