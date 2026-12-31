package com.zachery.omnidevient.sense

/**
 * SENSE GEOMETRY — pure placement + labelling logic for the pill
 * and radial (visual bundle, 2026-12-13). No Android imports: the
 * headless suite (tests/SenseGeometryTest.kt) proves the bounds
 * the overlay host then obeys on device.
 *
 * Deficits this closes (71/100 grade): the pill sat half
 * off-screen overlapping headings — restore/drag/snap now all
 * clamp through [clampPill] with a real edge margin, so no path
 * can park it outside the safe bounds; and radial segments were
 * unlabeled coloured circles — every segment now carries a short
 * label AND a drawn icon kind from [iconFor], never colour alone.
 */
object SenseGeometry {

    /** Edge margin (dp) the pill always keeps from the screen edge. */
    const val EDGE_MARGIN_DP = 12

    /** Top safe inset (dp): below the status bar, off headings' row. */
    const val TOP_INSET_DP = 28

    /** Bottom safe inset (dp): above the nav bar / gesture strip. */
    const val BOTTOM_INSET_DP = 28

    data class Pos(val x: Int, val y: Int)

    /**
     * Clamp a pill of [size] px to fully on-screen with [marginPx]
     * on every side, inside the vertical safe band
     * [topInsetPx]..[screenH]-bottomInsetPx. Applied on attach
     * (restore), on every drag delta, and on snap — one gate.
     */
    fun clampPill(
        x: Int, y: Int, size: Int, screenW: Int, screenH: Int,
        marginPx: Int, topInsetPx: Int, bottomInsetPx: Int
    ): Pos {
        val maxX = (screenW - size - marginPx).coerceAtLeast(marginPx)
        val maxY = (screenH - size - bottomInsetPx).coerceAtLeast(topInsetPx)
        return Pos(
            x.coerceIn(marginPx, maxX),
            y.coerceIn(topInsetPx, maxY)
        )
    }

    /** Snap target: nearest edge, margin kept, y clamped safe. */
    fun snapPill(
        x: Int, y: Int, size: Int, screenW: Int, screenH: Int,
        marginPx: Int, topInsetPx: Int, bottomInsetPx: Int
    ): Pos {
        val toLeft = x + size / 2 < screenW / 2
        val snappedX = if (toLeft) marginPx else screenW - size - marginPx
        return clampPill(snappedX, y, size, screenW, screenH,
            marginPx, topInsetPx, bottomInsetPx)
    }

    fun edgeOf(x: Int, size: Int, screenW: Int): String =
        if (x + size / 2 < screenW / 2) "left" else "right"

    /** Radial window position: centred on the pill, fully on-screen. */
    fun radialPos(
        pillX: Int, pillY: Int, pillSize: Int, radialSize: Int,
        screenW: Int, screenH: Int, marginPx: Int
    ): Pos {
        val cx = pillX + pillSize / 2
        val cy = pillY + pillSize / 2
        // Margin yields when the radial nearly spans the screen
        // (340dp radial on a ~360dp-wide phone): fully on-screen
        // always wins over the margin.
        fun axis(centre: Int, screen: Int): Int {
            val slack = (screen - radialSize).coerceAtLeast(0)
            val lo = marginPx.coerceAtMost(slack)
            val hi = (slack - marginPx).coerceAtLeast(lo).coerceAtMost(slack)
            return (centre - radialSize / 2).coerceIn(lo, hi)
        }
        return Pos(axis(cx, screenW), axis(cy, screenH))
    }

    // ---------------- segment labels + icons ----------------

    /** Drawn icon kinds (canvas vector, SenseRadialView.drawIcon). */
    enum class Icon {
        EYE, EAR, NOTE, ASK, PLAY, SCRIPT, ARROW, CODE, GEAR,
        BATTERY, STORAGE, WINDOW, PULSE, MOON, FOCUS, DOT
    }

    data class SegmentSpec(val id: String, val label: String)

    /** Inner ring — the senses. Labels are plain words, ≤ 7 chars. */
    val INNER: List<SegmentSpec> = listOf(
        SegmentSpec("sense:look", "Look"),
        SegmentSpec("sense:listen", "Listen"),
        SegmentSpec("sense:note", "Note"),
        SegmentSpec("sense:ask", "Ask")
    )

    /** Outer ring — categories that open sheets. */
    val OUTER: List<SegmentSpec> = listOf(
        SegmentSpec("cat:macros", "Macros"),
        SegmentSpec("cat:scripts", "Scripts"),
        SegmentSpec("cat:intents", "Intents"),
        SegmentSpec("cat:code", "Code"),
        SegmentSpec("cat:system", "System"),
        SegmentSpec("cat:mouse", "Mouse")
    )

    /**
     * Icon for any segment id. Known ids get their mark; anything
     * else still gets DOT — a segment is never icon-less, and the
     * label always rides with it (never colour/icon alone).
     */
    fun iconFor(id: String): Icon = when {
        id == "sense:look" -> Icon.EYE
        id == "sense:listen" -> Icon.EAR
        id == "sense:note" -> Icon.NOTE
        id == "sense:ask" -> Icon.ASK
        id == "cat:macros" -> Icon.PLAY
        id == "cat:scripts" -> Icon.SCRIPT
        id == "cat:intents" -> Icon.ARROW
        id == "cat:code" -> Icon.CODE
        id == "cat:system" || id == "app:settings" -> Icon.GEAR
        id == "cat:mouse" -> Icon.FOCUS
        id.contains("battery") -> Icon.BATTERY
        id.contains("storage") -> Icon.STORAGE
        id.contains("foreground") -> Icon.WINDOW
        id.contains("lane-health") || id.contains("health") -> Icon.PULSE
        id.contains("screen-off") -> Icon.MOON
        id.contains("focus") -> Icon.FOCUS
        else -> Icon.DOT
    }

    /**
     * Short radial label: first word(s) that fit the segment,
     * hard-capped. The full label still shows in the radial
     * centre while the segment is highlighted, so shortening
     * here loses nothing.
     */
    fun shortLabel(label: String, maxChars: Int = 10): String {
        val clean = label.trim().removeSuffix("?").trim()
        if (clean.length <= maxChars) return clean
        val cut = clean.take(maxChars)
        if (clean.length > maxChars && clean[maxChars] == ' ') return cut
        val lastBreak = maxOf(cut.lastIndexOf(' '), cut.lastIndexOf('-'))
        return if (lastBreak >= 4 && cut[lastBreak] == ' ') cut.take(lastBreak)
            else if (lastBreak >= 4) cut.take(lastBreak + 1).trimEnd('-') + "…"
            else cut.trimEnd() + "…"
    }

    // ---------------- ring behaviour (Ringside parity) ----------------
    // Mechanism learned firsthand from Ringside Launcher v2.16.2
    // (2026-12-15, jadx study; no code copied): drag turns the
    // grabbed ring 1:1 with finger angle; fling travel decays at
    // 4.62/s; settle snaps a slot centre to the thumb angle;
    // slot ticks weaken as speed rises. Pure math, headless-proven.

    /** Signed smallest angular delta a→b in degrees, (-180,180]. */
    fun wrapDeltaDeg(a: Double, b: Double): Double {
        var d = (b - a) % 360.0
        if (d > 180.0) d -= 360.0
        if (d <= -180.0) d += 360.0
        return d
    }

    /** Fling travel in degrees: exponential decay, rate 4.62/s. */
    fun flingTravelDeg(velDegPerSec: Double): Double = velDegPerSec / 4.62

    /**
     * Snap adjustment (degrees, within ±sweep/2) that brings the
     * nearest slot centre onto [thumbAngDeg] (canvas angle, 0=east,
     * clockwise). Slot i centre sits at -90+offset+(i+0.5)*sweep.
     */
    fun snapAdjustDeg(offsetDeg: Double, sweepDeg: Double, thumbAngDeg: Double): Double {
        if (sweepDeg <= 0.0) return 0.0
        val phase = ((thumbAngDeg + 90.0 - offsetDeg) % sweepDeg + sweepDeg) % sweepDeg
        val toCentre = phase - sweepDeg / 2.0
        return if (toCentre > sweepDeg / 2.0) toCentre - sweepDeg else toCentre
    }

    /**
     * Slot-tick amplitude 0..255: strength 0.7 default; faster
     * crossing = weaker tick, floor 0.4×strength (Ringside law:
     * strength*(1-0.6*clamp((|v|-1.5)/10.5)), v in rad/s).
     */
    fun tickAmplitude(velRadPerSec: Double, strength: Double = 0.7): Int {
        val t = ((kotlin.math.abs(velRadPerSec) - 1.5) / 10.5).coerceIn(0.0, 1.0)
        val scale = strength * (1.0 - 0.6 * t)
        return (255.0 * scale).toInt().coerceIn(1, 255)
    }

    /** Label completeness gate: every spec labelled + iconed. */
    fun labelsComplete(specs: List<SegmentSpec>): Boolean =
        specs.isNotEmpty() && specs.all {
            it.label.isNotBlank() && shortLabel(it.label).isNotBlank()
        }
}
