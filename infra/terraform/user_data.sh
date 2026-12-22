#!/bin/bash
# EC2 최초 부팅 시 1회 실행되는 초기 설정 스크립트
set -euxo pipefail
export DEBIAN_FRONTEND=noninteractive

# 1. 시간대
timedatectl set-timezone Asia/Seoul

# 2. 스왑 2GB (t3.micro 메모리 1GB 보완)
if [ ! -f /swapfile ]; then
  fallocate -l 2G /swapfile
  chmod 600 /swapfile
  mkswap /swapfile
  swapon /swapfile
  echo '/swapfile none swap sw 0 0' >> /etc/fstab
fi
echo 'vm.swappiness=10' > /etc/sysctl.d/99-swap.conf
sysctl --system

# 3. 패키지 업데이트 + 보안 자동 업데이트 + fail2ban
apt-get update -y
apt-get upgrade -y
apt-get install -y ca-certificates curl gnupg unattended-upgrades fail2ban
systemctl enable --now fail2ban

# 4. Docker Engine + Compose 플러그인 (Docker 공식 저장소)
install -m 0755 -d /etc/apt/keyrings
curl -fsSL https://download.docker.com/linux/ubuntu/gpg -o /etc/apt/keyrings/docker.asc
chmod a+r /etc/apt/keyrings/docker.asc
echo "deb [arch=$(dpkg --print-architecture) signed-by=/etc/apt/keyrings/docker.asc] https://download.docker.com/linux/ubuntu $(. /etc/os-release && echo "$VERSION_CODENAME") stable" \
  > /etc/apt/sources.list.d/docker.list
apt-get update -y
apt-get install -y docker-ce docker-ce-cli containerd.io docker-buildx-plugin docker-compose-plugin
# ECR 로그인 도우미: 서버의 인스턴스 역할로 그때그때 ECR 로그인 (비밀번호를 저장하지 않음)
apt-get install -y amazon-ecr-credential-helper
systemctl enable --now docker
usermod -aG docker ubuntu

# 5. SSH 보안: 비밀번호 로그인·root 로그인 차단 (키 로그인만 허용)
cat > /etc/ssh/sshd_config.d/99-hardening.conf <<'SSHD'
PasswordAuthentication no
KbdInteractiveAuthentication no
PermitRootLogin no
SSHD
systemctl restart ssh
