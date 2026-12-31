package com.zachery.omnidevient.devtools

import java.security.MessageDigest

/**
 * DEVTOOLS CORE — the pure-logic half of the DevTools organ
 * (v2.10.0, Zachary's order 2026-12-15). No Android imports: every
 * function here is headless-testable (tests/DevToolsCoreTest.kt)
 * and the Android half (DevTools.kt) is a thin live-data shell
 * over it. Mechanisms reimplemented from tonight's audit shape
 * (exported counts, headline permissions, installer provenance,
 * cert fingerprints) — no outside code copied.
 */
object DevToolsCore {

    // ---------- permission classification ----------

    enum class PermClass { DANGEROUS, SPECIAL, NORMAL, CUSTOM }

    /** Runtime ("dangerous") permissions, by short name. */
    val DANGEROUS: Set<String> = setOf(
        "READ_CALENDAR", "WRITE_CALENDAR",
        "CAMERA",
        "READ_CONTACTS", "WRITE_CONTACTS", "GET_ACCOUNTS",
        "ACCESS_FINE_LOCATION", "ACCESS_COARSE_LOCATION", "ACCESS_BACKGROUND_LOCATION",
        "RECORD_AUDIO",
        "READ_PHONE_STATE", "READ_PHONE_NUMBERS", "CALL_PHONE", "ANSWER_PHONE_CALLS",
        "READ_CALL_LOG", "WRITE_CALL_LOG", "ADD_VOICEMAIL", "USE_SIP",
        "PROCESS_OUTGOING_CALLS", "ACCEPT_HANDOVER",
        "BODY_SENSORS", "BODY_SENSORS_BACKGROUND",
        "SEND_SMS", "RECEIVE_SMS", "READ_SMS", "RECEIVE_WAP_PUSH", "RECEIVE_MMS",
        "READ_EXTERNAL_STORAGE", "WRITE_EXTERNAL_STORAGE",
        "READ_MEDIA_IMAGES", "READ_MEDIA_VIDEO", "READ_MEDIA_AUDIO",
        "READ_MEDIA_VISUAL_USER_SELECTED",
        "ACTIVITY_RECOGNITION",
        "BLUETOOTH_CONNECT", "BLUETOOTH_SCAN", "BLUETOOTH_ADVERTISE",
        "UWB_RANGING", "NEARBY_WIFI_DEVICES",
        "POST_NOTIFICATIONS",
        "READ_HEALTH_DATA_IN_BACKGROUND"
    )

    /**
     * Special-access permissions: not runtime-grantable, each is a
     * deliberate grant decision in Settings (tonight's audit class:
     * accessibility, device admin, overlay, install, all-files).
     */
    val SPECIAL: Set<String> = setOf(
        "SYSTEM_ALERT_WINDOW",
        "REQUEST_INSTALL_PACKAGES", "INSTALL_PACKAGES", "DELETE_PACKAGES",
        "MANAGE_EXTERNAL_STORAGE",
        "WRITE_SETTINGS", "WRITE_SECURE_SETTINGS",
        "BIND_ACCESSIBILITY_SERVICE",
        "BIND_DEVICE_ADMIN",
        "BIND_NOTIFICATION_LISTENER_SERVICE",
        "BIND_VPN_SERVICE",
        "BIND_INPUT_METHOD",
        "BIND_VOICE_INTERACTION",
        "QUERY_ALL_PACKAGES",
        "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS",
        "SCHEDULE_EXACT_ALARM", "USE_EXACT_ALARM",
        "USE_FULL_SCREEN_INTENT",
        "PACKAGE_USAGE_STATS",
        "READ_LOGS", "DUMP",
        "MANAGE_OWN_CALLS", "BIND_TELECOM_CONNECTION_SERVICE",
        "ACCESS_NOTIFICATION_POLICY",
        "RECEIVE_BOOT_COMPLETED"
    )

    /** Normal (install-time, low-risk) permissions, by short name. */
    val NORMAL: Set<String> = setOf(
        "INTERNET", "ACCESS_NETWORK_STATE", "ACCESS_WIFI_STATE",
        "CHANGE_WIFI_STATE", "CHANGE_WIFI_MULTICAST_STATE",
        "CHANGE_NETWORK_STATE", "FOREGROUND_SERVICE",
        "FOREGROUND_SERVICE_DATA_SYNC", "FOREGROUND_SERVICE_MEDIA_PROJECTION",
        "FOREGROUND_SERVICE_MICROPHONE", "FOREGROUND_SERVICE_CAMERA",
        "FOREGROUND_SERVICE_SPECIAL_USE", "FOREGROUND_SERVICE_CONNECTED_DEVICE",
        "FOREGROUND_SERVICE_LOCATION", "FOREGROUND_SERVICE_MEDIA_PLAYBACK",
        "FOREGROUND_SERVICE_PHONE_CALL", "FOREGROUND_SERVICE_REMOTE_MESSAGING",
        "FOREGROUND_SERVICE_HEALTH", "FOREGROUND_SERVICE_SYSTEM_EXEMPTED",
        "VIBRATE", "WAKE_LOCK", "FLASHLIGHT", "NFC", "BLUETOOTH",
        "BLUETOOTH_ADMIN", "USE_BIOMETRIC", "USE_FINGERPRINT",
        "SET_WALLPAPER", "EXPAND_STATUS_BAR", "GET_PACKAGE_SIZE",
        "KILL_BACKGROUND_PROCESSES", "REORDER_TASKS",
        "REQUEST_COMPANION_PROFILE_WATCH", "TRANSMIT_IR",
        "SET_TIME_ZONE", "DISABLE_KEYGUARD", "MODIFY_AUDIO_SETTINGS",
        "BROADCAST_STICKY", "READ_SYNC_SETTINGS", "WRITE_SYNC_SETTINGS",
        "READ_SYNC_STATS", "AUTHENTICATE_ACCOUNTS", "MANAGE_ACCOUNTS",
        "USE_CREDENTIALS", "SUBSCRIBED_FEEDS_READ", "SUBSCRIBED_FEEDS_WRITE",
        "INSTALL_SHORTCUT", "UNINSTALL_SHORTCUT", "HIDE_OVERLAY_WINDOWS",
        "DETECT_SCREEN_CAPTURE", "DETECT_SCREEN_RECORDING",
        "FOREGROUND_SERVICE_MEDIA_PROCESSING", "FOREGROUND_SERVICE_FILE_MANAGEMENT"
    )

    fun shortName(perm: String): String = perm.substringAfterLast('.')

    fun classify(perm: String): PermClass {
        val short = shortName(perm.trim())
        val platform = perm.startsWith("android.permission.") ||
            perm.startsWith("com.android.") || perm.startsWith("android.")
        return when {
            short in DANGEROUS -> PermClass.DANGEROUS
            short in SPECIAL -> PermClass.SPECIAL
            short in NORMAL -> PermClass.NORMAL
            platform -> PermClass.NORMAL
            else -> PermClass.CUSTOM
        }
    }

    data class PermSummary(
        val requested: Int,
        val granted: Int,
        val dangerousRequested: Int,
        val dangerousGranted: Int,
        val specialRequested: List<String>,
        val dangerousGrantedNames: List<String>
    )

    fun summarizePermissions(requested: List<String>, granted: Set<String>): PermSummary {
        val req = requested.distinct()
        val dangerous = req.filter { classify(it) == PermClass.DANGEROUS }
        val dangerousGranted = dangerous.filter { it in granted }
        return PermSummary(
            requested = req.size,
            granted = req.count { it in granted },
            dangerousRequested = dangerous.size,
            dangerousGranted = dangerousGranted.size,
            specialRequested = req.filter { classify(it) == PermClass.SPECIAL }
                .map { shortName(it) }.sorted(),
            dangerousGrantedNames = dangerousGranted.map { shortName(it) }.sorted()
        )
    }

    // ---------- fingerprints & sizes ----------

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    fun isSha256Hex(s: String?): Boolean =
        s != null && s.length == 64 && s.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /** "ab12…" hex -> "AB:12:…" colon pairs, the keytool shape. */
    fun formatFingerprint(hex: String): String {
        val clean = hex.filter { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }.uppercase()
        if (clean.isEmpty()) return "(no fingerprint)"
        return clean.chunked(2).joinToString(":")
    }

    /** First 8 bytes, for list rows: "AB:12:CD:34:…". */
    fun shortFingerprint(hex: String): String {
        val full = formatFingerprint(hex)
        val parts = full.split(":")
        return if (parts.size <= 8) full else parts.take(8).joinToString(":") + ":…"
    }

    fun formatBytes(bytes: Long): String {
        if (bytes < 0) return "unknown size"
        if (bytes < 1024) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes.toDouble()
        var unit = "B"
        for (u in units) {
            value /= 1024.0
            unit = u
            if (value < 1024.0) break
        }
        return if (value >= 100) "%.0f %s".format(value, unit)
        else "%.1f %s".format(value, unit)
    }

    // ---------- risk flags (the tonight-audit verdicts, as data) ----------

    fun riskFlags(
        targetSdk: Int,
        dangerousGranted: Int,
        exportedTotal: Int,
        componentTotal: Int,
        installer: String?,
        system: Boolean,
        debuggable: Boolean
    ): List<String> {
        val flags = mutableListOf<String>()
        if (targetSdk in 1..28) flags.add("old targetSdk $targetSdk (pre-Android-9 rules)")
        else if (targetSdk in 29..30) flags.add("aging targetSdk $targetSdk")
        if (dangerousGranted >= 8) flags.add("$dangerousGranted dangerous permissions granted")
        else if (dangerousGranted >= 4) flags.add("$dangerousGranted dangerous permissions granted")
        if (exportedTotal >= 100) flags.add("$exportedTotal of $componentTotal components exported — very wide surface")
        else if (exportedTotal >= 30) flags.add("$exportedTotal of $componentTotal components exported")
        if (!system && installer.isNullOrBlank())
            flags.add("no installer recorded (sideloaded or installer removed)")
        if (debuggable) flags.add("debuggable build")
        return flags
    }

    // ---------- settings component-list parsing (a11y / listeners) ----------

    /**
     * Settings.Secure enabled lists are colon-separated flattened
     * components: "pkg/.Service:pkg2/pkg2.Service". Returns the
     * package names, deduplicated, order preserved.
     */
    fun parseEnabledComponentPackages(setting: String?): List<String> {
        if (setting.isNullOrBlank()) return emptyList()
        val out = mutableListOf<String>()
        for (part in setting.split(":")) {
            val pkg = part.trim().substringBefore("/").trim()
            if (pkg.isNotEmpty() && pkg !in out) out.add(pkg)
        }
        return out
    }

    fun parseEnabledComponents(setting: String?): List<String> {
        if (setting.isNullOrBlank()) return emptyList()
        return setting.split(":").map { it.trim() }.filter { it.contains("/") }
    }

    // ---------- intent playground spec ----------

    data class IntentSpec(
        val kind: String = "activity",          // activity | broadcast
        val action: String = "",
        val component: String = "",              // pkg/class, class fully qualified
        val data: String = "",
        val type: String = "",
        val categories: List<String> = emptyList(),
        val extras: Map<String, String> = emptyMap(),
        val intExtras: Map<String, Int> = emptyMap(),
        val longExtras: Map<String, Long> = emptyMap(),
        val boolExtras: Map<String, Boolean> = emptyMap()
    ) {
        val componentPackage: String get() = component.substringBefore("/")
        fun describe(): String {
            val parts = mutableListOf<String>()
            parts.add(kind)
            if (action.isNotEmpty()) parts.add("action=$action")
            if (component.isNotEmpty()) parts.add("component=$component")
            if (data.isNotEmpty()) parts.add("data=$data")
            if (type.isNotEmpty()) parts.add("type=$type")
            if (categories.isNotEmpty()) parts.add("categories=${categories.joinToString(",")}")
            val allExtras = extras.size + intExtras.size + longExtras.size + boolExtras.size
            if (allExtras > 0) parts.add("extras=$allExtras")
            return parts.joinToString(" ")
        }
    }

    data class SpecParse(val spec: IntentSpec?, val errors: List<String>)

    /** "com.example/.Main" -> "com.example/com.example.Main"; full class passes through. */
    fun expandComponent(raw: String): String? {
        val trimmed = raw.trim()
        val slash = trimmed.indexOf('/')
        if (slash <= 0 || slash == trimmed.length - 1) return null
        val pkg = trimmed.substring(0, slash)
        var cls = trimmed.substring(slash + 1)
        if (!pkg.contains('.') || pkg.any { it.isWhitespace() }) return null
        if (cls.startsWith(".")) cls = pkg + cls
        if (cls.any { it.isWhitespace() }) return null
        return "$pkg/$cls"
    }

    /**
     * Spec grammar, one clause per line or separated by ';':
     *   kind=activity|broadcast
     *   action=android.settings.SETTINGS
     *   component=com.example/.MainActivity
     *   data=package:com.example
     *   type=text/plain
     *   category=android.intent.category.DEFAULT   (repeatable)
     *   extra:query=weather                        (string)
     *   extra-int:count=3  extra-long:when=42  extra-bool:flag=true
     * Unknown or malformed clauses are errors, never silently dropped.
     */
    fun parseIntentSpec(text: String): SpecParse {
        val errors = mutableListOf<String>()
        var kind = "activity"
        var action = ""
        var component = ""
        var data = ""
        var type = ""
        val categories = mutableListOf<String>()
        val extras = mutableMapOf<String, String>()
        val intExtras = mutableMapOf<String, Int>()
        val longExtras = mutableMapOf<String, Long>()
        val boolExtras = mutableMapOf<String, Boolean>()

        val clauses = text.split('\n', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (clauses.isEmpty()) return SpecParse(null, listOf("empty spec — give an action or a component"))
        for (clause in clauses) {
            val eq = clause.indexOf('=')
            if (eq <= 0) { errors.add("not key=value: '$clause'"); continue }
            val key = clause.substring(0, eq).trim()
            val value = clause.substring(eq + 1).trim()
            when {
                key == "kind" -> {
                    if (value == "activity" || value == "broadcast") kind = value
                    else errors.add("kind must be activity or broadcast, not '$value'")
                }
                key == "action" -> action = value
                key == "component" -> {
                    val expanded = expandComponent(value)
                    if (expanded == null) errors.add("component must look like pkg/.Class or pkg/pkg.Class, not '$value'")
                    else component = expanded
                }
                key == "data" -> data = value
                key == "type" -> type = value
                key == "category" -> if (value.isNotEmpty()) categories.add(value)
                key.startsWith("extra-int:") -> {
                    val name = key.removePrefix("extra-int:")
                    val n = value.toIntOrNull()
                    if (name.isEmpty() || n == null) errors.add("extra-int needs name=<integer>: '$clause'")
                    else intExtras[name] = n
                }
                key.startsWith("extra-long:") -> {
                    val name = key.removePrefix("extra-long:")
                    val n = value.toLongOrNull()
                    if (name.isEmpty() || n == null) errors.add("extra-long needs name=<integer>: '$clause'")
                    else longExtras[name] = n
                }
                key.startsWith("extra-bool:") -> {
                    val name = key.removePrefix("extra-bool:")
                    val b = when (value.lowercase()) { "true" -> true; "false" -> false; else -> null }
                    if (name.isEmpty() || b == null) errors.add("extra-bool needs name=true|false: '$clause'")
                    else boolExtras[name] = b
                }
                key.startsWith("extra:") -> {
                    val name = key.removePrefix("extra:")
                    if (name.isEmpty()) errors.add("extra needs a name: '$clause'")
                    else extras[name] = value
                }
                else -> errors.add("unknown key '$key' (action, component, data, type, category, kind, extra:…, extra-int:…, extra-long:…, extra-bool:…)")
            }
        }
        if (action.isEmpty() && component.isEmpty())
            errors.add("spec needs an action or a component")
        if (errors.isNotEmpty()) return SpecParse(null, errors)
        return SpecParse(
            IntentSpec(kind, action, component, data, type, categories, extras, intExtras, longExtras, boolExtras),
            emptyList()
        )
    }

    // ---------- the firing guard ----------

    sealed class Guard {
        object Allow : Guard()
        data class NeedsConfirm(val reason: String) : Guard()
        data class Refuse(val reason: String) : Guard()
    }

    /**
     * Guard law: firing another app's EXPORTED component is a
     * two-step confirm (it can trigger that app's internals);
     * another app's NON-exported component is refused outright
     * (Android would throw SecurityException — say so first);
     * Omni's own components and implicit actions fire freely
     * (the resolve preview shows where an action lands).
     * [targetExported] null = could not be read; treated as
     * exported for other apps (confirm, never assume safe).
     */
    fun guard(spec: IntentSpec, selfPackage: String, targetExported: Boolean?, confirmed: Boolean): Guard {
        if (spec.action.isEmpty() && spec.component.isEmpty())
            return Guard.Refuse("nothing to fire: no action and no component")
        if (spec.component.isEmpty()) return Guard.Allow
        if (spec.componentPackage == selfPackage) return Guard.Allow
        if (targetExported == false)
            return Guard.Refuse(
                "${spec.component} is not exported — Android will refuse the fire. " +
                    "Pick an exported component (the inspector counts them) or use an action.")
        if (!confirmed)
            return Guard.NeedsConfirm(
                "${spec.component} belongs to another app and is " +
                    (if (targetExported == true) "exported" else "of unknown exported state") +
                    " — firing it runs that app's code. Tap again to confirm.")
        return Guard.Allow
    }
}
