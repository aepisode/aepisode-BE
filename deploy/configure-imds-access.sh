#!/usr/bin/env bash
set -euo pipefail

# IPv4 인스턴스 메타데이터 요청은 app-dev 전용 브리지에서만 통과시킨다.
rule=(
  '!' -i br-aep-dev
  -d 169.254.169.254/32
  -j DROP
)

# dockerd 시작 전에도 실행된다. 체인이 없으면 만든다. dockerd는 기존 체인을 재사용한다.
if ! iptables -w -n -L DOCKER-USER >/dev/null 2>&1; then
  iptables -w -N DOCKER-USER
fi

if ! iptables -w -C DOCKER-USER "${rule[@]}"; then
  iptables -w -I DOCKER-USER 1 "${rule[@]}"
fi

if ! iptables -w -C FORWARD -j DOCKER-USER; then
  iptables -w -I FORWARD 1 -j DOCKER-USER
fi
