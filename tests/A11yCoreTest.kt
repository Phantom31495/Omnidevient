import com.zachery.omnidevient.door.A11yCore

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

private fun stroke(x: Float, y: Float, start: Long, dur: Long) =
    A11yCore.StrokeSpec(listOf(x to y), start, dur)

fun main() {
    val w = 1080; val h = 2340

    // ---- gesture validator: AOSP caps, client-side ----
    check("single tap valid",
        A11yCore.validateGesture(listOf(stroke(100f, 100f, 0, 60)), w, h).isEmpty())
    check("exactly 20 strokes valid",
        A11yCore.validateGesture((0 until 20).map { stroke(100f, 100f, it * 100L, 50) }, w, h).isEmpty())
    check("21 strokes rejected",
        A11yCore.validateGesture((0..20).map { stroke(100f, 100f, it * 100L, 50) }, w, h)
            .any { it.contains("too many strokes") })
    check("span exactly 60000ms valid",
        A11yCore.validateGesture(listOf(stroke(100f, 100f, 59_400, 600)), w, h).isEmpty())
    check("lead-in counts toward 60s cap",
        A11yCore.validateGesture(listOf(stroke(100f, 100f, 59_000, 2_000)), w, h)
            .any { it.contains("lead-in") })
    check("empty plan rejected",
        A11yCore.validateGesture(emptyList(), w, h).isNotEmpty())
    check("stroke with no points rejected",
        A11yCore.validateGesture(listOf(A11yCore.StrokeSpec(emptyList(), 0, 60)), w, h).isNotEmpty())
    check("zero duration rejected",
        A11yCore.validateGesture(listOf(stroke(100f, 100f, 0, 0)), w, h).isNotEmpty())
    check("negative start rejected",
        A11yCore.validateGesture(listOf(stroke(100f, 100f, -5, 60)), w, h).isNotEmpty())
    check("negative point rejected",
        A11yCore.validateGesture(listOf(stroke(-1f, 100f, 0, 60)), w, h).isNotEmpty())
    check("point beyond width rejected",
        A11yCore.validateGesture(listOf(stroke(w + 1f, 100f, 0, 60)), w, h).isNotEmpty())
    check("point beyond height rejected",
        A11yCore.validateGesture(listOf(stroke(100f, h + 1f, 0, 60)), w, h).isNotEmpty())
    check("point on the edge valid",
        A11yCore.validateGesture(listOf(stroke(w.toFloat(), h.toFloat(), 0, 60)), w, h).isEmpty())
    check("NaN point rejected",
        A11yCore.validateGesture(listOf(stroke(Float.NaN, 100f, 0, 60)), w, h).isNotEmpty())
    check("unknown bounds (0x0) still enforce non-negative",
        A11yCore.validateGesture(listOf(stroke(5000f, 5000f, 0, 60)), 0, 0).isEmpty() &&
            A11yCore.validateGesture(listOf(stroke(-1f, 0f, 0, 60)), 0, 0).isNotEmpty())
    check("all violations reported, not just the first",
        A11yCore.validateGesture(
            (0..20).map { stroke(-1f, -1f, 0, 0) }, w, h).size >= 3)

    // ---- connection machine: keep-alive accounting ----
    val m = A11yCore.ConnectionMachine()
    check("starts unbound", m.state == A11yCore.ConnState.UNBOUND && !m.isLive)
    check("event before connect rejected",
        !m.on(A11yCore.ConnEvent.EVENT_RECEIVED, 100) && m.rejectedTransitions == 1L)
    check("connect", m.on(A11yCore.ConnEvent.CONNECTED, 1_000) &&
        m.state == A11yCore.ConnState.CONNECTED && m.isLive &&
        m.connectCount == 1L && !m.isReconnect && m.lastConnectedMs == 1_000L)
    check("double connect rejected",
        !m.on(A11yCore.ConnEvent.CONNECTED, 1_100) && m.connectCount == 1L)
    check("interrupt degrades but stays live",
        m.on(A11yCore.ConnEvent.INTERRUPTED, 2_000) &&
            m.state == A11yCore.ConnState.DEGRADED && m.isLive && m.interruptCount == 1L)
    check("next real event recovers to connected",
        m.on(A11yCore.ConnEvent.EVENT_RECEIVED, 2_500) &&
            m.state == A11yCore.ConnState.CONNECTED && m.lastEventMs == 2_500L)
    check("unbind disconnects",
        m.on(A11yCore.ConnEvent.UNBOUND, 3_000) &&
            m.state == A11yCore.ConnState.UNBOUND && !m.isLive &&
            m.disconnectCount == 1L && m.lastDisconnectedMs == 3_000L)
    check("reconnect counted as reconnect",
        m.on(A11yCore.ConnEvent.CONNECTED, 4_000) &&
            m.connectCount == 2L && m.isReconnect)
    check("destroy from connected",
        m.on(A11yCore.ConnEvent.DESTROYED, 5_000) &&
            m.state == A11yCore.ConnState.DESTROYED && m.disconnectCount == 2L)
    check("connect after destroy (new instance, same process)",
        m.on(A11yCore.ConnEvent.CONNECTED, 6_000) && m.connectCount == 3L)
    val restored = A11yCore.ConnectionMachine()
    restored.restore(connects = 7, disconnects = 6, interrupts = 2,
        lastConnected = 111, lastDisconnected = 222)
    check("restore carries counters across process death",
        restored.connectCount == 7L && restored.disconnectCount == 6L &&
            restored.interruptCount == 2L && restored.lastConnectedMs == 111L &&
            restored.lastDisconnectedMs == 222L)

    // ---- capability verdict ----
    val full = A11yCore.Capabilities(
        retrieveWindowContent = true, performGestures = true, takeScreenshot = true,
        reportViewIds = true, retrieveInteractiveWindows = true,
        includeNotImportantViews = true, isAccessibilityTool = true)
    check("full capabilities: nothing missing", full.missing().isEmpty())
    val partial = full.copy(performGestures = false, reportViewIds = false)
    check("missing capabilities named",
        partial.missing() == listOf("canPerformGestures", "flagReportViewIds"))

    // ---- health verdict: grant vs binding vs state ----
    check("bound+connected = LIVE",
        A11yCore.health(true, true, A11yCore.ConnState.CONNECTED) == A11yCore.OrganHealth.LIVE)
    check("bound+degraded = DEGRADED",
        A11yCore.health(true, true, A11yCore.ConnState.DEGRADED) == A11yCore.OrganHealth.DEGRADED)
    check("granted but unbound is its own state",
        A11yCore.health(true, false, A11yCore.ConnState.UNBOUND) ==
            A11yCore.OrganHealth.ENABLED_NOT_BOUND)
    check("no grant = NOT_ENABLED",
        A11yCore.health(false, false, A11yCore.ConnState.UNBOUND) ==
            A11yCore.OrganHealth.NOT_ENABLED)

    // ---- Sense organ line: derived from facts ----
    check("live line names foreground app and event count",
        A11yCore.organLine(A11yCore.OrganHealth.LIVE, "com.android.settings", 42)
            .contains("settings") && A11yCore.organLine(
                A11yCore.OrganHealth.LIVE, "com.android.settings", 42).contains("42"))
    check("live line with no app seen yet",
        A11yCore.organLine(A11yCore.OrganHealth.LIVE, "", 0).contains("no app seen yet"))
    check("off line is honest about blindness",
        A11yCore.organLine(A11yCore.OrganHealth.NOT_ENABLED, "", 0).contains("off"))

    println("A11yCoreTest: all passed")
}
