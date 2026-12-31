package com.zachery.omnidevient.sense

import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max

/**
 * LIGHTSPEED ABSORPTION — pure mechanism core (2026-12-23).
 * Source: com.sbf.lightspeed v1.6.1 mechanism extraction
 * (~/workspace/your_files/re-lightspeed-ringside-fragment-2026-12-23.md).
 * Licence: source-available personal non-commercial; Zachary's
 * 2026-12-22 verbatim scoped order class — this module is fresh
 * house code synthesized from the mechanism record, marked
 * source+licence, excisable before any distribution/commercial use.
 * No third-party code copied.
 *
 * Organs: raw touch spine classifier, geometric window set,
 * edge deflectors, Category Cruise, Cockpit gear rings, HUD,
 * trackpad physics, Bot Macro clamping, watchdog decisions,
 * secure-settings toggle keys. Android host: LightspeedOverlay.
 * Grade: PARTIAL (host-proven logic; on-phone parity owed).
 */
object LightspeedCore {

    // ---- Raw touch spine -------------------------------------------------
    // Mechanism: ACTION_DOWN recorded immediately; scaledTouchSlop is a
    // classifier AFTER down, never a gate before down is seen (the exact
    // inversion of Compose detectDragGestures, which swallowed small moves).
    enum class SpinePhase { IDLE, DOWN, DRAG_VERTICAL, DRAG_HORIZONTAL, DRAG_FREE }
    data class SpineState(
        val phase: SpinePhase = SpinePhase.IDLE,
        val downX: Float = 0f, val downY: Float = 0f, val downMs: Long = 0,
        val lastX: Float = 0f, val lastY: Float = 0f,
        val maxDist: Float = 0f
    )
    /** Tap radius = max(24dp, touchSlop) — dp converted by caller density. */
    fun tapRadiusPx(density: Float, touchSlopPx: Int): Float = max(24f * density, touchSlopPx.toFloat())

    fun spineDown(x: Float, y: Float, ms: Long) =
        SpineState(SpinePhase.DOWN, x, y, ms, x, y, 0f)

    fun spineMove(s: SpineState, x: Float, y: Float, touchSlopPx: Int): SpineState {
        if (s.phase == SpinePhase.IDLE) return s
        val dx = x - s.downX; val dy = y - s.downY
        val dist = hypot(dx, dy)
        val phase = when {
            dist <= touchSlopPx -> SpinePhase.DOWN
            abs(dy) > abs(dx) * 1.5f -> SpinePhase.DRAG_VERTICAL
            abs(dx) > abs(dy) * 1.5f -> SpinePhase.DRAG_HORIZONTAL
            else -> SpinePhase.DRAG_FREE
        }
        return s.copy(phase = phase, lastX = x, lastY = y, maxDist = max(s.maxDist, dist))
    }

    enum class SpineVerdict { TAP, LONG_PRESS, SWIPE_UP, SWIPE_DOWN, SWIPE_LEFT, SWIPE_RIGHT, DRAG_END, CANCELLED }
    fun spineUp(s: SpineState, x: Float, y: Float, ms: Long, tapRadiusPx: Float, longPressMs: Long = 450): SpineVerdict {
        val dx = x - s.downX; val dy = y - s.downY
        val dist = hypot(dx, dy); val dur = ms - s.downMs
        return when {
            s.maxDist <= tapRadiusPx && dist <= tapRadiusPx && dur >= longPressMs -> SpineVerdict.LONG_PRESS
            s.maxDist <= tapRadiusPx && dist <= tapRadiusPx -> SpineVerdict.TAP
            abs(dx) > abs(dy) && dx > 0 -> SpineVerdict.SWIPE_RIGHT
            abs(dx) > abs(dy) -> SpineVerdict.SWIPE_LEFT
            dy > 0 -> SpineVerdict.SWIPE_DOWN
            dy < 0 -> SpineVerdict.SWIPE_UP
            else -> SpineVerdict.DRAG_END
        }
    }
    /** Velocity px/s from two samples; fling gate helper. */
    fun velocityPxPerSec(x1: Float, y1: Float, t1: Long, x2: Float, y2: Float, t2: Long): Float {
        val dt = (t2 - t1).coerceAtLeast(1)
        return hypot(x2 - x1, y2 - y1) * 1000f / dt
    }

    // ---- Geometric window set -------------------------------------------
    // Many small windows: narrow touchable strips OR fully NOT_TOUCHABLE
    // visuals; pass-through is geometric (window size), not flag tricks.
    // All TYPE_ACCESSIBILITY_OVERLAY (2032), format TRANSLUCENT (-3).
    const val TYPE_A11Y_OVERLAY = 2032
    const val FLAG_NOT_FOCUSABLE = 0x00000008
    const val FLAG_NOT_TOUCHABLE = 0x00000010
    const val FLAG_NOT_TOUCH_MODAL = 0x00000020
    const val FLAG_LAYOUT_IN_SCREEN = 0x00000100
    const val FLAG_SHOW_WHEN_LOCKED = 0x00080000
    const val FLAG_HW_ACCELERATED = 0x01000000

    data class WindowSpec(val name: String, val widthPx: Int, val heightPx: Int,
                          val flags: Int, val touchable: Boolean)
    /** Live-measured set (S24 1080x2340): strips 36x315, pill 708x73, sidebars ~57-60 wide. */
    fun windowSet(screenW: Int, screenH: Int): List<WindowSpec> = listOf(
        WindowSpec("deflector-left", 36, 315, FLAG_LAYOUT_IN_SCREEN or FLAG_NOT_FOCUSABLE, true),
        WindowSpec("deflector-right", 36, 315, FLAG_LAYOUT_IN_SCREEN or FLAG_NOT_FOCUSABLE, true),
        WindowSpec("visual-fullscreen", screenW, screenH,
            FLAG_LAYOUT_IN_SCREEN or FLAG_NOT_TOUCHABLE or FLAG_NOT_FOCUSABLE or FLAG_HW_ACCELERATED, false),
        WindowSpec("sentinel-1x1", 1, 1,
            FLAG_SHOW_WHEN_LOCKED or FLAG_NOT_TOUCHABLE or FLAG_NOT_TOUCH_MODAL or FLAG_NOT_FOCUSABLE, false),
        WindowSpec("hud-pill", 708, 73,
            FLAG_HW_ACCELERATED or FLAG_SHOW_WHEN_LOCKED or FLAG_NOT_TOUCH_MODAL or FLAG_NOT_FOCUSABLE, true),
        WindowSpec("hud-topbar", screenW, 168,
            FLAG_SHOW_WHEN_LOCKED or FLAG_NOT_TOUCHABLE or FLAG_NOT_TOUCH_MODAL or FLAG_NOT_FOCUSABLE, false),
        WindowSpec("sidebar-left", 57, screenH,
            FLAG_HW_ACCELERATED or FLAG_SHOW_WHEN_LOCKED or FLAG_NOT_TOUCH_MODAL or FLAG_NOT_FOCUSABLE, true),
        WindowSpec("sidebar-right", 60, screenH,
            FLAG_HW_ACCELERATED or FLAG_SHOW_WHEN_LOCKED or FLAG_NOT_TOUCH_MODAL or FLAG_NOT_FOCUSABLE, true)
    )

    // ---- Edge deflectors --------------------------------------------------
    enum class Edge { LEFT, RIGHT }
    enum class OmniAction { BACK, HOME, RECENTS, SPLIT_SCREEN, OPEN_CRUISE, OPEN_COCKPIT, TOGGLE_CLOAK, NONE }
    /** Default mapping: inward swipe = Back (edge sovereignty), up = Recents,
     *  down = Cruise, long-press = Cockpit. Configurable by caller table. */
    fun deflectorAction(edge: Edge, verdict: SpineVerdict): OmniAction = when (verdict) {
        SpineVerdict.SWIPE_RIGHT -> if (edge == Edge.LEFT) OmniAction.BACK else OmniAction.NONE
        SpineVerdict.SWIPE_LEFT -> if (edge == Edge.RIGHT) OmniAction.BACK else OmniAction.NONE
        SpineVerdict.SWIPE_UP -> OmniAction.RECENTS
        SpineVerdict.SWIPE_DOWN -> OmniAction.OPEN_CRUISE
        SpineVerdict.LONG_PRESS -> OmniAction.OPEN_COCKPIT
        SpineVerdict.TAP -> OmniAction.OPEN_CRUISE
        else -> OmniAction.NONE
    }

    // ---- Category Cruise --------------------------------------------------
    // Slide without lifting: vertical position picks category, horizontal
    // depth picks item; return to the edge strip cancels; release launches.
    data class CruisePick(val category: Int, val item: Int, val cancelled: Boolean)
    fun cruisePick(fracY: Float, depthPx: Float, categories: Int, itemsInCategory: Int,
                   cancelDepthPx: Float = 36f, itemStepPx: Float = 90f): CruisePick {
        if (categories <= 0 || itemsInCategory <= 0) return CruisePick(0, 0, true)
        if (depthPx < cancelDepthPx) return CruisePick(0, 0, true)
        val cat = (fracY.coerceIn(0f, 0.999f) * categories).toInt()
        val item = ((depthPx - cancelDepthPx) / itemStepPx).toInt().coerceIn(0, itemsInCategory - 1)
        return CruisePick(cat, item, false)
    }

    // ---- Cockpit dual gear rings -----------------------------------------
    // Rotating reticle ring + fixed focus reticle: finger angle -> slot,
    // radius picks inner/outer ring.
    data class CockpitPick(val ring: Int, val slot: Int)
    fun cockpitPick(dx: Float, dy: Float, slotsPerRing: Int, innerRadiusPx: Float): CockpitPick {
        if (slotsPerRing <= 0) return CockpitPick(0, 0)
        val r = hypot(dx, dy)
        var deg = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())) // -180..180, 0=east
        if (deg < 0) deg += 360.0
        val slot = ((deg / 360.0) * slotsPerRing).toInt().coerceIn(0, slotsPerRing - 1)
        return CockpitPick(if (r < innerRadiusPx) 0 else 1, slot)
    }
    /** Gear meshing: outer ring counter-rotates at slot-ratio speed. */
    fun gearCounterRotation(innerDeg: Float, innerSlots: Int, outerSlots: Int): Float =
        if (outerSlots == 0) 0f else -innerDeg * innerSlots / outerSlots

    // ---- HUD ---------------------------------------------------------------
    data class HudState(val pillText: String, val stripVisible: Boolean, val cloakOn: Boolean)
    fun hudFor(action: OmniAction, cloakOn: Boolean): HudState = HudState(
        pillText = when (action) {
            OmniAction.BACK -> "Back"; OmniAction.HOME -> "Home"; OmniAction.RECENTS -> "Recents"
            OmniAction.SPLIT_SCREEN -> "Split"; OmniAction.OPEN_CRUISE -> "Cruise"
            OmniAction.OPEN_COCKPIT -> "Cockpit"; OmniAction.TOGGLE_CLOAK -> if (cloakOn) "Cloak off" else "Cloak on"
            OmniAction.NONE -> ""
        },
        stripVisible = action != OmniAction.NONE, cloakOn = cloakOn
    )

    // ---- Trackpad physics + Bot Macros ------------------------------------
    data class Cursor(val x: Float, val y: Float)
    /** 1:1 finger physics with acceleration curve, clamped to screen. */
    fun trackpadMove(c: Cursor, dx: Float, dy: Float, screenW: Int, screenH: Int,
                     sensitivity: Float = 1f, accelExp: Float = 1.2f): Cursor {
        fun curve(d: Float): Float {
            val a = abs(d); val scaled = Math.pow(a.toDouble(), accelExp.toDouble()).toFloat()
            return (if (d < 0) -scaled else scaled) * sensitivity
        }
        return Cursor(
            (c.x + curve(dx)).coerceIn(0f, screenW - 1f),
            (c.y + curve(dy)).coerceIn(0f, screenH - 1f)
        )
    }
    /** dispatchGesture duration clamps from mechanism record. */
    fun clampTapMs(ms: Long): Long = ms.coerceIn(35, 2500)
    fun clampSwipeMs(ms: Long, maxGestureMs: Long = 60000): Long =
        ms.coerceIn(60, minOf(5000L, maxGestureMs))
    data class MacroStroke(val points: List<Pair<Float, Float>>, val startMs: Long, val durationMs: Long)
    /** Recorded finger path -> clamped macro stroke (tap if near-still). */
    fun macroFromPath(points: List<Pair<Float, Float>>, durationMs: Long, tapRadiusPx: Float): MacroStroke {
        val still = points.size < 2 ||
            hypot(points.last().first - points.first().first,
                  points.last().second - points.first().second) <= tapRadiusPx
        return if (still) MacroStroke(listOf(points.firstOrNull() ?: (0f to 0f)), 0, clampTapMs(durationMs))
        else MacroStroke(points, 0, clampSwipeMs(durationMs))
    }

    // ---- Watchdogs ----------------------------------------------------------
    // 20 s periodic self-check; revive when windows/service dead; backoff
    // on repeated revival; Black Box crash record (caller persists).
    const val WATCHDOG_PERIOD_MS = 20_000L
    data class WatchdogVerdict(val revive: Boolean, val nextDelayMs: Long, val reason: String)
    fun watchdog(serviceAlive: Boolean, windowsAttached: Int, expectedWindows: Int,
                 consecutiveFailures: Int): WatchdogVerdict {
        if (serviceAlive && windowsAttached >= expectedWindows)
            return WatchdogVerdict(false, WATCHDOG_PERIOD_MS, "healthy")
        val backoff = WATCHDOG_PERIOD_MS shl consecutiveFailures.coerceIn(0, 3) // 20s..160s cap
        return WatchdogVerdict(true, backoff,
            if (!serviceAlive) "a11y service dead" else "windows $windowsAttached/$expectedWindows")
    }

    // ---- Secure-settings persistent toggles --------------------------------
    // WRITE_SECURE_SETTINGS makes these survive Shizuku death. Keys named
    // from mechanism record; values written/read back by host, never assumed.
    val SECURE_TOGGLES = listOf(
        "omni_edge_back_suppression", "omni_master_cloak", "omni_eye_care",
        "omni_gravity_override", "omni_flight_mode_toggle"
    )
    /** External automation surface: opt-in named actions only. */
    val AUTOMATION_ACTIONS = listOf(
        "TOGGLE_FLIGHT_MODE", "TOGGLE_DEFLECTORS", "GRAVITY_OVERRIDE_360", "STEALTH_CLOAK"
    )
    fun automationAllowed(action: String, optIn: Boolean): Boolean =
        optIn && action in AUTOMATION_ACTIONS
}
