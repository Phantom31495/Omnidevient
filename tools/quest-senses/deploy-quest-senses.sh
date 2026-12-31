#!/bin/bash
# deploy-quest-senses.sh — VM side: install the prototype on the Quest and
# prove one round trip. Run when the Quest Termux SSH lane is up.
#
# Steps:
#   1. start the reverse hub tunnel (quest-hub-tunnel.sh start)
#   2. push quest_senses.sh to Quest Termux home as ~/quest_senses.sh (+x)
#   3. push the hub shared secret to Quest Termux ~/.hub_secret (mode 600) —
#      the same secret the phone's hub client already holds on-device;
#      the value is streamed over the SSH session, never logged or printed
#   4. run one --once post on the Quest
#   5. run one --mic 3 probe and one --camera-probe on the Quest
#   6. read the records back from the hub on the VM (quest_senses_readback.py)
#
# Nothing else is installed; no packages are added; the only files left on
# the Quest are ~/quest_senses.sh and ~/.hub_secret (both documented in
# QUEST-SENSES-2026-12-02.md). The --loop daemon is NOT started by deploy;
# start it deliberately with:  quest_senses.sh --loop 60  (on the Quest)
set -eu

HERE="$(cd "$(dirname "$0")" && pwd)"
HELPER="$HOME/bin/quest-termux-ssh.sh"
SECRET_FILE="$HOME/workspace/tools/hub-sync/.hub_secret"

[ -x "$HELPER" ] || { echo "helper missing: $HELPER" >&2; exit 1; }
[ -r "$SECRET_FILE" ] || { echo "hub secret not readable: $SECRET_FILE" >&2; exit 1; }

echo "== 0. Quest lane check"
"$HELPER" 'echo QUEST_OK; getprop ro.product.model; getprop ro.build.display.id' \
    || { echo "Quest Termux SSH lane is DOWN — headset asleep/off, Termux reaped, or sshd not started. Wake the Quest, open Termux, run sshd, then retry." >&2; exit 1; }

echo "== 1. reverse hub tunnel"
"$HERE/quest-hub-tunnel.sh" start

echo "== 2. push collector"
"$HELPER" 'cat > ~/quest_senses.sh && chmod 700 ~/quest_senses.sh && ls -l ~/quest_senses.sh' \
    < "$HERE/quest_senses.sh"

echo "== 3. push hub secret (value never printed)"
"$HELPER" 'umask 077; cat > ~/.hub_secret; chmod 600 ~/.hub_secret; wc -c < ~/.hub_secret' \
    < "$SECRET_FILE"

echo "== 4. one state post from the Quest"
"$HELPER" '~/quest_senses.sh --once'

echo "== 5. mic + camera probes from the Quest"
"$HELPER" '~/quest_senses.sh --mic 3' || echo "(mic probe failed — see hub record / doc blockers)"
"$HELPER" '~/quest_senses.sh --camera-probe' || echo "(camera probe failed — see hub record / doc blockers)"

echo "== 6. readback from the hub (VM side)"
python3 "$HERE/quest_senses_readback.py" --node quest_3
echo "deploy complete. Daemon NOT started; run on the Quest to start it:"
echo "  ~/bin/quest-termux-ssh.sh 'nohup ~/quest_senses.sh --loop 60 >/dev/null 2>&1 &'"
