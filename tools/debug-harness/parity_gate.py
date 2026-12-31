#!/usr/bin/env python3
"""Parity gate: an absorbed function without a parity test cannot pass.

Reads parity-registry.json (same dir). Every entry must name a test
file (relative to the omnidevient project root) that exists and
contains the entry's exact check string; grades and error classes
must come from the taxonomy in UNIFICATION-FORMAT.md; EXACT grade
additionally requires a device-smoke step. Exit 1 on any violation,
with the mechanism named per failure (no silent failure).

--selftest proves the gate bites: a synthetic registry entry with
no test must be rejected, and a valid one accepted.
"""
import json
import os
import sys
import tempfile

HERE = os.path.dirname(os.path.abspath(__file__))
PROJECT = os.path.abspath(os.path.join(HERE, "..", ".."))
TAXONOMY = {"CRASH", "ANR", "SILENT_FAILURE", "PARITY_DIVERGENCE",
            "INPUT_LOSS", "ROLE_BREAKAGE"}
GRADES = {"EXACT", "DESIGN_ONLY", "MISSING", "STAGED"}
SURFACES = {"launcher", "keyboard", "sense", "toolbox"}


def validate(entries, project=PROJECT):
    errors = []
    seen = set()
    for e in entries:
        eid = e.get("id", "<no-id>")
        if eid in seen:
            errors.append(f"{eid}: duplicate id")
        seen.add(eid)
        if e.get("surface") not in SURFACES:
            errors.append(f"{eid}: surface {e.get('surface')!r} not in {sorted(SURFACES)}")
        if e.get("grade") not in GRADES:
            errors.append(f"{eid}: grade {e.get('grade')!r} not in {sorted(GRADES)}")
        classes = e.get("error_classes") or []
        if not classes:
            errors.append(f"{eid}: no error_classes — unclassified risk cannot ship")
        for c in classes:
            if c not in TAXONOMY:
                errors.append(f"{eid}: error class {c!r} outside taxonomy")
        if e.get("grade") in ("EXACT", "STAGED"):
            tf, check = e.get("test_file"), e.get("test_check")
            if not tf or not check:
                errors.append(f"{eid}: grade {e['grade']} without parity test "
                              "(test_file/test_check missing) — gate blocks ship")
            else:
                path = os.path.join(project, tf)
                if not os.path.isfile(path):
                    errors.append(f"{eid}: test file missing: {tf}")
                elif check not in open(path, encoding="utf-8").read():
                    errors.append(f"{eid}: check {check!r} not found in {tf} "
                                  "— test renamed or deleted, parity unproven")
        if e.get("grade") == "EXACT" and not e.get("smoke_step"):
            errors.append(f"{eid}: EXACT without device-smoke step — "
                          "headless proof alone never earns EXACT")
        if not e.get("rollback"):
            errors.append(f"{eid}: no rollback named — slice cannot land")
    return errors


def selftest():
    good = [{"id": "T-OK", "surface": "launcher", "grade": "STAGED",
             "error_classes": ["PARITY_DIVERGENCE"],
             "test_file": "tests/UnifiedSearchTest.kt",
             "test_check": "exact title wins", "rollback": "delete slice"}]
    bad = [dict(good[0], id="T-BAD", test_file=None, test_check=None)]
    exact_no_smoke = [dict(good[0], id="T-EXACT", grade="EXACT")]
    ok = (validate(good) == [] and len(validate(bad)) == 1
          and len(validate(exact_no_smoke)) == 1)
    print("parity-gate selftest:", "PASS (gate bites: untested + "
          "smoke-less EXACT rejected)" if ok else "FAIL")
    return 0 if ok else 1


def main():
    if "--selftest" in sys.argv:
        return selftest()
    with open(os.path.join(HERE, "parity-registry.json"), encoding="utf-8") as f:
        entries = json.load(f)["entries"]
    errors = validate(entries)
    for err in errors:
        print("PARITY GATE FAIL:", err)
    if errors:
        print(f"parity gate: FAIL ({len(errors)} violations, {len(entries)} entries)")
        return 1
    grades = {}
    for e in entries:
        grades[e["grade"]] = grades.get(e["grade"], 0) + 1
    print(f"parity gate: PASS ({len(entries)} entries, grades {grades})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
