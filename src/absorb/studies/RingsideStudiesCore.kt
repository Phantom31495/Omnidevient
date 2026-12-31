package com.zachery.omnidevient.absorb.studies
import kotlin.math.*
// Ringside v2.17.1 fragment delta: CircleShape profile model + ring input
// behaviour (proprietary: mechanism only, fresh house code). PARTIAL.
object RingsideStudiesCore {
    enum class Anchor { LEFT, RIGHT, BOTTOM_LEFT, BOTTOM_RIGHT, CENTER }
    enum class SlotDistribution { EVEN, PACKED_START, PACKED_END }
    data class RingSpec(val radiusDp: Float, val slots: Int, val gapDp: Float = 8f, val hubSizeDp: Float = 56f)
    data class CircleProfile(val name: String, val rings: List<RingSpec>, val anchor: Anchor = Anchor.BOTTOM_RIGHT,
                             val snapToSlot: Boolean = true, val distribution: SlotDistribution = SlotDistribution.EVEN,
                             val foldScreen: String = "inner") {
        fun totalSlots() = rings.sumOf { it.slots }
        fun valid(): Boolean = rings.isNotEmpty() && rings.all { it.slots > 0 && it.radiusDp > 0 }
    }
    /** Per-screen (fold) layout memory. */
    class ProfileStore {
        private val byScreen = mutableMapOf<String, CircleProfile>()
        fun put(p: CircleProfile) { byScreen[p.foldScreen] = p }
        fun get(screen: String, fallback: CircleProfile): CircleProfile = byScreen[screen] ?: fallback
        fun screens(): Set<String> = byScreen.keys.toSet()
    }
    /** Slot centre angle for half-ring anchored at edge (180deg sweep). */
    fun slotAngleDeg(ring: RingSpec, slot: Int, dist: SlotDistribution): Float {
        if (ring.slots <= 1) return 90f
        val frac = when (dist) {
            SlotDistribution.EVEN -> slot.toFloat() / (ring.slots - 1)
            SlotDistribution.PACKED_START -> slot.toFloat() / ring.slots
            SlotDistribution.PACKED_END -> (slot + 1).toFloat() / ring.slots
        }
        return 180f * frac.coerceIn(0f, 1f)
    }
    fun slotPosition(ring: RingSpec, slot: Int, dist: SlotDistribution, rotationDeg: Float): Pair<Float, Float> {
        val rad = Math.toRadians((slotAngleDeg(ring, slot, dist) + rotationDeg).toDouble())
        return (cos(rad) * ring.radiusDp).toFloat() to (sin(rad) * ring.radiusDp).toFloat()
    }
    /** Drag-turn 1:1, fling decay 4.62/s, snap-to-slot on settle. */
    data class RingMotion(val rotationDeg: Float = 0f, val velocityDegPerSec: Float = 0f)
    fun dragTurn(m: RingMotion, fingerDeltaDeg: Float): RingMotion =
        m.copy(rotationDeg = m.rotationDeg + fingerDeltaDeg, velocityDegPerSec = 0f)
    fun flingStep(m: RingMotion, dtMs: Long, decayPerSec: Float = 4.62f): RingMotion {
        val dt = dtMs / 1000f
        return RingMotion(m.rotationDeg + m.velocityDegPerSec * dt, m.velocityDegPerSec * exp(-decayPerSec * dt))
    }
    fun settle(m: RingMotion, slots: Int, snap: Boolean): RingMotion {
        if (!snap || slots <= 0) return m.copy(velocityDegPerSec = 0f)
        val step = 180f / max(1, slots - 1)
        return RingMotion(round(m.rotationDeg / step) * step, 0f)
    }
    /** Velocity-scaled slot ticks: faster turn = coarser tick spacing crossed. */
    fun ticksCrossed(prevDeg: Float, newDeg: Float, slots: Int): Int {
        if (slots <= 1) return 0; val step = 180f / (slots - 1)
        return abs(floor(newDeg / step) - floor(prevDeg / step)).toInt()
    }
    /** Finger Control: hold-slide-release-launch; release off-ring cancels. */
    enum class FingerPhase { IDLE, HOLDING, SLIDING, RELEASED, CANCELLED }
    data class FingerControl(val phase: FingerPhase = FingerPhase.IDLE, val slot: Int = -1)
    fun fingerEvent(f: FingerControl, event: String, slot: Int = -1, onRing: Boolean = true): Pair<FingerControl, Int?> =
        when (event) {
            "hold" -> FingerControl(FingerPhase.HOLDING, slot) to null
            "slide" -> if (f.phase == FingerPhase.HOLDING || f.phase == FingerPhase.SLIDING)
                FingerControl(FingerPhase.SLIDING, slot) to null else f to null
            "release" -> if ((f.phase == FingerPhase.HOLDING || f.phase == FingerPhase.SLIDING) && onRing)
                FingerControl(FingerPhase.RELEASED, f.slot) to f.slot
                else FingerControl(FingerPhase.CANCELLED, -1) to null
            else -> f to null
        }
    /** Double-tap hub collapse/expand; losing HOME makes launcher inert. */
    fun hubToggle(expanded: Boolean, tapGapMs: Long): Boolean = if (tapGapMs <= 350) !expanded else expanded
    fun launcherActive(isHomeHolder: Boolean): String = if (isHomeHolder) "active" else "inert:not-home"
    /** ScreenLock a11y is single-purpose screen-off only; badge listener count. */
    fun screenLockGesture(enabled: Boolean): String = if (enabled) "screen-off" else "unavailable:a11y-off"
    fun badgeCount(notifications: Map<String, Int>, pkg: String): Int = max(0, notifications[pkg] ?: 0)
}
