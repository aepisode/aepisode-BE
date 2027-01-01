#!/usr/bin/env bash
set -euo pipefail

# dockerd 시작 전에도 실행된다. 체인이 없으면 만든다. dockerd는 기존 체인을 재사용한다.
if ! iptables -w -n -L DOCKER-USER >/dev/null 2>&1; then
  iptables -w -N DOCKER-USER
fi

# 전용 체인만 교체한다. 앱 트래픽도 RETURN 후 기존 DOCKER-USER 규칙을 계속 거친다.
iptables-restore -w --noflush <<'RULES'
*filter
:AEP-IMDS - [0:0]
-A AEP-IMDS -i br-aep-dev -j RETURN
-A AEP-IMDS -i br-aep-prod -j RETURN
-A AEP-IMDS -j DROP
COMMIT
RULES

# Docker 재시작으로 규칙 순서가 달라져도 다른 허용 규칙보다 먼저 검사한다.
ensure_first_rule() {
  local chain=$1
  shift
  local first
  first=$(iptables -w -S "$chain" | awk '/^-A / && !seen++ {print}')
  if [[ "$first" != "-A $chain $*" ]]; then
    iptables -w -I "$chain" 1 "$@"
  fi
}

ensure_first_rule DOCKER-USER -d 169.254.169.254/32 -j AEP-IMDS
ensure_first_rule FORWARD -j DOCKER-USER

# 새 제한 규칙을 먼저 연결한 뒤 운영 앱까지 차단하던 이전 규칙만 제거한다.
legacy_rule=('!' -i br-aep-dev -d 169.254.169.254/32 -j DROP)
if iptables -w -C DOCKER-USER "${legacy_rule[@]}" 2>/dev/null; then
  iptables -w -D DOCKER-USER "${legacy_rule[@]}"
fi
