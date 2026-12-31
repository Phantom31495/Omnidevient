package com.zachery.omnidevient.brain

import android.content.Context
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.core.LearnedStore
import com.zachery.omnidevient.core.LinkState
import com.zachery.omnidevient.voice.VoiceActions
import org.json.JSONArray
import org.json.JSONObject

/**
 * THE PLANNER — the split-brain router (SPLIT-BRAIN-MEMORY-DESIGN
 * §2, shipped v2.6.0). Every step of a request is answered by
 * exactly one mind, chosen in this order:
 *
 * 1. CORRECTION GATE — a verified learned correction binds the
 *    step: it is suppressed (or redirected), and the reply says
 *    so. Memory is consulted BEFORE acting.
 * 2. ORGAN — VoiceActions' exact intents and chain triggers:
 *    verified readbacks, no model, no network. The ASK class
 *    still parks for his Confirm; a correction against the
 *    intent drops the park.
 * 3. LEARNED FLOW — a flow that verified at least twice replays
 *    through the accessibility engine, verified as always.
 * 4. CLASSIFY — deterministic DEEP markers (explicit depth,
 *    long-form production, reasoning shapes, length) route to
 *    the DEEP tier; everything else unknown is REFLEX.
 * 5. REFLEX — the on-device brain under a hard 45 s budget, no
 *    network wait. It may delegate (DO:) or escalate (DEEP:).
 * 6. DEEP — Muse through the hub, via the durable DeepQueue:
 *    enqueued on this phone, posted when the link allows, and
 *    the answer surfaces in the conversation when it lands. The
 *    hub is NEVER waited on in the turn that asked (Q7: the
 *    on-device mind is primary; the hub is depth only).
 *
 * Every step's mind is recorded (PlanResult.minds + the PLAN
 * event) and every step's outcome is written to learning memory
 * (W-1). Knowledge answers from the reflex tier are labelled
 * "On this phone:"; deep answers arrive labelled "Muse,
 * through the hub:"; organ readbacks speak for themselves.
 * No reply ever repeats his words back at him.
 */
object Planner {

    data class PlanResult(val steps: List<String>, val report: String, val minds: List<String>)

    enum class Tier { ORGAN, REFLEX, DEEP }

    fun isMultiStep(phrase: String): Boolean {
        val p = phrase.lowercase()
        return p.contains(" and then ") || p.contains(" then ") || p.contains("; ")
    }

    private val DEEP_MARKERS = listOf(
        "ask claude", "ask the hub", "ask deep", "think hard", "think deeply", "use the hub",
        "write me", "write a", "draft", "compose", "essay", "letter to", "story", "poem", "script for",
        "why does", "why is", "explain in depth", "compare", "pros and cons", "should i",
        "what would happen if", "plan for", "plan a", "steps to", "debug", "what's wrong with",
        "and what about that", "why did it"
    )

    /** Deterministic tier classification for a step no organ owns. */
    fun classify(part: String): Tier {
        val p = part.lowercase()
        if (part.length > 280) return Tier.DEEP
        return if (DEEP_MARKERS.any { p.contains(it) }) Tier.DEEP else Tier.REFLEX
    }

    /** Execute a (possibly multi-step) request; returns the spoken report. */
    fun execute(context: Context, phrase: String): PlanResult =
        executeWithHistory(context, phrase, emptyList())

    fun executeWithHistory(
        context: Context, phrase: String, history: List<Pair<String, String>>
    ): PlanResult {
        try { DeepQueue.pumpAsync(context) } catch (e: Exception) { }
        val raw = phrase.split(Regex("\\s+and then\\s+|\\s+then\\s+|;\\s*"), limit = 6)
            .map { it.trim() }.filter { it.isNotEmpty() }
        val parts = if (raw.isEmpty()) listOf(phrase) else raw
        val lines = mutableListOf<String>()
        val minds = mutableListOf<String>()
        val multi = parts.size > 1
        for ((i, part) in parts.withIndex()) {
            val (line, mind) = executeStep(context, part, history)
            lines.add(if (multi) "Step ${i + 1}: $line" else line)
            minds.add(mind)
        }
        val report = lines.joinToString("\n")
        val mindsJson = JSONArray()
        for (m in minds) mindsJson.put(m)
        EventOutbox.record(context, "PLAN", JSONObject()
            .put("phrase", phrase.take(160)).put("steps", parts.size)
            .put("report", report.take(300)).put("minds", mindsJson))
        return PlanResult(parts, report, minds)
    }

    private fun executeStep(
        context: Context, part: String, history: List<Pair<String, String>>, depth: Int = 0
    ): Pair<String, String> {
        val norm = LearnedStore.normalize(part)

        // W-8: a correction stated in this very turn is learned
        // first, then honoured.
        if (depth == 0) correctionCapture(context, part, norm)?.let { return it to "SUPPRESSED" }

        // 1. Correction gate (phrase match — his corrections are phrases).
        val gate = if (depth == 0) LearnedStore.correctionFor(context, norm, emptyList()) else null
        if (gate != null) {
            val line = suppressedLine(context, gate)
            LearnedStore.recordOutcome(context, "planner", "correction", line, ok = true, verified = true)
            return line to "SUPPRESSED"
        }

        // Advisory corrections never suppress (§3.4.1): when one
        // binds, the reply gains a single clause naming it.
        val advisory = LearnedStore.advisoryFor(context, norm)
        fun advised(line: String): String =
            if (advisory == null) line
            else "$line You flagged this in feedback: \"${advisory.optString("detail").take(120)}\"."

        // 2. Organs.
        val outcome = VoiceActions.executePhrase(context, part, fromPlanner = true)
        if (outcome.intent != "unknown") {
            // Intent-match correction: an ASK whose intent he
            // corrected is dropped, never parked.
            if (outcome.mode == "ASK") {
                val ic = LearnedStore.correctionFor(context, norm, listOf(outcome.intent))
                if (ic != null) {
                    VoiceActions.cancelPending(context)
                    val line = "Not doing that — you told me: \"${ic.optString("detail")}\". The waiting action was dropped."
                    LearnedStore.recordOutcome(context, "planner", "correction", line, ok = true, verified = true)
                    return line to "SUPPRESSED"
                }
            }
            val ok = !outcome.result.startsWith("FAILED")
            LearnedStore.recordOutcome(context, "planner", outcome.intent, outcome.result,
                ok = ok, verified = outcome.mode == "ACT" && ok)
            return advised(outcome.result) to if (outcome.mode == "ASK") "ASK" else "ORGAN"
        }

        // 3. Learned flow preference.
        val flow = LearnedStore.flowFor(context, norm)
        if (flow != null) {
            val label = flow.optString("label")
            val verb = flow.optString("verb", "clickText")
            val replay = if (verb == "clickExactText")
                com.zachery.omnidevient.door.A11yEngine.clickExactText(context, label)
            else
                com.zachery.omnidevient.door.A11yEngine.clickText(context, label)
            if (replay.verified) {
                val line = "${replay.detail} (The flow that worked in ${flow.optString("pkg")} before.)"
                LearnedStore.recordOutcome(context, "planner", "flow", line, ok = true, verified = true)
                return line to "ORGAN"
            }
            LearnedStore.recordFlowResult(context, verb, label, flow.optString("pkg"), ok = false)
        }

        // 4-6. Classify, then reflex or deep.
        return when (classify(part)) {
            Tier.DEEP -> {
                val line = enqueueDeep(context, part)
                LearnedStore.recordOutcome(context, "planner", "deep", line, ok = true, verified = false)
                line to "DEEP"
            }
            else -> {
                val (line, mind) = askBrain(context, part, history, norm)
                advised(line) to mind
            }
        }
    }

    private fun suppressedLine(context: Context, gate: JSONObject): String {
        val base = "Not doing that — you told me: \"${gate.optString("detail")}\"."
        val instead = gate.optString("instead")
        if (instead.isEmpty()) return base
        val (line, _) = executeStep(context, instead, emptyList(), depth = 1)
        return "$base Doing this instead: $line"
    }

    /**
     * W-8 correction capture: a step that OPENS with a correction
     * marker and references a known intent/chain/flow key is
     * recorded as a verified correction (he said it, in this
     * conversation) and confirmed back once. Returns the reply
     * line, or null when the step is not a correction.
     */
    private fun correctionCapture(context: Context, part: String, norm: String): String? {
        val markers = listOf("never ", "don't ", "do not ", "stop ", "no, ")
        if (markers.none { norm.startsWith(it) }) return null
        val known = listOf(
            "battery", "storage", "trim", "load", "foreground", "settings",
            "timeout", "wifi", "home", "back", "scroll", "forcestop", "force stop"
        )
        val hit = known.firstOrNull { norm.contains(it) } ?: return null
        val suppress = if (hit == "force stop") "forceStop" else hit
        LearnedStore.recordCorrection(context, "phrase", norm, suppress, "", part, "TALK", verified = true)
        return "Learned, and it is in my memory now: I will not do that again — \"${part.take(120)}\"."
    }

    /**
     * The reflex tier: the local brain answers under its budget.
     * DO: delegations are executed and verified through the
     * organs; DEEP: escalations and brain-down both enqueue for
     * the deep tier — the turn ends with one factual sentence.
     */
    private fun askBrain(
        context: Context, request: String, history: List<Pair<String, String>>, norm: String
    ): Pair<String, String> {
        val learned = LearnedStore.relevantTo(context, norm).map { e ->
            when (LearnedStore.typeOf(e)) {
                "correction" -> "Correction: ${e.optString("detail")}"
                else -> "Past outcome (${e.optString("key")}): ${e.optString("detail").take(100)}"
            }
        }
        return when (val r = Brain.think(context, history, request, Brain.BUDGET_REFLEX, learned)) {
            is Brain.Reply.Answered -> {
                val deep = r.deepRequest
                if (deep != null) {
                    val line = enqueueDeep(context, deep)
                    LearnedStore.recordOutcome(context, "planner", "deep", line, ok = true, verified = false)
                    return line to "DEEP"
                }
                val doPhrase = r.doPhrase
                if (doPhrase == null) {
                    LearnedStore.recordOutcome(context, "planner", "brain", r.text, ok = true, verified = false)
                    "On this phone: ${r.text}" to "REFLEX"
                } else {
                    val acted = VoiceActions.executePhrase(context, doPhrase, fromPlanner = true)
                    val line = when {
                        acted.mode == "ASK" -> acted.result
                        acted.intent == "unknown" ->
                            "${r.text}\n(The action the brain proposed is not one my organs own, so nothing was done.)"
                        else -> "${acted.result}\n${r.text}"
                    }
                    LearnedStore.recordOutcome(context, "planner", "brain", line, ok = true, verified = false)
                    line to "REFLEX"
                }
            }
            is Brain.Reply.Down -> {
                val queued = enqueueDeep(context, request)
                val line = "My local brain is down: ${r.reason}\n$queued"
                LearnedStore.recordOutcome(context, "planner", "deep", line, ok = false, verified = false)
                line to "DEEP"
            }
        }
    }

    /** Enqueue a deep ask and return the one factual sentence. */
    private fun enqueueDeep(context: Context, request: String): String {
        val localId = DeepQueue.enqueue(context, request, "planner")
        DeepQueue.pumpAsync(context)
        return if (BeingState.link == LinkState.LIVE) {
            "That's beyond my local depth, so I've asked Muse through the hub (queued as $localId). " +
                "The answer will come to this conversation when it lands — nothing more to do."
        } else {
            "That's beyond my local depth. The hub link is down, so I've queued it on this phone ($localId) — " +
                "it goes to Muse when the link returns, and the answer will come to this conversation then."
        }
    }
}
