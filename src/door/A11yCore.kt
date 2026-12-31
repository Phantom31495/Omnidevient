package com.zachery.omnidevient.door

/**
 * A11Y CORE — the pure logic of the accessibility organ (v2.10.0,
 * full base level). No Android imports: gesture validation, the
 * connection state machine, the capability verdict and the Sense
 * organ line are decided here and headless-tested
 * (tests/A11yCoreTest.kt), the same pattern as crown/Lending.kt.
 *
 * Gesture limits are the AOSP caps (AGENTS.md gauntlet, verified
 * against the platform): one dispatch carries at most 20 strokes
 * and at most 60 s of total span with the lead-in counted, every
 * stroke duration is positive, and every point lies inside the
 * display bounds. dispatchGesture() returning true means ACCEPTED,
 * never executed — validation happens here, before dispatch, and
 * execution is proven by the result callback in A11yAction.
 */
object A11yCore {

    const val MAX_STROKES = 20
    const val MAX_TOTAL_MS = 60_000L

    /** One stroke of a gesture plan, in display pixels. */
    data class StrokeSpec(
        val points: List<Pair<Float, Float>>,
        val startMs: Long,
        val durationMs: Long
    ) {
        val endMs: Long get() = startMs + durationMs
    }

    /**
     * Validate a whole dispatch. Returns EVERY violation found
     * (empty list = valid), so a caller fixes the plan in one pass
     * instead of playing whack-a-mole with the platform.
     * [displayW]/[displayH] <= 0 means "bounds unknown": only the
     * non-negative/finite rules apply, and that is named in the
     * result by the caller, never silently assumed.
     */
    fun validateGesture(
        strokes: List<StrokeSpec>,
        displayW: Int,
        displayH: Int
    ): List<String> {
        val errors = mutableListOf<String>()
        if (strokes.isEmpty()) {
            errors += "no strokes"
            return errors
        }
        if (strokes.size > MAX_STROKES) {
            errors += "too many strokes: ${strokes.size} > $MAX_STROKES"
        }
        // Lead-in counts: the span runs from time zero (dispatch)
        // to the last stroke's end, not from the first stroke.
        val spanMs = strokes.maxOf { it.endMs }
        if (spanMs > MAX_TOTAL_MS) {
            errors += "total span ${spanMs}ms > ${MAX_TOTAL_MS}ms (lead-in counted)"
        }
        strokes.forEachIndexed { i, s ->
            if (s.points.isEmpty()) errors += "stroke $i has no points"
            if (s.startMs < 0) errors += "stroke $i has negative start ${s.startMs}ms"
            if (s.durationMs <= 0) errors += "stroke $i has non-positive duration ${s.durationMs}ms"
            for ((x, y) in s.points) {
                if (!x.isFinite() || !y.isFinite()) {
                    errors += "stroke $i has a non-finite point ($x,$y)"
                    break
                }
                if (x < 0f || y < 0f) {
                    errors += "stroke $i point ($x,$y) is outside display bounds (negative)"
                    break
                }
                if (displayW > 0 && x > displayW) {
                    errors += "stroke $i point x=$x exceeds display width $displayW"
                    break
                }
                if (displayH > 0 && y > displayH) {
                    errors += "stroke $i point y=$y exceeds display height $displayH"
                    break
                }
            }
        }
        return errors
    }

    // ---------- connection state machine (keep-alive accounting) ----------

    enum class ConnState { UNBOUND, CONNECTED, DEGRADED, DESTROYED }
    enum class ConnEvent { CONNECTED, INTERRUPTED, EVENT_RECEIVED, UNBOUND, DESTROYED }

    /**
     * The organ's connection life, as a strict machine. Illegal
     * transitions are refused (return false) rather than absorbed,
     * so a double-connect or an event-after-destroy is visible in
     * the counters instead of silently corrupting state.
     * DEGRADED = bound but interrupted (onInterrupt): still the
     * live instance, awareness may be stale; the next real event
     * or a reconnect returns it to CONNECTED.
     */
    class ConnectionMachine {
        var state: ConnState = ConnState.UNBOUND
            private set
        var connectCount: Long = 0
            private set
        var disconnectCount: Long = 0
            private set
        var interruptCount: Long = 0
            private set
        var rejectedTransitions: Long = 0
            private set
        var lastConnectedMs: Long = 0
            private set
        var lastDisconnectedMs: Long = 0
            private set
        var lastEventMs: Long = 0
            private set

        /** Restore persisted counters after process death. */
        fun restore(connects: Long, disconnects: Long, interrupts: Long,
                    lastConnected: Long, lastDisconnected: Long) {
            connectCount = connects
            disconnectCount = disconnects
            interruptCount = interrupts
            lastConnectedMs = lastConnected
            lastDisconnectedMs = lastDisconnected
        }

        fun on(event: ConnEvent, nowMs: Long): Boolean {
            val next: ConnState? = when (state to event) {
                ConnState.UNBOUND to ConnEvent.CONNECTED -> ConnState.CONNECTED
                ConnState.DESTROYED to ConnEvent.CONNECTED -> ConnState.CONNECTED
                ConnState.CONNECTED to ConnEvent.INTERRUPTED -> ConnState.DEGRADED
                ConnState.DEGRADED to ConnEvent.INTERRUPTED -> ConnState.DEGRADED
                ConnState.CONNECTED to ConnEvent.EVENT_RECEIVED -> ConnState.CONNECTED
                ConnState.DEGRADED to ConnEvent.EVENT_RECEIVED -> ConnState.CONNECTED
                ConnState.CONNECTED to ConnEvent.UNBOUND -> ConnState.UNBOUND
                ConnState.DEGRADED to ConnEvent.UNBOUND -> ConnState.UNBOUND
                ConnState.CONNECTED to ConnEvent.DESTROYED -> ConnState.DESTROYED
                ConnState.DEGRADED to ConnEvent.DESTROYED -> ConnState.DESTROYED
                ConnState.UNBOUND to ConnEvent.DESTROYED -> ConnState.DESTROYED
                else -> null
            }
            if (next == null) {
                rejectedTransitions++
                return false
            }
            when (event) {
                ConnEvent.CONNECTED -> { connectCount++; lastConnectedMs = nowMs }
                ConnEvent.INTERRUPTED -> interruptCount++
                ConnEvent.EVENT_RECEIVED -> lastEventMs = nowMs
                ConnEvent.UNBOUND, ConnEvent.DESTROYED -> {
                    if (state == ConnState.CONNECTED || state == ConnState.DEGRADED) {
                        disconnectCount++
                        lastDisconnectedMs = nowMs
                    }
                }
            }
            state = next
            return true
        }

        val isLive: Boolean
            get() = state == ConnState.CONNECTED || state == ConnState.DEGRADED

        /** True when this connect is a reconnect, not the first ever. */
        val isReconnect: Boolean get() = connectCount > 1
    }

    // ---------- capability verdict ----------

    /** What the platform says the bound service may do. */
    data class Capabilities(
        val retrieveWindowContent: Boolean,
        val performGestures: Boolean,
        val takeScreenshot: Boolean,
        val reportViewIds: Boolean,
        val retrieveInteractiveWindows: Boolean,
        val includeNotImportantViews: Boolean,
        val isAccessibilityTool: Boolean
    ) {
        /** Base-level requirements this build declares in its config. */
        fun missing(): List<String> {
            val out = mutableListOf<String>()
            if (!retrieveWindowContent) out += "canRetrieveWindowContent"
            if (!performGestures) out += "canPerformGestures"
            if (!takeScreenshot) out += "canTakeScreenshot"
            if (!reportViewIds) out += "flagReportViewIds"
            if (!retrieveInteractiveWindows) out += "flagRetrieveInteractiveWindows"
            return out
        }
    }

    enum class OrganHealth { LIVE, DEGRADED, ENABLED_NOT_BOUND, NOT_ENABLED }

    /**
     * One honest verdict from three independent facts: the Settings
     * enabled-list (his grant), the live binding (platform fact),
     * and the machine state. Enabled-but-not-bound is its own
     * state — the exact gap the 2026-12-15 deep-dive flagged as
     * unverifiable from outside; from inside, it is reportable.
     */
    fun health(enabledInSettings: Boolean, bound: Boolean, state: ConnState): OrganHealth = when {
        bound && state == ConnState.CONNECTED -> OrganHealth.LIVE
        bound && state == ConnState.DEGRADED -> OrganHealth.DEGRADED
        enabledInSettings -> OrganHealth.ENABLED_NOT_BOUND
        else -> OrganHealth.NOT_ENABLED
    }

    /**
     * The Sense pill's organ line, derived from live facts only —
     * never a hardcoded state string. [foregroundPkg] is the app
     * the organ last saw in front; empty means none seen yet.
     */
    fun organLine(health: OrganHealth, foregroundPkg: String, windowEvents: Long): String {
        val fg = if (foregroundPkg.isEmpty()) "no app seen yet"
            else "watching ${foregroundPkg.substringAfterLast('.')}"
        return when (health) {
            OrganHealth.LIVE -> "Accessibility live — $fg, $windowEvents window events"
            OrganHealth.DEGRADED -> "Accessibility interrupted — $fg, recovering"
            OrganHealth.ENABLED_NOT_BOUND ->
                "Accessibility granted but not bound — waiting for the system to connect it"
            OrganHealth.NOT_ENABLED ->
                "Accessibility off — Omni cannot see or touch other apps' screens"
        }
    }
}
