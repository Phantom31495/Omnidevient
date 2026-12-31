# CROWN TRANSFER — 2026-12-13 (Zachary's order 01:31 CST: "Crown transfer")

## Verdict

**The crown already sits with Omnidevient.** At the first live readback of this
run (~01:32 CST, before any action by this lane), `dumpsys device_policy`
already named `com.zachery.omnidevient/.admin.OmniAdminReceiver` as Device
Owner. No transfer was attempted by this lane — there was nothing to move.
ZA's guarded action was not opened, because Zachary was actively using the
phone (in this chat, unlocked, 19% battery) and the readback had already
answered the question. Dhizuku/Dechainer untouched. Default HOME untouched.

## Evidence (live, 2026-12-13 ~01:32–01:35 CST, via SSH + rish uid 2000)

- `dumpsys device_policy` (full capture:
  `crown-transfer-2026-12-13/dumpsys-device_policy-BEFORE.txt`):
  - `Device Owner: admin=ComponentInfo{com.zachery.omnidevient/com.zachery.omnidevient.admin.OmniAdminReceiver}`
  - `package=com.zachery.omnidevient`, `isOrganizationOwnedDevice=true`, User ID 0
  - Enabled Device Admins (User 0): Samsung KnoxGuard + Omnidevient only.
    **Ziggster Assist admin is NOT in the enabled list** (inactive).
  - Omni admin stored info: `mSupportsTransferOwnership: true`.
- `cmd device_policy list-owners` →
  `User 0: admin=com.zachery.omnidevient/.admin.OmniAdminReceiver,DeviceOwner`
- Versions: ZA **3.10.1 (3101)** installed (lastUpdate 2026-12-02 06:37);
  Omni **2.8.0 (280)** installed (lastUpdate 2026-12-12 20:04).
- Omni process alive: pid 15947, elapsed 05:27:34 at check (~20:05 start,
  right after the v2.8.0 install). ZA process not running.
- Default HOME unchanged: `com.sec.android.app.launcher` (One UI),
  `isDefault=true`. Nexus OS Home not set as HOME.
- Crash buffer tail: newest entries are 2026-12-07, unrelated
  (com.tom.rv2ide). No fresh crash.
- Accessibility roster includes OmniAccessibilityService (bound).
- Screen capture filed: `crown-transfer-2026-12-13/shots/00-screen-before.png`
  (Zachary in chat; screen not taken from him).
- ZA `crown-transfer-result.txt`: not readable via shell (permission denied
  on both CE/DE private dirs) — the in-app Status & About "Crown transfer"
  section is the readable copy, to be screenshot when the screen is free.

## When did it move? (honest bounds)

No record in memory/files through 2026-12-12 says the transfer happened —
carried-forward notes still said "ZA remains Device Owner, waits on his
word," which the live device contradicts. Those notes were stale.

- ZA exit-info: last ZA process exits 2026-12-07 15:18 (LOW_MEMORY) and
  2026-12-06 15:41 (USER REQUESTED stop). No ZA task in recents tonight.
- `/data/system/device_policies.xml` mtime: **2026-12-06 15:49** — consistent
  with a policy/ownership write that afternoon, but any policy change writes
  that file, so this is a bound, not proof of the transfer moment.
- `transferOwnership` can only be called by the then-owner (ZA) app itself,
  so the move was made through ZA (its guarded action, by Zachary or a lane
  acting for him) on/before the last ZA run — most plausibly 2026-12-06.
  Exact actor/moment: **UNKNOWN** from available evidence. Not guessed.

## What remains (Zachary's choices, none done here)

1. Screenshot ZA Status & About crown section + Omni CROWN probe for the
   in-app result lines (needs a free screen moment).
2. ZA deprecation/uninstall decision (Q10 said ZA goes after handover —
   separate decision, not executed).
3. Omni lending proxy (Dhizuku-style, case-by-case on his word, Q13).
4. Omni transfer-back path does not exist in Omni code yet; ZA's XML already
   permits being the return target (v3.10.1). Build only if he wants the
   return trip armed.
5. Policy posture: DPMS policies persisted across the move (permission
   grants enforced by Omni admin visible in dumpsys); ZA's re-assertion
   suite is inert now — Omni's equivalents are the follow-up.
