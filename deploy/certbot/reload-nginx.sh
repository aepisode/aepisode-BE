#!/usr/bin/env bash
# certbot이 인증서를 새로 받거나 갱신한 뒤 실행하는 훅 (certbot이 root로 실행)
# 서버에 한 번 설치 (README 참고):
#   sudo install -D -m 755 -o root -g root certbot/reload-nginx.sh /etc/letsencrypt/renewal-hooks/deploy/aepisode-reload-nginx.sh
# 배포 폴더의 파일이 root 소유가 되지 않게, 배포 사용자로 https.sh를 실행한다
set -euo pipefail
DEPLOY_DIR="${DEPLOY_DIR:-/home/ubuntu/aepisode/deploy}"
DEPLOY_USER="${DEPLOY_USER:-ubuntu}"
exec runuser -u "$DEPLOY_USER" -- "$DEPLOY_DIR/https.sh"
