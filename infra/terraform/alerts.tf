# 알림 전용 이메일 채널 (SNS). 이메일 알림은 월 1,000건까지 무료
resource "aws_sns_topic" "alerts" {
  name = "${var.project}-alerts"
}

# 생성 후 받은 메일함의 "Confirm subscription"을 눌러야 알림이 옴
resource "aws_sns_topic_subscription" "alerts_email" {
  topic_arn = aws_sns_topic.alerts.arn
  protocol  = "email"
  endpoint  = var.alert_email
}

# DB CPU가 1시간 내내 높으면 알림 (성능을 제한하지 않고 알리기만 함)
resource "aws_cloudwatch_metric_alarm" "db_cpu_high" {
  alarm_name          = "${var.project}-db-cpu-high"
  alarm_description   = "RDS CPU 사용률이 1시간 동안 평균 80% 이상"
  namespace           = "AWS/RDS"
  metric_name         = "CPUUtilization"
  dimensions          = { DBInstanceIdentifier = aws_db_instance.this.identifier }
  statistic           = "Average"
  period              = 300
  evaluation_periods  = 12
  threshold           = 80
  comparison_operator = "GreaterThanOrEqualToThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alerts.arn]
  ok_actions          = [aws_sns_topic.alerts.arn]
}

# CPU 초과 크레딧 요금이 조금이라도 발생하면 알림
resource "aws_cloudwatch_metric_alarm" "db_cpu_surplus_charged" {
  alarm_name          = "${var.project}-db-cpu-surplus-charged"
  alarm_description   = "RDS CPU 초과 크레딧 과금 발생"
  namespace           = "AWS/RDS"
  metric_name         = "CPUSurplusCreditsCharged"
  dimensions          = { DBInstanceIdentifier = aws_db_instance.this.identifier }
  statistic           = "Maximum"
  period              = 300
  evaluation_periods  = 1
  threshold           = 0
  comparison_operator = "GreaterThanThreshold"
  treat_missing_data  = "notBreaching"
  alarm_actions       = [aws_sns_topic.alerts.arn]
}
