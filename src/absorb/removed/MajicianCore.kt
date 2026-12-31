package com.zachery.omnidevient.absorb.removed

/**
 * MAJICIAN mechanism core (com.majician.app, STUDY 2026-12-23, MIT
 * upstream; mechanism reimplemented, no verbatim). Rootless system
 * tuning via privileged shell: device identity (device_name, bluetooth
 * name, hostname), battery spoof (level/status), display DPI/size/font
 * scale, animation scales 0.0-2.0x, carrier MCC/MNC, mock location
 * presets, dark mode/immersive/show-touches/doze. Core owns tweak
 * catalog: each tweak = read command, write command builder with
 * validation/clamping, revert command. Shell rung executes; preview
 * before apply + readback after (house viewpoint law).
 */
object MajicianCore {

    enum class Category { IDENTITY, BATTERY, DISPLAY, ANIMATION, CARRIER, LOCATION, SYSTEM }
    data class Tweak(val id: String, val category: Category, val title: String,
                     val readCommand: String, val revertCommand: String,
                     val needsReboot: Boolean = false)

    val catalog: List<Tweak> = listOf(
        Tweak("device_name", Category.IDENTITY, "Device name",
            "settings get global device_name", "settings delete global device_name"),
        Tweak("bluetooth_name", Category.IDENTITY, "Bluetooth name",
            "settings get secure bluetooth_name", "settings delete secure bluetooth_name"),
        Tweak("hostname", Category.IDENTITY, "Network hostname",
            "settings get global net_hostname", "settings delete global net_hostname"),
        Tweak("battery_level", Category.BATTERY, "Battery level spoof",
            "dumpsys battery | grep level", "dumpsys battery reset"),
        Tweak("battery_status", Category.BATTERY, "Charging state spoof",
            "dumpsys battery | grep status", "dumpsys battery reset"),
        Tweak("density", Category.DISPLAY, "Display density (DPI)",
            "wm density", "wm density reset"),
        Tweak("display_size", Category.DISPLAY, "Display size",
            "wm size", "wm size reset"),
        Tweak("font_scale", Category.DISPLAY, "Font scale",
            "settings get system font_scale", "settings put system font_scale 1.0"),
        Tweak("window_anim", Category.ANIMATION, "Window animation scale",
            "settings get global window_animation_scale",
            "settings put global window_animation_scale 1.0"),
        Tweak("transition_anim", Category.ANIMATION, "Transition animation scale",
            "settings get global transition_animation_scale",
            "settings put global transition_animation_scale 1.0"),
        Tweak("animator_duration", Category.ANIMATION, "Animator duration scale",
            "settings get global animator_duration_scale",
            "settings put global animator_duration_scale 1.0"),
        Tweak("carrier", Category.CARRIER, "Carrier MCC/MNC",
            "getprop gsm.operator.numeric", "setprop gsm.operator.numeric \"\""),
        Tweak("mock_location", Category.LOCATION, "Mock location",
            "cmd location providers get-test-provider-state gps",
            "cmd location providers remove-test-provider gps"),
        Tweak("dark_mode", Category.SYSTEM, "Force dark mode",
            "settings get secure ui_night_mode", "cmd uimode night no"),
        Tweak("immersive", Category.SYSTEM, "Immersive fullscreen",
            "settings get global policy_control", "settings delete global policy_control"),
        Tweak("show_touches", Category.SYSTEM, "Show touches",
            "settings get system show_touches", "settings put system show_touches 0"),
        Tweak("doze", Category.SYSTEM, "Doze idle force",
            "dumpsys deviceidle get deep", "dumpsys deviceidle unforce")
    )
    fun tweak(id: String): Tweak? = catalog.firstOrNull { it.id == id }
    fun byCategory(c: Category): List<Tweak> = catalog.filter { it.category == c }
    fun search(query: String): List<Tweak> =
        catalog.filter { it.title.contains(query, true) || it.id.contains(query, true) }

    // ---- Write command builders with validation ------------------------------------------------------------
    private fun q(s: String): String = ShizukuFamilyCore.shellQuote(s)
    fun writeIdentity(id: String, name: String): String? {
        val clean = name.trim(); if (clean.isEmpty() || clean.length > 64) return null
        return when (id) {
            "device_name" -> "settings put global device_name ${q(clean)}"
            "bluetooth_name" -> "settings put secure bluetooth_name ${q(clean)}"
            "hostname" -> if (Regex("""^[A-Za-z0-9][A-Za-z0-9-]{0,62}$""").matches(clean))
                "settings put global net_hostname ${q(clean)}" else null
            else -> null
        }
    }
    enum class ChargingState(val dumpsysCode: Int) { UNKNOWN(1), CHARGING(2), DISCHARGING(3),
        NOT_CHARGING(4), FULL(5) }
    enum class PluggedType(val code: Int) { NONE(0), AC(1), USB(2), WIRELESS(4) }
    fun writeBatteryLevel(pct: Int): String =
        "dumpsys battery set level ${pct.coerceIn(0, 100)}"
    fun writeBatteryStatus(state: ChargingState, plugged: PluggedType): List<String> = listOf(
        "dumpsys battery set status ${state.dumpsysCode}",
        "dumpsys battery set ac ${if (plugged == PluggedType.AC) 1 else 0}",
        "dumpsys battery set usb ${if (plugged == PluggedType.USB) 1 else 0}",
        "dumpsys battery set wireless ${if (plugged == PluggedType.WIRELESS) 1 else 0}")
    fun writeDensity(dpi: Int): String = "wm density ${dpi.coerceIn(120, 640)}"
    fun writeDisplaySize(w: Int, h: Int): String? =
        if (w in 480..4320 && h in 480..7680) "wm size ${w}x$h" else null
    fun writeFontScale(scale: Float): String =
        "settings put system font_scale ${"%.2f".format(scale.coerceIn(0.7f, 1.6f))}"
    /** Animation scale 0.0-2.0; 0 = animations off (instant). */
    fun writeAnimation(id: String, scale: Float): String? {
        val key = when (id) {
            "window_anim" -> "window_animation_scale"
            "transition_anim" -> "transition_animation_scale"
            "animator_duration" -> "animator_duration_scale"
            else -> return null
        }
        return "settings put global $key ${"%.2f".format(scale.coerceIn(0f, 2f))}"
    }
    fun writeAllAnimations(scale: Float): List<String> =
        listOf("window_anim", "transition_anim", "animator_duration")
            .mapNotNull { writeAnimation(it, scale) }
    /** MCC 3 digits + MNC 2-3 digits. */
    fun writeCarrier(mcc: String, mnc: String): String? =
        if (Regex("""\d{3}""").matches(mcc) && Regex("""\d{2,3}""").matches(mnc))
            "setprop gsm.operator.numeric $mcc$mnc" else null
    data class LatLon(val lat: Double, val lon: Double)
    val locationPresets: Map<String, LatLon> = mapOf(
        "New York" to LatLon(40.7128, -74.0060), "London" to LatLon(51.5074, -0.1278),
        "Tokyo" to LatLon(35.6762, 139.6503), "Sydney" to LatLon(-33.8688, 151.2093),
        "Paris" to LatLon(48.8566, 2.3522), "Dubai" to LatLon(25.2048, 55.2708)
    )
    fun writeMockLocation(p: LatLon): String? =
        if (p.lat in -90.0..90.0 && p.lon in -180.0..180.0)
            "cmd location providers set-test-provider-location gps --location ${p.lat},${p.lon}"
        else null
    fun writeDarkMode(on: Boolean): String = "cmd uimode night ${if (on) "yes" else "no"}"
    fun writeImmersive(on: Boolean): String =
        if (on) "settings put global policy_control immersive.full=*"
        else "settings delete global policy_control"
    fun writeShowTouches(on: Boolean): String =
        "settings put system show_touches ${if (on) 1 else 0}"
    fun writeDoze(force: Boolean): String =
        if (force) "dumpsys deviceidle force-idle" else "dumpsys deviceidle unforce"

    // ---- Readback parsing --------------------------------------------------------------------------------------
    fun parseDensity(wmDensityOutput: String): Int? =
        Regex("""(?:Override|Physical) density: (\d+)""").findAll(wmDensityOutput)
            .lastOrNull()?.groupValues?.get(1)?.toIntOrNull()
    fun parseDisplaySize(wmSizeOutput: String): Pair<Int, Int>? =
        Regex("""(?:Override|Physical) size: (\d+)x(\d+)""").findAll(wmSizeOutput)
            .lastOrNull()?.let { it.groupValues[1].toInt() to it.groupValues[2].toInt() }
    fun parseBatteryLevel(dumpsysOutput: String): Int? =
        Regex("""level: (\d+)""").find(dumpsysOutput)?.groupValues?.get(1)?.toIntOrNull()
    /** Preview-before-apply diff line for the viewpoint. */
    fun previewLine(t: Tweak, current: String, proposedCommand: String): String =
        "${t.title}: current=${current.ifBlank { "(unset)" }} -> $proposedCommand" +
        if (t.needsReboot) " (reboot)" else ""
}
