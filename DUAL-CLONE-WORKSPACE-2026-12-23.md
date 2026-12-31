# Omni Workspace Dual-App Clone — multiple Muse agents in synchronization
2026-12-23, Zachary order: "I need omni to run workspace dual app clone where I can use multiple muse agents in synchronization"

## Verdict
PARTIAL — core logic built + host-proven 13/13; Android provisioning
DESIGN-ONLY; on-phone clone MISSING until consent tap + proof. No install done.

## Architecture
- Omni (Device Owner crown, personal profile user 0) = workspace host.
- Managed/work profile (user 10+) = clone sandbox. Same package
  (e.g. com.facebook.aura) installed per-user = dual app, isolated data,
  separate account sign-in per agent (Merlin personal, Arthur clone, …).
- One managed profile per device is the platform floor; more agents =
  more accounts in clone, additional users if OEM/DO allows, or remote
  Muse nodes (Arthur already) syncing through ledger — clones are
  local seats, ledger is the synchronization fabric.
- Sync: append-only ledger, vector clock, deterministic convergence,
  delta payloads (DualCloneCore.Ledger). Transport: Muse Network /
  shared Space (vfs edit granted) / Omni outbound relay. Secrets never
  in ledger, never cross profiles; each agent uses own vault/connectors.
- Cycle gate: artifact + cross-verification + next queued, else
  DESIGN-ONLY/MISSING. Builder never grades own work.

## Files
- src/workspace/DualCloneCore.kt — slots, route decision, ledger, cycle gate
- src/workspace/DualCloneAndroid.kt — provisioning contract/steps
- tests/DualCloneCoreTest.kt — 13/13 PASS [verified 2026-12-23, kotlinc host]

## Routes ranked
1. Device Owner managed profile + installExistingPackage — PARTIAL, real route.
2. Samsung Secure Folder clone — Zachary fingerprint/PIN, OEM-controlled.
3. Samsung Dual Messenger — allowlist only, DESIGN-ONLY for Muse app.
4. No-owner app cloners (virtualization) — rejected: fragile, ToS/security risk.

## Next (needs Zachary tap)
Consent to provision managed profile → install clone → second sign-in →
CrossProfileApps launch proof → ledger convergence proof → EXACT.
