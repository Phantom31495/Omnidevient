package com.zachery.omnidevient.toolbox

/**
 * EXTRA SETTINGS CORE — Toolbox insides slice 2 (2026-12-15/16,
 * Zachary's doctrine: reverse-engineer the mechanism, synthesize
 * fresh house code behaving identically, parity-proven; design
 * resemblance is a miss). Built on the Private DNS core (slice 1):
 * same stage → explain → Apply → read-the-phone-back discipline,
 * chosen-vs-actual mismatches surfaced, never a bare "done".
 *
 * Mechanism extraction (rundown §1, live read 2026-12-15
 * 22:39–22:43 CST + TOOLBOX-INSIDES-PLAN §2 [RECORD UI /
 * PLATFORM mechanism; no Toolbox decompile used]):
 *  - Animation speed: window/transition/animator scales, each
 *    slider + numeric + presets Off/0.5×/1×/1.5×/2×, "On the
 *    phone" readback, Apply / Reset to 1× / Check again; nothing
 *    changes until Apply. Platform: Settings.Global
 *    window_animation_scale / transition_animation_scale /
 *    animator_duration_scale (uid 2000 shell lane).
 *  - Doze & power governor: deep/light state readback, phase
 *    Active→Inactive→Idle pending→Idle deep→Maintenance; timing
 *    presets Phone's own / Balanced (light 2 min, deep 15 min,
 *    wakes every 2–12 h for 5–10 min) / Aggressive (light 1 min,
 *    deep 5 min, wakes every 4–24 h for 2–5 min); individual
 *    controls with phone-value readback; Apply disabled until
 *    something changes; Test Doze now = force deep / step / wake /
 *    simulate motion. Platform: `dumpsys deviceidle get deep|light`,
 *    `settings put global device_idle_constants <k=v,…>`,
 *    `dumpsys deviceidle force-idle|step|unforce|simulate motion`.
 *  - Governor: choices walt (phone's own)/conservative/powersave/
 *    performance/schedutil, write Needs Root mode (writes every
 *    cluster; restart restores phone's own); readouts battery
 *    saver/adaptive battery/CPU governor `walt`, 4 clusters.
 *    Power profiles Performance/Balanced/Battery saver with the
 *    honest mismatch line "You chose Performance; the phone
 *    reports Balanced." Platform: /sys cpufreq scaling_governor
 *    reads; write is uid 0 — locked, exact-UID explanation.
 *
 * Pure logic, no Android imports (PrivateDnsCore pattern): parsing,
 * validation, ordered write plans, preset constant encoding,
 * chosen-vs-actual verdicts, cluster dedupe, summary chips and the
 * staged-dirty Apply gate are decided here and headless-tested
 * (tests/ExtraSettingsCoreTest.kt). The adapter (ExtraSettings.kt)
 * only runs the shell lane. No third-party code copied; preset
 * timings are the rundown's observed values, encoded into AOSP
 * device_idle_constants keys (house encoding — device proof owed,
 * host grade caps at PARTIAL).
 */
object ExtraSettingsCore {

    // ---------- shared plan/verdict shapes (slice-1 discipline) ----------

    data class SettingWrite(val key: String, val value: String)

    /**
     * [deleteKey] = Apply removes [deleteNamespaceKey] instead of
     * writing (Doze "Phone's own" = no constants override at all).
     * [refusal] non-null = zero writes, reason named.
     */
    data class Plan(
        val writes: List<SettingWrite>,
        val alreadyThere: Boolean,
        val refusal: String?,
        val deleteKey: Boolean = false
    )

    data class Verdict(val match: Boolean, val line: String)

    // ---------- animation scales ----------

    const val KEY_WINDOW_ANIM = "window_animation_scale"
    const val KEY_TRANSITION_ANIM = "transition_animation_scale"
    const val KEY_ANIMATOR = "animator_duration_scale"
    const val ANIM_MAX = 10.0
    val ANIM_PRESETS: List<Double> = listOf(0.0, 0.5, 1.0, 1.5, 2.0)

    /**
     * A null scale = the phone holds something unreadable — kept
     * honest, never guessed as 1×. [explicit] false = unset, the
     * Android default 1× is in force, not a choice Zachary made.
     */
    data class AnimScales(
        val window: Double?,
        val transition: Double?,
        val animator: Double?,
        val explicit: Boolean
    )

    val ANIM_RESET = AnimScales(1.0, 1.0, 1.0, explicit = true)

    private fun parseScale(raw: String?): Pair<Double?, Boolean> {
        val v = raw?.trim()
        if (v.isNullOrEmpty() || v == "null") return 1.0 to false
        val parsed = v.toDoubleOrNull()
        return if (parsed != null && parsed.isFinite()) parsed to true
        else null to true
    }

    fun parseAnim(windowRaw: String?, transitionRaw: String?, animatorRaw: String?): AnimScales {
        val (w, we) = parseScale(windowRaw)
        val (t, te) = parseScale(transitionRaw)
        val (a, ae) = parseScale(animatorRaw)
        return AnimScales(w, t, a, explicit = we || te || ae)
    }

    /** Canonical settings text: 0.5 stays "0.5", 1.0 stays "1.0". */
    fun formatScale(value: Double): String =
        if (value == value.toLong().toDouble()) "${value.toLong()}.0"
        else value.toString().trimEnd('0').trimEnd('.')

    fun describeScale(value: Double?): String = when {
        value == null -> "unreadable"
        value == 0.0 -> "Off"
        else -> "${formatScale(value).removeSuffix(".0")}×"
    }

    fun describeAnim(scales: AnimScales): String {
        val parts = listOf(scales.window, scales.transition, scales.animator)
        return if (parts.distinct().size == 1) describeScale(parts[0])
        else parts.joinToString(" · ") { describeScale(it) }
    }

    data class ScaleValidation(val ok: Boolean, val value: Double?, val error: String)

    /**
     * Refuse before any write: a scale is a plain finite number in
     * [0, ANIM_MAX]. Negative/NaN/metacharacter input never reaches
     * the shell lane (the value is interpolated into a command).
     */
    fun validateScale(raw: String): ScaleValidation {
        val v = raw.trim()
        if (v.isEmpty()) return ScaleValidation(false, null, "scale is empty")
        if (!v.all { it.isDigit() || it == '.' || it == '-' })
            return ScaleValidation(false, null, "scale must be a plain number like 0.5")
        val parsed = v.toDoubleOrNull()
            ?: return ScaleValidation(false, null, "'$v' is not a number")
        if (!parsed.isFinite()) return ScaleValidation(false, null, "scale must be finite")
        if (parsed < 0.0) return ScaleValidation(false, null, "scale cannot be negative")
        if (parsed > ANIM_MAX)
            return ScaleValidation(false, null,
                "scale $v is beyond the sane maximum ${formatScale(ANIM_MAX)}×")
        return ScaleValidation(true, parsed, "")
    }

    private fun scaleEq(a: Double?, b: Double?): Boolean =
        a != null && b != null && kotlin.math.abs(a - b) < 1e-9

    fun isDirty(current: AnimScales, staged: AnimScales): Boolean =
        !(scaleEq(current.window, staged.window) &&
            scaleEq(current.transition, staged.transition) &&
            scaleEq(current.animator, staged.animator))

    /**
     * Only the scales that changed are written, in window →
     * transition → animator order; an invalid staged scale refuses
     * the whole plan with zero writes (no half-applied card).
     */
    fun planAnim(current: AnimScales, staged: AnimScales): Plan {
        val stagedParts = listOf(
            KEY_WINDOW_ANIM to staged.window,
            KEY_TRANSITION_ANIM to staged.transition,
            KEY_ANIMATOR to staged.animator
        )
        for ((key, value) in stagedParts) {
            if (value == null || !value.isFinite() || value < 0.0 || value > ANIM_MAX)
                return Plan(emptyList(), false,
                    "REFUSED: staged $key=${value ?: "unreadable"} is not a valid " +
                        "scale 0–${formatScale(ANIM_MAX)}× — nothing was written")
        }
        val currentParts = listOf(current.window, current.transition, current.animator)
        val writes = stagedParts.mapIndexedNotNull { i, (key, value) ->
            if (scaleEq(currentParts[i], value)) null
            else SettingWrite(key, formatScale(value!!))
        }
        return Plan(writes, alreadyThere = writes.isEmpty(), refusal = null)
    }

    fun verifyAnim(chosen: AnimScales, readback: AnimScales): Verdict {
        val match = !isDirty(chosen, readback)
        val line = if (match)
            "Animations ${describeAnim(readback)} — read back from the phone."
        else
            "You chose ${describeAnim(chosen)}; the phone reports ${describeAnim(readback)}."
        return Verdict(match, line)
    }

    // ---------- doze state + constants ----------

    const val KEY_DOZE_CONSTANTS = "device_idle_constants"

    /** Null = unreadable (broker down / empty dump), never guessed. */
    data class DozeState(val deep: String?, val light: String?)

    private fun cleanState(raw: String?): String? {
        val v = raw?.trim()?.uppercase()
        return if (v.isNullOrEmpty() || v == "NULL") null else v
    }

    fun parseDozeState(deepRaw: String?, lightRaw: String?): DozeState =
        DozeState(cleanState(deepRaw), cleanState(lightRaw))

    fun describeDoze(state: DozeState): String = when {
        state.deep == null && state.light == null -> "Doze state unreadable"
        state.deep == "ACTIVE" && state.light == "ACTIVE" -> "Active"
        else -> "Deep ${state.deep ?: "unreadable"} · Light ${state.light ?: "unreadable"}"
    }

    enum class DozePreset(val label: String) {
        PHONES_OWN("Phone's own"),
        BALANCED("Balanced"),
        AGGRESSIVE("Aggressive")
    }

    /**
     * Preset timings from the rundown, encoded into AOSP
     * device_idle_constants keys (milliseconds):
     *  - light_after_inactive_to: light-Doze delay after screen off
     *  - inactive_to: deep-Doze delay
     *  - light_idle_to / light_max_idle_to: light wake-up interval
     *    band (phone holds 5–15 min)
     *  - max_idle_to: deep wake-up ceiling (Balanced 12 h,
     *    Aggressive 24 h; deep wakes grow toward it)
     *  - min/max_deep_maintenance_time: maintenance window
     *    (Balanced 5–10 min, Aggressive 2–5 min)
     * Phone's own = no override: the key is deleted, Android's
     * built-in constants rule. House encoding of observed preset
     * behavior — on-device proof owed before any EXACT claim.
     */
    fun dozePresetConstants(preset: DozePreset): Map<String, Long> = when (preset) {
        DozePreset.PHONES_OWN -> emptyMap()
        DozePreset.BALANCED -> linkedMapOf(
            "light_after_inactive_to" to 120_000L,
            "inactive_to" to 900_000L,
            "light_idle_to" to 300_000L,
            "light_max_idle_to" to 900_000L,
            "max_idle_to" to 43_200_000L,
            "min_deep_maintenance_time" to 300_000L,
            "max_deep_maintenance_time" to 600_000L
        )
        DozePreset.AGGRESSIVE -> linkedMapOf(
            "light_after_inactive_to" to 60_000L,
            "inactive_to" to 300_000L,
            "light_idle_to" to 300_000L,
            "light_max_idle_to" to 900_000L,
            "max_idle_to" to 86_400_000L,
            "min_deep_maintenance_time" to 120_000L,
            "max_deep_maintenance_time" to 300_000L
        )
    }

    /** Parse the k=v csv; garbage entries skipped, good ones kept. */
    fun parseDozeConstants(raw: String?): Map<String, Long> {
        val v = raw?.trim()
        if (v.isNullOrEmpty() || v == "null") return emptyMap()
        val out = linkedMapOf<String, Long>()
        for (entry in v.split(',')) {
            val eq = entry.indexOf('=')
            if (eq <= 0) continue
            val key = entry.substring(0, eq).trim()
            val value = entry.substring(eq + 1).trim().toLongOrNull() ?: continue
            if (key.all { it.isLetterOrDigit() || it == '_' }) out[key] = value
        }
        return out
    }

    fun formatDozeConstants(constants: Map<String, Long>): String =
        constants.entries.sortedBy { it.key }
            .joinToString(",") { "${it.key}=${it.value}" }

    private fun validateConstants(constants: Map<String, Long>): String? {
        for ((key, value) in constants) {
            if (!key.all { it.isLetterOrDigit() || it == '_' })
                return "constant name '$key' has characters outside letters/digits/underscore"
            if (value < 0) return "constant $key cannot be negative ($value)"
        }
        val pairs = listOf(
            "min_deep_maintenance_time" to "max_deep_maintenance_time",
            "min_light_maintenance_time" to "max_light_maintenance_time",
            "light_idle_to" to "light_max_idle_to"
        )
        for ((minKey, maxKey) in pairs) {
            val min = constants[minKey]; val max = constants[maxKey]
            if (min != null && max != null && min > max)
                return "$minKey ($min) is greater than $maxKey ($max)"
        }
        return null
    }

    /**
     * Merge staged constants over what the phone holds — unknown
     * keys (Samsung's, another tool's) are preserved, never
     * clobbered by a preset. Empty staged set = Phone's own =
     * delete the key entirely.
     */
    fun planDozeCustom(currentRaw: String?, staged: Map<String, Long>): Plan {
        validateConstants(staged)?.let {
            return Plan(emptyList(), false, "REFUSED: $it — nothing was written")
        }
        val current = parseDozeConstants(currentRaw)
        if (staged.isEmpty()) {
            return if (current.isEmpty()) Plan(emptyList(), true, null)
            else Plan(emptyList(), false, null, deleteKey = true)
        }
        val merged = current + staged
        if (merged == current) return Plan(emptyList(), true, null)
        return Plan(
            listOf(SettingWrite(KEY_DOZE_CONSTANTS, formatDozeConstants(merged))),
            alreadyThere = false, refusal = null
        )
    }

    fun planDozeConstants(currentRaw: String?, preset: DozePreset): Plan =
        planDozeCustom(currentRaw, dozePresetConstants(preset))

    /** Which preset the readback constants amount to; null = custom. */
    fun detectDozePreset(raw: String?): DozePreset? {
        val current = parseDozeConstants(raw)
        if (current.isEmpty()) return DozePreset.PHONES_OWN
        for (preset in listOf(DozePreset.BALANCED, DozePreset.AGGRESSIVE)) {
            val wanted = dozePresetConstants(preset)
            if (wanted.all { (k, v) -> current[k] == v }) return preset
        }
        return null
    }

    fun isDirtyDoze(currentRaw: String?, staged: DozePreset): Boolean =
        detectDozePreset(currentRaw) != staged ||
            planDozeConstants(currentRaw, staged).let { !it.alreadyThere && it.refusal == null }

    fun verifyDozeConstants(chosen: DozePreset, readbackRaw: String?): Verdict {
        val detected = detectDozePreset(readbackRaw)
        val match = detected == chosen
        val actual = detected?.label ?: "custom constants"
        val line = if (match)
            "Doze timing is ${chosen.label} — read back from the phone."
        else
            "You chose ${chosen.label}; the phone reports $actual."
        return Verdict(match, line)
    }

    // ---------- doze test actions ----------

    enum class DozeAction(val label: String) {
        FORCE_DEEP("Force deep Doze"),
        STEP("Step to next phase"),
        WAKE("Wake device"),
        SIMULATE_MOTION("Simulate motion")
    }

    fun dozeActionCommand(action: DozeAction): String = when (action) {
        DozeAction.FORCE_DEEP -> "dumpsys deviceidle force-idle"
        DozeAction.STEP -> "dumpsys deviceidle step"
        DozeAction.WAKE -> "dumpsys deviceidle unforce"
        DozeAction.SIMULATE_MOTION -> "dumpsys deviceidle simulate motion"
    }

    // ---------- governor + power profile: chosen-vs-reported ----------

    data class CpuGovernor(
        val cpu: Int,
        val governor: String,
        val minKhz: Long,
        val maxKhz: Long
    )

    /** Rundown choices; walt is this phone's own. */
    val GOVERNOR_CHOICES: List<String> =
        listOf("walt", "conservative", "powersave", "performance", "schedutil")

    /** One row per distinct (governor, freq band) — the clusters. */
    fun governorClusters(cpus: List<CpuGovernor>): List<CpuGovernor> =
        cpus.distinctBy { Triple(it.governor, it.minKhz, it.maxKhz) }
            .sortedBy { it.cpu }

    fun reportedGovernor(cpus: List<CpuGovernor>): String {
        val governors = cpus.map { it.governor }.distinct()
        return when {
            governors.isEmpty() -> "not reported"
            governors.size == 1 -> governors[0]
            else -> "mixed (${governors.joinToString(", ")})"
        }
    }

    /**
     * Governor write is root (uid 0) — Toolbox locks it the same
     * way on this phone. The plan refuses with the exact UID and
     * zero writes; the choice is still recorded for the
     * chosen-vs-reported line, never silently dropped.
     */
    fun planGovernor(chosen: String, cpus: List<CpuGovernor>): Plan {
        if (chosen !in GOVERNOR_CHOICES)
            return Plan(emptyList(), false,
                "REFUSED: '$chosen' is not a governor choice " +
                    "(${GOVERNOR_CHOICES.joinToString(", ")}) — nothing was written")
        if (reportedGovernor(cpus) == chosen)
            return Plan(emptyList(), true, null)
        return Plan(emptyList(), false,
            "LOCKED: governor write needs Root mode (uid 0) — it writes " +
                "every cluster's scaling_governor; the shell lane (uid 2000) " +
                "cannot. Nothing was written; a restart would restore the " +
                "phone's own governor anyway.")
    }

    fun governorVerdict(chosen: String, cpus: List<CpuGovernor>): Verdict {
        val reported = reportedGovernor(cpus)
        val match = reported == chosen
        val line = if (match)
            "CPU governor is $reported — read back from the phone."
        else
            "You chose $chosen; the phone reports $reported."
        return Verdict(match, line)
    }

    val POWER_PROFILES: List<String> = listOf("Performance", "Balanced", "Battery saver")

    fun profileVerdict(chosen: String, reported: String?): Verdict {
        val actual = reported?.trim()?.ifEmpty { null }
        val match = actual != null && actual.equals(chosen, ignoreCase = true)
        val line = when {
            match -> "Power profile is $actual — read back from the phone."
            actual == null -> "You chose $chosen; the phone reports not reported."
            else -> "You chose $chosen; the phone reports $actual."
        }
        return Verdict(match, line)
    }

    // ---------- card model: summary chips ----------

    /**
     * Entry chips in the rundown's shape (Private DNS Off ·
     * Animations 1× · Doze Active), computed from readback state
     * only — the card face renders these, it never invents them.
     */
    fun summaryChips(
        dns: PrivateDnsCore.State,
        anim: AnimScales,
        doze: DozeState
    ): List<String> = listOf(
        "Private DNS ${PrivateDnsCore.describe(dns)}",
        "Animations ${describeAnim(anim)}",
        "Doze ${describeDoze(doze)}"
    )
}
