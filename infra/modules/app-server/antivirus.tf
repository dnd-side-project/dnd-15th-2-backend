# D-8(#393): 위치정보시스템 서버 백신. ClamAV 1.4 설치·시그니처 갱신·일일 검사를 SSM 문서가
# 호스트에 적용하고, State Manager association이 이 인스턴스에 매일 다시 적용한다.
# user_data는 ignore_changes 대상이라 기존 인스턴스에 다시 실행되지 않아 이 경로를 쓴다.

locals {
  # SSM은 빈 문자열 원소가 있는 runCommand를 거부할 수 있어 빈 줄을 제거한다.
  # configure.sh는 빈 줄 없이 작성하며 heredoc 본문도 같은 규칙을 따른다.
  antivirus_script_lines = compact(split("\n", file("${path.module}/antivirus/configure.sh")))
}

resource "aws_ssm_document" "antivirus" {
  count = var.enable_antivirus ? 1 : 0

  name            = "${var.project_prefix}-${var.name}-antivirus"
  document_type   = "Command"
  document_format = "JSON"

  # 입력 파라미터를 두지 않는다. 문서는 root로 실행되므로 실행 시점에 바뀌는 입력을 받지 않는다.
  content = jsonencode({
    schemaVersion = "2.2"
    description   = "ClamAV 1.4 install, update and daily scan for the location information server (D-8)."
    mainSteps = [
      {
        action = "aws:runShellScript"
        name   = "configureAntivirus"
        inputs = {
          timeoutSeconds = "3600"
          runCommand     = local.antivirus_script_lines
        }
      }
    ]
  })

  tags = var.tags
}

# SECURITY-EXCEPTION
# 이유: State Manager는 targets로 고른 인스턴스를 IAM 요청 리소스로 평가하지 않는다. 그래서 apply 역할에
#       인스턴스 태그 조건을 걸어도 association 대상은 제한되지 않는다(D-8 §5.2 SEC-R-01).
# 범위: 이 association의 대상과, bootstrap 정책이 association/*에 주는 Update·Delete·Describe 권한
# 보완 통제: targets를 이 모듈 안에서 인스턴스 ID 하나로 고정하고 변수로 노출하지 않는다.
#            작성자가 아닌 사람의 PR 승인, 보호 workflow와 plan 해시 대조, Environment 승인
# 소유자: tkv00
# 만료일: 2027-05-15
# 추적: #393 D-8 SEC-X-01
resource "aws_ssm_association" "antivirus" {
  count = var.enable_antivirus ? 1 : 0

  name             = aws_ssm_document.antivirus[0].name
  association_name = "${var.project_prefix}-${var.name}-antivirus"
  # 콘솔에서 문서를 고쳐도 Terraform이 만든 버전만 실행한다(SEC-X-02).
  document_version = aws_ssm_document.antivirus[0].latest_version

  targets {
    key    = "InstanceIds"
    values = [aws_instance.this.id]
  }

  # 06:00 KST. State Manager cron을 UTC로 해석한다고 가정한 값이며 D-8 §1에서 ASSUMED로 남아 있다.
  # apply 후 첫 정기 실행 시각이 06:00 KST와 다르면 이 표현식을 고친다.
  schedule_expression = "cron(0 21 * * ? *)"
  # false: 생성·변경 직후 한 번 실행하고 이후 일정마다 다시 실행한다.
  apply_only_at_cron_interval = false

  max_concurrency = "1"
  max_errors      = "0"
  # 판정 실패(exit 1)가 콘솔 규정 준수 항목에서 눈에 띄도록 HIGH로 둔다.
  compliance_severity = "HIGH"

  # association에는 태그를 붙이지 않는다. 생성 시 태깅은 ssm:AddTagsToResource를 추가로 평가해
  # 태그 조건 우회 경로를 열기 때문이다(D-8 §5.2 대안 B).
}
