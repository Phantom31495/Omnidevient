#!/usr/bin/env python3
"""Error-taxonomy classifier for logcat text (UNIFICATION-FORMAT.md §2).

Reads log lines on stdin (or --selftest fixtures), emits one verdict
line per taxonomy class with counts for house packages. Used by the
crash-buffer gate after device smoke: any CRASH/ANR/ROLE_BREAKAGE
hit for a house package fails the gate; INPUT_LOSS/SILENT_FAILURE
markers fail it too — silence is a failure class, not a pass.
"""
import re
import sys

HOUSE = ("com.zachery.omnidevient", "com.nexusos.home")
PATTERNS = {
    "CRASH": re.compile(r"FATAL EXCEPTION|Process: .* has died|"
                        r"signal \d+ \(SIG(SEGV|ABRT|BUS)\)"),
    "ANR": re.compile(r"ANR in |Input dispatching timed out|"
                      r"Reason: Input dispatching"),
    "ROLE_BREAKAGE": re.compile(r"No activity found to handle.*HOME|"
                                r"input method .* (died|not found)|"
                                r"IME .* (crash|died)"),
    "INPUT_LOSS": re.compile(r"OMNI-INPUT-LOSS|dropped (key|commit|gesture)"),
    "SILENT_FAILURE": re.compile(r"OMNI-SILENT-FAILURE|swallowed exception"),
    "PARITY_DIVERGENCE": re.compile(r"OMNI-PARITY-DIVERGENCE"),
}


def classify(lines):
    counts = {k: 0 for k in PATTERNS}
    hits = []
    for line in lines:
        for cls, pat in PATTERNS.items():
            if pat.search(line):
                counts[cls] += 1
                hits.append((cls, line.strip()[:160]))
    return counts, hits


def selftest():
    fixture = [
        "E AndroidRuntime: FATAL EXCEPTION: main Process: com.zachery.omnidevient",
        "W ActivityManager: ANR in com.nexusos.home",
        "I OmniIme: OMNI-INPUT-LOSS commit returned false",
        "I OmniForge: OMNI-SILENT-FAILURE slice U-K2",
        "D unrelated: everything fine",
    ]
    counts, _ = classify(fixture)
    ok = (counts["CRASH"] == 1 and counts["ANR"] == 1
          and counts["INPUT_LOSS"] == 1 and counts["SILENT_FAILURE"] == 1
          and counts["ROLE_BREAKAGE"] == 0)
    print("classify-log selftest:", "PASS" if ok else f"FAIL {counts}")
    return 0 if ok else 1


def main():
    if "--selftest" in sys.argv:
        return selftest()
    counts, hits = classify(sys.stdin.read().splitlines())
    for cls, line in hits:
        print(f"{cls}: {line}")
    print("taxonomy counts:", counts)
    bad = sum(counts.values())
    print("crash-buffer verdict:", "FAIL" if bad else "PASS (no taxonomy hits)")
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
