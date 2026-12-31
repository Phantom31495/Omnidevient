package com.zachery.omnidevient.sense

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.chains.Chains
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.core.LearnedStore
import com.zachery.omnidevient.door.A11yEngine
import com.zachery.omnidevient.door.OmniAccessibilityService
import com.zachery.omnidevient.editor.TermuxBridge
import com.zachery.omnidevient.hands.FusedReader
import com.zachery.omnidevient.system.SystemManager
import com.zachery.omnidevient.voice.VoiceActions
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * SENSE RADIAL — the firing engine (Zachary's order, 2026-12-02).
 * Every radial release lands here and does something REAL through
 * an existing organ, with the organ's own verified readback as the
 * result. Results are delivered to the Talk face as a visible
 * result (BeingState.pendingSense + a conversation-bound outbox
 * record) and recorded in the on-device usage learning.
 *
 * Posture laws, unchanged in the fast path:
 * - ask-first class (shell steps, approval chains, destructive
 *   code entries) parks as ASK unless the caller carries his
 *   explicit confirm (approved=true — the Forge two-step or the
 *   radial's own long-press confirm sheet);
 * - the radial is HIS control surface: it fires the commands HE
 *   picks; it never drives his screen on its own initiative.
 */
object SenseActions {

    data class FireResult(val ok: Boolean, val label: String, val detail: String)

    /** Live script output lines for the console sheet (in-memory;
     *  the sheet polls this while a script runs). */
    val liveOutput = CopyOnWriteArrayList<String>()
    @Volatile var scriptRunning: Boolean = false
        private set
    @Volatile private var stopRequested: Boolean = false

    fun requestStop() { stopRequested = true }

    // ---------------- inner ring: the senses ----------------

    fun fireLook(context: Context): FireResult {
        val svc = OmniAccessibilityService.instance
            ?: return FireResult(false, "Look", "FAILED: accessibility service not bound — the fused read has no eyes")
        val fg = svc.foregroundPackage
        val fusion = FusedReader.read(context, fg, 0)
        val labels = A11yEngine.snapshot().take(12).joinToString(", ") { it.label() }
        val detail = "foreground=$fg elements=${fusion.elementCount} fusion=${fusion.state}" +
            (if (labels.isNotEmpty()) " — $labels" else "")
        deliver(context, "look", detail)
        return FireResult(true, "Look", detail)
    }

    fun fireListen(context: Context): FireResult {
        // A voice session is an ear, not a headless act: open the
        // call face, where CallActivity owns the recognizer on the
        // main thread (the main-thread law). The radial never
        // creates a SpeechRecognizer from a background thread.
        val r = launchComponent(context, "com.zachery.omnidevient/com.zachery.omnidevient.call.CallActivity")
        return if (r.ok) FireResult(true, "Listen", "voice session opened — the call face is listening")
        else FireResult(false, "Listen", r.detail)
    }

    fun fireNote(context: Context, text: String): FireResult {
        val note = text.ifBlank { "Sense note at ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())}" }
        LearnedStore.record(context, "sense-note", "radial", note, true)
        val back = LearnedStore.entries(context).lastOrNull {
            it.optString("kind") == "sense-note" && it.optString("detail") == note.take(240)
        }
        val ok = back != null
        val detail = if (ok) "note saved to learning memory: ${note.take(120)}"
        else "FAILED: note write did not read back from learned.jsonl"
        deliver(context, "note", detail)
        return FireResult(ok, "Note", detail)
    }

    fun fireAsk(context: Context): FireResult {
        val r = launchComponent(context, "com.zachery.omnidevient/com.zachery.omnidevient.face.MainActivity")
        return if (r.ok) FireResult(true, "Ask", "Talk face opened")
        else FireResult(false, "Ask", r.detail)
    }

    // ---------------- middle ring: usage-ordered shortcuts ----------------

    data class Shortcut(val id: String, val label: String, val fire: (Context) -> FireResult)

    /** The candidate pool; the ring shows them ordered by his REAL
     *  usage (SenseStore.usageOrder), defaults first for a new user. */
    fun shortcutPool(): List<Shortcut> = listOf(
        Shortcut("chain:voice-battery-report", "Battery chain") { c -> runChainShortcut(c, "voice-battery-report", "Battery chain") },
        Shortcut("cmd:battery", "Battery") { c -> runCatalogShortcut(c, "battery", "Battery") },
        Shortcut("cmd:storage", "Storage") { c -> runCatalogShortcut(c, "storage", "Storage") },
        Shortcut("cmd:foreground", "Foreground") { c -> runCatalogShortcut(c, "foreground", "Foreground") },
        Shortcut("chain:care-lane-health", "Lane health") { c -> runChainShortcut(c, "care-lane-health", "Lane health") },
        Shortcut("forge:screen-off-check", "Screen-off armed?") { c ->
            val armed = com.zachery.omnidevient.forge.Forge.screenOffArmed(c)
            FireResult(armed, "Screen-off armed?", if (armed) "Omni admin active — screen-off is armed for his tap in the Forge" else "Omni admin NOT active — screen-off is not armed")
        },
        Shortcut("app:settings", "Settings app") { c ->
            val r = SystemManager.launchApp(c, "com.android.settings")
            FireResult(r.ok, "Settings app", r.detail)
        },
        Shortcut("chain:focus-immersive-on", "Focus mode") { c -> runChainShortcut(c, "focus-immersive-on", "Focus mode") }
    )

    fun middleRing(context: Context): List<Shortcut> {
        val pool = shortcutPool().associateBy { it.id }
        val ordered = SenseStore.usageOrder(context).mapNotNull { pool[it] } +
            shortcutPool().filter { it.id !in SenseStore.usage(context).keys }
        // AppSense learned shortcuts (2026-12-15): mined repeated
        // flows take up to 3 ring slots, ranked by time saved.
        // Destructive-class flows never enter the one-tap ring —
        // they stay word-gated proposals, not pill taps.
        val learned = try {
            com.zachery.omnidevient.appsense.AppSense.proposals(context)
                .filter { !it.destructive }.take(3).map { p ->
                    Shortcut(p.id, p.title.take(28)) { c ->
                        val r = com.zachery.omnidevient.appsense.AppSense
                            .replay(c, p, wordGiven = false)
                        deliver(c, "learned:${p.id}", r.detail)
                        FireResult(r.ok, p.title.take(28), r.detail)
                    }
                }
        } catch (e: Exception) { emptyList() }
        return (learned + ordered).take(8)
    }

    private fun runCatalogShortcut(context: Context, id: String, label: String): FireResult {
        val cmd = com.zachery.omnidevient.commands.Catalog.COMMANDS.firstOrNull { it.id == id }
            ?: return FireResult(false, label, "FAILED: catalogue entry '$id' missing")
        val out = try { cmd.run(context) } catch (e: Exception) { "FAILED: ${e.message}" }
        deliver(context, "shortcut:$id", out)
        return FireResult(!out.startsWith("FAILED"), label, out)
    }

    private fun runChainShortcut(context: Context, id: String, label: String): FireResult {
        val r = Chains.runChain(context, id, emptyMap(), "SENSE", approved = false)
        deliver(context, "shortcut:chain:$id", "${r.status}: ${r.summary}")
        return FireResult(r.status == "OK", label, "${r.status}: ${r.summary}")
    }

    // ---------------- macros ----------------

    @Volatile var recording: Boolean = false
        private set
    private val recordBuffer = CopyOnWriteArrayList<JSONObject>()

    fun startRecording() { recordBuffer.clear(); recording = true }
    fun stopRecording(context: Context, name: String): FireResult {
        recording = false
        val steps = JSONArray()
        for (s in recordBuffer) steps.put(s)
        if (steps.length() == 0) return FireResult(false, "Macro", "nothing was captured — no steps to save")
        val ok = SenseStore.saveMacro(context, name, steps)
        val back = SenseStore.macro(context, name)
        return if (ok && back != null && back.steps.length() == steps.length())
            FireResult(true, "Macro '$name'", "saved ${steps.length()} steps; readback matches")
        else FireResult(false, "Macro '$name'", "FAILED: macro save did not read back")
    }

    /** Called by the accessibility service while recording: a real
     *  click (with its element text) or a foreground change becomes
     *  a macro step. Recording is HIS act, started from the radial. */
    fun captureStep(step: JSONObject) {
        if (!recording) return
        if (recordBuffer.size < 200) recordBuffer.add(step)
    }

    fun runMacro(context: Context, name: String, approved: Boolean): FireResult {
        val m = SenseStore.macro(context, name)
            ?: return FireResult(false, "Macro '$name'", "FAILED: no macro named '$name' in the on-device library")
        val log = StringBuilder()
        for (i in 0 until m.steps.length()) {
            val s = m.steps.optJSONObject(i) ?: continue
            val type = s.optString("type")
            val r: Pair<Boolean, String> = when (type) {
                "launch" -> { val res = SystemManager.launchApp(context, s.optString("pkg")); res.ok to res.detail }
                "tapText" -> { val res = A11yEngine.clickText(context, s.optString("label")); res.ok to res.detail }
                "input" -> { val res = A11yEngine.setText(context, s.optString("text")); res.ok to res.detail }
                "chain" -> {
                    val cr = Chains.runChain(context, s.optString("id"), emptyMap(), "SENSE", approved)
                    (cr.status == "OK") to "${cr.status}: ${cr.summary}"
                }
                "shell" -> {
                    if (!approved) false to "ASK FIRST: shell step '${s.optString("cmd").take(60)}' needs his confirm — macro parked, nothing further ran"
                    else { val er = BrokerLane.exec(s.optString("cmd")); er.ok to "exit=${er.exitCode} ${er.stdout.trim().take(160)}" }
                }
                "wait" -> { try { Thread.sleep(s.optLong("ms", 500).coerceIn(0, 10_000)) } catch (e: Exception) { }; true to "waited" }
                else -> false to "unknown step type '$type'"
            }
            log.append("step ${i + 1} $type: ${if (r.first) "ok" else "STOP"} — ${r.second.take(140)}\n")
            if (!r.first) {
                val detail = log.toString().trim()
                deliver(context, "macro:$name", detail)
                return FireResult(false, "Macro '$name'", detail)
            }
        }
        val detail = "macro '$name' ran end-to-end: ${m.steps.length()} steps\n$log".trim()
        deliver(context, "macro:$name", detail)
        return FireResult(true, "Macro '$name'", detail)
    }

    // ---------------- scripts ----------------

    fun runScriptBody(context: Context, kind: String, body: String): Pair<Boolean, String> {
        scriptRunning = true; stopRequested = false
        liveOutput.clear()
        fun line(s: String) { liveOutput.add(s); if (liveOutput.size > 400) liveOutput.removeAt(0) }
        try {
            line("> $kind script starting")
            val result: Pair<Boolean, String> = when (kind) {
                "shell" -> {
                    val r = BrokerLane.exec(body)
                    line(r.stdout.trim()); if (r.stderr.isNotBlank()) line("stderr: ${r.stderr.trim().take(300)}")
                    line("exit=${r.exitCode}")
                    r.ok to "exit=${r.exitCode}\n${r.stdout.trim().take(1200)}"
                }
                "termux", "python" -> {
                    TermuxBridge.clearResult(context)
                    val exe: String; val args: Array<String>
                    if (kind == "python") {
                        exe = "/data/data/com.termux/files/usr/bin/python3"
                        args = arrayOf("-c", body)
                    } else {
                        exe = "/data/data/com.termux/files/usr/bin/bash"
                        args = arrayOf("-c", body)
                    }
                    val dispatch = TermuxBridge.run(context, exe, args,
                        "/data/data/com.termux/files/home", "Sense script runner")
                    line("dispatched: $dispatch")
                    val res = TermuxBridge.awaitResult(context, 60_000)
                    if (res == null) false to "FAILED: Termux sent no result back within 60 s (dispatch: $dispatch)"
                    else {
                        val exit = res.optInt("exit_code", -1)
                        val out = res.optString("stdout").take(1200)
                        line(out); line("exit=$exit")
                        (exit == 0) to "exit=$exit\n$out"
                    }
                }
                else -> false to "FAILED: unknown script kind '$kind' (shell | termux | python)"
            }
            if (stopRequested) line("(stop was requested — the run had already finished its current step)")
            return result
        } finally {
            scriptRunning = false
        }
    }

    fun runScript(context: Context, name: String): FireResult {
        val s = SenseStore.script(context, name)
            ?: return FireResult(false, "Script '$name'", "FAILED: no script named '$name' in the on-device library")
        val (ok, out) = runScriptBody(context, s.kind, s.body)
        deliver(context, "script:$name", out)
        return FireResult(ok, "Script '$name'", out)
    }

    // ---------------- intents ----------------

    fun fireIntent(context: Context, e: SenseCatalog.IntentEntry, extrasOverride: Map<String, String>): FireResult {
        val extras = e.extras + extrasOverride
        val detail: String
        val ok: Boolean
        when (e.kind) {
            "OMNI" -> {
                val r = launchComponent(context, e.component, extras)
                ok = r.ok; detail = r.detail
            }
            else -> {
                // ACTION / DEEP_LINK through the shell fire path so the
                // resumed-activity readback verifies the fire, with the
                // edited extras appended as --es pairs.
                val cmd = StringBuilder("am start -a ${e.action}")
                if (e.data.isNotEmpty()) cmd.append(" -d '${e.data}'")
                for ((k, v) in extras) cmd.append(" --es '$k' '${v.replace("'", "")}'")
                val r = BrokerLane.exec(cmd.toString())
                Thread.sleep(600)
                val top = SystemManager.topActivity()
                ok = r.ok || r.stdout.contains("Starting")
                detail = "fired ${e.action}${if (e.data.isNotEmpty()) " (${e.data})" else ""}" +
                    (if (extras.isNotEmpty()) " extras=$extras" else "") + "; resumed: ${top.take(140)}"
                EventOutbox.record(context, "SENSE_INTENT", JSONObject()
                    .put("id", e.id).put("action", e.action).put("ok", ok))
            }
        }
        SenseStore.recordUse(context, "intent:${e.id}")
        deliver(context, "intent:${e.id}", detail)
        return FireResult(ok, e.name, detail)
    }

    // ---------------- shared ----------------

    fun launchComponent(context: Context, flat: String, extras: Map<String, String> = emptyMap()): SystemManager.Res {
        val parts = flat.split("/", limit = 2)
        if (parts.size != 2) return SystemManager.Res(false, "FAILED: bad component '$flat'")
        return try {
            val intent = Intent().setComponent(ComponentName(parts[0], parts[1]))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            for ((k, v) in extras) intent.putExtra(k, v)
            context.startActivity(intent)
            SystemManager.Res(true, "launched $flat")
        } catch (e: Exception) {
            SystemManager.Res(false, "FAILED: launch $flat: ${e.message}")
        }
    }

    /** Deliver a result into the Talk face: a volatile the face's
     *  listener renders as a conversation bubble (the DeepQueue
     *  pattern), plus the durable outbox record. */
    fun deliver(context: Context, what: String, detail: String) {
        try {
            com.zachery.omnidevient.core.BeingState.pendingSense =
                "Sense — $what: ${detail.take(600)}"
            com.zachery.omnidevient.core.BeingState.changed()
        } catch (e: Exception) { }
        EventOutbox.record(context, "SENSE", JSONObject()
            .put("what", what).put("detail", detail.take(300)))
    }

    fun fireById(context: Context, id: String): FireResult {
        SenseStore.recordUse(context, id)
        return when {
            id == "sense:look" -> fireLook(context)
            id == "sense:listen" -> fireListen(context)
            id == "sense:note" -> fireNote(context, "")
            id == "sense:ask" -> fireAsk(context)
            id.startsWith("macro:") -> runMacro(context, id.removePrefix("macro:"), approved = false)
            id.startsWith("script:") -> runScript(context, id.removePrefix("script:"))
            id.startsWith("intent:") -> {
                val e = SenseCatalog.INTENTS.firstOrNull { "intent:${it.id}" == id }
                    ?: return FireResult(false, id, "FAILED: intent entry gone")
                fireIntent(context, e, emptyMap())
            }
            id.startsWith("code:") -> {
                val e = SenseCatalog.codeLibrary(context).firstOrNull { "code:${it.id}" == id }
                    ?: return FireResult(false, id, "FAILED: code entry gone")
                val (ok, out) = SenseCatalog.runCode(context, e, approved = false)
                deliver(context, id, out)
                FireResult(ok, e.name, out)
            }
            else -> {
                val sc = shortcutPool().firstOrNull { it.id == id }
                if (sc != null) sc.fire(context)
                else FireResult(false, id, "FAILED: unknown radial action '$id'")
            }
        }
    }
}
