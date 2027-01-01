# 기본 VPC 사용 (초기 단계: 비용과 복잡도를 줄이기 위해)
data "aws_vpc" "default" {
  default = true
}

# Ubuntu 24.04 LTS (amd64) 최신 공식 이미지
data "aws_ami" "ubuntu" {
  most_recent = true
  owners      = ["099720109477"] # Canonical

  filter {
    name   = "name"
    values = ["ubuntu/images/hvm-ssd-gp3/ubuntu-noble-24.04-amd64-server-*"]
  }

  filter {
    name   = "virtualization-type"
    values = ["hvm"]
  }
}

# SSH 공개키 등록 (개인키는 로컬에만 존재, state에도 저장되지 않음)
resource "aws_key_pair" "this" {
  key_name   = "${var.project}-ec2"
  public_key = file(pathexpand(var.public_key_path))
}

resource "aws_security_group" "app" {
  name        = "${var.project}-app-sg"
  description = "aepisode app server"
  vpc_id      = data.aws_vpc.default.id

  tags = {
    Name = "${var.project}-app-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "ssh" {
  for_each = toset(var.ssh_allowed_cidrs)

  security_group_id = aws_security_group.app.id
  description       = "SSH"
  cidr_ipv4         = each.value
  ip_protocol       = "tcp"
  from_port         = 22
  to_port           = 22
}

resource "aws_vpc_security_group_ingress_rule" "http" {
  security_group_id = aws_security_group.app.id
  description       = "HTTP"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 80
  to_port           = 80
}

resource "aws_vpc_security_group_ingress_rule" "https" {
  security_group_id = aws_security_group.app.id
  description       = "HTTPS"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "tcp"
  from_port         = 443
  to_port           = 443
}

resource "aws_vpc_security_group_egress_rule" "all" {
  security_group_id = aws_security_group.app.id
  description       = "All outbound"
  cidr_ipv4         = "0.0.0.0/0"
  ip_protocol       = "-1"
}

resource "aws_instance" "app" {
  ami                    = data.aws_ami.ubuntu.id
  instance_type          = var.instance_type
  key_name               = aws_key_pair.this.key_name
  vpc_security_group_ids = [aws_security_group.app.id]
  user_data              = file("${path.module}/user_data.sh")
  # ECR에서 이미지를 받기 위한 역할 (ecr.tf). 실행 중인 서버에 재시작 없이 붙는다
  iam_instance_profile = aws_iam_instance_profile.app_server.name

  # IMDSv2 강제 (메타데이터 탈취 공격 방지)
  # 앱 컨테이너가 IMDSv2 응답을 받을 수 있도록 홉 제한을 2로 설정한다.
  # 컨테이너의 IPv4 메타데이터 접근은 호스트 방화벽에서 br-aep-dev 경로로 제한한다.
  metadata_options {
    http_endpoint               = "enabled"
    http_tokens                 = "required"
    http_put_response_hop_limit = 2
  }

  # CPU 크레딧을 다 쓰면 느려질 뿐, 초과 요금은 나오지 않도록 (기본값 unlimited는 초과분 과금)
  credit_specification {
    cpu_credits = "standard"
  }

  root_block_device {
    volume_type           = "gp3"
    volume_size           = var.root_volume_size
    encrypted             = true
    delete_on_termination = true
  }

  tags = {
    Name = "${var.project}-app"
  }

  lifecycle {
    # 새 Ubuntu 이미지가 나와도 서버가 재생성되지 않도록
    ignore_changes = [ami, user_data]
  }
}

# 고정 공인 IP (서버를 재시작해도 IP 유지)
resource "aws_eip" "app" {
  domain   = "vpc"
  instance = aws_instance.app.id

  tags = {
    Name = "${var.project}-app-eip"
  }
}
