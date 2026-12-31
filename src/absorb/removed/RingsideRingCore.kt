package com.zachery.omnidevient.absorb.removed

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * RINGSIDE RING mechanism core (com.ringside.launcher, REMOVE 2026-12-23;
 * ring mechanism to Omni). Behaviour extracted 2026-12-15 from APK study
 * (RINGSIDE-RING-STUDY-2026-12-15.md): concentric hoops 6/10/14 slots,
 * hub 40dp, drag-turn 1:1, fling decay 4.62/s into snap, release after
 * turn never launches, tap launches, Finger Control hold-slide-release
 * launches / far-inward cancels, velocity-scaled slot ticks (floor 0.4x,
 * 45ms rate limit), double-tap hub collapses, rotation persists, glass
 * rim readability (darkened ground, bright rim, >=7:1). Fresh house code,
 * mechanism only. Pure Kotlin, headless-tested. Grades: PARTIAL until
 * on-device proof (shader/feel not in this core).
 */
object RingsideRingCore {

    const val HUB_DP = 40f
    const val FLING_DECAY_PER_SEC = 4.62f
    val HOOP_SLOTS = listOf(6, 10, 14)

    data class Hoop(val index: Int, val slots: Int, val radiusPx: Float, val bandPx: Float)

    /** Hoop layout: hub radius + gap, each hoop band+gap outward. */
    fun hoops(hubRadiusPx: Float, bandPx: Float, gapPx: Float,
              slots: List<Int> = HOOP_SLOTS): List<Hoop> =
        slots.mapIndexed { i, n ->
            Hoop(i, n, hubRadiusPx + gapPx + bandPx / 2f + i * (bandPx + gapPx), bandPx)
        }

    fun angleOf(dx: Float, dy: Float): Float = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
    fun norm360(deg: Float): Float { var d = deg % 360f; if (d < 0) d += 360f; return d }
    /** Shortest signed delta a->b in (-180,180]. */
    fun angleDelta(from: Float, to: Float): Float {
        var d = norm360(to - from); if (d > 180f) d -= 360f; return d
    }
    fun slotAngle(slots: Int): Float = 360f / slots
    fun slotCenterDeg(slot: Int, slots: Int, rotationDeg: Float): Float =
        norm360(rotationDeg + slot * slotAngle(slots))
    fun slotPos(centerX: Float, centerY: Float, radiusPx: Float, deg: Float): Pair<Float, Float> {
        val r = Math.toRadians(deg.toDouble())
        return (centerX + radiusPx * cos(r)).toFloat() to (centerY + radiusPx * sin(r)).toFloat()
    }

    /** Which hoop a touch radius falls in; -1 = hub, -2 = outside. */
    fun hoopAt(radiusPx: Float, hubRadiusPx: Float, hoops: List<Hoop>): Int {
        if (radiusPx <= hubRadiusPx) return -1
        for (h in hoops) if (abs(radiusPx - h.radiusPx) <= h.bandPx / 2f) return h.index
        return -2
    }
    /** Nearest slot on a hoop for a touch angle under current rotation. */
    fun slotAt(touchDeg: Float, slots: Int, rotationDeg: Float): Int {
        val rel = norm360(touchDeg - rotationDeg)
        val idx = Math.round(rel / slotAngle(slots)) % slots
        return idx
    }

    // ---- Drag-turn model (A) ---------------------------------------------------
    data class DragState(val hoop: Int, val startTouchDeg: Float,
        val startRotationDeg: Float, val rotationDeg: Float,
        val turnedDeg: Float, val lastMs: Long, val angularVelDegPerSec: Float)
    fun dragStart(hoop: Int, touchDeg: Float, rotationDeg: Float, nowMs: Long) =
        DragState(hoop, touchDeg, rotationDeg, rotationDeg, 0f, nowMs, 0f)
    /** 1:1 with finger angle; velocity tracked for fling. */
    fun dragMove(s: DragState, touchDeg: Float, nowMs: Long): DragState {
        val turned = angleDelta(s.startTouchDeg, touchDeg)
        val dt = (nowMs - s.lastMs).coerceAtLeast(1L) / 1000f
        val vel = angleDelta(s.rotationDeg, s.startRotationDeg + turned) / dt
        return s.copy(rotationDeg = norm360(s.startRotationDeg + turned),
                      turnedDeg = turned, lastMs = nowMs, angularVelDegPerSec = vel)
    }
    /** Fling travel under exponential decay v(t)=v0*e^(-4.62t): total v0/4.62. */
    fun flingTravelDeg(velDegPerSec: Float): Float = velDegPerSec / FLING_DECAY_PER_SEC
    fun flingVelocityAt(vel0: Float, elapsedSec: Float): Float =
        vel0 * exp(-FLING_DECAY_PER_SEC * elapsedSec)
    /** Snap: rotation that puts nearest slot centre on the thumb angle. */
    fun snapRotation(rotationDeg: Float, slots: Int, thumbDeg: Float): Float {
        val slot = slotAt(thumbDeg, slots, rotationDeg)
        val centre = slotCenterDeg(slot, slots, rotationDeg)
        return norm360(rotationDeg + angleDelta(centre, thumbDeg))
    }
    enum class ReleaseVerdict { LAUNCH, SETTLE, COLLAPSE, CANCEL, NONE }
    /** Model A release: turned ring settles, never launches; tap launches. */
    fun releaseAfterDrag(s: DragState, tapSlopDeg: Float = 6f): ReleaseVerdict =
        if (abs(s.turnedDeg) <= tapSlopDeg) ReleaseVerdict.LAUNCH else ReleaseVerdict.SETTLE

    // ---- Finger Control model (B) ------------------------------------------------
    /** Hold hub, slide out to a slot, release launches; slide far inward
     *  (back inside hub radius * cancelFactor) cancels. */
    fun fingerControlVerdict(radiusPx: Float, hubRadiusPx: Float,
                             cancelFactor: Float = 0.6f): ReleaseVerdict = when {
        radiusPx < hubRadiusPx * cancelFactor -> ReleaseVerdict.CANCEL
        radiusPx <= hubRadiusPx -> ReleaseVerdict.NONE
        else -> ReleaseVerdict.LAUNCH
    }

    // ---- Slot ticks -----------------------------------------------------------------
    /** Velocity-scaled tick strength: faster = weaker, floor 0.4x. */
    fun tickStrength(angularVelDegPerSec: Float): Float =
        (1f - abs(angularVelDegPerSec) / 720f).coerceIn(0.4f, 1f)
    fun tickDue(lastTickMs: Long, nowMs: Long, rateLimitMs: Long = 45L): Boolean =
        nowMs - lastTickMs >= rateLimitMs
    /** Slot boundary crossed between two rotations? */
    fun crossedSlot(prevDeg: Float, newDeg: Float, slots: Int): Boolean =
        slotAt(0f, slots, prevDeg) != slotAt(0f, slots, newDeg) ||
        kotlin.math.floor(norm360(-prevDeg) / slotAngle(slots)) !=
            kotlin.math.floor(norm360(-newDeg) / slotAngle(slots))

    // ---- Hub gestures / collapse -------------------------------------------------------
    fun isDoubleTap(prevTapMs: Long, nowMs: Long, windowMs: Long = 350L): Boolean =
        prevTapMs > 0 && nowMs - prevTapMs in 1..windowMs
    /** Collapse stagger: outer hoops fold first, 560-900ms band. */
    fun collapseDelayMs(hoopIndex: Int, hoopCount: Int): Long =
        560L + (hoopCount - 1 - hoopIndex).coerceAtLeast(0) * 170L
    fun collapseDurationMs(): Long = 900L

    // ---- Rotation persistence --------------------------------------------------------------
    fun encodeRotations(rotations: List<Float>): String =
        rotations.joinToString(",") { "%.2f".format(norm360(it)) }
    fun decodeRotations(s: String, hoopCount: Int): List<Float> {
        val parts = s.split(',').mapNotNull { it.trim().toFloatOrNull() }
        return List(hoopCount) { i -> norm360(parts.getOrElse(i) { 0f }) }
    }

    // ---- Readability: glass rim / contrast -----------------------------------------------------
    /** Darken ground colour channel by factor (rim shading rgb*(1-0.38*rim)). */
    fun rimShade(channel: Int, rim: Float): Int =
        (channel * (1f - 0.38f * rim.coerceIn(0f, 1f))).toInt().coerceIn(0, 255)
    fun relativeLuminance(r: Int, g: Int, b: Int): Double {
        fun lin(c: Int): Double { val s = c / 255.0
            return if (s <= 0.03928) s / 12.92 else Math.pow((s + 0.055) / 1.055, 2.4) }
        return 0.2126 * lin(r) + 0.7152 * lin(g) + 0.0722 * lin(b)
    }
    fun contrastRatio(l1: Double, l2: Double): Double {
        val hi = maxOf(l1, l2); val lo = minOf(l1, l2); return (hi + 0.05) / (lo + 0.05)
    }
    /** White label on darkened ground must clear 7:1 (AAA) worst case. */
    fun labelReadable(groundR: Int, groundG: Int, groundB: Int, darken: Float = 0.28f): Boolean {
        val f = 1f - darken
        val lum = relativeLuminance((groundR * f).toInt(), (groundG * f).toInt(), (groundB * f).toInt())
        return contrastRatio(1.0, lum) >= 7.0
    }
    /** Half-off-edge safety: slot visible if its centre is on screen or
     *  within half a band of the edge. */
    fun slotVisible(x: Float, y: Float, screenW: Float, screenH: Float, bandPx: Float): Boolean =
        x >= -bandPx / 2f && x <= screenW + bandPx / 2f &&
        y >= -bandPx / 2f && y <= screenH + bandPx / 2f
    fun dist(x1: Float, y1: Float, x2: Float, y2: Float): Float =
        sqrt((x2 - x1) * (x2 - x1) + (y2 - y1) * (y2 - y1))
}
