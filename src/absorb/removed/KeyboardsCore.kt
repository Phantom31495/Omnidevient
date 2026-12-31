package com.zachery.omnidevient.absorb.removed

/**
 * KEYBOARDS dedup master + differences (REMOVE 2026-12-23: AnySoft
 * hacker layout com.anysoftkeyboard.languagepack.hackerkeyboardlayout,
 * KeyTab com.piotv.keytab, Son of Hacker lu.knaff.alain.son_of_hacker,
 * Joker com.zachery.jokerkeyboard back-burner redo; Ramblr + Kinetica
 * have own cores, their deltas registered here. KEEP HoneyBoard +
 * VoiceCursor, Gboard undecided — excluded). Dedup rule: ONE master IME
 * mechanism (layout geometry, shift/caps state, composing text,
 * suggestions, delete-repeat, enter action, private-field gate) coded
 * once; each removed keyboard = layout/delta rows only. Mechanism only.
 * Pure Kotlin, headless-tested.
 */
object KeyboardsCore {

    // ---- Master: key model + layout geometry ------------------------------------------------
    enum class KeyKind { CHAR, SHIFT, DELETE, SPACE, ENTER, TAB, ESC, CTRL, ALT, FN,
        ARROW_LEFT, ARROW_RIGHT, ARROW_UP, ARROW_DOWN, SYMBOLS, SWITCH_IME, VOICE }
    data class Key(val label: String, val kind: KeyKind = KeyKind.CHAR,
                   val widthUnits: Float = 1f, val output: String = label)
    data class Layout(val id: String, val rows: List<List<Key>>)
    fun rowWidth(row: List<Key>): Float = row.sumOf { it.widthUnits.toDouble() }.toFloat()
    /** Hit test: x fraction across row -> key (width-weighted). */
    fun keyAt(layout: Layout, rowIndex: Int, xFraction: Float): Key? {
        val row = layout.rows.getOrNull(rowIndex) ?: return null
        val total = rowWidth(row); var acc = 0f
        for (k in row) { acc += k.widthUnits / total; if (xFraction < acc) return k }
        return row.lastOrNull()
    }
    fun charRows(letters: List<String>): List<List<Key>> =
        letters.map { row -> row.map { Key(it.toString()) } }

    // ---- Master: shift / caps state machine ------------------------------------------------------
    enum class ShiftState { OFF, SHIFT_ONCE, CAPS_LOCK }
    fun shiftTap(s: ShiftState, doubleTap: Boolean): ShiftState = when {
        doubleTap -> if (s == ShiftState.CAPS_LOCK) ShiftState.OFF else ShiftState.CAPS_LOCK
        s == ShiftState.OFF -> ShiftState.SHIFT_ONCE
        s == ShiftState.SHIFT_ONCE -> ShiftState.OFF
        else -> ShiftState.OFF
    }
    fun applyShift(s: ShiftState, ch: Char): Pair<Char, ShiftState> =
        (if (s == ShiftState.OFF) ch else ch.uppercaseChar()) to
        (if (s == ShiftState.SHIFT_ONCE) ShiftState.OFF else s)
    /** Auto-capitalize after sentence end / field start. */
    fun autoCap(beforeCursor: String, enabled: Boolean): Boolean =
        enabled && (beforeCursor.isBlank() ||
            Regex("""[.!?]\s+$""").containsMatchIn(beforeCursor) ||
            beforeCursor.endsWith("\n"))

    // ---- Master: composing / commit / delete -------------------------------------------------------
    data class ComposeState(val composing: String = "", val cursor: Int = 0)
    fun composeType(s: ComposeState, text: String): ComposeState =
        s.copy(composing = s.composing.substring(0, s.cursor) + text +
               s.composing.substring(s.cursor), cursor = s.cursor + text.length)
    fun composeBackspace(s: ComposeState): ComposeState =
        if (s.cursor == 0) s else s.copy(
            composing = s.composing.removeRange(s.cursor - 1, s.cursor), cursor = s.cursor - 1)
    /** Word before cursor (suggestion/composing region). */
    fun currentWord(beforeCursor: String): String =
        beforeCursor.takeLastWhile { it.isLetterOrDigit() || it == '\'' }
    /** Delete-repeat: chars deleted grows with hold (word-delete after 1.5s). */
    fun deleteCountForHold(holdMs: Long): Int = when {
        holdMs < 400 -> 1
        holdMs < 1500 -> 1 + ((holdMs - 400) / 80).toInt()
        else -> Int.MAX_VALUE   // whole word
    }
    fun deleteWordBefore(text: String, cursor: Int): Pair<String, Int> {
        var i = cursor
        while (i > 0 && text[i - 1] == ' ') i--
        while (i > 0 && text[i - 1] != ' ' && text[i - 1] != '\n') i--
        return text.removeRange(i, cursor) to i
    }

    // ---- Master: suggestions --------------------------------------------------------------------------
    fun suggestions(prefix: String, dict: List<Pair<String, Int>>, limit: Int = 3): List<String> {
        if (prefix.isEmpty()) return emptyList()
        val p = prefix.lowercase()
        return dict.filter { it.first.lowercase().startsWith(p) && it.first.lowercase() != p }
            .sortedByDescending { it.second }.take(limit).map { it.first }
    }
    /** Space commits suggestion only if autocorrect on and not private. */
    fun spaceCommitsSuggestion(autocorrect: Boolean, isPrivate: Boolean): Boolean =
        autocorrect && !isPrivate

    // ---- Master: enter action / field gate ----------------------------------------------------------------
    enum class EnterAction { NEWLINE, SEND, SEARCH, GO, DONE, NEXT }
    fun enterLabel(a: EnterAction): String = when (a) {
        EnterAction.NEWLINE -> "↵"; EnterAction.SEND -> "Send"; EnterAction.SEARCH -> "Search"
        EnterAction.GO -> "Go"; EnterAction.DONE -> "Done"; EnterAction.NEXT -> "Next"
    }
    data class FieldGate(val suggestions: Boolean, val learning: Boolean, val voice: Boolean)
    fun fieldGate(isPassword: Boolean, isPrivate: Boolean): FieldGate =
        if (isPassword || isPrivate) FieldGate(false, false, false)
        else FieldGate(true, true, true)

    // ---- Differences: removed keyboards as layout/delta rows --------------------------------------------------
    private fun k(label: String, kind: KeyKind = KeyKind.CHAR, w: Float = 1f) = Key(label, kind, w)
    private val qwerty = charRows(listOf("qwertyuiop", "asdfghjkl", "zxcvbnm"))
    private fun bottomRow(tab: Boolean = false): List<Key> = buildList {
        if (tab) add(k("Tab", KeyKind.TAB, 1.5f))
        add(k("?123", KeyKind.SYMBOLS, 1.5f)); add(k(",", w = 0.8f))
        add(k("Space", KeyKind.SPACE, 4f)); add(k(".", w = 0.8f))
        add(k("↵", KeyKind.ENTER, 1.5f))
    }
    /** AnySoft hacker layout: full 5-row terminal board, Esc/Ctrl/Alt/Fn/arrows. */
    val anySoftHacker = Layout("anysoft-hacker", listOf(
        listOf(k("Esc", KeyKind.ESC), k("F1", KeyKind.FN), k("F2", KeyKind.FN),
               k("F3", KeyKind.FN), k("F4", KeyKind.FN), k("F5", KeyKind.FN),
               k("F6", KeyKind.FN), k("F7", KeyKind.FN), k("F8", KeyKind.FN),
               k("F9", KeyKind.FN), k("F10", KeyKind.FN), k("F11", KeyKind.FN), k("F12", KeyKind.FN)),
        "`1234567890-=".map { k(it.toString()) },
        listOf(k("Tab", KeyKind.TAB, 1.5f)) + qwerty[0] + k("[") + k("]"),
        listOf(k("Ctrl", KeyKind.CTRL, 1.5f)) + qwerty[1] + k(";") + k("'") +
            k("↵", KeyKind.ENTER, 1.8f),
        listOf(k("⇧", KeyKind.SHIFT, 2f)) + qwerty[2] + k(",") + k(".") + k("/") +
            k("⌫", KeyKind.DELETE, 2f),
        listOf(k("Alt", KeyKind.ALT, 1.5f), k("Fn", KeyKind.FN, 1.2f),
               k("←", KeyKind.ARROW_LEFT), k("↑", KeyKind.ARROW_UP),
               k("↓", KeyKind.ARROW_DOWN), k("→", KeyKind.ARROW_RIGHT),
               k("Space", KeyKind.SPACE, 3.5f))
    ))
    /** Son of Hacker: compact hacker board, number row + Ctrl/arrows, no F-row. */
    val sonOfHacker = Layout("son-of-hacker", listOf(
        "1234567890".map { k(it.toString()) },
        qwerty[0],
        qwerty[1] + k("↵", KeyKind.ENTER, 1.6f),
        listOf(k("⇧", KeyKind.SHIFT, 1.6f)) + qwerty[2] + k("⌫", KeyKind.DELETE, 1.6f),
        listOf(k("Ctrl", KeyKind.CTRL, 1.4f), k("Esc", KeyKind.ESC, 1.2f),
               k("Tab", KeyKind.TAB, 1.2f), k("Space", KeyKind.SPACE, 3f),
               k("←", KeyKind.ARROW_LEFT), k("→", KeyKind.ARROW_RIGHT),
               k("↑", KeyKind.ARROW_UP), k("↓", KeyKind.ARROW_DOWN))
    ))
    /** KeyTab: standard board with first-class Tab key (forms/code). */
    val keyTab = Layout("keytab", listOf(
        qwerty[0], qwerty[1],
        listOf(k("⇧", KeyKind.SHIFT, 1.6f)) + qwerty[2] + k("⌫", KeyKind.DELETE, 1.6f),
        bottomRow(tab = true)
    ))
    /** Joker (house, back-burner redo): zero-permission board; delta =
     *  no network/learning ever, large targets. Wheel variant retired —
     *  unreadable per his verdict; redo uses master geometry. */
    val joker = Layout("joker", listOf(
        qwerty[0], qwerty[1],
        listOf(k("⇧", KeyKind.SHIFT, 1.6f)) + qwerty[2] + k("⌫", KeyKind.DELETE, 1.6f),
        bottomRow()
    ))
    data class KeyboardDelta(val pkg: String, val layoutId: String?,
                             val zeroPermission: Boolean, val delta: String)
    val deltas = listOf(
        KeyboardDelta("com.anysoftkeyboard.languagepack.hackerkeyboardlayout", "anysoft-hacker",
            false, "5-row terminal layout: Esc, F1-F12, Ctrl/Alt/Fn, arrows, Tab."),
        KeyboardDelta("lu.knaff.alain.son_of_hacker", "son-of-hacker",
            false, "Compact hacker layout: number row, Ctrl/Esc/Tab, arrows."),
        KeyboardDelta("com.piotv.keytab", "keytab",
            false, "Tab as first-class bottom-row key."),
        KeyboardDelta("com.zachery.jokerkeyboard", "joker",
            true, "House zero-permission board; wheel retired, master geometry redo."),
        KeyboardDelta("com.trevornk.ramblr", null,
            false, "Voice-only IME delta -> RamblrCore (mic + 3 edit keys, no letter rows)."),
        KeyboardDelta("com.kinetica.keyboard", null,
            true, "Two-thumb swipe delta -> KineticaCore (dual streams, merge decode).")
    )
    fun layoutById(id: String): Layout? = listOf(anySoftHacker, sonOfHacker, keyTab, joker)
        .firstOrNull { it.id == id }
    /** Modifier chord output: Ctrl+letter -> control code; Alt+letter -> ESC prefix. */
    fun chordOutput(ctrl: Boolean, alt: Boolean, ch: Char): String = when {
        ctrl && ch.lowercaseChar() in 'a'..'z' ->
            (ch.lowercaseChar() - 'a' + 1).toChar().toString()
        alt -> "\u001B$ch"
        else -> ch.toString()
    }
    fun arrowOutput(kind: KeyKind): String = when (kind) {
        KeyKind.ARROW_UP -> "\u001B[A"; KeyKind.ARROW_DOWN -> "\u001B[B"
        KeyKind.ARROW_RIGHT -> "\u001B[C"; KeyKind.ARROW_LEFT -> "\u001B[D"
        KeyKind.ESC -> "\u001B"; KeyKind.TAB -> "\t"
        else -> ""
    }
}
