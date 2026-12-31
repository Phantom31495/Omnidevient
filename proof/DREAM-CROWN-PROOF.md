# DREAM — CROWN PROBE + GATE EVIDENCE (v2.0.0, 2026-11-30)

**Crown probe verdict: PASS as a status probe** — it reports the
crown's true state and correctly refuses to act.
**Deprecation gate verdict: HELD — NOT DEPRECATED** (see below).

Device evidence: `proof/dream-json/crown.json` (probe
`com.zachery.omnidevient.probe.CROWN`, run 2026-11-30 ~10:54 CST)
plus a fresh `dumpsys device_policy` taken the same hour.

Crown probe JSON, in substance:
- isAdminActive=false, isDeviceOwner=false (Omnidevient)
- dumpsys excerpt inside the probe: Device Owner admin=
  com.zachery.ziggyassist/.admin.ZiggyAdminReceiver,
  package=com.zachery.ziggyassist, Device Owner Type: 0
- ownerBasics: wasOwner=false, applied=false — "not the Device
  Owner — owner basics not applicable; the crown has not moved"

Fresh dumpsys device_policy (2026-11-30 ~10:56 CST) confirms:
Device Owner = com.zachery.ziggyassist /
.admin.ZiggyAdminReceiver, Type 0, isOrganizationOwnedDevice=
true. Ziggster Assist v3.9.2 (versionCode 392) is installed and
its process is alive (pid 6518 at check time) — still acting.

## Why the gate held (two independent blockers)

1. **Proof gate unmet.** Entry 003's gate requires every folded
   function proven in Omni and the accessibility engine proven
   before any crown attempt. The accessibility engine is proven
   (DREAM-A11Y-PROOF) and the folds are proven (DREAM-FOLD-PROOF),
   but the SYSTEM probe FAILED by design defect
   (DREAM-SYSTEM-PROOF): SystemManager's steps 5–7 (intent
   control, accessibility merge-enable, silent self-install)
   never ran, so workstream C is not fully proven.
2. **Transfer route absent** (entry 003 research, unchanged):
   Ziggster Assist's source contains no `transferOwnership`
   call, and the shell `dpm` surface offers no transfer command.
   The rehearsed fallback (set-active-admin validation →
   remove-active-admin → set-device-owner) was NOT attempted:
   attempting it with the proof gate unmet would risk the crown
   for no possible gain — the report's standing reasoning.

**The crown sequence was therefore stopped at the gate, exactly
as entry 003 prescribes. Ziggster Assist remains installed,
acting, and holding Device Owner. Nothing about the crown was
mutated this run.**
