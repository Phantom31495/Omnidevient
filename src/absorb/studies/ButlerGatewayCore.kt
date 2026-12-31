package com.zachery.omnidevient.absorb.studies
// Butler (eu.darken.butler, GPLv3: mechanism/ideas only, fresh house code).
// Gateway file backbone + privilege ladder + ops. PARTIAL host logic.
object ButlerGatewayCore {
    enum class GatewayKind { LOCAL, SAF, ARCHIVE, SFTP, SMB, WEBDAV }
    data class APath(val gateway: GatewayKind, val raw: String) {
        fun name(): String = raw.trimEnd('/').substringAfterLast('/').ifEmpty { raw }
        fun parent(): APath? { val p = raw.trimEnd('/').substringBeforeLast('/', "")
            return if (p.isEmpty() || p == raw.trimEnd('/')) null else copy(raw = p) }
        fun child(n: String): APath = copy(raw = raw.trimEnd('/') + "/" + n.trimStart('/'))
        fun extension(): String = name().substringAfterLast('.', "").lowercase()
        fun isArchive(): Boolean = extension() in setOf("zip", "jar", "apk", "tar", "gz", "7z", "rar")
    }
    /** GatewaySwitch routing by scheme; unknown scheme refused, never guessed. */
    fun route(uri: String): APath? = when {
        uri.startsWith("content://") -> APath(GatewayKind.SAF, uri)
        uri.startsWith("sftp://") -> APath(GatewayKind.SFTP, uri)
        uri.startsWith("smb://") -> APath(GatewayKind.SMB, uri)
        uri.startsWith("http://") || uri.startsWith("https://") || uri.startsWith("webdav://") ->
            APath(GatewayKind.WEBDAV, uri)
        uri.contains("!/") -> APath(GatewayKind.ARCHIVE, uri) // archive!/inner/path
        uri.startsWith("/") -> APath(GatewayKind.LOCAL, uri)
        else -> null
    }
    fun archiveInner(p: APath): Pair<String, String>? =
        if (p.gateway != GatewayKind.ARCHIVE) null
        else p.raw.substringBefore("!/") to p.raw.substringAfter("!/")
    data class APathLookup(val path: APath, val size: Long, val isDir: Boolean, val modifiedMs: Long, val readable: Boolean, val writable: Boolean)
    fun sortLookups(list: List<APathLookup>, dirsFirst: Boolean = true): List<APathLookup> =
        list.sortedWith(compareBy({ if (dirsFirst && it.isDir) 0 else 1 }, { it.path.name().lowercase() }))
    // Privilege ladder + access checker + fix resolver.
    enum class Rung { NORMAL, SAF, SHIZUKU, ROOT, ADB_HOST, SHELL }
    data class AccessState(val normal: Boolean, val safGranted: Boolean, val shizuku: Boolean,
                           val root: Boolean, val adbHost: Boolean, val shell: Boolean)
    fun availableRungs(s: AccessState): List<Rung> = buildList {
        if (s.normal) add(Rung.NORMAL); if (s.safGranted) add(Rung.SAF); if (s.shizuku) add(Rung.SHIZUKU)
        if (s.root) add(Rung.ROOT); if (s.adbHost) add(Rung.ADB_HOST); if (s.shell) add(Rung.SHELL) }
    fun isLockedPlace(path: String): Boolean =
        path.contains("/Android/data") || path.contains("/Android/obb") || path.startsWith("/data/")
    /** Lowest sufficient rung; locked places need SAF+ (never NORMAL). */
    fun chooseRung(path: String, s: AccessState): Rung? {
        val avail = availableRungs(s)
        if (!isLockedPlace(path)) return avail.firstOrNull()
        return avail.firstOrNull { it != Rung.NORMAL }
    }
    fun accessFix(path: String, s: AccessState): String = when {
        chooseRung(path, s) != null -> "ok:${chooseRung(path, s)}"
        !s.safGranted -> "fix:request-saf-grant"
        !s.shizuku -> "fix:start-shizuku"
        else -> "fix:no-rung-available"
    }
    // Operations: progress, speed, report; trash instead of permanent delete.
    data class OpProgress(val doneBytes: Long, val totalBytes: Long, val startedMs: Long, val nowMs: Long) {
        fun fraction(): Float = if (totalBytes <= 0) 1f else (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f)
        fun bytesPerSec(): Long { val dt = maxOf(1L, nowMs - startedMs); return doneBytes * 1000 / dt }
        fun etaMs(): Long { val bps = bytesPerSec(); return if (bps <= 0) -1 else (totalBytes - doneBytes) * 1000 / bps }
    }
    /** Speed graph buckets: average bps per bucket window. */
    fun speedBuckets(samples: List<Pair<Long, Long>>, bucketMs: Long = 1000): List<Long> {
        if (samples.size < 2 || bucketMs <= 0) return emptyList()
        val t0 = samples.first().first
        val byBucket = samples.groupBy { (it.first - t0) / bucketMs }
        return byBucket.keys.sorted().map { b ->
            val inBucket = byBucket[b]!!
            val prev = samples.lastOrNull { (it.first - t0) / bucketMs < b } ?: inBucket.first()
            val end = inBucket.last()
            val dt = maxOf(1L, end.first - prev.first)
            (end.second - prev.second) * 1000 / dt
        }
    }
    data class OperationReport(val op: String, val ok: Int, val failed: Int, val bytes: Long,
                               val failures: List<String> = emptyList()) {
        fun summary(): String = "$op ok=$ok failed=$failed bytes=$bytes" +
            if (failures.isEmpty()) "" else " firstFailure=${failures.first()}"
        fun allOk() = failed == 0
    }
    data class TrashEntry(val original: APath, val trashedMs: Long, val size: Long)
    class TrashBin(val storageId: String) { // per-storage, reversible
        private val entries = mutableListOf<TrashEntry>()
        fun trash(p: APath, size: Long, nowMs: Long): TrashEntry =
            TrashEntry(p, nowMs, size).also { entries += it }
        fun restore(e: TrashEntry): APath? = if (entries.remove(e)) e.original else null
        fun purgeOlderThan(nowMs: Long, maxAgeMs: Long): List<TrashEntry> {
            val old = entries.filter { nowMs - it.trashedMs > maxAgeMs }; entries.removeAll(old); return old }
        fun totalBytes(): Long = entries.sumOf { it.size }
        fun list(): List<TrashEntry> = entries.toList()
    }
    // Huge-file editor paging (never load-all).
    data class Page(val index: Int, val startByte: Long, val endByte: Long)
    fun pageFor(fileSize: Long, pageSize: Long, index: Int): Page? {
        if (fileSize < 0 || pageSize <= 0 || index < 0) return null
        val start = index.toLong() * pageSize; if (start >= fileSize && fileSize > 0) return null
        return Page(index, start, minOf(fileSize, start + pageSize))
    }
    fun pageCount(fileSize: Long, pageSize: Long): Long =
        if (pageSize <= 0) 0 else if (fileSize == 0L) 1 else (fileSize + pageSize - 1) / pageSize
    fun pageForOffset(offset: Long, pageSize: Long): Int = if (pageSize <= 0) 0 else (offset / pageSize).toInt()
    // Regex searcher: name + content, invalid regex refused with reason.
    data class SearchHit(val path: APath, val line: Int, val text: String)
    fun compileSearch(pattern: String, regex: Boolean, ignoreCase: Boolean = true): Result<Regex> = try {
        val opts = if (ignoreCase) setOf(RegexOption.IGNORE_CASE) else emptySet()
        Result.success(if (regex) Regex(pattern, opts) else Regex(Regex.escape(pattern), opts))
    } catch (e: Exception) { Result.failure(e) }
    fun searchContent(p: APath, lines: List<String>, rx: Regex, cap: Int = 500): List<SearchHit> =
        lines.withIndex().filter { rx.containsMatchIn(it.value) }.take(cap)
            .map { SearchHit(p, it.index + 1, it.value.take(200)) }
    fun searchNames(paths: List<APath>, rx: Regex): List<APath> = paths.filter { rx.containsMatchIn(it.name()) }
    // App manager ops + install inspector/plan.
    enum class AppOp { DISABLE, EXPORT_APK, CLEAR_CACHE, UNINSTALL, ENABLE }
    fun appOpPlan(op: AppOp, pkg: String, isSystem: Boolean, confirmed: Boolean): String = when {
        pkg.isBlank() -> "refused:blank-package"
        op == AppOp.UNINSTALL && isSystem -> "plan:uninstall-for-user-0:$pkg" // reversible
        op == AppOp.UNINSTALL && !confirmed -> "refused:needs-confirm"
        else -> "plan:${op.name.lowercase()}:$pkg"
    }
    data class InstallPlan(val format: String, val splits: Int, val needsConfirm: Boolean, val verdict: String)
    fun installInspector(fileName: String, entryNames: List<String>): InstallPlan {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        val splits = entryNames.count { it.endsWith(".apk") }
        return when {
            ext == "apk" -> InstallPlan("apk", 1, true, "single-apk")
            ext in setOf("apks", "xapk", "apkm") ->
                InstallPlan(ext, splits, true, if (splits > 0) "split-set" else "refused:no-apk-inside")
            else -> InstallPlan(ext, 0, false, "refused:unknown-format")
        }
    }
    // Documents-provider face: roots exposed to system picker.
    data class DocRoot(val id: String, val title: String, val path: APath, val writable: Boolean)
    fun docRoots(localRoots: List<APath>, safRoots: List<APath>): List<DocRoot> =
        (localRoots.map { DocRoot("local:${it.raw}", it.name(), it, true) } +
         safRoots.map { DocRoot("saf:${it.raw}", it.name(), it, false) }).distinctBy { it.id }
    // Workspace: browser-like tabs, multi-pane, templates, history.
    data class Tab(val id: Int, val path: APath, val history: List<APath> = listOf(path), val histIndex: Int = 0) {
        fun navigate(p: APath): Tab = copy(path = p, history = history.take(histIndex + 1) + p, histIndex = histIndex + 1)
        fun back(): Tab = if (histIndex > 0) copy(histIndex = histIndex - 1, path = history[histIndex - 1]) else this
        fun forward(): Tab = if (histIndex < history.lastIndex)
            copy(histIndex = histIndex + 1, path = history[histIndex + 1]) else this
    }
    class Workspace(val panes: Int = 1) {
        private val tabs = mutableListOf<Tab>(); var activeId: Int = -1; private set
        private var nextId = 1
        fun open(p: APath): Tab = Tab(nextId++, p).also { tabs += it; activeId = it.id }
        fun close(id: Int) { tabs.removeAll { it.id == id }; if (activeId == id) activeId = tabs.lastOrNull()?.id ?: -1 }
        fun active(): Tab? = tabs.firstOrNull { it.id == activeId }
        fun tabs(): List<Tab> = tabs.toList()
        fun paneLayout(widthDp: Int): Int = when { widthDp >= 840 -> minOf(panes, 3); widthDp >= 600 -> minOf(panes, 2); else -> 1 }
    }
    data class Template(val name: String, val entries: List<String>) // relative paths, dirs end /
    fun templatePlan(t: Template, dest: APath): List<APath> =
        t.entries.filter { !it.contains("..") }.map { dest.child(it.trimEnd('/')) }
    class History(private val cap: Int = 200) {
        private val items = ArrayDeque<APath>()
        fun visit(p: APath) { items.remove(p); items.addLast(p); while (items.size > cap) items.removeFirst() }
        fun recent(n: Int): List<APath> = items.reversed().take(n)
    }
    // Viewer/saver dispatch by extension.
    fun viewerKind(p: APath): String = when (p.extension()) {
        "txt", "md", "log", "json", "xml", "kt", "java", "py" -> "text-editor"
        "png", "jpg", "jpeg", "webp", "gif" -> "image"
        "mp4", "mkv", "webm" -> "video"; "mp3", "ogg", "wav" -> "audio"
        "pdf" -> "pdf"; else -> if (p.isArchive()) "archive-browser" else "external"
    }
}
