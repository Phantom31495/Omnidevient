package com.zachery.omnidevient.absorb.removed

/**
 * GOOD LOCK family mechanism core (REMOVE no-RE per ledger 2026-12-23 —
 * task orders mechanism coded anyway; proprietary Samsung, mechanism
 * only, no verbatim). Live family: Home Up (com.samsung.android.app.
 * homestar), MultiStar (com.samsung.android.multistar), LockStar
 * (com.samsung.systemui.lockstar), NavStar (com.samsung.systemui.
 * navillera); no Good Lock main app present. Each module = settings
 * surface over system knobs; core owns the knob math/validation/codecs,
 * shell applies via settings/secure writes + SystemUI hooks (PARTIAL:
 * some knobs need Samsung framework hooks Omni cannot grant itself).
 */
object GoodLockCore {

    // ---- Home Up (homestar): home grid, folders, backup/restore --------------------
    data class HomeGrid(val cols: Int, val rows: Int, val iconScalePct: Int,
                        val labelHidden: Boolean, val folderGridCols: Int)
    fun validHomeGrid(g: HomeGrid): HomeGrid = g.copy(
        cols = g.cols.coerceIn(3, 9), rows = g.rows.coerceIn(3, 10),
        iconScalePct = g.iconScalePct.coerceIn(60, 140),
        folderGridCols = g.folderGridCols.coerceIn(3, 6))
    fun cellSizePx(screenW: Int, cols: Int, paddingPx: Int): Int =
        maxOf(1, (screenW - paddingPx * 2) / cols.coerceAtLeast(1))
    /** Backup codec: layout entries pkg@page,col,row; restore drops
     *  uninstalled packages and reflows collisions to first free cell. */
    data class Placement(val pkg: String, val page: Int, val col: Int, val row: Int)
    fun encodeLayout(items: List<Placement>): String =
        items.joinToString(";") { "${it.pkg}@${it.page},${it.col},${it.row}" }
    fun decodeLayout(s: String): List<Placement> = s.split(';').mapNotNull { part ->
        val m = Regex("""(.+)@(\d+),(\d+),(\d+)""").matchEntire(part.trim()) ?: return@mapNotNull null
        Placement(m.groupValues[1], m.groupValues[2].toInt(),
                  m.groupValues[3].toInt(), m.groupValues[4].toInt())
    }
    fun restoreLayout(items: List<Placement>, installed: Set<String>,
                      cols: Int, rows: Int): List<Placement> {
        val taken = mutableSetOf<Triple<Int, Int, Int>>(); val out = mutableListOf<Placement>()
        for (p in items.filter { it.pkg in installed }) {
            var placed = p
            if (Triple(p.page, p.col, p.row) in taken || p.col >= cols || p.row >= rows) {
                var found: Placement? = null
                outer@ for (page in p.page..p.page + 4) for (r in 0 until rows) for (c in 0 until cols)
                    if (Triple(page, c, r) !in taken) { found = Placement(p.pkg, page, c, r); break@outer }
                placed = found ?: continue
            }
            taken.add(Triple(placed.page, placed.col, placed.row)); out.add(placed)
        }
        return out
    }
    /** Task-changer style + recents layout choice (Home Up knob). */
    enum class TaskChanger { GRID, LIST, STACK, CAROUSEL }
    fun recentsColumns(style: TaskChanger, landscape: Boolean): Int = when (style) {
        TaskChanger.GRID -> if (landscape) 4 else 2
        TaskChanger.LIST -> 1
        TaskChanger.STACK, TaskChanger.CAROUSEL -> 1
    }

    // ---- MultiStar (multistar): multi-window ------------------------------------------------
    data class MultiWindowPolicy(val forceAllAppsResizable: Boolean,
        val splitScreenRatios: List<Float>, val popUpViewEnabled: Boolean,
        val multiFocusEnabled: Boolean)
    /** Split ratio snap points; drag clamps to [0.2,0.8] with snap. */
    fun snapSplitRatio(ratio: Float, snaps: List<Float> = listOf(0.3f, 0.5f, 0.7f),
                       snapWindow: Float = 0.04f): Float {
        val clamped = ratio.coerceIn(0.2f, 0.8f)
        return snaps.firstOrNull { kotlin.math.abs(it - clamped) <= snapWindow } ?: clamped
    }
    fun splitBounds(workW: Int, workH: Int, ratio: Float, vertical: Boolean):
            Pair<PxsDesktopCore.Rect, PxsDesktopCore.Rect> =
        if (vertical) {
            val topH = (workH * ratio).toInt()
            PxsDesktopCore.Rect(0, 0, workW, topH) to PxsDesktopCore.Rect(0, topH, workW, workH - topH)
        } else {
            val leftW = (workW * ratio).toInt()
            PxsDesktopCore.Rect(0, 0, leftW, workH) to PxsDesktopCore.Rect(leftW, 0, workW - leftW, workH)
        }
    /** Pop-up view: centred floating bounds at scale of work area. */
    fun popUpBounds(workW: Int, workH: Int, scale: Float = 0.72f): PxsDesktopCore.Rect {
        val w = (workW * scale).toInt(); val h = (workH * scale).toInt()
        return PxsDesktopCore.Rect((workW - w) / 2, (workH - h) / 2, w, h)
    }
    /** App-pair launch: two packages + ratio, order preserved. */
    data class AppPair(val first: String, val second: String, val ratio: Float)
    fun validAppPair(p: AppPair): Boolean =
        p.first.isNotBlank() && p.second.isNotBlank() && p.first != p.second

    // ---- LockStar (lockstar): lockscreen clock / notifications / shortcuts ----------------------
    enum class ClockStyle { VERTICAL, HORIZONTAL, ANALOG, MINIMAL }
    data class LockConfig(val clock: ClockStyle, val clockScalePct: Int,
        val showNotifications: Boolean, val notifMaxCount: Int,
        val leftShortcut: String?, val rightShortcut: String?,
        val showMusicWidget: Boolean, val showWeather: Boolean)
    fun validLockConfig(c: LockConfig): LockConfig = c.copy(
        clockScalePct = c.clockScalePct.coerceIn(50, 200),
        notifMaxCount = c.notifMaxCount.coerceIn(0, 10))
    fun clockLines(style: ClockStyle, hour24: Int, minute: Int, use24h: Boolean): List<String> {
        val h = if (use24h) hour24 else if (hour24 % 12 == 0) 12 else hour24 % 12
        return when (style) {
            ClockStyle.VERTICAL -> listOf("%02d".format(h), "%02d".format(minute))
            ClockStyle.HORIZONTAL -> listOf("%d:%02d".format(h, minute))
            ClockStyle.MINIMAL -> listOf("%d:%02d".format(h, minute))
            ClockStyle.ANALOG -> listOf("analog:$h:$minute")
        }
    }
    /** Analog hand angles degrees clockwise from 12. */
    fun analogAngles(hour24: Int, minute: Int, second: Int): Pair<Float, Float> =
        (((hour24 % 12) + minute / 60f) * 30f) to ((minute + second / 60f) * 6f)
    fun visibleNotifications(total: Int, c: LockConfig): Int =
        if (!c.showNotifications) 0 else minOf(total, c.notifMaxCount)
    /** Shortcut swipe: horizontal swipe past threshold from edge fires. */
    fun shortcutFires(dxPx: Float, thresholdPx: Float = 120f): String? = when {
        dxPx >= thresholdPx -> "left"; dxPx <= -thresholdPx -> "right"; else -> null }

    // ---- NavStar (navillera): navigation bar buttons ----------------------------------------------
    enum class NavButton { BACK, HOME, RECENTS, SEARCH, NOTIFICATIONS, SCREENSHOT, NONE }
    data class NavConfig(val buttons: List<NavButton>, val heightDp: Int,
                         val transparent: Boolean, val hideOnHome: Boolean)
    /** Exactly one HOME, BACK+RECENTS present, max 5 slots, no dupes. */
    fun validNavConfig(c: NavConfig): NavConfig {
        val dedup = c.buttons.filter { it != NavButton.NONE }.distinct().toMutableList()
        if (NavButton.HOME !in dedup) dedup.add(minOf(1, dedup.size), NavButton.HOME)
        if (NavButton.BACK !in dedup) dedup.add(0, NavButton.BACK)
        if (NavButton.RECENTS !in dedup) dedup.add(NavButton.RECENTS)
        return c.copy(buttons = dedup.take(5), heightDp = c.heightDp.coerceIn(32, 64))
    }
    fun navButtonAt(c: NavConfig, xFraction: Float): NavButton? {
        if (c.buttons.isEmpty() || xFraction < 0f || xFraction >= 1f) return null
        return c.buttons[(xFraction * c.buttons.size).toInt()]
    }
    /** Gesture-bar vs button mode decision (NavStar coexists with gestures). */
    enum class NavMode { BUTTONS, GESTURES }
    fun navMode(c: NavConfig, gesturesEnabled: Boolean): NavMode =
        if (gesturesEnabled) NavMode.GESTURES else NavMode.BUTTONS

    // ---- Module registry (dedup: one surface, four modules) ------------------------------------------
    data class Module(val id: String, val pkg: String, val knobCount: Int)
    val modules = listOf(
        Module("homeup", "com.samsung.android.app.homestar", 14),
        Module("multistar", "com.samsung.android.multistar", 9),
        Module("lockstar", "com.samsung.systemui.lockstar", 11),
        Module("navstar", "com.samsung.systemui.navillera", 7)
    )
}
