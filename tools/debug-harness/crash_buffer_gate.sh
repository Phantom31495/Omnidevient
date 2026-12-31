#!/bin/bash
# Crash-buffer gate: run AFTER device smoke, before any verdict.
# Reads logcat crash+main buffers over the ssh/rish leg (read-only,
# no screen touch) and classifies via classify_log.py.
# Exit 0 = read succeeded, no taxonomy hits. Exit 1 = hits found.
# Exit 2 = UNKNOWN (leg down / no read) — never a pass.
set -uo pipefail
cd "$(dirname "$0")"
SSH="$HOME/.ssh/ziggy_ssh.sh"
[ -x "$SSH" ] || { echo "crash-buffer gate: UNKNOWN (no $SSH)"; exit 2; }
OUT="$(timeout 30 "$SSH" 'rish -c "logcat -b crash -d -t 400; logcat -d -t 400"' 2>/dev/null)"
if [ -z "$OUT" ]; then
  echo "crash-buffer gate: UNKNOWN (empty read — leg down or rish down)"
  exit 2
fi
echo "$OUT" | grep -E "com\.zachery\.omnidevient|com\.nexusos\.home|OMNI-" \
  | python3 classify_log.py
