#!/usr/bin/env bash
# HTTPS 켜기/끄기
# - 서버에 인증서(/etc/letsencrypt/live/aepisode)가 있고 nginx 검사를 통과하면 nginx/https.conf를 conf.d로 복사해 443을 켠다
# - 인증서가 없거나 문제가 있으면 443을 끄고 HTTP(80)만 쓴다. 이때도 배포는 막지 않는다
# 사용법
# - deploy.sh가 배포할 때마다 불러서 쓴다 (source)
# - certbot이 인증서를 받거나 갱신한 뒤 훅(certbot/reload-nginx.sh)으로 직접 실행한다: ./https.sh
set -euo pipefail

HTTPS_TEMPLATE="nginx/https.conf"
HTTPS_ENABLED="nginx/conf.d/https.conf"

# 인증서 상태에 맞춰 conf.d/https.conf를 두거나 지운다 (nginx 반영은 호출한 쪽에서)
https_select() {
  if [[ ! -f "$HTTPS_TEMPLATE" ]]; then
    rm -f "$HTTPS_ENABLED"
    return 0
  fi
  cat "$HTTPS_TEMPLATE" > "$HTTPS_ENABLED"
  # 인증서 파일은 root만 읽을 수 있어서, nginx 컨테이너(root)로 설정을 검사해 인증서가 쓸 수 있는지 확인한다
  if docker compose run --rm --no-deps -T nginx nginx -t >/dev/null 2>&1; then
    echo "[https] 인증서 확인됨: HTTPS(443)를 켭니다"
  else
    rm -f "$HTTPS_ENABLED"
    echo "[https] 인증서가 없거나 쓸 수 없어 HTTP(80)만 씁니다"
  fi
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
    flock -w 600 9 || { echo "[https] 배포가 진행 중이라 끝나지 않아 중단합니다" >&2; exit 1; }
  fi

  https_select
  if ! docker compose run --rm --no-deps -T nginx nginx -t >/dev/null 2>&1; then
    echo "[https] nginx 설정 검사 실패. 반영하지 않습니다" >&2
    rm -f "$HTTPS_ENABLED"
    exit 1
  fi
  # 처음 켤 때 443 포트·인증서 연결이 없는 옛 컨테이너면 다시 만들고, 아니면 설정만 다시 읽는다
  docker compose up -d --no-deps nginx
  docker compose exec -T nginx nginx -s reload
  echo "[https] 반영 완료"
fi
