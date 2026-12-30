#!/usr/bin/env bash
set -euo pipefail

# IPv4 인스턴스 메타데이터 요청은 app-dev 전용 브리지에서만 통과시킨다.
rule=(
  '!' -i br-aep-dev
  -d 169.254.169.254/32
  -j DROP
)

if ! iptables -w -C DOCKER-USER "${rule[@]}"; then
  iptables -w -I DOCKER-USER 1 "${rule[@]}"
fi