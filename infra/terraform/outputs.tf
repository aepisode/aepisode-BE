output "instance_id" {
  description = "EC2 인스턴스 ID"
  value       = aws_instance.app.id
}

output "public_ip" {
  description = "서버 고정 공인 IP (Elastic IP)"
  value       = aws_eip.app.public_ip
}

output "ssh_command" {
  description = "SSH 접속 명령 (개인키 경로는 각자 환경에 맞게)"
  value       = "ssh -i ~/.ssh/${var.project}-ec2 ubuntu@${aws_eip.app.public_ip}"
}

output "db_endpoint" {
  description = "RDS 접속 주소 (EC2 안에서만 접속 가능)"
  value       = aws_db_instance.this.address
}

output "db_master_secret_arn" {
  description = "RDS 마스터 비밀번호가 저장된 Secrets Manager ARN (값이 아니라 위치)"
  value       = aws_db_instance.this.master_user_secret[0].secret_arn
}
