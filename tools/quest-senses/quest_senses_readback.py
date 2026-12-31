#!/usr/bin/env python3
"""quest_senses_readback.py — VM-side proof/reader for the Quest senses feed.

Reads the hub (this VM, 127.0.0.1:8443) and reports:
  * the quest node's registration + age (GET /nodes)
  * the latest kind=quest-senses sync record (GET /sync-log?node_id=...)
  * any quest-senses-mic / quest-senses-camera probe records
  * a staleness verdict for the state feed:
        FRESH  age <= 150s   (2.5x the 60s prototype interval)
        STALE  150s < age <= 600s
        DEAD   age > 600s, or no record at all
    Exit code: 0 FRESH, 1 STALE, 2 DEAD/none, 3 hub unreachable.

The hub secret is read from HUB_SECRET_FILE (default
~/workspace/tools/hub-sync/.hub_secret) and never printed.

Usage: quest_senses_readback.py [--node quest_3] [--json]
"""
import argparse
import json
import os
import sys
import time
import urllib.request

FRESH_S = 150
DEAD_S = 600


def hub_get(secret, path):
    req = urllib.request.Request(
        "http://127.0.0.1:8443" + path,
        headers={"Authorization": "Bearer " + secret},
    )
    with urllib.request.urlopen(req, timeout=10) as resp:
        return json.loads(resp.read().decode("utf-8"))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--node", default="quest_3")
    ap.add_argument("--json", action="store_true")
    args = ap.parse_args()

    secret_file = os.environ.get(
        "HUB_SECRET_FILE",
        os.path.expanduser("~/workspace/tools/hub-sync/.hub_secret"),
    )
    try:
        with open(secret_file, encoding="utf-8") as f:
            secret = f.read().strip()
    except OSError as e:
        print(f"cannot read hub secret file {secret_file}: {e}", file=sys.stderr)
        return 3

    try:
        nodes = hub_get(secret, "/nodes")
        log = hub_get(secret, f"/sync-log?node_id={args.node}&limit=500")
    except Exception as e:  # noqa: BLE001 — report any hub failure plainly
        print(f"hub unreachable: {type(e).__name__}: {e}", file=sys.stderr)
        return 3

    node = next((n for n in nodes.get("nodes", [])
                 if n.get("node_id") == args.node), None)
    entries = log.get("entries", [])
    state = [e for e in entries if e.get("kind") == "quest-senses"]
    probes = [e for e in entries
              if e.get("kind") in ("quest-senses-mic", "quest-senses-camera")]
    latest = state[-1] if state else None
    now = time.time()
    age = (now - latest["ts"]) if latest else None
    if latest is None:
        verdict = "DEAD (no quest-senses record on the hub)"
        rc = 2
    elif age <= FRESH_S:
        verdict, rc = "FRESH", 0
    elif age <= DEAD_S:
        verdict, rc = "STALE", 1
    else:
        verdict, rc = "DEAD (record too old)", 2

    if args.json:
        print(json.dumps({
            "node": node, "latest_state": latest,
            "probes": probes[-5:], "age_s": age, "verdict": verdict,
        }, indent=2))
        return rc

    print(f"node {args.node}: " + (
        f"registered, last_seen {int(node['age_s'])}s ago, vitals={node.get('vitals')}"
        if node else "NOT registered on the hub"))
    if latest:
        p = latest.get("payload", {})
        print(f"latest quest-senses record: ts={latest['ts']} "
              f"({time.strftime('%Y-%m-%d %H:%M:%S UTC', time.gmtime(latest['ts']))}), "
              f"age={int(age)}s, verdict={verdict}")
        print(json.dumps(p, indent=2))
    else:
        print(f"no quest-senses state record yet. verdict={verdict}")
    for pr in probes[-5:]:
        print(f"probe {pr.get('kind')} @ {pr['ts']}: "
              f"{json.dumps(pr.get('payload', {}))[:300]}")
    return rc


if __name__ == "__main__":
    sys.exit(main())
