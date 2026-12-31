package com.zachery.omnidevient.absorb.parity

/**
 * WIDGET HOST CORE — AppWidgetHost binding lifecycle + grid math
 * (parity row N5 Nexus "widgets row" DESIGN-ONLY = status cards;
 * also the Create-My-Widget queued row's spec parser).
 * Mechanism: host allocates widget id -> bind provider (permission
 * if not pre-bound) -> optional configure activity -> create host
 * view -> provider updates on period / explicit request; resize
 * reports min/max dp to provider. Pure state machine; shell drives
 * AppWidgetManager/AppWidgetHost with these decisions.
 */
object WidgetHostCore {
    enum class BindState { ALLOCATED, BIND_REQUESTED, BOUND, CONFIGURING, LIVE, FAILED, DELETED }
    data class WidgetBinding(
        val widgetId: Int, val providerPackage: String, val providerClass: String,
        var state: BindState = BindState.ALLOCATED,
        var cellX: Int = 0, var cellY: Int = 0, var spanX: Int = 2, var spanY: Int = 2,
        var lastUpdateMs: Long = 0, var updatePeriodMs: Long = 30 * 60_000,
        var failureReason: String? = null,
    )
    /** Legal transitions; illegal ones refused with reason (no silent state). */
    fun transition(b: WidgetBinding, to: BindState, reason: String? = null): Boolean {
        val legal = mapOf(
            BindState.ALLOCATED to setOf(BindState.BIND_REQUESTED, BindState.BOUND, BindState.FAILED, BindState.DELETED),
            BindState.BIND_REQUESTED to setOf(BindState.BOUND, BindState.FAILED, BindState.DELETED),
            BindState.BOUND to setOf(BindState.CONFIGURING, BindState.LIVE, BindState.FAILED, BindState.DELETED),
            BindState.CONFIGURING to setOf(BindState.LIVE, BindState.FAILED, BindState.DELETED),
            BindState.LIVE to setOf(BindState.CONFIGURING, BindState.FAILED, BindState.DELETED),
            BindState.FAILED to setOf(BindState.ALLOCATED, BindState.DELETED),
            BindState.DELETED to emptySet(),
        )
        if (to !in (legal[b.state] ?: emptySet())) return false
        b.state = to; if (to == BindState.FAILED) b.failureReason = reason
        return true
    }
    /** Provider update due? Android floor: period <30min is clamped by system. */
    fun updateDue(b: WidgetBinding, nowMs: Long): Boolean =
        b.state == BindState.LIVE && nowMs - b.lastUpdateMs >= maxOf(b.updatePeriodMs, 30 * 60_000L)
    fun markUpdated(b: WidgetBinding, nowMs: Long) { b.lastUpdateMs = nowMs }

    // ---- grid math (launcher cells) ----
    data class Grid(val cols: Int, val rows: Int)
    fun overlaps(a: WidgetBinding, b: WidgetBinding): Boolean =
        a.widgetId != b.widgetId &&
            a.cellX < b.cellX + b.spanX && b.cellX < a.cellX + a.spanX &&
            a.cellY < b.cellY + b.spanY && b.cellY < a.cellY + a.spanY
    fun fits(grid: Grid, b: WidgetBinding, others: List<WidgetBinding>): Boolean =
        b.cellX >= 0 && b.cellY >= 0 && b.cellX + b.spanX <= grid.cols && b.cellY + b.spanY <= grid.rows &&
            others.none { overlaps(b, it) }
    /** First free position for span, row-major; null = grid full. */
    fun firstFreeCell(grid: Grid, spanX: Int, spanY: Int, others: List<WidgetBinding>): Pair<Int, Int>? {
        val probe = WidgetBinding(-1, "", "", spanX = spanX, spanY = spanY)
        for (y in 0..grid.rows - spanY) for (x in 0..grid.cols - spanX) {
            probe.cellX = x; probe.cellY = y
            if (fits(grid, probe, others)) return x to y
        }
        return null
    }
    /** Resize clamp to provider min/max spans and grid bounds. */
    fun clampSpan(spanX: Int, spanY: Int, minX: Int, minY: Int, maxX: Int, maxY: Int, grid: Grid): Pair<Int, Int> =
        spanX.coerceIn(minX, minOf(maxX, grid.cols)) to spanY.coerceIn(minY, minOf(maxY, grid.rows))
    /** dp size reported to provider for a span (cell dp + gaps). */
    fun sizeDp(span: Int, cellDp: Int, gapDp: Int): Int = span * cellDp + (span - 1) * gapDp

    // ---- Create-My-Widget: plain-language spec -> data binding plan ----
    enum class DataSource { BATTERY, STORAGE, CLOCK, CALENDAR_NEXT, NOTIFICATION_COUNT, SENSOR, CUSTOM_TEXT }
    data class WidgetSpec(val title: String, val sources: List<DataSource>, val refreshMinutes: Int, val spanX: Int, val spanY: Int)
    /**
     * Deterministic description parser (no model): keyword -> source.
     * Unknown descriptions yield CUSTOM_TEXT with the words as title —
     * never invents a data source it cannot bind.
     */
    fun parseDescription(description: String): WidgetSpec {
        val d = description.lowercase()
        val sources = mutableListOf<DataSource>()
        if (listOf("battery", "charge").any { it in d }) sources += DataSource.BATTERY
        if (listOf("storage", "space", "disk").any { it in d }) sources += DataSource.STORAGE
        if (listOf("clock", "time", "date").any { it in d }) sources += DataSource.CLOCK
        if (listOf("calendar", "next event", "appointment").any { it in d }) sources += DataSource.CALENDAR_NEXT
        if (listOf("notification", "badge", "unread").any { it in d }) sources += DataSource.NOTIFICATION_COUNT
        if (listOf("temperature", "compass", "altitude", "sensor", "pressure").any { it in d }) sources += DataSource.SENSOR
        if (sources.isEmpty()) sources += DataSource.CUSTOM_TEXT
        val refresh = Regex("""every\s+(\d+)\s*(min|hour)""").find(d)?.let {
            val n = it.groupValues[1].toInt(); if (it.groupValues[2] == "hour") n * 60 else n
        } ?: 30
        val big = listOf("big", "large", "full").any { it in d }
        return WidgetSpec(
            title = description.trim().replaceFirstChar { it.uppercase() }.take(48),
            sources = sources, refreshMinutes = refresh.coerceAtLeast(1),
            spanX = if (big) 4 else 2, spanY = if (big) 2 else 1,
        )
    }
}
