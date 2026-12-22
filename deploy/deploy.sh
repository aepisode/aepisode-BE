#!/usr/bin/env bash
# 사용법: ./deploy.sh prod <이미지 태그>   → blue/green 무중단 배포
#        ./deploy.sh dev  <이미지 태그>   → 개발 서버 재시작 배포
set -euo pipefail

cd "$(dirname "$0")"

TARGET="${1:-}"
TAG="${2:-}"
if [[ "$TARGET" != "prod" && "$TARGET" != "dev" ]] || [[ -z "$TAG" ]]; then
  echo "사용법: $0 <prod|dev> <image-tag>" >&2
  exit 1
fi

# dev와 prod 배포가 서버에서 동시에 돌지 않게 잠근다 (먼저 시작한 배포가 끝날 때까지 대기)
LOCK_FILE="${LOCK_FILE:-/tmp/aepisode-deploy.lock}"
LOCK_WAIT="${LOCK_WAIT:-600}"   # 최대 10분 대기 (GitHub Actions job 제한 20분보다 짧게)
if command -v flock >/dev/null 2>&1; then
  exec 9>"$LOCK_FILE"
  if ! flock -w "$LOCK_WAIT" 9; then
    echo "다른 배포가 ${LOCK_WAIT}초 넘게 진행 중이라 이번 배포를 중단합니다. 서버 상태는 바뀌지 않았습니다." >&2
    exit 1
  fi
else
  echo "flock이 없어 동시 배포 잠금 없이 진행합니다 (로컬 테스트용)." >&2
fi

export TAG
COMPOSE="docker compose"
UPSTREAM_FILE="nginx/conf.d/upstream/prod.inc"
HEALTH_RETRIES="${HEALTH_RETRIES:-40}"   # 40회 x 5초 = 최대 200초 (t3.micro는 기동이 느림)
HEALTH_INTERVAL="${HEALTH_INTERVAL:-5}"
PULL="${PULL:-1}"                         # 로컬 테스트 시 PULL=0 (레지스트리에서 받지 않음)

pull() {
  if [[ "$PULL" == "1" ]]; then
    if ! $COMPOSE pull "$@"; then
      echo "이미지를 받지 못했습니다 (${IMAGE:-ghcr.io/aepisode/aepisode-be}:$TAG)." >&2
      echo "- 태그가 맞는지, GHCR 패키지(aepisode-be)가 Public인지 확인하세요." >&2
      echo "- 새 패키지는 처음에 Private로 만들어집니다: GitHub → Packages → aepisode-be → Package settings → Change visibility → Public" >&2
      echo "기존 버전은 그대로 유지됩니다." >&2
      exit 1
    fi
  fi
}

log() { echo "[$(date '+%H:%M:%S')] $*"; }

# nginx 컨테이너 안에서 앱의 /actuator/health 확인 (외부에는 공개되지 않은 경로)
health_check() {
  local url="$1"
  $COMPOSE exec -T nginx wget -q -T 3 -O - "$url" 2>/dev/null | grep -q '"status":"UP"'
}

wait_healthy() {
  local url="$1"
  for ((i = 1; i <= HEALTH_RETRIES; i++)); do
    if health_check "$url"; then
      return 0
    fi
    sleep "$HEALTH_INTERVAL"
  done
  return 1
}

# 새 nginx 설정(remote-deploy.sh가 .incoming/nginx 에 올림)을 검사한 뒤 적용한다
# 파일은 같은 자리에 덮어써서(inode 유지) 컨테이너가 새 내용을 보게 한다
# 검사에 실패하면 이전 설정으로 되돌리고, 앱은 건드리지 않고 실패로 끝낸다
INCOMING="${INCOMING:-.incoming/nginx}"
NGINX_FILES=("nginx/nginx.conf" "nginx/conf.d/default.conf")
BACKUP_DIR=".nginx-backup"

install_nginx_config() {
  [[ -d "$INCOMING" ]] || return 0
  rm -rf "$BACKUP_DIR"; mkdir -p "$BACKUP_DIR"
  local f
  for f in "${NGINX_FILES[@]}"; do
    if [[ -f "$f" ]]; then
      mkdir -p "$BACKUP_DIR/$(dirname "$f")"
      cp "$f" "$BACKUP_DIR/$f"
    fi
    mkdir -p "$(dirname "$f")"
    cat "$INCOMING/$(basename "$f")" > "$f"
  done
  rm -rf "$INCOMING"
}

restore_nginx_config() {
  local f
  for f in "${NGINX_FILES[@]}"; do
    if [[ -f "$BACKUP_DIR/$f" ]]; then
      cat "$BACKUP_DIR/$f" > "$f"
    fi
  done
}

ensure_nginx() {
  if [[ ! -f "$UPSTREAM_FILE" ]]; then
    echo 'set $prod_upstream http://app-prod-blue:8080;' > "$UPSTREAM_FILE"
  fi
  install_nginx_config

  # 실행 중인 nginx와 상관없이 같은 마운트로 일회용 컨테이너를 띄워 설정을 검사한다
  if ! $COMPOSE run --rm --no-deps -T nginx nginx -t >/dev/null 2>"$BACKUP_DIR.err"; then
    log "nginx 설정 검사 실패. 이전 설정으로 되돌리고 배포를 중단합니다. 앱은 바뀌지 않았습니다." >&2
    cat "$BACKUP_DIR.err" >&2 || true
    restore_nginx_config
    rm -f "$BACKUP_DIR.err"
    exit 1
  fi
  rm -f "$BACKUP_DIR.err"

  if [[ -n "$($COMPOSE ps -q --status running nginx 2>/dev/null)" ]]; then
    $COMPOSE exec -T nginx nginx -s reload
  else
    $COMPOSE up -d nginx
  fi
}

deploy_dev() {
  log "dev 배포 시작 (tag=$TAG)"
  pull app-dev

  # dev는 컨테이너가 하나라 교체 후에 확인한다. 실패하면 교체 전 이미지로 되돌린다
  local cid prev=""
  cid="$($COMPOSE ps -a -q app-dev 2>/dev/null || true)"
  if [[ -n "$cid" ]]; then
    prev="$(docker inspect -f '{{.Config.Image}}' "$cid" 2>/dev/null || true)"
  fi

  $COMPOSE up -d --force-recreate app-dev
  if wait_healthy "http://127.0.0.1:8081/dev/health"; then
    log "dev 배포 완료"
    return 0
  fi

  log "dev 새 버전 헬스 체크 실패 (tag=$TAG)" >&2
  $COMPOSE logs --tail=100 app-dev >&2 || true

  if [[ -z "$prev" ]]; then
    log "이전 버전이 없어(첫 배포) 되돌릴 수 없습니다. dev를 중지합니다." >&2
    $COMPOSE stop app-dev >/dev/null || true
    exit 1
  fi

  log "이전 버전($prev)으로 되돌립니다" >&2
  if IMAGE="${prev%:*}" TAG="${prev##*:}" $COMPOSE up -d --force-recreate app-dev \
      && wait_healthy "http://127.0.0.1:8081/dev/health"; then
    log "이전 버전으로 되돌렸습니다. 배포는 실패로 처리합니다." >&2
  else
    log "이전 버전으로도 뜨지 않습니다. 직접 확인이 필요합니다: $COMPOSE logs app-dev" >&2
  fi
  exit 1
}

# 운영 배포 중에는 메모리를 확보하려고 dev를 잠깐 내렸다가, 끝나면(실패해도) 다시 켠다
DEV_WAS_RUNNING=0
pause_dev() {
  if [[ -n "$($COMPOSE ps -q --status running app-dev 2>/dev/null)" ]]; then
    DEV_WAS_RUNNING=1
    log "메모리 확보를 위해 dev를 잠시 중지합니다"
    $COMPOSE stop app-dev >/dev/null
  fi
}
resume_dev() {
  if [[ "$DEV_WAS_RUNNING" == "1" ]]; then
    log "dev를 다시 시작합니다"
    $COMPOSE start app-dev >/dev/null || log "dev 재시작 실패. 직접 확인이 필요합니다: $COMPOSE start app-dev" >&2
  fi
}

deploy_prod() {
  local current next
  if grep -q "app-prod-green" "$UPSTREAM_FILE"; then
    current="green"; next="blue"
  else
    current="blue"; next="green"
  fi
  log "prod 배포 시작 (현재=$current, 새 버전=$next, tag=$TAG)"

  pause_dev
  trap resume_dev EXIT

  pull "app-prod-$next"
  $COMPOSE up -d --force-recreate "app-prod-$next"

  # 1) 새 컨테이너가 직접 정상인지 확인
  if ! wait_healthy "http://app-prod-$next:8080/actuator/health"; then
    log "새 버전($next) 헬스 체크 실패. 기존 버전($current)을 유지합니다." >&2
    $COMPOSE logs --tail=100 "app-prod-$next" >&2 || true
    $COMPOSE stop "app-prod-$next"
    exit 1
  fi

  # 2) nginx 전환 (설정 검사 후 reload, 실패하면 되돌림)
  cp "$UPSTREAM_FILE" "$UPSTREAM_FILE.bak"
  echo "set \$prod_upstream http://app-prod-$next:8080;" > "$UPSTREAM_FILE"
  if ! $COMPOSE exec -T nginx nginx -t >/dev/null 2>&1; then
    mv "$UPSTREAM_FILE.bak" "$UPSTREAM_FILE"
    log "nginx 설정 오류. 전환을 취소합니다." >&2
    $COMPOSE stop "app-prod-$next"
    exit 1
  fi
  $COMPOSE exec -T nginx nginx -s reload
  sleep 2

  # 3) nginx를 거쳐서도 새 버전이 응답하는지 확인
  if ! wait_healthy "http://127.0.0.1:8081/prod/health"; then
    log "nginx 경유 확인 실패. 기존 버전($current)으로 되돌립니다." >&2
    mv "$UPSTREAM_FILE.bak" "$UPSTREAM_FILE"
    $COMPOSE exec -T nginx nginx -s reload
    $COMPOSE stop "app-prod-$next"
    exit 1
  fi
  rm -f "$UPSTREAM_FILE.bak"

  # 4) 기존 버전 종료 (이미지는 남겨 두어 빠르게 되돌릴 수 있게 함)
  $COMPOSE stop "app-prod-$current" 2>/dev/null || true
  log "prod 배포 완료 ($current → $next)"
}

ensure_nginx
if [[ "$TARGET" == "prod" ]]; then
  deploy_prod
else
  deploy_dev
fi

# 디스크 정리: 앱 이미지는 최근 3개만 남기고 지운다
# 컨테이너(멈춘 것 포함)가 쓰는 이미지는 docker가 지우지 않으므로, 직전 prod 색의 이미지는 남는다
# 잠금 안에서 실행되므로 다른 배포가 받은 이미지를 지우지 않는다
IMAGE_REPO="${IMAGE:-ghcr.io/aepisode/aepisode-be}"
docker images "$IMAGE_REPO" --format '{{.Repository}}:{{.Tag}}' | tail -n +4 | xargs -r docker rmi >/dev/null 2>&1 || true
docker image prune -f >/dev/null
