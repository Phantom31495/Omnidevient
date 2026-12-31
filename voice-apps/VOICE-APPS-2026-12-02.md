# VOICE APPS — better voice apps for Omni (Zachary's order, 2026-12-02 ~05:01 CST)

His clarification: "I mean download better apps." Deliverable = better voice
**apps** downloaded + installed on the S24, wired to Omni where a lane exists.
Model-file research stands as supporting selection evidence
(`MODEL-SURVEY-NOTES-2026-12-02.md`, same folder).

## BEFORE (live baseline, 2026-12-02 ~05:02 CST)
Phone had NO third-party voice apps. Voice stack was: Google TTS
(`tts_default_synth=com.google.android.tts`), Google recognition service
(`voice_recognition_service=com.google.android.tts/…GoogleTTSRecognitionService`),
Samsung TTS/Bixby on-device packages, Google Voice Access, AutoJs6 Macaw
speech plugin. Package count 716. Omni's own organs: VoiceGate +
CallActivity on Android SpeechRecognizer; SpeakBack on Android TTS
(system default engine) — i.e. Omni was only as good as Google's stock
recognizer/voice, with the platform recognizer's short-utterance limits
documented in the 2026-11-13 streaming-voice study.

## INSTALLED (3) — official sources only, free only, signature/hash verified

### 1. Dicio 4.2 — the ASR + wake-word + assistant upgrade ⭐
- Package `org.stypox.dicio` (19), GPL-3.0, fully free.
- Source: F-Droid main repo, `https://f-droid.org/repo/org.stypox.dicio_19.apk`,
  38,037,561 B, sha256 `f17270a0e8809a7c076a423e39cdbdd86dc487e881762eafca57e03f82258e80`,
  signed by F-Droid (per-app key f18a3aa2…).
- What it is: open-source voice assistant. Offline **Vosk** STT (small
  per-language models ~50 MB, auto-downloaded in-app), skills (open app,
  timer, weather, search, media, flashlight…), **OpenWakeWord built in**
  ("Hey Dicio", custom .tflite wake models importable), speaks through the
  system TTS engine.
- Why better than what Omni had: fully offline recognition with no
  network round-trip and no platform short-utterance session cap of the
  Google service; a real wake word; an assistant that can also *consume*
  FUTO as its external recognizer.
- **The lane Omni uses — WIRED:** Dicio declares a system
  `android.speech.RecognitionService` (`org.stypox.dicio/.io.input.stt_service.SttService`,
  proven in its resolver table). `settings put secure voice_recognition_service`
  now points at it (read back ✓). Omni's VoiceGate handoff and CallActivity
  both call `SpeechRecognizer.createSpeechRecognizer()`, which resolves to
  the system default recognition service — so Omni's ears now run on
  Dicio's offline Vosk instead of Google's service, with **no Omni rebuild**.
  Rollback: `settings put secure voice_recognition_service com.google.android.tts/com.google.android.apps.speech.tts.googletts.service.GoogleTTSRecognitionService`.
  Caveat, stated plainly: Dicio downloads its Vosk model in-app on first
  use; until that first-run download completes, recognition through the
  service cannot succeed (Omni's gate logs recognizer errors honestly).
- Smoke: installed Success (first attempt, broker rung); versionName 4.2
  read back; launched (pid 8728, alive). ✓

### 2. FUTO Voice Input v2.1 — the dictation upgrade
- Package `org.futo.voiceinput` (375), FUTO Source First License 1.0 —
  free to use, no feature lock (optional paid licence is a donation-class
  ask; nothing was bought).
- Source: FUTO's own F-Droid repo (`https://app.futo.org/fdroid/repo/voice-375.apk`),
  81,886,314 B, sha256 `9a211fb743a3690388519b5a5cfcb88f919555b7f858ea914329abb52e7e4272`
  — **matches the repo index-v1.json hash exactly**; signed by FUTO's repo
  key (cert SHA-256 743fad58…).
- What it is: offline **Whisper** dictation (tiny.en 39M built into the
  APK; base/small + asr4all/Parakeet/Nemotron models downloadable in-app).
  Answers `ACTION_RECOGNIZE_SPEECH` intents and provides a voice IME.
  It does NOT expose a SpeechRecognizer RecognitionService (its own README
  says so; the TEST-category service in its manifest is not a usable lane).
- Why better: Whisper-class accuracy for dictation anywhere on the phone,
  fully offline — far beyond the stock voice-typing Omni's user had.
- **How Omni uses it — partially wired, honestly split:**
  - WIRED: its voice IME is **enabled** (`ime enable …VoiceInputMethodService`,
    read back in `ime list` ✓) — additive; the default keyboard is unchanged
    (Samsung HoneyBoard). Any app, Omni's face included, can raise it as the
    voice input method.
  - LANE AVAILABLE, not yet a code path: Omni's chain engine / intents can
    fire `RecognizerIntent.ACTION_RECOGNIZE_SPEECH` and FUTO will answer it
    (floating dictation window). Omni's current code does not fire that
    intent — its recognizer path is SpeechRecognizer (now Dicio-backed).
    Wiring FUTO into a chain verb is a small Omni code change, recorded
    here as the next step, not claimed as done.
  - Note: FUTO is unreachable from Samsung Keyboard's mic button (Samsung
    hardcodes its own); reachable from its IME and the intent.
- Smoke: installed Success (first attempt); versionName v2.1 read back;
  settings activity launched (pid 8753, alive); IME declared with
  BIND_INPUT_METHOD in its resolver table ✓.

### 3. SherpaTTS 3.4 — the voice-out upgrade (neural TTS engine)
- Package `org.woheller69.ttsengine` (34), GPL-3.0 app on sherpa-onnx
  (Apache-2.0), free.
- Source: official F-Droid repo, `https://f-droid.org/repo/org.woheller69.ttsengine_34.apk`,
  91,192,482 B, sha256 `cd309af4a915b5f94c80b243da897c2b38db20068f4c7e92f8d133a985673fc7`,
  signed by the F-Droid key (cert SHA-256 ee03d0e5…, F-Droid's known cert).
- What it is: a **system TTS engine** (TextToSpeechService) running
  sherpa-onnx **Piper/Coqui VITS neural voices** offline; voices download
  in-app from HuggingFace (Piper medium ≈63 MB/voice); custom Piper
  .onnx + tokens.txt can be sideloaded.
- Why better than what Omni had: Omni's SpeakBack speaks through the
  Android TTS default — stock Google voices. A Piper-medium neural voice
  is the naturalness step up, fully offline, and swappable per-voice.
- **How Omni uses it — registered, default-switch HELD on purpose:**
  engine registration proven in the resolver table (CHECK_TTS_DATA,
  CONFIGURE_ENGINE, INSTALL_TTS_DATA, GET_SAMPLE_TEXT). The app ships
  **voiceless**: no voice exists until the in-app first-run download.
  Switching `tts_default_synth` now would point Omni (and everything
  else) at an engine with nothing to say — so the default stays Google
  TTS until a Piper voice is downloaded in SherpaTTS (his tap through
  its Manage Languages screen, or the Agent-VScreen lane). One command
  completes the wiring afterwards:
  `settings put secure tts_default_synth org.woheller69.ttsengine`
  (rollback: `… put secure tts_default_synth com.google.android.tts`).
- Smoke: installed Success (first attempt, after one staging fix — see
  below); versionName 3.4 read back; launched (pid 6049, alive) ✓.
  Synthesis itself is NOT yet proven — no voice model exists on the
  phone yet; stated plainly rather than claimed.

## SURVEYED AND NOT INSTALLED (with reasons)
- **RHVoice 1.18.5** (F-Droid) — system TTS engine, but HMM statistical
  voices: intelligible, robotic. Not an upgrade in naturalness over
  Google TTS for an assistant voice. Skipped.
- **VoxSherpa v4.0** (GitHub/Play) — on-device Kokoro-82M + Piper engine;
  Play build carries ads, GitHub APK asset/size unverified in the survey.
  Skipped: SherpaTTS covers the engine need from a verified source;
  Kokoro remains Omni's own model-lane candidate (survey notes).
- **HayaiTTS** — wide sherpa catalog as a system engine, but package name
  and APK size unverified in the survey. Skipped on provenance.
- **TTS Server (jing332)** — an aggregator/forwarder (Edge TTS online +
  local engines), not an on-device engine; current official APK URL and
  licence unverified. Skipped on provenance + online dependence.
- **dev.kokoro.tts** (F-Droid) — a TTS *driver* that needs a self-hosted
  Kokoro server; no on-device model. Skipped.
- **Wake-word apps as a category** — no credible free standalone found;
  Dicio's built-in OpenWakeWord covers the need instead.

## INSTALL MECHANICS (for the record)
Route per APK: VM download (official URL) → sha256 + apksigner verify →
Termux home via SSH → `/sdcard/Download` → rish `cp` to `/data/local/tmp`
→ `pm install`. One failure, diagnosed not retried blindly: the first
SherpaTTS attempt tried `cp` straight from Termux's private dir as shell —
SELinux refuses shell reads of another app's private data, pm threw, and
the outcome check (`pm list packages` = absent, tmp file = absent)
confirmed nothing had installed before the corrected route succeeded.
All three final installs returned **Success on the first corrected
attempt**. Package count after: **719** (716 + 3), re-read live.

## SUPPORTING MODEL RESEARCH (selection evidence, not the deliverable)
`MODEL-SURVEY-NOTES-2026-12-02.md`: sherpa-onnx runtime is now v2.0.3;
Kokoro v1.0-int8 supersedes en-v0_19 for Omni's own future TTS lane;
Piper int8 is the lean pick; KWS Zipformer (open-vocabulary keywords.txt)
is the wake-word model if Omni grows its own. No Snapdragon 8 Gen 3 published RTF exists for any of these.
UPDATE (benchmark lane reported 2026-12-02 ~05:10 CST, measured in
Termux on this phone; full results ~/voice-bench/RESULTS.md on the
phone, summary appended to MODEL-SURVEY-NOTES-2026-12-02.md):
Piper lessac-medium RTF 0.604 / ~209 MB RSS (best TTS — the voice class
SherpaTTS serves); Matcha+vocos 0.696; Kokoro fp32 2.511 = slower than
real time, not viable live here; streaming Zipformer 20M int8 RTF
0.252 / 94.5 MB RSS but dropped the first ~2 s of the test utterance;
Silero VAD 0.040. ASR+TTS coexist; RAM headroom is the constraint.

## RECORDS UPDATED
- `~/workspace/integrated-base/PHONE-AI-APPS.md` — rewritten from the live
  list this pass (719 packages; 3 voice apps with versions + sources;
  wiring state with rollback values; Omni row corrected to 2.5.1).
- This file. APKs kept at `voice-apps/` (VM) and `~/voice-apps/` (phone).
