#!/bin/bash
# Guarded TCG boot watch for omni_emu (run 2, 2026-12-02).
# Polls sys.boot_completed; aborts the emulator if the HOST is in distress
# (MemAvailable < 600MB or hub dead, 3 consecutive polls each).
# Writes progress lines to boot-progress.log; exits 0 on boot, 2 on abort, 3 on timeout.
set -uo pipefail
DIR=~/workspace/works/projects/omnidevient/hidden_files/emu-body
PROG="$DIR/boot-progress.log"
ADB=~/android/platform-tools/adb
MAX_POLLS=73   # ~55 min at 45 s
LOWMEM=0; HUBDEAD=0
echo "[$(date -Is)] watch start" >> "$PROG"
for i in $(seq 1 $MAX_POLLS); do
  BC=$($ADB -s emulator-5554 shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  AVAIL=$(awk '/MemAvailable/{print int($2/1024)}' /proc/meminfo)
  HUB=0; pgrep -f hub_server.py >/dev/null && HUB=1
  RSS=$(ps -o rss= -p "$(pgrep -f 'qemu-system.*omni_emu' | head -1)" 2>/dev/null | awk '{print int($1/1024)}')
  echo "[$(date -Is)] poll $i boot=${BC:-?} memAvailMB=$AVAIL hub=$HUB emuRSSMB=${RSS:-?}" >> "$PROG"
  if [ "$BC" = "1" ]; then echo "[$(date -Is)] BOOT_COMPLETED" >> "$PROG"; exit 0; fi
  if [ "${AVAIL:-9999}" -lt 600 ]; then LOWMEM=$((LOWMEM+1)); else LOWMEM=0; fi
  if [ "$HUB" = "0" ]; then HUBDEAD=$((HUBDEAD+1)); else HUBDEAD=0; fi
  if [ "$LOWMEM" -ge 3 ] || [ "$HUBDEAD" -ge 3 ]; then
    echo "[$(date -Is)] ABORT host distress lowmem=$LOWMEM hubdead=$HUBDEAD — killing emulator" >> "$PROG"
    $ADB -s emulator-5554 emu kill 2>/dev/null; sleep 2; pkill -f 'emulator -avd omni_emu' 2>/dev/null
    exit 2
  fi
  sleep 45
done
echo "[$(date -Is)] TIMEOUT no boot_completed after $MAX_POLLS polls" >> "$PROG"
exit 3
