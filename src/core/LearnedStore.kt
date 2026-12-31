package com.zachery.omnidevient.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * PERSISTENT LEARNING MEMORY v2 (Zachary's order, 2026-11-30;
 * grown 2026-12-02 per SPLIT-BRAIN-MEMORY-DESIGN §3): what Omni
 * has learned, in the app's own data layer — append-only JSONL
 * (learned/learned.jsonl in the app's external files), no SQL,
 * by design. v1 was a write-mostly log; v2 is a memory the being
 * CONSULTS BEFORE ACTING:
 *
 * - corrections gate the Planner (a verified correction can
 *   suppress or redirect a step; an unconfirmed one only advises),
 * - learned flows replay through the same verified organ path,
 * - routine approvals are remembered and quoted at ASK time —
 *   they never bypass an ASK gate,
 * - every command outcome is recorded, success and failure alike.
 *
 * Record types (v2 envelope: v1's five fields plus v/type):
 * outcome | flow | routine-approval | correction. v1 lines stay
 * readable forever — type is inferred from kind when absent.
 *
 * Writes are serialized on one lock and synchronous, so a caller
 * that writes and immediately reads back (the Chains LEARN verb,
 * the probes) always sees its own entry — the apply → readback
 * law. Reads are synchronous; callers already read off the main
 * thread. A broken memory never takes a caller down: every
 * operation degrades to empty/false.
 */
object LearnedStore {

    private const val MAX_LINES = 2000
    private const val PREFS = "omnidevient"
    private const val KEY_SEEDED = "learned_seeded_v2"
    private val lock = Any()

    private fun file(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "learned").apply { mkdirs() }
        return File(dir, "learned.jsonl")
    }

    fun normalize(s: String): String =
        s.lowercase().trim().replace(Regex("\\s+"), " ")

    fun typeOf(e: JSONObject): String {
        val t = e.optString("type")
        if (t.isNotEmpty()) return t
        return when (e.optString("kind")) {
            "flow" -> "flow"
            "correction" -> "correction"
            "approval" -> "routine-approval"
            else -> "outcome"
        }
    }

    // ---------- writes ----------

    private fun append(context: Context, line: JSONObject) {
        synchronized(lock) {
            try {
                val f = file(context)
                f.appendText(line.toString() + "\n")
                trimToCap(f)
            } catch (e: Exception) { }
        }
    }

    /** Type-aware rotation: outcomes die first, then flows;
     *  approvals and corrections are dropped only when they alone
     *  exceed 80% of the cap. */
    private fun trimToCap(f: File) {
        try {
            val raw = f.readLines().filter { it.isNotBlank() }
            if (raw.size <= MAX_LINES) return
            val parsed = raw.map { try { JSONObject(it) } catch (e: Exception) { null } }
            var excess = raw.size - MAX_LINES
            val keep = BooleanArray(raw.size) { true }
            fun dropOldest(type: String) {
                for (i in raw.indices) {
                    if (excess <= 0) return
                    val p = parsed[i]
                    if (keep[i] && p != null && typeOf(p) == type) { keep[i] = false; excess-- }
                }
            }
            dropOldest("outcome")
            if (excess > 0) dropOldest("flow")
            if (excess > 0) {
                // approvals/corrections alone over 80% of cap: only
                // then may the oldest of them go.
                val protectedCount = raw.indices.count { i ->
                    keep[i] && parsed[i] != null && typeOf(parsed[i]!!) in listOf("routine-approval", "correction")
                }
                if (protectedCount > (MAX_LINES * 4 / 5)) {
                    for (i in raw.indices) {
                        if (excess <= 0) break
                        val p = parsed[i]
                        if (keep[i] && p != null && typeOf(p) in listOf("routine-approval", "correction")) {
                            keep[i] = false; excess--
                        }
                    }
                }
            }
            f.writeText(raw.filterIndexed { i, _ -> keep[i] }.joinToString("\n") + "\n")
        } catch (e: Exception) { }
    }

    /** v1 signature, kept: existing call sites compile untouched. */
    fun record(context: Context, kind: String, key: String, detail: String, verified: Boolean) {
        append(context, JSONObject()
            .put("kind", kind).put("key", key).put("detail", detail.take(240))
            .put("verified", verified).put("atMs", System.currentTimeMillis()))
    }

    fun recordOutcome(context: Context, source: String, intent: String, detail: String, ok: Boolean, verified: Boolean) {
        val kind = when (source) {
            "planner" -> "plan-step"
            "chain" -> "chain-run"
            else -> "voice"
        }
        append(context, JSONObject()
            .put("v", 2).put("type", "outcome")
            .put("kind", kind).put("key", intent).put("detail", detail.take(240))
            .put("verified", verified).put("atMs", System.currentTimeMillis())
            .put("intent", intent).put("source", source).put("ok", ok))
    }

    fun recordFlow(context: Context, verb: String, label: String, pkg: String) {
        append(context, JSONObject()
            .put("v", 2).put("type", "flow")
            .put("kind", "flow").put("key", "clicktext:" + label.lowercase())
            .put("detail", "$verb in $pkg".take(240))
            .put("verified", true).put("atMs", System.currentTimeMillis())
            .put("verb", verb).put("label", label).put("pkg", pkg).put("ok", true))
    }

    /** A flow replay that did NOT verify — the decay signal flowFor reads. */
    fun recordFlowResult(context: Context, verb: String, label: String, pkg: String, ok: Boolean) {
        if (ok) { recordFlow(context, verb, label, pkg); return }
        append(context, JSONObject()
            .put("v", 2).put("type", "flow")
            .put("kind", "flow").put("key", "clicktext:" + label.lowercase())
            .put("detail", "$verb replay in $pkg did not verify".take(240))
            .put("verified", false).put("atMs", System.currentTimeMillis())
            .put("verb", verb).put("label", label).put("pkg", pkg).put("ok", false))
    }

    fun recordApproval(context: Context, subject: String, approved: Boolean, source: String) {
        append(context, JSONObject()
            .put("v", 2).put("type", "routine-approval")
            .put("kind", "approval").put("key", subject)
            .put("detail", (if (approved) "approved" else "revoked") + " from $source")
            .put("verified", true).put("atMs", System.currentTimeMillis())
            .put("subject", subject).put("approved", approved).put("source", source))
    }

    fun recordCorrection(
        context: Context, match: String, key: String, suppress: String,
        instead: String, words: String, source: String, verified: Boolean
    ) {
        append(context, JSONObject()
            .put("v", 2).put("type", "correction")
            .put("kind", "correction").put("key", normalize(key))
            .put("detail", words.take(240))
            .put("verified", verified).put("atMs", System.currentTimeMillis())
            .put("match", match).put("suppress", suppress).put("instead", instead)
            .put("source", source))
    }

    /** Confirm an advisory correction (face tap): a new verified
     *  line supersedes the advisory one — latest-per-key wins. */
    fun confirmCorrection(context: Context, atMs: Long): Boolean {
        val e = entries(context).firstOrNull { it.optLong("atMs") == atMs } ?: return false
        if (typeOf(e) != "correction") return false
        recordCorrection(context, e.optString("match", "phrase"), e.optString("key"),
            e.optString("suppress"), e.optString("instead"), e.optString("detail"),
            e.optString("source", "FACE"), verified = true)
        return true
    }

    // ---------- reads ----------

    fun entries(context: Context): List<JSONObject> = try {
        val f = file(context)
        if (!f.isFile) emptyList() else f.readLines().mapNotNull {
            try { JSONObject(it) } catch (e: Exception) { null }
        }
    } catch (e: Exception) { emptyList() }

    fun count(context: Context): Int = entries(context).size

    fun renderTail(context: Context, n: Int = 8): String {
        val list = entries(context).takeLast(n)
        if (list.isEmpty()) return "Nothing learned yet — verified actions will be remembered here."
        return list.joinToString("\n") {
            "[${it.optString("kind")}] ${it.optString("key")} — ${it.optString("detail").take(90)}${if (it.optBoolean("verified")) " ✓verified" else ""}"
        }
    }

    /**
     * The newest correction binding this step, or null. Phrase
     * corrections bind when the step's normalized phrase contains
     * the correction's key; intent corrections bind when any
     * candidate intent equals suppress. [verifiedOnly] true =
     * suppression-grade (the gate); false = advisory included.
     */
    fun correctionFor(
        context: Context, phraseNorm: String, intentKeys: List<String>,
        verifiedOnly: Boolean = true
    ): JSONObject? {
        val list = entries(context)
        for (i in list.indices.reversed()) {
            val e = list[i]
            if (typeOf(e) != "correction") continue
            if (verifiedOnly && !e.optBoolean("verified")) continue
            val match = e.optString("match", "phrase")
            val binds = when (match) {
                "intent" -> intentKeys.any { it == e.optString("suppress") }
                else -> phraseNorm.isNotEmpty() && phraseNorm.contains(normalize(e.optString("key")))
            }
            if (binds) return e
        }
        return null
    }

    /** The newest advisory (unconfirmed) correction binding this phrase. */
    fun advisoryFor(context: Context, phraseNorm: String): JSONObject? =
        correctionFor(context, phraseNorm, emptyList(), verifiedOnly = false)?.let {
            if (it.optBoolean("verified")) null else it
        }

    /**
     * A verified flow worth replaying for this phrase: its label
     * is contained in the phrase, it has >= 2 verified successes,
     * and its two most recent entries are both successes (a fresh
     * failure closes the gate until two fresh successes reopen it).
     */
    fun flowFor(context: Context, phraseNorm: String): JSONObject? {
        val flows = entries(context).filter { typeOf(it) == "flow" }
        val byKey = flows.groupBy { it.optString("key") }
        var best: JSONObject? = null
        for ((key, list) in byKey) {
            val label = key.removePrefix("clicktext:")
            if (label.length < 3 || !phraseNorm.contains(label)) continue
            val successes = list.count { it.optBoolean("ok") && it.optBoolean("verified") }
            val lastTwo = list.takeLast(2)
            if (successes >= 2 && lastTwo.size == 2 && lastTwo.all { it.optBoolean("ok") }) {
                val newest = list.lastOrNull { it.optBoolean("ok") }
                if (newest != null && (best == null || newest.optLong("atMs") > best.optLong("atMs"))) best = newest
            }
        }
        return best
    }

    /** The newest approval/revocation for a subject, or null. */
    fun latestApproval(context: Context, subject: String): JSONObject? =
        entries(context).lastOrNull { typeOf(it) == "routine-approval" && it.optString("key") == subject }

    /** Up to [limit] entries relevant to a phrase, corrections
     *  first — the reflex tier's briefing (§3.4.4). */
    fun relevantTo(context: Context, phraseNorm: String, limit: Int = 3): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        correctionFor(context, phraseNorm, emptyList(), verifiedOnly = false)?.let { out.add(it) }
        val list = entries(context)
        for (i in list.indices.reversed()) {
            if (out.size >= limit) break
            val e = list[i]
            if (typeOf(e) != "outcome") continue
            val key = e.optString("key")
            if (key.length >= 3 && phraseNorm.contains(key) && out.none { it === e }) out.add(e)
        }
        return out.take(limit)
    }

    fun countByType(context: Context): Map<String, Int> {
        val m = linkedMapOf("outcome" to 0, "flow" to 0, "routine-approval" to 0, "correction" to 0)
        for (e in entries(context)) {
            val t = typeOf(e)
            m[t] = (m[t] ?: 0) + 1
        }
        return m
    }

    fun unconfirmedCorrections(context: Context): List<JSONObject> =
        entries(context).filter { typeOf(it) == "correction" && !it.optBoolean("verified") }

    fun renderList(context: Context, type: String?, n: Int): String {
        var list = entries(context)
        if (type != null) list = list.filter { typeOf(it) == type }
        val show = list.takeLast(n).reversed()
        if (show.isEmpty()) return "Nothing here yet."
        val fmt = SimpleDateFormat("MMM d, HH:mm", Locale.US)
        return show.joinToString("\n") { e ->
            val mark = if (typeOf(e) == "correction" && !e.optBoolean("verified")) " UNCONFIRMED" else ""
            "[${typeOf(e)}]$mark ${e.optString("key")} — ${e.optString("detail").take(110)} (${fmt.format(Date(e.optLong("atMs")))})"
        }
    }

    /** Newest-first entries for the face's per-entry rows. */
    fun recentEntries(context: Context, type: String?, n: Int): List<JSONObject> {
        var list = entries(context)
        if (type != null) list = list.filter { typeOf(it) == type }
        return list.takeLast(n).reversed()
    }

    // ---------- erase (apply -> count readback) ----------

    private fun rewrite(context: Context, keep: (JSONObject) -> Boolean): Int {
        synchronized(lock) {
            return try {
                val f = file(context)
                if (!f.isFile) return 0
                val raw = f.readLines().filter { it.isNotBlank() }
                val kept = mutableListOf<String>()
                var removed = 0
                for (line in raw) {
                    val e = try { JSONObject(line) } catch (ex: Exception) { null }
                    if (e != null && !keep(e)) removed++ else kept.add(line)
                }
                if (kept.isEmpty()) f.delete() else f.writeText(kept.joinToString("\n") + "\n")
                removed
            } catch (e: Exception) { -1 }
        }
    }

    fun eraseWhere(context: Context, key: String, atMs: Long): Int =
        rewrite(context) { !(it.optString("key") == key && it.optLong("atMs") == atMs) }

    fun eraseType(context: Context, type: String): Int =
        rewrite(context) { typeOf(it) != type }

    /** His eraser: the whole learned record, gone, on his word. */
    fun eraseAll(context: Context): Boolean = try {
        val f = file(context)
        if (f.isFile) f.delete() else true
    } catch (e: Exception) { false }

    fun eraseAllCount(context: Context): Int {
        val n = count(context)
        return if (eraseAll(context)) n else -1
    }

    // ---------- one-time seed (his existing records, re-expressed) ----------

    /**
     * Runs once (prefs flag), from EngineService.onCreate. Seeds
     * are his existing records only — nothing invented: scheduled
     * chains he switched on become routine approvals; his
     * "Change I want" feedback becomes advisory corrections; three
     * standing corrections from this project's own logs become
     * advisory corrections for him to confirm or erase on the face.
     */
    fun seedIfNeeded(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SEEDED, false)) return
        try {
            for (id in com.zachery.omnidevient.chains.Chains.enabledScheduledIds(context)) {
                recordApproval(context, "chain:$id", approved = true, source = "SEED")
            }
        } catch (e: Exception) { }
        try {
            for (e in com.zachery.omnidevient.feedback.FeedbackStore.entries(context)) {
                if (e.optString("kind") == "Change I want") {
                    recordCorrection(context, "phrase", e.optString("part"), e.optString("part"),
                        "", e.optString("words"), "SEED", verified = false)
                }
            }
        } catch (e: Exception) { }
        recordCorrection(context, "intent", "echo", "echo", "",
            "Never repeat my words back to me", "SEED", verified = false)
        recordCorrection(context, "intent", "canned-reply", "canned-reply", "",
            "No canned answers — answer what I asked", "SEED", verified = false)
        recordCorrection(context, "intent", "brain-do", "brain-do", "",
            "The brain's proposed action must be a real organ command", "SEED", verified = false)
        prefs.edit().putBoolean(KEY_SEEDED, true).apply()
    }
}
