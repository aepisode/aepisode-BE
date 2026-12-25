#!/usr/bin/env bash
# HTTPS 켜기/끄기
# - 서버 인증서(/etc/letsencrypt/live/aepisode)로 nginx 검사를 통과하면 nginx/https.conf를 conf.d/https/에 복사해 443을 켠다
# - 인증서 문제(없음, 깨짐, 키 불일치)면 443을 끄고 HTTP(80)만 쓴다. 인증서 문제로는 배포를 막지 않는다
# - 인증서가 아닌 설정 오류면 실패로 끝내고, 호출한 쪽이 이전 설정으로 되돌린다
# - conf.d/https/는 default.conf가 include한다. 이 기능 이전 버전의 default.conf로 되돌려도 읽히지 않아 배포가 막히지 않는다
# 사용법
# - deploy.sh가 배포할 때마다 불러서 쓴다 (source)
# - certbot이 인증서를 받거나 갱신한 뒤 훅(certbot/reload-nginx.sh)으로 직접 실행한다: ./https.sh
set -euo pipefail

HTTPS_TEMPLATE="nginx/https.conf"
HTTPS_DIR="nginx/conf.d/https"
HTTPS_ENABLED="$HTTPS_DIR/https.conf"
HTTPS_BACKUP=".https-backup.conf"

# 실행 중인 nginx와 같은 마운트로 일회용 컨테이너를 띄워 검사한다 (인증서는 root만 읽을 수 있어 컨테이너의 root로 확인)
nginx_test() {
  docker compose run --rm --no-deps -T nginx nginx -t 2>&1
}

# nginx를 막 다시 만든 직후에는 아직 준비 중일 수 있어서 잠깐 재시도한다
nginx_reload() {
  local i
  for ((i = 1; i <= 10; i++)); do
    if docker compose exec -T nginx nginx -s reload >/dev/null 2>&1; then
      return 0
    fi
    sleep 1
  done
  docker compose exec -T nginx nginx -s reload
}

https_backup() {
  rm -f "$HTTPS_BACKUP"
  if [[ -f "$HTTPS_ENABLED" ]]; then
    cp "$HTTPS_ENABLED" "$HTTPS_BACKUP"
  fi
}

https_restore() {
  if [[ -f "$HTTPS_BACKUP" ]]; then
    mkdir -p "$HTTPS_DIR"
    cat "$HTTPS_BACKUP" > "$HTTPS_ENABLED"
  else
    rm -f "$HTTPS_ENABLED"
  fi
}

# 인증서 상태에 맞춰 conf.d/https/https.conf를 두거나 지운다 (nginx 반영은 호출한 쪽에서)
# 반환: 0 = 결정됨(켜짐 또는 HTTP만), 1 = 인증서가 아닌 설정 오류
https_select() {
  local was_on=0 out
  mkdir -p "$HTTPS_DIR"
  [[ -f "$HTTPS_ENABLED" ]] && was_on=1

  if [[ ! -f "$HTTPS_TEMPLATE" ]]; then
    rm -f "$HTTPS_ENABLED"
    return 0
  fi
  cat "$HTTPS_TEMPLATE" > "$HTTPS_ENABLED"

  if out="$(nginx_test)"; then
    echo "[https] 인증서 확인됨: HTTPS(443)를 켭니다"
    return 0
  fi

  # 인증서 파일 문제는 nginx 오류에 인증서 경로가 찍힌다
  if grep -q '/etc/letsencrypt/' <<<"$out"; then
    rm -f "$HTTPS_ENABLED"
    echo "[https] 인증서를 쓸 수 없어 HTTP(80)만 씁니다"
    grep -E '^nginx: \[(emerg|error)\]' <<<"$out" | sed 's/^/[https]   /' || true
    if [[ "$was_on" == "1" ]]; then
      echo "::warning::HTTPS가 꺼졌습니다. 서버에서 인증서를 확인하세요 (sudo certbot certificates)"
    fi
    return 0
  fi

  echo "[https] nginx 설정 검사 실패 (인증서 문제가 아님)" >&2
  echo "$out" >&2
  return 1
}

# 직접 실행할 때 (certbot 훅): 배포와 겹치지 않게 같은 잠금을 잡고, 반영까지 한다
if [[ "${BASH_SOURCE[0]}" == "$0" ]]; then
  cd "$(dirname "$0")"
  # compose 파일이 요구하는 값. nginx만 다루므로 앱 이미지 값은 쓰이지 않는다
  export IMAGE="${IMAGE:-$(cat .image 2>/dev/null || echo unused)}"
  export TAG="${TAG:-unused}"

  LOCK_FILE="${LOCK_FILE:-/tmp/aepisode-deploy.lock}"
  if command -v flock >/dev/null 2>&1; then
    exec 9>"$LOCK_FILE"
    flock -w 600 9 || { echo "[https] 배포가 끝나지 않아 중단합니다" >&2; exit 1; }
  fi

  https_backup
  if ! https_select || ! nginx_test >/dev/null; then
    https_restore
    echo "[https] 이전 설정을 유지합니다" >&2
    exit 1
  fi
  # 처음 켤 때 443 포트·인증서 연결이 없는 옛 컨테이너면 다시 만들고, 아니면 설정만 다시 읽는다
  docker compose up -d --no-deps nginx
  nginx_reload
  echo "[https] 반영 완료"
fi
