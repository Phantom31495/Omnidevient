package com.zachery.omnidevient.absorb.parity

import kotlin.math.*

/**
 * RADIAL RING CORE — true radial geometry + angular selection
 * (parity rows N24 Hearth "radial ring" DESIGN-ONLY = button row,
 * O12 Ring/Sense pill mechanism). Mechanism: concentric hoops,
 * hub dead-zone, segment = angular wedge between inner/outer
 * radius, thumb-origin expansion, half-off-edge anchoring.
 * Pure math; canvas shell draws wedges from [Segment] layout.
 */
object RadialRingCore {
    data class Segment(val index: Int, val startDeg: Double, val sweepDeg: Double,
                       val innerR: Double, val outerR: Double) {
        val midDeg get() = startDeg + sweepDeg / 2
        fun iconCenter(cx: Double, cy: Double): Pair<Double, Double> {
            val r = (innerR + outerR) / 2; val a = Math.toRadians(midDeg - 90.0)
            return (cx + r * cos(a)) to (cy + r * sin(a))
        }
    }
    /** Equal wedges starting at top, clockwise. Gap shrinks each wedge symmetrically. */
    fun layout(count: Int, innerR: Double, outerR: Double, gapDeg: Double = 2.0): List<Segment> {
        require(count >= 1 && outerR > innerR && innerR >= 0)
        val sweep = 360.0 / count
        return (0 until count).map { i ->
            Segment(i, i * sweep + gapDeg / 2, sweep - gapDeg, innerR, outerR)
        }
    }
    /** Multi-hoop layout: ring 0 innermost. Counts per hoop given. */
    fun hoops(counts: List<Int>, hubR: Double, hoopWidth: Double, gapDeg: Double = 2.0): List<List<Segment>> =
        counts.mapIndexed { ring, count ->
            layout(count, hubR + ring * hoopWidth, hubR + (ring + 1) * hoopWidth, gapDeg)
        }

    /** Angle of point rel centre, degrees clockwise from top, [0,360). */
    fun angleDeg(cx: Double, cy: Double, x: Double, y: Double): Double {
        var d = Math.toDegrees(atan2(y - cy, x - cx)) + 90.0
        d %= 360.0; if (d < 0) d += 360.0; return d
    }
    fun radius(cx: Double, cy: Double, x: Double, y: Double) = hypot(x - cx, y - cy)

    /** Hit test: segment index or -1 (hub dead-zone / outside / in gap). */
    fun hit(segments: List<Segment>, cx: Double, cy: Double, x: Double, y: Double): Int {
        if (segments.isEmpty()) return -1
        val r = radius(cx, cy, x, y)
        val seg = segments.first()
        if (r < seg.innerR || r > seg.outerR) return -1
        val a = angleDeg(cx, cy, x, y)
        return segments.firstOrNull { a >= it.startDeg && a < it.startDeg + it.sweepDeg }?.index ?: -1
    }
    fun hitHoops(hoops: List<List<Segment>>, cx: Double, cy: Double, x: Double, y: Double): Pair<Int, Int>? {
        hoops.forEachIndexed { ring, segs ->
            val idx = hit(segs, cx, cy, x, y); if (idx >= 0) return ring to idx
        }
        return null
    }
    /**
     * Flick selection: direction from hub, magnitude past threshold,
     * nearest segment mid-angle within half-sweep — thumb need not
     * land inside the wedge (hands-first).
     */
    fun flickSelect(segments: List<Segment>, cx: Double, cy: Double, x: Double, y: Double,
                    minDistance: Double): Int {
        if (segments.isEmpty() || radius(cx, cy, x, y) < minDistance) return -1
        val a = angleDeg(cx, cy, x, y)
        val best = segments.minByOrNull { angularDistance(a, it.midDeg) } ?: return -1
        return if (angularDistance(a, best.midDeg) <= 180.0 / segments.size) best.index else -1
    }
    fun angularDistance(a: Double, b: Double): Double {
        var d = abs((a - b) % 360.0); if (d > 180) d = 360 - d; return d
    }
    /**
     * Half-off-edge anchoring (Ringside design): pill centre may sit
     * on the edge so half the ring is off-screen; clamp keeps hub
     * reachable and at least [minVisibleFraction] of diameter visible.
     */
    fun clampCenter(x: Double, y: Double, screenW: Double, screenH: Double,
                    radius: Double, minVisibleFraction: Double = 0.5): Pair<Double, Double> {
        val slack = radius * (1.0 - minVisibleFraction) * 2 - radius // centre may exit by this much
        val minX = -slack; val maxX = screenW + slack
        val minY = 0.0; val maxY = screenH
        return x.coerceIn(minX, maxX) to y.coerceIn(minY, maxY)
    }
    /** Contrast ratio (WCAG) for label-on-ground legibility gate. */
    fun contrastRatio(fgArgb: Long, bgArgb: Long): Double {
        fun lum(c: Long): Double {
            fun ch(v: Long): Double { val s = v / 255.0
                return if (s <= 0.03928) s / 12.92 else ((s + 0.055) / 1.055).pow(2.4) }
            return 0.2126 * ch((c shr 16) and 0xFF) + 0.7152 * ch((c shr 8) and 0xFF) + 0.0722 * ch(c and 0xFF)
        }
        val l1 = lum(fgArgb); val l2 = lum(bgArgb)
        return (max(l1, l2) + 0.05) / (min(l1, l2) + 0.05)
    }
    fun legible(fgArgb: Long, bgArgb: Long, minRatio: Double = 4.5) = contrastRatio(fgArgb, bgArgb) >= minRatio
}
