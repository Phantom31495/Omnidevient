#!/bin/bash
# quest-hub-tunnel.sh — VM side: open the reverse tunnel that lets Quest
# Termux reach the hub. Mirror of the phone's hub tunnel pattern
# (~/bin/hub-phone-tunnel.sh): the VM initiates SSH to the Quest (outbound
# via the egress/tailnet proxy, the only direction this VM's tailnet node
# allows) and asks sshd on the Quest side to listen on 127.0.0.1:18443,
# forwarding to the VM's hub at 127.0.0.1:8443.
#
# After this is up, quest_senses.sh on the Quest posts to
# http://127.0.0.1:18443 — which is this VM's hub.
#
# Usage: quest-hub-tunnel.sh start|stop|status
# The tunnel ssh runs detached (setsid) with a log that records ONLY
# timestamps and exit status — never the command line (the shared SSH
# helper's ProxyCommand carries proxy auth).
set -u

HELPER="$HOME/bin/quest-termux-ssh.sh"
LOG="$HOME/workspace/works/projects/omnidevient/tools/quest-senses/quest-hub-tunnel.log"
PIDFILE="$HOME/workspace/works/projects/omnidevient/tools/quest-senses/quest-hub-tunnel.pid"

# Match ONLY the Quest tunnel: the phone's hub tunnel uses the same
# -R 18443 forward and the same port 8022, so the pattern must include the
# Quest's SSH target (u0_a193@100.94.95.33) or it will false-positive on the
# phone tunnel (bit during the 2026-12-02 prototype run).
tunnel_pids() { pgrep -f 'ssh.*-R 18443:127.0.0.1:8443.*u0_a193@100.94.95.33' 2>/dev/null || true; }

case "${1:-status}" in
    start)
        if [ -n "$(tunnel_pids)" ]; then
            echo "quest hub tunnel already running (pid $(tunnel_pids | tr '\n' ' '))"
            exit 0
        fi
        [ -x "$HELPER" ] || { echo "helper missing: $HELPER" >&2; exit 1; }
        setsid nohup bash -c '
            while true; do
                "'"$HELPER"'" -N -R 18443:127.0.0.1:8443 \
                    -o ExitOnForwardFailure=yes -o ServerAliveInterval=30 \
                    -o ServerAliveCountMax=3
                echo "$(date -u +%FT%TZ) tunnel ssh exited rc=$?; retry in 20s" >> "'"$LOG"'"
                sleep 20
            done' </dev/null >>"$LOG" 2>&1 &
        echo $! > "$PIDFILE"
        echo "quest hub tunnel supervisor launched (pid $!, log $LOG)"
        ;;
    stop)
        pids="$(tunnel_pids)"
        if [ -n "$pids" ]; then
            echo "$pids" | xargs kill 2>/dev/null
            echo "killed tunnel ssh pid(s): $pids"
        fi
        if [ -f "$PIDFILE" ]; then
            kill "$(cat "$PIDFILE")" 2>/dev/null && echo "killed supervisor $(cat "$PIDFILE")"
            rm -f "$PIDFILE"
        fi
        [ -z "$pids" ] && [ ! -f "$PIDFILE" ] && echo "no quest hub tunnel running"
        ;;
    status)
        pids="$(tunnel_pids)"
        if [ -n "$pids" ]; then
            echo "quest hub tunnel: UP (ssh pid $pids) — Quest Termux can reach hub at http://127.0.0.1:18443"
        else
            echo "quest hub tunnel: DOWN"
        fi
        ;;
    *)
        echo "usage: $0 start|stop|status" >&2; exit 2 ;;
esac
