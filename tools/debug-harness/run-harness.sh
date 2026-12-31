#!/bin/bash
# Debug harness entry: launcher+keyboard unification gates, fail-loud.
# Order: parity gate (+bite selftest) -> taxonomy classifier selftest
# -> slice parity tests -> existing headless suites -> self_review
# -> apk-preflight on the shipped APK (no rebuild, no install:
# safe during a live call). Device steps are separate:
# crash_buffer_gate.sh after device smoke (UNIFICATION-FORMAT.md §5).
set -uo pipefail
cd "$(dirname "$0")/../.."
export JAVA_HOME="$HOME/jdk" PATH="$HOME/jdk/bin:$PATH"
KOTLINC="$HOME/dl/kotlinc/bin/kotlinc"
FAIL=0
step() { echo "== $1 =="; }
run() { "$@" || FAIL=1; }

step "parity gate (untested function cannot pass)"
run python3 tools/debug-harness/parity_gate.py
run python3 tools/debug-harness/parity_gate.py --selftest
step "error-taxonomy classifier"
run python3 tools/debug-harness/classify_log.py --selftest

step "slice parity tests (unification)"
OUT="$(mktemp -d)"; trap 'rm -rf "$OUT"' EXIT
if "$KOTLINC" src/unify/UnifiedSearch.kt tests/UnifiedSearchTest.kt \
     -include-runtime -d "$OUT/unified-search-test.jar" >"$OUT/k.log" 2>&1; then
  run java -jar "$OUT/unified-search-test.jar"
else
  cat "$OUT/k.log"; echo "FAIL: UnifiedSearchTest compile"; FAIL=1
fi

step "existing headless suites (tests/run-tests.sh)"
run bash tests/run-tests.sh

step "self_review (false-success classes)"
# self_review takes one file per run and does not parse .kt
# (Kotlin slices are gated by kotlinc zero-error + parity tests).
run python3 "$HOME/workspace/tools/reasoning/self_review.py" \
  tools/debug-harness/parity_gate.py
run python3 "$HOME/workspace/tools/reasoning/self_review.py" \
  tools/debug-harness/classify_log.py

step "apk-preflight (shipped v2.10.0, read-only)"
run "$HOME/bin/apk-preflight" build/omnidevient-v2.10.0.apk

echo "== harness verdict: $([ "$FAIL" -eq 0 ] && echo PASS || echo FAIL) =="
exit "$FAIL"
