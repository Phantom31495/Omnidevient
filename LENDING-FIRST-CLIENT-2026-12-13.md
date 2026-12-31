# First lending client — Nexus OS Home, query-only (ordered 2026-12-13 01:48 CST)

## Verdict: READY TO EXECUTE, waiting for a free screen — NOT yet granted

Zachary tapped "Add Nexus OS Home as query-only lending client" at
01:48 CST. Everything is verified and staged; the grant itself has
NOT been made because the only authorized path is Omni's Crown UI
and Zachary was actively using the phone (topResumed
`com.facebook.aura/.main.AuraMainActivity`, screen on, checked
01:48, ~01:50, ~01:52 CST). Per his standing rule the screen was
not taken.

## Verified live [2026-12-13, rish/SSH + apksigner on pulled APK]

- Nexus OS Home package: `com.nexusos.home`, versionName **1.1.0**
  (110), lastUpdate 01:46:44 CST (concurrent v1.1 lane).
- Signing cert SHA-256, from the INSTALLED base.apk pulled off the
  S24 and read with apksigner: 
  `3a3c515d013f7a6ffdb007e6f05923a2049e612c4ee318ca9f5566a40647fe97`
  (CN=Nexus OS Home, O=Zachary Wade Lowman). Pulled APK MD5
  `64e7e7964cc4a55ff285d527aa6ff837`, 840,159 bytes.
- Crown: `list-owners` = OmniAdminReceiver, DeviceOwner. HOME
  holder = `com.sec.android.app.launcher` (One UI, unchanged).
  Omni pid alive; crash buffer newest Dec 7, unrelated.

## Why no non-UI path

Read from source (`src/crown/LendingStore.kt`, `Lending.kt`,
`CrownActivity.kt`, manifest): allowlist lives in app-private
`files/crown/lending-allowlist.txt` (tab-separated
pkg/cert/scopesCsv/epochMs, re-read per call). Omni is not
debuggable (`run-as`: package not debuggable), CrownActivity is
`exported=false`, and `LendingStore.put` has exactly one caller —
the Crown screen confirm dialog. Writing the file directly would
require root or a debuggable build; neither exists nor should be
created to bypass Zachary's own screen. Design working as intended.

## Exact execution when screen is free (2 minutes)

1. Open Omnidevient → Hands → Crown.
2. Scroll to "Add an app". Type `com.nexusos.home`.
3. Confirm ONLY "Ask crown status (query)" is ticked (it is the
   pre-checked default; all other scopes unticked).
4. Tap "Add with cert captured live" → confirm dialog must show
   powers `query` and cert starting `3a3c515d013f7a6ffdb007e6f05923a2…`
   → "Add to allowlist".
5. Proof then owed: allowlist shows exactly one entry
   (com.nexusos.home, query); QUERY as that client succeeds;
   a non-query op (e.g. lock) as that client is scope-DENIED;
   ledger records add + allow + deny. Exercising (b)/(c) as the
   client needs a caller running under com.nexusos.home's UID —
   Nexus OS Home does not yet bind the lending service (client
   library exists at `client/LendingClient.kt`); either wire a
   status query into Nexus Home v1.2 or build a smallest gated
   test build signed with the same key. Do not claim proof until
   observed.
6. Revoke path: Crown screen → "Revoke com.nexusos.home", one tap,
   effective next call.

## GRANTED 2026-12-13 01:59 CST (his tap 01:58: "Screen's free — add Nexus Home query-only now")

Driven via AutoJs6 UI automation on his authorized screen use:
Omni → Hands → Crown → typed `com.nexusos.home`, ONLY "Ask crown
status (query)" ticked (verified in hierarchy; all other scopes
unticked) → "Add with cert captured live" → confirm dialog showed
`Powers: query` and cert `3a3c515d013f7a6ffdb007e6f05923a2…`
(matching the verified pin) → "Add to allowlist".

Evidence:
- Allowlist shows exactly one entry: `com.nexusos.home`, powers:
  query, cert 3a3c515d013f7a6f…, added Dec 13 1:59 AM.
  Screenshots: design/shots/crown-add-confirm-2026-12-13.png,
  crown-allowlist-2026-12-13.png, crown-ledger-2026-12-13.png.
- Ledger: `Dec 13, 1:59 AM · zachary-ui · ? · com.nexusos.home ·
  ALLOW · allowlist add scopes=query`; default-deny self-test
  2:00 AM DENY for non-listed caller. Earlier 1:46 AM AutoJs6
  DENY also in ledger.
- Readback: crown still Omni DeviceOwner (list-owners), HOME
  still com.sec.android.app.launcher, Omni v2.9.0 alive pid 25102,
  crash buffer newest Dec 7 unrelated.

Still unproven (not claimed): QUERY succeeding and a non-query op
scope-denied AS com.nexusos.home's UID — Nexus OS Home does not yet
bind the lending service. Wire client/LendingClient.kt status query
into Nexus Home v1.2, then exercise + ledger-check both. A same-key
test build cannot substitute: allowlist matches package+cert, and a
same-package build would replace the launcher.

Revoke: Crown screen → "Revoke com.nexusos.home", one tap,
effective next call.
