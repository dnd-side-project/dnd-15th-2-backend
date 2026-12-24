# D-12 A: 실제 SSM과 backend에는 접근하지 않는다. 저장 plan 비노출 증거는 별도 검증한다.
mock_provider "aws" {
  mock_data "aws_region" {
    defaults = { region = "ap-northeast-2" }
  }

  mock_data "aws_caller_identity" {
    defaults = {
      account_id = "000000000000"
      arn        = "arn:aws:sts::000000000000:assumed-role/example/test"
    }
  }

  mock_data "aws_iam_policy_document" {
    defaults = { json = "{}" }
  }

  mock_resource "aws_instance" {
    override_during = plan
    defaults        = { id = "i-00000000000000001" }
  }

  mock_resource "aws_ssm_document" {
    override_during = plan
    defaults        = { latest_version = "2" }
  }
}

variables {
  media_bucket_kms_key_arn                 = "arn:aws:kms:ap-northeast-2:000000000000:key/00000000-0000-0000-0000-000000000000"
  db_password                              = "example"
  auth_token_secret                        = "FIXTURE_D12_AUTH_INPUT"
  push_token_current_key_id                = "example"
  push_token_current_encryption_key_base64 = "example"
  push_token_fingerprint_key_base64        = "example"
  push_fcm_project_id                      = "example"
  push_fcm_credential_json                 = "{\"fixture\":\"FIXTURE_D12_FCM_INPUT\"}"
  coordinate_current_key_id                = "example"
  coordinate_current_key_base64            = "example"
  operator_otp_current_key_id              = "FIXTURE_D13_OTP_KEY_ID_INPUT"
  operator_otp_current_key_base64          = "FIXTURE_D13_OTP_KEY_INPUT"
  tls_domain                               = "example.invalid"
}

# TF-001: 두 marker는 Terraform 쓰기 버전이며 SSM 이력 번호가 아니다.
run "default_rotation_versions" {
  command = plan

  assert {
    condition = (
      var.auth_token_secret_version == 2 &&
      var.push_fcm_credential_json_version == 2 &&
      aws_ssm_parameter.auth_token_secret.value_wo_version == 2 &&
      aws_ssm_parameter.push_fcm_credential_json.value_wo_version == 2
    )
    error_message = "기본값으로 두 대상에 쓰기 버전 2가 전달돼야 한다."
  }

  # TEST-PLAN-GH-436-SEED-OFF-TF-001: 시드 입력 제거가 OTP 암호화 key 두 자원을 바꾸지 않아야 한다.
  assert {
    condition = (
      aws_ssm_parameter.operator_otp_current_key_id.type == "SecureString" &&
      aws_ssm_parameter.operator_otp_current_key.type == "SecureString" &&
      aws_ssm_parameter.operator_otp_current_key_id.value_wo_version == 2 &&
      aws_ssm_parameter.operator_otp_current_key.value_wo_version == 2
    )
    error_message = "OTP current key ID와 key는 SecureString과 쓰기 버전 2를 유지해야 한다."
  }
}

run "explicit_rotation_versions" {
  command = plan

  variables {
    auth_token_secret_version        = 2
    push_fcm_credential_json_version = 2
  }

  assert {
    condition = (
      aws_ssm_parameter.auth_token_secret.value_wo_version == var.auth_token_secret_version &&
      aws_ssm_parameter.push_fcm_credential_json.value_wo_version == var.push_fcm_credential_json_version
    )
    error_message = "명시한 쓰기 버전 2를 두 대상이 받아야 한다."
  }
}

run "reject_previous_auth_version" {
  command = plan
  variables { auth_token_secret_version = 1 }
  expect_failures = [var.auth_token_secret_version]
}

run "reject_later_auth_version" {
  command = plan
  variables { auth_token_secret_version = 3 }
  expect_failures = [var.auth_token_secret_version]
}

run "reject_fractional_auth_version" {
  command = plan
  variables { auth_token_secret_version = 2.5 }
  expect_failures = [var.auth_token_secret_version]
}

run "reject_previous_fcm_version" {
  command = plan
  variables { push_fcm_credential_json_version = 1 }
  expect_failures = [var.push_fcm_credential_json_version]
}

run "reject_later_fcm_version" {
  command = plan
  variables { push_fcm_credential_json_version = 3 }
  expect_failures = [var.push_fcm_credential_json_version]
}

run "reject_fractional_fcm_version" {
  command = plan
  variables { push_fcm_credential_json_version = 2.5 }
  expect_failures = [var.push_fcm_credential_json_version]
}

# TF-002: 모의 plan은 입력 속성과 계획된 write-only 속성의 비표시만 확인한다.
run "rotation_inputs_do_not_surface_in_planned_attributes" {
  command = plan

  assert {
    condition = (
      issensitive(var.auth_token_secret) && issensitive(var.push_fcm_credential_json) &&
      ephemeralasnull(var.auth_token_secret) == null && ephemeralasnull(var.push_fcm_credential_json) == null
    )
    error_message = "두 비밀 입력은 sensitive이면서 ephemeral이어야 한다."
  }

  assert {
    condition = (
      aws_ssm_parameter.auth_token_secret.value_wo == null &&
      aws_ssm_parameter.push_fcm_credential_json.value_wo == null
    )
    error_message = "모의 계획에서 두 write-only 속성의 값이 노출되면 안 된다."
  }
}
