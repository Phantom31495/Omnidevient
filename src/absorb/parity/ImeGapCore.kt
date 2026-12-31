package com.zachery.omnidevient.absorb.parity

import kotlin.math.abs
import kotlin.math.hypot

/**
 * IME GAP CORE — keyboard functions missing 2026-12-15 (C3.1
 * terminal row, C3.3 glide, C3.4 clipboard, C3.5 macros) plus
 * dictation polish/recovery (C1.3, C1.5). Mechanism reimplemented:
 * modifier state machine sending true key events, glide path ->
 * nearest dictionary word, local clipboard ring with sensitive
 * expiry, macro expansion, rule-based transcript polish that never
 * alters numbers/names. Pure; OmniImeService shell consumes it.
 */
object ImeGapCore {

    // ---- C3.1 terminal modifiers ----
    enum class Modifier { CTRL, ALT, SHIFT, META }
    enum class ModState { OFF, ONE_SHOT, LOCKED }
    /** Tap = one-shot, double-tap = locked, tap again = off (TermKey-class). */
    class ModifierMachine {
        private val states = Modifier.values().associateWith { ModState.OFF }.toMutableMap()
        fun tap(mod: Modifier, doubleTap: Boolean = false) {
            states[mod] = when {
                doubleTap -> ModState.LOCKED
                states[mod] == ModState.OFF -> ModState.ONE_SHOT
                else -> ModState.OFF
            }
        }
        fun state(mod: Modifier) = states[mod]!!
        fun active(): Set<Modifier> = states.filterValues { it != ModState.OFF }.keys
        /** After a key is sent, one-shots clear; locked persist. */
        fun consumeAfterKey() {
            for (m in Modifier.values()) if (states[m] == ModState.ONE_SHOT) states[m] = ModState.OFF
        }
        /** Android KeyEvent metaState bits: SHIFT=1, ALT=2, CTRL=4096, META=65536. */
        fun metaState(): Int = active().sumOf {
            when (it) { Modifier.SHIFT -> 1; Modifier.ALT -> 2; Modifier.CTRL -> 4096; Modifier.META -> 65536 }
        }
    }
    /** Terminal key name -> Android KeyEvent code (true events, not text). */
    fun terminalKeyCode(name: String): Int? = when (name.uppercase()) {
        "ESC" -> 111; "TAB" -> 61; "ENTER" -> 66; "DEL" -> 67; "FWD_DEL" -> 112
        "HOME" -> 122; "END" -> 123; "PGUP" -> 92; "PGDN" -> 93
        "UP" -> 19; "DOWN" -> 20; "LEFT" -> 21; "RIGHT" -> 22
        else -> Regex("""F([1-9]|1[0-2])""").matchEntire(name.uppercase())
            ?.let { 130 + it.groupValues[1].toInt() } // F1=131 .. F12=142
    }
    /** Ctrl+letter control code (Ctrl-C = 3) for terminal byte streams. */
    fun ctrlByte(letter: Char): Int? =
        if (letter.uppercaseChar() in 'A'..'Z') letter.uppercaseChar() - 'A' + 1 else null

    // ---- C3.4 clipboard history (local only, sensitive expires) ----
    data class ClipEntry(val text: String, val atMs: Long, val sensitive: Boolean)
    class ClipboardHistory(private val capacity: Int = 20,
                           private val sensitiveTtlMs: Long = 60_000) {
        private val entries = ArrayDeque<ClipEntry>()
        /** Password-field copies never enter history (returns false). */
        fun add(text: String, atMs: Long, fromPasswordField: Boolean = false,
                sensitive: Boolean = false): Boolean {
            if (fromPasswordField || text.isBlank()) return false
            entries.removeAll { it.text == text }
            entries.addFirst(ClipEntry(text, atMs, sensitive))
            while (entries.size > capacity) entries.removeLast()
            return true
        }
        fun list(nowMs: Long): List<ClipEntry> {
            entries.removeAll { it.sensitive && nowMs - it.atMs > sensitiveTtlMs }
            return entries.toList()
        }
        fun clear() = entries.clear()
    }
    /** Heuristic sensitive detection for expiry tagging. */
    fun looksSensitive(text: String): Boolean {
        val t = text.trim()
        return Regex("""^\d{4,8}$""").matches(t) ||                       // OTP/PIN
            Regex("""(?i)(password|passwd|secret|token|api[_-]?key)\s*[:=]""").containsMatchIn(t) ||
            Regex("""\b\d{13,19}\b""").containsMatchIn(t.replace(" ", "")) // card-like
    }

    // ---- C3.5 macros / text expansion ----
    class MacroStore {
        private val macros = LinkedHashMap<String, String>()
        fun put(trigger: String, expansion: String): Boolean {
            if (trigger.isBlank() || trigger.contains(' ') || expansion.isEmpty()) return false
            macros[trigger] = expansion; return true
        }
        fun remove(trigger: String) = macros.remove(trigger) != null
        fun expand(trigger: String): String? = macros[trigger]
        /** Expand trigger at end of composing text; returns new text or null. */
        fun expandInText(text: String): String? {
            val word = text.takeLastWhile { !it.isWhitespace() }
            val exp = macros[word] ?: return null
            return text.dropLast(word.length) + exp
        }
        fun encode(): String = macros.entries.joinToString("\n") {
            "${it.key}\t${it.value.replace("\n", "\\n")}"
        }
        fun decode(data: String) {
            macros.clear()
            data.lines().filter { it.contains('\t') }.forEach {
                val (k, v) = it.split("\t", limit = 2); macros[k] = v.replace("\\n", "\n")
            }
        }
    }

    // ---- C3.3 glide typing: path -> nearest word ----
    data class KeyPos(val ch: Char, val x: Float, val y: Float)
    /** QWERTY centres on a 10x3 grid (unit cells). */
    fun qwertyLayout(): List<KeyPos> {
        val rows = listOf("qwertyuiop", "asdfghjkl", "zxcvbnm")
        return rows.flatMapIndexed { r, row ->
            row.mapIndexed { c, ch -> KeyPos(ch, c + r * 0.5f, r.toFloat()) }
        }
    }
    /**
     * Score a dictionary word against a glide path: sample the
     * word's key-centre polyline and the finger path at N points,
     * mean distance; first/last key must match path ends loosely.
     * Lower = better. Two-thumb: caller passes merged path.
     */
    fun glideScore(word: String, path: List<Pair<Float, Float>>, layout: List<KeyPos>): Double {
        if (word.isEmpty() || path.size < 2) return Double.MAX_VALUE
        val byChar = layout.associateBy { it.ch }
        val centres = word.lowercase().map { byChar[it] ?: return Double.MAX_VALUE }
        if (hypot(path.first().first - centres.first().x, path.first().second - centres.first().y) > 1.5f)
            return Double.MAX_VALUE
        if (hypot(path.last().first - centres.last().x, path.last().second - centres.last().y) > 1.5f)
            return Double.MAX_VALUE
        val n = 20
        fun sample(points: List<Pair<Float, Float>>, t: Double): Pair<Float, Float> {
            if (points.size == 1) return points[0]
            val pos = t * (points.size - 1); val i = pos.toInt().coerceAtMost(points.size - 2)
            val f = (pos - i).toFloat()
            return (points[i].first + (points[i + 1].first - points[i].first) * f) to
                   (points[i].second + (points[i + 1].second - points[i].second) * f)
        }
        val wordPath = centres.map { it.x to it.y }
        var total = 0.0
        for (i in 0 until n) {
            val t = i.toDouble() / (n - 1)
            val a = sample(path, t); val b = sample(wordPath, t)
            total += hypot(a.first - b.first, a.second - b.second)
        }
        return total / n
    }
    fun glideCandidates(path: List<Pair<Float, Float>>, dictionary: List<String>,
                        layout: List<KeyPos> = qwertyLayout(), topN: Int = 3): List<String> =
        dictionary.map { it to glideScore(it, path, layout) }
            .filter { it.second < Double.MAX_VALUE }
            .sortedBy { it.second }.take(topN).map { it.first }

    // ---- C3.2 prediction: prefix + bigram-lite ranking ----
    fun predict(prefix: String, dictionary: Map<String, Int>, previousWord: String? = null,
                bigrams: Map<Pair<String, String>, Int> = emptyMap(), topN: Int = 3): List<String> {
        if (prefix.isEmpty()) return emptyList()
        return dictionary.entries
            .filter { it.key.startsWith(prefix, ignoreCase = true) && !it.key.equals(prefix, true) }
            .sortedByDescending { e ->
                e.value + (previousWord?.let { bigrams[it.lowercase() to e.key.lowercase()] ?: 0 } ?: 0) * 10
            }.take(topN).map { it.key }
    }
    /** Autocorrect: edit-distance-1 candidate with highest frequency; null = keep. */
    fun autocorrect(word: String, dictionary: Map<String, Int>): String? {
        if (word.lowercase() in dictionary || word.any { it.isDigit() }) return null
        return dictionary.entries.filter { abs(it.key.length - word.length) <= 1 && editDistance1(word.lowercase(), it.key) }
            .maxByOrNull { it.value }?.key
    }
    private fun editDistance1(a: String, b: String): Boolean {
        if (a == b) return false
        if (a.length == b.length) return a.zip(b).count { (x, y) -> x != y } == 1
        val (short, long) = if (a.length < b.length) a to b else b to a
        var i = 0; var j = 0; var skipped = false
        while (i < short.length && j < long.length) {
            if (short[i] == long[j]) { i++; j++ }
            else { if (skipped) return false; skipped = true; j++ }
        }
        return true
    }

    // ---- C1.3 dictation polish (raw always retained by caller) ----
    /**
     * Rule polish: filler removal, spoken punctuation, capitalization,
     * terminal period. Numbers and capitalized names are never altered.
     */
    fun polishTranscript(raw: String): String {
        var t = " ${raw.trim()} "
        t = t.replace(Regex("""(?i)\b(um+|uh+|erm+)\b[ ,]*"""), " ")
        val spoken = mapOf(
            " period " to ". ", " comma " to ", ", " question mark " to "? ",
            " exclamation mark " to "! ", " new line " to "\n", " colon " to ": ",
        )
        for ((k, v) in spoken) t = t.replace(k, v, ignoreCase = true)
        t = t.replace(Regex("""\s+"""), " ").replace(Regex("""\s+([.,?!:])"""), "$1").trim()
        t = t.replace(Regex("""(?i)\bi\b"""), "I")
        if (t.isNotEmpty()) t = t.replaceFirstChar { it.uppercase() }
        t = t.replace(Regex("""([.!?]\s+)([a-z])""")) { it.groupValues[1] + it.groupValues[2].uppercase() }
        if (t.isNotEmpty() && t.last() !in ".!?\n") t += "."
        return t
    }

    // ---- C1.5 insertion-failure recovery park ----
    class DictationRecovery(private val capacity: Int = 5) {
        private val parked = ArrayDeque<Pair<String, Long>>()
        fun park(text: String, atMs: Long) {
            if (text.isBlank()) return
            parked.addFirst(text to atMs)
            while (parked.size > capacity) parked.removeLast()
        }
        fun latest(): String? = parked.firstOrNull()?.first
        fun take(): String? = if (parked.isEmpty()) null else parked.removeFirst().first
        fun size() = parked.size
    }
    enum class DictationMode { ON_DEVICE, OWN_KEY_CLOUD }
    /** C1.6: cloud refuses without his key; default on-device. */
    fun dictationAllowed(mode: DictationMode, hasOwnKey: Boolean, online: Boolean): Boolean = when (mode) {
        DictationMode.ON_DEVICE -> true
        DictationMode.OWN_KEY_CLOUD -> hasOwnKey && online
    }
}
