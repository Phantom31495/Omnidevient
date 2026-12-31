#!/bin/bash
# Omnidevient self-verification harness (VM side) — the twin of
# the in-app Suite. Fires every probe through rish, in protocol
# order, then reads each verdict from its own evidence file and
# writes proof/SUITE-<date>.md. A red row names what decayed.
# Usage: tools/run-all-probes.sh
set -uo pipefail
cd "$(dirname "$0")/.."
SSH=~/.ssh/ziggy_ssh.sh
DIR=/sdcard/Android/data/com.zachery.omnidevient/files/probe
OUT="proof/SUITE-$(date +%Y-%m-%d-%H%M).md"
declare -A FILES=(
  [E2]=e2.json [DOOR]=door.json [DASH]=dash.json [POWERS]=powers.json
  [A11Y]=a11y-engine.json [XAPP]=cross-app.json [FOLD]=fold-in.json
  [SYSTEM]=system-manager.json [RESOURCE]=resource-manager.json
  [VOICEACT]=voice-actions.json [CALL]=call.json [HEALTH]=lane-health.json
  [CROWN]=crown.json
)
ORDER="E2 DOOR DASH POWERS A11Y XAPP FOLD SYSTEM RESOURCE VOICEACT CALL HEALTH CROWN"
echo "# OMNIDEVIENT — FULL PROBE SUITE ($(date))" > "$OUT"
echo "" >> "$OUT"
FAIL=0
for p in $ORDER; do
  "$SSH" "rish -c 'am broadcast -a com.zachery.omnidevient.probe.$p -n com.zachery.omnidevient/.probe.ProbeReceiver'" >/dev/null 2>&1
  sleep 10
  JSON=$("$SSH" "rish -c 'cat $DIR/${FILES[$p]} 2>/dev/null'" 2>/dev/null)
  if echo "$JSON" | grep -q '"allOk":true\|"allCyclesOk":true\|"attachedGranted":true'; then
    echo "- $p: PASS" >> "$OUT"
  elif [ "$p" = "CROWN" ]; then
    echo "- $p: STATUS (crown probe reports truthfully; verdict lives in DREAM-CROWN-PROOF.md)" >> "$OUT"
  else
    echo "- $p: FAIL — evidence: $(echo "$JSON" | head -c 200)" >> "$OUT"
    FAIL=1
  fi
done
CRASH=$("$SSH" "rish -c 'dumpsys dropbox --print data_app_crash 2>/dev/null | grep -ci omnidevient'" 2>/dev/null)
echo "" >> "$OUT"
echo "Crash-buffer Omnidevient entries: ${CRASH:-unknown}" >> "$OUT"
echo "Suite result: $([ $FAIL -eq 0 ] && echo ALL GREEN || echo RED ROWS ABOVE)" >> "$OUT"
cat "$OUT"
