package com.zachery.omnidevient.absorb.removed

/**
 * XCLEAN mechanism core (com.utopiafar.xclean, STUDY 2026-12-23, MIT
 * upstream; mechanism reimplemented, no verbatim). Rule-based cleaning:
 * rules with scope + conditions (filename/extension/size/modified/
 * subfile count) + actions, preset rules (thumbnail cache, empty
 * folders, download temps, logs, app residual, APK installers),
 * preview-before-delete, safety policy (minimum match count, excluded
 * paths, require-preview-first-run), engines Normal/Shizuku/Root,
 * large-file analysis, storage overview, cleanup history, scheduled
 * auto-clean. Core DECIDES; deletion itself is shell + his tap rules
 * (preview list first, never silent permanent delete of personal data).
 * Pure Kotlin, headless-tested.
 */
object XCleanCore {

    data class FileEntry(val path: String, val sizeBytes: Long, val modifiedMs: Long,
        val isDir: Boolean = false, val subfileCount: Int = 0) {
        val name: String get() = path.substringAfterLast('/')
        val extension: String get() = name.substringAfterLast('.', "").lowercase()
        val parent: String get() = path.substringBeforeLast('/', "")
    }

    enum class Engine { NORMAL, SHIZUKU, ROOT }
    enum class Action { DELETE, MOVE_TO_TRASH }
    data class Conditions(val extensions: Set<String> = emptySet(),
        val nameContains: String? = null, val nameRegex: String? = null,
        val minSizeBytes: Long = 0L, val maxSizeBytes: Long = Long.MAX_VALUE,
        val olderThanMs: Long = 0L, val emptyDirsOnly: Boolean = false,
        val maxSubfiles: Int = Int.MAX_VALUE)
    data class Rule(val id: String, val title: String, val scopePaths: List<String>,
        val conditions: Conditions, val action: Action = Action.MOVE_TO_TRASH,
        val enabled: Boolean = true, val priority: Int = 0, val engine: Engine = Engine.NORMAL)

    fun matches(rule: Rule, f: FileEntry, nowMs: Long): Boolean {
        if (!rule.enabled) return false
        if (rule.scopePaths.none { f.path == it || f.path.startsWith(it.trimEnd('/') + "/") })
            return false
        val c = rule.conditions
        if (c.emptyDirsOnly && !(f.isDir && f.subfileCount == 0)) return false
        if (!c.emptyDirsOnly && f.isDir) return false
        if (c.extensions.isNotEmpty() && f.extension !in c.extensions) return false
        if (c.nameContains != null && !f.name.contains(c.nameContains, ignoreCase = true)) return false
        if (c.nameRegex != null && !Regex(c.nameRegex).containsMatchIn(f.name)) return false
        if (f.sizeBytes < c.minSizeBytes || f.sizeBytes > c.maxSizeBytes) return false
        if (c.olderThanMs > 0 && nowMs - f.modifiedMs < c.olderThanMs) return false
        if (f.subfileCount > c.maxSubfiles) return false
        return true
    }

    // ---- Preset rules --------------------------------------------------------------------------------------------
    fun presetRules(downloadDir: String = "/storage/emulated/0/Download"): List<Rule> = listOf(
        Rule("thumb-cache", "Thumbnail cache", listOf("/storage/emulated/0/DCIM/.thumbnails"),
            Conditions(nameContains = ".thumb"), priority = 10),
        Rule("empty-folders", "Empty folders", listOf("/storage/emulated/0"),
            Conditions(emptyDirsOnly = true), priority = 20),
        Rule("download-temps", "Download temp files", listOf(downloadDir),
            Conditions(extensions = setOf("tmp", "part", "crdownload", "download")), priority = 30),
        Rule("log-files", "Log files", listOf("/storage/emulated/0"),
            Conditions(extensions = setOf("log"), olderThanMs = 7L * 24 * 3600 * 1000), priority = 40),
        Rule("apk-installers", "APK installers", listOf(downloadDir),
            Conditions(extensions = setOf("apk")), priority = 50),
        Rule("app-residual", "App residual folders", listOf("/storage/emulated/0/Android/data"),
            Conditions(emptyDirsOnly = true), priority = 60)
    )

    // ---- Safety policy + preview --------------------------------------------------------------------------------------
    data class SafetyPolicy(val minMatchCount: Int = 1,
        val excludedPaths: List<String> = listOf(
            "/storage/emulated/0/DCIM/Camera", "/storage/emulated/0/Pictures"),
        val requirePreviewFirstRun: Boolean = true,
        val maxBytesPerRun: Long = Long.MAX_VALUE)
    fun isExcluded(path: String, policy: SafetyPolicy): Boolean =
        policy.excludedPaths.any { path == it || path.startsWith(it.trimEnd('/') + "/") }

    data class PreviewItem(val file: FileEntry, val ruleId: String, val action: Action,
                           val selected: Boolean = true)
    data class Preview(val items: List<PreviewItem>, val totalBytes: Long,
                       val blockedReason: String? = null) {
        val selectedBytes: Long get() = items.filter { it.selected }.sumOf { it.file.sizeBytes }
    }
    /** One-key scan: all enabled rules by priority, first matching rule
     *  claims a file, excluded paths never listed, safety gates applied. */
    fun scan(rules: List<Rule>, files: List<FileEntry>, nowMs: Long,
             policy: SafetyPolicy = SafetyPolicy(), firstRun: Boolean = false): Preview {
        val claimed = mutableMapOf<String, PreviewItem>()
        for (rule in rules.filter { it.enabled }.sortedBy { it.priority }) {
            for (f in files) {
                if (f.path in claimed || isExcluded(f.path, policy)) continue
                if (matches(rule, f, nowMs))
                    claimed[f.path] = PreviewItem(f, rule.id, rule.action)
            }
        }
        val items = claimed.values.sortedByDescending { it.file.sizeBytes }
        val total = items.sumOf { it.file.sizeBytes }
        val blocked = when {
            items.size < policy.minMatchCount ->
                "only ${items.size} matches (< minimum ${policy.minMatchCount})"
            total > policy.maxBytesPerRun ->
                "total $total exceeds per-run cap ${policy.maxBytesPerRun}"
            firstRun && policy.requirePreviewFirstRun -> null  // preview IS the gate
            else -> null
        }
        return Preview(items, total, blocked)
    }
    /** Auto-clean may run unattended only when not first run, preview
     *  policy satisfied, and every item is trash-action (recoverable). */
    fun autoCleanAllowed(preview: Preview, policy: SafetyPolicy, firstRun: Boolean): Boolean =
        preview.blockedReason == null && preview.items.isNotEmpty() &&
        !(firstRun && policy.requirePreviewFirstRun) &&
        preview.items.all { it.action == Action.MOVE_TO_TRASH }

    // ---- Large files / storage overview ----------------------------------------------------------------------------------
    fun largeFiles(files: List<FileEntry>, thresholdBytes: Long = 500L * 1024 * 1024,
                   limit: Int = 100): List<FileEntry> =
        files.filter { !it.isDir && it.sizeBytes >= thresholdBytes }
            .sortedByDescending { it.sizeBytes }.take(limit)
    fun clampLargeThreshold(bytes: Long): Long =
        bytes.coerceIn(100L * 1024 * 1024, 5L * 1024 * 1024 * 1024)
    data class StorageOverview(val totalBytes: Long, val usedBytes: Long) {
        val freeBytes: Long get() = totalBytes - usedBytes
        val usedFraction: Float get() =
            if (totalBytes <= 0) 0f else usedBytes.toFloat() / totalBytes
        /** Ring-chart sweep degrees for used portion. */
        val ringSweepDeg: Float get() = usedFraction * 360f
    }
    fun categoryBytes(files: List<FileEntry>): Map<String, Long> {
        fun cat(f: FileEntry): String = when (f.extension) {
            "jpg", "jpeg", "png", "gif", "webp", "heic" -> "images"
            "mp4", "mkv", "avi", "mov", "webm" -> "videos"
            "mp3", "flac", "wav", "ogg", "m4a" -> "audio"
            "apk" -> "apks"; "zip", "rar", "7z", "tar", "gz" -> "archives"
            "pdf", "doc", "docx", "txt", "md" -> "documents"
            else -> "other"
        }
        return files.filter { !it.isDir }.groupBy { cat(it) }
            .mapValues { (_, v) -> v.sumOf { it.sizeBytes } }
    }
    /** Duplicate detection by size+name (cheap) — hash confirm is shell. */
    fun duplicateGroups(files: List<FileEntry>): List<List<FileEntry>> =
        files.filter { !it.isDir && it.sizeBytes > 0 }
            .groupBy { it.sizeBytes to it.name.lowercase() }
            .values.filter { it.size > 1 }
            .sortedByDescending { it.first().sizeBytes * (it.size - 1) }

    // ---- History / scheduling ------------------------------------------------------------------------------------------------
    data class CleanRecord(val atMs: Long, val fileCount: Int, val freedBytes: Long,
                           val ruleIds: List<String>, val durationMs: Long)
    fun historySummary(records: List<CleanRecord>): Pair<Int, Long> =
        records.sumOf { it.fileCount } to records.sumOf { it.freedBytes }
    fun nextAutoCleanMs(lastRunMs: Long, intervalMs: Long): Long = lastRunMs + intervalMs
    fun autoCleanDue(lastRunMs: Long, nowMs: Long, intervalMs: Long): Boolean =
        nowMs >= nextAutoCleanMs(lastRunMs, intervalMs)
    /** Engine needed for a path: app-private/Android/data -> Shizuku+, root paths -> Root. */
    fun engineForPath(path: String): Engine = when {
        path.startsWith("/data/data/") || path.startsWith("/system") -> Engine.ROOT
        path.contains("/Android/data/") || path.contains("/Android/obb/") -> Engine.SHIZUKU
        else -> Engine.NORMAL
    }
}
