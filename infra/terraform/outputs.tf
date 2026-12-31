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

output "ecr_registry" {
  description = "ECR 레지스트리 주소 (GitHub Secret ECR_REGISTRY에 등록, 레포에 커밋 금지)"
  value       = split("/", aws_ecr_repository.app.repository_url)[0]
}

output "ecr_repository_name" {
  description = "ECR 저장소 이름"
  value       = aws_ecr_repository.app.name
}

output "github_actions_role_arn" {
  description = "GitHub Actions가 ECR에 올릴 때 쓰는 역할 (GitHub Secret AWS_ROLE_ARN에 등록)"
  value       = aws_iam_role.github_push.arn
}

output "uploads_bucket_name" {
  description = "개발 환경 파일 업로드용 S3 버킷 이름"
  value       = aws_s3_bucket.uploads.bucket
}
