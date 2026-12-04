# GitHub Actions OIDC Provider
#
# 장기 AWS Access Key를 GitHub Secret으로 저장하지 않기 위해 OIDC 단기 자격
# 증명만 사용한다(AGENTS.md 4.9). Plan 역할과 Apply 역할을 분리해 PR에서
# 실행되는 `terraform plan`과, 보호된 Environment에서만 실행되는
# `terraform apply`의 권한을 다르게 제한한다.

variable "github_oidc_thumbprints" {
  description = "GitHub Actions OIDC(token.actions.githubusercontent.com) 루트 CA thumbprint 목록. AWS/GitHub가 공개한 값이며 비밀값이 아니다."
  type        = list(string)
  # TODO(#63, 2026-11-05): 실제 apply 전에 AWS의 GitHub OIDC 연동 가이드에서
  # 현재 thumbprint를 재확인한다. CA가 교체되면 이 목록을 갱신해야 신뢰
  # 관계가 끊어지지 않는다.
  default = [
    "6938fd4d98bab03faadb97b34396831e3780aea1",
    "1c58a3a8518e8759bf075b76b750d4f2df264fcd",
  ]
}

resource "aws_iam_openid_connect_provider" "github" {
  url             = "https://token.actions.githubusercontent.com"
  client_id_list  = ["sts.amazonaws.com"]
  thumbprint_list = var.github_oidc_thumbprints

  tags = var.tags
}

# 프론트 테스트 서버 스택(D-3)의 SSM SecureString 파라미터가 쓰는 계정 기본
# 키. infra-apply 역할의 kms:Decrypt 범위를 이 Key로 한정하는 데 참조한다.
data "aws_kms_alias" "ssm_default" {
  name = "alias/aws/ssm"
}

# 같은 스택의 데이터 볼륨과 인스턴스 루트 볼륨이 쓰는 계정 기본 EBS 키.
# infra-apply 역할의 KMS 범위를 이 Key로 한정하는 데 참조한다(#270).
data "aws_kms_alias" "ebs_default" {
  name = "alias/aws/ebs"
}

# --- 프론트 테스트 서버 스택(D-3, #229/#233) 공통 권한 -------------------------
# infra-apply(oidc.tf)와 infra-deployer(deployer.tf) 모두 이 스택을 apply할
# 수 있어야 해서 문서를 만들어 양쪽에 별도 인라인 정책으로 붙인다. 리소스
# ARN은 policy_sentry(AWS 서비스 권한 부여 참조 데이터 기반)로 각 action이
# 실제 지원하는 리소스 유형을 확인해 채웠다 — 대부분의 EC2 action은 "*"
# 없이도 리소스 수준으로 좁힐 수 있어, 이전 초안의 "AWS 제약" 주석은
# 부정확했다(PR #232 이후 자체 재검토).
#
# 네트워크(VPC·서브넷·IGW·라우트 테이블·보안 그룹), 태그(Tag*, ARN을
# 8개씩 나열해 유독 크다), 컴퓨팅·부속 리소스(인스턴스·볼륨·EIP·ECR·
# SSM·IAM·Scheduler) 세 문서로 나눈다. 합쳐서 하나의 인라인 정책으로
# 두면 AWS IAM의 Role당 인라인 정책 크기 한도(10,240바이트)를 초과해
# 실제 apply가 실패한다(#243) — network 문서 하나만으로도 그 한도를
# 넘어 세 개로 나눴다.
data "aws_iam_policy_document" "test_server_shared_permissions_network" {
  # apply도 내부적으로 refresh(조회)를 수행하므로 plan 역할과 동일한 조회
  # 권한이 필요하다. 이 스택이 실제로 만드는 리소스 유형의 조회 action만
  # 나열한다("ec2:Describe*" 와일드카드는 Client VPN·Spot Fleet 등 무관한
  # 하위 action까지 포함해 넓게 부여하는 문제가 있고, 그 중 일부(예:
  # DescribeInstanceAttribute)는 리소스 수준으로 좁힐 수 있는데도 "*"로
  # 남게 된다).
  statement {
    sid    = "ReadTestServerNetworkAndCompute"
    effect = "Allow"
    actions = [
      "ec2:DescribeVpcs",
      "ec2:DescribeSubnets",
      "ec2:DescribeInternetGateways",
      "ec2:DescribeRouteTables",
      "ec2:DescribeSecurityGroups",
      "ec2:DescribeSecurityGroupRules",
      "ec2:DescribeImages",
      "ec2:DescribeInstances",
      "ec2:DescribeInstanceTypes",
      "ec2:DescribeInstanceCreditSpecifications",
      "ec2:DescribeVolumes",
      "ec2:DescribeNetworkInterfaces",
      "ec2:DescribeAddresses",
      "ec2:DescribeAddressesAttribute",
      "ec2:DescribeTags",
      "ec2:DescribeAvailabilityZones",
      "ec2:DescribeAccountAttributes",
      "ec2:DescribeNetworkAcls",
    ]
    resources = ["*"]
  }

  # aws_instance와 aws_vpc의 refresh가 각각 DescribeInstanceAttribute와
  # DescribeVpcAttribute를 호출한다(AWS Provider 6.57.1, PR #236 리뷰
  # 확인). 이 두 action은 리소스 수준으로 좁힐 수 있어 위 목록과 분리한다.
  statement {
    sid    = "ReadTestServerAttributeDescriptions"
    effect = "Allow"
    actions = [
      "ec2:DescribeInstanceAttribute",
      "ec2:DescribeVpcAttribute",
    ]
    resources = [
      "arn:aws:ec2:*:*:instance/*",
      "arn:aws:ec2:*:*:vpc/*",
    ]
  }

  statement {
    sid       = "CreateTestServerVpc"
    effect    = "Allow"
    actions   = ["ec2:CreateVpc"]
    resources = [local.test_server_vpc_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "ManageTestServerVpc"
    effect    = "Allow"
    actions   = ["ec2:DeleteVpc", "ec2:ModifyVpcAttribute"]
    resources = [local.test_server_vpc_arn]

    # test_server_vpc_arn은 리전·계정만 한정하고 리소스 ID는 와일드카드다.
    # 이 계정의 다른 VPC까지 관리하지 못하도록 태그로 이 프로젝트 소유
    # 리소스로 한정한다(PR #236 리뷰).
    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  # AWS는 생성 action의 인가를 요청에 포함된 리소스마다 따로 평가한다.
  # 부모 VPC는 이미 존재하는 리소스라 요청 태그(aws:RequestTag)가 적용되지
  # 않으므로, 새로 만드는 자식 리소스와 조건을 분리해야 한다. 자식은 요청
  # 태그로, 부모 VPC는 이미 붙어 있는 태그(aws:ResourceTag)로 판단한다
  # (#266 — 실제 apply에서 부모 VPC ARN에 대해 거부되어 발견).
  statement {
    sid       = "CreateTestServerSubnet"
    effect    = "Allow"
    actions   = ["ec2:CreateSubnet"]
    resources = [local.test_server_subnet_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid    = "CreateTestServerVpcChildren"
    effect = "Allow"
    actions = [
      "ec2:CreateSubnet",
      "ec2:CreateRouteTable",
      "ec2:CreateSecurityGroup",
    ]
    resources = [local.test_server_vpc_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "ManageTestServerSubnet"
    effect    = "Allow"
    actions   = ["ec2:DeleteSubnet", "ec2:ModifySubnetAttribute"]
    resources = [local.test_server_subnet_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "CreateTestServerInternetGateway"
    effect    = "Allow"
    actions   = ["ec2:CreateInternetGateway"]
    resources = [local.test_server_internet_gateway_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid    = "ManageTestServerInternetGateway"
    effect = "Allow"
    actions = [
      "ec2:DeleteInternetGateway",
      "ec2:AttachInternetGateway",
      "ec2:DetachInternetGateway",
    ]
    resources = [local.test_server_internet_gateway_arn, local.test_server_vpc_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "CreateTestServerRouteTable"
    effect    = "Allow"
    actions   = ["ec2:CreateRouteTable"]
    resources = [local.test_server_route_table_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid    = "ManageTestServerRouteTable"
    effect = "Allow"
    actions = [
      "ec2:DeleteRouteTable",
      "ec2:CreateRoute",
      "ec2:DeleteRoute",
      "ec2:ReplaceRoute",
    ]
    resources = [local.test_server_route_table_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  # 서브넷-라우트 테이블 연결만 다룬다(게이트웨이 라우트 테이블 연결은 이
  # 설계 범위 밖이라 internet-gateway/vpn-gateway 리소스는 포함하지 않는다).
  statement {
    sid    = "ManageTestServerRouteTableAssociation"
    effect = "Allow"
    actions = [
      "ec2:AssociateRouteTable",
      "ec2:DisassociateRouteTable",
      "ec2:ReplaceRouteTableAssociation",
    ]
    resources = [local.test_server_route_table_arn, local.test_server_subnet_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "CreateTestServerSecurityGroup"
    effect    = "Allow"
    actions   = ["ec2:CreateSecurityGroup"]
    resources = [local.test_server_security_group_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid    = "ManageTestServerSecurityGroup"
    effect = "Allow"
    actions = [
      "ec2:DeleteSecurityGroup",
      "ec2:AuthorizeSecurityGroupIngress",
      "ec2:AuthorizeSecurityGroupEgress",
      "ec2:RevokeSecurityGroupIngress",
      "ec2:RevokeSecurityGroupEgress",
      "ec2:UpdateSecurityGroupRuleDescriptionsIngress",
      "ec2:UpdateSecurityGroupRuleDescriptionsEgress",
    ]
    resources = [local.test_server_security_group_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

}

# Tag* statement 두 개가 리소스 ARN을 8개씩 나열해 다른 statement보다
# 훨씬 커서, network 문서에 그대로 두면 그 문서 혼자서도 10,240바이트를
# 넘었다(#243). 별도 문서로 뗀다.
data "aws_iam_policy_document" "test_server_shared_permissions_tags" {
  # CreateTags/DeleteTags는 80개 넘는 리소스 유형을 지원하지만, 이 스택이
  # 실제로 태그를 붙이는 유형만 나열한다. 생성 시점 태깅(Terraform이 리소스
  # 생성 API 호출에 태그를 함께 보내는 경우)과 기존 리소스 재태깅을
  # 분리한다 — 전자는 ec2:CreateAction으로 "생성 호출에 한해서만" 허용해
  # 이미 존재하는 다른 프로젝트 리소스에 태그를 붙이는 데 쓰이지 않게
  # 막는다(PR #236 리뷰).
  statement {
    sid    = "TagTestServerResourcesOnCreate"
    effect = "Allow"
    actions = [
      "ec2:CreateTags",
    ]
    resources = [
      local.test_server_vpc_arn,
      local.test_server_subnet_arn,
      local.test_server_internet_gateway_arn,
      local.test_server_route_table_arn,
      local.test_server_security_group_arn,
      local.test_server_instance_arn,
      local.test_server_volume_arn,
      local.test_server_elastic_ip_arn,
    ]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }

    condition {
      test     = "StringEquals"
      variable = "ec2:CreateAction"
      values = [
        "CreateVpc", "CreateSubnet", "CreateInternetGateway", "CreateRouteTable",
        "CreateSecurityGroup", "RunInstances", "CreateVolume", "AllocateAddress",
      ]
    }
  }

  statement {
    sid    = "TagTestServerExistingResources"
    effect = "Allow"
    actions = [
      "ec2:CreateTags",
      "ec2:DeleteTags",
    ]
    resources = [
      local.test_server_vpc_arn,
      local.test_server_subnet_arn,
      local.test_server_internet_gateway_arn,
      local.test_server_route_table_arn,
      local.test_server_security_group_arn,
      local.test_server_instance_arn,
      local.test_server_volume_arn,
      local.test_server_elastic_ip_arn,
    ]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }

    condition {
      test     = "ForAllValues:StringLike"
      variable = "aws:TagKeys"
      values   = ["Project", "ManagedBy", "Environment", "Name"]
    }
  }

  # AWS가 VPC와 함께 자동으로 만드는 기본 보안 그룹은 태그 없이 생성되고,
  # Terraform(aws_default_security_group)이 그것을 채택하며 독립 CreateTags
  # 호출로 태그를 붙인다. 이 호출에는 ec2:CreateAction이 없어 위
  # TagTestServerResourcesOnCreate 조건을 만족하지 못하고, 대상이 아직
  # 무태그라 TagTestServerExistingResources 조건도 만족하지 못한다(#266 —
  # 실제 apply에서 이 단계에서 거부되어 발견). 요청 태그와 태그 키만으로
  # 한정하고, 보안 그룹 한 유형에만 허용한다.
  statement {
    sid       = "TagTestServerDefaultSecurityGroup"
    effect    = "Allow"
    actions   = ["ec2:CreateTags"]
    resources = [local.test_server_security_group_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }

    condition {
      test     = "ForAllValues:StringLike"
      variable = "aws:TagKeys"
      values   = ["Project", "ManagedBy", "Environment", "Name"]
    }
  }
}

data "aws_iam_policy_document" "test_server_shared_permissions_compute" {
  # RunInstances가 실제로 건드리는 리소스 유형(image·instance·network-
  # interface·security-group·subnet·volume)만 나열한다. key-pair, launch-
  # template 등 이 스택이 쓰지 않는 유형은 넣지 않는다.
  statement {
    sid    = "RunTestServerInstance"
    effect = "Allow"
    actions = [
      "ec2:RunInstances",
    ]
    resources = [local.test_server_instance_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  # RunInstances는 요청에 등장하는 리소스를 각각 따로 인가한다. 이미 존재하고
  # 이 프로젝트가 태그를 붙여 둔 서브넷과 보안 그룹은 붙어 있는 태그로
  # 판단한다(#266).
  statement {
    sid       = "RunTestServerInstanceInOwnNetwork"
    effect    = "Allow"
    actions   = ["ec2:RunInstances"]
    resources = [local.test_server_subnet_arn, local.test_server_security_group_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  # 나머지 세 유형은 태그 조건을 만족할 수 없다. AMI는 AWS가 배포한 Amazon
  # Linux 2023 이미지라 이 계정이 태그를 붙일 수 없고, 네트워크 인터페이스와
  # 루트 볼륨은 RunInstances가 암묵적으로 만들며 Terraform이 태그 명세를
  # 보내지 않는다(모듈이 volume_tags와 root_block_device.tags를 쓰지 않는다).
  # 리소스 유형과 계정·리전으로만 한정하고, 이 Role을 이 저장소의 보호된
  # Environment에서만 Assume할 수 있다는 점을 보완 통제로 둔다(#266).
  statement {
    sid     = "RunTestServerInstanceImplicitResources"
    effect  = "Allow"
    actions = ["ec2:RunInstances"]
    resources = [
      local.test_server_image_arn,
      local.test_server_network_interface_arn,
      local.test_server_volume_arn,
    ]
  }

  statement {
    sid    = "ManageTestServerInstanceLifecycle"
    effect = "Allow"
    actions = [
      "ec2:TerminateInstances",
      "ec2:StopInstances",
      "ec2:StartInstances",
      "ec2:ModifyInstanceAttribute",
      "ec2:ModifyInstanceMetadataOptions",
    ]
    resources = [
      local.test_server_instance_arn,
      local.test_server_security_group_arn,
    ]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  # TerminateInstances는 delete_on_termination인 루트 볼륨도 인가 대상으로
  # 평가한다. 루트 볼륨은 RunInstances가 무태그로 만들어 aws:ResourceTag
  # 조건을 만족할 수 없다(#266).
  statement {
    sid       = "TerminateTestServerRootVolume"
    effect    = "Allow"
    actions   = ["ec2:TerminateInstances"]
    resources = [local.test_server_volume_arn]
  }

  statement {
    sid       = "CreateTestServerVolume"
    effect    = "Allow"
    actions   = ["ec2:CreateVolume"]
    resources = [local.test_server_volume_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid    = "ManageTestServerVolume"
    effect = "Allow"
    actions = [
      "ec2:DeleteVolume",
      "ec2:ModifyVolume",
      "ec2:AttachVolume",
      "ec2:DetachVolume",
    ]
    resources = [local.test_server_volume_arn, local.test_server_instance_arn]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "AllocateTestServerElasticIp"
    effect    = "Allow"
    actions   = ["ec2:AllocateAddress"]
    resources = [local.test_server_elastic_ip_arn]

    condition {
      test     = "StringLike"
      variable = "aws:RequestTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid    = "ManageTestServerElasticIp"
    effect = "Allow"
    actions = [
      "ec2:ReleaseAddress",
      "ec2:AssociateAddress",
      "ec2:DisassociateAddress",
    ]
    resources = [
      local.test_server_elastic_ip_arn,
      local.test_server_instance_arn,
    ]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  # EIP 연결·해제는 인스턴스의 기본 네트워크 인터페이스도 인가 대상으로
  # 평가한다. 이 ENI는 RunInstances가 무태그로 만들어 aws:ResourceTag
  # 조건을 만족할 수 없다(#266).
  statement {
    sid    = "ManageTestServerElasticIpOnImplicitEni"
    effect = "Allow"
    actions = [
      "ec2:AssociateAddress",
      "ec2:DisassociateAddress",
    ]
    resources = [local.test_server_network_interface_arn]
  }

  # 데이터 볼륨과 인스턴스 루트 볼륨이 encrypted = true인데 kms_key_id를
  # 지정하지 않아 계정 기본 EBS 키(alias/aws/ebs)를 쓴다. 암호화된 EBS 볼륨을
  # 만들 때 EC2가 호출자를 대신해 grant를 만들어서 호출자에게 아래 action이
  # 필요하다. AWS 관리형 키는 Project 태그가 없어 태그 조건이 걸린
  # ManageProjectKmsKeys에 매칭되지 않는다 — #261/#263의 SSM 기본 키와 같은
  # 구조다.
  #
  # 이 Key의 키 정책은 kms:CallerAccount와 kms:ViaService 조건으로 이미 계정
  # 내 EC2 경유 사용을 허용한다(직접 확인). 그래서 이 statement 없이도 동작할
  # 가능성이 있지만, 그 해석에 의존하지 않도록 명시한다. ViaService 조건을
  # 함께 걸어 EC2를 거친 호출로만 한정한다(#270).
  statement {
    sid    = "UseDefaultEbsKmsKey"
    effect = "Allow"
    actions = [
      "kms:CreateGrant",
      "kms:GenerateDataKeyWithoutPlaintext",
      "kms:Decrypt",
      "kms:DescribeKey",
      "kms:ReEncryptFrom",
      "kms:ReEncryptTo",
    ]
    resources = [data.aws_kms_alias.ebs_default.target_key_arn]

    condition {
      test     = "StringLike"
      variable = "kms:ViaService"
      values   = ["ec2.*.amazonaws.com"]
    }
  }

  statement {
    sid    = "ManageTestServerEcr"
    effect = "Allow"
    actions = [
      "ecr:CreateRepository",
      "ecr:DeleteRepository",
      "ecr:DescribeRepositories",
      "ecr:DescribeImages",
      "ecr:PutLifecyclePolicy",
      "ecr:DeleteLifecyclePolicy",
      "ecr:GetLifecyclePolicy",
      "ecr:PutImageScanningConfiguration",
      "ecr:PutImageTagMutability",
      "ecr:TagResource",
      "ecr:UntagResource",
      "ecr:ListTagsForResource",
    ]
    resources = ["arn:aws:ecr:*:*:repository/${var.project_prefix}-*"]
  }

  # 이 스택 소유 경로로만 한정한다. GetParameter/GetParameters는 apply
  # 자신의 refresh에 필요하지만 값을 반환하므로 plan 역할에는 주지 않는다
  # (PR #232 리뷰 반영, D-3 §5).
  statement {
    sid    = "ManageTestServerSsmParameters"
    effect = "Allow"
    actions = [
      "ssm:PutParameter",
      "ssm:DeleteParameter",
      "ssm:GetParameter",
      "ssm:GetParameters",
      "ssm:AddTagsToResource",
      "ssm:RemoveTagsFromResource",
      "ssm:ListTagsForResource",
    ]
    resources = ["arn:aws:ssm:*:*:parameter/${var.project_prefix}/*"]
  }

  # ssm:DescribeParameters는 리소스 수준 권한을 지원하지 않아 파라미터 ARN으로
  # 좁히면 항상 거부된다(policy_sentry로 확인). 응답은 파라미터 메타데이터만
  # 담고 값은 포함하지 않는다. infra-plan 역할도 같은 이유로 별도
  # statement(ReadTestServerSsmParameterMetadata)를 둔다(#266).
  statement {
    sid       = "DescribeSsmParameterMetadata"
    effect    = "Allow"
    actions   = ["ssm:DescribeParameters"]
    resources = ["*"]
  }

  # 알려진 Terraform AWS Provider 제약(hashicorp/terraform-provider-aws#42849):
  # value_wo를 쓰는 SecureString 파라미터도 apply가 내부적으로
  # GetParameter(WithDecryption=true)를 호출해 kms:Decrypt 없이는 apply가
  # 실패한다. 계정 기본 SSM 키(alias/aws/ssm)는 다른 SecureString과
  # 공유되므로, SSM이 요청에 자동으로 붙이는 encryption context로 복호화
  # 대상을 이 스택 소유 파라미터 경로로 한정한다(AWS 문서: SSM Parameter
  # Store와 KMS 암호화 컨텍스트).
  statement {
    sid       = "DecryptTestServerSsmParameters"
    effect    = "Allow"
    actions   = ["kms:Decrypt"]
    resources = [data.aws_kms_alias.ssm_default.target_key_arn]

    condition {
      test     = "StringLike"
      variable = "kms:EncryptionContext:PARAMETER_ARN"
      values   = ["arn:aws:ssm:*:*:parameter/${var.project_prefix}/*"]
    }
  }

  # data "aws_kms_alias" "ssm_default"가 alias를 실제 Key로 풀 때
  # kms:DescribeKey를 호출한다(#261). 이 Key는 계정 기본 SSM 키라
  # Project 태그가 없어 위 ManageProjectKmsKeys의 태그 조건에 걸리지
  # 않는다 — 이 Key ARN 하나로 한정해 별도로 허용한다. DescribeKey는
  # kms:EncryptionContext 조건 키를 지원하지 않는다(policy_sentry
  # 확인)ㅡ위 Decrypt statement와 달리 조건을 걸 수 없다.
  statement {
    sid       = "DescribeSsmDefaultKmsKey"
    effect    = "Allow"
    actions   = ["kms:DescribeKey"]
    resources = [data.aws_kms_alias.ssm_default.target_key_arn]
  }

  # 같은 이유로 alias/aws/ebs도 필요하다. 위 UseDefaultEbsKmsKey는
  # kms:ViaService 조건이 걸려 있어 Terraform이 data source 해석을 위해
  # 직접 호출하는 DescribeKey에는 적용되지 않는다(#270).
  statement {
    sid       = "DescribeEbsDefaultKmsKey"
    effect    = "Allow"
    actions   = ["kms:DescribeKey"]
    resources = [data.aws_kms_alias.ebs_default.target_key_arn]
  }

  statement {
    sid    = "ManageTestServerInstanceProfiles"
    effect = "Allow"
    actions = [
      "iam:CreateInstanceProfile",
      "iam:DeleteInstanceProfile",
      "iam:GetInstanceProfile",
      "iam:TagInstanceProfile",
      "iam:AddRoleToInstanceProfile",
      "iam:RemoveRoleFromInstanceProfile",
    ]
    resources = ["arn:aws:iam::*:instance-profile/${var.project_prefix}-*"]
  }

  # PassRole은 이 스택이 만드는 두 Role(인스턴스 Role, Scheduler Role)로만
  # 한정하고, 각각 실제로 그 Role을 넘겨받는 서비스로 iam:PassedToService를
  # 제한해 다른 서비스가 가로채 assume하지 못하게 한다.
  statement {
    sid       = "PassTestServerInstanceRole"
    effect    = "Allow"
    actions   = ["iam:PassRole"]
    resources = ["arn:aws:iam::*:role/${var.project_prefix}-*-instance"]

    condition {
      test     = "StringEquals"
      variable = "iam:PassedToService"
      values   = ["ec2.amazonaws.com"]
    }
  }

  statement {
    sid       = "PassTestServerSchedulerRole"
    effect    = "Allow"
    actions   = ["iam:PassRole"]
    resources = ["arn:aws:iam::*:role/${var.project_prefix}-*-auto-stop"]

    condition {
      test     = "StringEquals"
      variable = "iam:PassedToService"
      values   = ["scheduler.amazonaws.com"]
    }
  }

  statement {
    sid    = "ManageTestServerScheduler"
    effect = "Allow"
    actions = [
      "scheduler:CreateSchedule",
      "scheduler:UpdateSchedule",
      "scheduler:DeleteSchedule",
      "scheduler:GetSchedule",
      "scheduler:ListSchedules",
      "scheduler:TagResource",
      "scheduler:UntagResource",
      "scheduler:ListTagsForResource",
    ]
    resources = ["arn:aws:scheduler:*:*:schedule/default/${var.project_prefix}-*"]
  }
}

# 이 ARN들은 리소스 "유형"만 한정하고 리전·계정·리소스 ID는 와일드카드다.
# 이 계정 안의 다른 VPC·서브넷 등도 형식상 이 패턴에 일치한다. 실제로 이
# 프로젝트 리소스로만 범위를 좁히는 것은 각 statement에 붙인
# aws:RequestTag/Project(생성 시점)·aws:ResourceTag/Project(기존 리소스)
# 조건이다(PR #236 리뷰 이후 정정).
locals {
  test_server_vpc_arn               = "arn:aws:ec2:*:*:vpc/*"
  test_server_subnet_arn            = "arn:aws:ec2:*:*:subnet/*"
  test_server_internet_gateway_arn  = "arn:aws:ec2:*:*:internet-gateway/*"
  test_server_route_table_arn       = "arn:aws:ec2:*:*:route-table/*"
  test_server_security_group_arn    = "arn:aws:ec2:*:*:security-group/*"
  test_server_instance_arn          = "arn:aws:ec2:*:*:instance/*"
  test_server_volume_arn            = "arn:aws:ec2:*:*:volume/*"
  test_server_elastic_ip_arn        = "arn:aws:ec2:*:*:elastic-ip/*"
  test_server_network_interface_arn = "arn:aws:ec2:*:*:network-interface/*"
  test_server_image_arn             = "arn:aws:ec2:*::image/*"
}

# infra-apply/infra-deployer가 위 test-server 공유 권한을 customer-managed
# policy로 attach하려면 필요한 권한이다(#243). 이 statement를 infra_apply_
# permissions/infra_deployer_permissions 인라인 정책에 직접 추가했더니 그
# 정책들이 이미 10,240바이트 한도에 거의 다 차 있어 그것만으로도 한도를
# 넘겼다. 그래서 이것도 별도 managed policy로 둔다. AttachRolePolicy는
# ManageProjectIamIdentities 주석이 원래 배제하기로 했던 action이라, 대상을
# 이 프로젝트 접두사의 policy·role ARN으로만 한정해 임의 policy를 다른
# Role에 붙이지 못하게 좁혔다.
data "aws_iam_policy_document" "test_server_iam_management" {
  statement {
    sid    = "ManageTestServerPolicies"
    effect = "Allow"
    actions = [
      "iam:CreatePolicy",
      "iam:DeletePolicy",
      "iam:GetPolicy",
      "iam:GetPolicyVersion",
      "iam:ListPolicyVersions",
      "iam:CreatePolicyVersion",
      "iam:DeletePolicyVersion",
      "iam:TagPolicy",
      "iam:AttachRolePolicy",
      "iam:DetachRolePolicy",
      "iam:ListAttachedRolePolicies",
    ]
    resources = [
      "arn:aws:iam::*:policy/${var.project_prefix}-*",
      "arn:aws:iam::*:role/${var.project_prefix}-*",
    ]
  }

  # AWS Provider는 IAM Role을 삭제하기 전에 연결된 인스턴스 프로파일이 있는지
  # ListInstanceProfilesForRole로 확인한다. 이 권한이 없어 실제 apply가 스케줄과
  # inline policy만 지운 채 Role 삭제에서 중단됐다(#279).
  #
  # Role 태그 읽기·제거도 같은 생애주기 경로에서 호출되므로 함께 둔다. 빠져
  # 있으면 또 한 번 부분 적용으로 끊긴다.
  #
  # RemoveRoleFromInstanceProfile은 여기 두지 않는다. 이 action은
  # instance-profile 유형만 인가 대상으로 삼아(policy_sentry 확인)
  # ManageTestServerInstanceProfiles의 instance-profile ARN으로 이미 충족된다.
  statement {
    sid    = "ManageTestServerRoleLifecycle"
    effect = "Allow"
    actions = [
      "iam:ListInstanceProfilesForRole",
      "iam:ListRoleTags",
      "iam:UntagRole",
    ]
    resources = ["arn:aws:iam::*:role/${var.project_prefix}-*"]
  }
}

resource "aws_iam_policy" "test_server_iam_management" {
  name   = "${var.project_prefix}-test-server-iam-management"
  policy = data.aws_iam_policy_document.test_server_iam_management.json
  tags   = var.tags
}

resource "aws_iam_role_policy_attachment" "infra_apply_test_server_iam_management" {
  role       = aws_iam_role.infra_apply.name
  policy_arn = aws_iam_policy.test_server_iam_management.arn
}

resource "aws_iam_role_policy_attachment" "infra_deployer_test_server_iam_management" {
  role       = aws_iam_role.infra_deployer.name
  policy_arn = aws_iam_policy.test_server_iam_management.arn
}

# --- infra-plan role -------------------------------------------------------
# PR에서 실행되는 정적 검사·`terraform plan`이 사용한다. 쓰기 권한은 부여하지
# 않는다.

data "aws_iam_policy_document" "infra_plan_trust" {
  statement {
    effect  = "Allow"
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    # 어떤 branch/PR에서든 plan은 실행할 수 있어야 하므로 ref를 제한하지
    # 않고 저장소만 제한한다. 쓰기 권한이 없으므로 위험이 낮다. 기존
    # sub 형식과 GitHub의 2026-07-15 신형식(org-id/repo-id 포함) 둘 다
    # 허용한다(#259).
    condition {
      test     = "StringLike"
      variable = "token.actions.githubusercontent.com:sub"
      values = [
        "repo:${var.github_repository}:*",
        "repo:${var.github_repository_with_id}:*",
      ]
    }
  }
}

resource "aws_iam_role" "infra_plan" {
  name                 = "${var.project_prefix}-infra-plan"
  assume_role_policy   = data.aws_iam_policy_document.infra_plan_trust.json
  max_session_duration = 3600

  tags = var.tags
}

data "aws_iam_policy_document" "infra_plan_permissions" {
  statement {
    sid    = "ReadTerraformState"
    effect = "Allow"
    actions = [
      "s3:GetObject",
      "s3:ListBucket",
    ]
    resources = [
      aws_s3_bucket.terraform_state.arn,
      "${aws_s3_bucket.terraform_state.arn}/*",
    ]
  }

  statement {
    sid    = "ReadProjectResources"
    effect = "Allow"
    actions = [
      "s3:GetBucket*",
      "s3:ListBucket",
      "s3:GetObject",
      "s3:GetEncryptionConfiguration",
      "s3:GetLifecycleConfiguration",
      "kms:DescribeKey",
      "kms:GetKeyPolicy",
      "kms:GetKeyRotationStatus",
      "iam:GetRole",
      "iam:GetRolePolicy",
      "iam:ListRolePolicies",
      "iam:ListAttachedRolePolicies",
      "iam:GetUser",
      "iam:GetUserPolicy",
      "iam:ListUserPolicies",
      "iam:GetGroup",
      "iam:GetGroupPolicy",
      "iam:ListGroupPolicies",
      "iam:ListGroupsForUser",
    ]
    # plan은 아직 존재하지 않는 리소스(예: 이 스택이 처음 계획하는 dev
    # storage 버킷)도 읽어야 하므로 이름 접두사로만 범위를 좁힌다.
    resources = ["*"]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  # test-server 스택(D-3, #229/#233)의 data "aws_kms_alias" "ssm_default"가
  # plan/apply 시점마다 읽는다. kms:ListAliases는 리소스 수준 권한도
  # 조건 키도 지원하지 않는 AWS 제약이라 위 ReadProjectResources처럼
  # 태그 조건을 걸 수 없다(policy_sentry 확인, #261).
  statement {
    sid       = "ListAccountKmsAliases"
    effect    = "Allow"
    actions   = ["kms:ListAliases"]
    resources = ["*"]
  }

  # 같은 data source가 alias를 실제 Key로 풀 때 kms:DescribeKey도
  # 호출한다. 계정 기본 SSM 키는 Project 태그가 없어 위
  # ReadProjectResources의 태그 조건에 걸리지 않으므로 이 Key ARN
  # 하나로 한정해 별도 허용한다(#261).
  statement {
    sid       = "DescribeSsmDefaultKmsKey"
    effect    = "Allow"
    actions   = ["kms:DescribeKey"]
    resources = [data.aws_kms_alias.ssm_default.target_key_arn]
  }

  # 프론트 테스트 서버 스택(D-3, #229/#233)이 계획할 EC2·VPC·ECR·SSM·
  # EventBridge Scheduler 리소스를 조회하는 권한. 쓰기 권한은 주지 않는다.
  # apply 역할과 동일한 근거로 와일드카드 대신 curated 목록을 쓴다(위
  # test_server_shared_permissions_network의 동일 이름 statement 주석 참고).
  statement {
    sid    = "ReadTestServerNetworkAndCompute"
    effect = "Allow"
    actions = [
      "ec2:DescribeVpcs",
      "ec2:DescribeSubnets",
      "ec2:DescribeInternetGateways",
      "ec2:DescribeRouteTables",
      "ec2:DescribeSecurityGroups",
      "ec2:DescribeSecurityGroupRules",
      "ec2:DescribeImages",
      "ec2:DescribeInstances",
      "ec2:DescribeInstanceTypes",
      "ec2:DescribeInstanceCreditSpecifications",
      "ec2:DescribeVolumes",
      "ec2:DescribeNetworkInterfaces",
      "ec2:DescribeAddresses",
      "ec2:DescribeAddressesAttribute",
      "ec2:DescribeTags",
      "ec2:DescribeAvailabilityZones",
      "ec2:DescribeAccountAttributes",
      "ec2:DescribeNetworkAcls",
    ]
    resources = ["*"]
  }

  # aws_instance와 aws_vpc의 refresh가 각각 DescribeInstanceAttribute와
  # DescribeVpcAttribute를 호출한다(AWS Provider 6.57.1, PR #236 리뷰
  # 확인). 이 두 action은 리소스 수준으로 좁힐 수 있어 위 목록과 분리한다.
  statement {
    sid    = "ReadTestServerAttributeDescriptions"
    effect = "Allow"
    actions = [
      "ec2:DescribeInstanceAttribute",
      "ec2:DescribeVpcAttribute",
    ]
    resources = [
      "arn:aws:ec2:*:*:instance/*",
      "arn:aws:ec2:*:*:vpc/*",
    ]
  }

  statement {
    sid    = "ReadTestServerEcr"
    effect = "Allow"
    actions = [
      "ecr:DescribeRepositories",
      "ecr:DescribeImages",
      "ecr:GetRepositoryPolicy",
      "ecr:GetLifecyclePolicy",
      "ecr:ListTagsForResource",
    ]
    resources = ["arn:aws:ecr:*:*:repository/${var.project_prefix}-*"]
  }

  # DescribeParameters는 파라미터 값이 아니라 메타데이터(이름·타입·버전)만
  # 반환한다. GetParameter*는 값을 반환할 수 있어 plan 역할에는 주지 않는다
  # (D-3 §5, PR #232 리뷰 반영).
  statement {
    sid    = "ReadTestServerSsmParameterMetadata"
    effect = "Allow"
    actions = [
      "ssm:DescribeParameters",
    ]
    # DescribeParameters는 리소스 수준 권한을 지원하지 않는 AWS 제약이 있다.
    resources = ["*"]
  }

  statement {
    sid    = "ReadTestServerInstanceProfiles"
    effect = "Allow"
    actions = [
      "iam:GetInstanceProfile",
      "iam:ListInstanceProfiles",
      "iam:ListInstanceProfilesForRole",
    ]
    resources = ["arn:aws:iam::*:instance-profile/${var.project_prefix}-*"]
  }

  statement {
    sid    = "ReadTestServerScheduler"
    effect = "Allow"
    actions = [
      "scheduler:GetSchedule",
      "scheduler:ListSchedules",
      "scheduler:ListTagsForResource",
    ]
    resources = ["arn:aws:scheduler:*:*:schedule/default/${var.project_prefix}-*"]
  }

  # 백신 SSM 문서·association(D-8, #393)을 plan이 refresh하는 읽기 권한. 쓰기 action은 주지 않는다.
  statement {
    sid    = "ReadTestServerAntivirusDocument"
    effect = "Allow"
    actions = [
      "ssm:DescribeDocument",
      "ssm:GetDocument",
      "ssm:DescribeDocumentPermission",
      "ssm:ListTagsForResource",
    ]
    resources = [local.test_server_antivirus_document_arn]
  }

  # aws_ssm_association은 tags를 지원해 refresh가 태그를 읽을 수 있다. 읽기 action이라 태그 조건 우회 경로가
  # 되지 않는다. 필요 여부는 첫 plan에서 확인하고 불필요하면 ListTagsForResource를 제거한다(D-8 §5.3).
  statement {
    sid    = "ReadTestServerAntivirusAssociation"
    effect = "Allow"
    actions = [
      "ssm:DescribeAssociation",
      "ssm:ListTagsForResource",
    ]
    resources = [local.test_server_antivirus_association_arn]
  }

  statement {
    sid       = "AllowCallerIdentity"
    effect    = "Allow"
    actions   = ["sts:GetCallerIdentity"]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "infra_plan" {
  name   = "${var.project_prefix}-infra-plan-permissions"
  role   = aws_iam_role.infra_plan.id
  policy = data.aws_iam_policy_document.infra_plan_permissions.json
}

# --- infra-apply role -------------------------------------------------------
# 보호된 `infrastructure-apply` GitHub Environment에서만 assume 가능하다.
# `verify-infra-approvals.py`/`confirm-infra-apply.py`가 검증하는 두 명 승인은
# 이 신뢰 정책과 별개의 게이트이며, 이 조건은 최소한의 AWS 측 방어선이다.

data "aws_iam_policy_document" "infra_apply_trust" {
  statement {
    effect  = "Allow"
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    # 기존 sub 형식과 GitHub의 2026-07-15 신형식(org-id/repo-id 포함)
    # 둘 다 허용한다(#259).
    condition {
      test     = "StringLike"
      variable = "token.actions.githubusercontent.com:sub"
      values = [
        "repo:${var.github_repository}:environment:${var.github_apply_environment}",
        "repo:${var.github_repository_with_id}:environment:${var.github_apply_environment}",
      ]
    }
  }
}

resource "aws_iam_role" "infra_apply" {
  name                 = "${var.project_prefix}-infra-apply"
  assume_role_policy   = data.aws_iam_policy_document.infra_apply_trust.json
  max_session_duration = 3600

  tags = var.tags
}

data "aws_iam_policy_document" "infra_apply_permissions" {
  statement {
    sid    = "ManageTerraformState"
    effect = "Allow"
    actions = [
      "s3:GetObject",
      "s3:PutObject",
      "s3:DeleteObject",
      "s3:ListBucket",
    ]
    resources = [
      aws_s3_bucket.terraform_state.arn,
      "${aws_s3_bucket.terraform_state.arn}/*",
    ]
  }

  statement {
    sid    = "ManageProjectS3Buckets"
    effect = "Allow"
    actions = [
      "s3:CreateBucket",
      "s3:PutBucketVersioning",
      "s3:PutEncryptionConfiguration",
      "s3:PutBucketPublicAccessBlock",
      "s3:PutLifecycleConfiguration",
      "s3:PutBucketLogging",
      "s3:PutBucketPolicy",
      "s3:PutBucketTagging",
      "s3:GetBucket*",
      "s3:GetObject",
      "s3:GetEncryptionConfiguration",
      "s3:GetLifecycleConfiguration",
      "s3:ListBucket",
      "s3:DeleteBucketPolicy",
    ]
    # 버킷 이름은 `${var.project_prefix}-*` 규칙을 따른다는 전제로 접두사
    # 범위만 허용한다(개별 버킷은 이후 스택에서 생성되므로 ARN을 미리 알 수
    # 없다).
    resources = [
      "arn:aws:s3:::${var.project_prefix}-*",
      "arn:aws:s3:::${var.project_prefix}-*/*",
    ]
  }

  statement {
    sid    = "ManageProjectKmsKeys"
    effect = "Allow"
    actions = [
      "kms:DescribeKey",
      "kms:GetKeyPolicy",
      "kms:GetKeyRotationStatus",
      "kms:PutKeyPolicy",
      "kms:EnableKeyRotation",
      "kms:TagResource",
      "kms:CreateAlias",
      "kms:DeleteAlias",
      "kms:UpdateAlias",
      "kms:ScheduleKeyDeletion",
    ]
    resources = ["*"]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    # AWS 제약: kms:CreateKey는 아직 존재하지 않는 Key의 ARN을 대상으로 하는
    # 최초 생성 action이라 IAM에서 Resource 수준으로 범위를 좁힐 수 없다
    # (AWS 문서에 명시된 제약). 생성 이후 관리 action은 위 statement처럼
    # 태그로 범위를 좁힌다.
    sid       = "CreateProjectKmsKeys"
    effect    = "Allow"
    actions   = ["kms:CreateKey"]
    resources = ["*"]
  }

  # test-server 스택(D-3, #229/#233)의 data "aws_kms_alias" "ssm_default"가
  # plan/apply 시점마다 읽는다. kms:ListAliases는 리소스 수준 권한도
  # 조건 키도 지원하지 않는 AWS 제약이다(policy_sentry 확인, #261).
  statement {
    sid       = "ListAccountKmsAliases"
    effect    = "Allow"
    actions   = ["kms:ListAliases"]
    resources = ["*"]
  }

  statement {
    sid    = "ManageProjectIamIdentities"
    effect = "Allow"
    actions = [
      "iam:CreateRole",
      "iam:DeleteRole",
      "iam:GetRole",
      "iam:TagRole",
      "iam:PutRolePolicy",
      "iam:DeleteRolePolicy",
      "iam:GetRolePolicy",
      "iam:ListRolePolicies",
      "iam:UpdateAssumeRolePolicy",
      "iam:CreateUser",
      "iam:DeleteUser",
      "iam:GetUser",
      "iam:TagUser",
      "iam:PutUserPolicy",
      "iam:DeleteUserPolicy",
      "iam:GetUserPolicy",
      "iam:ListUserPolicies",
      "iam:ListGroupsForUser",
      "iam:CreateGroup",
      "iam:DeleteGroup",
      "iam:GetGroup",
      "iam:PutGroupPolicy",
      "iam:DeleteGroupPolicy",
      "iam:GetGroupPolicy",
      "iam:ListGroupPolicies",
      "iam:AddUserToGroup",
      "iam:RemoveUserFromGroup",
    ]
    resources = [
      "arn:aws:iam::*:role/${var.project_prefix}-*",
      "arn:aws:iam::*:user/${var.project_prefix}-*",
      "arn:aws:iam::*:group/${var.project_prefix}-*",
    ]
  }

  # CI가 장기 자격 증명을 만들 수 있으면 OIDC 단기 세션 전제가 무너진다
  # (AGENTS.md 4.9). 허용 목록에 없더라도 이후 정책 변경으로 새어 나가지
  # 않도록 명시적으로 거부한다.
  statement {
    sid    = "DenyLongLivedCredentials"
    effect = "Deny"
    actions = [
      "iam:CreateAccessKey",
      "iam:UpdateAccessKey",
      "iam:CreateLoginProfile",
      "iam:UpdateLoginProfile",
    ]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "infra_apply" {
  name   = "${var.project_prefix}-infra-apply-permissions"
  role   = aws_iam_role.infra_apply.id
  policy = data.aws_iam_policy_document.infra_apply_permissions.json
}

# 프론트 테스트 서버 스택(D-3, #229/#233)의 EC2·ECR·SSM·IAM·Scheduler
# 권한은 infra-apply와 infra-deployer(deployer.tf) 둘 다 assume할 수
# 있는 별도의 customer-managed policy 3개(network/tags/compute, 아래
# aws_iam_policy 리소스)로 만들어 두 Role에 attach한다. 이전에는
# 인라인 정책(aws_iam_role_policy)으로 두었으나, AWS IAM은 Role 하나에
# 붙는 "모든" 인라인 정책의 합계 크기를 10,240바이트로 제한한다 —
# 개별 문서 크기가 아니라 총합이라, 아무리 잘게 나눠도 총합이 그대로면
# 계속 실패한다(#243, 개별 문서는 각각 5,162/1,736/5,331바이트로 크지
# 않았다). Managed policy는 이 인라인 총합에 포함되지 않고 각각
# 6,144바이트 한도만 넘지 않으면 되므로, 이 경계를 근본적으로 피한다.
resource "aws_iam_policy" "test_server_network" {
  name   = "${var.project_prefix}-test-server-network"
  policy = data.aws_iam_policy_document.test_server_shared_permissions_network.json
  tags   = var.tags
}

resource "aws_iam_policy" "test_server_tags" {
  name   = "${var.project_prefix}-test-server-tags"
  policy = data.aws_iam_policy_document.test_server_shared_permissions_tags.json
  tags   = var.tags
}

resource "aws_iam_policy" "test_server_compute" {
  name   = "${var.project_prefix}-test-server-compute"
  policy = data.aws_iam_policy_document.test_server_shared_permissions_compute.json
  tags   = var.tags
}

resource "aws_iam_role_policy_attachment" "infra_apply_test_server_network" {
  role       = aws_iam_role.infra_apply.name
  policy_arn = aws_iam_policy.test_server_network.arn
}

resource "aws_iam_role_policy_attachment" "infra_apply_test_server_tags" {
  role       = aws_iam_role.infra_apply.name
  policy_arn = aws_iam_policy.test_server_tags.arn
}

resource "aws_iam_role_policy_attachment" "infra_apply_test_server_compute" {
  role       = aws_iam_role.infra_apply.name
  policy_arn = aws_iam_policy.test_server_compute.arn
}

# --- test-server 백신 SSM 문서·association 권한(D-8, #393) ----------------------
# 위 세 policy와 같은 이유로 인라인이 아니라 customer-managed policy로 둔다(#243).
# State Manager는 association targets로 고른 인스턴스를 IAM 요청 리소스로 평가하지 않아
# 대상 인스턴스에는 조건을 걸 수 없다(D-8 §5.2 SEC-R-01). 실질 통제는 문서 이름 접두사와
# Command 유형 조건, targets를 모듈이 인스턴스 ID 하나로 고정하는 것, PR 승인과 보호
# workflow다. 남는 위험은 SEC-X-01로 소유자 tkv00, 만료 2027-05-15에 기록되어 있다.
locals {
  test_server_antivirus_document_arn    = "arn:aws:ssm:*:*:document/${var.project_prefix}-*"
  test_server_antivirus_association_arn = "arn:aws:ssm:*:*:association/*"
  # test-server 스택의 var.tags 키와 같아야 한다. 그 스택이 태그 키를 늘리면 여기도 함께 늘린다.
  test_server_antivirus_tag_keys = ["Project", "ManagedBy", "Environment"]
}

data "aws_iam_policy_document" "test_server_antivirus" {
  # 문서 유형을 Command로 제한해 Automation 같은 다른 유형 문서를 만들지 못하게 한다.
  statement {
    sid       = "CreateUpdateAntivirusDocument"
    effect    = "Allow"
    actions   = ["ssm:CreateDocument", "ssm:UpdateDocument"]
    resources = [local.test_server_antivirus_document_arn]

    condition {
      test     = "StringEquals"
      variable = "ssm:DocumentType"
      values   = ["Command"]
    }
  }

  statement {
    sid    = "ManageAntivirusDocument"
    effect = "Allow"
    actions = [
      "ssm:DeleteDocument",
      "ssm:DescribeDocument",
      "ssm:GetDocument",
      "ssm:UpdateDocumentDefaultVersion",
      "ssm:DescribeDocumentPermission",
    ]
    resources = [local.test_server_antivirus_document_arn]
  }

  # 문서 태그는 test-server 스택의 공통 태그 키만 허용한다. ListDocumentVersions는 주지 않는다(SEC-R-03).
  statement {
    sid       = "TagAntivirusDocument"
    effect    = "Allow"
    actions   = ["ssm:AddTagsToResource", "ssm:RemoveTagsFromResource"]
    resources = [local.test_server_antivirus_document_arn]

    condition {
      test     = "ForAllValues:StringEquals"
      variable = "aws:TagKeys"
      values   = local.test_server_antivirus_tag_keys
    }
  }

  statement {
    sid       = "ListAntivirusDocumentTags"
    effect    = "Allow"
    actions   = ["ssm:ListTagsForResource"]
    resources = [local.test_server_antivirus_document_arn]
  }

  # instance 리소스는 요청 형식을 맞추기 위한 것이며 인스턴스 태그 조건은 효과가 없어 걸지 않는다.
  statement {
    sid     = "CreateAntivirusAssociation"
    effect  = "Allow"
    actions = ["ssm:CreateAssociation"]
    resources = [
      local.test_server_antivirus_document_arn,
      local.test_server_antivirus_association_arn,
      local.test_server_instance_arn,
    ]
  }

  # SECURITY-EXCEPTION
  # 이유: association에는 태그를 붙이지 않는다. 생성 시 태깅은 ssm:AddTagsToResource를 추가로 평가하는데
  #       생성 직후 association은 태그가 없어 aws:ResourceTag로 좁힐 수 없고, 허용하면 다른 association에
  #       Project 태그를 붙여 조건을 우회할 수 있다. 그래서 태그 조건 없이 association/*에 허용한다.
  # 범위: 이 계정과 Region의 모든 association에 대한 Update·Delete·Describe
  # 보완 통제: UpdateAssociation의 문서는 접두사 문서로 제한, 작성자가 아닌 PR 승인, 보호 workflow, Environment 승인
  # 소유자: tkv00
  # 만료일: 2027-05-15
  # 추적: #393 D-8 SEC-X-01, §5.2 대안 B
  statement {
    sid    = "ManageAntivirusAssociation"
    effect = "Allow"
    actions = [
      "ssm:UpdateAssociation",
      "ssm:DeleteAssociation",
      "ssm:DescribeAssociation",
    ]
    resources = [
      local.test_server_antivirus_association_arn,
      local.test_server_antivirus_document_arn,
    ]
  }

  # aws_ssm_association은 tags를 지원해 provider가 refresh에서 태그를 읽을 수 있다. 읽기 action이라
  # 태그 쓰기 권한 없이도 조건 우회 경로가 되지 않는다. 불필요하면 첫 apply 뒤 제거한다.
  statement {
    sid       = "ListAntivirusAssociationTags"
    effect    = "Allow"
    actions   = ["ssm:ListTagsForResource"]
    resources = [local.test_server_antivirus_association_arn]
  }
}

resource "aws_iam_policy" "test_server_antivirus" {
  name   = "${var.project_prefix}-test-server-antivirus"
  policy = data.aws_iam_policy_document.test_server_antivirus.json
  tags   = var.tags
}

resource "aws_iam_role_policy_attachment" "infra_apply_test_server_antivirus" {
  role       = aws_iam_role.infra_apply.name
  policy_arn = aws_iam_policy.test_server_antivirus.arn
}

# --- test-server-deploy role -------------------------------------------------
# GitHub Actions가 #231 배포 workflow에서 ECR push와 EC2 SSM SendCommand를
# 수행할 때 assume한다(D-4, #240). infra-apply는 Terraform State·계정
# 전체 관리 권한을 가진 고권한 Role이라 애플리케이션 배포에 재사용하면
# 권한이 부당하게 넓어지고, infra-deployer는 사람의 MFA AssumeRole
# 전용이라 GitHub Actions OIDC로 assume할 수 없다(D-4 §4).

data "aws_iam_policy_document" "test_server_deploy_trust" {
  statement {
    effect  = "Allow"
    actions = ["sts:AssumeRoleWithWebIdentity"]

    principals {
      type        = "Federated"
      identifiers = [aws_iam_openid_connect_provider.github.arn]
    }

    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:aud"
      values   = ["sts.amazonaws.com"]
    }

    # 이 Role은 쓰기 권한(ECR push, SSM 명령 실행)을 가지므로 infra-plan과
    # 달리 저장소 전체를 허용하지 않는다. main 브랜치 push와 그 브랜치
    # 기준 workflow_dispatch만 assume할 수 있다(D-4 §4/§15, 사람 확정
    # 2026-09-17). 기존 sub 형식과 GitHub의 2026-07-15 신형식(org-id/
    # repo-id 포함) 둘 다 허용한다(#259).
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values = [
        "repo:${var.github_repository}:ref:refs/heads/main",
        "repo:${var.github_repository_with_id}:ref:refs/heads/main",
      ]
    }
  }
}

resource "aws_iam_role" "test_server_deploy" {
  name                 = "${var.project_prefix}-test-server-deploy"
  assume_role_policy   = data.aws_iam_policy_document.test_server_deploy_trust.json
  max_session_duration = 3600

  tags = var.tags
}

data "aws_iam_policy_document" "test_server_deploy_permissions" {
  # ECR 인증 토큰 발급은 리소스 수준으로 좁힐 수 없는 AWS 제약이다
  # (policy_sentry 확인, D-4 §5). 실제 push 권한은 아래 별도 statement가
  # 리포지토리 하나로 한정한다.
  statement {
    sid       = "EcrAuth"
    effect    = "Allow"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }

  statement {
    sid    = "EcrPush"
    effect = "Allow"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:InitiateLayerUpload",
      "ecr:UploadLayerPart",
      "ecr:CompleteLayerUpload",
      "ecr:PutImage",
      "ecr:BatchGetImage",
      "ecr:DescribeRepositories",
    ]
    resources = ["arn:aws:ecr:*:*:repository/${var.project_prefix}-*"]
  }

  # SendCommand는 대상 인스턴스와 실행할 문서 양쪽에 대한 리소스 수준
  # 권한이 모두 필요하다(policy_sentry 확인, D-4 §5). 인스턴스는 이
  # 프로젝트 태그로, 문서는 AWS 관리형 AWS-RunShellScript 하나로
  # 한정한다.
  statement {
    sid       = "SendCommandToTestServerInstance"
    effect    = "Allow"
    actions   = ["ssm:SendCommand"]
    resources = ["arn:aws:ec2:*:*:instance/*"]

    condition {
      test     = "StringLike"
      variable = "aws:ResourceTag/Project"
      values   = ["qello"]
    }
  }

  statement {
    sid       = "SendCommandRunShellScriptDocument"
    effect    = "Allow"
    actions   = ["ssm:SendCommand"]
    resources = ["arn:aws:ssm:*::document/AWS-RunShellScript"]
  }

  # GetCommandInvocation/ListCommandInvocations는 리소스 수준 권한을
  # 지원하지 않는 AWS 제약이다(policy_sentry 확인, D-4 §5 SEC-2).
  statement {
    sid    = "ReadCommandResults"
    effect = "Allow"
    actions = [
      "ssm:GetCommandInvocation",
      "ssm:ListCommandInvocations",
    ]
    resources = ["*"]
  }
}

resource "aws_iam_role_policy" "test_server_deploy" {
  name   = "${var.project_prefix}-test-server-deploy-permissions"
  role   = aws_iam_role.test_server_deploy.id
  policy = data.aws_iam_policy_document.test_server_deploy_permissions.json
}
