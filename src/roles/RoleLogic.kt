package com.zachery.omnidevient.roles

/**
 * ROLE LOGIC — pure decisions for the declared-not-seized role
 * components (v2.10.0, Zachary's order 2026-12-15). No Android
 * imports: the headless suite (tests/RoleLogicTest.kt) proves the
 * verdict words, the Settings deep-link fallback chains, the
 * keyboard state machine, the suggestion completions, and the
 * home-face app filtering before any of it touches the phone.
 *
 * The law this file encodes: declaring a role component is code;
 * enabling it is Zachary's tap in Android Settings. Nothing here
 * (or in the Android-side board that consumes it) writes a
 * default, requests a role, or flips a component state.
 */
object RoleLogic {

    const val PKG = "com.zachery.omnidevient"

    /** One role Omni declares, and the exact Settings screen where Zachary enables it. */
    data class RoleDef(
        val id: String,
        val label: String,
        /** Flattened component Omni declares for this role. */
        val component: String,
        /**
         * Settings actions to try in order — the exact screen first,
         * then the nearest parent screen. String literals match the
         * android.provider.Settings constants (verified against the
         * SDK stub); the board resolves each and opens the first
         * that exists on this build, so a Samsung rename degrades
         * to the parent screen instead of a dead button.
         */
        val settingsActions: List<String>,
        /** Plain words for the Forge row: what his tap there does. */
        val tapWords: String
    )

    val ROLES: List<RoleDef> = listOf(
        RoleDef(
            "home", "Home app (launcher face)",
            "$PKG/.roles.HomeActivity",
            listOf(
                "android.settings.HOME_SETTINGS",
                "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
                "android.settings.SETTINGS"
            ),
            "Opens Settings → Default apps → Home app. Picking Omnidevient there is your tap; Omni never takes HOME itself."
        ),
        RoleDef(
            "assistant", "Digital assistant",
            "$PKG/.door.OmniVoiceInteractionService",
            listOf(
                "android.settings.VOICE_INPUT_SETTINGS",
                "android.settings.MANAGE_DEFAULT_APPS_SETTINGS",
                "android.settings.SETTINGS"
            ),
            "Opens Settings → Default apps → Digital assistant app. Picking Omnidevient there is your tap."
        ),
        RoleDef(
            "ime", "Keyboard (input method)",
            "$PKG/.roles.OmniImeService",
            listOf(
                "android.settings.INPUT_METHOD_SETTINGS",
                "android.settings.SETTINGS"
            ),
            "Opens Settings → Keyboard list, where you can turn the Omnidevient keyboard on. Switching to it is the keyboard-picker button below — also your tap."
        ),
        RoleDef(
            "a11y", "Accessibility service",
            "$PKG/.door.OmniAccessibilityService",
            listOf(
                "android.settings.ACCESSIBILITY_SETTINGS",
                "android.settings.SETTINGS"
            ),
            "Opens Settings → Accessibility → Installed apps. Turning Omnidevient on there is your tap (sideloaded apps may first need App info → Allow restricted settings)."
        ),
        RoleDef(
            "notif", "Notification listener",
            "$PKG/.door.OmniNotificationListener",
            listOf(
                "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS",
                "android.settings.SETTINGS"
            ),
            "Opens Settings → Notification access. Allowing Omnidevient there is your tap."
        )
    )

    fun role(id: String): RoleDef = ROLES.first { it.id == id }

    /**
     * The honest verdict word for one role, from live reads only.
     * [declared] = our component is in the manifest and enabled as a
     * component; [heldOrEnabled] = the system currently gives Omni
     * this role / has it switched on; [holder] = who holds it now,
     * when readable. A declaration is never dressed as a holding.
     */
    fun verdict(declared: Boolean, heldOrEnabled: Boolean, holder: String?): String = when {
        !declared -> "NOT_DECLARED"
        heldOrEnabled -> "HELD_BY_OMNI"
        holder != null && holder.isNotBlank() && !holder.contains(PKG) ->
            "DECLARED_HELD_BY_OTHER"
        else -> "DECLARED_NOT_HELD"
    }

    /** Plain-words state line for the Forge row, from the verdict. */
    fun stateWords(verdict: String, holder: String?): String = when (verdict) {
        "HELD_BY_OMNI" -> "On — Omnidevient holds this now."
        "DECLARED_HELD_BY_OTHER" -> "Declared and ready — currently held by ${holder ?: "another app"}. Your tap in Settings changes it."
        "DECLARED_NOT_HELD" -> "Declared and ready — not switched on. Your tap in Settings turns it on."
        else -> "Not declared in this build."
    }

    /** True when a flattened component string names one of ours. */
    fun isOurs(flattened: String?): Boolean =
        flattened != null && flattened.contains(PKG)

    /** Expand "pkg/.Class" to "pkg/pkg.Class" so both flattened forms compare equal. */
    private fun expandFlattened(flattened: String): String {
        val slash = flattened.indexOf('/')
        if (slash < 0) return flattened
        val pkg = flattened.substring(0, slash)
        val cls = flattened.substring(slash + 1)
        return if (cls.startsWith(".")) "$pkg/$pkg$cls" else flattened
    }

    /** True when [component] appears in a colon-separated Settings.Secure list. */
    fun inSecureList(list: String?, component: String): Boolean {
        if (list.isNullOrBlank()) return false
        val target = expandFlattened(component.trim())
        return list.split(':').any { entry ->
            // enabled_input_methods entries carry ";subtype" suffixes.
            expandFlattened(entry.trim().substringBefore(';'))
                .equals(target, ignoreCase = true)
        }
    }

    // ---------- home face: app list filtering (pure) ----------

    data class AppEntry(val label: String, val pkg: String, val cls: String)

    /**
     * Filter + order the launcher list: case-insensitive substring on
     * label or package, exact-prefix matches first, then alphabetical.
     * Our own package is excluded (the face's doors already open Omni).
     */
    fun filterApps(apps: List<AppEntry>, query: String): List<AppEntry> {
        val q = query.trim().lowercase()
        val pool = apps.filter { it.pkg != PKG }
        if (q.isEmpty()) return pool.sortedBy { it.label.lowercase() }
        val hits = pool.filter {
            it.label.lowercase().contains(q) || it.pkg.lowercase().contains(q)
        }
        return hits.sortedWith(
            compareByDescending<AppEntry> { it.label.lowercase().startsWith(q) }
                .thenBy { it.label.lowercase() }
        )
    }

    // ---------- keyboard state machine (pure) ----------

    enum class Shift { OFF, ONCE, CAPS }
    enum class Layer { LETTERS, SYMBOLS, NUMERIC }

    data class KbState(
        val shift: Shift = Shift.OFF,
        val layer: Layer = Layer.LETTERS,
        /** Current word being typed, for suggestions. Memory only, never stored. */
        val composing: String = ""
    )

    /** What one key press asks the input connection to do. */
    sealed class KbEffect {
        data class Commit(val text: String) : KbEffect()
        object Delete : KbEffect()
        object Enter : KbEffect()
        object Hide : KbEffect()
        object SwitchIme : KbEffect()
        object None : KbEffect()
    }

    val LETTER_ROWS: List<List<String>> = listOf(
        listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"),
        listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"),
        listOf("SHIFT", "z", "x", "c", "v", "b", "n", "m", "DEL"),
        listOf("SYM", ",", "SPACE", ".", "ENTER")
    )

    val SYMBOL_ROWS: List<List<String>> = listOf(
        listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"),
        listOf("@", "#", "$", "%", "&", "-", "+", "(", ")"),
        listOf("ABC", "*", "\"", "'", ":", ";", "!", "?", "DEL"),
        listOf("ABC", ",", "SPACE", ".", "ENTER")
    )

    val NUMERIC_ROWS: List<List<String>> = listOf(
        listOf("1", "2", "3"),
        listOf("4", "5", "6"),
        listOf("7", "8", "9"),
        listOf(".", "0", "DEL"),
        listOf("SPACE", "ENTER")
    )

    fun rowsFor(layer: Layer): List<List<String>> = when (layer) {
        Layer.LETTERS -> LETTER_ROWS
        Layer.SYMBOLS -> SYMBOL_ROWS
        Layer.NUMERIC -> NUMERIC_ROWS
    }

    /**
     * Apply one key. Returns the next state and the effect for the
     * input connection. Shift-once is spent by the next letter;
     * caps survives until shift is tapped again; double-tap timing
     * is the view's job — it sends "CAPS" for a double tap.
     */
    fun applyKey(state: KbState, key: String): Pair<KbState, KbEffect> = when (key) {
        "SHIFT" -> state.copy(
            shift = if (state.shift == Shift.OFF) Shift.ONCE else Shift.OFF
        ) to KbEffect.None
        "CAPS" -> state.copy(shift = Shift.CAPS) to KbEffect.None
        "SYM" -> state.copy(layer = Layer.SYMBOLS, shift = Shift.OFF) to KbEffect.None
        "ABC" -> state.copy(layer = Layer.LETTERS) to KbEffect.None
        "DEL" -> state.copy(composing = state.composing.dropLast(1)) to KbEffect.Delete
        "ENTER" -> state.copy(composing = "") to KbEffect.Enter
        "HIDE" -> state to KbEffect.Hide
        "SWITCH" -> state to KbEffect.SwitchIme
        "SPACE" -> state.copy(composing = "") to KbEffect.Commit(" ")
        else -> {
            val upper = state.shift != Shift.OFF && key.length == 1 && key[0].isLetter()
            val text = if (upper) key.uppercase() else key
            val nextShift = if (state.shift == Shift.ONCE) Shift.OFF else state.shift
            val composing = if (key.length == 1 && (key[0].isLetter() || key[0] == '\''))
                state.composing + text.lowercase() else ""
            state.copy(shift = nextShift, composing = composing) to KbEffect.Commit(text)
        }
    }

    /**
     * Accepting a suggestion replaces the composing word: the view
     * deletes [composing] length then commits the word + a space.
     * Returns (deleteCount, commitText).
     */
    fun acceptSuggestion(state: KbState, word: String): Pair<Int, String> =
        state.composing.length to "$word "

    // Small built-in dictionary: common words only, no network, no
    // learning from typed text (what he types is never stored).
    private val WORDS: List<String> = (
        "the of and a to in is you that it he was for on are as with his they i " +
        "at be this have from or one had by word but not what all were we when " +
        "your can said there use an each which she do how their if will up other " +
        "about out many then them these so some her would make like him into time " +
        "has look two more write go see number no way could people my than first " +
        "water been call who oil its now find long down day did get come made may " +
        "part over new sound take only little work know place year live me back " +
        "give most very after thing our just name good sentence man think say great " +
        "where help through much before line right too mean old any same tell boy " +
        "follow came want show also around form three small set put end does another " +
        "well large must big even such because turn here why ask went men read need " +
        "land different home us move try kind hand picture again change off play spell " +
        "air away animal house point page letter mother answer found study still learn " +
        "should world high every near add food between own below country plant last " +
        "school father keep tree never start city earth eye light thought head under " +
        "story saw left few while along might close something seem next hard open " +
        "example begin life always those both paper together got group often run " +
        "today tomorrow tonight morning please thank thanks yes okay hello omni " +
        "phone call text message open close start stop wait look listen speak"
        ).split(' ').distinct()

    /** Up to [limit] completions for the composing prefix, shortest first. */
    fun completions(prefix: String, limit: Int = 3): List<String> {
        val p = prefix.lowercase()
        if (p.length < 2) return emptyList()
        return WORDS.filter { it.startsWith(p) && it != p }
            .sortedWith(compareBy<String> { it.length }.thenBy { it })
            .take(limit)
    }

    /** Capitalize the first letter when the field is empty / after ". " (auto-cap aid). */
    fun shouldAutoCap(textBeforeCursor: String?): Boolean {
        if (textBeforeCursor.isNullOrEmpty()) return true
        val t = textBeforeCursor.trimEnd()
        return t.isEmpty() || t.endsWith('.') || t.endsWith('!') || t.endsWith('?') ||
            t.endsWith('\n')
    }
}
