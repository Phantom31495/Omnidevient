import com.zachery.omnidevient.toolbox.ExtraSettingsCore
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.AnimScales
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.DozePreset
import com.zachery.omnidevient.toolbox.PrivateDnsCore

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    // ---- animation scales: parse what the phone holds ----
    val one = ExtraSettingsCore.parseAnim("1.0", "1.0", "1.0")
    check("anim 1x parses explicit", one.window == 1.0 && one.explicit)
    check("anim unset is Android default 1x, marked not explicit",
        ExtraSettingsCore.parseAnim(null, "null", "").let {
            it.window == 1.0 && it.transition == 1.0 && it.animator == 1.0 && !it.explicit
        })
    check("anim garbage kept honest as unreadable, never guessed",
        ExtraSettingsCore.parseAnim("fast", "1.0", "1.0").window == null)
    check("anim describe uniform", ExtraSettingsCore.describeAnim(one) == "1×")
    check("anim describe mixed shows all three",
        ExtraSettingsCore.describeAnim(AnimScales(0.5, 1.0, 0.0, true)) == "0.5× · 1× · Off")
    check("anim presets are Off/0.5/1/1.5/2",
        ExtraSettingsCore.ANIM_PRESETS == listOf(0.0, 0.5, 1.0, 1.5, 2.0))

    // ---- animation validation: refuse before any write ----
    check("anim scale valid normalized",
        ExtraSettingsCore.validateScale(" 0.50 ").let { it.ok && it.value == 0.5 })
    check("anim negative refused", !ExtraSettingsCore.validateScale("-1").ok)
    check("anim NaN refused", !ExtraSettingsCore.validateScale("NaN").ok)
    check("anim shell metacharacters refused",
        !ExtraSettingsCore.validateScale("1;reboot").ok)
    check("anim absurd scale refused with reason",
        ExtraSettingsCore.validateScale("100").let { !it.ok && it.error.isNotEmpty() })

    // ---- animation plan: stage -> only changed writes -> readback ----
    val half = AnimScales(0.5, 0.5, 0.5, true)
    val animPlan = ExtraSettingsCore.planAnim(one, half)
    check("anim plan writes all three changed scales in order",
        animPlan.writes.map { it.key } == listOf(
            "window_animation_scale", "transition_animation_scale",
            "animator_duration_scale") && animPlan.writes.all { it.value == "0.5" })
    check("anim plan already-there is a no-op",
        ExtraSettingsCore.planAnim(one, AnimScales(1.0, 1.0, 1.0, true))
            .let { it.alreadyThere && it.writes.isEmpty() })
    check("anim plan writes only the scale that changed",
        ExtraSettingsCore.planAnim(one, AnimScales(1.0, 0.5, 1.0, true))
            .writes.map { it.key } == listOf("transition_animation_scale"))
    check("anim invalid staged scale refused, zero writes",
        ExtraSettingsCore.planAnim(one, AnimScales(-1.0, 1.0, 1.0, true))
            .let { it.refusal != null && it.writes.isEmpty() })
    check("anim reset plan restores 1x",
        ExtraSettingsCore.planAnim(half, ExtraSettingsCore.ANIM_RESET)
            .writes.all { it.value == "1.0" })
    check("anim verify match reads back chosen",
        ExtraSettingsCore.verifyAnim(half, half).match)
    check("anim verify mismatch is chosen-vs-actual, never bare done",
        ExtraSettingsCore.verifyAnim(half, one).let {
            !it.match && it.line.contains("You chose") && it.line.contains("phone reports")
        })

    // ---- doze state: deep/light readback ----
    val active = ExtraSettingsCore.parseDozeState("ACTIVE", "ACTIVE")
    check("doze ACTIVE/ACTIVE parses", active.deep == "ACTIVE" && active.light == "ACTIVE")
    check("doze describe active", ExtraSettingsCore.describeDoze(active) == "Active")
    check("doze describe forced idle named",
        ExtraSettingsCore.describeDoze(
            ExtraSettingsCore.parseDozeState("IDLE", "IDLE")).contains("IDLE"))
    check("doze unreadable state kept honest",
        ExtraSettingsCore.parseDozeState("", null).deep == null)

    // ---- doze constants: parse, merge, never clobber unknown keys ----
    val parsed = ExtraSettingsCore.parseDozeConstants(
        "inactive_to=3600000,light_after_inactive_to=300000,custom_key=42")
    check("doze constants parse k=v csv",
        parsed["inactive_to"] == 3600000L && parsed["custom_key"] == 42L)
    check("doze constants unset is empty (phone's own)",
        ExtraSettingsCore.parseDozeConstants(null).isEmpty() &&
            ExtraSettingsCore.parseDozeConstants("null").isEmpty())
    check("doze constants garbage entries skipped, good kept",
        ExtraSettingsCore.parseDozeConstants("junk,inactive_to=1000,x=abc")
            == mapOf("inactive_to" to 1000L))

    val balanced = ExtraSettingsCore.dozePresetConstants(DozePreset.BALANCED)
    check("doze Balanced preset encodes rundown timing (light 2m, deep 15m)",
        balanced["light_after_inactive_to"] == 120_000L &&
            balanced["inactive_to"] == 900_000L)
    val aggressive = ExtraSettingsCore.dozePresetConstants(DozePreset.AGGRESSIVE)
    check("doze Aggressive preset encodes rundown timing (light 1m, deep 5m)",
        aggressive["light_after_inactive_to"] == 60_000L &&
            aggressive["inactive_to"] == 300_000L)
    check("doze Phone's own preset is no constants (delete the key)",
        ExtraSettingsCore.dozePresetConstants(DozePreset.PHONES_OWN).isEmpty())

    val dozePlan = ExtraSettingsCore.planDozeConstants(
        "custom_key=42", DozePreset.BALANCED)
    check("doze plan merges preset over current, unknown keys preserved",
        dozePlan.writes.size == 1 && dozePlan.writes[0].key == "device_idle_constants" &&
            dozePlan.writes[0].value.contains("custom_key=42") &&
            dozePlan.writes[0].value.contains("inactive_to=900000"))
    check("doze plan Phone's own deletes the constants key",
        ExtraSettingsCore.planDozeConstants("inactive_to=900000", DozePreset.PHONES_OWN)
            .let { it.deleteKey && it.writes.isEmpty() })
    check("doze plan already phone's own is a no-op",
        ExtraSettingsCore.planDozeConstants(null, DozePreset.PHONES_OWN).alreadyThere)
    check("doze invalid constants refused, zero writes",
        ExtraSettingsCore.planDozeCustom("inactive_to=900000",
            mapOf("inactive_to" to -5L))
            .let { it.refusal != null && it.writes.isEmpty() })
    check("doze maintenance min>max refused",
        ExtraSettingsCore.planDozeCustom(null, mapOf(
            "min_deep_maintenance_time" to 600_000L,
            "max_deep_maintenance_time" to 300_000L)).refusal != null)
    check("doze verify match on readback constants",
        ExtraSettingsCore.verifyDozeConstants(DozePreset.BALANCED,
            dozePlan.writes[0].value).match)
    check("doze verify mismatch chosen-vs-actual",
        ExtraSettingsCore.verifyDozeConstants(DozePreset.AGGRESSIVE, null).let {
            !it.match && it.line.contains("You chose") && it.line.contains("phone reports")
        })
    check("doze preset detection from readback",
        ExtraSettingsCore.detectDozePreset(dozePlan.writes[0].value) == DozePreset.BALANCED &&
            ExtraSettingsCore.detectDozePreset(null) == DozePreset.PHONES_OWN &&
            ExtraSettingsCore.detectDozePreset("inactive_to=123") == null)

    // ---- doze test actions: exact commands, readback after ----
    check("doze force-idle command exact",
        ExtraSettingsCore.dozeActionCommand(
            ExtraSettingsCore.DozeAction.FORCE_DEEP) == "dumpsys deviceidle force-idle")
    check("doze step/unforce/motion commands exact",
        ExtraSettingsCore.dozeActionCommand(ExtraSettingsCore.DozeAction.STEP) ==
            "dumpsys deviceidle step" &&
            ExtraSettingsCore.dozeActionCommand(ExtraSettingsCore.DozeAction.WAKE) ==
                "dumpsys deviceidle unforce" &&
            ExtraSettingsCore.dozeActionCommand(
                ExtraSettingsCore.DozeAction.SIMULATE_MOTION) ==
                "dumpsys deviceidle simulate motion")

    // ---- governor: clusters, choices, chosen-vs-reported, root lock ----
    val cpus = listOf(
        ExtraSettingsCore.CpuGovernor(0, "walt", 500_000, 1_900_000),
        ExtraSettingsCore.CpuGovernor(1, "walt", 500_000, 1_900_000),
        ExtraSettingsCore.CpuGovernor(4, "walt", 700_000, 2_600_000),
        ExtraSettingsCore.CpuGovernor(7, "walt", 900_000, 3_200_000)
    )
    val clusters = ExtraSettingsCore.governorClusters(cpus)
    check("governor clusters dedupe identical cpu rows", clusters.size == 3)
    check("governor reported is the uniform governor",
        ExtraSettingsCore.reportedGovernor(cpus) == "walt")
    check("governor mixed governors reported as mixed, never one name",
        ExtraSettingsCore.reportedGovernor(
            cpus + ExtraSettingsCore.CpuGovernor(8, "powersave", 500_000, 1_000_000))
            .contains("mixed"))
    check("governor choices are phone's own + rundown list",
        ExtraSettingsCore.GOVERNOR_CHOICES ==
            listOf("walt", "conservative", "powersave", "performance", "schedutil"))
    check("governor write plan refuses locked: needs root uid 0, zero writes",
        ExtraSettingsCore.planGovernor("performance", cpus).let {
            it.refusal != null && it.refusal.contains("uid 0") && it.writes.isEmpty()
        })
    check("governor unknown choice refused by name",
        ExtraSettingsCore.planGovernor("turbo-boost", cpus).refusal
            ?.contains("turbo-boost") == true)
    check("governor chosen-vs-reported line (Toolbox honesty shape)",
        ExtraSettingsCore.governorVerdict("performance", cpus).let {
            !it.match && it.line == "You chose performance; the phone reports walt."
        })
    check("governor choosing reported governor matches",
        ExtraSettingsCore.governorVerdict("walt", cpus).match)

    // ---- power profile: chosen-vs-reported ----
    check("power profile mismatch line verbatim shape",
        ExtraSettingsCore.profileVerdict("Performance", "Balanced").let {
            !it.match &&
                it.line == "You chose Performance; the phone reports Balanced."
        })
    check("power profile match", ExtraSettingsCore.profileVerdict("Balanced", "Balanced").match)
    check("power profile unreported kept honest",
        ExtraSettingsCore.profileVerdict("Performance", null).line.contains("not reported"))

    // ---- card model: summary chips + staged dirty gate ----
    val chips = ExtraSettingsCore.summaryChips(
        PrivateDnsCore.parseState("off", null), one, active)
    check("summary chips mirror rundown entry chips",
        chips == listOf("Private DNS Off", "Animations 1×", "Doze Active"))
    check("staged change enables Apply, unchanged disables it",
        ExtraSettingsCore.isDirty(one, half) && !ExtraSettingsCore.isDirty(one, one))
    check("staged doze preset dirty gate",
        ExtraSettingsCore.isDirtyDoze(null, DozePreset.BALANCED) &&
            !ExtraSettingsCore.isDirtyDoze(null, DozePreset.PHONES_OWN))

    println("ExtraSettingsCoreTest: ALL PASS")
}
