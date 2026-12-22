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
