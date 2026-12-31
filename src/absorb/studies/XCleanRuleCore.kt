package com.zachery.omnidevient.absorb.studies
// XClean v0.3.1 rule-engine mechanism (licence conflict unresolved:
// mechanism only, fresh house code). PARTIAL host logic; no clean executed.
object XCleanRuleCore {
    enum class Engine { NORMAL, SHIZUKU, ROOT }
    data class Conditions(val extensions: Set<String> = emptySet(), val minSizeBytes: Long = 0,
                          val minAgeMs: Long = 0, val nameRegex: String? = null,
                          val pathContains: String? = null, val tempOnly: Boolean = false)
    data class CleanRule(val id: String, val name: String, val paths: List<String>,
                         val conditions: Conditions = Conditions(), val priority: Int = 0,
                         val enabled: Boolean = true, val excludedPaths: List<String> = emptyList(),
                         val engine: Engine = Engine.NORMAL, val builtIn: Boolean = false)
    val BUILT_IN_RULES = listOf(
        CleanRule("builtin-thumbnails", "Clean image cache in .thumbnails directory",
            listOf("/storage/emulated/0/DCIM/.thumbnails"), Conditions(tempOnly = false),
            priority = 10, builtIn = true),
        CleanRule("builtin-download-temps", "Clean temporary files in download directory",
            listOf("/storage/emulated/0/Download"),
            Conditions(extensions = setOf("tmp", "part", "crdownload"), tempOnly = true),
            priority = 20, builtIn = true),
        CleanRule("builtin-apk-installers", "APK Installer Files",
            listOf("/storage/emulated/0/Download"), Conditions(extensions = setOf("apk")),
            priority = 30, builtIn = true))
    data class FileEntry(val path: String, val size: Long, val modifiedMs: Long, val isDir: Boolean = false)
    fun extension(path: String): String = path.substringAfterLast('.', "").lowercase()
    fun isExcluded(path: String, excluded: List<String>): Boolean =
        excluded.any { ex -> path == ex || path.startsWith(ex.trimEnd('/') + "/") }
    fun matches(rule: CleanRule, f: FileEntry, nowMs: Long, ownPrivateDir: String): Boolean {
        if (!rule.enabled || f.isDir) return false
        if (isExcluded(f.path, rule.excludedPaths)) return false
        if (ownPrivateDir.isNotEmpty() && f.path.startsWith(ownPrivateDir)) return false // own storage excluded
        if (rule.paths.none { f.path == it || f.path.startsWith(it.trimEnd('/') + "/") }) return false
        val c = rule.conditions
        if (c.extensions.isNotEmpty() && extension(f.path) !in c.extensions) return false
        if (f.size < c.minSizeBytes) return false
        if (c.minAgeMs > 0 && nowMs - f.modifiedMs < c.minAgeMs) return false
        if (c.pathContains != null && !f.path.contains(c.pathContains)) return false
        if (c.nameRegex != null) {
            val rx = try { Regex(c.nameRegex) } catch (e: Exception) { return false }
            if (!rx.containsMatchIn(f.path.substringAfterLast('/'))) return false }
        if (c.tempOnly && extension(f.path) !in setOf("tmp", "part", "crdownload", "cache")) return false
        return true
    }
    /** Safety: refuse rules pointed at filesystem root / system / user data roots. */
    fun ruleSafety(rule: CleanRule): String? {
        for (p in rule.paths) {
            if (p in setOf("/", "/system", "/data", "/storage/emulated/0", "/sdcard")) return "refused:root-path:$p"
            if (p.contains("..")) return "refused:dotdot:$p"
            if (!p.startsWith("/")) return "refused:not-absolute:$p"
        }
        if (rule.paths.isEmpty()) return "refused:no-paths"
        return null
    }
    data class PreviewItem(val ruleId: String, val file: FileEntry, val engine: Engine)
    data class CleanPreview(val items: List<PreviewItem>, val scannedAtMs: Long, val refusedRules: List<String>) {
        fun totalBytes(): Long = items.sumOf { it.file.size }
        fun byRule(): Map<String, Long> = items.groupBy { it.ruleId }
            .mapValues { (_, v) -> v.sumOf { it.file.size } }
    }
    /** Preview-then-delete; priority order, first matching rule owns file. */
    fun preview(rules: List<CleanRule>, files: List<FileEntry>, nowMs: Long,
                ownPrivateDir: String = ""): CleanPreview {
        val refused = mutableListOf<String>(); val active = mutableListOf<CleanRule>()
        for (r in rules.sortedBy { it.priority }) {
            val err = ruleSafety(r); if (err != null) refused += "${r.id}:$err" else active += r }
        val claimed = mutableSetOf<String>(); val items = mutableListOf<PreviewItem>()
        for (r in active) for (f in files) {
            if (f.path in claimed) continue
            if (matches(r, f, nowMs, ownPrivateDir)) { claimed += f.path; items += PreviewItem(r.id, f, r.engine) } }
        return CleanPreview(items, nowMs, refused)
    }
    /** Candidate rules require fresh scan + review before cleaning. */
    fun cleanGate(preview: CleanPreview, nowMs: Long, reviewed: Boolean,
                  freshWindowMs: Long = 600_000): String = when {
        preview.items.isEmpty() -> "nothing-to-clean"
        !reviewed -> "refused:candidate-rules-require-review"
        nowMs - preview.scannedAtMs > freshWindowMs -> "refused:stale-scan-rescan"
        else -> "allowed:${preview.items.size}-files-${preview.totalBytes()}-bytes" }
    /** Engine availability: root rung dead on locked-bootloader phone;
     *  never silently fall back to a weaker engine for a rule. */
    data class EngineState(val allFiles: Boolean, val shizuku: Boolean, val root: Boolean)
    fun engineVerdict(engine: Engine, s: EngineState): String = when (engine) {
        Engine.NORMAL -> if (s.allFiles) "ready:normal" else "unavailable:all-files-not-granted"
        Engine.SHIZUKU -> if (s.shizuku) "ready:shizuku-uid2000" else "unavailable:shizuku-down"
        Engine.ROOT -> if (s.root) "ready:root" else "unavailable:no-root" }
    fun deletePlan(preview: CleanPreview, s: EngineState): Pair<List<PreviewItem>, List<String>> {
        val ok = mutableListOf<PreviewItem>(); val refused = mutableListOf<String>()
        for (item in preview.items) {
            val v = engineVerdict(item.engine, s)
            if (v.startsWith("ready")) ok += item else refused += "${item.file.path}:$v" }
        return ok to refused
    }
    // Large-file analysis.
    fun largeFiles(files: List<FileEntry>, thresholdBytes: Long, cap: Int = 100): List<FileEntry> =
        files.filter { !it.isDir && it.size >= thresholdBytes }.sortedByDescending { it.size }.take(cap)
    // Cleanup history + diagnostic log.
    data class CleanLog(val atMs: Long, val ruleId: String, val files: Int, val bytes: Long, val engine: Engine)
    class CleanHistory(private val cap: Int = 200) {
        private val logs = ArrayDeque<CleanLog>()
        fun add(l: CleanLog) { logs.addLast(l); while (logs.size > cap) logs.removeFirst() }
        fun totalFreed(): Long = logs.sumOf { it.bytes }
        fun recent(n: Int): List<CleanLog> = logs.reversed().take(n)
    }
    // Auto-clean schedule: scheduled rules are the risk surface — only
    // previously previewed+reviewed rule ids may run unattended.
    data class AutoClean(val enabled: Boolean, val intervalHours: Long, val reviewedRuleIds: Set<String>)
    fun autoCleanDecision(a: AutoClean, rule: CleanRule, lastRunMs: Long, nowMs: Long): String = when {
        !a.enabled -> "off"
        !rule.enabled -> "skip:rule-disabled"
        rule.id !in a.reviewedRuleIds -> "refused:unreviewed-rule-never-scheduled"
        ruleSafety(rule) != null -> "refused:${ruleSafety(rule)}"
        nowMs - lastRunMs < a.intervalHours.coerceAtLeast(1) * 3600_000 -> "wait:interval"
        else -> "run:${rule.id}:via-${rule.engine.name.lowercase()}" }
    /** Scan profile: candidate rule set snapshot for a fresh scan. */
    data class ScanProfile(val name: String, val ruleIds: List<String>)
    fun profileRules(p: ScanProfile, all: List<CleanRule>): List<CleanRule> =
        all.filter { it.id in p.ruleIds }
}
