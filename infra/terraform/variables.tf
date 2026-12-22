variable "project" {
  description = "리소스 이름과 태그에 붙는 프로젝트 이름"
  type        = string
  default     = "aepisode"
}

variable "region" {
  description = "AWS 리전 (계정 프로젝트가 시드니로 제한됨)"
  type        = string
  default     = "ap-southeast-2"
}

variable "instance_type" {
  description = "EC2 인스턴스 사양"
  type        = string
  default     = "t3.micro"
}

variable "root_volume_size" {
  description = "루트 디스크 크기(GB)"
  type        = number
  default     = 20
}

variable "public_key_path" {
  description = "EC2에 등록할 SSH 공개키(.pub) 경로. 개인키는 절대 지정하지 않는다."
  type        = string
}

variable "ssh_allowed_cidrs" {
  description = "SSH(22) 접속을 허용할 IP 대역 목록 (예: [\"1.2.3.4/32\"])"
  type        = list(string)

  validation {
    condition     = length(var.ssh_allowed_cidrs) > 0 && alltrue([for c in var.ssh_allowed_cidrs : can(cidrhost(c, 0))])
    error_message = "ssh_allowed_cidrs에는 올바른 CIDR(예: 1.2.3.4/32)을 하나 이상 넣어야 합니다."
  }
}

variable "db_engine_version" {
  description = "RDS PostgreSQL 메이저 버전 (마이너 버전은 자동 업그레이드)"
  type        = string
  default     = "18"
}

variable "db_instance_class" {
  description = "RDS 인스턴스 사양"
  type        = string
  default     = "db.t4g.micro"
}

variable "db_allocated_storage" {
  description = "RDS 스토리지 크기(GB), 자동 증가 없음"
  type        = number
  default     = 20
}

variable "alert_email" {
  description = "CloudWatch 알람을 받을 이메일 (terraform.tfvars에만 작성, 커밋 금지)"
  type        = string
}
