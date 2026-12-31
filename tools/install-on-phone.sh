#!/bin/bash
# Omnidevient — THE install path (visual bundle, 2026-12-13).
# Runs ON THE PHONE (Termux), after build-phone.sh produced the APK.
#
# Why this script exists: the BrokerServer process dies on EVERY
# install (proven repeatedly; 2026-12-13 it cost a misdiagnosis).
# Installing by hand and forgetting the broker restart leaves the
# shell-power lane dead while the face looks fine. This script is
# the one install route: install -> restart broker from the
# INSTALLED apk -> re-probe E2 + HEALTH -> verdict from the
# on-device probe JSON only. Any red step stops the line loudly.
#
# Usage: bash tools/install-on-phone.sh <path-to.apk>
set -uo pipefail

APK="${1:?usage: install-on-phone.sh <path-to.apk>}"
PKG="com.zachery.omnidevient"
PROBE_DIR="/sdcard/Android/data/$PKG/files/probe"

fail() { echo "INSTALL FAILED: $1" >&2; exit 1; }
[ -s "$APK" ] || fail "APK not found or empty: $APK"
command -v rish >/dev/null 2>&1 || fail "rish not on PATH (Shizuku+ must be started)"

echo "== install (rish fd-passing; /sdcard paths fail silently) =="
SIZE=$(stat -c%s "$APK") || fail "cannot stat $APK"
OUT=$(cat "$APK" | rish -c "pm install -r -S $SIZE" 2>&1) || true
echo "$OUT"
case "$OUT" in *Success*) ;; *) fail "pm install did not report Success (permanent failure — do not blind-retry)";; esac

echo "== restart broker from the installed APK =="
INSTALLED=$(rish -c "pm path $PKG" 2>/dev/null | sed 's/^package://' | head -1)
[ -n "$INSTALLED" ] || fail "pm path returned nothing for $PKG"
echo "installed apk: $INSTALLED"
# Old broker: SIGTERM first, verify death, kill -9 fallback.
# NOTE (proven 2026-12-13): pkill/pgrep -f omnidevient_broker
# self-matches the rish shell carrying the pattern and kills it;
# and the v2.9.2 broker still ignores SIGTERM (sun.misc.Signal
# absent on ART — handler logs unavailable). Use pid-based kill.
broker_pid() { rish -c "ps -A -o PID,NAME | grep '[o]mnidevient_broker'" 2>/dev/null | awk '{print $1}' | head -1; }
OLDPID=$(broker_pid)
if [ -n "$OLDPID" ]; then
  rish -c "kill -TERM $OLDPID" >/dev/null 2>&1 || true
  for i in 1 2 3 4 5; do [ -z "$(broker_pid)" ] && break; sleep 1; done
  if [ -n "$(broker_pid)" ]; then
    echo "old broker ignored SIGTERM — kill -9 fallback"
    rish -c "kill -9 $OLDPID" >/dev/null 2>&1 || true
    sleep 1
  fi
fi
# rish holds the session open for the backgrounded broker (proven
# 2026-12-13 v2.9.2 install: broker up pid 15152, script hung on
# this call) — bound it with timeout; the pgrep check below is
# the real verdict.
timeout 20 rish -c "nohup env CLASSPATH=$INSTALLED app_process /system/bin $PKG.broker.BrokerServer >/data/local/tmp/omni-broker.log 2>&1 </dev/null &" \
  </dev/null >/dev/null 2>&1 || true
sleep 3
NEWPID=$(broker_pid)
[ -n "$NEWPID" ] || fail "broker not running after start (see /data/local/tmp/omni-broker.log)"
echo "broker pid: $NEWPID"

echo "== re-probe E2 + HEALTH (on-device JSON is the verdict) =="
probe() { # $1 = probe name, $2 = json file, $3 = pass pattern
  rish -c "am broadcast -a $PKG.probe.$1 -n $PKG/.probe.ProbeReceiver" >/dev/null 2>&1
  sleep 8
  JSON=$(rish -c "cat $PROBE_DIR/$2 2>/dev/null" 2>/dev/null)
  if case "$JSON" in *"$3"*) true ;; *) false ;; esac; then
    echo "$1: PASS"
  else
    echo "$1: FAIL — evidence: $(echo "$JSON" | head -c 300)"
    return 1
  fi
}
RC=0
probe E2 e2.json '"attachedGranted":true' || RC=1
probe HEALTH lane-health.json '"allOk":true' || RC=1
[ "$RC" -eq 0 ] || fail "post-install probes red — broker/face not proven; do not call this build shipped"
echo "INSTALL OK: installed, broker restarted (pid $NEWPID), E2 + HEALTH green"
