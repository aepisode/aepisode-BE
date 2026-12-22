# 앱 이미지 저장소(ECR)와 접근 권한
# - GitHub Actions: OIDC로 배포할 때만 잠깐 AWS 권한을 받아 이미지를 올린다 (오래 가는 AWS 키 없음)
# - EC2: 인스턴스 역할로 이 저장소에서 이미지를 받기만 한다 (서버에 비밀값 없음)

locals {
  ecr_repository_name = "${var.project}-be"
  # GitHub OIDC 토큰의 sub. 이 레포는 이름이 바뀌어도 변하지 않는 형식(소유자·레포 ID 포함)을 쓴다
  # 확인: gh api repos/aepisode/aepisode-BE/actions/oidc/customization/sub → sub_claim_prefix
  github_oidc_subjects = [for b in var.deploy_branches : "${var.github_oidc_sub_prefix}:ref:refs/heads/${b}"]
}

resource "aws_ecr_repository" "app" {
  name = local.ecr_repository_name
  # 같은 태그를 덮어쓰지 못하게 한다 (커밋별 태그가 항상 같은 이미지를 가리킴)
  image_tag_mutability = "IMMUTABLE"

  # 기본 스캔(무료): 올릴 때마다 OS 패키지 취약점 검사
  image_scanning_configuration {
    scan_on_push = true
  }

  # AWS 관리 키로 암호화 (KMS 요금 없음)
  encryption_configuration {
    encryption_type = "AES256"
  }
}

# 저장 용량(요금)을 줄이기 위해 오래된 이미지 자동 삭제
# dev와 prod 태그를 따로 세서, dev 배포가 잦아도 prod 이미지는 지워지지 않는다
resource "aws_ecr_lifecycle_policy" "app" {
  repository = aws_ecr_repository.app.name
  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "태그 없는 이미지는 1일 뒤 삭제"
        selection = {
          tagStatus   = "untagged"
          countType   = "sinceImagePushed"
          countUnit   = "days"
          countNumber = 1
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 2
        description  = "dev 이미지는 최근 ${var.ecr_keep_dev_images}개만 보관"
        selection = {
          tagStatus     = "tagged"
          tagPrefixList = ["dev-"]
          countType     = "imageCountMoreThan"
          countNumber   = var.ecr_keep_dev_images
        }
        action = { type = "expire" }
      },
      {
        rulePriority = 3
        description  = "prod 이미지는 최근 ${var.ecr_keep_prod_images}개만 보관"
        selection = {
          tagStatus     = "tagged"
          tagPrefixList = ["prod-"]
          countType     = "imageCountMoreThan"
          countNumber   = var.ecr_keep_prod_images
        }
        action = { type = "expire" }
      },
    ]
  })
}

# ── GitHub Actions → ECR (이미지 올리기) ─────────────────

resource "aws_iam_openid_connect_provider" "github" {
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

data "aws_iam_policy_document" "github_push_assume" {
  statement {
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
    # develop·main 브랜치 push로 실행된 job만 허용 (PR, 다른 브랜치, 포크, environment가 있는 job은 제외)
    condition {
      test     = "StringEquals"
      variable = "token.actions.githubusercontent.com:sub"
      values   = local.github_oidc_subjects
    }
  }
}

resource "aws_iam_role" "github_push" {
  name                 = "${var.project}-github-ecr-push"
  description          = "GitHub Actions (develop, main) pushes app images to ECR"
  assume_role_policy   = data.aws_iam_policy_document.github_push_assume.json
  max_session_duration = 3600
}

data "aws_iam_policy_document" "github_push" {
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }
  statement {
    sid = "PushToAppRepository"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:InitiateLayerUpload",
      "ecr:UploadLayerPart",
      "ecr:CompleteLayerUpload",
      "ecr:PutImage",
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer",
      "ecr:DescribeImages",
    ]
    resources = [aws_ecr_repository.app.arn]
  }
}

resource "aws_iam_role_policy" "github_push" {
  name   = "ecr-push"
  role   = aws_iam_role.github_push.id
  policy = data.aws_iam_policy_document.github_push.json
}

# ── EC2 → ECR (이미지 받기) ──────────────────────────────

data "aws_iam_policy_document" "ec2_assume" {
  statement {
    actions = ["sts:AssumeRole"]
    principals {
      type        = "Service"
      identifiers = ["ec2.amazonaws.com"]
    }
  }
}

resource "aws_iam_role" "app_server" {
  name               = "${var.project}-app-server"
  description        = "App server (EC2) pulls app images from ECR"
  assume_role_policy = data.aws_iam_policy_document.ec2_assume.json
}

data "aws_iam_policy_document" "app_server_pull" {
  statement {
    sid       = "EcrLogin"
    actions   = ["ecr:GetAuthorizationToken"]
    resources = ["*"]
  }
  statement {
    sid = "PullFromAppRepository"
    actions = [
      "ecr:BatchCheckLayerAvailability",
      "ecr:BatchGetImage",
      "ecr:GetDownloadUrlForLayer",
    ]
    resources = [aws_ecr_repository.app.arn]
  }
}

resource "aws_iam_role_policy" "app_server_pull" {
  name   = "ecr-pull"
  role   = aws_iam_role.app_server.id
  policy = data.aws_iam_policy_document.app_server_pull.json
}

resource "aws_iam_instance_profile" "app_server" {
  name = "${var.project}-app-server"
  role = aws_iam_role.app_server.name
}
