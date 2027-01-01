locals {
  queue_environments = toset(["dev", "prod"])

  # 대본은 생성 제한 시간 10분에 저장·삭제 여유를 더하고, 동화는 그림·음성 실험 기준으로 시작한다.
  queue_visibility_seconds = merge(
    { for env in local.queue_environments : "${env}-script-generation" => 660 },
    { for env in local.queue_environments : "${env}-story-production" => 600 }
  )
}

# 원본 큐에서 대기한 시간도 보관 기간에 포함되므로 DLQ는 더 오래 보관한다.
resource "aws_sqs_queue" "dlq" {
  for_each = local.queue_visibility_seconds

  name                      = "${var.project}-${each.key}-dlq"
  message_retention_seconds = 1209600 # 14일
  sqs_managed_sse_enabled   = true
}

resource "aws_sqs_queue" "jobs" {
  for_each = local.queue_visibility_seconds

  name                       = "${var.project}-${each.key}"
  message_retention_seconds  = 345600 # 4일
  sqs_managed_sse_enabled    = true
  visibility_timeout_seconds = each.value

  # 개별 그림·음성의 생성 시도와 별개로 SQS 메시지 수신 횟수를 제한한다.
  redrive_policy = jsonencode({
    deadLetterTargetArn = aws_sqs_queue.dlq[each.key].arn
    maxReceiveCount     = 3
  })
}

# 각 DLQ는 같은 환경, 같은 작업의 원본 큐에서만 실패 메시지를 받는다.
resource "aws_sqs_queue_redrive_allow_policy" "dlq" {
  for_each = local.queue_visibility_seconds

  queue_url = aws_sqs_queue.dlq[each.key].url
  redrive_allow_policy = jsonencode({
    redrivePermission = "byQueue"
    sourceQueueArns   = [aws_sqs_queue.jobs[each.key].arn]
  })
}

# DLQ 이동은 SQS가 처리하므로 앱에는 원본 큐 접근 권한만 부여한다.
resource "aws_iam_role_policy" "app_server_sqs" {
  name = "${var.project}-sqs-jobs"
  role = aws_iam_role.app_server.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Sid    = "ProcessJobMessages"
      Effect = "Allow"
      Action = [
        "sqs:SendMessage",
        "sqs:ReceiveMessage",
        "sqs:DeleteMessage",
        "sqs:GetQueueUrl",
        "sqs:GetQueueAttributes",
      ]
      Resource = [for queue in aws_sqs_queue.jobs : queue.arn]
    }]
  })
}
