package com.zachery.omnidevient.absorb.removed

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * PXS DESKTOP windows/taskbar mechanism core (com.bytenine.pxsdesktop,
 * REMOVE 2026-12-23; windows/taskbar/desktop-icons to Omni). Mechanism
 * from class inventory of pulled APK (576 pxsdesktop classes:
 * WindowManager/WindowState/WindowSnap/WindowOverview, DockAutoHide/
 * DockOverflow/DockReorder/DockPreview, DeskIcons, ShowDesktop,
 * MinimizedSidebar, Placement). Scope per task = windows/taskbar/icons,
 * not its bundled apps/games/display hosts. Fresh house code, proprietary
 * mechanism only, no verbatim. Pure Kotlin, headless-tested.
 */
object PxsDesktopCore {

    data class Rect(val x: Int, val y: Int, val w: Int, val h: Int) {
        val right get() = x + w; val bottom get() = y + h
        fun contains(px: Int, py: Int) = px in x until right && py in y until bottom
        fun overlapArea(o: Rect): Int {
            val ow = min(right, o.right) - max(x, o.x)
            val oh = min(bottom, o.bottom) - max(y, o.y)
            return if (ow <= 0 || oh <= 0) 0 else ow * oh
        }
    }

    enum class WinState { NORMAL, MINIMIZED, MAXIMIZED, SNAPPED_LEFT, SNAPPED_RIGHT }
    data class Window(val id: String, val title: String, val bounds: Rect,
        val state: WinState = WinState.NORMAL, val z: Int = 0,
        val restoreBounds: Rect? = null, val pinned: Boolean = false)

    data class Desktop(val windows: List<Window>, val focusedId: String?,
                       val workArea: Rect)

    fun open(d: Desktop, w: Window): Desktop {
        val z = (d.windows.maxOfOrNull { it.z } ?: -1) + 1
        val placed = w.copy(bounds = clampToWork(w.bounds, d.workArea), z = z)
        return d.copy(windows = d.windows.filter { it.id != w.id } + placed, focusedId = w.id)
    }
    fun close(d: Desktop, id: String): Desktop {
        val rest = d.windows.filter { it.id != id }
        val focus = if (d.focusedId == id)
            rest.filter { it.state != WinState.MINIMIZED }.maxByOrNull { it.z }?.id else d.focusedId
        return d.copy(windows = rest, focusedId = focus)
    }
    /** Focus raises z above all (pinned windows stay above unpinned). */
    fun focus(d: Desktop, id: String): Desktop {
        val target = d.windows.firstOrNull { it.id == id } ?: return d
        val z = (d.windows.maxOfOrNull { it.z } ?: 0) + 1
        val wins = d.windows.map {
            if (it.id == id) it.copy(z = z,
                state = if (it.state == WinState.MINIMIZED) WinState.NORMAL else it.state) else it
        }
        return d.copy(windows = wins, focusedId = target.id)
    }
    /** Render/hit order: pinned last (on top), then z ascending. */
    fun stackingOrder(d: Desktop): List<Window> =
        d.windows.sortedWith(compareBy({ it.pinned }, { it.z }))
    fun windowAt(d: Desktop, px: Int, py: Int): Window? =
        stackingOrder(d).lastOrNull { it.state != WinState.MINIMIZED && it.bounds.contains(px, py) }

    fun minimize(d: Desktop, id: String): Desktop {
        val wins = d.windows.map { if (it.id == id) it.copy(state = WinState.MINIMIZED) else it }
        val focus = if (d.focusedId == id)
            wins.filter { it.state != WinState.MINIMIZED }.maxByOrNull { it.z }?.id else d.focusedId
        return d.copy(windows = wins, focusedId = focus)
    }
    fun maximize(d: Desktop, id: String): Desktop = d.copy(windows = d.windows.map {
        if (it.id == id) it.copy(state = WinState.MAXIMIZED, bounds = d.workArea,
                                 restoreBounds = it.restoreBounds ?: it.bounds) else it })
    fun restore(d: Desktop, id: String): Desktop = d.copy(windows = d.windows.map {
        if (it.id == id) it.copy(state = WinState.NORMAL,
            bounds = it.restoreBounds ?: it.bounds, restoreBounds = null) else it })

    /** Show-desktop: minimize all; second call restores the set. */
    fun showDesktop(d: Desktop): Pair<Desktop, Set<String>> {
        val visible = d.windows.filter { it.state != WinState.MINIMIZED }.map { it.id }.toSet()
        return d.copy(windows = d.windows.map { it.copy(state = WinState.MINIMIZED) },
                      focusedId = null) to visible
    }
    fun unshowDesktop(d: Desktop, ids: Set<String>): Desktop =
        d.copy(windows = d.windows.map {
            if (it.id in ids && it.state == WinState.MINIMIZED) it.copy(state = WinState.NORMAL) else it })

    // ---- Drag / resize / snap -----------------------------------------------------
    fun clampToWork(r: Rect, work: Rect, titleBarPx: Int = 48): Rect {
        val w = min(r.w, work.w); val h = min(r.h, work.h)
        val x = r.x.coerceIn(work.x - w + 80, work.right - 80)   // keep a grab strip
        val y = r.y.coerceIn(work.y, work.bottom - titleBarPx)   // title bar reachable
        return Rect(x, y, w, h)
    }
    fun drag(d: Desktop, id: String, dx: Int, dy: Int): Desktop = d.copy(windows = d.windows.map {
        if (it.id == id && it.state == WinState.NORMAL)
            it.copy(bounds = clampToWork(it.bounds.copy(x = it.bounds.x + dx, y = it.bounds.y + dy), d.workArea))
        else it })
    enum class Edge { LEFT, RIGHT, TOP, BOTTOM, TOP_LEFT, TOP_RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT }
    fun resize(r: Rect, edge: Edge, dx: Int, dy: Int, minW: Int = 240, minH: Int = 160): Rect {
        var x = r.x; var y = r.y; var w = r.w; var h = r.h
        when (edge) {
            Edge.LEFT, Edge.TOP_LEFT, Edge.BOTTOM_LEFT -> { x += dx; w -= dx }
            Edge.RIGHT, Edge.TOP_RIGHT, Edge.BOTTOM_RIGHT -> w += dx
            else -> {}
        }
        when (edge) {
            Edge.TOP, Edge.TOP_LEFT, Edge.TOP_RIGHT -> { y += dy; h -= dy }
            Edge.BOTTOM, Edge.BOTTOM_LEFT, Edge.BOTTOM_RIGHT -> h += dy
            else -> {}
        }
        if (w < minW) { if (x != r.x) x -= (minW - w); w = minW }
        if (h < minH) { if (y != r.y) y -= (minH - h); h = minH }
        return Rect(x, y, w, h)
    }
    /** Edge snap zones while dragging: left/right half, top maximize. */
    fun snapZone(px: Int, py: Int, work: Rect, thresholdPx: Int = 24): WinState? = when {
        py <= work.y + thresholdPx -> WinState.MAXIMIZED
        px <= work.x + thresholdPx -> WinState.SNAPPED_LEFT
        px >= work.right - thresholdPx -> WinState.SNAPPED_RIGHT
        else -> null
    }
    fun snapBounds(state: WinState, work: Rect): Rect = when (state) {
        WinState.SNAPPED_LEFT -> Rect(work.x, work.y, work.w / 2, work.h)
        WinState.SNAPPED_RIGHT -> Rect(work.x + work.w / 2, work.y, work.w - work.w / 2, work.h)
        WinState.MAXIMIZED -> work
        else -> work
    }
    fun applySnap(d: Desktop, id: String, state: WinState): Desktop = d.copy(windows = d.windows.map {
        if (it.id == id) it.copy(state = state, bounds = snapBounds(state, d.workArea),
                                 restoreBounds = it.restoreBounds ?: it.bounds) else it })

    /** Cascade placement for a new window (offset steps, wrap). */
    fun cascadeBounds(index: Int, work: Rect, w: Int, h: Int, step: Int = 36): Rect {
        val spanX = max(1, work.w - w); val spanY = max(1, work.h - h)
        val off = (index * step)
        return Rect(work.x + off % spanX, work.y + off % spanY, w, h)
    }

    // ---- Window overview (exposé grid) -----------------------------------------------
    fun overviewLayout(count: Int, work: Rect, gap: Int = 16): List<Rect> {
        if (count == 0) return emptyList()
        val cols = ceil(sqrt(count.toDouble())).toInt()
        val rows = ceil(count.toDouble() / cols).toInt()
        val cellW = (work.w - gap * (cols + 1)) / cols
        val cellH = (work.h - gap * (rows + 1)) / rows
        return (0 until count).map { i ->
            Rect(work.x + gap + (i % cols) * (cellW + gap),
                 work.y + gap + (i / cols) * (cellH + gap), cellW, cellH)
        }
    }

    // ---- Taskbar / dock ------------------------------------------------------------------
    data class DockItem(val id: String, val label: String, val running: Boolean,
                        val focused: Boolean = false, val pinned: Boolean = false)
    /** Dock from windows: pinned first (kept order), running unpinned appended. */
    fun dockItems(d: Desktop, pinnedIds: List<String>): List<DockItem> {
        val byId = d.windows.associateBy { it.id }
        val pinned = pinnedIds.map { pid ->
            DockItem(pid, byId[pid]?.title ?: pid, pid in byId, d.focusedId == pid, pinned = true) }
        val running = d.windows.filter { it.id !in pinnedIds }
            .sortedBy { it.z }
            .map { DockItem(it.id, it.title, true, d.focusedId == it.id) }
        return pinned + running
    }
    /** Overflow: items that fit + count collapsed into overflow button. */
    fun dockOverflow(itemCount: Int, barWidthPx: Int, itemPx: Int, reservedPx: Int = 120): Pair<Int, Int> {
        val fit = max(0, (barWidthPx - reservedPx) / max(1, itemPx))
        return if (itemCount <= fit) itemCount to 0 else max(0, fit - 1) to (itemCount - max(0, fit - 1))
    }
    fun dockReorder(ids: List<String>, from: Int, to: Int): List<String> {
        if (from !in ids.indices || to !in ids.indices || from == to) return ids
        val m = ids.toMutableList(); val item = m.removeAt(from); m.add(to, item); return m
    }
    /** Auto-hide: show when pointer in reveal strip or dock hovered/focused. */
    fun dockVisible(autoHide: Boolean, pointerY: Int, screenH: Int,
                    revealPx: Int = 6, hovered: Boolean = false): Boolean =
        !autoHide || hovered || pointerY >= screenH - revealPx
    /** Magnification scale by pointer distance (dock preview/zoom). */
    fun dockMagnify(distancePx: Float, radiusPx: Float = 90f, maxScale: Float = 1.6f): Float {
        if (distancePx >= radiusPx) return 1f
        val t = 1f - distancePx / radiusPx
        return 1f + (maxScale - 1f) * t * t
    }
    /** Click taskbar item: focus if not focused, minimize if focused. */
    enum class DockClick { FOCUS, MINIMIZE, LAUNCH }
    fun dockClick(item: DockItem): DockClick = when {
        !item.running -> DockClick.LAUNCH
        item.focused -> DockClick.MINIMIZE
        else -> DockClick.FOCUS
    }

    // ---- Desktop icons ---------------------------------------------------------------------
    data class DeskIcon(val id: String, val label: String, val col: Int, val row: Int)
    fun iconGrid(work: Rect, cellW: Int, cellH: Int): Pair<Int, Int> =
        max(1, work.w / cellW) to max(1, work.h / cellH)
    /** First free cell column-major (icons fill down then across). */
    fun firstFreeCell(icons: List<DeskIcon>, cols: Int, rows: Int): Pair<Int, Int>? {
        val taken = icons.map { it.col to it.row }.toSet()
        for (c in 0 until cols) for (r in 0 until rows)
            if ((c to r) !in taken) return c to r
        return null
    }
    /** Snap a drop point to a cell; occupied cell -> swap target reported. */
    fun dropCell(px: Int, py: Int, work: Rect, cellW: Int, cellH: Int,
                 icons: List<DeskIcon>, movingId: String): Pair<Pair<Int, Int>, String?> {
        val colsRows = iconGrid(work, cellW, cellH)
        val col = ((px - work.x) / cellW).coerceIn(0, colsRows.first - 1)
        val row = ((py - work.y) / cellH).coerceIn(0, colsRows.second - 1)
        val occupant = icons.firstOrNull { it.col == col && it.row == row && it.id != movingId }?.id
        return (col to row) to occupant
    }
    /** Drop onto another icon (centre distance < threshold) = make folder. */
    fun dropMakesFolder(px: Int, py: Int, target: Rect, thresholdPx: Int = 28): Boolean {
        val cx = target.x + target.w / 2; val cy = target.y + target.h / 2
        return abs(px - cx) <= thresholdPx && abs(py - cy) <= thresholdPx
    }
    fun sortIcons(icons: List<DeskIcon>, cols: Int, rows: Int): List<DeskIcon> {
        val sorted = icons.sortedBy { it.label.lowercase() }
        return sorted.mapIndexed { i, icon ->
            icon.copy(col = (i / rows).coerceAtMost(cols - 1), row = i % rows) }
    }
}
