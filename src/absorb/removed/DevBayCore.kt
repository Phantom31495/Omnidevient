package com.zachery.omnidevient.absorb.removed

import kotlin.math.max

/**
 * DEVBAY LAUNCHER mechanism core (com.devbay.launcher, REMOVE 2026-12-23,
 * setup-preserve). Mechanism extracted from class inventory of the pulled
 * APK (338 classes: AppSectioner, FuzzyMatcher, AppFolder/FolderRepository,
 * GestureAction/Codec, QuickToggleChip/SystemToggleRepository,
 * GitHubApiClient/WatchedRepo, VaultCrypto/BiometricAuthenticator,
 * ClipboardRepository, IconPackParser, WidgetRepository,
 * NotificationBadgeStore, DumpsysLogViewer, AppCacheStore) — fresh house
 * code, no verbatim code (licence unknown). Pure Kotlin, headless-tested.
 * Android shell (grid rendering, Shizuku exec, biometric prompt, workers)
 * binds to these decisions; it does not re-decide them.
 */
object DevBayCore {

    data class AppEntry(
        val pkg: String, val label: String, val category: String = "",
        val launchCount: Int = 0, val lastUsedMs: Long = 0L,
        val badge: Int = 0, val hidden: Boolean = false, val vaulted: Boolean = false
    )

    // ---- AppSectioner: categorized sectioned grid -------------------------
    enum class LayoutMode { SECTIONED, FLAT_GRID, LIST }
    data class Section(val title: String, val apps: List<AppEntry>)

    /** Category order is user preference first, then alpha; uncategorized
     *  sink to "Other" last. Hidden/vaulted never render on home. */
    fun sectionize(apps: List<AppEntry>, preferredOrder: List<String>,
                   mode: LayoutMode = LayoutMode.SECTIONED): List<Section> {
        val visible = apps.filter { !it.hidden && !it.vaulted }
        if (mode != LayoutMode.SECTIONED) {
            val sorted = if (mode == LayoutMode.LIST) visible.sortedBy { it.label.lowercase() }
                         else visible.sortedWith(compareByDescending<AppEntry> { it.launchCount }
                             .thenBy { it.label.lowercase() })
            return listOf(Section("", sorted))
        }
        val grouped = visible.groupBy { it.category.ifBlank { "Other" } }
        val rank = preferredOrder.withIndex().associate { it.value to it.index }
        return grouped.entries
            .sortedWith(compareBy({ rank[it.key] ?: Int.MAX_VALUE },
                                  { if (it.key == "Other") 1 else 0 }, { it.key.lowercase() }))
            .map { (title, list) -> Section(title,
                list.sortedWith(compareByDescending<AppEntry> { it.launchCount }
                    .thenBy { it.label.lowercase() })) }
    }

    /** Grid geometry: columns from width, cell square, rows needed. */
    fun gridColumns(widthPx: Int, minCellPx: Int, maxCols: Int = 8): Int =
        (widthPx / max(1, minCellPx)).coerceIn(3, maxCols)
    fun gridRows(count: Int, cols: Int): Int = if (count == 0) 0 else (count + cols - 1) / cols

    // ---- Folders -----------------------------------------------------------
    data class Folder(val id: String, val title: String, val pkgs: List<String>)
    fun folderAdd(f: Folder, pkg: String): Folder =
        if (pkg in f.pkgs) f else f.copy(pkgs = f.pkgs + pkg)
    fun folderRemove(f: Folder, pkg: String): Folder = f.copy(pkgs = f.pkgs - pkg)
    /** Folder dissolves when it drops below two apps (launcher convention). */
    fun folderDissolves(f: Folder): Boolean = f.pkgs.size < 2
    fun folderMove(f: Folder, from: Int, to: Int): Folder {
        if (from !in f.pkgs.indices || to !in f.pkgs.indices || from == to) return f
        val m = f.pkgs.toMutableList(); val item = m.removeAt(from); m.add(to, item)
        return f.copy(pkgs = m)
    }
    /** 2x2 mini preview = first four members that still exist. */
    fun folderPreview(f: Folder, installed: Set<String>): List<String> =
        f.pkgs.filter { it in installed }.take(4)

    // ---- Recent apps row ----------------------------------------------------
    fun recents(apps: List<AppEntry>, limit: Int = 8): List<AppEntry> =
        apps.filter { it.lastUsedMs > 0 && !it.hidden }
            .sortedByDescending { it.lastUsedMs }.take(limit)

    // ---- Minimal clock -------------------------------------------------------
    fun clockText(hour24: Int, minute: Int, use24h: Boolean): String =
        if (use24h) "%02d:%02d".format(hour24, minute)
        else "%d:%02d %s".format(if (hour24 % 12 == 0) 12 else hour24 % 12,
                                 minute, if (hour24 < 12) "AM" else "PM")
    /** ms until next minute tick (updater sleeps exactly to boundary). */
    fun msToNextMinute(nowMs: Long): Long = 60_000L - (nowMs % 60_000L)

    // ---- FuzzyMatcher + ranked search items ---------------------------------
    /** Subsequence fuzzy score: -1 no match; bonuses for start-of-word,
     *  consecutive runs, exact prefix; penalty per gap. */
    fun fuzzyScore(query: String, target: String): Int {
        if (query.isEmpty()) return 0
        val q = query.lowercase(); val t = target.lowercase()
        if (t == q) return 10_000
        var score = 0; var ti = 0; var lastHit = -2
        for (qc in q) {
            var found = -1
            while (ti < t.length) { if (t[ti] == qc) { found = ti; ti++; break }; ti++ }
            if (found < 0) return -1
            score += 10
            if (found == lastHit + 1) score += 15                 // consecutive
            if (found == 0 || t[found - 1] in " ._-") score += 20 // word start
            if (lastHit >= 0) score -= (found - lastHit - 1)      // gap penalty
            lastHit = found
        }
        if (t.startsWith(q)) score += 100
        return score - (t.length - q.length)
    }

    data class SearchItem(val app: AppEntry, val score: Int)
    fun search(apps: List<AppEntry>, query: String, limit: Int = 24): List<SearchItem> =
        apps.filter { !it.hidden }
            .map { SearchItem(it, max(fuzzyScore(query, it.label),
                                      fuzzyScore(query, it.pkg.substringAfterLast('.')))) }
            .filter { it.score >= 0 }
            .sortedWith(compareByDescending<SearchItem> { it.score }
                .thenByDescending { it.app.launchCount }.thenBy { it.app.label.lowercase() })
            .take(limit)

    // ---- Command chips --------------------------------------------------------
    enum class ChipCommand { OPEN_SETTINGS, LOCK_SCREEN, TOGGLE_WIFI, TOGGLE_BLUETOOTH,
        TOGGLE_FLASHLIGHT, OPEN_CLIPBOARD, OPEN_VAULT, OPEN_LOGS, REFRESH_APPS, NONE }
    /** Chip text -> command; unknown text falls through to app search. */
    fun chipCommand(text: String): ChipCommand = when (text.trim().lowercase()) {
        "settings" -> ChipCommand.OPEN_SETTINGS
        "lock" -> ChipCommand.LOCK_SCREEN
        "wifi", "wi-fi" -> ChipCommand.TOGGLE_WIFI
        "bluetooth", "bt" -> ChipCommand.TOGGLE_BLUETOOTH
        "flashlight", "torch" -> ChipCommand.TOGGLE_FLASHLIGHT
        "clipboard", "clip" -> ChipCommand.OPEN_CLIPBOARD
        "vault" -> ChipCommand.OPEN_VAULT
        "logs", "logcat" -> ChipCommand.OPEN_LOGS
        "refresh" -> ChipCommand.REFRESH_APPS
        else -> ChipCommand.NONE
    }

    // ---- Gesture zone ---------------------------------------------------------
    enum class GestureDirection { UP, DOWN, LEFT, RIGHT, DOUBLE_TAP, LONG_PRESS }
    enum class GestureAction { NONE, OPEN_SEARCH, OPEN_DRAWER, LOCK, NOTIFICATIONS,
        QUICK_SETTINGS, RECENTS, OPEN_VAULT, OPEN_CLIPBOARD }
    /** Codec: direction->action map persisted as "UP=OPEN_SEARCH;..." */
    fun encodeGestures(map: Map<GestureDirection, GestureAction>): String =
        map.entries.filter { it.value != GestureAction.NONE }
            .sortedBy { it.key.ordinal }.joinToString(";") { "${it.key}=${it.value}" }
    fun decodeGestures(s: String): Map<GestureDirection, GestureAction> =
        s.split(';').mapNotNull { part ->
            val kv = part.split('=', limit = 2); if (kv.size != 2) return@mapNotNull null
            val d = runCatching { GestureDirection.valueOf(kv[0].trim()) }.getOrNull()
            val a = runCatching { GestureAction.valueOf(kv[1].trim()) }.getOrNull()
            if (d == null || a == null) null else d to a
        }.toMap()
    /** Swipe classification with slop + axis dominance. */
    fun classifySwipe(dx: Float, dy: Float, slopPx: Float): GestureDirection? {
        val ax = kotlin.math.abs(dx); val ay = kotlin.math.abs(dy)
        if (max(ax, ay) < slopPx) return null
        return if (ax > ay) (if (dx > 0) GestureDirection.RIGHT else GestureDirection.LEFT)
               else (if (dy > 0) GestureDirection.DOWN else GestureDirection.UP)
    }

    // ---- Quick toggles via privileged shell ----------------------------------
    enum class ToggleType { WIFI, BLUETOOTH, AIRPLANE, DND, FLASHLIGHT, ROTATION, LOCATION }
    /** Shell command pair (read state / set state) per toggle — the shell
     *  rung executes these; the core owns the exact strings. */
    fun toggleReadCommand(t: ToggleType): String = when (t) {
        ToggleType.WIFI -> "settings get global wifi_on"
        ToggleType.BLUETOOTH -> "settings get global bluetooth_on"
        ToggleType.AIRPLANE -> "settings get global airplane_mode_on"
        ToggleType.DND -> "settings get global zen_mode"
        ToggleType.FLASHLIGHT -> "cmd statusbar get-flashlight"
        ToggleType.ROTATION -> "settings get system accelerometer_rotation"
        ToggleType.LOCATION -> "settings get secure location_mode"
    }
    fun toggleWriteCommand(t: ToggleType, on: Boolean): String {
        val v = if (on) 1 else 0
        return when (t) {
            ToggleType.WIFI -> "svc wifi ${if (on) "enable" else "disable"}"
            ToggleType.BLUETOOTH -> "svc bluetooth ${if (on) "enable" else "disable"}"
            ToggleType.AIRPLANE -> "settings put global airplane_mode_on $v"
            ToggleType.DND -> "settings put global zen_mode ${if (on) 1 else 0}"
            ToggleType.FLASHLIGHT -> "cmd statusbar ${if (on) "expand" else "collapse"}-notifications"
            ToggleType.ROTATION -> "settings put system accelerometer_rotation $v"
            ToggleType.LOCATION -> "settings put secure location_mode ${if (on) 3 else 0}"
        }
    }
    fun parseToggleState(t: ToggleType, raw: String): Boolean {
        val s = raw.trim()
        return when (t) {
            ToggleType.LOCATION -> s.toIntOrNull()?.let { it != 0 } ?: false
            else -> s == "1" || s.equals("true", true) || s.equals("on", true)
        }
    }

    // ---- GitHub watched repos --------------------------------------------------
    data class WatchedRepo(val owner: String, val repo: String,
        val lastReleaseTag: String = "", val lastPushMs: Long = 0L, val stars: Int = 0)
    fun repoKey(r: WatchedRepo) = "${r.owner}/${r.repo}".lowercase()
    /** New-release detection: tag changed and non-empty. */
    fun hasNewRelease(old: WatchedRepo, freshTag: String): Boolean =
        freshTag.isNotBlank() && freshTag != old.lastReleaseTag
    /** Sync due: interval elapsed (worker/scheduler decision). */
    fun syncDue(lastSyncMs: Long, nowMs: Long, intervalMs: Long): Boolean =
        nowMs - lastSyncMs >= intervalMs
    fun sortWatched(repos: List<WatchedRepo>): List<WatchedRepo> =
        repos.sortedWith(compareByDescending<WatchedRepo> { it.lastPushMs }.thenBy { repoKey(it) })

    // ---- Vault gate --------------------------------------------------------------
    enum class VaultState { UNSET, LOCKED, UNLOCKED }
    /** Unlock window: biometric success opens for windowMs; expiry re-locks.
     *  Failed attempts back off exponentially (cap 5 min). */
    fun vaultState(hasPassword: Boolean, unlockedUntilMs: Long, nowMs: Long): VaultState = when {
        !hasPassword -> VaultState.UNSET
        nowMs < unlockedUntilMs -> VaultState.UNLOCKED
        else -> VaultState.LOCKED
    }
    fun vaultBackoffMs(failedAttempts: Int): Long =
        if (failedAttempts <= 2) 0L
        else minOf(300_000L, 5_000L shl minOf(6, failedAttempts - 3))
    fun vaultApps(apps: List<AppEntry>): List<AppEntry> =
        apps.filter { it.vaulted }.sortedBy { it.label.lowercase() }

    // ---- Clipboard history ---------------------------------------------------------
    data class ClipEntry(val text: String, val atMs: Long, val pinned: Boolean = false)
    /** New clip: dedupe to front, cap history, pinned survive eviction. */
    fun clipAdd(history: List<ClipEntry>, text: String, nowMs: Long, cap: Int = 50): List<ClipEntry> {
        if (text.isBlank()) return history
        val rest = history.filter { it.text != text }
        val merged = listOf(ClipEntry(text, nowMs,
            history.firstOrNull { it.text == text }?.pinned ?: false)) + rest
        if (merged.size <= cap) return merged
        val pinned = merged.filter { it.pinned }
        val unpinned = merged.filter { !it.pinned }.take(max(0, cap - pinned.size))
        return (pinned + unpinned).sortedByDescending { it.atMs }
    }

    // ---- Icon packs (appfilter.xml) -------------------------------------------------
    /** Parse <item component="ComponentInfo{pkg/cls}" drawable="name"/> lines. */
    fun parseAppFilter(xml: String): Map<String, String> {
        val item = Regex("""component="ComponentInfo\{([^/}]+)/[^}]*\}"\s+drawable="([^"]+)"""")
        return item.findAll(xml).associate { it.groupValues[1] to it.groupValues[2] }
    }
    fun iconFor(pkg: String, pack: Map<String, String>): String? = pack[pkg]

    // ---- Widgets / settings shortcuts / badges / themes ------------------------------
    data class WidgetEntry(val providerPkg: String, val label: String,
        val minW: Int, val minH: Int)
    fun widgetsFitting(widgets: List<WidgetEntry>, cols: Int, rows: Int): List<WidgetEntry> =
        widgets.filter { it.minW in 1..cols && it.minH in 1..rows }
            .sortedBy { it.label.lowercase() }

    data class SettingsShortcut(val id: String, val label: String, val action: String)
    val settingsShortcuts = listOf(
        SettingsShortcut("wifi", "Wi-Fi", "android.settings.WIFI_SETTINGS"),
        SettingsShortcut("bluetooth", "Bluetooth", "android.settings.BLUETOOTH_SETTINGS"),
        SettingsShortcut("display", "Display", "android.settings.DISPLAY_SETTINGS"),
        SettingsShortcut("apps", "Apps", "android.settings.APPLICATION_SETTINGS"),
        SettingsShortcut("battery", "Battery", "android.settings.BATTERY_SAVER_SETTINGS"),
        SettingsShortcut("accessibility", "Accessibility", "android.settings.ACCESSIBILITY_SETTINGS")
    )

    /** Badge store: counts per package, cleared on launch. */
    fun badgeApply(apps: List<AppEntry>, counts: Map<String, Int>): List<AppEntry> =
        apps.map { it.copy(badge = counts[it.pkg] ?: 0) }
    fun badgeText(count: Int): String = when { count <= 0 -> ""; count > 99 -> "99+"; else -> "$count" }

    data class ThemeOption(val id: String, val dark: Boolean, val accentArgb: Long)
    fun themeById(id: String, themes: List<ThemeOption>): ThemeOption? =
        themes.firstOrNull { it.id == id } ?: themes.firstOrNull()

    // ---- Log viewer + app cache --------------------------------------------------------
    enum class LogAccessMode { NONE, DUMPSYS, LOGCAT }
    fun filterLogLines(lines: List<String>, needle: String, maxLines: Int = 500): List<String> =
        lines.filter { needle.isBlank() || it.contains(needle, ignoreCase = true) }
            .takeLast(maxLines)
    /** Package-change invalidation: which cached entries must refresh. */
    fun cacheInvalidated(cached: Set<String>, changedPkg: String?, fullRefresh: Boolean): Set<String> =
        when { fullRefresh -> cached; changedPkg == null -> emptySet()
               changedPkg in cached -> setOf(changedPkg); else -> emptySet() }

    // ---- App action sheet ----------------------------------------------------------------
    enum class AppAction { OPEN, APP_INFO, UNINSTALL, ADD_TO_FOLDER, VAULT, HIDE, EXPORT_ICON }
    fun actionsFor(app: AppEntry, isSystem: Boolean): List<AppAction> = buildList {
        add(AppAction.OPEN); add(AppAction.APP_INFO)
        if (!isSystem) add(AppAction.UNINSTALL)
        add(AppAction.ADD_TO_FOLDER)
        add(if (app.vaulted) AppAction.HIDE else AppAction.VAULT)
        add(AppAction.EXPORT_ICON)
    }
}
