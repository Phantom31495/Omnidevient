package com.zachery.omnidevient.face

import android.content.Context
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * The TATTOO — the powers registry. Every power is named with its
 * proof state, and the state is drawn ONLY from the proof files in
 * proof/: a power with no proof behind it is listed as UNPROVEN,
 * in plain sight, never dressed up. This table is updated by the
 * builder from the proof files at build time; the probe below
 * re-publishes it to powers.json so the record on the device
 * matches the record in the project.
 *
 * v2.3.0 (Zachary's order, 2026-11-30): the tattoo no longer IS
 * the face layer. The layer became THE FORGE — the personalization
 * & toolkit editor (forge/Forge.kt) — and this registry survives
 * as the Forge's evidence strip, because a listing of proof
 * states is evidence, not a control surface.
 */
object Powers {

    data class Power(val name: String, val state: String, val proofFile: String, val note: String)

    const val PROVEN = "PROVEN"
    const val PARTIAL = "PROVEN WITH LIMITS"
    const val UNPROVEN = "UNPROVEN"

    val POWERS: List<Power> = listOf(
        Power("Hub link — registration + presence home", PROVEN, "proof/DAY1-PROOF.md", "Node omnidevient live on the hub. (The mechanism beats quietly; the face no longer narrates it — Dream State F.)"),
        Power("Layered face + guided onboarding", PROVEN, "proof/DAY1-PROOF.md", "Conversation / dashboard / tools on one surface."),
        Power("Authority core — rung A/B operations with readback", PROVEN, "proof/DAY2-E3-PROOF.md", "Rung C honestly waits for the crown."),
        Power("Own shell broker — shell power beside Shizuku+", PROVEN, "proof/DAY2-E2-PROOF.md", "Differential vs Shizuku+ passed byte-identical."),
        Power("Broker self-start (libadb leg)", PARTIAL, "proof/DAY2-E2-PROOF.md", "Fitted to the pairing boundary; first pairing is his platform-consent act (NO_ENDPOINT)."),
        Power("Door channels D1–D6 readiness + fitting", PROVEN, "proof/DAY2-D-PROOF.md", "D1/D5 live, D6 dispatch-ready; D3 declared-not-default, D4 waiting its engine — as the board states."),
        Power("Voice gate — steady mic, no session strobe", PROVEN, "proof/FULL-RELEASE-VOICE60-PROOF.md", "Full-minute hold proven on the release build: samples continuous, mic held by the monitor alone; gate pattern first proven at proof/DAY2-VOICE-PROOF.md."),
        Power("Response pipeline — compound to gate to proof log", PARTIAL, "proof/DAY2-S-PROOF.md", "Pipes proven; mode weights NOT SET — they wait for his Q3 voice deep-dive."),
        Power("H1 hands — own background display session", PROVEN, "proof/DAY3-H1H2-PROOF.md", "Shell-created trusted display; apps launched in, frames and snapshots real."),
        Power("H2 fused reading — pixels + OCR + structure", PROVEN, "proof/DAY3-H1H2-PROOF.md", "GPU-black and empty-reader cases classified, never 'blank'; element leg blind on the hands display, recorded."),
        Power("OCR tier — ML Kit text from pixels", PROVEN, "proof/DAY3-OCR-FIX-PROOF.md", "22 pseudo-elements from a real frame; the packaging hole that killed it is gated shut."),
        Power("H4 gesture compiler + verified own-display dispatch", PROVEN, "proof/DAY3-H4-PROOF.md", "Chunked to the AOSP caps; dispatch verified by fused re-read content change."),
        Power("H4 real-display dispatch (D1)", UNPROVEN, "proof/DAY3-H4-PROOF.md", "Fitted and callback-verified in code, but gated behind his word for the real screen (Q23) — never exercised."),
        Power("H5 block routines — durable queue, dead-letter shelf, expiring exactly-once approval", PROVEN, "proof/DAY3-H5-PROOF.md", "Idempotent enqueue, retry, shelf, and approval lifecycle proven on device."),
        Power("F4 editor + builds in external Termux", PROVEN, "proof/DAY3-F4-PROOF.md", "Sora face; RUN_COMMAND result on PendingIntent + file channels; a real javac build ran in his Termux."),
        Power("F5 console behind the hidden gate", PROVEN, "proof/DAY3-F5-PROOF.md", "Full command registry behind 5 taps on the face title."),
        Power("Master shutoff — one tap stops the being fully", PROVEN, "proof/FULL-RELEASE-SHUTOFF-PROOF.md", "Pressed live on the release build: engine stopped, process ended, keyboard untouched. The broker is a separate shell-side process no in-app button can kill — stated, not hidden."),
        Power("F2 dashboard — tweak rows apply/readback/revert/validate", PROVEN, "proof/FULL-RELEASE-SKIN-PROOF.md", "Full registry (21 rows, 6 pages, 14 writable) cycled with device readbacks; net effect zero."),
        Power("Skin — every button a smart command, every command an input", PARTIAL, "proof/FULL-RELEASE-SKIN-PROOF.md", "Sweep oracle fixed for ALL-CAPS wrapped labels and re-run on the release build (result in FULL-RELEASE-REPORT.md); unexercisable buttons listed with reasons, never skipped silently."),
        Power("Accessibility engine — find, act, verify by re-read (Dream State A)", PROVEN, "proof/DREAM-A11Y-PROOF.md", "Node actions + global actions on the live service; every act verified against a fresh snapshot; coordinate dispatch on the real display stays behind his Q23 word."),
        Power("System manager — apps, permissions, settings, intents (Dream State C)", PROVEN, "proof/DREAM-SYSTEM-PROOF.md", "v2.1.0 fixed probe, all seven steps proven on device 2026-11-30: steps 1-6 in the probe JSON (permission cycle on a non-running package, state restored), step 7 (silent self-install) by external readback — lastUpdateTime after staging, version readback, healthy restart."),
        Power("Cross-app hands — elements + inputs on every app's screen", PARTIAL, "proof/DREAM-XAPP-PROOF.md", "v2.2.0: the engine's find/click/fill/scroll/global acts exposed on the system layer for the foreground app, node actions only (Q23 line held); the cross-app proof runs against Android Settings on this build — this row flips on its JSON."),
        Power("Command catalogue — detailed commands via shell + CLI/API", PARTIAL, "proof/DREAM-REGRESSION-PROOF.md", "v2.2.0: ten detailed commands on the commands layer (details, rung, readback shown before running), executing through the broker shell, intents, app APIs, and Termux RUN_COMMAND with apply → readback → verify."),
        Power("Liquid-glass face — One UI 9", PARTIAL, "proof/DREAM-REGRESSION-PROOF.md", "v2.8.0 (his feedback round): the whole face re-derived as One UI 9 liquid glass — aurora backdrop, glass sheets with specular rims and sheen, floating glass pills, the Sense radial and sheet in glass, every theme a glass palette from one token file. Framework drawables only; readable sizes and 56dp doors kept. Flips on the face screenshots."),
        Power("Folded senses — event outbox, version watch, speak-back (Dream State D)", PROVEN, "proof/DREAM-FOLD-PROOF.md", "Ziggster Assist's outbox, version snapshots+diff, and TTS speak-back re-implemented natively and proven on device."),
        Power("The crown — Device Owner (Dream State E)", UNPROVEN, "proof/DREAM-CROWN-PROOF.md", "Receiver fitted and declared; the handover verdict and its evidence live in DREAM-STATE-REPORT.md — this row flips only on dumpsys proof."),
        Power("The Forge — personalization & toolkit editor (the tattoo, rebuilt)", PARTIAL, "proof/FORGE-PROOF.md", "v2.3.0: the powers layer became an interactive editor forking the corpus toolkits (Majician settings catalog with custom values + validation, ShizuTools debloat/downgrade, Hail freeze at shell rung, App Manager per-app ops, SystemUI Tuner immersive/icon rows, TinyKit DNS/grayscale, aShell quick shell, LogFox log read; hide/audio-routing/backup held at their rungs with reasons on the face; '80bee' unidentified in the corpus, recorded). Flips on probe/forge.json."),
        Power("Chain operations — 100 multi-chain linked routines", PARTIAL, "proof/CHAINS-PROOF.md", "v2.4.0: 100 chains in 10 families (voice, morning & evening, battery/load, app control, comms, device care, hub-linked, Quest-linked, focus/quiet, safety/watch), each linking >=2 organs with apply -> readback -> verify per step, parameters editable in the Forge, triggers manual/voice/time/interval/notification; 96 runnable, 4 held at their rungs with reasons (Quest direct ADB, Quest cast, app hiding, app-data backup). Flips on probe/chains.json.")
    )

    fun runProbe(context: Context): String {
        val arr = JSONArray()
        for (p in POWERS) {
            arr.put(JSONObject().put("name", p.name).put("state", p.state)
                .put("proof", p.proofFile).put("note", p.note))
        }
        val out = JSONObject().put("powers", arr).put("count", POWERS.size)
            .put("proven", POWERS.count { it.state == PROVEN })
            .put("partial", POWERS.count { it.state == PARTIAL })
            .put("unproven", POWERS.count { it.state == UNPROVEN })
        val json = out.toString()
        ProbeSink.write(context, "powers", json)
        return json
    }
}
