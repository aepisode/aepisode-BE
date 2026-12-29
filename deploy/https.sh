#!/usr/bin/env bash
# HTTPS 켜기/끄기 (인증서 2개를 따로 다룬다)
# - 서버 IP용: 인증서 /etc/letsencrypt/live/aepisode → nginx/https.conf를 conf.d/https/에 복사
# - 도메인용(api, dev-api): 인증서 /etc/letsencrypt/live/aepisode-domain
#   → nginx/https-domain.conf, nginx/https-domain-redirect.inc를 conf.d/https-domain/에 복사 (도메인 HTTP는 HTTPS로 이동)
# - 각각 nginx 검사를 통과할 때만 켠다. 한쪽 인증서에 문제가 있어도 다른 쪽, HTTP(80), 배포에는 영향이 없다
# - 인증서 문제(없음, 깨짐, 키 불일치)면 그쪽 443만 끄고, 인증서가 아닌 설정 오류면 실패로 끝내고 호출한 쪽이 이전 설정으로 되돌린다
# - conf.d/https/, conf.d/https-domain/은 default.conf가 include한다. 이전 버전의 default.conf로 되돌려도 배포가 막히지 않는다
# 사용법
# - deploy.sh가 배포할 때마다 불러서 쓴다 (source)
# - certbot이 인증서를 받거나 갱신한 뒤 훅(certbot/reload-nginx.sh)으로 직접 실행한다: ./https.sh
set -euo pipefail

# 인증서별 설정: 이름|템플릿|켜진 파일 (템플릿과 켜진 파일은 같은 순서, 공백으로 구분)
HTTPS_SETS=(
  "IP|nginx/https.conf|nginx/conf.d/https/https.conf"
  "도메인|nginx/https-domain.conf nginx/https-domain-redirect.inc|nginx/conf.d/https-domain/domain.conf nginx/conf.d/https-domain/redirect.inc"
)
HTTPS_DIRS=("nginx/conf.d/https" "nginx/conf.d/https-domain")
HTTPS_BACKUP=".https-backup"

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
  local d
  rm -rf "$HTTPS_BACKUP" .https-backup.conf
  for d in "${HTTPS_DIRS[@]}"; do
    mkdir -p "$HTTPS_BACKUP/$d"
    if [[ -d "$d" ]]; then
      cp -R "$d/." "$HTTPS_BACKUP/$d/"
    fi
  done
}

https_restore() {
  local d
  [[ -d "$HTTPS_BACKUP" ]] || return 0
  for d in "${HTTPS_DIRS[@]}"; do
    mkdir -p "$d"
    find "$d" -mindepth 1 -maxdepth 1 -type f -delete
    cp -R "$HTTPS_BACKUP/$d/." "$d/"
  done
}

# 인증서 하나를 켜 보고 검사한다
# 반환: 0 = 결정됨(켜짐 또는 꺼짐), 1 = 인증서가 아닌 설정 오류
https_try() {
  local name="$1" was_on="$2" out i
  local -a templates enabled
  read -r -a templates <<<"$3"
  read -r -a enabled <<<"$4"

  for i in "${!templates[@]}"; do
    if [[ ! -f "${templates[$i]}" ]]; then
      return 0
    fi
  done
  for i in "${!templates[@]}"; do
    cat "${templates[$i]}" > "${enabled[$i]}"
  done

  if out="$(nginx_test)"; then
    echo "[https] $name 인증서 확인됨: HTTPS(443)를 켭니다"
    return 0
  fi

  # 인증서 파일 문제는 nginx 오류에 인증서 경로가 찍힌다
  if grep -q '/etc/letsencrypt/' <<<"$out"; then
    rm -f "${enabled[@]}"
    echo "[https] $name 인증서를 쓸 수 없어 $name HTTPS는 끕니다"
    grep -E '^nginx: \[(emerg|error)\]' <<<"$out" | sed 's/^/[https]   /' || true
    if [[ "$was_on" == "1" ]]; then
      echo "::warning::$name HTTPS가 꺼졌습니다. 서버에서 인증서를 확인하세요 (sudo certbot certificates)"
    fi
    return 0
  fi

  echo "[https] nginx 설정 검사 실패 (인증서 문제가 아님)" >&2
  echo "$out" >&2
  return 1
}

# 인증서 상태에 맞춰 conf.d/https/, conf.d/https-domain/의 파일을 두거나 지운다 (nginx 반영은 호출한 쪽에서)
# 모두 끈 상태에서 IP, 도메인 순서로 하나씩 켜 본다
# 반환: 0 = 결정됨, 1 = 인증서가 아닌 설정 오류
https_select() {
  local set name templates enabled f
  local -a was=() files
  for set in "${HTTPS_SETS[@]}"; do
    IFS='|' read -r name templates enabled <<<"$set"
    read -r -a files <<<"$enabled"
    if [[ -f "${files[0]}" ]]; then was+=(1); else was+=(0); fi
    rm -f "${files[@]}"
  done
  for f in "${HTTPS_DIRS[@]}"; do mkdir -p "$f"; done

  local i=0
  for set in "${HTTPS_SETS[@]}"; do
    IFS='|' read -r name templates enabled <<<"$set"
    https_try "$name" "${was[$i]}" "$templates" "$enabled" || return 1
    i=$((i + 1))
  done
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
