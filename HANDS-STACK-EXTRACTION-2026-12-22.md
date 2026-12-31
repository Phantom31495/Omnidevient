# Omni Hands stack absorption — mechanism extraction + parity checklist
Date: 2026-12-22. Zachary's order (voice): put the synthesized stack into Omni
so the separate apps are not needed; completely break down the apps
(manifest/components/permissions/assets/code), reverse-engineer into Omni.
Scope (his correction, same day): NON-COMMERCIAL / PRIVATE use assumption.
GPL private modification without distribution is permitted; PolyForm
Noncommercial permits noncommercial copy/modify; MIT reuse with attribution.
Every absorbed module is marked source+licence in its header so it can be
excised/replaced before any distribution or commercial use (Earn). NO
distribution of this build. Source trees were read as text only (execution-
risk flag on the clones): nothing of theirs was built, run, installed, or
copied file-for-file; Omni code below is fresh house synthesis of the
mechanisms, behavior-targeted at the originals.

## Backward-first (his real use)
VScreen failed 2026-12-22: on-demand service expired to loopback-only,
pairing token revoked, secondary view never popped. DroidPod foreground-only,
touch = stopping point, keyboard never stays up on foreground, continual
notification + HandsWatch flash ordered for foreground AND background.
Existing Omni organs: HandsDisplay (shell trusted virtual display via broker,
app-mode classified fallback), HandsCore 17-tool gate (scope/spend/sensitive/
secret), HandsTools dispatch, HandsWatch v2.12.4 (flash+banner+notification
7301, PARTIAL, install gated on rish). Missing: transport, per-client
identity/approval, hard display affinity, PII redaction, live preview.

## 1. Phone-MCP — Mirochill/Phone-MCP, Android 0.19.0 (vc69), fr.phonemcp, MIT (c) 2026 Mirochill
Manifest: INTERNET, ACCESS_NETWORK_STATE, WAKE_LOCK, FGS+SPECIAL_USE,
POST_NOTIFICATIONS, QUERY_ALL_PACKAGES, Shizuku API_V23. Components:
MainActivity (SEND/SEND_MULTIPLE share inbox, phonemcp://pair deep link),
AppLaunchIsolationActivity (singleTask, own affinity — nonce-bound empty
task before launching singleTask apps), PreviewActivity, RecentsRegistration
Activity, BridgeService (FGS specialUse, persistent notification + local
stop), PhoneNotificationService, PhoneAccessibilityService, ShizukuProvider.
Assets/tree: 337 files, 119 Java, relay in server/ (Node) + cloudflare/
(Worker + SQLite Durable Object), 66 tools/62 ops catalog.
Mechanism: phone dials OUTBOUND WebSocket to owner's personal relay; relay
exposes HTTPS /mcp with OAuth to the AI client; pairing one-use link/QR.
Per-session virtual display (VirtualEngine: ImageReader RGBA, PUBLIC|
PRESENTATION|OWN_CONTENT_ONLY app flags; shell path adds hidden TRUSTED/
OWN_DISPLAY_GROUP/ALWAYS_UNLOCKED), independent command lanes per session,
same-session serialized, exact session/display/window guards. TLS to relay,
NOT E2E against relay operator (their own disclosure).
Privilege rung: accessibility + Shizuku shell for trusted display/input.
Failure modes: relay down = no route (but no listener to expire); relay
operator sees content; app-mode display black on some compositors.
Absorb: outbound-relay transport shape, per-session display binding,
serialized same-session lane, pairing-token identity. Grade target PARTIAL
(no Cloudflare relay deployed; Omni dials a relay URL Zachary configures).

## 2. Android Remote Control MCP (ARC) — danielealbano, GPL-3.0-or-later
Manifest: INTERNET, FGS specialUse+dataSync+location, boot, notifications,
QUERY_ALL_PACKAGES (+Samsung GET_APP_LIST), KILL_BACKGROUND_PROCESSES,
camera/mic, location, contacts, phone/SMS/calendar, WiFi, media. Components:
McpServerService (FGS), ArcTunnelEnrollService (dataSync), accessibility +
notification listener, Boot/PackageReplaced receivers, AdbConfigReceiver +
AdbServiceTrampolineActivity gated android.permission.DUMP (adb-shell-only
headless config), ApprovalActivity, ElevationApprovalActivity/Receiver,
EventChannelService, WakeScreenActivity, ShizukuProvider (disabled default).
Tree: 1517 files, 1119 Kotlin, privacy/ + privacy-benchmark/, e2e-tests.
Mechanism: on-phone MCP server (98 tools), free E2E-encrypted outbound HTTPS
tunnel — ONLY signed upstream builds may enroll (refuses own builds), else
Cloudflare/ngrok/LAN. Privacy Mode: on-device PII detection redacts before
data reaches AI provider (ScreenshotRedactor, PrivacyToolGate, model
downloader). Compact numbered screen state, token-cost discipline.
Privilege: accessibility; Shizuku optional elevation with approval.
Failure: tunnel enrollment is upstream-gated — cannot be absorbed as-is;
privacy ML model is a download, not code we take.
Absorb: one-transport tunnel shape (merged with Phone-MCP relay), PII
redaction layer (deterministic pattern layer; ML detector NOT absorbed),
approval-activity pattern, DUMP-gated config idea (noted, not built).
Grade target PARTIAL (redaction deterministic-only; no ARC tunnel).

## 3. Oktobot Phone Control MCP — seko121, PolyForm Noncommercial 1.0.0
Manifest: INTERNET, notifications (+POST_PROMOTED_NOTIFICATIONS), FGS
specialUse, WAKE_LOCK, REQUEST_IGNORE_BATTERY_OPTIMIZATIONS; queries
Shizuku/Shizuku+/Stellar packages. Components: MainActivity (PiP),
RootBridgeProvider, Shizuku+Stellar providers, ScreenAccessibilityService,
SettingsActivity, BackendProbeActivity + ViewerActivity (DUMP-gated, PiP
preview), VirtualScreenForegroundService ("Virtual display and local MCP
server"). Tree: 266 files, 114 Kotlin, PrivilegedDisplayEngine,
ShizukuBackend, VirtualScreenMotionEvents, LiveDisplayView.
Mechanism: authenticated MCP on phone, input confined to virtual display,
NEVER falls back to main screen; exclusive control leases; local touch
revokes remote control immediately; optional frpc/cloudflared tunnel.
Privilege: root or Shizuku. Failure: local listener expiry class (same as
VScreen) unless tunnel on.
Absorb: hard display affinity law + exclusive lease + touch-revokes.
Grade target PARTIAL (host-proven logic; on-phone proof gated on rish).

## 4. Mimic — khimaros/mimic 0.9.0, GPL-3.0
Manifest: boot, INTERNET, FGS specialUse, notifications, optional
SYSTEM_ALERT_WINDOW (approval overlay; a11y overlay fallback), queries
launcher/VIEW (no QUERY_ALL_PACKAGES). Components: MainActivity,
MimicService (accessibility), HostService (FGS localhost REST+MCP),
CommandReceiver (disabled default, token-gated intent actions), BootReceiver.
Tree: 95 files, 14 Kotlin (~2785 lines): TokenStore, Protocol, Permissions,
NodeTree, Mcp, HostService, Commands.
Mechanism: per-client tokens in app-private prefs (hash-side identity),
pairing = one-time code redeemed at unauthenticated POST /pair mints token
and closes window; legacy long-lived token GUI-minted; mint/revoke GUI-only
(remote client cannot mint or revoke peers). Per-token approval: allow/deny
rules per token id, exact (class,app) beats (class,*) wildcard, else token
mode allow_all/ask/deny; ask -> permission_required, client retries after
approval; status/pair exempt. Loopback default, LAN opt-in, token header.
Privilege: accessibility only. Failure: loopback reachable by any local
app — token, not socket, is the boundary (their own note).
Absorb: per-client token registry (hashed), pairing-code mint, rule
resolution exact>wildcard>mode, permission_required retry semantics.
Grade target PARTIAL.

## 5. VirtualStage — Linoleic/VirtualStage io.github.linoleic.virtualstage, GPL-3.0
Manifest: QUERY_ALL_PACKAGES, INTERNET, boot, notifications, WAKE_LOCK,
FGS specialUse, SYSTEM_ALERT_WINDOW, WRITE_SECURE_SETTINGS; Xposed module
meta (full mode). Components: MainActivity, Stage/QuickStage QS tiles,
FloatingPreviewService (PiP overlay), BootCompletedReceiver, FileProvider,
ShizukuProvider. Tree: 190 files, daemon/ (VirtualDisplayPool, EglSurface
Scaler, H264/JPEG, InputInjection), hook/ (system_server), ui/ PreviewUi.
Mechanism: moves tasks to isolated virtual displays; Shizuku lite mode =
daemon in Shizuku UserService, binary stream over socketpair, no TCP;
60fps hardware H.264 preview (MediaCodec video/avc, SPS/PPS/frame/orientation
packets, TextureView) with JPEG fallback (sequence-deduped frames), GPU
downscale via EGL OES pass, multi-touch + Back injection, AppOps audio
mute, allowlisted Virtual ADB Bridge, idle slot reaping. Full mode root+
LSPosed (lock-screen keep-alive, blackout) — NOT absorbable unrooted.
Privilege: Shizuku lite / root+LSPosed full. Failure: encoder limits,
HyperOS security-settings gate, teardown ordering strictness.
Absorb: preview pacing/drop policy + codec selection (H264>JPEG fallback),
frame-age honesty, idle reaping shape. Full H264 pipeline NOT in this build.
Grade target PARTIAL/DESIGN-ONLY for 60fps claim until on-phone frames prove.

## Parity checklist (before code)
[ ] Outbound relay: phone dials out, no listening socket; reconnect backoff;
    frames hello/tool_call/tool_result/ping, sequenced; same-session serial.
[ ] Tool calls tagged display_id; background session + dead display =
    REFUSE, never main-screen fallback; foreground only when explicitly
    marked foreground=true.
[ ] Exclusive lease; local touch after lease grant revokes control.
[ ] Per-client hashed tokens; pairing code one-time mint; GUI/operator-only
    mint+revoke; rules exact (class,app) > (class,*) > mode; ask ->
    permission_required + single-use approval retry.
[ ] PII redaction on every result leaving the phone (email/phone/card/OTP/
    SSN patterns); spend/sensitive/secret gates unchanged.
[ ] Preview: 60fps pacing budget, drop-late-frames, H264/JPEG selection,
    frame age + achieved fps displayed, never claim 60 unproven.
[ ] HandsWatch flash + continual notification 7301 cover relay foreground
    AND background sessions; touch stopping point; foreground keyboard rule
    (type via set-text path already in drive lane; relay type_text marked).
[ ] Host tests for every pure mechanism; APK preflight/self_review gates;
    install/on-phone proof only if rish live (probe 2026-12-22: SSH closed).

## Build result 2026-12-22 — Omnidevient v2.13.0 (2130) PARTIAL
APK build/omnidevient-v2.13.0.apk 28,179,396 B. Manual pipeline GATE PASS
(preflight/align/sign v3/manifest/elf16k, dex sweep missing 0, 498 classes).
All headless tests pass incl. HandsStackCore 43/43, HandsCore 39/39.
Install/on-phone proof GATED: rish probe 2026-12-22 SSH "Connection closed"
exit 255 (twice); DroidPod has no install route; foreground not driven.
No EXACT grades — host simulation caps PARTIAL per doctrine.

Grades per mechanism:
- Phone-MCP outbound relay + per-session display binding: PARTIAL
  (WS client + frame protocol + serialized dispatch built/host-tested;
  no relay deployed/configured, no on-phone session proof; 66-tool
  catalog NOT absorbed — Omni 17-tool surface carries over relay).
- ARC tunnel + PII redaction: PARTIAL (one-transport outbound shape;
  deterministic redaction on every non-screenshot result; ML privacy
  detector and upstream-gated E2E tunnel NOT absorbed — named).
- Oktobot never-fallback + lease + touch-revokes: PARTIAL
  (affinity/lease logic host-proven 43 tests; background launch routes
  into HandsDisplay; on-phone display-death proof owed).
- Mimic per-client tokens/pairing/approval rules: PARTIAL
  (hashed registry, one-time pairing, exact>wildcard>mode,
  permission_required retry; operator GUI for mint/revoke/approve
  NOT built — prefs/operator path only).
- VirtualStage 60fps preview: PARTIAL pacing/codec-selection logic +
  preview activity presenting snapshots with achieved-fps/frame-age
  honesty; H.264 MediaCodec pipeline DESIGN-ONLY (not built, not
  claimed); 60fps unproven until on-phone frames.
- HandsWatch flash + continual notification: PARTIAL (wired into relay
  dispatch foreground+background; v2.12.4 organ still install-gated).

Remains: rish revival (Termux sshd, his tap) -> install v2.13.0 ->
on-phone proof (relay connect, bg launch/look, display-death refusal,
touch revoke, preview fps) -> relay deployment + client pairing ->
approval GUI -> H264 preview pipeline. Licence scope: private/
noncommercial only, modules marked, notices in
assets/hands-stack-notices.txt, excise before distribution/Earn.

## Addendum 2026-12-22 — Oktobot removed (Zachary's order)
Oktobot removed from rebuild source list. Affinity/lease/touch-revoke
mechanism retained as house mechanism under Zachary's never-fallback
rule; source attributions in src/hands/* and assets/hands-stack-notices.txt
replaced with house naming. Backups: ~/.nexus/rollback/2026-12-22-oktobot-removal/.
Section 3 above remains dated history of what was studied, not a live source.
