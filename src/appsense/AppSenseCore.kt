package com.zachery.omnidevient.appsense

/**
 * APPSENSE CORE — sense-all-apps organ, pure logic (2026-12-15,
 * Zachary's order: sense all apps, actively log and do things,
 * learn shortcuts inside the pill). No Android imports: the
 * structured log, privacy sanitization, shortcut mining and the
 * replay word-gate are decided here and headless-tested
 * (tests/AppSenseCoreTest.kt), the A11yCore pattern. The Android
 * adapter (AppSense.kt) only translates AccessibilityEvents /
 * UsageStats into SenseEvents and executes replay plans through
 * the existing organs (launch intent + A11yEngine.clickText).
 *
 * Privacy law, enforced in sanitize() before anything is stored:
 * typed text is NEVER logged (TEXT events keep only that typing
 * happened, in which app); password-context labels are redacted;
 * labels truncate at 80 chars; Omni's own package is not sensed
 * (self-noise, and the pill must not learn itself). The log lives
 * on-device only (adapter: internal filesDir), never leaves.
 */
object AppSenseCore {

    const val OWN_PACKAGE = "com.zachery.omnidevient"
    const val MAX_LABEL = 80
    const val COALESCE_MS = 800L
    /** A pause longer than this ends a mining session. */
    const val SESSION_GAP_MS = 120_000L
    /** A sequence must repeat at least this often to be proposed. */
    const val MIN_FREQUENCY = 3
    const val MAX_SEQUENCE = 5
    /** Rough human cost of one manual step; drives ranking only. */
    const val STEP_COST_MS = 900L

    enum class Action { WINDOW, CLICK, LONG_CLICK, SELECT, SCROLL, TEXT, USAGE }

    /** One structured sense record: app, action, label, context, time. */
    data class SenseEvent(
        val pkg: String,
        val action: Action,
        val label: String,
        val context: String,
        val atMs: Long,
        val count: Int = 1
    )

    fun shouldSense(pkg: String): Boolean =
        pkg.isNotBlank() && pkg != OWN_PACKAGE

    /** Privacy gate: every event passes here before storage. */
    fun sanitize(e: SenseEvent): SenseEvent {
        val label = when {
            e.action == Action.TEXT -> ""
            e.context.contains("password", ignoreCase = true) -> "[redacted]"
            else -> e.label.trim().take(MAX_LABEL)
        }
        return e.copy(label = label, context = e.context.trim().take(MAX_LABEL))
    }

    /**
     * Bounded structured log. Consecutive identical records inside
     * COALESCE_MS fold into one with a count (scroll/click floods
     * stay readable); capacity drops oldest first.
     */
    class Log(private val capacity: Int = 20_000) {
        private val events = ArrayDeque<SenseEvent>()

        @Synchronized
        fun add(raw: SenseEvent) {
            if (!shouldSense(raw.pkg)) return
            val e = sanitize(raw)
            val last = events.lastOrNull()
            if (last != null && last.pkg == e.pkg && last.action == e.action &&
                last.label == e.label && e.atMs - last.atMs in 0..COALESCE_MS
            ) {
                events.removeLast()
                events.addLast(last.copy(count = last.count + 1))
                return
            }
            events.addLast(e)
            while (events.size > capacity) events.removeFirst()
        }

        @Synchronized
        fun all(): List<SenseEvent> = events.toList()

        /** Queryable: any filter may be null; limit keeps the newest. */
        @Synchronized
        fun query(
            pkg: String? = null,
            action: Action? = null,
            sinceMs: Long? = null,
            limit: Int = Int.MAX_VALUE
        ): List<SenseEvent> = events.filter {
            (pkg == null || it.pkg == pkg) &&
                (action == null || it.action == action) &&
                (sinceMs == null || it.atMs >= sinceMs)
        }.takeLast(limit.coerceAtLeast(0))

        /**
         * Foreground dwell per app, derived from WINDOW changes:
         * each window event owns the time until the next one
         * (the last owns until [nowMs]).
         */
        @Synchronized
        fun dwellMs(nowMs: Long): Map<String, Long> {
            val wins = events.filter { it.action == Action.WINDOW }
            val out = mutableMapOf<String, Long>()
            wins.forEachIndexed { i, w ->
                val end = if (i + 1 < wins.size) wins[i + 1].atMs else nowMs
                val span = (end - w.atMs).coerceAtLeast(0)
                out[w.pkg] = (out[w.pkg] ?: 0L) + span
            }
            return out
        }
    }

    // ---------- JSONL codec (the on-device file format) ----------

    private fun esc(s: String): String = buildString {
        for (c in s) when (c) {
            '"' -> append("\\\""); '\\' -> append("\\\\")
            '\n' -> append("\\n"); '\r' -> append("\\r"); '\t' -> append("\\t")
            else -> if (c.code < 0x20) append("\\u%04x".format(c.code)) else append(c)
        }
    }

    fun encode(e: SenseEvent): String =
        "{\"pkg\":\"${esc(e.pkg)}\",\"action\":\"${e.action.name}\"," +
            "\"label\":\"${esc(e.label)}\",\"context\":\"${esc(e.context)}\"," +
            "\"atMs\":${e.atMs},\"count\":${e.count}}"

    /** Null on any malformed line — a torn write never poisons reads. */
    fun decode(line: String): SenseEvent? = try {
        fun str(key: String): String {
            val m = Regex("\"$key\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(line)
                ?: throw IllegalArgumentException(key)
            return m.groupValues[1]
                .replace("\\\"", "\"").replace("\\\\", "\\")
                .replace("\\n", "\n").replace("\\r", "\r").replace("\\t", "\t")
        }
        fun num(key: String): Long =
            Regex("\"$key\":(-?\\d+)").find(line)?.groupValues?.get(1)?.toLong()
                ?: throw IllegalArgumentException(key)
        SenseEvent(
            pkg = str("pkg"),
            action = Action.valueOf(str("action")),
            label = str("label"),
            context = str("context"),
            atMs = num("atMs"),
            count = num("count").toInt()
        )
    } catch (e: Exception) {
        null
    }

    // ---------- shortcut mining ----------

    enum class StepKind { LAUNCH, TAP }

    data class Step(val pkg: String, val kind: StepKind, val label: String) {
        fun describe(): String = when (kind) {
            StepKind.LAUNCH -> "open ${pkg.substringAfterLast('.')}"
            StepKind.TAP -> "tap \"$label\""
        }
    }

    data class Proposal(
        val id: String,
        val steps: List<Step>,
        val frequency: Int,
        val estSavedMsPerUse: Long
    ) {
        val score: Long get() = frequency * estSavedMsPerUse
        val destructive: Boolean get() = steps.any { isDestructiveLabel(it.label) }
        val title: String get() = steps.joinToString(" → ") { it.describe() }
    }

    private val DESTRUCTIVE = listOf(
        "delete", "erase", "uninstall", "remove forever", "pay", "buy",
        "purchase", "send money", "transfer", "confirm payment", "wipe",
        "factory reset", "discard"
    )

    fun isDestructiveLabel(label: String): Boolean {
        val l = label.lowercase()
        return DESTRUCTIVE.any { l.contains(it) }
    }

    /** Events that can become replay steps; the rest is log-only. */
    private fun stepOf(e: SenseEvent): Step? = when {
        e.action == Action.WINDOW -> Step(e.pkg, StepKind.LAUNCH, "")
        e.action == Action.CLICK && e.label.isNotBlank() &&
            e.label != "[redacted]" -> Step(e.pkg, StepKind.TAP, e.label)
        else -> null
    }

    /**
     * Mine repeated sequences. Sessions split on SESSION_GAP_MS;
     * inside a session, step n-grams (2..MAX_SEQUENCE) are counted
     * non-overlapping. A shorter n-gram fully contained in a longer
     * one with the same frequency is subsumed and dropped, so the
     * pill proposes the whole flow once, not its fragments.
     * Ranked by frequency × estimated time saved per use.
     */
    fun mine(events: List<SenseEvent>, minFrequency: Int = MIN_FREQUENCY): List<Proposal> {
        val steps = events.sortedBy { it.atMs }
            .mapNotNull { e -> stepOf(e)?.let { it to e.atMs } }
        if (steps.size < 2) return emptyList()

        val sessions = mutableListOf<List<Step>>()
        var cur = mutableListOf<Step>()
        var prevMs = Long.MIN_VALUE
        for ((step, at) in steps) {
            if (cur.isNotEmpty() && at - prevMs > SESSION_GAP_MS) {
                sessions += cur; cur = mutableListOf()
            }
            // Collapse a launch of the app we are already in.
            if (step.kind == StepKind.LAUNCH && cur.lastOrNull()?.pkg == step.pkg &&
                cur.lastOrNull()?.kind == StepKind.LAUNCH
            ) { prevMs = at; continue }
            cur += step; prevMs = at
        }
        if (cur.isNotEmpty()) sessions += cur

        val counts = mutableMapOf<List<Step>, Int>()
        for (session in sessions) {
            for (len in 2..MAX_SEQUENCE) {
                var i = 0
                while (i + len <= session.size) {
                    val gram = session.subList(i, i + len).toList()
                    counts[gram] = (counts[gram] ?: 0) + 1
                    i += len // non-overlapping within this length
                }
            }
        }

        val kept = counts.entries
            .filter { it.value >= minFrequency }
            .filter { (gram, freq) ->
                counts.none { (other, otherFreq) ->
                    other.size > gram.size && otherFreq == freq &&
                        other.windowed(gram.size).any { it == gram }
                }
            }
        return kept.map { (gram, freq) ->
            Proposal(
                id = "appsense-" + gram.joinToString("|") {
                    "${it.pkg}:${it.kind}:${it.label}"
                }.hashCode().toUInt().toString(16),
                steps = gram,
                frequency = freq,
                // One tap replaces (steps - 1) manual steps.
                estSavedMsPerUse = (gram.size - 1) * STEP_COST_MS
            )
        }.sortedWith(compareByDescending<Proposal> { it.score }
            .thenByDescending { it.steps.size }.thenBy { it.id })
    }

    // ---------- replay plan + word-gate ----------

    data class ReplayPlan(
        val allowed: Boolean,
        val steps: List<Step>,
        val reason: String
    )

    /**
     * One-tap replay for safe flows. A flow containing a
     * destructive-class step is word-gated: without his explicit
     * word for this replay it does not run at all — no partial
     * execution up to the dangerous step.
     */
    fun replayPlan(proposal: Proposal, wordGiven: Boolean): ReplayPlan = when {
        proposal.steps.isEmpty() ->
            ReplayPlan(false, emptyList(), "empty proposal — nothing to replay")
        proposal.destructive && !wordGiven ->
            ReplayPlan(false, proposal.steps,
                "WORD-GATE: this shortcut contains a destructive step " +
                    "(${proposal.steps.first { isDestructiveLabel(it.label) }.describe()}) " +
                    "— it runs only on his explicit word")
        else -> ReplayPlan(true, proposal.steps,
            "replay ${proposal.steps.size} steps (seen ${proposal.frequency}x, " +
                "saves ~${proposal.estSavedMsPerUse}ms per use)")
    }
}
