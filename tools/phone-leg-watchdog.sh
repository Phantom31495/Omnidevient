#!/bin/bash
# SUPERVISION FOR EVERY PHONE LEG (Zachary's order, 2026-11-30):
# the hub pattern — watchdog + classification + death ledger,
# silent when healthy — extended to the phone legs: Termux SSH,
# rish/broker, hub reverse tunnel, Agent-VScreen route.
# Every death is appended to proof/leg-deaths.jsonl with a class:
#   EXPECTED_REAP  — leg closed with the Termux-reap signature
#   SERVER_DOWN    — SSH alive but rish/broker server not running
#   TUNNEL_DOWN    — hub reverse tunnel port not listening
#   ROUTE_DOWN     — Agent-VScreen MCP not answering
# Recovery attempted where it needs no tap: broker restart via
# rish when the SSH leg lives. Silent (no output) when healthy.
set -uo pipefail
cd "$(dirname "$0")/.."
LEDGER=proof/leg-deaths.jsonl
mkdir -p proof
TS=$(date -Iseconds)
note() { echo "{\"ts\":\"$TS\",\"leg\":\"$1\",\"class\":\"$2\",\"detail\":\"$3\"}" >> "$LEDGER"; echo "LEG DOWN: $1 ($2) — $3"; }

# Leg 1+2: SSH + rish.
SSH_OK=0; RISH_OK=0
if timeout 25 ~/.ssh/ziggy_ssh.sh "echo ok" >/dev/null 2>&1; then SSH_OK=1; fi
if [ $SSH_OK -eq 1 ]; then
  if timeout 25 ~/.ssh/ziggy_ssh.sh "rish -c id" 2>/dev/null | grep -q "uid=2000"; then
    RISH_OK=1
  else
    note "rish-broker" "SERVER_DOWN" "SSH alive, rish server not answering uid 2000; attempting broker restart"
    timeout 30 ~/.ssh/ziggy_ssh.sh "sh ~/start-broker.sh" >/dev/null 2>&1 || true
  fi
else
  note "termux-ssh" "EXPECTED_REAP" "SSH leg closed (Termux reaped or phone asleep); revival = open Termux / Shizuku+ Start (his tap)"
fi

# Leg 3: hub reverse tunnel (phone -> VM 18443 listener is the
# phone-side sshd forwarding; the hub itself listens on 8443).
if ! ss -tln 2>/dev/null | grep -q ':8443'; then
  note "hub" "TUNNEL_DOWN" "hub server port 8443 not listening on the VM"
fi

# Leg 4: Agent-VScreen route.
if [ -f ~/.config/agent-vscreen/env ]; then
  # shellcheck disable=SC1091
  source ~/.config/agent-vscreen/env
  TOK="${VSCREEN_TOKEN:-${AGENT_VSCREEN_TOKEN:-}}"
  if [ -n "${VSCREEN_URL:-}" ] && [ -n "$TOK" ]; then
    if ! curl -s -m 15 -X POST "$VSCREEN_URL" -H "Authorization: Bearer $TOK" -H 'Content-Type: application/json' \
        -d '{"jsonrpc":"2.0","id":1,"method":"tools/call","params":{"name":"vscreen_status","arguments":{}}}' 2>/dev/null | grep -qi 'ready\|accessibility'; then
      note "agent-vscreen" "ROUTE_DOWN" "MCP tailnet route not answering ready"
    fi
  fi
fi
exit 0
