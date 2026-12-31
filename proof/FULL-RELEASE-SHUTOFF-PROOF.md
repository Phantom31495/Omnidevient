# FULL RELEASE — MASTER SHUTOFF LIVE PRESS TEST (owed item 1, closed)

Build under test: **v1.0.0 (versionCode 100)** on the S24.
Run: 2026-11-29 00:33–00:47 CST. The button was pressed on the
real face on the phone's main display, with the tap injected
through the shell (rish `input tap`) — the same path a finger
takes. Two earlier taps missed and are part of this record: one
hit the background display where the face wasn't (the face task
lives on display 0), one landed above the button because the
main display's status bar shifts the layout ~100 px below the
background-display frame's proportions. Coordinates were then
verified against a live screencap of display 0
(proof/face-display0-now.png) and the press landed.

## Before the press (captured first, per the test's design)
- App pid 3654; 3 service records; broker pid 5210 (uid 2000).
- default_input_method = com.samsung.android.honeyboard/.service.HoneyBoardService
- Face on display 0: "Hub heart LIVE · 19 beats home" (screenshot).

## The press — (540, 342) on display 0
Five seconds later:
- **pid 3654 is GONE.** A new pid (25009) exists — see below.
- **EngineService is NOT running.** The only two service records
  in the new process are OmniAccessibilityService and
  OmniNotificationListener, both bound BY THE SYSTEM
  (c:android): Android rebinds an enabled accessibility service
  and notification listener into a fresh process after any
  process death. That is platform behavior, not a restart of
  the being — no engine, no face, no heart in that process.
- **The hub heart STOPPED.** The hub's own registry
  (nodes.json, read on the VM) froze the omnidevient node's
  last_seen; at +103.6 s it was still frozen (heartbeat interval
  is 30 s — three missed beats). The being was OFF.
- **Keyboard untouched:** default_input_method identical after
  the press (Samsung HoneyBoard). Shutoff.kt (read in full)
  touches nothing outside its own app: stopService →
  finishAffinity → killProcess.
- **The broker survived** (pid 5210, still answering): it is a
  separate shell-side process (app_process, uid 2000). No in-app
  button can kill it, by design — stated here, not hidden.

## Relaunch — recovery proven
- Face relaunched on display 0; the process adopted it, the
  engine restarted, and the hub registry showed the heart
  beating again within one interval (last_seen age 20.7 s).
- The Samsung keyboard opened normally over the face; a typed
  line ("full release smoke") was entered, sent, and answered by
  the relaunched being ("My heart is live — 1 beats have reached
  the hub" — the new instance's own count). Final frame filed:
  proof/face-final3.png — face up, heart LIVE, keyboard
  dismissed, phone left in its normal state.
- Side evidence from the same session: the jobs-board layer
  rendered live hub data on the release build ("Read from the
  hub at 00:05:13 · 2 job(s)": Board test A done 100%, Board
  test B failed 55%, both from ziggy_phone) —
  proof/face-final2.png.

## Verdict
**PASS.** One tap on SHUT OFF stops the being fully — engine
stopped, task finished, process ended, heart silent — and the
phone (keyboard included) is exactly as it was. Relaunch
restores the being completely. The two platform bindings that
reappear (accessibility + notification listener) are Android
holding the door channels he enabled, and they run nothing of
the being's engine.
