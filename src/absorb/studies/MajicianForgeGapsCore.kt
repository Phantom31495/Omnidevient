package com.zachery.omnidevient.absorb.studies
// Majician catalog gaps (proprietary debug build: mechanism/catalog shape
// only). Forge/TweakRegistry already carry catalog+readback+revert rows;
// here: full 22-tweak spec with validation/readback/revert per tweak,
// carrier compound-write plan, hollow-city detection + real-injection
// requirement, tri-state status. Datasets (82 carriers/39 cities) live in
// decompile tree, not study text — schema+validators only, no invented rows.
object MajicianForgeGapsCore {
    enum class Category { DEVICE_IDENTITY, BATTERY, ANIMATIONS, DISPLAY, LOCATION_CARRIER, SYSTEM }
    data class TweakSpec(val id: String, val category: Category, val template: String,
                         val readback: String?, val revert: String?, val validator: String)
    // Templates use %s slot as in mechanism record; house execution must
    // validate + quote, never raw String.format into sh -c.
    val CATALOG: List<TweakSpec> = listOf(
        TweakSpec("device_name", Category.DEVICE_IDENTITY, "settings put global device_name %s",
            "settings get global device_name", null, "name"),
        TweakSpec("bluetooth_name", Category.DEVICE_IDENTITY, "settings put secure bluetooth_name %s",
            "settings get secure bluetooth_name", null, "name"),
        TweakSpec("net_hostname", Category.DEVICE_IDENTITY, "settings put global net_hostname %s",
            "settings get global net_hostname", null, "hostname"),
        TweakSpec("battery_level", Category.BATTERY, "dumpsys battery set level %s",
            "dumpsys battery", "dumpsys battery reset", "battery-0-100"),
        TweakSpec("battery_plugged", Category.BATTERY, "dumpsys battery set plugged %s",
            "dumpsys battery", "dumpsys battery reset", "plugged-enum"),
        TweakSpec("battery_reset", Category.BATTERY, "dumpsys battery reset",
            "dumpsys battery", null, "none"),
        TweakSpec("window_animation_scale", Category.ANIMATIONS,
            "settings put global window_animation_scale %s",
            "settings get global window_animation_scale", "settings put global window_animation_scale 1", "scale-0-2"),
        TweakSpec("transition_animation_scale", Category.ANIMATIONS,
            "settings put global transition_animation_scale %s",
            "settings get global transition_animation_scale", "settings put global transition_animation_scale 1", "scale-0-2"),
        TweakSpec("animator_duration_scale", Category.ANIMATIONS,
            "settings put global animator_duration_scale %s",
            "settings get global animator_duration_scale", "settings put global animator_duration_scale 1", "scale-0-2"),
        TweakSpec("wm_density", Category.DISPLAY, "wm density %s", "wm density", "wm density reset", "density-120-960"),
        TweakSpec("wm_density_reset", Category.DISPLAY, "wm density reset", "wm density", null, "none"),
        TweakSpec("wm_size", Category.DISPLAY, "wm size %s", "wm size", "wm size reset", "resolution-WxH"),
        TweakSpec("wm_size_reset", Category.DISPLAY, "wm size reset", "wm size", null, "none"),
        TweakSpec("font_scale", Category.DISPLAY, "settings put system font_scale %s",
            "settings get system font_scale", "settings put system font_scale 1", "font-0.5-2.5"),
        TweakSpec("carrier_picker", Category.LOCATION_CARRIER, "compound:carrier-4-keys",
            "settings get global gsm_sim_operator_numeric", null, "mcc-mnc"),
        TweakSpec("city_picker", Category.LOCATION_CARRIER, "settings put secure mock_location %s",
            "settings get secure mock_location", "settings put secure mock_location 0", "bool-01"),
        TweakSpec("mock_location", Category.LOCATION_CARRIER, "settings put secure mock_location %s",
            "settings get secure mock_location", "settings put secure mock_location 0", "bool-01"),
        TweakSpec("night_mode", Category.SYSTEM, "cmd uimode night %s", "cmd uimode night", null, "night-enum"),
        TweakSpec("immersive_policy", Category.SYSTEM, "settings put global policy_control %s",
            "settings get global policy_control", "settings put global policy_control null", "policy"),
        TweakSpec("force_idle", Category.SYSTEM, "dumpsys deviceidle force-idle %s",
            "dumpsys deviceidle", "dumpsys deviceidle unforce", "bool"),
        TweakSpec("show_touches", Category.SYSTEM, "settings put system show_touches %s",
            "settings get system show_touches", "settings put system show_touches 0", "bool-01"),
        TweakSpec("stay_on_plugged", Category.SYSTEM, "settings put global stay_on_while_plugged_in %s",
            "settings get global stay_on_while_plugged_in",
            "settings put global stay_on_while_plugged_in 0", "plugged-mask"))
    fun catalogCounts(): Map<Category, Int> = CATALOG.groupingBy { it.category }.eachCount()
    fun validateValue(validator: String, raw: String): String? = when (validator) {
        "none" -> null
        "battery-0-100" -> if ((raw.toIntOrNull() ?: -1) in 0..100) null else "battery:out-of-range-0-100"
        "plugged-enum" -> if (raw in setOf("0", "1", "2", "4", "ac", "usb", "wireless", "unplugged")) null else "plugged:bad-enum"
        "scale-0-2" -> if ((raw.toFloatOrNull() ?: -1f) in 0f..2f) null else "scale:out-of-range-0-2"
        "density-120-960" -> if ((raw.toIntOrNull() ?: -1) in 120..960) null else "density:out-of-range-120-960"
        "resolution-WxH" -> if (raw.matches(Regex("\\d{3,5}x\\d{3,5}"))) null else "size:bad-format-WxH"
        "font-0.5-2.5" -> if ((raw.toFloatOrNull() ?: -1f) in 0.5f..2.5f) null else "font:out-of-range-0.5-2.5"
        "bool-01" -> if (raw == "0" || raw == "1") null else "bool:must-be-0-or-1"
        "bool" -> if (raw in setOf("true", "false", "0", "1")) null else "bool:bad"
        "night-enum" -> if (raw in setOf("yes", "no", "auto")) null else "night:bad-enum"
        "hostname" -> if (raw.matches(Regex("[A-Za-z0-9-]{1,63}"))) null else "hostname:bad"
        "name" -> if (raw.isNotBlank() && raw.length <= 64 && !raw.contains('\n')) null else "name:bad"
        "policy" -> if (raw.matches(Regex("[A-Za-z0-9_=*:.,-]+"))) null else "policy:bad-chars"
        "plugged-mask" -> if ((raw.toIntOrNull() ?: -1) in 0..7) null else "plugged-mask:0-7"
        "mcc-mnc" -> validateMccMnc(raw)
        else -> "unknown-validator:$validator"
    }
    /** Shell-injection guard: validated value still quoted at render. */
    fun render(spec: TweakSpec, raw: String): String? {
        if (validateValue(spec.validator, raw) != null) return null
        if (!spec.template.contains("%s")) return spec.template
        val safe = if (raw.matches(Regex("[A-Za-z0-9_.:/x-]+"))) raw
            else "'" + raw.replace("'", "'\\''") + "'"
        return spec.template.replace("%s", safe)
    }
    data class ApplyPlan(val command: String, val readback: String?, val revert: String?,
                         val recordPrior: Boolean = true)
    fun applyPlan(id: String, raw: String): ApplyPlan? {
        val spec = CATALOG.firstOrNull { it.id == id } ?: return null
        val cmd = render(spec, raw) ?: return null
        return ApplyPlan(cmd, spec.readback, spec.revert)
    }
    fun spoofAudit(readbacks: Map<String, String>, stock: Map<String, String>): List<String> =
        readbacks.filter { (k, v) -> stock[k] != null && stock[k] != v }.keys.sorted()
    // Carrier picker: compound 4-key write (hidden behaviour), validated.
    data class Carrier(val name: String, val mcc: String, val mnc: String)
    fun validateMccMnc(raw: String): String? {
        val p = raw.split('-', '/'); if (p.size != 2) return "mcc-mnc:format-MCC-MNC"
        if (!p[0].matches(Regex("\\d{3}"))) return "mcc:3-digits"
        if (!p[1].matches(Regex("\\d{2,3}"))) return "mnc:2-3-digits"
        return null
    }
    fun carrierPlan(c: Carrier, orderedByUser: Boolean): List<String> {
        if (!orderedByUser) return listOf("refused:telephony-identity-needs-explicit-order")
        validateMccMnc("${c.mcc}-${c.mnc}")?.let { return listOf("refused:$it") }
        val numeric = c.mcc + c.mnc
        return listOf(
            "settings put global gsm_sim_operator_numeric $numeric",
            "settings put global gsm_operator_numeric $numeric",
            "settings put global sim_mcc ${c.mcc}",
            "settings put global sim_mnc ${c.mnc}",
            "readback:settings get global gsm_sim_operator_numeric")
    }
    fun customCarrier(name: String, mcc: String, mnc: String): Carrier? =
        if (validateMccMnc("$mcc-$mnc") == null) Carrier(name, mcc, mnc) else null
    // City picker: hollow in original (mock_location only). House verdict:
    // never claim location change without test-provider injection proof.
    data class City(val name: String, val lat: Double, val lon: Double)
    fun validCity(c: City): Boolean = c.lat in -90.0..90.0 && c.lon in -180.0..180.0 && c.name.isNotBlank()
    fun cityPlan(c: City, testProviderAvailable: Boolean): List<String> = when {
        !validCity(c) -> listOf("refused:bad-coordinates")
        !testProviderAvailable -> listOf("refused:hollow-no-test-provider-injection",
            "note:mock_location-alone-changes-nothing")
        else -> listOf("settings put secure mock_location 1",
            "inject:test-provider lat=${c.lat} lon=${c.lon}",
            "readback:location-provider-last-known")
    }
    // Tri-state Shizuku status card (installed / binder / authorized).
    data class ShizukuStatus(val installed: Boolean, val binderRunning: Boolean, val authorized: Boolean) {
        fun line(): String = "shizuku installed=$installed binder=$binderRunning authorized=$authorized"
        fun ready() = installed && binderRunning && authorized
        fun fix(): String = when { !installed -> "install-shizuku"; !binderRunning -> "start-shizuku-user-tap"
            !authorized -> "request-authorization"; else -> "ok" }
    }
    /** Executor discipline: drain stdout+stderr concurrently (their latent
     *  pipe-deadlock shape named, not copied); result = code + output. */
    data class ExecResult(val code: Int, val stdout: String, val stderr: String)
    fun execPlan(command: String): List<String> = listOf(
        "sh -c <validated-command>", "drain:stdout+stderr-concurrent", "result:exit-code+output")
    /** Dead update checker: no INTERNET permission = fetch can never run. */
    fun updateCheckVerdict(hasInternetPermission: Boolean): String =
        if (hasInternetPermission) "possible" else "dead:no-internet-permission"
}
