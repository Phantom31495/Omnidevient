#!/data/data/com.termux/files/usr/bin/bash
# quest_senses.sh — Quest 3 "senses" collector + hub poster for Omnidevient.
#
# Runs INSIDE Termux on the Quest 3. Collects a best-effort state record
# (battery, OS build, foreground app, proximity/guardian-adjacent signals,
# Wi-Fi, uptime), posts it to the hub broker as:
#   POST /register   node_id=$QUEST_SENSES_NODE_ID (default: quest_3)
#   POST /sync       kind="quest-senses", payload=<record>
#   POST /heartbeat  vitals=<summary subset>
# and reads nothing back. Omni (phone) and the VM read the record from the hub.
#
# Hub reachability: the hub lives on the VM (127.0.0.1:8443 there) and the VM
# tailnet node accepts no inbound connections, so the Quest reaches the hub
# through a VM-initiated reverse SSH tunnel — the exact pattern the phone
# already uses (hub-phone-tunnel.sh): VM ssh -R 18443:127.0.0.1:8443 into
# Quest Termux, after which the hub is http://127.0.0.1:18443 ON the Quest.
# Start that tunnel from the VM with quest-hub-tunnel.sh (same folder).
#
# Privacy posture: metadata only, on Zachary's own tailnet/tunnel only.
# Mic mode posts clip METADATA (duration/size/format), never the audio.
# Camera-probe mode posts the probe outcome + photo size, never the photo.
# Both media files are deleted on-device right after stat, unless
# QUEST_SENSES_KEEP_MEDIA=1 is set explicitly.
#
# Modes:
#   quest_senses.sh --once            collect + post one state record
#   quest_senses.sh --loop [secs]     repeat (default 60s) — the daemon mode
#   quest_senses.sh --mic [secs]      one mic probe (default 3s) + metadata post
#   quest_senses.sh --camera-probe    termux-camera-info + one photo attempt,
#                                     outcome posted as kind=quest-senses-camera
#
# Env overrides:
#   HUB_URL                 default http://127.0.0.1:18443
#   HUB_SECRET_FILE         default ~/.hub_secret
#   QUEST_SENSES_NODE_ID    default quest_3
#   QUEST_SENSES_DRYRUN=1   marks the record dryrun:true (VM-side path tests;
#                           NEVER set this on the Quest itself)
#
# Every collector is best-effort: a field it cannot read is posted as null
# with a "<field>_err" string saying exactly why (command missing,
# permission denied, empty output). A null with an error string is a
# platform-wall measurement, not a silent gap.

set -u

HUB_URL="${HUB_URL:-http://127.0.0.1:18443}"
HUB_SECRET_FILE="${HUB_SECRET_FILE:-$HOME/.hub_secret}"
NODE_ID="${QUEST_SENSES_NODE_ID:-quest_3}"
DRYRUN="${QUEST_SENSES_DRYRUN:-0}"
KEEP_MEDIA="${QUEST_SENSES_KEEP_MEDIA:-0}"

log() { echo "[quest-senses] $*" >&2; }
die() { log "FATAL: $*"; exit 1; }

# No separate HTTP-client pre-check: hub_post fails loudly on any transport
# error (including client-missing, rc 127) and main dies on a failed post.
[ -r "$HUB_SECRET_FILE" ] || die "hub secret not readable at $HUB_SECRET_FILE (deploy pushes it; see deploy-quest-senses.sh)"
SECRET="$(cat "$HUB_SECRET_FILE")"
[ -n "$SECRET" ] || die "hub secret file is empty"

# --- tiny JSON helpers (no jq dependency on-device) -------------------------
json_escape() {
    # Escape a string for inclusion in a JSON string literal.
    printf '%s' "$1" | sed -e 's/\\/\\\\/g' -e 's/"/\\"/g' \
        -e 's/	/\\t/g' | tr -d '\n\r'
}
jstr() { # jstr value -> "value" or null when empty
    if [ -n "${1:-}" ]; then printf '"%s"' "$(json_escape "$1")"; else printf 'null'; fi
}
jnum() { # jnum value -> bare number or null when not numeric
    case "${1:-}" in
        ''|*[!0-9.-]*) printf 'null' ;;
        *) printf '%s' "$1" ;;
    esac
}

# Run a command with a timeout, capture stdout; on failure set ${2}_ERR.
try_cmd() { # try_cmd TIMEOUT CMD...
    local t="$1"; shift
    timeout "$t" "$@" 2>/dev/null
}

hub_post() { # hub_post PATH JSONBODY -> body on stdout, rc!=0 on HTTP error
    local path="$1" body="$2" out rc
    out="$(curl --fail -s -m 15 -X POST "$HUB_URL$path" \
        -H "Authorization: Bearer $SECRET" \
        -H 'Content-Type: application/json' \
        -d "$body" 2>/dev/null)"
    rc=$?
    if [ $rc -ne 0 ]; then
        log "hub POST $path failed (transport rc=$rc; 127 = HTTP client missing in Termux, install it with pkg) — is the reverse tunnel up? (VM: quest-hub-tunnel.sh)"
        return $rc
    fi
    printf '%s' "$out"
}

# --- collectors --------------------------------------------------------------
collect_state() {
    local now bat_pct bat_status bat_src bat_err os_rel os_disp os_inc model fg fg_err
    local prox prox_err ssid rssi up_s mem_free

    now="$(date +%s)"

    # Battery: Termux:API first, /sys fallback.
    bat_pct=""; bat_status=""; bat_src=""; bat_err=""
    if command -v termux-battery-status >/dev/null 2>&1; then
        local bjson
        bjson="$(try_cmd 8 termux-battery-status)"
        if [ -n "$bjson" ]; then
            bat_pct="$(printf '%s' "$bjson" | sed -n 's/.*"percentage":[[:space:]]*\([0-9]*\).*/\1/p')"
            bat_pct="${bat_pct%%$'\n'*}"
            bat_status="$(printf '%s' "$bjson" | sed -n 's/.*"status":[[:space:]]*"\([^"]*\)".*/\1/p')"
            bat_status="${bat_status%%$'\n'*}"
            [ -n "$bat_pct" ] && bat_src="termux-api"
        else
            bat_err="termux-battery-status returned nothing (Termux:API app missing or not responding)"
        fi
    else
        bat_err="termux-battery-status not installed"
    fi
    if [ -z "$bat_pct" ] && [ -r /sys/class/power_supply/battery/capacity ]; then
        bat_pct="$(cat /sys/class/power_supply/battery/capacity 2>/dev/null)"
        bat_src="/sys/class/power_supply"
        bat_err=""
    fi

    # OS / device identity (getprop is world-readable on Android).
    os_rel="$(try_cmd 5 getprop ro.build.version.release)"
    os_disp="$(try_cmd 5 getprop ro.build.display.id)"
    os_inc="$(try_cmd 5 getprop ro.build.version.incremental)"
    model="$(try_cmd 5 getprop ro.product.model)"

    # Foreground app: dumpsys from an app (Termux) context is usually
    # permission-walled on Horizon OS — the error string IS the measurement.
    fg=""; fg_err=""
    if command -v dumpsys >/dev/null 2>&1 || [ -x /system/bin/dumpsys ]; then
        local wout
        wout="$(try_cmd 8 dumpsys window windows)"
        if [ -n "$wout" ]; then
            fg="$(printf '%s' "$wout" | sed -n 's/.*mCurrentFocus=Window{[^ ]* [^ ]* \([^}]*\)}.*/\1/p')"
            fg="${fg%%$'\n'*}"
            [ -z "$fg" ] && fg_err="dumpsys window answered but no mCurrentFocus line parsed"
        else
            fg_err="dumpsys window produced no output from Termux context (permission wall expected on Horizon OS; ADB shell route required)"
        fi
    else
        fg_err="dumpsys binary not reachable from Termux"
    fi

    # Proximity (guardian-adjacent: is a face near the sensor / headset worn).
    # Termux:API exposes the sensor HAL; Horizon OS may not surface it.
    prox=""; prox_err=""
    if command -v termux-sensor >/dev/null 2>&1; then
        local sout
        sout="$(try_cmd 10 termux-sensor -s 'Proximity' -n 1)"
        if [ -n "$sout" ]; then
            prox="$(printf '%s' "$sout" | tr -d '\n' | cut -c1-200)"
        else
            prox_err="termux-sensor Proximity returned nothing (sensor not exposed to Termux:API on this OS build)"
        fi
    else
        prox_err="termux-sensor not installed (Termux:API missing)"
    fi

    # Wi-Fi link (which network the senses are riding on).
    ssid=""; rssi=""
    if command -v termux-wifi-connectioninfo >/dev/null 2>&1; then
        local wjson
        wjson="$(try_cmd 8 termux-wifi-connectioninfo)"
        if [ -n "$wjson" ]; then
            ssid="$(printf '%s' "$wjson" | sed -n 's/.*"ssid":[[:space:]]*"\([^"]*\)".*/\1/p')"
            ssid="${ssid%%$'\n'*}"
            rssi="$(printf '%s' "$wjson" | sed -n 's/.*"rssi":[[:space:]]*\(-*[0-9]*\).*/\1/p')"
            rssi="${rssi%%$'\n'*}"
        fi
    fi

    up_s="$(cut -d' ' -f1 /proc/uptime 2>/dev/null | cut -d. -f1)"
    mem_free="$(sed -n 's/^MemAvailable:[[:space:]]*\([0-9]*\).*/\1/p' /proc/meminfo 2>/dev/null)"

    cat <<EOF
{
  "schema": "quest-senses/1",
  "node_id": $(jstr "$NODE_ID"),
  "dryrun": $([ "$DRYRUN" = "1" ] && echo true || echo false),
  "ts": $now,
  "device": {
    "model": $(jstr "$model"),
    "android_release": $(jstr "$os_rel"),
    "build_display": $(jstr "$os_disp"),
    "build_incremental": $(jstr "$os_inc")
  },
  "battery": {
    "pct": $(jnum "$bat_pct"),
    "status": $(jstr "$bat_status"),
    "source": $(jstr "$bat_src"),
    "err": $(jstr "$bat_err")
  },
  "foreground_app": $(jstr "$fg"),
  "foreground_err": $(jstr "$fg_err"),
  "proximity_raw": $(jstr "$prox"),
  "proximity_err": $(jstr "$prox_err"),
  "controllers_hands": null,
  "controllers_hands_err": "not exposed to Termux app context; ADB-shell dumpsys (vr/input) route only — measured from the VM when the ADB lane is up",
  "wifi": { "ssid": $(jstr "$ssid"), "rssi": $(jnum "$rssi") },
  "uptime_s": $(jnum "$up_s"),
  "mem_available_kb": $(jnum "$mem_free")
}
EOF
}

post_state() {
    local record="$1" pct
    pct="$(printf '%s' "$record" | sed -n 's/.*"pct":[[:space:]]*\([0-9]*\).*/\1/p')"
    pct="${pct%%$'\n'*}"
    # Register (idempotent; refreshes meta+vitals), then the full record
    # as a sync entry kind=quest-senses, then a heartbeat so /nodes age
    # tracks the feed.
    hub_post /register "{\"node_id\": $(jstr "$NODE_ID"), \"meta\": {\"device\": \"Quest 3\", \"kind\": \"quest-senses\", \"client\": \"quest_senses.sh v1\"}, \"vitals\": {\"battery_pct\": $(jnum "$pct"), \"sense\": \"quest-state\"}}" >/dev/null || return 1
    local resp
    resp="$(hub_post /sync "{\"node_id\": $(jstr "$NODE_ID"), \"kind\": \"quest-senses\", \"payload\": $record}")" || return 1
    hub_post /heartbeat "{\"node_id\": $(jstr "$NODE_ID"), \"vitals\": {\"battery_pct\": $(jnum "$pct"), \"sense\": \"quest-state\"}}" >/dev/null || return 1
    log "posted quest-senses record: $resp"
}

mic_probe() {
    local secs="${1:-3}" clip="$HOME/.quest_senses_mic_$$.m4a" meta rc size
    command -v termux-microphone-record >/dev/null 2>&1 || {
        hub_post /sync "{\"node_id\": $(jstr "$NODE_ID"), \"kind\": \"quest-senses-mic\", \"payload\": {\"ok\": false, \"err\": \"termux-microphone-record not installed (Termux:API missing)\"}}" >/dev/null
        die "termux-microphone-record not installed (Termux:API missing)"
    }
    log "recording ${secs}s mic probe…"
    termux-microphone-record -l "$secs" -f "$clip" >/dev/null 2>&1
    # termux-microphone-record returns immediately; wait for the clip to settle.
    local waited=0
    while [ $waited -lt $((secs + 10)) ]; do
        sleep 1; waited=$((waited + 1))
        if [ -f "$clip" ]; then
            local s1 s2
            s1="$(stat -c%s "$clip" 2>/dev/null || echo 0)"
            sleep 1
            s2="$(stat -c%s "$clip" 2>/dev/null || echo 0)"
            [ "$s1" = "$s2" ] && [ "$s1" != "0" ] && break
        fi
    done
    termux-microphone-record -q >/dev/null 2>&1
    if [ -f "$clip" ]; then size="$(stat -c%s "$clip")"; rc=0; else size=0; rc=1; fi
    meta="{\"ok\": $([ $rc -eq 0 ] && echo true || echo false), \"duration_s_requested\": $secs, \"bytes\": $size, \"format\": \"m4a\", \"audio_posted\": false, \"note\": \"metadata only by design\"}"
    hub_post /sync "{\"node_id\": $(jstr "$NODE_ID"), \"kind\": \"quest-senses-mic\", \"payload\": $meta}" >/dev/null || log "mic metadata post failed"
    log "mic probe: $meta"
    if [ "$KEEP_MEDIA" != "1" ]; then rm -f "$clip"; else log "kept clip at $clip (QUEST_SENSES_KEEP_MEDIA=1)"; fi
    return $rc
}

camera_probe() {
    local info photo="$HOME/.quest_senses_cam_$$.jpg" outcome size
    info=""
    if command -v termux-camera-info >/dev/null 2>&1; then
        info="$(try_cmd 8 termux-camera-info | tr -d '\n' | cut -c1-300)"
    fi
    if command -v termux-camera-photo >/dev/null 2>&1; then
        if try_cmd 20 termux-camera-photo "$photo" && [ -f "$photo" ]; then
            size="$(stat -c%s "$photo")"
            outcome="{\"ok\": true, \"route\": \"termux-api camera\", \"photo_bytes\": $size, \"photo_posted\": false}"
        else
            outcome="{\"ok\": false, \"route\": \"termux-api camera\", \"err\": \"termux-camera-photo failed — on Horizon OS the Termux:API app does not hold horizonos.permission.HEADSET_CAMERA, so Camera2 passthrough cameras are not visible to it; exact stderr captured in quest_senses run log on-device\"}"
        fi
    else
        outcome="{\"ok\": false, \"route\": \"termux-api camera\", \"err\": \"termux-camera-photo not installed (Termux:API missing)\"}"
    fi
    local payload="{\"camera_info\": $(jstr "$info"), \"probe\": $outcome, \"passthrough_camera_api\": \"separate native-app route: Camera2 + horizonos.permission.HEADSET_CAMERA on Horizon OS v74+; cannot be exercised from Termux\"}"
    hub_post /sync "{\"node_id\": $(jstr "$NODE_ID"), \"kind\": \"quest-senses-camera\", \"payload\": $payload}" >/dev/null || log "camera probe post failed"
    log "camera probe: $payload"
    [ "$KEEP_MEDIA" != "1" ] && rm -f "$photo"
}

main() {
    case "${1:---once}" in
        --once)
            post_state "$(collect_state)" || die "state post failed (see transport error above)" ;;
        --loop)
            local interval="${2:-60}"
            log "loop mode: posting every ${interval}s as node $NODE_ID to $HUB_URL (Ctrl-C / pkill -f quest_senses to stop)"
            while true; do
                post_state "$(collect_state)" || log "post failed; will retry next interval"
                sleep "$interval"
            done ;;
        --mic)
            mic_probe "${2:-3}" ;;
        --camera-probe)
            camera_probe ;;
        *)
            echo "usage: $0 [--once|--loop [secs]|--mic [secs]|--camera-probe]" >&2
            exit 2 ;;
    esac
}

main "$@"
