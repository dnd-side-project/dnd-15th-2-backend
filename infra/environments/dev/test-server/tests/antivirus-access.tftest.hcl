# #413. 모든 식별자와 입력값은 모의 데이터다. 정책은 리소스가 실제 생성한 JSON을 검사한다.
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

  # 기존 모듈의 신뢰 정책만 JSON 형식을 맞춘다. 검사 대상은 jsonencode를 사용한다.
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
  db_password                              = "fixture-${join("", [for i in range(32) : "a"])}"
  auth_token_secret                        = "example"
  push_token_current_key_id                = "example"
  push_token_current_encryption_key_base64 = "example"
  push_token_fingerprint_key_base64        = "example"
  push_fcm_project_id                      = "example"
  push_fcm_credential_json                 = "{}"
  coordinate_current_key_id                = "example"
  coordinate_current_key_base64            = "example"
  operator_otp_current_key_id              = "example"
  operator_otp_current_key_base64          = "example"
  tls_domain                               = "example.invalid"
}

run "limit_update_to_apply_role_and_one_instance" {
  command = plan

  assert {
    condition = (
      aws_iam_role_policy.antivirus_update_target.role == "qello-dev-infra-apply" &&
      aws_iam_role_policy.antivirus_update_target.name == "qello-dev-test-server-antivirus-update-target"
    )
    error_message = "Apply 역할과 test-server 전용 정책 이름을 유지해야 한다."
  }

  assert {
    condition = jsondecode(aws_iam_role_policy.antivirus_update_target.policy) == {
      Version = "2012-10-17"
      Statement = [{
        Effect   = "Allow"
        Action   = "ssm:UpdateAssociation"
        Resource = "arn:aws:ec2:ap-northeast-2:000000000000:instance/i-00000000000000001"
      }]
    }
    error_message = "현재 계정의 서울 리전 EC2 한 대에 대한 연결 갱신만 허용해야 한다."
  }
}

run "derive_target_from_current_account_and_instance" {
  command = plan

  override_data {
    target = data.aws_caller_identity.current
    values = { account_id = "000000000001", arn = "arn:aws:sts::000000000001:assumed-role/example/test" }
  }

  override_resource {
    target          = module.app_server.aws_instance.this
    override_during = plan
    values          = { id = "i-00000000000000002" }
  }

  assert {
    condition     = jsondecode(aws_iam_role_policy.antivirus_update_target.policy).Statement[0].Resource == "arn:aws:ec2:ap-northeast-2:000000000001:instance/i-00000000000000002"
    error_message = "정책 대상은 현재 호출 계정과 관리 중인 인스턴스 출력에서 결정해야 한다."
  }
}

# 모듈 동작과 독립적으로 정책 자체의 사전조건을 확인한다.
run "reject_other_role_prefix" {
  command = plan

  variables {
    project_prefix = "other"
  }

  override_module {
    target          = module.app_server
    override_during = plan
    outputs         = { instance_id = "i-00000000000000001" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}

run "reject_other_server" {
  command = plan

  variables {
    name = "other"
  }

  override_module {
    target          = module.app_server
    override_during = plan
    outputs         = { instance_id = "i-00000000000000001" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}

run "reject_other_region" {
  command = plan

  variables {
    aws_region = "us-east-1"
  }

  override_module {
    target          = module.app_server
    override_during = plan
    outputs         = { instance_id = "i-00000000000000001" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}

run "reject_other_environment" {
  command = plan

  variables {
    tags = { Project = "qello", ManagedBy = "terraform", Environment = "other" }
  }

  override_module {
    target          = module.app_server
    override_during = plan
    outputs         = { instance_id = "i-00000000000000001" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}

run "reject_wildcard_instance" {
  command = plan

  override_resource {
    target          = module.app_server.aws_instance.this
    override_during = plan
    values          = { id = "*" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}

run "reject_wildcard_account" {
  command = plan

  override_data {
    target = data.aws_caller_identity.current
    values = { account_id = "*", arn = "arn:aws:sts::000000000000:assumed-role/example/test" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}

run "reject_other_partition" {
  command = plan

  override_data {
    target = data.aws_caller_identity.current
    values = { account_id = "000000000000", arn = "arn:aws-cn:sts::000000000000:assumed-role/example/test" }
  }

  expect_failures = [aws_iam_role_policy.antivirus_update_target]
}
