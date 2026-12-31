package com.zachery.omnidevient.pipeline

import android.content.Context
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import java.io.File

/**
 * S1/S2 — the response pipeline, skeleton (lane-s1-pipeline-study).
 *
 * The pipes: compound signals -> classify -> response mode ->
 * binary ALLOW/DENY gate -> act / ask / react -> proof log.
 *
 * WHAT IS DELIBERATELY NOT HERE: the rule weights. How the compound
 * (notifications + application awareness + contextual input + rule
 * triggers) resolves into a mode is HIS Q3 doctrine, owed over
 * voice. Until he sets them, the decider below is an explicit
 * placeholder: classification is structural (which signal classes
 * are present), and every undecided compound resolves to SILENCE —
 * an explicit, proof-logged outcome, never a silent drop.
 *
 * The gate is structural and sits OUTSIDE any model: binary
 * ALLOW/DENY, with the settled categorical law from the command
 * tiers — money is refused by voice categorically (T3). A HOLD
 * breakpoint sits between a mode decision and any delivery for
 * ASK/REACT outcomes.
 */
object Pipeline {

    enum class Mode { ACT, ASK, REACT, SILENCE }

    /** One signal in the compound. Every signal carries its source and its age — no anonymous input. */
    data class Signal(val source: String, val kind: String, val atMs: Long, val detail: String)

    data class Compound(val signals: List<Signal>) {
        fun sources(): Set<String> = signals.map { it.source }.toSet()
        fun kinds(): Set<String> = signals.map { it.kind }.toSet()
    }

    /** Structural classification: which classes are present. No scoring, no weights. */
    data class Classification(
        val sources: Set<String>,
        val kinds: Set<String>,
        val hasRuleTrigger: Boolean,
        val touchesMoney: Boolean
    )

    fun classify(compound: Compound): Classification = Classification(
        sources = compound.sources(),
        kinds = compound.kinds(),
        hasRuleTrigger = compound.signals.any { it.source == "rule" },
        touchesMoney = compound.kinds().any { it.equals("money", true) }
    )

    /**
     * THE PLACEHOLDER DECIDER. Weights: NOT SET — his Q3 deep-dive
     * fills this in. Today's structural defaults:
     *  - a rule trigger earns ASK (a question is always safe to ask);
     *  - everything else earns SILENCE, explicitly.
     */
    object Decider {
        const val WEIGHTS_STATE = "NOT_SET (Q3 voice deep-dive owed)"
        fun decide(c: Classification): Mode = when {
            c.hasRuleTrigger -> Mode.ASK
            else -> Mode.SILENCE
        }
    }

    enum class Gate { ALLOW, DENY }

    data class Outcome(
        val classification: Classification,
        val mode: Mode,
        val gate: Gate,
        val gateReason: String,
        val delivered: String
    )

    /**
     * Run one compound through the whole pipe and append the run to
     * the proof log. Delivery in this skeleton: ACT would deliver
     * (none can occur until weights exist), ASK records the HOLD,
     * REACT records the HOLD, SILENCE records itself.
     */
    fun run(context: Context, compound: Compound): Outcome {
        val classification = classify(compound)
        val mode = Decider.decide(classification)
        val (gate, reason) = when {
            classification.touchesMoney ->
                Gate.DENY to "money is refused by voice categorically (tier law T3)"
            mode == Mode.SILENCE ->
                Gate.DENY to "no mode earned — weights not set; silence is the explicit outcome"
            mode == Mode.ASK || mode == Mode.REACT ->
                Gate.DENY to "breakpoint HOLD between mode decision and delivery (ask/react never self-deliver)"
            else ->
                Gate.ALLOW to "mode ACT with gate pass"
        }
        val delivered = when {
            gate == Gate.ALLOW && mode == Mode.ACT -> "ACT (delivered)"
            mode == Mode.ASK -> "ASK (held at breakpoint)"
            mode == Mode.REACT -> "REACT (held at breakpoint)"
            else -> "SILENCE (explicit)"
        }
        val outcome = Outcome(classification, mode, gate, reason, delivered)
        appendProofLog(context, compound, outcome)
        return outcome
    }

    private fun appendProofLog(context: Context, compound: Compound, outcome: Outcome) {
        try {
            val dir = File(context.getExternalFilesDir(null), "pipeline").apply { mkdirs() }
            val line = JSONObject()
                .put("atMs", System.currentTimeMillis())
                .put("signals", compound.signals.joinToString(",") { "${it.source}:${it.kind}" })
                .put("mode", outcome.mode.name)
                .put("gate", outcome.gate.name)
                .put("gateReason", outcome.gateReason)
                .put("delivered", outcome.delivered)
                .put("weights", Decider.WEIGHTS_STATE)
            File(dir, "pipeline-log.jsonl").appendText(line.toString() + "\n")
        } catch (e: Exception) {
            // the proof log must never take the pipeline down
        }
    }

    /**
     * Headless skeleton proof: three compounds through the pipe —
     * an ordinary notification compound (expect SILENCE, explicit),
     * a rule-trigger compound (expect ASK at the HOLD), and a money
     * compound (expect categorical DENY). Writes probe/pipeline.json.
     */
    fun runProbe(context: Context): String {
        val now = System.currentTimeMillis()
        val cases = listOf(
            "notification-compound" to Compound(listOf(
                Signal("notification", "app-alert", now, "a package posted"),
                Signal("awareness", "foreground", now, "launcher in front")
            )),
            "rule-trigger-compound" to Compound(listOf(
                Signal("rule", "user-rule", now, "a rule he built fired"),
                Signal("context", "time", now, "evening")
            )),
            "money-compound" to Compound(listOf(
                Signal("rule", "user-rule", now, "a rule he built fired"),
                Signal("context", "money", now, "a payment was mentioned")
            ))
        )
        val results = org.json.JSONArray()
        for ((name, compound) in cases) {
            val o = run(context, compound)
            results.put(
                JSONObject().put("case", name).put("mode", o.mode.name)
                    .put("gate", o.gate.name).put("gateReason", o.gateReason)
                    .put("delivered", o.delivered)
            )
        }
        val json = JSONObject().put("organ", "S").put("weights", Decider.WEIGHTS_STATE)
            .put("cases", results).toString()
        ProbeSink.write(context, "pipeline", json)
        return json
    }
}
