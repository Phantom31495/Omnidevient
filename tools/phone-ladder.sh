#!/bin/bash
# THE TRANSPORT LADDER, AUTOMATED (Zachary's order, 2026-11-30):
# tries the phone lanes in order, records WHICH RUNG SERVED, and
# stops at the first that answers. No more manual rediscovery
# every outage.
#   rung 1: Termux SSH (ziggy_ssh.sh) — full shell in Termux
#   rung 2: rish over that SSH — uid 2000 shell power
#   rung 3: Agent-VScreen MCP (tailnet, NO Termux dependency —
#           paired 2026-11-30; token only in ~/.config/agent-vscreen/env)
# Usage: phone-ladder.sh [command-for-rish-or-ssh]
# Prints the serving rung to stdout; the full attempt record is
# appended to proof/ladder-log.jsonl.
set -uo pipefail
cd "$(dirname "$0")/.."
LOG=proof/ladder-log.jsonl
mkdir -p proof
CMD="${1:-id}"
TS=$(date -Iseconds)
record() { echo "{\"ts\":\"$TS\",\"rung\":\"$1\",\"ok\":$2,\"detail\":\"$3\"}" >> "$LOG"; }

# Rung 1+2: SSH, then rish on it.
if OUT=$(timeout 30 ~/.ssh/ziggy_ssh.sh "rish -c '$CMD'" 2>/dev/null) && [ -n "$OUT" ]; then
  record "rish-over-ssh" true "uid2000 lane"
  echo "RUNG=rish-over-ssh"
  echo "$OUT"
  exit 0
fi
record "rish-over-ssh" false "ssh closed or rish silent"
if OUT=$(timeout 30 ~/.ssh/ziggy_ssh.sh "$CMD" 2>/dev/null) && [ -n "$OUT" ]; then
  record "termux-ssh" true "termux user shell only"
  echo "RUNG=termux-ssh"
  echo "$OUT"
  exit 0
fi
record "termux-ssh" false "closed"

# Rung 3: Agent-VScreen MCP over the tailnet (no Termux at all).
if [ -f ~/.config/agent-vscreen/env ]; then
  # shellcheck disable=SC1091
  source ~/.config/agent-vscreen/env
  if [ -n "${VSCREEN_URL:-}" ] && [ -n "${VSCREEN_TOKEN:-${AGENT_VSCREEN_TOKEN:-}}" ]; then
    TOK="${VSCREEN_TOKEN:-$AGENT_VSCREEN_TOKEN}"
    RESP=$(curl -s -m 20 -X POST "$VSCREEN_URL" -H "Authorization: Bearer $TOK" \
      -H 'Content-Type: application/json' \
      -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"vscreen_status","arguments":{}}}' 2>/dev/null)
    if echo "$RESP" | grep -qi 'ready\|accessibility'; then
      record "agent-vscreen-mcp" true "tailnet route answered"
      echo "RUNG=agent-vscreen-mcp"
      echo "$RESP" | head -c 600
      exit 0
    fi
    record "agent-vscreen-mcp" false "no ready answer"
  else
    record "agent-vscreen-mcp" false "env present but URL/token names differ — check ~/.config/agent-vscreen/env keys"
  fi
else
  record "agent-vscreen-mcp" false "no env file"
fi

echo "RUNG=none — all lanes down; the restoring tap is Shizuku+ Start (broker/SSH) — Agent-VScreen also needs its service on"
exit 1
