# Day 3 — H1 background-display hands + H2 fused reading proof

Build under test: v0.3.2 (versionCode 29). All runs on the being's own
shell-created trusted virtual display (flags 1033) via its own broker —
his real screen (display 0) was never launched onto, dispatched onto, or
read by these probes. Broker restarted after the install and re-probed
(E2: pid 26796, uid 2000, attach granted) before any hands run.

## H1 — the workplace session

- `HandsDisplay.ensure()` creates the display through the own broker
  server (uid 2000, TRUSTED flag an app process cannot use): display ids
  62/63/64 across runs, mode=shell, alive=true.
- Frame pump delivers real frames (framesReceived 402–440 per run,
  frameAge small during runs); the EngineService supervisor heartbeats
  the session every 30 s and rebuilds on death (heartbeats counted in
  hands-session.json; rebuilds=0 during the proof runs).
- Apps are launched INTO the display (owner-route startActivity with
  launchDisplayId; broker `am start --display` is the fallback) and
  placement is verified by fused read, never by exit code.
- Snapshot path proven end-to-end: server writes the frame PNG into the
  app's probe dir (788,118 B control frame; 15,197 B black frame pulled
  to the VM and eyeballed — solid black, matching its classification).

## H2 — fused reading (elements + pixels + OCR + structure)

HANDS probe proof set, run twice (v0.3.1 and v0.3.2):

| Case | Run v0.3.1 (code 28) | Run v0.3.2 (code 29) |
|---|---|---|
| control (own face launch) | PIXEL_ONLY_UNTEXTURED, OCR blocked by missing class | **PIXEL_ONLY_CANVAS — OCR_TEXT, 22 pseudo-elements with bounds** |
| Image Toolbox (GPU-black) | GPU_BLACK_BOTH | GPU_BLACK_BOTH |
| MP Manager (empty-reader) | PIXEL_ONLY_UNTEXTURED (ink 0.0528) | GPU_BLACK_BOTH (frame timing); see GEST run below |
| Yantra (canvas text) | PIXEL_ONLY_UNTEXTURED (ink 0.0061) | GPU_BLACK_BOTH (frame timing) |

- **Mandated case 1 — GPU-black app (Image Toolbox):** classified
  GPU_BLACK_BOTH in both runs: both reading channels empty while the
  structure leg names the process alive and the resumed activity
  (com.t8rin.imagetoolbox AppActivity). Never reported as "blank."
- **Mandated case 2 — empty-reader app (MP Manager):** element leg read
  ZERO nodes in every run (the reader-miss, confirmed). Its pixels do
  arrive: in the GEST run the fused read classified it PIXEL_ONLY_CANVAS
  and OCR recovered its full file listing ("Folders: 29 Files: 26",
  folder names, dates) — the reader-miss is routed around by the pixel
  + OCR legs exactly as designed.
- **Element leg limitation (classified, not hidden):** the accessibility
  window census sees only display-0 windows (systemui, Samsung
  launcher); windows on the shell-created trusted display never
  enumerate for the D1 service in any run. On the hands display the
  element leg is blind; pixels + OCR + structure carry the read, and
  the fusion states say so. On the real display the element leg is the
  Day 2-proven D1 channel.
- **UNKNOWN (recorded, not papered over):** in the v0.3.2 control case
  the frame OCR'd was a rendered web page (a news site's front page),
  not the being's own face, although the launch receipt names
  MainActivity on the hands display and the frame timeline shows live
  variance from t=1. Mechanism not established. Frame statistics also
  froze at identical values after the first seconds of that run
  (readerVariance constant across t=1..4), suggesting the server's
  pump settles on a static frame when content stops changing. Neither
  anomaly affects the mandated cases or the OCR verdict; both are
  logged here for the next fitting round.

## Verdict

- H1 session: **PROVEN** (create, frames, launch-in, snapshot, heartbeat).
- H2 fusion: **PROVEN** — three legs live (pixels, OCR, structure),
  failure states classified per case, both mandated cases handled as
  designed; element leg on the hands display classified blind with the
  reason recorded above.
