# 기본 VPC의 서브넷 (RDS 서브넷 그룹용)
data "aws_subnets" "default" {
  filter {
    name   = "vpc-id"
    values = [data.aws_vpc.default.id]
  }
}

resource "aws_db_subnet_group" "this" {
  name       = "${var.project}-db-subnet"
  subnet_ids = data.aws_subnets.default.ids

  tags = {
    Name = "${var.project}-db-subnet"
  }
}

# RDS 전용 보안 그룹: 앱 서버(EC2)에서만 5432 접속 허용
resource "aws_security_group" "db" {
  name        = "${var.project}-db-sg"
  description = "aepisode RDS PostgreSQL"
  vpc_id      = data.aws_vpc.default.id

  tags = {
    Name = "${var.project}-db-sg"
  }
}

resource "aws_vpc_security_group_ingress_rule" "db_from_app" {
  security_group_id            = aws_security_group.db.id
  description                  = "PostgreSQL from app server"
  referenced_security_group_id = aws_security_group.app.id
  ip_protocol                  = "tcp"
  from_port                    = 5432
  to_port                      = 5432
}

resource "aws_db_instance" "this" {
  identifier     = "${var.project}-db"
  engine         = "postgres"
  engine_version = var.db_engine_version
  instance_class = var.db_instance_class

  # 앱 서버와 같은 가용 영역에 두어 AZ 간 데이터 전송 요금을 피함
  availability_zone = aws_instance.app.availability_zone
  multi_az          = false

  # 스토리지: gp3 최소 용량, 자동 증가 없음 (max_allocated_storage 미설정)
  allocated_storage = var.db_allocated_storage
  storage_type      = "gp3"
  storage_encrypted = true

  # 최초 DB는 운영용. 개발용 aepisode_dev는 EC2에서 psql로 생성
  db_name  = "aepisode_prod"
  username = "aepisode"

  # 비밀번호는 AWS Secrets Manager가 생성·보관 (코드와 tfstate에 남지 않음)
  manage_master_user_password = true

  db_subnet_group_name   = aws_db_subnet_group.this.name
  vpc_security_group_ids = [aws_security_group.db.id]
  publicly_accessible    = false

  # 비용 최소화: 부가 기능 모두 끔
  backup_retention_period         = 1
  performance_insights_enabled    = false
  monitoring_interval             = 0
  enabled_cloudwatch_logs_exports = []

  # 표준 지원 종료(2031-02) 후 유료 연장 지원으로 자동 전환되지 않도록
  engine_lifecycle_support = "open-source-rds-extended-support-disabled"

  auto_minor_version_upgrade = true
  apply_immediately          = false

  # 실수로 지우지 않도록 보호. 삭제 시에는 먼저 false로 바꾸고 apply
  deletion_protection       = true
  skip_final_snapshot       = false
  final_snapshot_identifier = "${var.project}-db-final"

  tags = {
    Name = "${var.project}-db"
  }
}
