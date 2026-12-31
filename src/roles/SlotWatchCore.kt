package com.zachery.omnidevient.roles

/**
 * SLOT-WATCH CORE — pure drift decisions for the six default-app
 * slots (operate slice 2, Zachary 2026-12-15). No Android imports:
 * tests/SlotWatchCoreTest.kt proves every verdict headlessly.
 *
 * Mechanism (backward-first, from his real history): on 2026-12-15
 * Pulse (com.umutk.pulse) flipped HOME to itself at 22:15:05
 * (logcat) after Ringside held it at the 22:07 read, and held
 * ASSISTANT too at the 22:36 rish read. By the 2026-12-16 ~00:00
 * read HOME had moved again (com.ringside.launcher) while
 * ASSISTANT stayed Pulse. Role holders change silently, from
 * inside other apps; nothing in Android notifies the user. The
 * mechanism that exposes truth is RoleManager.getRoleHolders /
 * `cmd role get-role-holders` (package list per role) and
 * Settings.Secure.DEFAULT_INPUT_METHOD for the keyboard, which is
 * not a RoleManager role. Slot-watch polls those reads, compares
 * against the holders Zachary chose, and turns a silent steal
 * into a logged, alerted event. (Inside the app,
 * RoleManager.getRoleHolders is @SystemApi — compile-proven — so
 * the Android side reads each slot by its public route instead;
 * the shell command remains the outside cross-check.)
 *
 * Law encoded here:
 *  - No chosen holder recorded for a slot => UNCHOSEN. The organ
 *    never invents his pick and never alerts on an unchosen slot.
 *  - Unreadable current holder => UNKNOWN, never dressed as drift.
 *  - Flip-back is planned only when (a) drift is real, (b) a
 *    chosen holder exists, and (c) Zachary's per-slot
 *    authorization flag is ON. Default OFF. The plan is a command
 *    string; executing it is the Android side's job, through the
 *    Shizuku gate (add-role-holder is a GATED phrase there).
 *  - Alerts dedupe: same slot stolen by same package re-alerts
 *    only after the cooldown; a new thief alerts immediately.
 */
object SlotWatchCore {

    /** One watched slot. [roleName] null = not a RoleManager role (IME). */
    data class SlotDef(
        val id: String,
        val label: String,
        val roleName: String?,
        /** Settings screen where Zachary changes this slot himself. */
        val settingsAction: String
    )

    val SLOTS: List<SlotDef> = listOf(
        SlotDef("home", "Home app", "android.app.role.HOME",
            "android.settings.HOME_SETTINGS"),
        SlotDef("assistant", "Digital assistant", "android.app.role.ASSISTANT",
            "android.settings.VOICE_INPUT_SETTINGS"),
        SlotDef("ime", "Keyboard", null,
            "android.settings.INPUT_METHOD_SETTINGS"),
        SlotDef("sms", "SMS app", "android.app.role.SMS",
            "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"),
        SlotDef("dialer", "Phone app", "android.app.role.DIALER",
            "android.settings.MANAGE_DEFAULT_APPS_SETTINGS"),
        SlotDef("browser", "Browser app", "android.app.role.BROWSER",
            "android.settings.MANAGE_DEFAULT_APPS_SETTINGS")
    )

    fun slot(id: String): SlotDef = SLOTS.first { it.id == id }

    /** Re-alert same (slot, thief) at most this often. */
    const val REALERT_COOLDOWN_MS: Long = 6L * 60 * 60 * 1000

    enum class Verdict { HELD_AS_CHOSEN, DRIFTED, UNCHOSEN, UNKNOWN }

    data class SlotState(
        val slot: SlotDef,
        /** Zachary's chosen holder: package for roles, component for IME. Null = unchosen. */
        val chosen: String?,
        /** Current holder as read; null = unreadable / none. */
        val actual: String?,
        val verdict: Verdict
    )

    /** Package part of a holder string ("pkg/.Cls" -> "pkg"; "pkg" -> "pkg"). */
    fun packageOf(holder: String): String = holder.substringBefore('/').trim()

    /** Expand "pkg/.Class" to "pkg/pkg.Class" so flattened forms compare equal. */
    fun expandFlattened(flattened: String): String {
        val slash = flattened.indexOf('/')
        if (slash < 0) return flattened.trim()
        val pkg = flattened.substring(0, slash).trim()
        val cls = flattened.substring(slash + 1).trim()
        return if (cls.startsWith(".")) "$pkg/$pkg$cls" else "$pkg/$cls"
    }

    /**
     * True when [actual] is the holder Zachary chose for [slot].
     * Role slots compare by package (getRoleHolders returns
     * packages; a chosen component still matches its package).
     * The IME slot compares by full component when the chosen
     * value names one, else by package.
     */
    fun isChosenHolder(slot: SlotDef, chosen: String, actual: String): Boolean =
        if (slot.id == "ime" && chosen.contains('/')) {
            expandFlattened(chosen).equals(expandFlattened(actual), ignoreCase = true)
        } else {
            packageOf(chosen).equals(packageOf(actual), ignoreCase = true)
        }

    fun verdict(slot: SlotDef, chosen: String?, actual: String?): Verdict = when {
        chosen.isNullOrBlank() -> Verdict.UNCHOSEN
        actual.isNullOrBlank() -> Verdict.UNKNOWN
        isChosenHolder(slot, chosen, actual) -> Verdict.HELD_AS_CHOSEN
        else -> Verdict.DRIFTED
    }

    /** Evaluate all six slots from chosen + current maps (missing key = null). */
    fun evaluate(
        chosen: Map<String, String?>,
        actual: Map<String, String?>
    ): List<SlotState> = SLOTS.map { def ->
        val c = chosen[def.id]?.takeIf { it.isNotBlank() }
        val a = actual[def.id]?.takeIf { it.isNotBlank() }
        SlotState(def, c, a, verdict(def, c, a))
    }

    // ---------- events: what changed since the last check ----------

    sealed class Event {
        abstract val state: SlotState
        /** Slot newly drifted, or thief changed: alert now. */
        data class DriftDetected(override val state: SlotState) : Event()
        /** Same drift as last alert, cooldown elapsed: alert again. */
        data class DriftStillPresent(override val state: SlotState) : Event()
        /** Was drifted, now back to chosen (by anyone's hand). */
        data class DriftCleared(override val state: SlotState) : Event()
    }

    /** Last alerted drift per slot: thief signature + when. Persisted by caller. */
    data class AlertMark(val signature: String, val atMs: Long)

    fun signature(state: SlotState): String =
        "${state.slot.id}|${state.chosen ?: ""}|${state.actual ?: ""}"

    /**
     * Diff current states against the last alert marks. Returns the
     * events to log/alert and the new marks to persist. A drift
     * whose signature matches its mark inside the cooldown produces
     * no event (the steal was already told); a cleared slot drops
     * its mark so a re-steal alerts fresh.
     */
    fun diff(
        states: List<SlotState>,
        marks: Map<String, AlertMark>,
        nowMs: Long,
        cooldownMs: Long = REALERT_COOLDOWN_MS
    ): Pair<List<Event>, Map<String, AlertMark>> {
        val events = mutableListOf<Event>()
        val next = marks.toMutableMap()
        for (s in states) {
            val mark = marks[s.slot.id]
            when (s.verdict) {
                Verdict.DRIFTED -> {
                    val sig = signature(s)
                    when {
                        mark == null || mark.signature != sig -> {
                            events += Event.DriftDetected(s)
                            next[s.slot.id] = AlertMark(sig, nowMs)
                        }
                        nowMs - mark.atMs >= cooldownMs -> {
                            events += Event.DriftStillPresent(s)
                            next[s.slot.id] = AlertMark(sig, nowMs)
                        }
                        else -> Unit // already told, inside cooldown
                    }
                }
                Verdict.HELD_AS_CHOSEN -> {
                    if (mark != null) {
                        events += Event.DriftCleared(s)
                        next.remove(s.slot.id)
                    }
                }
                // UNCHOSEN / UNKNOWN: keep any mark; silence is honest.
                else -> Unit
            }
        }
        return events to next
    }

    // ---------- flip-back planning (never execution) ----------

    sealed class FlipBackPlan {
        data class Ready(val slot: SlotDef, val command: String) : FlipBackPlan()
        data class Refused(val slot: SlotDef, val reason: String) : FlipBackPlan()
    }

    /**
     * The exact shell line that restores the chosen holder, or a
     * refusal naming why not. Role slots: `cmd role
     * add-role-holder` (shell uid via Shizuku; exclusive roles
     * replace the current holder). IME: `ime enable` + `ime set`
     * on the chosen component (package-only chosen cannot name a
     * keyboard service, so it refuses rather than guessing).
     */
    fun planFlipBack(state: SlotState, authorized: Boolean): FlipBackPlan {
        val def = state.slot
        if (state.verdict != Verdict.DRIFTED)
            return FlipBackPlan.Refused(def, "no drift on ${def.id} (${state.verdict}); nothing to flip back")
        val chosen = state.chosen
            ?: return FlipBackPlan.Refused(def, "no chosen holder recorded for ${def.id}")
        if (!authorized)
            return FlipBackPlan.Refused(def,
                "flip-back authorization flag is OFF for ${def.id}; alert only, Zachary's tap decides")
        return if (def.roleName != null) {
            FlipBackPlan.Ready(def,
                "cmd role add-role-holder --user 0 ${def.roleName} ${packageOf(chosen)}")
        } else {
            if (!chosen.contains('/'))
                FlipBackPlan.Refused(def,
                    "chosen keyboard '$chosen' names no service component; cannot ime set a package")
            else FlipBackPlan.Ready(def,
                "ime enable ${expandFlattened(chosen)}; ime set ${expandFlattened(chosen)}")
        }
    }

    // ---------- parsing / persistence shapes ----------

    /**
     * Parse `cmd role get-role-holders` output: one package per
     * line, empty output = no holder. Returns the first holder
     * (exclusive roles have at most one; if several, first wins
     * and the caller can log the raw text).
     */
    fun parseRoleHolders(output: String?): String? =
        output?.lines()?.map { it.trim() }?.firstOrNull { it.isNotEmpty() }

    /** Serialize chosen map as "slot=holder" lines (prefs-safe). */
    fun encodeChosen(chosen: Map<String, String?>): String =
        SLOTS.mapNotNull { def ->
            chosen[def.id]?.takeIf { it.isNotBlank() }?.let { "${def.id}=$it" }
        }.joinToString("\n")

    fun decodeChosen(raw: String?): Map<String, String?> {
        if (raw.isNullOrBlank()) return emptyMap()
        val known = SLOTS.map { it.id }.toSet()
        return raw.lines().mapNotNull { line ->
            val eq = line.indexOf('=')
            if (eq <= 0) null else {
                val id = line.substring(0, eq).trim()
                val holder = line.substring(eq + 1).trim()
                if (id in known && holder.isNotEmpty()) id to holder else null
            }
        }.toMap()
    }

    /** Alert words: who stole what from whom, and the two ways back. */
    fun alertTitle(state: SlotState): String =
        "${state.slot.label} slot changed hands"

    fun alertBody(state: SlotState, flipBackAuthorized: Boolean): String {
        val tail = if (flipBackAuthorized)
            "Flip-back is authorized for this slot; Omni will restore it and log the result."
        else
            "Flip-back is not authorized; your tap in Settings (or authorizing flip-back) decides."
        return "${state.slot.label} is now held by ${state.actual ?: "nobody readable"}, " +
            "not your chosen ${state.chosen ?: "(none recorded)"}. $tail"
    }
}
