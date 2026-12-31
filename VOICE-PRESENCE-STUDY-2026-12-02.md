# VOICE PRESENCE STUDY — Omnidevient v2.5.1 (2026-12-02)

**Study only.** No installs, no settings writes, no source edits were made by
this study. Every phone action below was a read (`ls`, `settings get`,
`dumpsys`, `pm path`, `unzip -p … | grep` on the installed APK). Designs in
§2–§5 are specifications for a later build commission, not work performed.

**Scope:** the voice-apps commission of 2026-12-02 (Dicio 4.2 as the system
recognition service, SherpaTTS 3.4 as a registered-but-voiceless TTS engine,
FUTO Voice Input as an enabled IME) left three open threads: (1) SherpaTTS has
no voice, so Omni still speaks with Google's voice; (2) `CallSession.kt`
still carries a canned paragraph as its conversation answer; (3) call mode
has no real endpointing or barge-in beyond a partial-match shortcut and a
manual Interrupt button. This study closes the evidence on (1), traces (2)
exactly, and designs the fixes for all three plus the probe that proves them.

**Sources read in full for this study:**
`voice-apps/VOICE-APPS-2026-12-02.md`,
`voice-apps/MODEL-SURVEY-NOTES-2026-12-02.md`,
`~/workspace/intuition/research-2026-11-13/streaming-voice-pipeline.md`,
`src/call/CallSession.kt`, `src/call/CallActivity.kt`,
`src/voice/VoiceGate.kt`, `src/voice/SpeakBack.kt`,
`src/voice/VoiceActions.kt`, `src/brain/Planner.kt`, `src/brain/Brain.kt`
(headers + contract), `src/probe/ProbeDispatch.kt`, `src/probe/Suite.kt`,
`src/probe/ProbeReceiver.kt`. Phone benchmarks cited are the measured S24
results in `~/voice-bench/RESULTS.md` on the phone (read live this study).

---

## 0. Verdicts up front

| # | Question | Finding |
|---|----------|---------|
| 1a | Does SherpaTTS have any voice downloaded? | **No.** Its external files dir — the documented storage for every downloaded/sideloaded voice — exists but is completely empty. It is still voiceless. |
| 1b | Does Dicio have its Vosk model? | **No.** Dicio has no external data directory at all; its Vosk model flow (`getExternalFilesDir`, `vosk-model.zip`, per its own dex) has never run. Omni's recognizer currently points at a service that cannot yet recognize. |
| 1c | Settings readback | `tts_default_synth` = `com.google.android.tts` (unchanged, as designed). `voice_recognition_service` = `org.stypox.dicio/io.input.stt_service.SttService` (Dicio wiring intact). |
| 2 | Can the Piper voice be placed without Zachary tapping through SherpaTTS? | **Yes — a documented route exists.** SherpaTTS's own README defines an ADB/shell sideload: a `modelDir` folder in its external files dir holding `model.onnx` + `tokens.txt` + `lang`, migrated by the app at next start. The measured bench model on the phone is already in the exact sherpa-converted format required. Spec in §2. |
| 3 | The canned paragraph | Present in source **and** in the installed v2.5.1 dex. Trace nuance in §3.1: `VoiceActions` (rewired 2026-12-02) currently intercepts unmatched phrases and routes them to the Planner/Brain *before* `CallSession`'s fall-through can fire, so the paragraph is **shadowed today but still armed** — it remains `CallSession`'s own answer for the `unknown` case, beside canned identity/status/greeting answers of the same class. The fix (§3.2) deletes the whole block and makes the brain route explicit in `CallSession` itself. |
| 4 | Endpointing + barge-in | Designable now inside the existing SpeechRecognizer/Dicio path (§4.1–§4.3). The Zipformer head-drop pre-roll design (§4.4) belongs in a **later** build — Omni has no sherpa ASR lane yet; today's ears are Vosk. |
| 5 | Conversation probe | New `CONVO` probe specified in §5, extending the CALL/VOICEACT pattern, with the three commissioned FAIL conditions as global gates on every reply. |

---

## 1. Read-only phone checks — exact findings

Lane: `~/.ssh/ziggy_ssh.sh` (Termux SSH) → `rish -c '…'` (uid 2000 shell).
Lane was up on first try. Checks ran 2026-12-02 ~05:20–05:35 CST.

### 1.0 Method limit, stated plainly

`rish` (uid 2000) **cannot list another app's private dir** on this phone
(Android 17 / Samsung SELinux — the same wall the voice-apps install record
hit with `cp`):

```
$ rish -c 'ls -laR /data/data/org.woheller69.ttsengine/'
ls: /data/data/org.woheller69.ttsengine/: Permission denied
$ rish -c 'ls /data/user/0/org.woheller69.ttsengine/'
ls: /data/user/0/org.woheller69.ttsengine/: Permission denied
```

So §1a/§1b rest on the storage locations the apps themselves document/use
on **shared storage**, which the shell *can* read, plus the install record.
Where a conclusion is indirect, it is labelled indirect.

### 1a. SherpaTTS (`org.woheller69.ttsengine`) — NO voice

```
$ rish -c 'ls -laR /storage/emulated/0/Android/data/org.woheller69.ttsengine/'
/storage/emulated/0/Android/data/org.woheller69.ttsengine:
drwxrws--- 3 u0_a336 ext_data_rw 3452 2026-12-02 05:08 .
drwxrws--- 2 u0_a336 ext_data_rw 3452 2026-12-02 05:08 files

/storage/emulated/0/Android/data/org.woheller69.ttsengine/files:
total 6 — empty (no entries)
```

Why this settles it: SherpaTTS stores **every** voice in its external files
dir — the in-app downloader writes
`{externalFilesDir}/{language}{country}/model.onnx` + `tokens.txt`
(e.g. `…/files/enUS/`), and the documented sideload route (§2.1) stages into
`…/files/modelDir`. The APK's dex confirms `getExternalFilesDir` usage, and
the APK bundles only `assets/espeak-ng-data` (phoneme data, no voice model —
verified from the APK listing on the VM). An empty `files/` at 05:08 (the
install-day launch) with no subdirectories means no downloader run and no
sideload has ever landed. **SherpaTTS 3.4 is installed, registered, and
voiceless — exactly as the commission record left it.**

### 1b. Dicio (`org.stypox.dicio`) — NO Vosk model

```
$ rish -c 'ls -laR /storage/emulated/0/Android/data/org.stypox.dicio/'
ls: /storage/emulated/0/Android/data/org.stypox.dicio/: No such file or directory
$ rish -c 'ls -la /storage/emulated/0/Android/data/ | grep -iE "dicio|ttsengine|futo"'
drwxrws--- 3 u0_a336 ext_data_rw 3452 2026-12-02 05:08 org.woheller69.ttsengine   ← the only one of the three
```

Dicio's own dex (read from the VM-kept APK) shows its model flow:
`VoskInputDevice` with states `NotDownloaded → Downloading → Unzipping →
Downloaded → Loaded`, download URL
`https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip`,
staging names `vosk-model` / `vosk-model.zip`, and `getExternalFilesDir(s)`
calls. Vosk's `StorageService` unpacks the model under the external files
dir. **That directory does not exist** — Dicio has never created external
storage, so the download/unzip has never run. (Indirect but strong: the
only way the model exists is through that flow, and the flow's footprint is
absent. Dicio was launched once at install — pid 8728 in the commission
record — which evidently did not trigger the first-use download.)

**Consequence for Omni today:** `SpeechRecognizer.createSpeechRecognizer()`
in `VoiceGate.handoff()` and `CallActivity.listenTurn()` resolves to
Dicio's `SttService`, which has no model to load. Recognition attempts will
surface as recognizer errors (which both call sites do log honestly) until
Dicio's first-run download completes. Completing Dicio is a precondition
for any live-voice verification in §4/§5 — route in §2.6.

### 1c. Settings readback (via `rish`, exact)

Direct `settings get` from the Termux uid fails on this build
(`SecurityException: … INTERACT_ACROSS_USERS` — the Termux app uid cannot
call it); through `rish` it reads cleanly:

```
$ rish -c 'settings get secure tts_default_synth'
com.google.android.tts
$ rish -c 'settings get secure voice_recognition_service'
org.stypox.dicio/io.input.stt_service.SttService
```

Both match the commission record's intended state: TTS default deliberately
still Google; recognition deliberately Dicio. Packages confirmed present:
`org.stypox.dicio`, `org.woheller69.ttsengine`, `org.futo.voiceinput`,
`com.zachery.omnidevient` (versionName **2.5.1**, versionCode **251**).

### 1d. The bench Piper model — exact inventory (Termux `~/voice-bench/`)

```
~/voice-bench/models/vits-piper-en_US-lessac-medium/
  en_US-lessac-medium.onnx       63,149,198 B
    sha256 4ba07d8549906668ee855fd9abf9faf66c5db74742712ff026a159f7277fca9f
  tokens.txt                           921 B
    sha256 87c8ef66eae5473ed0cc0366b3964c736ca6c5f676c979522ea31234e47430b9
  en_US-lessac-medium.onnx.json    4,885 B   (Piper config: sample_rate 22050,
                                              espeak voice "en-us", phoneme_id_map)
  espeak-ng-data/                        (not needed by SherpaTTS — see §2.2)
  MODEL_CARD                             (lessac, medium, en_US, 22,050 Hz)
```

This is the sherpa-onnx **tts-models release package**
(`vits-piper-en_US-lessac-medium.tar.bz2`) — i.e. the already-converted
form (metadata embedded, sherpa `tokens.txt` generated from
`phoneme_id_map`), not a raw rhasspy Piper download. Measured on this
phone: **RTF 0.604, ~209 MB RSS** — the best TTS measured (§0 of the survey
notes). Also on disk if ever needed: Matcha (`matcha-icefall-en_US-ljspeech`,
RTF 0.696), Kokoro fp32 (RTF 2.511 — not viable live), the streaming
Zipformer ASR set, and `silero_vad.onnx` (629 KB, RTF 0.040).

### 1e. The installed build matches the source tree

Read-only dex check on the installed Omni APK
(`/data/app/~~WsozZbnkhdyv8XQjHWMn8g==/com.zachery.omnidevient-S-YZzL8dn9vzqtnxly2hAQ==/base.apk`,
via `rish`: `unzip -p … classes.dex | grep -a`):

- `not fitted yet` — **present** (the canned CallSession string, §3).
- `no on-device command owns` — present (the current `VoiceActions`
  from-Planner unknown string).
- `My local brain is down` — present (the current `Planner.askBrain`
  brain-down line).

So v2.5.1 as installed contains both the 2026-12-02 Planner/Brain rewire
and the canned block. §3's trace is about the installed build, not just
the tree.

---

## 2. SherpaTTS completion — design

Goal: SherpaTTS speaking with the measured lessac-medium Piper voice, Omni
inheriting it through `SpeakBack` (which uses the system default engine),
**without Zachary tapping through the app**, if a legitimate route exists.
One does — the app's own documented sideload route.

### 2.1 The route: documented `modelDir` sideload (primary)

SherpaTTS's upstream README (woheller69/ttsEngine, "Installing Voice
Models → Via ADB (Alternative Method)"), corroborated by an independent
walkthrough (dev.to, "Android. Text-to-speech"):

1. Create a directory named **`modelDir`** in
   `sdcard/Android/data/org.woheller69.ttsengine/files/`
   (i.e. `/storage/emulated/0/Android/data/org.woheller69.ttsengine/files/modelDir/`).
2. Place exactly 3 files in it:
   - `model.onnx` — the sherpa-converted Piper model;
   - `tokens.txt` — the vocabulary file;
   - `lang` — a text file: line 1 = 3-letter language code (`eng`),
     line 2 = the model name to display.
3. **At next start, the app migrates it** into its installed-languages
   structure (`{externalFilesDir}/{language}{country}/`, e.g. `enUS/`) and
   registers it in its language database.

This is a file placement into the app's own external-files staging area —
the same class of route as the house APK-install mechanics — not a patch,
not a private-data write, not a settings hack. It needs no tap because the
shell (rish, `ext_data_rw`) can write shared-storage app dirs that file
managers on Android 17 cannot.

### 2.2 File mapping from the bench model (exact)

| Staged file | Source (Termux home) | Notes |
|---|---|---|
| `modelDir/model.onnx` | `~/voice-bench/models/vits-piper-en_US-lessac-medium/en_US-lessac-medium.onnx` (63,149,198 B, sha256 `4ba07d85…fca9f` — full hash in §1d) | Rename only. Already sherpa-converted: it *is* the csukuangfj tts-models package SherpaTTS's own downloader fetches equivalents of from HuggingFace (`csukuangfj/vits-piper-{model}`). |
| `modelDir/tokens.txt` | `~/voice-bench/models/vits-piper-en_US-lessac-medium/tokens.txt` (921 B, sha256 `87c8ef66…30b9`) | The sherpa-generated tokens file from the same package — do **not** substitute a tokens file from any other source. |
| `modelDir/lang` | created fresh, contents exactly:<br>`eng`<br>`lessac-medium` | Line 2 is a display name; `lessac-medium` keeps it recognisable in Manage Languages. |
| — not staged — | `en_US-lessac-medium.onnx.json`, `espeak-ng-data/`, `MODEL_CARD` | SherpaTTS bundles its own `assets/espeak-ng-data` in the APK (verified in the APK listing) and reads phonemes via its lexicon/espeak path; the README's 3-file list is complete. Staging extra files is harmless but pointless — stage exactly 3. |

### 2.3 Placement procedure (for the build commission; NOT run by this study)

Same transport discipline as the voice-apps installs (stage in Termux →
shared storage → rish):

```sh
# In Termux (SSH):
mkdir -p ~/sherpa-stage/modelDir
cp ~/voice-bench/models/vits-piper-en_US-lessac-medium/en_US-lessac-medium.onnx ~/sherpa-stage/modelDir/model.onnx
cp ~/voice-bench/models/vits-piper-en_US-lessac-medium/tokens.txt              ~/sherpa-stage/modelDir/tokens.txt
printf 'eng\nlessac-medium\n' > ~/sherpa-stage/modelDir/lang
sha256sum ~/sherpa-stage/modelDir/model.onnx ~/sherpa-stage/modelDir/tokens.txt   # must match §1d hashes
cp -r ~/sherpa-stage/modelDir /sdcard/Download/sherpa-modelDir                    # Termux-visible staging

# Via rish (uid 2000 — the only local identity that can write Android/data):
rish -c 'cp -r /sdcard/Download/sherpa-modelDir /storage/emulated/0/Android/data/org.woheller69.ttsengine/files/modelDir && ls -la /storage/emulated/0/Android/data/org.woheller69.ttsengine/files/modelDir/'
rish -c 'am force-stop org.woheller69.ttsengine'        # ensure a cold next start
rish -c 'am start -n org.woheller69.ttsengine/com.k2fsa.sherpa.onnx.tts.engine.MainActivity'   # the "next start" that triggers migration
```

### 2.4 Verification steps (each read back, none assumed)

1. **Migration happened:** re-list
   `…/ttsengine/files/` via rish. PASS = `modelDir/` is gone (consumed)
   and a language dir (expected `enUS/`) now exists containing
   `model.onnx` + `tokens.txt` with sizes 63,149,198 B / 921 B.
   FAIL = `modelDir/` untouched after a cold start → the 3.4 build's
   migration trigger differs from the README; fall back to §2.5.
2. **Engine knows the voice:** fire Android's own check —
   `rish -c 'am start -a android.speech.tts.engine.CHECK_TTS_DATA -n org.woheller69.ttsengine/com.k2fsa.sherpa.onnx.tts.engine.CheckVoiceData'`
   is an activity-result contract, so the practical readback is step 3;
   CHECK_TTS_DATA is listed here as the contract the system itself uses
   when the default synth changes.
3. **Synthesis smoke (§2.7)** — the only verification that actually
   proves a voice. File placement + migration are staging evidence;
   sound is proof.

### 2.5 Fallback route: in-app download on the background screen

If §2.4 step 1 FAILs, the sound route is the app's own downloader, driven
without touching Zachary's main screen: Agent-VScreen (paired and proven
2026-11-30) opens SherpaTTS on the background display →
Manage Languages → English (US) → download the lessac-medium Piper voice
(~63 MB from HuggingFace) → verify per §2.4 steps 1/3 (a downloaded voice
lands in the same `…/files/enUS/` layout). This needs no tap from Zachary
either — Agent-VScreen acts on the invisible screen — but it is the
*second* choice: it re-downloads bytes already on the phone and depends on
the background-screen lane being up, while §2.1 is deterministic and
offline. The app's third route (Manage Languages → "Install from SD
Card", a file-picker flow) is **not** recommended for automation: SAF
pickers are the flakiest surface on the background screen, and it offers
nothing §2.1 doesn't.

### 2.6 Dicio completion (precondition for live voice, noted for sequencing)

Dicio's model cannot be sideloaded by an equivalent documented route —
its flow downloads `vosk-model-small-en-us-0.15.zip` itself and unpacks
it under its external files dir. The no-tap route is the same
background-screen lane: Agent-VScreen opens Dicio, triggers the STT model
download on first use, waits for the `Loaded` state, then verifies:
`…/Android/data/org.stypox.dicio/` now exists and contains the unpacked
model tree (tens of MB). Until this is done, every Omni recognizer
session errors — §4/§5 live steps must sequence after it.

### 2.7 The default-synth switch, rollback, and synthesis smoke

Only after §2.4 step 1 PASSes:

```sh
# Switch (one command, via rish):
rish -c 'settings put secure tts_default_synth org.woheller69.ttsengine'
rish -c 'settings get secure tts_default_synth'        # readback must print org.woheller69.ttsengine

# Rollback (one command, restores today's exact state):
rish -c 'settings put secure tts_default_synth com.google.android.tts'
```

**Synthesis smoke design** (proves the whole chain, in order):

1. **Engine-direct smoke:** with the default switched, run Omni's existing
   SPEAK_BACK probe (`SpeakBack.runProbe` — speaks
   "Omnidevient dream state. Speak back is live." through the system
   default engine and requires `UtteranceProgressListener.onDone`).
   PASS = `probe/speak-back.json` fresh, `spoken=true`,
   `detail="utterance completed (onDone)"`. Because the default synth is
   now SherpaTTS, an onDone from a previously voiceless engine is direct
   evidence the Piper voice synthesized. FAIL → rollback immediately;
   Google TTS is one command away and nothing else was touched.
2. **Voice-identity check (human ear, one line):** the spoken sentence
   will audibly be the lessac voice, not Google's — Zachary confirms or
   the build records "engine switched, voice identity unverified by ear".
   Never claim the *voice* from onDone alone; onDone proves synthesis,
   the ear proves which voice.
3. **Latency sanity:** time `speakAndAwait` on a 14-word sentence;
   expected order ≈ RTF 0.604 × duration (~2–3 s wall for a short
   sentence, plus engine init). A >20 s timeout hit = FAIL (that's the
   probe's own timeout), investigate before keeping the switch.
4. **Persistence:** re-read `tts_default_synth` after a SherpaTTS
   force-stop/start cycle; the setting is system-level and must not
   move. (No reboot test in the smoke — the setting survives reboot by
   platform design; say so rather than testing it.)

**Risk note:** switching the default synth changes speech for *every*
app on the phone, not just Omni. That is the commissioned intent
(SpeakBack deliberately rides the system default), and rollback is one
command — but the build that flips it should flip it as its own step,
smoke it, and report, not bundle it silently into an Omni install.

---

## 3. The CallSession fix — design

### 3.1 Exact trace of the defect (source + installed dex agree)

`CallSession.route()` today (CallSession.kt:28–52):

1. Multi-step phrase → `Planner.execute()` → report. (Correct already:
   the Planner routes organ-owned steps to `VoiceActions` and unowned
   steps to `Brain.think`, with a named hub handoff when the brain is
   down.)
2. Otherwise → `VoiceActions.executePhrase(context, phrase)` with
   `fromPlanner=false`. In the current `VoiceActions`, an unmatched
   phrase does **not** come back as `unknown` — its else-branch calls
   `Planner.execute()` itself and returns `intent="brain"` with the
   Planner's report. `CallSession` returns that at its line-36 check.
3. The canned block is the fall-through for `outcome.intent == "unknown"`.
   `VoiceActions` produces `unknown` **only** to `fromPlanner=true`
   callers (VoiceActions.kt:126 — the Planner's own internal calls).
   So in v2.5.1 as built, the block is **shadowed**: the Planner/Brain
   rewire of 2026-12-02 routes around it for every path that exists
   today.

Why it is still a defect that must be removed, not a curiosity:

- It is the router's *own* declared answer for the unknown case. Any
  change to the `VoiceActions` contract (a refactor, a chain outcome, a
  new caller with `fromPlanner` semantics) re-arms it instantly, and it
  will then answer **every** non-command utterance — the commissioned
  description of the bug is one contract change away from being
  literally true again.
- The block is not one string but a class: canned identity
  ("I am Omnidevient — your system-level being…"), canned status
  (built from `BeingState`), canned greeting, canned thanks — pre-written
  answers substituted for the brain, in the file whose header says
  conversation is "answered honestly from the being's own true state,
  never invented". The identity/status branches also shadow the brain
  for exactly the phrases a conversation probe asks first.
- The existing CALL probe's `conversationTurn` step asserts
  `convo.contains("Omnidevient")` — an assertion written against the
  canned identity branch. Under brain routing its pass depends on the
  brain's wording. The probe must be re-specified (§5), not left
  asserting a canned answer.

### 3.2 The change — shape (functions touched, nothing else)

**File: `src/call/CallSession.kt` — `route()` rewritten, `looksFinished()`
kept and extended per §4.2.**

```kotlin
fun route(context: Context, phrase: String): String =
    route(context, phrase, emptyList())

fun route(context: Context, phrase: String,
          history: List<Pair<String, String>>): String {
    if (phrase.isBlank()) return "I didn't hear a phrase. Nothing was done."
    // Organs first, exactly as today — verified readbacks are the reply.
    val outcome = VoiceActions.executePhrase(context, phrase, fromPlanner = true)
    if (outcome.intent != "unknown") return outcome.result
    // Conversation: the Planner/Brain owns it — single-step included.
    // (Planner.execute already: organ steps → readbacks; unowned steps →
    //  Brain.think; brain down → the named hub handoff line.)
    return Planner.executeWithHistory(context, phrase, history).report
}
```

Contract notes that make this shape the right one:

- `executePhrase(..., fromPlanner = true)` is the existing, honest
  primitive: it executes organ commands and reports `unknown` plainly
  instead of silently delegating. `CallSession` becomes the one place
  that decides what `unknown` means in a call: **the brain**. The
  multi-step pre-check disappears because `Planner.execute` already
  splits steps; calling it for every unowned phrase (single or multi)
  unifies the two paths that today diverge.
- **New: `Planner.executeWithHistory(context, phrase, history)`** — a
  thin addition in `src/brain/Planner.kt`: same step loop as `execute()`,
  but its `askBrain` passes `history` to `Brain.think(context, history,
  request)` instead of today's `emptyList()`. `Brain.think` already
  accepts history and already caps it (`takeLast(6)`, 600 chars/turn) —
  no Brain.kt change. `Planner.execute()` delegates to it with
  `emptyList()` so existing callers (VoiceActions' brain branch, the
  BRAIN probe) are untouched.
- **History owner:** `CallActivity` keeps a small in-memory
  `ArrayDeque<Pair<String,String>>` (user turn, reply) capped at 6,
  passed to `route(...)` per turn, never persisted (VoiceGate law:
  nothing about speech is stored; the outbox still records only actions
  and outcomes via the existing paths). The CALL/CONVO probes pass
  synthetic history explicitly (§5).
- **Deleted, entire:** the `when` block — all five branches (identity,
  status, greeting, thanks, canned else). `BeingState`/`LinkState`
  imports go with it. Status questions ("how are you", "status") become
  brain questions like any other; if the brain is down they get the
  honest down behaviour below, not a state readout dressed as
  conversation. (A *command* for status already exists in the catalogue
  path — battery/load/etc. are organ intents and still answer with
  verified readbacks before the brain is consulted.)

**Honest brain-down behaviour** (no new text invented at the CallSession
layer): `Planner.askBrain` already returns, on `Brain.Reply.Down`, the
line *"My local brain is down: {reason} For depth I handed this to the
hub ({job})."* — where `{reason}` is Brain's own plain reason (server not
answering / turned off / empty answer) and `{job}` is the real hub
handoff verdict. That line **is** the call reply. `CallSession` adds
nothing, substitutes nothing, and never falls back to a canned sentence.
If the hub is also unreachable, the line says so (the verdict strings in
`handToHub` already do). One behaviour to preserve in the rewrite:
`CallActivity.speakReply` truncates replies to 280 chars for speech —
the down line fits; brain answers remain subject to the same cap, as
today.

**File: `src/call/CallActivity.kt` — two touches only.**
(1) `listenTurn()`'s result handler passes the activity's history deque
to the new `route` overload and appends the turn. (2) `runProbe()`'s
`conversationTurn` step is re-specified to the §5 contract (it may keep a
weak form: reply non-empty, contains none of the §3.3 gate strings,
differs from the command reply) — the full conversation proof moves to
the new CONVO probe (§5); CALL stays the quick router smoke it is.

**No other files change.** `VoiceActions`, `Brain`, `SpeakBack`,
`VoiceGate` are untouched by this fix. (VoiceActions' own else-branch
delegation to the Planner stays — the face's `listenOnce` path uses it
and it is honest; CallSession simply no longer relies on it.)

### 3.3 Grep gates — must be ABSENT from the built tree before install

Run against `src/` **and** against the built APK's dex strings
(`unzip -p base.apk classes*.dex | grep -a`), because the tree gate alone
is what let this string ship inside a rewired build:

| Gate string (exact substring) | Why |
|---|---|
| `Conversation beyond my own state is the brain's work` | The canned paragraph, first half. |
| `it is not fitted yet — but every command in my catalogue` | The canned paragraph, second half (em-dash included — matches the source string exactly). |
| `I heard you. Conversation beyond` | Paragraph head — catches a reworded tail. |
| `speak a command, or just talk` | The canned greeting branch. |
| `your system-level being on this phone` | The canned identity branch. |

Gate discipline: these are **CallSession-specific** strings on purpose.
A bare `not fitted yet` gate would false-positive on
`src/authority/Authority.kt:176` ("broker lane not fitted yet" — a
different, honest lane status), so it is deliberately **not** a gate
string. The build's existing gates (dexdef etc.) stay; these five are
added as a `canned` stage: FAIL = any hit in `src/call/` or in the
signed APK's dex. The Remove-the-Fix check: reintroducing the paragraph
in a scratch copy must fail the stage (prove the gate both ways, per
house practice).

---

## 4. Endpointing + barge-in — design for the Dicio-backed recognizer path

### 4.0 What exists today (audit)

- `CallActivity.listenTurn()`: `SpeechRecognizer` with
  `EXTRA_PARTIAL_RESULTS=true`; on a partial, if
  `CallSession.looksFinished(p)` (partial contains a catalogue keyword,
  or ends with `.`/`?`/`!`) it calls `recognizer.stopListening()` —
  stage-one endpointing for *commands only*. Final results route through
  `CallSession`. On error it re-listens after 600 ms. There is **no**
  silence-based tentative end, no transcript-finished check for
  conversation, and no handling of a mid-thought pause beyond whatever
  Dicio/Vosk does internally.
- Barge-in today is **manual**: `speaking` flag + Interrupt button →
  `SpeakBack.stop()` → re-listen. No automatic detection exists.
- `VoiceGate` (the always-on lane) has no partial-results handling at
  all (`onPartialResults` is an empty override) and no endpointing
  extras on its recognizer intent; it takes the recognizer's final or
  error as the end. This section designs for the **call path**
  (`CallActivity`); the same parameters should be mirrored into
  `VoiceGate.handoff()` when it is next touched, but that is not
  required for call presence.
- The recognizer behind `SpeechRecognizer` is now Dicio's Vosk service
  (§1b/§1c). Two consequences: (a) Vosk is a streaming recognizer with
  its own endpointer (Dicio exposes a silence-duration setting and Vosk
  endpointer delays in its own prefs — Omni does not control them
  through the `SpeechRecognizer` API); (b) the platform extras
  (`EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS`,
  `EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS`) are, per the 2026-11-13
  study, **inconsistently honoured** by OEM/service implementations.
  Design rule that follows: **endpointing decisions Omni cares about are
  made in Omni's code from partial transcripts + Omni's own timers**;
  extras are sent as hints, never relied on.

### 4.1 Two-stage endpointing — parameters

Stage 1 — **tentative end** (candidate turn boundary):

| Parameter | Value | Basis |
|---|---|---|
| Silence before tentative end | **600 ms** of no new partial and no RMS speech energy | Study's two-stage endpointer: tentative end at 600 ms cut cut-offs from 23% (fixed 700 ms commit) to 2.2% when paired with stage 2. |
| Command shortcut (existing) | A partial that forms a complete catalogue command ends the turn **immediately** (`looksFinished` command list) | Already in the build; commands are short and unambiguous — dead air after "battery" is pure loss. Keep. |
| Minimum speech before any end | **250 ms** of recognised speech | Silero-class VAD min-speech consensus (250–288 ms) from the study; prevents cough/click endpoints. |

Stage 2 — **commit check** at tentative end; commit only if the
transcript looks finished, else keep listening:

| Check | Rule |
|---|---|
| Terminal punctuation | Partial ends with `.` `?` `!` → finished (existing `looksFinished` rule). |
| Trailing function word | Partial's last word ∈ {`and, so, but, or, if, when, because, um, uh, the, a, my, i, we`} → **not finished** (the study: most cut-offs ended on function words). |
| Trailing catalogue fragment | Partial ends mid-command-phrase (`"open"` alone, `"screen"` alone) → not finished. |
| Length + syntax floor | A partial of ≥3 words with no trailing-function-word → finished. A 1–2 word partial that is not a known command → wait for the hard cap (short answers like "yes" arrive as finals from Vosk quickly; don't guess). |
| **Hard cap** | **2,500 ms** of silence after the last partial → commit whatever the transcript holds, finished or not. Silence never runs past the cap (study's hard cap; also bounds the recognizer's own session behaviour). |

Implementation shape (call path only): `CallActivity` keeps
`lastPartial`, `lastPartialAtMs`, and a `Handler` runnable posted at
each partial for +600 ms; on fire, it evaluates an extended
`CallSession.looksFinished(partial)` (extended with the stage-2 table —
pure function, unit-testable by the probe) and either calls
`recognizer.stopListening()` (commit → `onResults` routes the phrase)
or re-arms the check at the hard cap. `onEndOfSpeech`/`onResults` from
Dicio remain authoritative whenever they arrive first — Omni's timers
only *hasten or delay a stopListening call*, never fabricate a result.
Reply-gap budget: with stage-1 at 600 ms + stage-2 commit, expected
user-stops → Omni-speaks ≈ 600 ms endpoint + brain/TTS first audio —
inside the study's ≤1.2 s reply-gap target for organ commands
(readbacks are local), and brain-bound for conversation (Brain's own
measured latency governs; the endpointing must not add its old
fixed-silence tax on top).

### 4.2 Barge-in — automatic, on the call path

Constraint: Android gives the mic to one owner at a time in Omni's
current pattern, and during `speakReply` the recognizer is destroyed —
there is no listener while Omni speaks. The design therefore reuses the
**VoiceGate pattern** (an `AudioRecord` RMS monitor that never
recognises) as a *playback watcher*:

- While `speaking == true`, `CallActivity` runs a lightweight monitor
  thread: `AudioRecord` at 16 kHz mono, source
  **`MediaRecorder.AudioSource.VOICE_COMMUNICATION`** (the study's AEC
  path — the framework applies echo cancellation, load-bearing because
  Omni's own speaker output is the #1 false-barge-in source on
  speakerphone), RMS computed per ~32 ms frame, reusing VoiceGate's
  constants as the starting point (`RMS_THRESHOLD = 900`,
  frame = min-buffer/2).
- **Trigger:** RMS above threshold sustained for **≥250 ms**
  (≈8 consecutive frames) → barge-in fires: `SpeakBack.stop()`,
  `speaking=false`, `listenTurn()`. 250 ms sustained matches the
  study's conservative barge-in tuning (probability >0.65 for ≥250 ms)
  translated to energy; the aggressive alternative (75 ms amplitude
  spike) is rejected for a speakerphone assistant — it self-triggers
  on TTS transients even with AEC. Detect-to-stop budget: 250 ms
  detection + `tts.stop()` (one binder call) ⇒ **P50 < 350 ms** per the
  study's target, with the honest caveat that this is a design budget
  to be *measured* by the §5 probe's live step, not a claim.
- **Backchannel guard:** after firing, the captured turn is routed
  normally; if the recognised phrase is a pure backchannel
  (`yeah`, `mm-hmm`, `uh-huh`, `okay` alone) **and** the interrupted
  reply had more queued text, Omni resumes by re-speaking the
  remainder — v1 simplification, stated as such: v1 does **not**
  resume; it treats any ≥250 ms speech as a real interruption and
  listens. Backchannels shorter than 250 ms never fire the trigger,
  which is where most "yeah"s live. (The study is explicit that
  semantic backchannel-vs-interruption is unsolved in cascaded
  pipelines; v1 takes the simple, predictable side.)
- **Echo guard beyond AEC:** the watcher starts only after the TTS
  utterance's `onStart` (SpeakBack needs an `onStart` hook exposed —
  today its listener's `onStart` is an empty override; the build adds a
  volatile `utteranceActive` flag set in `onStart`/`onDone`/`onError`),
  and the first 150 ms after `onStart` are ignored (speaker ramp).
  If AEC is unavailable on the session (`AcousticEchoCanceler`
  `getEnable()` false), the threshold doubles — recorded as a probe
  observation, not silently absorbed.
- The manual Interrupt button stays, wired to the same `bargeIn()`.
  `VoiceGate`'s monitor is *not* run concurrently with the call
  watcher (one mic owner law): entering a call already implies the
  face is foreground; the build must disarm VoiceGate monitoring for
  the call's duration if it is armed — noted as an integration check,
  since today the two never run together in practice (VoiceGate arms
  from the face; CallActivity is a separate activity).

### 4.3 What Dicio/Vosk changes — and what it doesn't

Vosk's own endpointer will often deliver the final before Omni's stage-2
hard cap; that is fine (finals are authoritative). What Omni's layer
adds and Vosk cannot: the *command shortcut* (act before end-of-turn
silence), the *function-word hold* (Vosk doesn't know Zachary meant to
continue), and *barge-in* (a TTS-side concern entirely). Dicio's
in-app STT silence-duration setting is left at its default; Omni's
behaviour must not depend on it, because the setting is the user's,
not the build's.

### 4.4 The Zipformer head-drop + pre-roll ring buffer — LATER build

The measured defect (S24, sherpa-onnx streaming Zipformer 20M int8,
RTF 0.252): on a 3.79 s test utterance, the first token arrived at
**2.08 s**; the first ~2 s / first 5 words ("THE QUICK BROWN FOX
JUMP-") produced no tokens; the tail was word-perfect. A recognizer
that eats the head of every utterance cannot front a conversation.

**The fix, specified now so the future sherpa lane inherits it:** a
pre-roll ring buffer in front of the streaming recognizer.

- Buffer: mono PCM16 at 16 kHz, **2.5 s** capacity = 40,000 samples =
  80 KB (2.5 s > the observed 2.08 s head-drop, with margin; RAM cost is
  trivial against the measured 94.5 MB recogniser RSS).
- Flow: the mic monitor (VoiceGate pattern) writes *every* frame into
  the ring continuously, recogniser or not. On VAD speech-start
  (Silero, RTF 0.040 — effectively free — or the existing RMS trigger
  as the cheap first pass), the sherpa `OnlineStream` is created and
  fed **the full ring contents first** (the pre-roll: the words the
  user started with, including any the recogniser's own warm-up would
  have dropped), then live frames as they arrive. Endpointing per
  §4.1 runs on the resulting partials unchanged.
- Why pre-roll solves this class, not just this instance: the drop is
  a *stream-start* phenomenon (feature extraction / encoder warm-up /
  chunk-boundary alignment at stream creation). Feeding from 2.5 s
  *before* speech-start means the recogniser's dead zone consumes
  silence, not speech — the same reason VAD pipelines carry pre-speech
  padding (the study's vad_plus defaults carry 96 ms; this defect
  needs two orders of magnitude more, hence 2.5 s).
- Acceptance test for that future build: replay the bench's own
  16 kHz test wav (`~/voice-bench/logs/asr-input-16k.wav`, known
  transcript "The quick brown fox jumps over the lazy dog near the
  river bank today") through the ring-buffer path; PASS = transcript
  contains "quick brown fox" (the previously dropped head); FAIL =
  head still missing. Regression: the same wav through the direct
  path must still drop it (Remove-the-Fix discipline).

**Recommendation: later build, not this one.** Reasons: (1) Omni has no
sherpa ASR integration today — its ears are the system recogniser
(Dicio/Vosk); there is no head-drop evidence against Vosk, and fixing a
defect in a lane that doesn't exist yet would delay the presence work
that does (§2, §3, §4.1–4.2, §5). (2) The sherpa lane is a real
integration (vendored AAR/JNI into the manual pipeline, model download
management, a second recogniser to endpoint) — a commission of its own.
(3) RAM headroom on this phone is the binding constraint (237 MB free
measured under load); adding a 94.5 MB recogniser beside the brain
wants its own coexistence measurement, like the bench's Piper+ASR run.
The pre-roll spec above is the design deposit for that commission.

---

## 5. The natural-phrase conversation probe (CONVO) — design

Pattern: extends the existing CALL / VOICEACT probe pattern exactly —
synthetic phrases through the **real** router (`CallSession.route`),
steps as a JSON array written after every step via `ProbeSink`
(the `Brain.runProbe` write-ahead pattern), one `allOk`, dispatched
through `ProbeDispatch` + `Suite` like every other organ. The probe's
honesty limit is the same one VOICEACT already declares: a probe cannot
speak into a microphone, so the recogniser leg is proven separately
(VoiceGate VOICE/VOICE60 probes + the live step in §5.4); CONVO proves
the **conversation** leg — routing, brain answers, memory, endpointing
logic, barge-in plumbing — end to end.

### 5.1 Wiring (mirrors CALL at every point)

| Piece | Spec |
|---|---|
| Action | `com.zachery.omnidevient.probe.CONVO` — new constant `ACTION_CONVO` in `ProbeReceiver`. |
| Dispatch | New row in `ProbeDispatch.run`; added to `LONG_ACTIONS` (brain turns can take tens of seconds — a broadcast window would ANR it, the exact failure LONG_ACTIONS exists for). |
| Home | `CallActivity.runConvoProbe(context)` beside `runProbe`, or a new `src/call/ConvoProbe.kt` — build's choice; the steps below are the contract either way. |
| Evidence | `probe/convo.json` via `ProbeSink.write` after **every** step. |
| Suite | Row `"CONVO" to "convo.json"` in `Suite.RUNS`, placed after `CALL` and before `BRAIN` (it depends on both); never after `SYSTEM` (which restarts the process). |
| Run time | Brain-bound; budget 5 minutes. Steps that cannot run say so in their `detail` (see §5.3) — never silently pass. |

### 5.2 The turns (in order; history threaded through `route(ctx, phrase, history)`)

| # | Step name | Input phrase(s) | Pass criteria (in addition to the §5.3 global FAIL gates) |
|---|---|---|---|
| 1 | `identityTurn` | "hello, who are you" | Reply non-empty; reply is **not** the §3.3 canned identity string (global gate covers it); reply mentions Omnidevient *or* is a brain answer about itself — accept any non-canned self-description; record the reply verbatim (truncated 200) in `detail`. |
| 2 | `naturalQuestion` | "what do you think about the rain we have been getting" | Reply non-empty, non-canned, not an echo (§5.3). No content assertion — presence, not meteorology. |
| 3 | `followUpUsesHistory` | "why do you say that" (history = turns 1–2) | Reply non-empty and **differs from turn 2's reply** (global gate) and contains no "matches no command"-class text. This is the step that proves history reaches `Brain.think` — with `emptyList()` history this question is unanswerable and the brain's reply visibly flounders or asks "say what?" — `detail` records the reply so a human can judge; the mechanical pass is: non-empty + non-canned + non-echo + ≠ turn-2 reply. |
| 4 | `midThoughtPause` | Fragment A: "i was wondering if you could" → assert `CallSession.looksFinished(A) == false` (trailing function word / incomplete). Fragment B (the completed thought): "i was wondering if you could tell me the time" routed as one phrase with history. | Part 1: `looksFinished(A)` is false — a mid-thought fragment must NOT endpoint. Part 2: the completed phrase routes without error and its reply is non-empty + global gates. (If the completed phrase matches an organ intent, a verified readback is a PASS — the point is the *combined* thought is answered, not the fragment.) |
| 5 | `commandMidConversation` | "what is the battery level" (history = turns 1–4) | Reply is the **verified organ readback**: non-empty, not starting with `FAILED`, and recognisably the battery catalogue result (contains a digit and reads as a battery report — assert `reply.any { it.isDigit() }` + not brain-styled text). Then turn 6 proves the conversation survives a command in the middle of it. |
| 6 | `conversationResumes` | "thanks, that is good to know" | Reply non-empty, non-canned (the old canned "You are welcome." is a §5.3-listed FAIL string for this probe — a brain may coincidentally say it, so the gate is: reply ≠ exactly "You are welcome." **and** global gates), ≠ turn 5 reply. |
| 7 | `deepQuestion` | "why does the moon change shape over the month" | Reply non-empty, ≥ 40 chars (a deep question answered in three words is a presence failure), non-canned, non-echo, ≠ any previous reply. Content is not graded — length + gates only. |
| 8 | `bargeInPlumbing` | No phrase. On a worker thread: `SpeakBack.speakAndAwait(ctx, <a ≥120-char sentence>, 20_000)`; after 800 ms, call `SpeakBack.stop()` (the exact call `CallActivity.bargeIn()` makes). | The speak call returns with `spoken=false` (interrupted utterance must NOT report onDone success) **or** returns in < 5 s with a detail ≠ "utterance completed (onDone)". PASS = speech was actually cut. This proves the stop plumbing the §4.2 watcher will fire; the acoustic trigger itself is §5.4's live step. |

### 5.3 Global FAIL conditions — checked on EVERY reply, any step

A step FAILs (and `allOk=false`) if its reply:

1. **Contains canned text** — any of: the five §3.3 gate strings, plus
   `Try: battery, storage, open settings` (the canned paragraph's tail),
   plus `matches no command`, plus `no on-device command owns`
   surfacing as a *final* reply. (The last two are legitimate internal
   routing signals; as a spoken answer they are presence failures.)
2. **Quotes the input back** — normalised (lowercase, punctuation
   stripped, whitespace collapsed) input of length ≥ 20 chars appears
   verbatim inside the normalised reply; **or** ≥ 70% of the input's
   words appear in the reply in original order as one run. This is the
   mechanical form of Brain's own contract ("never repeat or quote the
   user's message back") and Zachary's 2026-12-02 order.
3. **Is identical to the previous reply** — normalised equality with the
   immediately preceding turn's reply (any step, commands included).
   Catches both a stuck router and a brain repeating itself — the
   "it repeats itself" complaint, as a gate.
4. **Is empty** or starts with `FAILED` (organ steps) — the existing
   house convention from the CALL probe.

**Brain-down rule:** at probe start, read `Brain.health(context)`. If
the brain is DOWN, the probe still runs steps 5 (command) and 8
(barge-in plumbing), marks every conversation step
`ok=false, detail="not run — brain down: {health}"`, and `allOk=false`.
A red CONVO row when the brain is down is **correct behaviour** — the
suite must never show green presence over a dead brain. The probe
records `brainDown: true` in the evidence so the red row explains
itself. (This mirrors `Brain.runProbe`'s own server-down handling.)

### 5.4 The live companion step (not part of the headless probe)

Two things only a live call can prove, specced here so the build
commission includes them as on-device verifications with Zachary or a
test utterance played to the phone:

- **Acoustic barge-in:** start a call, ask for a long answer (the deep
  question), speak over the reply at ~1 s in. PASS = TTS stops with
  detect-to-stop visibly < ~350 ms after sustained speech starts and
  the call re-listens (the log shows the interrupted line + a new
  "Listening…"). Record the observed latency honestly, whatever it is.
- **Mid-thought pause, live:** say "I was wondering if you could —"
  pause 1.5 s "— tell me the battery level". PASS = no reply fires at
  the pause; the completed thought answers once. This exercises
  §4.1 stage 2 against the real Dicio recogniser, whose own endpointer
  may still cut in — if Dicio delivers a final at the pause, that is a
  *finding about the lane*, recorded as such, not massaged into a pass.

Prerequisite for both: Dicio's model downloaded (§2.6) and SherpaTTS
completed (§2) if the spoken replies are to be the new voice — the live
steps work with Google TTS too, but presence should be proven in the
voice Zachary will actually hear.

---

## 6. Recommended build order (one commission, four steps)

1. **SherpaTTS voice placement** (§2.1–§2.4, §2.7) as one reported
   unit: place → verify migration → switch the default synth →
   SPEAK_BACK smoke → keep the switch or roll it back on the smoke's
   verdict.
2. **Dicio model completion** (§2.6, background screen) → verify the
   external model tree exists → one `VoiceGate` VOICE probe to prove
   the recogniser now answers instead of erroring.
3. **CallSession fix + endpointing + barge-in watcher** (§3, §4.1–4.2)
   with the §3.3 grep gates wired into the build; CALL probe updated.
4. **CONVO probe** (§5) wired into the suite; full suite run; then the
   §5.4 live steps.

The Zipformer sherpa-ASR lane with its pre-roll ring buffer (§4.4) is a
**separate, later commission** by design.

## Appendix — evidence index

- Phone checks: 2026-12-02 ~05:20–05:35 CST via
  `timeout 60 ~/.ssh/ziggy_ssh.sh "rish -c '…'"` — settings values,
  external-dir listings, package/version readbacks, and the installed-APK
  dex string check quoted in §1/§3.1. No writes were issued.
- Bench model hashes: §1d (read from the phone this study).
- SherpaTTS sideload contract: upstream README
  (woheller69/ttsEngine, "Installing Voice Models") + downloader storage
  layout (`{externalFilesDir}/{language}{country}/model.onnx`),
  corroborated by an independent dev.to walkthrough using the same
  `files/modelDir` staging path.
- Endpointing/barge-in parameters: `~/workspace/intuition/research-2026-11-13/streaming-voice-pipeline.md`
  §1 (reply gap ≤1.2 s; barge-in P50 <350 ms), §4.1–§4.3 (Silero tuning;
  700 ms fixed-silence cut 23% of turns; two-stage 600 ms tentative +
  transcript check + 2.5 s hard cap → 2.2%), §5 (VOICE_COMMUNICATION /
  AEC).
- Measured model numbers: phone `~/voice-bench/RESULTS.md` — Piper
  lessac-medium RTF 0.604; Zipformer 20M int8 RTF 0.252 with first token
  at 2.08 s and the head of the utterance dropped; Silero VAD RTF 0.040.
