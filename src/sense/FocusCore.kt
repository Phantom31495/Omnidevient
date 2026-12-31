package com.zachery.omnidevient.sense

import kotlin.math.abs

/** Pure traversal logic — headless-tested (FocusCoreTest). */
object FocusCore {
    data class Endpoint(
        val id: String, val label: String,
        val left: Int, val top: Int, val right: Int, val bottom: Int,
        val clickable: Boolean, val longClickable: Boolean,
        val focusable: Boolean, val editable: Boolean
    ) {
        val cx get() = (left + right) / 2
        val cy get() = (top + bottom) / 2
        val readout get() = "${id.ifEmpty { "(no id)" }} · $label"
    }

    /** Reading order: rows top-to-bottom (row = overlapping
     *  vertical bands within tolerance), left-to-right in row. */
    fun readingOrder(items: List<Endpoint>): List<Endpoint> {
        val sorted = items.sortedWith(compareBy({ it.top }, { it.left }))
        val rows = mutableListOf<MutableList<Endpoint>>()
        for (e in sorted) {
            val row = rows.lastOrNull()
            val anchor = row?.firstOrNull()
            if (anchor != null && e.top < anchor.bottom &&
                e.bottom > anchor.top) row.add(e)
            else rows.add(mutableListOf(e))
        }
        return rows.flatMap { it.sortedBy { e -> e.left } }
    }

    fun step(items: List<Endpoint>, current: Int, dir: Int): Int {
        if (items.isEmpty()) return -1
        if (current !in items.indices) return if (dir >= 0) 0 else items.size - 1
        return (current + dir).mod(items.size)
    }

    enum class Dir { UP, DOWN, LEFT, RIGHT }

    /** Arrow-key jump: candidates strictly in that hemisphere from
     *  current centre; score = primary-axis distance + 2×
     *  perpendicular offset (nearest aligned wins). -1 = none. */
    fun directional(items: List<Endpoint>, current: Int, dir: Dir): Int {
        if (current !in items.indices) return if (items.isEmpty()) -1 else 0
        val c = items[current]
        var best = -1; var bestScore = Int.MAX_VALUE
        for ((i, e) in items.withIndex()) {
            if (i == current) continue
            val dx = e.cx - c.cx; val dy = e.cy - c.cy
            val primary: Int; val perp: Int
            when (dir) {
                Dir.RIGHT -> { if (dx <= 0) continue; primary = dx; perp = abs(dy) }
                Dir.LEFT -> { if (dx >= 0) continue; primary = -dx; perp = abs(dy) }
                Dir.DOWN -> { if (dy <= 0) continue; primary = dy; perp = abs(dx) }
                Dir.UP -> { if (dy >= 0) continue; primary = -dy; perp = abs(dx) }
            }
            val score = primary + 2 * perp
            if (score < bestScore) { bestScore = score; best = i }
        }
        return best
    }
}

