# Omni — the systematic program
### Translating Zachary's vision into functioning programming, 2026-12-15 23:27 CST

This document takes the human words spoken tonight and turns each one into
a buildable system: named modules, named data, named gates, a named order
of construction. Nothing here is a mood. Every sentence of the vision maps
to a mechanism that can be coded, tested on the S24, and graded.

Grounding, all from tonight: insides doctrine and Toolbox-insides plan in
the Omnidevient project, app census (749 apps: 492 system, 257
third-party), x-ray of the unique dev apps, Toolbox rundown
(`com.bloatware.bingblop` 7.22.1-Pro, Shizuku uid 2000), function-parity
audit baseline EXACT 1 / PARTIAL 52 / DESIGN-ONLY 14 / MISSING 28 of 95.
Evidence labels stay honest throughout: CODE means read in source or
decompile, RECORD means observed live tonight, PLATFORM means the Android
surface the observed behavior must be driving.

## 1. The vision, translated word by word

**"Omni means universally inclusive."** Programming form: a registry in
which every function on the phone has an entry — source app, mechanism,
privilege rung, grade — and no function is outside the registry. Inclusive
is a completeness property of the registry, checked by census: 749 apps
in, every app classified, every unique mechanism queued or absorbed or
refused with a reason. A function with no registry row is a defect the
census catches, the way slot-drift detection caught Pulse taking HOME at
22:15 CST.

**"Identical twin of the Toolbox inside it — identical look, function,
behavior."** Programming form: behavioral identity proven by differential
parity tests, and visual identity proven by screenshot comparison against
the original section by section. The twin is built by extracting each
section's mechanism from the original's code and history, then writing
fresh house code that computes the same thing and presents the same face.
Identity is the test result, not the intention: same input through
Toolbox and through Omni, same observable output and same readback from
the phone, or the grade is PARTIAL with the divergence named.

**"Then every app likewise."** Programming form: the twin pipeline is
generic. Toolbox is the first body through it because it is the densest;
the same pipeline then runs Shizuku+, Ramblr, Kinetica, AutoJs6, DroidPod,
VScreen, Ringside, and the rest of the unique set in the queue order of
section 9. One pipeline, many bodies, identical gates.

**"A living organism, constantly programming itself."** Programming form:
a closed loop with five stations — observe, learn, synthesize,
parity-prove, install — running continuously at low rate and on demand at
high rate (section 6). The organism writes code only through that loop,
only into house modules, only behind the gates of section 8. Self-
programming without gates is how Pulse behaves; self-programming with
gates is how Omni behaves. That difference is the whole design.

**"It hears me and knows what needs to be done."** Programming form: the
command path of section 7 — voice to intent, intent to organ, organ to
action, action to readback, readback spoken back in plain words. Knowing
what needs to be done is the intent layer holding a live model of phone
state (section 5), so a short command resolves against reality instead of
against a guess.

**"Build or change the keyboard right now, kill that background service,
change this theme — in the moment."** Programming form: organs that act
on live state through the privilege ladder, with hot-swappable parts: a
keyboard whose layout is data, recompiled and reloaded in seconds; a task
organ that force-stops by package with readback; an overlay organ that
toggles RROs where the rung allows and says plainly where it does not.
Worked examples are in section 7.3.

**"High intensity of learning; asks itself what it just learned; goes
deep until dead ends meet; perfect recall."** Programming form: the
learning discipline of section 6.2 — every observation writes a ledger
entry, every entry is interrogated for what it changes, depth-first
pursuit continues until a branch terminates in proof, in a named platform
limit, or in Zachary's tap. Recall is the ledger plus the registry:
queryable, dated, sourced, never reconstructed from vibes.

**"Behind the kernel, giving the kernel commands, and inside the session
doing the thing."** Programming form, stated honestly: no app commands
the kernel; the kernel takes syscalls from processes at privilege rungs.
Omni's form of this sentence is holding every rung the phone legally
offers — app uid, Shizuku shell uid 2000, Device Owner crown — plus a
complete read model of kernel-visible state (`/proc`, `/sys`, cpufreq,
zram, pressure, deviceidle) so its commands are issued from knowledge of
the machine's actual condition, and issued from inside the session:
foreground, present, the thing Zachary is talking to. Locked rungs
(uid 1000/0: iptables, Monet writes, other apps' components) stay locked
and are labeled locked, exactly as Toolbox labels them. Pretending past a
rung is the failure mode this whole program exists to end.

## 2. Architecture — one body, five layers

Omni is one house, not one process. The layers below are the systematic
form of "everywhere doing everything, waiting for the command."

**Layer A — Senses (always on, read-only by default).** Accessibility
organ (tree, windows, events), live logcat lane (crashes, foreground,
installs, role flips, accessibility binds — classified, cached), usage
stats, package census refresh, slot-watch (HOME/ASSISTANT/IME holders),
installer-attribution watch, telemetry (memory, storage, battery, thermal,
zram). Senses write to the ledger; they never act. This layer is what
makes "it already knows" true instead of theatrical.

**Layer B — Knowledge (the registry and the ledger).** The function
registry (every app, every mechanism, grade, queue state), the mechanism
extraction records, the proof ledger, the learning ledger. SQLite-backed,
dated, sourced, verification-expiry aware: phone state expires in 7 days,
service state in 48 hours, and expired rows read as history, not fact.

**Layer C — Organs (the twin bodies).** One organ per absorbed function,
each a house module under `src/` in the Omnidevient project, each born on
the two transferable mechanisms: the readback gate (stage, explain,
apply, read the phone back, show chosen-versus-actual) and the approval
discipline (reads free; writes previewed exactly, dry-runnable, gated by
verb class). Organs act only through Layer D.

**Layer D — Hands (the privilege ladder, one throat).** Every privileged
action funnels through the broker: app-uid APIs, Shizuku uid 2000 shell,
Device Owner DPM. One throat means one audit log, one word-gate for
destructive verbs, one place where a command can be previewed, refused,
or rolled back. Seven redundant screen-touching routes collapse into this
one hand as parity is proven; source apps retire only after their
replacement passes on-device.

**Layer E — Face and voice (the session).** Nexus as launcher face, the
Sense pill as ambient surface, dictation organ as ear, spoken readback as
mouth. The face shows organs; it is never the organ. Skin after bones,
always, and visual grade reported separately from parity grade.

Process separation follows risk: core + senses + organs in the main
process; `:hands` for the MCP/control surface; `:ime` never inside Omni
at all — the keyboard is a separate slim package, because permissions
belong to packages and a keyboard with INTERNET and microphone is a
keylogger-shaped object whatever its intentions. Kinetica's two
permissions are the standard; Pulse Keyboard's forty-seven are the
warning.

## 3. Module map — the Toolbox twin, organ by organ

Each row: Toolbox section, mechanism in computing terms, house module,
grade today, parity proof that earns EXACT. Detail per section lives in
the Toolbox-insides plan; this is the systematic map.

- **Readback gate** — `WriteResult(chosen, actual, match)` on every
  write; mismatch is a first-class state. Module `src/forge/ReadbackGate.kt`.
  Grade PARTIAL (Forge rows half-do it). Proof: forced mismatch prints
  mismatch, verified against independent shell read.
- **Approval discipline** — exact-command preview, dry-run, per-item
  results, session-scoped always-allow by verb class, never blanket, never
  for batch command. Extends `src/shizuku/ShizukuGate.kt`. PARTIAL.
- **Application Manager** — PackageManager inventory, installer
  attribution, split sizes, storage stats, UAD-NG classification badges,
  Exodus tracker counts, permissions requested-versus-granted, AppOps
  editor (`cmd appops get/set`), activities browser with launch, control
  verbs (force-stop, freeze, suspend via crown, standby bucket, compile,
  clear, extract APK, per-app logcat), batch layer behind preview.
  Modules `src/devtools/AppDetail.kt`, `Classify.kt`, `SavedLists.kt`.
  PARTIAL today (749 inventoried, 356 dangerous grants audited). Proof:
  same app in Toolbox and Omni, counts match; appop set and read back;
  freeze-restore cycle read back.
- **Extra Settings** — Private DNS (mode + specifier keys, 15-service
  catalog, DNS-over-TLS speed test with median ranking), animation
  scales, brightness bias with adaptive warning, telemetry cards, Doze
  state and constants presets, governor read with chosen-versus-actual,
  zram/memory readout, trim caches, power menu. Module
  `src/forge/ExtraSettings.kt` over the landed Private DNS core
  (38 checks passing, staged). PARTIAL. Proof: set in Omni, shell and
  Toolbox card agree; reset restores; speed ordering reproducible.
- **Console** — persistent uid-2000 shell session (state sticks because
  one process), Termux plane at Termux uid, agent steps gated per verb,
  cheat sheet and history as data. Modules `src/console/ShellSession.kt`
  plus Hands tools. PARTIAL (engine and broker proven; session and agent
  loop missing). Proof: directory persists across commands; identity reads
  correct per plane; declined agent write changes nothing, hash-checked.
- **Installer** — PackageInstaller sessions and fd-passed installs,
  split sets, signature-continuity check before any update, cert and hash
  shown pre-install, version and attribution read back after. Module
  `src/installer/Installer.kt`, deliberately narrow: house-signed or
  Zachary-picked files only. MISSING as organ. The forbidden combination
  — store plus crown plus silent update — is never assembled; that is
  PunkStore's shape and the reason it stays quarantined.
- **Hidden Settings** — 1,581 keys across global/secure/system,
  described catalog, edit with prior-value capture, history and restore.
  Module `src/forge/SettingsOrgan.kt`. MISSING. Proof: edit, shell
  readback, restore cycle; edited-keys filter matches history.
- **Saved Applications** — named lists and state profiles, re-apply as
  exact diff under dry-run. Serves Zachary's tap picks directly. MISSING.
- **Live Logcat organ** — filtered stream in-app, level/tag/package
  filters, record. PARTIAL (VM-side lane live tonight). Proof: counts
  match shell capture same window; crash surfaces inside two seconds.
- **Task Manager** — process sampling from `/proc`, CPU by jiffies delta,
  force-stop as the kill verb. PARTIAL/MISSING. Proof: top five matches
  `top` same minute within sampling noise.
- **Cleaner (SD Maid mechanism)** — scan-first rules over public storage
  and caches, list, Zachary picks, delete with df-delta readback; one-tap
  scan-and-delete never exists. Module `src/forge/Cleaner.kt`. MISSING;
  storage at 91 percent makes it the most immediately useful organ after
  Extra Settings.
- **Overlay/RRO browser** — list, enable, disable where the rung allows,
  readback; Monet writes labeled locked. MISSING, low priority.
- **Fonts builder** — Samsung font package construction; apply honestly
  locked by signature gate. MISSING, low priority.
- **Refused or locked, by design** — App Stores (absorb only the inverted
  quarantine gate), Morphe patcher (third-party modification), firewall
  iptables (uid 0), connected-device ADB (mesh is the house answer),
  root features beyond crown equivalence. Refusal is a registry state
  with a reason, not an omission.

## 4. Module map — every other unique app, same pipeline

- **Slot-watch and role-flip alarm** (from Pulse's role templates,
  defensive): watch holders and installer attribution, alert on drift,
  never auto-restore. Census logic already EXACT host-side; on-phone
  wrapper owed. First in queue because Pulse stole ASSISTANT three times
  tonight.
- **Broker watchdog and authorization roster** (Shizuku+ mechanism):
  server-death detection inside ten seconds, roster of the 38 API
  declarers and 12 authorized principals as a control surface.
- **Quarantine gate** (ShizuStore/PunkStore inverted): trust tiers landed
  in census; alert on installer-of-record change or silent update from a
  quarantine tier. Omni never becomes a store.
- **Dictation organ** (Ramblr mechanism): on-device speech model,
  polish, accessibility insertion, failure recovery surface. Proof: same
  audio through Ramblr and Omni, error rate and latency filed, works in
  airplane mode.
- **Slim keyboard** (Kinetica mechanism): separate package, two
  permissions, no network, bigram prediction, expansion, chord actions,
  dictation delegated to the dictation organ. Layout as data — this is
  what makes "rebuild the keyboard right now" a seconds-long operation.
- **Module system with signer** (Shevery persistence mechanism,
  house-signed only): signed modules, service autostart on broker attach,
  tampered module refused. Never two brokers.
- **Recipe runner** (AutoJs6 mechanism): scripted sequences over Hands
  tools only, quotas and watchdog, selector find. AutoJs6 retires after
  Hands parity, not before.
- **Pairing and read-tier scopes** (DroidPod mechanism): read before
  control, revoke kills session, no public funnel.
- **Display ladder** (VScreen mechanism): most-trusted virtual display
  first, degrade rung by rung, label the rung that held.
- **Ring finish** (Ringside mechanism): behavior already rebuilt in
  source; icon hoop, bevel, screenshots, visual re-grade.
- **Grant-drift alarm** (Pulse defensive): accessibility, overlay, or
  secure-settings re-added after a cut raises an alert with the actor
  named where the log proves it.

## 5. The system-knowledge layer — knowing the machine

"Understands everything the system is built on" becomes a maintained read
model with named sources and refresh rates: kernel and build identity;
`/proc` and `/sys` surfaces (cpufreq governors, zram, memory pressure,
thermal zones); deviceidle and standby state; package universe with
installer attribution and grant state; slot holders; accessibility and
notification-listener rosters; storage and cache pressure; logcat event
stream; usage history. Each fact carries source and timestamp and an
expiry class. The command layer reads this model before acting, which is
the difference between an assistant that asks what the phone holds and
one that tells Zachary what he has. Backward-first study feeds this
layer: history first, code review aimed by history, cold opens only to
verify what history cannot answer.

## 6. The self-programming loop — the living organism, systematized

### 6.1 The five stations

1. **Observe.** Senses stream events; census refreshes; Zachary's usage
   is the curriculum. An app he uses daily outranks an app he opened once.
2. **Learn.** Each observation becomes a ledger entry interrogated with
   three questions: what changed, what does it imply about a mechanism,
   what registry row or grade does it move. Unanswered implications spawn
   depth branches (6.2).
3. **Synthesize.** A branch that reaches a mechanism produces the
   extraction record first — source app and version, inputs, state,
   algorithm, privilege rung, persistence, failure modes, licence,
   behavior contract — then fresh house code from that record, red-first
   tests, rollback named before the slice lands.
4. **Parity-prove.** The checklist written before the build runs against
   the original and the house version on the S24. Host simulation caps at
   PARTIAL and is labeled host-simulated wherever reported.
5. **Install.** Staged slices install on Zachary's word, proof ledger
   updated, grades move, source app retirement considered only now.

The loop runs continuously at sense rate and deliberately at build rate.
It never skips a station: observation without learning is surveillance of
his own phone; synthesis without proof is tonight's failure repeated.

### 6.2 Learning intensity, as rules

- Depth-first until termination: a branch ends only in proof, in a named
  platform limit with the exact rung that blocks it, or in a decision
  that is Zachary's (money, HOME, crown, consent, removal, permanent
  deletion). "Probably" is not a termination state.
- Perfect recall means the ledger: every learned fact dated, sourced,
  retrievable, and corrected same-day when a live check contradicts it.
  Memory spoken in present tense without a fresh look is a defect class
  the fallback watchdog already hunts.
- Self-interrogation is scheduled, not hoped for: the nightly pass asks
  what changed, what grades moved, what branches are open, what expired.
  Open branches are listed with their next probe, never silently dropped.

## 7. The command path — hear, know, do, read back

### 7.1 Pipeline

Voice or text enters the dictation/intent layer. Intent resolves against
the system-knowledge model: which organ, which target, which verb class.
Reads execute immediately. Writes render an exact preview — command,
target, prior value, restore path — and execute under the approval
discipline: routine reversible writes proceed, destructive verbs wait for
the word, reserved decisions wait for Zachary's tap. Execution goes
through the one throat (Layer D). Readback verifies from the phone, not
from the command's exit code. The answer spoken is the readback in plain
words: what was asked, what the phone now holds, any mismatch named.

### 7.2 Latency budget

Warm shell standing, senses cached with timestamps, organs resident:
command-to-action in well under a second for shell verbs, readback inside
the same breath. "In the moment" is an engineering budget, measured, the
way warm-shell latency was measured tonight at 0.65 seconds against 2.5
cold.

### 7.3 Worked examples

- **"Kill that background service."** Intent resolves the named app
  against the process model; preview shows package, pid, standby bucket;
  force-stop through the broker; readback confirms pid gone and bucket
  state; spoken verdict names any service that respawns and why.
- **"Change this keyboard's theme / move these keys."** Layout and theme
  are data in the slim keyboard package; the organ edits the data,
  reloads the input method, readback is the rendered keyboard itself,
  screenshot-compared. No rebuild of the phone, no waiting on a store.
- **"Build me a keyboard that does X."** The loop runs at build rate:
  mechanism from the registry, synthesis into the keyboard package,
  parity checklist, install on his word. Minutes-to-hours, honestly
  labeled, never instant theater.
- **"Why is my home screen different?"** Slot-watch and logcat answer
  from evidence: holder before, holder after, timestamp, actor where
  proven, initiator unproven where not. Then the fix is offered as his
  tap or executed on his word, as tonight.

## 8. Gates and grades — what keeps the organism honest

The insides-doctrine gates bind every slice: backward-first study;
mechanism extraction record before synthesis; original code read before
house code written, fresh implementation from mechanism, licences
respected, hollow originals never replicated as parity; parity checklist
defined before build; EXACT earned only on-device with evidence filed;
PARTIAL names its divergences; DESIGN-ONLY is a miss reported as a miss in
the same sentence as the claim; MISSING is stated plainly. No source app
retires before replacement parity on-phone. Bones before skin; visual and
parity grades separate. A write without readback does not ship. The
fallback watchdog gates every report; the debug harness gates every
build; rollback is named per slice before it lands.

Reserved to Zachary, permanently: money, cancelling paid subscriptions,
HOME and crown changes, consent scopes, sign-ins, permanent deletions,
phone removals by his picks, platform-fact taps. The organism's intensity
stops at those doors and knocks.

## 9. Sequenced build queue — first slices first

Order is leverage times readiness divided by risk, from the census and
Toolbox plan queues merged:

1. **Readback gate extraction + Extra Settings card organ** on the landed
   Private DNS core. Proves the discipline on reversible settings; answers
   tonight's DNS Off-versus-record conflict with a surface Zachary taps.
2. **Slot-watch on-phone + grant-drift alarm.** Stops the Pulse loop from
   being discovered by accident.
3. **Hidden Settings organ.** Second slice candidate; history and restore
   make it safe.
4. **AppDetail: AppOps and Activities** over the existing inspector, plus
   classification badges and saved lists. Toolbox twin's deepest section
   closes here.
5. **Console shell session + Hands 17 tools on-phone.** The one hand;
   retirement sequence for VScreen, DroidPod, AutoJs6 unlocks only after.
6. **Cleaner organ.** Storage pressure is real tonight.
7. **Dictation organ, then slim keyboard.** Ear and hands of the session;
   keyboard layout-as-data lands here.
8. **Broker watchdog + roster, quarantine gate, module signer.** Authority
   layer hardened.
9. **Installer organ, recipe runner, display ladder, ring finish.**
   Remaining twin sections and unique-app organs.
10. **Census completion:** every remaining app through the pipeline or
    refused with reason, until the registry's completeness check passes
    with zero unclassified functions. That pass is "universally
    inclusive" as a test result.

Each slice: extraction record, red-first tests, build, on-device parity
checklist, grade movement filed, rollback named. Installs on Zachary's
word; staged slices wait without nagging, batched into the brief.

## 10. What done looks like

Omni open on the phone is the Toolbox twin inside a larger body: every
section present with identical behavior proven section by section, every
unique app's mechanism absorbed or refused with reason, senses always
knowing the phone's state, one hand acting through one throat, voice in
and readback out, the loop still learning at depth and still gated.
Zachary says do something; the system already knows the phone, already
holds the mechanism, acts in the moment, and reports what the phone now
holds. Nothing left out, nothing claimed past its grade. That is the
systematic form of the vision, and the queue above is the order it gets
built.
