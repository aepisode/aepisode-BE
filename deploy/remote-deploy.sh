#!/usr/bin/env bash
# GitHub Actions에서 실행: 배포 파일을 서버로 복사하고 서버의 deploy.sh를 실행한다
# 필요한 환경 변수: DEPLOY_HOST, DEPLOY_SSH_KEY, DEPLOY_KNOWN_HOSTS, IMAGE(ECR 이미지 주소, 태그 제외)
set -euo pipefail

TARGET="$1"
TAG="$2"
: "${DEPLOY_HOST:?}" "${DEPLOY_SSH_KEY:?}" "${DEPLOY_KNOWN_HOSTS:?}" "${IMAGE:?}"
# 원격 명령에 들어가는 값이라 형식을 확인한다
[[ "$IMAGE" =~ ^[a-z0-9.-]+(:[0-9]+)?/[a-z0-9._/-]+$ ]] || { echo "IMAGE 형식이 올바르지 않습니다." >&2; exit 1; }
[[ "$TAG" =~ ^(dev|prod)-[0-9a-f]{12}$ ]] || { echo "TAG 형식이 올바르지 않습니다: $TAG" >&2; exit 1; }

cd "$(dirname "$0")"

SSH_DIR="$(mktemp -d)"
trap 'rm -rf "$SSH_DIR"' EXIT
printf '%s\n' "$DEPLOY_SSH_KEY" > "$SSH_DIR/key"
printf '%s\n' "$DEPLOY_KNOWN_HOSTS" > "$SSH_DIR/known_hosts"
chmod 600 "$SSH_DIR/key"

# 서버 호스트 키를 고정해서 확인 (모르는 서버면 접속하지 않음)
SSH_OPTS=(-i "$SSH_DIR/key" -o StrictHostKeyChecking=yes -o UserKnownHostsFile="$SSH_DIR/known_hosts" -o BatchMode=yes)
REMOTE="ubuntu@$DEPLOY_HOST"
REMOTE_DIR="aepisode/deploy"

ssh "${SSH_OPTS[@]}" "$REMOTE" "mkdir -p $REMOTE_DIR/nginx/conf.d/upstream $REMOTE_DIR/env $REMOTE_DIR/certbot $REMOTE_DIR/.incoming/nginx"

# 서버에만 있는 env/*.env, upstream/prod.inc 는 덮어쓰지 않는다
scp "${SSH_OPTS[@]}" docker-compose.yml deploy.sh https.sh "$REMOTE:$REMOTE_DIR/"
# certbot 갱신 훅 원본 (서버에서 한 번 설치, README 참고)
scp "${SSH_OPTS[@]}" certbot/reload-nginx.sh "$REMOTE:$REMOTE_DIR/certbot/"
# nginx 설정은 바로 덮어쓰지 않고, deploy.sh가 검사한 뒤 적용한다
# (deploy.sh의 NGINX_FILES와 같은 목록. 파일 이름이 겹치면 안 된다)
scp "${SSH_OPTS[@]}" nginx/nginx.conf nginx/conf.d/default.conf \
  nginx/conf.d/proxy.inc nginx/conf.d/acme.inc nginx/conf.d/app.inc nginx/conf.d/api.inc nginx/conf.d/dev-api.inc \
  nginx/https.conf nginx/https-domain.conf nginx/https-domain-redirect.inc \
  "$REMOTE:$REMOTE_DIR/.incoming/nginx/"

# 서버에서 배포 실행. 실패하면 이 스크립트도 실패로 끝난다 (prod는 기존 버전 유지, dev는 이전 이미지로 되돌림)
ssh "${SSH_OPTS[@]}" "$REMOTE" "cd $REMOTE_DIR && chmod +x deploy.sh https.sh certbot/reload-nginx.sh && IMAGE='$IMAGE' ./deploy.sh $TARGET $TAG"
