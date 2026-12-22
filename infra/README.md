# 🏗️ Infra (Terraform)

운영 서버를 Terraform 코드로 관리합니다. 콘솔에서 손으로 만들지 않고, 이 폴더의 코드를 고친 뒤 `plan`으로 확인하고 `apply`로 반영합니다.

> 인프라 변경(`apply`, `destroy`)은 인프라 담당자만 실행합니다. 팀원은 코드 리뷰만 하면 됩니다.

## 📦 구성

| 리소스 | 내용 |
| --- | --- |
| EC2 | `t3.micro`, Ubuntu 24.04 LTS, 디스크 gp3 20GB (암호화), CPU 크레딧 `standard` |
| Elastic IP | 고정 공인 IP (서버를 재시작해도 유지) |
| Security Group | SSH(22): `ssh_allowed_cidrs`에 지정한 범위 / HTTP(80)·HTTPS(443): 전체 |
| RDS | PostgreSQL 18, `db.t4g.micro`, gp3 20GB (암호화), 단일 AZ, 외부 접속 불가 |
| RDS Security Group | PostgreSQL(5432): 앱 서버(EC2) 보안 그룹에서만 허용 |
| Key Pair | SSH 공개키만 등록 (개인키는 각자 로컬에만 보관) |

- 리전: `ap-southeast-2` (시드니). AWS 계정(프로젝트)이 시드니 리전으로 제한되어 있습니다.
- CPU 크레딧 `standard`: 크레딧을 다 쓰면 느려질 뿐 추가 요금이 나오지 않습니다.
- 서버 최초 부팅 시 `user_data.sh`가 실행됩니다: 시간대(Asia/Seoul), 스왑 2GB, Docker + Compose, 자동 보안 업데이트, fail2ban, 비밀번호·root SSH 로그인 차단.

## 📁 파일

| 파일 | 설명 |
| --- | --- |
| `terraform/versions.tf` | Terraform·AWS provider 버전, 리전, 공통 태그 |
| `terraform/variables.tf` | 입력 변수 (리전, 인스턴스 사양, SSH 허용 IP 등) |
| `terraform/main.tf` | EC2, 보안 그룹, Key Pair, Elastic IP |
| `terraform/rds.tf` | RDS PostgreSQL, DB 서브넷 그룹, DB 보안 그룹 |
| `terraform/alerts.tf` | 이메일 알림(SNS), DB CPU 알람 |
| `terraform/outputs.tf` | 서버 IP, SSH 접속 명령, DB 주소, DB 비밀번호 Secret ARN |
| `terraform/user_data.sh` | 서버 초기 설정 스크립트 |
| `terraform/terraform.tfvars.example` | 변수 예시 (복사해서 `terraform.tfvars`로 사용) |
| `terraform/.terraform.lock.hcl` | provider 버전 고정 파일 (커밋 대상) |

## 🔒 절대 커밋하면 안 되는 파일

모두 `.gitignore`에 등록되어 있지만, 커밋 전에 `git status`로 한 번 더 확인하세요.

- `terraform.tfvars` : 내 IP 등 개인 설정
- `*.tfstate`, `*.tfstate.*` : 실제 인프라 상태 (리소스 정보가 담김)
- `.terraform/`, `tfplan` : 로컬 캐시, plan 결과
- `*.pem`, `*.key`, `id_ed25519*` : SSH 개인키
- AWS 액세스 키 (`~/.aws/credentials`, `*accessKeys*.csv`)

## 🚀 사용 방법

사전 준비: Terraform, AWS CLI 설치 후 `aws configure`로 액세스 키 등록 (키는 `~/.aws`에만 저장)

```bash
cd infra/terraform

# 1. 변수 파일 준비 (최초 1회)
cp terraform.tfvars.example terraform.tfvars
# terraform.tfvars에서 ssh_allowed_cidrs를 내 IP로 수정
# 내 IP 확인: curl -s https://checkip.amazonaws.com

# 2. 초기화 (최초 1회, provider 다운로드)
terraform init

# 3. 변경 사항 미리 보기 (아무것도 만들지 않음)
terraform plan -out=tfplan

# 4. 실제 반영 (plan 결과를 확인한 뒤에만)
terraform apply tfplan

# 서버 IP와 SSH 명령 확인
terraform output
```

### SSH 접속

```bash
ssh -i ~/.ssh/aepisode-ec2 ubuntu@<public_ip>
```

- 개인키 파일 권한은 `chmod 600 ~/.ssh/aepisode-ec2`
- SSH 허용 범위를 바꾸려면 `terraform.tfvars`의 `ssh_allowed_cidrs`를 고치고 `plan` → `apply`

## 🐘 RDS (PostgreSQL)

- 하나의 RDS 인스턴스 안에서 DB를 `aepisode_prod`(운영), `aepisode_dev`(개발)로 나눠 씁니다.
- 외부에서는 접속할 수 없고, **앱 서버(EC2) 안에서만** 접속됩니다.
- 앱 서버와 같은 가용 영역에 두어 AZ 간 데이터 전송 요금이 나오지 않습니다.
- 마스터 비밀번호는 **AWS Secrets Manager**가 만들고 보관합니다. 코드와 tfstate에는 남지 않습니다.

### 비밀번호 확인 (인프라 담당자 맥에서만)

```bash
cd infra/terraform
aws secretsmanager get-secret-value \
  --secret-id "$(terraform output -raw db_master_secret_arn)" \
  --query SecretString --output text
```

- 출력된 비밀번호는 GitHub, 노션, 단톡방에 절대 올리지 않습니다. 운영 환경 변수에는 GitHub Secrets 등으로만 넣습니다.
- 비밀번호는 AWS가 주기적으로 자동 교체할 수 있으므로, 쓸 때마다 위 명령으로 확인합니다.

### EC2에서 접속

```bash
# EC2 접속 후 (psql은 Docker 이미지로 실행, 별도 설치 불필요)
docker run --rm -it postgres:18 psql -h <db_endpoint> -U aepisode -d aepisode_prod
```

### 개발용 DB 만들기 (최초 1회)

```sql
CREATE DATABASE aepisode_dev;
```

### CPU 알림

RDS의 t4g 사양은 CPU 크레딧을 다 쓰면 초과분이 과금되고, 이 동작은 끌 수 없습니다. 성능은 제한하지 않고 이메일로 알리기만 합니다.

- DB CPU가 1시간 동안 평균 80% 이상이면 알림
- CPU 초과 크레딧 요금이 조금이라도 발생하면 알림
- 알림 이메일은 `terraform.tfvars`의 `alert_email`에만 적습니다(커밋 금지).
- 최초 `apply` 후 받은 메일함의 **Confirm subscription**을 눌러야 알림이 옵니다.

### 삭제 보호

- RDS는 `deletion_protection = true`로 실수 삭제를 막습니다.
- 정말 삭제하려면 `rds.tf`에서 `false`로 바꿔 `apply`한 뒤 `destroy`합니다. 삭제 시 최종 스냅샷(`aepisode-db-final`)이 남고, 필요 없으면 콘솔에서 지웁니다(보관 중에는 저장 요금 발생).

### 전부 삭제 (주의)

```bash
terraform destroy
```

서버와 디스크가 모두 삭제되며 되돌릴 수 없습니다.

## 🔑 키가 노출됐다면

- **AWS 액세스 키**: IAM → 사용자 → 보안 자격 증명에서 해당 키를 즉시 **비활성화 → 삭제**하고 새로 발급 → `aws configure`로 다시 등록
- **SSH 키**: 새 키를 만들고(`ssh-keygen -t ed25519 -f ~/.ssh/aepisode-ec2-new`), `public_key_path`를 바꾼 뒤 `plan` → `apply`. 서버의 `~/.ssh/authorized_keys`에서 옛 공개키를 지웁니다.

## 📝 참고

- state 파일은 현재 인프라 담당자의 로컬에만 있습니다. 여러 명이 `apply`해야 하는 시점이 오면 S3 원격 state로 옮깁니다.
- AMI·user_data가 바뀌어도 서버가 재생성되지 않도록 `ignore_changes`를 걸어 두었습니다.
