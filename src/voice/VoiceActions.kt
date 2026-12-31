package com.zachery.omnidevient.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.zachery.omnidevient.commands.Catalog
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.system.ResourceManager
import com.zachery.omnidevient.system.SystemManager
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * SYSTEM-LEVEL VOICE ACTIONS (Zachary's order, 2026-11-30):
 * spoken phrase → recognized intent → authority-rung check →
 * execution through the same lanes as everything else (catalogue
 * commands, SystemManager, ResourceManager, the accessibility
 * engine's node actions) → verification by readback → spoken +
 * visual confirmation of what was ACTUALLY done. A result is
 * never claimed from dispatch alone: every executor here returns
 * its readback, and that readback is what gets spoken.
 *
 * Session law: a listening session starts from the visible face
 * (Android 14+ mic-FGS law). Nothing about speech is stored —
 * the phrase is matched and discarded; only the ACTION and its
 * verified outcome land in the outbox (VoiceGate law).
 *
 * Q3 LINE, HELD: the response-mode weights (when Omni acts at
 * once vs asks first) are NOT touched and NOT invented here.
 * The pipeline uses the existing conservative defaults only:
 * reversible system actions act + report; outward / financial /
 * irreversible-class actions (force-stop another app, disabling
 * apps) become a PENDING ASK on the face, executed only on his
 * explicit Confirm tap there. The weights themselves await his
 * Q3 voice deep-dive.
 */
object VoiceActions {

    /** A pending ASK-first action, shown on the face for his Confirm. */
    @Volatile var pendingAsk: String? = null
        private set
    @Volatile private var pendingRun: ((Context) -> String)? = null
    @Volatile private var pendingIntent: String? = null

    data class Outcome(val heard: String, val intent: String, val mode: String, val result: String)

    private fun catalog(id: String): Catalog.Cmd = Catalog.COMMANDS.first { it.id == id }

    /**
     * Match a phrase to an intent and execute (or park as an ASK).
     * Pure routing — the same entry the live recognizer and the
     * probe both call, so the proof exercises the real pipeline.
     */
    fun executePhrase(context: Context, phrase: String, fromPlanner: Boolean = false): Outcome {
        val p = phrase.lowercase().trim()
        fun done(intent: String, mode: String, result: String): Outcome {
            EventOutbox.record(context, "VOICE_ACTION", JSONObject()
                .put("intent", intent).put("mode", mode).put("result", result.take(200)))
            // Learning memory W-2: direct (non-Planner) voice
            // outcomes are remembered too. Planner steps are
            // recorded by the Planner itself (W-1) — the guard
            // keeps one step from being written twice.
            if (!fromPlanner && intent != "unknown") {
                try {
                    com.zachery.omnidevient.core.LearnedStore.recordOutcome(
                        context, "voice", intent, result,
                        ok = !result.startsWith("FAILED") && mode != "ASK",
                        verified = mode == "ACT" && !result.startsWith("FAILED"))
                } catch (e: Exception) { }
            }
            return Outcome(phrase, intent, mode, result)
        }
        // Chain operations hook (2026-12-02): an exact chain trigger
        // phrase — or "run chain <name>" — runs that chain. Exact
        // match only: no built-in command above can be shadowed,
        // and approval chains answer ASK here, never execute.
        com.zachery.omnidevient.chains.Chains.matchVoice(context, phrase)?.let { chainId ->
            val r = com.zachery.omnidevient.chains.Chains.runChain(context, chainId, emptyMap(), "VOICE", approved = false)
            return done("chain:$chainId", if (r.status == "ASK") "ASK" else "ACT", r.summary)
        }
        return when {
            p.contains("battery") ->
                done("battery", "ACT", catalog("battery").run(context))
            p.contains("storage") || p.contains("free space") && !p.contains("trim") ->
                done("storage", "ACT", catalog("storage").run(context))
            p.contains("trim") || p.contains("relief") || p.contains("clean cache") ->
                done("trimCaches", "ACT", ResourceManager.trimCaches(context).let { "${if (it.ok) "OK" else "FAILED"}: ${it.detail}" })
            p.contains("load") || p.contains("resource") ->
                done("readLoad", "ACT", ResourceManager.readLoadText(context))
            p.contains("what app") || p.contains("foreground") || p.contains("open app") && p.contains("what") ->
                done("foreground", "ACT", catalog("foreground").run(context))
            p.contains("open settings") ->
                done("settings-intent", "ACT", catalog("settings-intent").run(context))
            p.contains("screen timeout") ->
                done("timeout", "ACT", catalog("timeout").run(context))
            p.contains("wi-fi") || p.contains("wifi") ->
                done("wifi", "ACT", catalog("wifi").run(context))
            p.contains("go home") ->
                done("globalHome", "ACT", SystemManager.uiGlobal(context, "home").let { "${if (it.ok) "OK" else "FAILED"}: ${it.detail}" })
            p.contains("go back") ->
                done("globalBack", "ACT", SystemManager.uiGlobal(context, "back").let { "${if (it.ok) "OK" else "FAILED"}: ${it.detail}" })
            p.contains("scroll") ->
                done("scroll", "ACT", SystemManager.uiScroll(context).let { "${if (it.ok) "OK" else "FAILED"}: ${it.detail}" })
            p.contains("force stop") || p.contains("force-stop") -> {
                // ASK-first class: another app's lifecycle is not a
                // reversible self-action. Park it for his Confirm.
                val target = p.substringAfter("force stop").substringAfter("force-stop").trim()
                if (target.isEmpty()) {
                    done("forceStop", "ASK", "Say which app to force-stop — for example, 'force stop facebook'. Nothing was stopped.")
                } else {
                    pendingAsk = "Force-stop the app matching '$target'?"
                    pendingIntent = "forceStop"
                    pendingRun = { ctx ->
                        val apps = SystemManager.listApps(ctx, includeSystem = true)
                        val match = apps.firstOrNull { it.label.lowercase().contains(target) || it.pkg.contains(target) }
                        if (match == null) "FAILED: no installed app matches '$target'"
                        else ResourceManager.forceStopVerified(match.pkg).let { "${if (it.ok) "OK" else "FAILED"}: ${it.detail}" }
                    }
                    // Memory informs the ask, never answers it
                    // (§3.4.3): a standing approval is quoted.
                    var clause = ""
                    try {
                        val ap = com.zachery.omnidevient.core.LearnedStore.latestApproval(context, "ask:forceStop")
                        if (ap != null && ap.optBoolean("approved")) {
                            val when_ = java.text.SimpleDateFormat("MMM d", java.util.Locale.US)
                                .format(java.util.Date(ap.optLong("atMs")))
                            clause = " You approved a force-stop on $when_ — it still waits for your Confirm."
                        }
                    } catch (e: Exception) { }
                    done("forceStop", "ASK", "Force-stop is an ask-first action. On the face: \"$pendingAsk\" — tap Confirm voice action to run it, or Cancel to drop it. Nothing has been stopped yet.$clause")
                }
            }
            p.isEmpty() ->
                done("none", "ACT", "I didn't hear a phrase. Nothing was done.")
            else -> {
                // No organ owns this phrase. The command-layer answer
                // ("matches no command") is retired by his order
                // 2026-12-02: the Planner routes it to the on-device
                // brain, which answers or delegates. When the Planner
                // itself is the caller, report unknown plainly and let
                // it do the routing — and never speak his own words
                // back at him either way.
                if (fromPlanner) {
                    done("unknown", "ACT", "no on-device command owns this")
                } else {
                    val planned = com.zachery.omnidevient.brain.Planner.execute(context, phrase)
                    done("brain", "ACT", planned.report)
                }
            }
        }
    }

    /** Execute the parked ASK on his Confirm tap (face only). */
    fun confirmPending(context: Context): String {
        val run = pendingRun ?: return "Nothing is waiting for confirmation."
        val label = pendingAsk ?: "the pending action"
        val intent = pendingIntent ?: "forceStop"
        pendingRun = null; pendingAsk = null; pendingIntent = null
        val r = run(context)
        EventOutbox.record(context, "VOICE_ACTION", JSONObject()
            .put("intent", "confirmPending").put("mode", "CONFIRMED").put("result", r.take(200)))
        // Learning memory W-5: his Confirm is an approval of that
        // act — remembered (it never becomes a standing bypass).
        try {
            com.zachery.omnidevient.core.LearnedStore.recordApproval(
                context, "ask:$intent", approved = true, source = "VOICE")
        } catch (e: Exception) { }
        return "$label — $r"
    }

    fun cancelPending(context: Context, learn: Boolean = true): String {
        val label = pendingAsk ?: "nothing"
        val intent = pendingIntent
        pendingRun = null; pendingAsk = null; pendingIntent = null
        // Learning memory W-7: cancelling a parked ASK is the
        // strongest correction signal on the device — a dropped
        // ask teaches the being not to reach for that act again.
        // (The probe passes learn=false: a simulated cancel is a
        // fixture of the mechanism, not Zachary correcting it.)
        if (intent != null && learn) {
            try {
                com.zachery.omnidevient.core.LearnedStore.recordCorrection(
                    context, "intent", intent, intent, "", label, "VOICE", verified = true)
            } catch (e: Exception) { }
        }
        return "Dropped: $label. Nothing was done."
    }

    /**
     * One listening session, started from the visible face.
     * SpeechRecognizer is main-thread-only (house law): created
     * and driven on the main looper, exactly as VoiceGate's
     * handoff does. The phrase is matched and discarded — never
     * stored, never sent.
     */
    fun listenOnce(context: Context, onDone: (Outcome) -> Unit) {
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).post {
            var recognizer: SpeechRecognizer? = null
            val latch = CountDownLatch(1)
            var outcome: Outcome? = null
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(app)
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val phrase = texts?.firstOrNull() ?: ""
                        Thread { outcome = executePhrase(app, phrase); latch.countDown() }.start()
                    }
                    override fun onError(error: Int) {
                        outcome = Outcome("", "error", "ACT", "The recognizer reported error $error. Nothing was done.")
                        latch.countDown()
                    }
                    override fun onReadyForSpeech(params: Bundle?) { }
                    override fun onBeginningOfSpeech() { }
                    override fun onRmsChanged(rmsdB: Float) { }
                    override fun onBufferReceived(buffer: ByteArray?) { }
                    override fun onEndOfSpeech() { }
                    override fun onPartialResults(partialResults: Bundle?) { }
                    override fun onEvent(eventType: Int, params: Bundle?) { }
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)
            } catch (e: Exception) {
                outcome = Outcome("", "error", "ACT", "Listening could not start: ${e.javaClass.simpleName}: ${e.message}")
                latch.countDown()
            }
            Thread {
                latch.await(15, TimeUnit.SECONDS)
                try { Handler(Looper.getMainLooper()).post { try { recognizer?.destroy() } catch (e: Exception) { } } } catch (e: Exception) { }
                val o = outcome ?: Outcome("", "timeout", "ACT", "No phrase arrived in time. Nothing was done.")
                // Spoken confirmation of the verified result, then
                // the face shows the same words.
                try { SpeakBack.speakAndAwait(app, o.result.take(220), 12_000) } catch (e: Exception) { }
                onDone(o)
            }.start()
        }
    }

    /**
     * THE VOICE-ACTION PROOF — synthetic phrases through the real
     * pipeline (no mic: the recognizer is the only leg a probe
     * cannot speak into, and it is proven separately by the voice
     * gate). Proves intent → rung → execution → readback for an
     * ACT command, the ASK parking for force-stop, and the
     * unknown-phrase honesty. Writes probe/voice-actions.json.
     */
    fun runProbe(context: Context): String {
        val steps = org.json.JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            ProbeSink.write(context, "voice-actions", JSONObject()
                .put("organ", "VOICE_ACTIONS").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        val act = executePhrase(context, "what is the battery level")
        step("actCommand", act.intent == "battery" && act.result.isNotEmpty() && !act.result.startsWith("FAILED"),
            "intent=${act.intent} mode=${act.mode} result=${act.result.take(140)}")
        val ask = executePhrase(context, "force stop facebook")
        step("askFirstParks", ask.mode == "ASK" && pendingAsk != null,
            "mode=${ask.mode} pendingAsk=$pendingAsk")
        val dropped = cancelPending(context, learn = false)
        step("askCancelDrops", pendingAsk == null, dropped)
        // Post-brain contract (2026-12-02): an unmatched phrase is
        // answered by the on-device brain (intent "brain") or, with
        // the brain down, reports that plainly — it is never claimed
        // as an organ act and never echoes the phrase back.
        val unknown = executePhrase(context, "dance a little jig")
        step("unknownHonest",
            (unknown.intent == "brain" && unknown.result.isNotEmpty()) ||
                (unknown.intent == "unknown" && unknown.result.contains("Nothing was done")),
            "intent=${unknown.intent} result=${unknown.result.take(140)}")
        val out = JSONObject().put("organ", "VOICE_ACTIONS").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "voice-actions", json)
        return json
    }
}
