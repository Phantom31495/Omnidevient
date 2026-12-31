#!/data/data/com.termux/files/usr/bin/bash
# update-proof-ledger.sh — ON-DEVICE ledger generator (runs on the phone, in Termux).
# Per the 2026-11-30 binding adjustment, the proof ledger is built ONLY from on-device
# evidence: Omni's own probe JSONs + package state read on the device. No VM-side
# dumpsys/logcat/crash-buffer data enters the ledger. Crash count is therefore
# reported as "on-device: not instrumented" until Omni grows a crash counter organ.
set -u
OUT="${1:-$HOME/PROOF-LEDGER.json}"
PROBE=/sdcard/Android/data/com.zachery.omnidevient/files/probe
python3 - "$OUT" "$PROBE" <<'PY'
import json, os, subprocess, sys, time
out, probe = sys.argv[1], sys.argv[2]
def rish(cmd):
    try: return subprocess.run(["rish", "-c", cmd], capture_output=True, text=True, timeout=25).stdout
    except Exception: return ""
def pj(name):
    try: return json.loads(rish("cat %s/%s" % (probe, name)))
    except Exception: return None
ver = rish("dumpsys package com.zachery.omnidevient")
import re
vc = re.search(r"versionCode=(\d+)", ver); vn = re.search(r"versionName=([\S]+)", ver)
lu = re.search(r"lastUpdateTime=([^\n]+)", ver)
ledger = {
  "generatedAt": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
  "source": "on-device probe JSONs only (binding adjustment 2026-11-30)",
  "package": "com.zachery.omnidevient",
  "versionCode": int(vc.group(1)) if vc else None,
  "versionName": vn.group(1) if vn else None,
  "lastUpdateTime": lu.group(1).strip() if lu else None,
  "probes": {
    "a11yEngine": pj("a11y-engine.json"),
    "systemManager": pj("system-manager.json"),
    "fold": pj("fold-in.json"),
    "crown": pj("crown.json"),
    "e2": pj("e2.json"),
    "dash": pj("dash.json"),
    "powers": pj("powers.json"),
    "xapp": pj("cross-app.json"),
    "resource": pj("resource-manager.json"),
    "voiceact": pj("voice-actions.json"),
    "call": pj("call.json"),
    "videoChat": pj("video-chat.json"),
    "health": pj("lane-health.json"),
    "forge": pj("forge.json"),
    "chains": pj("chains.json"),
    "sense": pj("sense.json"),
    "brain": pj("brain.json"),
    "convo": pj("convo.json"),
    "splitbrain": pj("splitbrain.json"),
    "suite": pj("suite.json"),
    "codelib": pj("codelib.json"),
    "a11yFull": pj("a11y-full.json"),
    "roles": pj("roles.json"),
    "shizuku": pj("shizuku.json"),
    "modules": pj("modules.json"),
    "devtools": pj("devtools.json"),
  },
  "crashCount": "on-device: not instrumented (no VM-side crash proof per binding adjustment)",
}
with open(out, "w") as f: json.dump(ledger, f, indent=1)
print("ledger written:", out)
PY
