package com.zachery.omnidevient.absorb.studies
// SetEdit+ v2.1.3 mechanism (licence unknown: mechanism only, fresh code).
// Settings tables, guards, stock ledger, snapshot, boot guard. PARTIAL.
object SetEditLedgerCore {
    enum class Table { SYSTEM, SECURE, GLOBAL }
    data class SettingKey(val table: Table, val key: String) {
        override fun toString() = "${table.name.lowercase()}/$key"
    }
    fun parseKey(s: String): SettingKey? {
        val p = s.split('/', limit = 2); if (p.size != 2 || p[1].isBlank()) return null
        val t = Table.values().firstOrNull { it.name.equals(p[0], true) } ?: return null
        return SettingKey(t, p[1])
    }
    enum class ValueType { BOOL_01, BOOL_TRUEFALSE, INT, FLOAT, TEXT }
    fun inferType(value: String?): ValueType = when {
        value == null -> ValueType.TEXT
        value == "0" || value == "1" -> ValueType.BOOL_01
        value == "true" || value == "false" -> ValueType.BOOL_TRUEFALSE
        value.toLongOrNull() != null -> ValueType.INT
        value.toDoubleOrNull() != null -> ValueType.FLOAT
        else -> ValueType.TEXT
    }
    /** Per-key validation guards from mechanism record. Returns error or null. */
    fun validate(k: SettingKey, value: String): String? {
        if (value.isEmpty()) return "empty-value"
        when (k.key) {
            "font_scale" -> { val v = value.toFloatOrNull() ?: return "font_scale:not-numeric"
                if (v < 0.5f || v > 2.5f) return "font_scale:out-of-range-0.5-2.5" }
            "display_density_forced", "density" -> { val v = value.toIntOrNull() ?: return "density:not-int"
                if (v < 120 || v > 960) return "density:out-of-range-120-960-systemui-crash-guard" }
            "window_animation_scale", "transition_animation_scale", "animator_duration_scale" -> {
                val v = value.toFloatOrNull() ?: return "animation-scale:not-numeric"
                if (v < 0f || v > 10f) return "animation-scale:out-of-range-0-10" }
        }
        if (k.key.endsWith("_scale") && value.toFloatOrNull() == null) return "scale:not-numeric"
        return null
    }
    /** Sensitive-key warning class (secure policies/lockscreen/adb/dev). */
    fun sensitivity(k: SettingKey): String = when {
        k.key.contains("accessibility") -> "sensitive:accessibility-policy"
        k.key.contains("lockscreen") || k.key.contains("biometric") -> "sensitive:lockscreen-biometric"
        k.key.contains("adb") || k.key.contains("development") || k.key == "hidden_api_policy" -> "sensitive:dev-adb"
        k.table == Table.SECURE || k.table == Table.GLOBAL -> "elevated:${k.table.name.lowercase()}"
        else -> "normal"
    }
    /** Privilege rung choice: SYSTEM via WRITE_SETTINGS; SECURE/GLOBAL via
     *  WRITE_SECURE_SETTINGS grant else Shizuku shell else root else refused. */
    fun writeRoute(k: SettingKey, writeSettings: Boolean, writeSecure: Boolean,
                   shizuku: Boolean, root: Boolean): String = when (k.table) {
        Table.SYSTEM -> when { writeSettings -> "write-settings"; shizuku -> "shizuku-shell"
            root -> "root"; else -> "refused:no-rung" }
        else -> when { writeSecure -> "write-secure-settings"; shizuku -> "shizuku-shell"
            root -> "root"; else -> "refused:grant-root-or-shizuku" }
    }
    fun shellWriteCommand(k: SettingKey, value: String): String =
        "settings put ${k.table.name.lowercase()} ${k.key} ${shellQuote(value)}"
    fun shellDeleteCommand(k: SettingKey): String = "settings delete ${k.table.name.lowercase()} ${k.key}"
    fun shellQuote(v: String): String =
        if (v.matches(Regex("[A-Za-z0-9_.:/-]+"))) v else "'" + v.replace("'", "'\\''") + "'"
    // Modified-vs-stock ledger: restore one/all; added keys deleted on restore.
    data class LedgerEntry(val key: SettingKey, val stock: String?, val current: String, val added: Boolean)
    class Ledger {
        private val entries = linkedMapOf<SettingKey, LedgerEntry>()
        fun record(k: SettingKey, stockBefore: String?, newValue: String): String? {
            validate(k, newValue)?.let { return it }
            val prior = entries[k]
            entries[k] = LedgerEntry(k, prior?.stock ?: stockBefore, newValue,
                prior?.added ?: (stockBefore == null))
            return null
        }
        fun entries(): List<LedgerEntry> = entries.values.toList()
        fun isModified(k: SettingKey) = k in entries
        /** Restore plan: put stock back, or delete if key was newly added. */
        fun restoreOne(k: SettingKey): String? { val e = entries.remove(k) ?: return null
            return if (e.added || e.stock == null) shellDeleteCommand(k) else shellWriteCommand(k, e.stock) }
        fun restoreAll(): List<String> { val keys = entries.keys.toList(); return keys.mapNotNull { restoreOne(it) } }
        fun clear() = entries.clear()
    }
    // Favorites + quick presets.
    class Favorites { private val set = linkedSetOf<SettingKey>()
        fun toggle(k: SettingKey): Boolean = if (set.remove(k)) false else { set.add(k); true }
        fun list(): List<SettingKey> = set.toList(); fun contains(k: SettingKey) = k in set }
    data class Preset(val name: String, val values: Map<SettingKey, String>)
    fun presetPlan(p: Preset, current: Map<SettingKey, String?>): Pair<List<String>, List<String>> {
        val cmds = mutableListOf<String>(); val refused = mutableListOf<String>()
        for ((k, v) in p.values) { val err = validate(k, v)
            if (err != null) refused += "$k:$err" else cmds += shellWriteCommand(k, v) }
        return cmds to refused
    }
    val SUGGESTED_PRESETS = listOf(
        Preset("animations-off", mapOf(
            SettingKey(Table.GLOBAL, "window_animation_scale") to "0",
            SettingKey(Table.GLOBAL, "transition_animation_scale") to "0",
            SettingKey(Table.GLOBAL, "animator_duration_scale") to "0")),
        Preset("animations-1x", mapOf(
            SettingKey(Table.GLOBAL, "window_animation_scale") to "1",
            SettingKey(Table.GLOBAL, "transition_animation_scale") to "1",
            SettingKey(Table.GLOBAL, "animator_duration_scale") to "1")))
    // Snapshot JSON export/import (modified + favorites); import gated.
    fun snapshotJson(ledger: Ledger, favorites: Favorites): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
        val mods = ledger.entries().joinToString(",") { e ->
            "{\"table\":\"${e.key.table.name}\",\"key\":\"${esc(e.key.key)}\"," +
            "\"stock\":${e.stock?.let { "\"${esc(it)}\"" } ?: "null"}," +
            "\"current\":\"${esc(e.current)}\",\"added\":${e.added}}" }
        val favs = favorites.list().joinToString(",") { "\"$it\"" }
        return "{\"version\":1,\"modified\":[$mods],\"favorites\":[$favs]}"
    }
    data class Snapshot(val entries: List<LedgerEntry>, val favorites: List<SettingKey>)
    fun parseSnapshot(json: String): Snapshot? {
        if (!json.contains("\"version\":1")) return null
        val entryRx = Regex("\\{\"table\":\"(\\w+)\",\"key\":\"([^\"]*)\",\"stock\":(\"[^\"]*\"|null),\"current\":\"([^\"]*)\",\"added\":(true|false)\\}")
        val entries = entryRx.findAll(json).mapNotNull { m ->
            val t = Table.values().firstOrNull { it.name == m.groupValues[1] } ?: return@mapNotNull null
            LedgerEntry(SettingKey(t, m.groupValues[2]),
                m.groupValues[3].takeIf { it != "null" }?.trim('"'),
                m.groupValues[4], m.groupValues[5].toBoolean()) }.toList()
        val favSection = json.substringAfter("\"favorites\":[", "").substringBefore("]")
        val favs = Regex("\"([^\"]+)\"").findAll(favSection).mapNotNull { parseKey(it.groupValues[1]) }.toList()
        return Snapshot(entries, favs)
    }
    fun importGate(root: Boolean, shizuku: Boolean): String =
        if (root || shizuku) "allowed" else "refused:grant-root-or-shizuku-before-import"
    fun importPlan(s: Snapshot): Pair<List<String>, List<String>> {
        val cmds = mutableListOf<String>(); val refused = mutableListOf<String>()
        for (e in s.entries) { val err = validate(e.key, e.current)
            if (err != null) refused += "${e.key}:$err" else cmds += shellWriteCommand(e.key, e.current) }
        return cmds to refused
    }
    // Boot re-apply batch + Safe Boot Guard (3 rapid reboots / 3 min disables).
    fun bootBatchPlan(ledger: Ledger, autostart: Boolean, guardTripped: Boolean): List<String> =
        if (!autostart || guardTripped) emptyList()
        else ledger.entries().map { shellWriteCommand(it.key, it.current) }
    class SafeBootGuard(private val windowMs: Long = 180_000, private val limit: Int = 3) {
        private val boots = ArrayDeque<Long>(); var tripped = false; private set
        fun onBoot(nowMs: Long): Boolean {
            boots.addLast(nowMs); while (boots.isNotEmpty() && nowMs - boots.first() > windowMs) boots.removeFirst()
            if (boots.size >= limit) tripped = true
            return tripped
        }
        fun reset() { boots.clear(); tripped = false }
    }
    /** Preference reset also restores modified settings to stock. */
    fun preferenceResetPlan(ledger: Ledger): List<String> = ledger.restoreAll() + "clear-preferences"
    // Table browser search.
    fun searchKeys(all: List<SettingKey>, query: String): List<SettingKey> =
        if (query.isBlank()) all else all.filter { it.key.contains(query, true) || it.toString().contains(query, true) }
}
