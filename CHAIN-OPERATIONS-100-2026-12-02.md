# CHAIN OPERATIONS 100 — design & catalog (written BEFORE code)

**Order:** Zachary, Omni side chat, 2026-12-02 ~03:19 CST — "100 multi
chain link operations performing deep personalization customized and
intuitive controls."

**Ships as:** Omnidevient v2.4.0 (240), on top of v2.3.0 (the Forge).

**As-built (2026-12-02):** the deliverable build is **v2.4.2 (242)** —
the chains proof forced two refinements on the way: SPEAK_LAST speaks
the previous readback's first line (≤90 chars, 15 s timeout) instead of
the full readback (v2.4.1), and READ_FOREGROUND uses a settled readback
(~2 s of polls) after a LAUNCH (v2.4.2). Final proof:
`proof/CHAINS-PROOF.md` — allOk=true, 25/25 rows.

## Design law

- A **chain** is a real runnable routine: an ordered list of steps,
  each step one verb from the step library below, each verb a call
  into an organ that ALREADY exists and is proven (Catalog,
  SystemManager, ResourceManager, Forge, A11yEngine, LaneHealth,
  HubClient, LearnedStore, SpeakBack, CallSession, EventOutbox).
  No chain invents a new mechanism; chains LINK mechanisms — that is
  what "multi-chain link" means here: every chain touches ≥2
  systems/protocols/lanes.
- **Execution:** `Chains.runChain` resolves parameters
  (defaults ← Forge-stored overrides ← caller overrides), checks the
  rung per step, runs apply → readback → verify per step (the verbs
  inherit the organs' own verified implementations), stops at the
  first failed step with the organ's own words as the reason,
  records the whole run to the EventOutbox (`CHAIN_RUN`), and files
  a record through the Routines durable queue (a LOG entry in
  `routines/queue.jsonl` — chains ride the existing routine/job
  machinery, they do not bypass it).
- **Triggers:** MANUAL (Forge Run button) · VOICE (exact trigger
  phrase, hooked into VoiceActions — chain phrases are exact-match
  only, so no built-in voice command can be shadowed) · TIME
  (daily HH:MM, param) · INTERVAL (every N minutes, param) — TIME
  and INTERVAL fire from EngineService's existing 30 s supervisor
  tick · NOTIF (notification from a watched package, param; the
  listener's privacy law holds — package name only, never content;
  per-chain cooldown param) · BOOT (BootReceiver hook).
- **Approval posture (unchanged):** chains containing an
  ask-first-class verb (force-stop another app, disable, debloat
  disable/uninstall, arbitrary shell, screen-off) are marked
  APPROVAL. They execute only from the Forge with the two-step
  arm-and-confirm tap (his explicit word at the moment of use),
  or not at all: voice gets an ASK answer, schedule/notification/
  boot skips them with the reason recorded. No chain sends an
  outward message, touches money, or does anything irreversible —
  the most destructive verb in the library (uninstall-for-user) is
  deliberately NOT a chain verb; it stays a Forge-only manual act.
- **Personalization:** every chain's parameters (trigger phrase,
  time, interval, target package, values, watch package, cooldown,
  hub title/service) are editable in the Forge's Chains section,
  with an enabled on/off per chain. Stored on-device in
  `files/chains/prefs.json`. No dead rows: held chains render as
  text with their reason, exactly like the Forge's held section.
- **Held at rung:** 4 of the 100 are held with reasons (Quest
  direct ADB, Quest cast, app hiding, app-data backup) — the same
  rungs the Forge already records. They are in the catalog so the
  count is honest: 96 runnable, 4 held, 0 faked.

## Step-verb library (all forked from existing organs)

| Verb | Organ it calls | Verify |
|---|---|---|
| READ_BATTERY / READ_STORAGE / READ_WIFI / READ_TIMEOUT / READ_FOREGROUND | commands/Catalog | the catalogue's own readback |
| READ_LOAD | system/ResourceManager.readLoad | battery + memory fields read |
| READ_SETTING ns/key | system/SystemManager.getSetting | value returned |
| FORGE_ROW rowId=value | forge/Forge.setRow | validation + settled readback (inside) |
| NIGHT mode | forge/Forge.setNightMode | `cmd uimode night` readback (inside) |
| IMMERSIVE mode | forge/Forge.setImmersive | policy_control readback (inside) |
| TRIM | system/ResourceManager.trimCaches | /data free readback before/after (inside) |
| FREEZE / UNFREEZE pkg | system/ResourceManager.setSuspendedVerified | suspended= readback (inside) |
| FORCESTOP pkg *(approval)* | system/ResourceManager.forceStopVerified | pidof absence (inside) |
| LAUNCH pkg | system/SystemManager.launchApp | foreground readback (inside) |
| APP_DETAIL pkg | forge/Forge.appDetailText | package found + version read |
| APPOP pkg op mode | system/SystemManager.setAppOp | parse readback (inside) |
| PERM pkg perm grant | system/SystemManager.setRuntimePermission | checkPermission readback (inside) |
| DEBLOAT_DISABLE pkg *(approval)* | forge/Forge.debloatDisableUser | pm list -d readback (inside) |
| DEBLOAT_RESTORE pkg | forge/Forge.debloatRestore | pm list readback (inside) |
| SHELL cmd *(approval)* | forge/Forge.quickShell (broker uid 2000) | exit=0 |
| LOGTAIL | forge/Forge.logTail (LogFox fork) | log lines returned |
| DOZE on/off | forge/Forge.forceDozeIdle | deviceidle deep readback (inside) |
| SPOOF_BATT level / RESET_BATT | forge/Forge battery spoof pair | dumpsys battery readback (inside) |
| A11Y_READ | door/A11yEngine.readCurrent | bound + elements > 0 |
| A11Y_GLOBAL name | system/SystemManager.uiGlobal → door/A11yEngine | screen-changed verification (inside) |
| OPEN_SETTINGS | commands/Catalog settings-intent | foreground readback (inside) |
| HUB_POST title/service | hub/HubClient.postJob (latch 20 s) | HTTP 2xx + job_id returned |
| HUB_JOBS | hub/HubClient.fetchJobs (latch 20 s) | HTTP 200 + board body |
| LANE | system/LaneHealth.status | plain-language status produced |
| OUTBOX | core/EventOutbox | event count read |
| NOTIF_STATE | door state file (door/notif.json) | listener state file present |
| LEARN note | core/LearnedStore.record | entry present after write |
| SPEAK text / SPEAK_LAST | voice/SpeakBack.speakAndAwait | utterance onDone (inside) |
| CALL_ROUTE phrase | call/CallSession.route | non-blank routed result |
| PLANNER phrase | brain/Planner.execute | report produced |
| SCREEN_OFF_CHECK | forge/Forge.screenOffArmed | Omni admin active |
| SCREEN_OFF *(approval)* | forge/Forge.screenOff (lockNow, own admin) | fires only from Forge confirm |
| WM_READ | broker shell `wm size` | size line returned |
| DEBLOAT_COUNT | forge/Forge.debloatList | system-app list produced |

Default target package for app-param chains is Omni itself
(`com.zachery.omnidevient`) or the CTS priv shim — safe defaults
Zachary retargets in the Forge.

## The 100

Notation: Trigger (params) → steps. Rung B = broker shell uid 2000
unless noted. **[A]** = approval class. **[HELD]** = held at rung.

### Family 1 — VOICE (trigger: exact voice phrase → … → spoken confirm)
1. **voice-battery-report** — VOICE "battery report chain" → READ_BATTERY → SPEAK_LAST. Links: voice pipeline × catalogue × TTS.
2. **voice-storage-report** — VOICE "storage report chain" → READ_STORAGE → SPEAK_LAST.
3. **voice-load-report** — VOICE "load report chain" → READ_LOAD → SPEAK_LAST.
4. **voice-foreground-report** — VOICE "what is open chain" → READ_FOREGROUND → SPEAK_LAST.
5. **voice-wifi-report** — VOICE "wifi report chain" → READ_WIFI → SPEAK_LAST.
6. **voice-timeout-report** — VOICE "screen timeout chain" → READ_TIMEOUT → SPEAK_LAST.
7. **voice-trim-and-report** — VOICE "trim and report chain" → TRIM → READ_STORAGE → SPEAK_LAST.
8. **voice-open-settings-guided** — VOICE "open settings chain" → OPEN_SETTINGS → A11Y_READ → SPEAK "Settings is open and read".
9. **voice-go-home-settle** — VOICE "go home chain" → A11Y_GLOBAL home → READ_FOREGROUND → SPEAK_LAST.
10. **voice-lane-check** — VOICE "lane check chain" → LANE → SPEAK_LAST.

### Family 2 — MORNING & EVENING (trigger: TIME, param `at`)
11. **morning-brief** — TIME 07:00 → READ_BATTERY → READ_STORAGE → READ_LOAD → HUB_POST "Morning brief". Links: sensors × resource × hub board.
12. **morning-unfreeze-self** — TIME 07:05 → UNFREEZE pkg → READ_LOAD.
13. **morning-night-auto** — TIME 07:10 → NIGHT auto → WM_READ.
14. **morning-timeout-day** — TIME 07:15 → FORGE_ROW screen-timeout =value(600000) → READ_TIMEOUT.
15. **morning-lane-report** — TIME 07:20 → LANE → HUB_POST "Morning lane report".
16. **evening-wind-down** — TIME 21:30 → NIGHT on → IMMERSIVE status → READ_SETTING global/policy_control.
17. **evening-freeze-noise** — TIME 21:35 → FREEZE pkg → APP_DETAIL pkg.
18. **evening-timeout-short** — TIME 21:40 → FORGE_ROW screen-timeout =value(60000) → READ_TIMEOUT.
19. **evening-battery-reset** — TIME 21:45 → RESET_BATT → READ_BATTERY.
20. **evening-screen-off** **[A]** — TIME 22:00 → SCREEN_OFF_CHECK → SCREEN_OFF. (Schedule skips approval chains — runs only from the Forge confirm; recorded as such.)

### Family 3 — BATTERY & LOAD (MANUAL / INTERVAL)
21. **load-snapshot** — MANUAL → READ_LOAD → LEARN "load snapshot".
22. **load-trim-relief** — MANUAL → READ_LOAD → TRIM → READ_LOAD.
23. **load-top-offender-stop** **[A]** — MANUAL → READ_LOAD → FORCESTOP pkg.
24. **battery-display-check** — MANUAL → SPOOF_BATT level(50) → READ_BATTERY → RESET_BATT → READ_BATTERY.
25. **battery-temp-watch** — INTERVAL 120 → READ_LOAD → HUB_POST "Battery/load watch".
26. **storage-relief** — MANUAL → READ_STORAGE → TRIM → READ_STORAGE.
27. **doze-now** — MANUAL → DOZE on → READ_LOAD.
28. **doze-release** — MANUAL → DOZE off → READ_LOAD.
29. **freeze-heavy-app** — MANUAL → FREEZE pkg → READ_LOAD.
30. **interval-load-log** — INTERVAL 60 → READ_LOAD → OUTBOX → LEARN "interval load logged".

### Family 4 — APP CONTROL (MANUAL)
31. **app-detail-and-learn** — MANUAL → APP_DETAIL pkg → LEARN "app detail read".
32. **app-freeze-cycle** — MANUAL → FREEZE pkg → UNFREEZE pkg.
33. **app-launch-and-read** — MANUAL → LAUNCH pkg → READ_FOREGROUND.
34. **app-force-stop-verified** **[A]** — MANUAL → FORCESTOP pkg → APP_DETAIL pkg.
35. **app-permission-cycle** — MANUAL → PERM pkg perm(POST_NOTIFICATIONS) grant → APP_DETAIL pkg.
36. **app-op-set** — MANUAL → APPOP pkg WAKE_LOCK allow → APP_DETAIL pkg.
37. **app-debloat-disable-restore** **[A]** — MANUAL → DEBLOAT_DISABLE pkg → DEBLOAT_RESTORE pkg. (Plain `pm disable` is platform-refused for protected packages on this build — v2.2.0 record; `pm disable-user` is the shell-rung verb that cycles, verified against the CTS shim 2026-12-02, restored in the same check.)
38. **app-debloat-disable** **[A]** — MANUAL → DEBLOAT_DISABLE pkg → DEBLOAT_COUNT.
39. **app-debloat-restore** — MANUAL → DEBLOAT_RESTORE pkg → APP_DETAIL pkg.
40. **app-settings-look** — MANUAL → OPEN_SETTINGS → A11Y_READ → READ_FOREGROUND.

### Family 5 — COMMS (NOTIF triggers + hub + call routing)
41. **notif-quiet-on-arrival** — NOTIF watchPkg(*) cooldown(30) → IMMERSIVE status → LEARN "quieted on notification".
42. **notif-lane-note** — NOTIF watchPkg → LANE → LEARN "notification lane noted".
43. **notif-hub-alert** — NOTIF watchPkg cooldown(60) → HUB_POST "Notification watch hit".
44. **notif-count-report** — MANUAL → NOTIF_STATE → OUTBOX → LEARN "notification state read".
45. **notif-freeze-chatter** — NOTIF watchPkg cooldown(120) → FREEZE freezePkg.
46. **hub-job-post-and-verify** — MANUAL → HUB_POST title → HUB_JOBS.
47. **hub-battery-post** — MANUAL → READ_BATTERY → HUB_POST "Battery state".
48. **hub-board-readback** — MANUAL → HUB_JOBS → LEARN "board read".
49. **outbox-digest-post** — MANUAL → OUTBOX → HUB_POST "Outbox digest".
50. **call-route-check** — MANUAL → CALL_ROUTE phrase("what is my battery") → LEARN "call route exercised".

### Family 6 — DEVICE CARE (MANUAL / INTERVAL)
51. **care-lane-health** — MANUAL → LANE → LEARN "lane health read".
52. **care-log-look** — MANUAL → LOGTAIL → LEARN "log reviewed".
53. **care-storage-check** — MANUAL → READ_STORAGE → TRIM.
54. **care-wm-check** — MANUAL → WM_READ → READ_LOAD.
55. **care-night-settle** — MANUAL → NIGHT mode(auto) → LANE.
56. **care-immersive-reset** — MANUAL → IMMERSIVE off → READ_SETTING global/policy_control.
57. **care-font-set** — MANUAL → FORGE_ROW font-scale =value(1.0) → READ_SETTING system/font_scale.
58. **care-timeout-guard** — INTERVAL 240 → READ_TIMEOUT → FORGE_ROW screen-timeout =value(2147483647) → READ_TIMEOUT. (His standing never-sleep setting, guarded.)
59. **care-quick-diagnostic** **[A]** — MANUAL → SHELL cmd("echo chain-diag-ok") → LOGTAIL.
60. **care-version-watch** — MANUAL → APP_DETAIL self → HUB_POST "Version watch".

### Family 7 — HUB-LINKED (MANUAL / TIME / INTERVAL)
61. **hub-heartbeat-report** — INTERVAL 180 → LANE → HUB_POST "Chain heartbeat".
62. **hub-job-fetch-file** — MANUAL → HUB_JOBS → OUTBOX.
63. **hub-brain-handoff** — MANUAL → PLANNER phrase("check the battery and then read the load") → HUB_JOBS.
64. **hub-state-post** — MANUAL → READ_LOAD → READ_BATTERY → HUB_POST "State snapshot".
65. **hub-outbox-note** — MANUAL → OUTBOX → HUB_POST "Outbox state".
66. **hub-lane-escalation** — MANUAL → LANE → HUB_POST "Lane state".
67. **hub-device-name-post** — MANUAL → READ_SETTING global/device_name → HUB_POST "Device name state".
68. **hub-nightly-summary** — TIME 23:00 → LOGTAIL → OUTBOX → HUB_POST "Nightly summary".
69. **hub-learn-note** — MANUAL → LEARN "hub learn note" → HUB_POST "Learned store note".
70. **hub-recovery-check** — MANUAL → LANE → LEARN "recovery checked" → HUB_POST "Recovery check".

### Family 8 — QUEST-LINKED (via the hub job board, service `quest`)
71. **quest-job-post-verify** — MANUAL → HUB_POST title("Quest task") service(quest) → HUB_JOBS.
72. **quest-state-relay** — MANUAL → READ_BATTERY → READ_LOAD → HUB_POST service(quest) "Phone state for Quest".
73. **quest-storage-relay** — MANUAL → READ_STORAGE → HUB_POST service(quest) "Phone storage for Quest".
74. **quest-lane-relay** — MANUAL → LANE → HUB_POST service(quest) "Phone lanes for Quest".
75. **quest-log-relay** — MANUAL → LOGTAIL → HUB_POST service(quest) "Phone log tail for Quest".
76. **quest-outbox-relay** — MANUAL → OUTBOX → HUB_POST service(quest) "Phone outbox state for Quest".
77. **quest-learn-relay** — MANUAL → LEARN "quest relay noted" → HUB_POST service(quest) "Phone learned note for Quest".
78. **quest-evening-relay** — TIME 21:50 → READ_SETTING global/device_name → HUB_POST service(quest) "Evening state for Quest".
79. **quest-direct-adb** **[HELD]** — Omni holds no ADB lane to the Quest: Quest control runs from the VM (quest-adb.sh) or through the hub. No phone-side route exists to fork; a settings-shaped imitation would be a hollow row.
80. **quest-cast-start** **[HELD]** — Casting is Q29-sandboxed (remote view = casting only) and starts from his tap in the cast UI; Omni has no cast API lane.

### Family 9 — FOCUS & QUIET (MANUAL)
81. **focus-immersive-on** — MANUAL → IMMERSIVE full → READ_SETTING global/policy_control.
82. **focus-immersive-off** — MANUAL → IMMERSIVE off → READ_SETTING global/policy_control.
83. **focus-grayscale-on** — MANUAL → FORGE_ROW grayscale =1 → READ_SETTING secure/accessibility_display_daltonizer_enabled.
84. **focus-grayscale-off** — MANUAL → FORGE_ROW grayscale =0 → READ_SETTING secure/accessibility_display_daltonizer_enabled.
85. **focus-freeze-distractions** — MANUAL → FREEZE pkg → LEARN "distractions frozen".
86. **focus-timeout-short** — MANUAL → FORGE_ROW screen-timeout =value(30000) → READ_TIMEOUT.
87. **focus-night-and-immersive** — MANUAL → NIGHT on → IMMERSIVE status.
88. **focus-doze** — MANUAL → DOZE on → READ_LOAD.
89. **focus-touches-off** — MANUAL → FORGE_ROW show-touches =0 → READ_SETTING system/show_touches.
90. **focus-end-restore** — MANUAL → IMMERSIVE off → NIGHT auto → FORGE_ROW grayscale =0.

### Family 10 — SAFETY & WATCH (INTERVAL / MANUAL)
91. **safety-lane-watch** — INTERVAL 30 → LANE → LEARN "lane watched".
92. **safety-log-scan** — INTERVAL 120 → LOGTAIL → LEARN "log scanned".
93. **safety-battery-guard** — INTERVAL 60 → READ_BATTERY → HUB_POST "Battery guard".
94. **safety-storage-guard** — INTERVAL 240 → READ_STORAGE → HUB_POST "Storage guard".
95. **safety-screen-off-arm** — MANUAL → SCREEN_OFF_CHECK → LEARN "screen-off arm verified".
96. **safety-notif-watch-state** — MANUAL → NOTIF_STATE → LANE.
97. **safety-outbox-watch** — MANUAL → OUTBOX → LANE.
98. **safety-freeze-abuser** — MANUAL → FREEZE pkg → APP_DETAIL pkg.
99. **safety-hide-app** **[HELD]** — Hiding needs Device Owner (dpm.setApplicationHidden) or root-mode Shizuku — rung C/root, the crown verdict stands (Forge held section, same words).
100. **safety-backup-app-data** **[HELD]** — Real app-data backup needs uid 0 read of other apps' data; Omni's rung tops out at shell (Forge held section, same words).

## Probe plan (on-device only, his 11:47 rule)

New probe action `CHAINS` → `probe/chains.json`, dispatched like
FORGE (long-action, EngineService lifetime), also added to the
in-app Suite after FORGE. The probe runs **≥2 chains per family**
where runnable, end-to-end, with probe-safe overrides (setting
chains write the value already present or restore after; app
chains target Omni itself or the CTS shim; hub chains post real
chain-marked jobs and read the board back):

- F1: voice-battery-report, voice-trim-and-report
- F2: morning-brief, evening-timeout-short (evening chain restores the timeout it set)
- F3: load-trim-relief, battery-display-check
- F4: app-freeze-cycle, app-launch-and-read
- F5: notif-count-report, hub-job-post-and-verify
- F6: care-lane-health, care-wm-check
- F7: hub-state-post, hub-job-fetch-file
- F8: quest-job-post-verify, quest-state-relay
- F9: focus-grayscale-on, focus-grayscale-off (a restoring pair)
- F10: safety-lane-watch, safety-outbox-watch
- Plus: one approval chain run UNAPPROVED from a non-Forge source
  must return ASK and change nothing (posture proof), and one
  held chain must return HELD with its reason (honesty proof).

`allOk` = every attempted chain ok AND every family covered ≥2
AND the ASK and HELD posture checks pass. PROOF-LEDGER.json is
regenerated on the phone with a `chains` entry added to the
generator. DOOR/POWERS strict-parser suite rows are expected to
read false exactly as at v2.2.1/v2.3.0 (designed states, recorded
there) — the chains row is judged by its own file.
