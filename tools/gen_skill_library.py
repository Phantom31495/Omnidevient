#!/usr/bin/env python3
"""Generate assets/skills.json — the Code Library's skill entries.

Zachary's order 2026-12-13: "edit the code resource with new skills".
Every custom skill under ~/workspace/custom-skills/ gets one entry in
Omni's on-device Code Library, so the skill families stop being
decorative islands (ECOSYSTEM-MAP-2026-12-02) and gain a consumer.

Data-driven by design: the next skills wave is a re-run of this
script, not a code edit. Only the skill's NAME + DESCRIPTION are
distilled into the APK — never the SKILL.md body (bodies can carry
house operational detail that does not belong in a shipped binary).
Descriptions are scrubbed for secret-shaped strings before writing.

Payloads: where a skill implies a harmless read-only on-device
command, that command is the entry's payload and runs on tap.
Everything else is a readable knowledge card — never a dead tap.
"""
import json
import os
import re
import sys

SKILLS_DIR = os.path.expanduser("~/workspace/custom-skills")
OUT = os.path.join(os.path.dirname(__file__), "..", "assets", "skills.json")

# Harmless, read-only on-device commands a skill implies. Keyed by
# skill directory. Anything not listed here is a knowledge card.
PAYLOADS = {
    "local-apk-lab": "pm list packages | wc -l",
    "local-backups": "df -h /storage/emulated/0 | tail -1",
    "local-shizuku-bridge": "getprop ro.product.model; getprop ro.build.version.release",
    "local_android_privileged_access": "id; getprop ro.build.version.sdk",
    "local-termux-platform": "ls /data/data/com.termux/files/home | head -20",
    "local-wireless-adb-pairing": "getprop service.adb.tcp.port; settings get global adb_wifi_enabled",
    "local-quick-settings-tiles": "settings get secure sysui_qs_tiles",
    "local-device-owner-sharing": "dumpsys device_policy | grep -i -m 5 owner",
    "local-vpn-traffic-capture": "settings get global private_dns_mode; settings get global private_dns_specifier",
    "local-visual-design": "wm size; wm density",
    "local-zerotap": "dumpsys window windows | grep -m 3 mCurrentFocus",
    "local-argus-automation": "dumpsys alarm | grep -c 'RTC_WAKEUP'",
    "local-cbh-apk-redteam-pipeline": "pm list packages -3 | wc -l",
    "local-cbh-evidence-hygiene": "date; getprop ro.product.model",
    "local-cbh-hunt-tls-network": "settings get global private_dns_mode",
}

SECRET_SHAPE = re.compile(
    r"(password|passwd|storepass|keypass|secret|token|api[_-]?key)\s*[:=]\s*\S+",
    re.IGNORECASE,
)


def parse_skill(path):
    """Return (name, description) from frontmatter, else heading+para."""
    try:
        text = open(path, encoding="utf-8", errors="replace").read()
    except OSError:
        return None, None
    name = desc = None
    if text.lstrip().startswith("---"):
        fm = text.lstrip()[3:].split("\n---", 1)[0]
        lines = fm.splitlines()
        for i, line in enumerate(lines):
            if line.startswith("name:"):
                name = line[5:].strip().strip('"\'')
            elif line.startswith("description:"):
                desc = line[12:].strip().strip('"\'')
                if desc in (">", ">-", "|", "|-", ""):
                    # YAML block scalar: indented continuation lines.
                    parts = []
                    for cont in lines[i + 1:]:
                        if cont.startswith((" ", "\t")) and cont.strip():
                            parts.append(cont.strip())
                        elif cont.strip():
                            break
                    desc = " ".join(parts)
    if not desc:
        body = re.sub(r"^---.*?^---", "", text, flags=re.S | re.M)
        for para in re.split(r"\n\s*\n", body):
            p = " ".join(para.split())
            if len(p) > 40 and not p.startswith("#") and not p.startswith("|"):
                desc = p
                break
    if not name:
        m = re.search(r"^#\s+(.+)$", text, re.M)
        name = m.group(1).strip() if m else None
    return name, desc


def humanize(dirname, fm_name):
    base = fm_name or dirname
    base = re.sub(r"^(local[-_])", "", base)
    base = re.sub(r"^(cbh[-_]|gamedev[-_])", "", base)
    words = re.split(r"[-_\s]+", base)
    out = []
    for w in words:
        if not w:
            continue
        out.append(w.upper() if w.lower() in
                   {"cbh", "apk", "adb", "xss", "sqli", "ssrf", "csrf", "idor",
                    "jwt", "oauth", "saml", "xxe", "rce", "lfi", "ato", "mfa",
                    "k8s", "iam", "vpn", "tls", "dns", "api", "ui", "ux", "ai",
                    "llm", "rag", "grpc", "nosqli", "ssti", "cors", "osint",
                    "xr", "bb", "m365", "ios", "dom", "ldap", "aspnet"}
                   else w.capitalize())
    return " ".join(out)


def category(dirname):
    if dirname.startswith("local-cbh"):
        return "Security"
    if dirname.startswith("local-gamedev"):
        return "Gamedev"
    return "House/Ops"


def plain_summary(desc, limit=180):
    if not desc:
        return "House skill — open for what it does."
    s = " ".join(desc.split())
    # First sentence, plain words up front.
    m = re.match(r"(.+?[.!])\s", s)
    if m and len(m.group(1)) >= 30:
        s = m.group(1)
    if len(s) > limit:
        s = s[:limit].rsplit(" ", 1)[0] + "…"
    return s


def main():
    entries = []
    skipped = []
    for dirname in sorted(os.listdir(SKILLS_DIR)):
        skill_md = os.path.join(SKILLS_DIR, dirname, "SKILL.md")
        if not os.path.isfile(skill_md):
            if dirname != "INDEX.md":
                skipped.append(dirname)
            continue
        fm_name, desc = parse_skill(skill_md)
        desc = " ".join((desc or "").split())
        if SECRET_SHAPE.search(desc):
            desc = SECRET_SHAPE.sub("[redacted]", desc)
        cat = category(dirname)
        payload = PAYLOADS.get(dirname, "")
        entries.append({
            "id": "skill:" + dirname,
            "name": humanize(dirname, fm_name),
            "category": cat,
            "summary": plain_summary(desc),
            "detail": desc[:600],
            "payload": payload,
            "source": dirname,
        })
    entries.sort(key=lambda e: (e["category"], e["name"].lower()))
    doc = {
        "generatedBy": "tools/gen_skill_library.py",
        "note": "One entry per custom skill. Descriptions only — "
                "skill bodies never ship in the APK.",
        "count": len(entries),
        "entries": entries,
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        json.dump(doc, f, indent=1, ensure_ascii=False)
    by_cat = {}
    for e in entries:
        by_cat[e["category"]] = by_cat.get(e["category"], 0) + 1
    print("skills.json:", len(entries), "entries", by_cat,
          "payloads:", sum(1 for e in entries if e["payload"]),
          "skipped(no SKILL.md):", skipped)
    return 0


if __name__ == "__main__":
    sys.exit(main())
