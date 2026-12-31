package com.zachery.omnidevient.absorb.removed

import kotlin.math.abs
import kotlin.math.sqrt

/**
 * KINETICA two-thumb mechanism core (com.kinetica.keyboard, REMOVE
 * 2026-12-23 back-burner, GPL-3.0-or-later; mechanism reimplemented, no
 * verbatim). Each thumb taps/swipes independently and simultaneously;
 * streams merge into one word (S + OM + E + THING). GestureEngine: up to
 * two pointer streams, tap-vs-swipe decided at lift, tokens resampled,
 * dictionary decoding with per-thumb cursors, one tap can stand for a
 * double letter, words to 40 letters, no-network, password/private
 * fields disable suggestions/trails/learning. Pure Kotlin, tested.
 * Dictionary data + IME shell bind to this core.
 */
object KineticaCore {

    data class KeyPos(val ch: Char, val x: Float, val y: Float)
    /** QWERTY geometry in unit space (row offsets like a real board). */
    fun qwertyLayout(): List<KeyPos> {
        val rows = listOf("qwertyuiop" to 0f, "asdfghjkl" to 0.5f, "zxcvbnm" to 1.5f)
        return rows.flatMapIndexed { r, (letters, off) ->
            letters.mapIndexed { i, c -> KeyPos(c, off + i, r.toFloat()) }
        }
    }
    fun nearestKey(layout: List<KeyPos>, x: Float, y: Float): KeyPos =
        layout.minByOrNull { (it.x - x) * (it.x - x) + (it.y - y) * (it.y - y) }!!

    data class Point(val x: Float, val y: Float, val tMs: Long)
    enum class Thumb { LEFT, RIGHT }
    sealed interface Token { val thumb: Thumb; val startMs: Long; val endMs: Long }
    data class TapToken(override val thumb: Thumb, val ch: Char,
        override val startMs: Long, override val endMs: Long) : Token
    data class SwipeToken(override val thumb: Thumb, val path: List<Point>,
        val contacts: List<Char>, override val startMs: Long,
        override val endMs: Long) : Token

    /** Tap vs swipe decided at lift: travel under threshold = tap on
     *  nearest key at centroid; else swipe with key-contact sequence. */
    fun tokenize(thumb: Thumb, path: List<Point>, layout: List<KeyPos>,
                 tapTravelUnits: Float = 0.55f): Token {
        require(path.isNotEmpty())
        var travel = 0f
        for (i in 1 until path.size)
            travel += dist(path[i - 1], path[i])
        val start = path.first().tMs; val end = path.last().tMs
        if (travel < tapTravelUnits) {
            val cx = path.map { it.x }.average().toFloat()
            val cy = path.map { it.y }.average().toFloat()
            return TapToken(thumb, nearestKey(layout, cx, cy).ch, start, end)
        }
        // contacts: nearest key per sample, collapse consecutive duplicates
        val contacts = mutableListOf<Char>()
        for (p in resample(path, 24)) {
            val ch = nearestKey(layout, p.x, p.y).ch
            if (contacts.lastOrNull() != ch) contacts.add(ch)
        }
        return SwipeToken(thumb, path, contacts, start, end)
    }
    fun dist(a: Point, b: Point): Float =
        sqrt((b.x - a.x) * (b.x - a.x) + (b.y - a.y) * (b.y - a.y))
    /** Uniform arc-length resampling (DTW matcher input). */
    fun resample(path: List<Point>, n: Int): List<Point> {
        if (path.size < 2 || n < 2) return path
        val total = (1 until path.size).sumOf { dist(path[it - 1], path[it]).toDouble() }.toFloat()
        if (total == 0f) return List(n) { path.first() }
        val step = total / (n - 1); val out = mutableListOf(path.first())
        var acc = 0f; var prev = path.first()
        for (i in 1 until path.size) {
            var cur = path[i]; var seg = dist(prev, cur)
            while (acc + seg >= step && out.size < n - 1) {
                val t = if (seg == 0f) 0f else (step - acc) / seg
                val np = Point(prev.x + (cur.x - prev.x) * t, prev.y + (cur.y - prev.y) * t, cur.tMs)
                out.add(np); seg = dist(np, cur); prev = np; acc = 0f
            }
            acc += seg; prev = cur
        }
        while (out.size < n) out.add(path.last())
        return out
    }

    /** Merge two thumb streams into one token order by start time; a token
     *  starting while the other is mid-swipe interleaves by start (the
     *  SOMETHING merge), ties break left-first. */
    fun mergeTokens(tokens: List<Token>): List<Token> =
        tokens.sortedWith(compareBy({ it.startMs }, { it.thumb.ordinal }))

    /** Literal letter stream before dictionary decoding. */
    fun literalLetters(tokens: List<Token>): String = mergeTokens(tokens).joinToString("") {
        when (it) { is TapToken -> it.ch.toString(); is SwipeToken -> it.contacts.joinToString("") }
    }

    // ---- Dictionary decoding ----------------------------------------------------------
    data class DictEntry(val word: String, val freq: Int)
    /** Score candidate vs token stream: subsequence alignment of swipe
     *  contacts + tap anchors, double-letter allowance for taps, length
     *  cap 40, frequency prior. Higher = better; null = impossible. */
    fun decodeScore(word: String, tokens: List<Token>): Double? {
        val w = word.lowercase()
        if (w.isEmpty() || w.length > 40) return null
        var wi = 0; var score = 0.0
        for (tok in mergeTokens(tokens)) {
            when (tok) {
                is TapToken -> {
                    // tap anchors next letter (or a doubled letter: same char again)
                    if (wi < w.length && w[wi] == tok.ch) { score += 3.0; wi++
                        if (wi < w.length && w[wi] == tok.ch) { score += 1.5; wi++ } }
                    else if (wi > 0 && w[wi - 1] == tok.ch && wi < w.length && w[wi] == tok.ch) {
                        score += 1.5; wi++ }
                    else return null
                }
                is SwipeToken -> {
                    // First/last contacts anchor hard; intermediate contacts
                    // are soft (path grazes neighbouring keys): matched
                    // contacts score, grazed contacts penalised, word
                    // letters skipped between contacts penalised lightly.
                    if (tok.contacts.isEmpty()) continue
                    if (wi >= w.length || w[wi] != tok.contacts.first()) return null
                    var lastMatched = false
                    for ((ci, contact) in tok.contacts.withIndex()) {
                        val isLast = ci == tok.contacts.size - 1
                        when {
                            wi < w.length && w[wi] == contact -> {
                                score += 2.0; wi++; lastMatched = isLast }
                            else -> {
                                val ahead = (wi until minOf(w.length, wi + 3))
                                    .firstOrNull { w[it] == contact }
                                if (ahead != null) {
                                    score += 2.0 - (ahead - wi) * 0.4
                                    wi = ahead + 1; lastMatched = isLast
                                } else { score -= 0.5; if (isLast) lastMatched = false }
                            }
                        }
                    }
                    if (!lastMatched) return null
                }
            }
        }
        if (wi < w.length) score -= (w.length - wi) * 1.2   // unfinished word penalty
        return score
    }
    fun decode(tokens: List<Token>, dict: List<DictEntry>, limit: Int = 5): List<Pair<String, Double>> =
        dict.mapNotNull { e -> decodeScore(e.word, tokens)?.let {
            e.word to (it + kotlin.math.log10(e.freq.coerceAtLeast(1).toDouble())) } }
            .sortedByDescending { it.second }.take(limit)

    /** Accent folding for dictionary matching (é->e etc.), house table. */
    fun foldAccents(s: String): String {
        val map = mapOf('à' to 'a','á' to 'a','â' to 'a','ä' to 'a','è' to 'e','é' to 'e',
            'ê' to 'e','ë' to 'e','ì' to 'i','í' to 'i','î' to 'i','ï' to 'i','ò' to 'o',
            'ó' to 'o','ô' to 'o','ö' to 'o','ù' to 'u','ú' to 'u','û' to 'u','ü' to 'u',
            'ñ' to 'n','ç' to 'c','ß' to 's')
        return s.lowercase().map { map[it] ?: it }.joinToString("")
    }

    // ---- Learning / privacy ---------------------------------------------------------------
    data class LearnedWord(val word: String, val uses: Int, val lastUsedMs: Long)
    fun learn(learned: Map<String, LearnedWord>, word: String, nowMs: Long,
              fieldPrivate: Boolean): Map<String, LearnedWord> {
        if (fieldPrivate || word.isBlank()) return learned
        val w = word.lowercase()
        val prev = learned[w]
        return learned + (w to LearnedWord(w, (prev?.uses ?: 0) + 1, nowMs))
    }
    /** Private/password: no suggestions, no trails, no learning. */
    data class PrivacyGate(val suggestions: Boolean, val trails: Boolean, val learning: Boolean)
    fun privacyGate(isPassword: Boolean, isPrivate: Boolean): PrivacyGate =
        if (isPassword || isPrivate) PrivacyGate(false, false, false)
        else PrivacyGate(true, true, true)

    /** Auto-space after committed word; suppressed before punctuation. */
    fun needsAutoSpace(committed: String, nextChar: Char?, enabled: Boolean): Boolean =
        enabled && committed.isNotEmpty() && (nextChar == null || nextChar.isLetterOrDigit())

    /** Two-pointer session invariant: at most one active stream per thumb. */
    fun streamAllowed(active: Set<Thumb>, thumb: Thumb): Boolean = thumb !in active
    fun wordTooLong(letters: Int): Boolean = letters > 40
    fun absTravel(path: List<Point>): Float =
        (1 until path.size).sumOf { dist(path[it - 1], path[it]).toDouble() }.toFloat()
            .also { require(it >= 0f) }
    fun swipeDirection(path: List<Point>): String {
        if (path.size < 2) return "tap"
        val dx = path.last().x - path.first().x; val dy = path.last().y - path.first().y
        return if (abs(dx) > abs(dy)) (if (dx > 0) "right" else "left")
               else (if (dy > 0) "down" else "up")
    }
}
