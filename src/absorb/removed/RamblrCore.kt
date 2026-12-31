package com.zachery.omnidevient.absorb.removed

/**
 * RAMBLR mechanism core (com.trevornk.ramblr, REMOVE 2026-12-23, GPL-3.0;
 * mechanism reimplemented, no verbatim). Floating dictation: tap ring,
 * ramble, tap again, cleaned text inserted at cursor in focused field.
 * Five triggers (floating icon / voice IME / accessibility button or
 * volume hold / QS tile / text-selection action), on-device or cloud
 * transcription + cleanup provider chains with fallback order, cleanup
 * styles, password fields disable insertion, voice IME edit keys
 * (backspace hold-repeat / space / enter). Pure Kotlin, headless-tested.
 * Mic/ASR/LLM/accessibility shell binds to these decisions.
 */
object RamblrCore {

    enum class Trigger { FLOATING_ICON, VOICE_IME, A11Y_BUTTON, VOLUME_HOLD, QS_TILE, SELECTION_ACTION }
    fun triggerNeedsAccessibility(t: Trigger): Boolean = when (t) {
        Trigger.VOICE_IME -> false          // InputConnection path
        else -> true
    }

    enum class Phase { IDLE, RECORDING, TRANSCRIBING, CLEANING, INSERTING, ERROR }
    data class Session(val phase: Phase = Phase.IDLE, val trigger: Trigger? = null,
        val startedMs: Long = 0L, val partial: String = "", val error: String? = null)

    /** Tap toggles record; tap while processing is ignored (no double insert). */
    fun tap(s: Session, trigger: Trigger, nowMs: Long): Session = when (s.phase) {
        Phase.IDLE, Phase.ERROR -> Session(Phase.RECORDING, trigger, nowMs)
        Phase.RECORDING -> s.copy(phase = Phase.TRANSCRIBING)
        else -> s
    }
    fun onTranscript(s: Session, text: String, cleanupEnabled: Boolean): Session =
        if (s.phase != Phase.TRANSCRIBING) s
        else s.copy(phase = if (cleanupEnabled && text.isNotBlank()) Phase.CLEANING else Phase.INSERTING,
                    partial = text)
    fun onCleaned(s: Session, text: String): Session =
        if (s.phase != Phase.CLEANING) s else s.copy(phase = Phase.INSERTING, partial = text)
    fun onInserted(s: Session): Session = Session()
    fun onError(s: Session, msg: String): Session = s.copy(phase = Phase.ERROR, error = msg)
    /** Silence/auto-stop: recording longer than cap with no speech ends. */
    fun shouldAutoStop(s: Session, nowMs: Long, maxRecordMs: Long = 300_000L): Boolean =
        s.phase == Phase.RECORDING && nowMs - s.startedMs >= maxRecordMs

    // ---- Field safety ----------------------------------------------------------------
    enum class FieldKind { NORMAL, PASSWORD, PRIVATE, NUMBER, EMAIL, SEARCH }
    /** Password/private fields: dictation disabled entirely. */
    fun dictationAllowed(kind: FieldKind): Boolean =
        kind != FieldKind.PASSWORD && kind != FieldKind.PRIVATE
    /** Insertion route: IME trigger uses InputConnection, others a11y set-text/
     *  paste into focused node; no focused field -> clipboard fallback. */
    enum class InsertRoute { INPUT_CONNECTION, ACCESSIBILITY, CLIPBOARD, BLOCKED }
    fun insertRoute(trigger: Trigger, kind: FieldKind, hasFocusedField: Boolean): InsertRoute = when {
        !dictationAllowed(kind) -> InsertRoute.BLOCKED
        !hasFocusedField -> InsertRoute.CLIPBOARD
        trigger == Trigger.VOICE_IME -> InsertRoute.INPUT_CONNECTION
        else -> InsertRoute.ACCESSIBILITY
    }
    /** Spacing at insertion: add leading space if field text before cursor
     *  ends alphanumeric and dictation starts alphanumeric. */
    fun insertionText(beforeCursor: String, dictated: String): String {
        val d = dictated.trim(); if (d.isEmpty()) return ""
        val needSpace = beforeCursor.isNotEmpty() &&
            (beforeCursor.last().isLetterOrDigit() || beforeCursor.last() in ".,!?;:") &&
            d.first().isLetterOrDigit()
        return if (needSpace) " $d" else d
    }

    // ---- Cleanup styles (deterministic local pass; LLM pass is shell) -------------------
    enum class CleanupStyle { VERBATIM, TIDY, FORMAL, CASUAL, BULLETS }
    private val fillers = listOf(" um ", " uh ", " erm ", " you know ", " like, ", " i mean ")
    fun cleanupLocal(text: String, style: CleanupStyle): String {
        var t = text.trim().replace(Regex("\\s+"), " ")
        if (style == CleanupStyle.VERBATIM || t.isEmpty()) return t
        t = t.replace(Regex("^(um|uh|erm)\\b[, ]*", RegexOption.IGNORE_CASE), "")
        for (f in fillers) t = t.replace(f, " ", ignoreCase = true)
        t = t.replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("\\s+([.,!?;:])"), "$1")
        // repeated word collapse ("the the" -> "the")
        t = t.replace(Regex("\\b(\\w+)\\s+\\1\\b", RegexOption.IGNORE_CASE), "$1")
        if (style == CleanupStyle.BULLETS) {
            return t.split(Regex("(?<=[.!?])\\s+")).filter { it.isNotBlank() }
                .joinToString("\n") { "- " + it.trim().trimEnd('.', '!', '?')
                    .replaceFirstChar { c -> c.uppercase() } }
        }
        if (style == CleanupStyle.FORMAL) {
            t = t.replace(Regex("\\bgonna\\b", RegexOption.IGNORE_CASE), "going to")
                 .replace(Regex("\\bwanna\\b", RegexOption.IGNORE_CASE), "want to")
                 .replace(Regex("\\bkinda\\b", RegexOption.IGNORE_CASE), "somewhat")
        }
        // sentence capitalization + terminal punctuation for TIDY/FORMAL
        t = t.replaceFirstChar { it.uppercase() }
        t = Regex("([.!?]\\s+)([a-z])").replace(t) { it.groupValues[1] + it.groupValues[2].uppercase() }
        if (style != CleanupStyle.CASUAL && t.last() !in ".!?") t += "."
        return t
    }

    // ---- Provider chains (transcription + cleanup, fallback order) ------------------------
    enum class ProviderKind { ON_DEVICE, CLOUD }
    data class Provider(val id: String, val kind: ProviderKind,
        val configured: Boolean, val healthy: Boolean = true)
    /** Offline-first default: on-device first when present; chain skips
     *  unconfigured/unhealthy; empty chain = dictation unavailable. */
    fun providerChain(providers: List<Provider>, offlineOnly: Boolean): List<Provider> =
        providers.filter { it.configured && it.healthy && (!offlineOnly || it.kind == ProviderKind.ON_DEVICE) }
            .sortedBy { if (it.kind == ProviderKind.ON_DEVICE) 0 else 1 }
    fun nextProvider(chain: List<Provider>, failedId: String): Provider? =
        chain.dropWhile { it.id != failedId }.drop(1).firstOrNull()
    fun fullyOffline(transcription: List<Provider>, cleanup: List<Provider>): Boolean =
        providerChain(transcription, true).isNotEmpty() &&
        (cleanup.isEmpty() || providerChain(cleanup, true).isNotEmpty())

    // ---- Voice IME edit keys ------------------------------------------------------------------
    enum class EditKey { BACKSPACE, SPACE, ENTER }
    /** Backspace: delete selection if any, else one char before cursor. */
    fun backspaceRange(selStart: Int, selEnd: Int, cursor: Int): IntRange? = when {
        selEnd > selStart -> selStart until selEnd
        cursor > 0 -> (cursor - 1) until cursor
        else -> null
    }
    /** Hold-to-repeat schedule: initial delay then interval, accelerating. */
    fun repeatDelayMs(repeatIndex: Int): Long = when {
        repeatIndex <= 0 -> 400L
        repeatIndex < 10 -> 80L
        repeatIndex < 25 -> 50L
        else -> 30L
    }
    fun editKeyText(key: EditKey): String = when (key) {
        EditKey.SPACE -> " "; EditKey.ENTER -> "\n"; EditKey.BACKSPACE -> ""
    }

    // ---- Floating ring placement ------------------------------------------------------------------
    /** Draggable ring snaps to nearest edge, stays in bounds, idle-dim. */
    fun snapRingX(x: Int, screenW: Int, ringPx: Int): Int =
        if (x + ringPx / 2 < screenW / 2) 0 else screenW - ringPx
    fun clampRingY(y: Int, screenH: Int, ringPx: Int): Int = y.coerceIn(0, maxOf(0, screenH - ringPx))
    fun ringAlpha(phase: Phase, idleMs: Long): Float = when {
        phase == Phase.RECORDING -> 1f
        idleMs > 10_000L -> 0.45f
        else -> 0.9f
    }
    /** Volume-hold trigger: both keys held >= holdMs, not while recording
     *  via another trigger (single session invariant). */
    fun volumeHoldFires(volUpHeldMs: Long, volDownHeldMs: Long, holdMs: Long = 600L): Boolean =
        volUpHeldMs >= holdMs && volDownHeldMs >= holdMs
}
