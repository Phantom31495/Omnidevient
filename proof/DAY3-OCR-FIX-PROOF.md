# Day 3 — OCR crash fix proof (Step 1)

**Defect (diagnosed 2026-11-25 21:17 CST):** repeating FATAL EXCEPTION: MLHandler —
`java.lang.NoClassDefFoundError: Failed resolution of: Landroidx/core/os/ConfigurationCompat`
from `com.google.android.gms.internal.mlkit_vision_common` (vision-common 17.3.0),
process death at 20:33, 20:47, 20:53, 21:10, 21:15 CST whenever the ML Kit text
recognizer initialized. Cause: ML Kit's transitive androidx.core dependency was
never a d8 input, so the class was not in the dex.

## Fix applied

1. **androidx.core in the dex.** `build.sh` now passes every jar in
   `libs/androidx/` (extracted from the androidx AARs in `libs-src/androidx/`,
   core 1.13.1 at the head) to d8 alongside the ML Kit jars.
2. **Dex reference sweep gate** (`tools/dex_ref_sweep.py`, wired into build.sh
   after apk-build-gate): defined classes in the APK's dex vs every
   androidx/google reference inside every d8 input jar; any unresolved
   reference fails the build. Documented exceptions only, each with its
   evidence recorded in the tool (GMS sign-in UI surface, CLASS-retention
   annotation phantoms, Kotlin value-class signature phantoms — and, added
   during this fix, `Landroidx/annotation/OptIn;`: referenced by core 1.13.1
   only as the markerClass type inside RuntimeInvisibleAnnotations, defined
   in no published annotation artifact — verified against annotation 1.8.2
   and every jar under libs-src/).
3. **Second hole found by the same sweep discipline:** the fused-read probe
   on v0.3.1 (code 28) ran OCR without crashing but returned
   `ClassNotFoundException: com.google.mlkit.vision.text.latin.TextRecognizerOptions`
   — that class lives in `play-services-mlkit-text-recognition-19.0.1.aar`,
   which had never been extracted into `libs/mlkit/`. Extracted its
   classes.jar to `libs/mlkit/play-services-mlkit-text-recognition-19.0.1.jar`
   (build.sh's glob picks it up; the sweep covers it).

## Harness defect found and fixed on the way

The first post-fix HANDS fusion run (v0.3.0 code 27) was **ANR-killed
mid-probe**: exit-info 2026-11-25 21:49:47, reason=ANR, subreason=BROADCAST
OF INTENT ANR (60 s goAsync window). Long probes now dispatch through the
foreground EngineService (`ProbeDispatch` + `EngineService.EXTRA_PROBE`);
ProbeReceiver hands LONG_ACTIONS to the service and returns immediately.
Shipped in v0.3.1 (code 28); every later probe in this proof set ran
through that door with no ANR.

## Device proof (v0.3.2, versionCode 29, installed via rish `pm install -r`)

- Build: BUILD OK — apk-preflight PASS, apk-build-gate GATE PASS,
  dex reference sweep PASS (10,800 defined classes, 5,273 watched
  references, 0 missing).
- Broker restarted after install (ops law): exactly one
  `omnidevient_broker`, pid 26796, uid 2000; E2 probe: binderPresent=true,
  attachedGranted=true, `id` exec exit 0 (uid=2000(shell) string).
- **Real OCR read on device:** HANDS fusion probe, control case —
  `ocrAvailability=PRESENT`, `ocrState=OCR_TEXT`, **22 pseudo-elements**
  recovered from real pixels with bounds (e.g. "Home News",
  "90+ Essential Software" — the frame's actual rendered text).
- **Crash buffer:** `Process: com.zachery.omnidevient` FATAL count = **6
  before the fix and 6 after** every fixed build (27, 28, 29) — all six
  are the pre-fix 20:33–21:15 deaths. Zero new FATAL entries for the
  fixed builds across three installs and four probe runs.
- App process survived every OCR run (pid stable per build; the only
  exits in exit-info after the fix are PACKAGE UPDATED from the
  installs themselves).

**Verdict: PROVEN.** The recognizer initializes, reads real text from
real pixels, and the process lives. The gate that would have caught the
hole now runs on every build.
