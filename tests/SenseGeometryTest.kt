import com.zachery.omnidevient.sense.SenseGeometry

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    // S24-ish canvas: 1080x2340, pill 168px (56dp @3x), margin 36,
    // top/bottom insets 84.
    val w = 1080; val h = 2340; val size = 168
    val m = 36; val top = 84; val bot = 84

    val restoredOff = SenseGeometry.clampPill(-200, -50, size, w, h, m, top, bot)
    check("restore clamps off-screen left/top inside margin+inset",
        restoredOff.x == m && restoredOff.y == top)

    val restoredFar = SenseGeometry.clampPill(5000, 5000, size, w, h, m, top, bot)
    check("restore clamps beyond right/bottom fully on-screen",
        restoredFar.x == w - size - m && restoredFar.y == h - size - bot)

    val inside = SenseGeometry.clampPill(400, 900, size, w, h, m, top, bot)
    check("in-bounds spot untouched", inside.x == 400 && inside.y == 900)

    val snapL = SenseGeometry.snapPill(120, 40, size, w, h, m, top, bot)
    check("snap left keeps edge margin and top inset",
        snapL.x == m && snapL.y == top &&
            SenseGeometry.edgeOf(snapL.x, size, w) == "left")

    val snapR = SenseGeometry.snapPill(900, 2200, size, w, h, m, top, bot)
    check("snap right keeps edge margin and bottom inset",
        snapR.x == w - size - m && snapR.y == h - size - bot &&
            SenseGeometry.edgeOf(snapR.x, size, w) == "right")

    val radial = SenseGeometry.radialPos(m, top, size, 1020, w, h, m)
    check("radial from corner pill stays fully on-screen",
        radial.x >= 0 && radial.y >= 0 &&
            radial.x + 1020 <= w && radial.y + 1020 <= h)

    check("inner ring labels complete", SenseGeometry.labelsComplete(SenseGeometry.INNER))
    check("outer ring labels complete", SenseGeometry.labelsComplete(SenseGeometry.OUTER))
    check("every inner/outer segment has a real icon",
        (SenseGeometry.INNER + SenseGeometry.OUTER).all {
            SenseGeometry.iconFor(it.id) != SenseGeometry.Icon.DOT
        })
    check("unknown segment still iconed (never bare)",
        SenseGeometry.iconFor("cmd:whatever") == SenseGeometry.Icon.DOT)
    check("middle-ring pool ids iconed",
        listOf("cmd:battery", "cmd:storage", "cmd:foreground",
            "chain:care-lane-health", "forge:screen-off-check",
            "app:settings", "chain:focus-immersive-on").all {
            SenseGeometry.iconFor(it) != SenseGeometry.Icon.DOT
        })

    check("short label passes through", SenseGeometry.shortLabel("Listen") == "Listen")
    check("question mark trimmed", SenseGeometry.shortLabel("Screen-off armed?") == "Screen-off")
    check("long label word-cut", SenseGeometry.shortLabel("Battery chain") == "Battery")
    check("short labels never blank",
        listOf("Look", "Code Library", "Screen-off armed?").all {
            SenseGeometry.shortLabel(it).isNotBlank()
        })

    // Ringside ring-behaviour parity math (2026-12-15).
    check("wrap delta crosses zero", SenseGeometry.wrapDeltaDeg(350.0, 10.0) == 20.0)
    check("wrap delta negative", SenseGeometry.wrapDeltaDeg(10.0, 350.0) == -20.0)
    check("fling travel decays v/4.62",
        kotlin.math.abs(SenseGeometry.flingTravelDeg(462.0) - 100.0) < 0.001)
    // 4 slots, sweep 90, offset 0: centres at -45,45,135,225.
    check("snap zero when centre on thumb",
        kotlin.math.abs(SenseGeometry.snapAdjustDeg(0.0, 90.0, 45.0)) < 0.001)
    check("snap pulls nearest centre to thumb",
        kotlin.math.abs(SenseGeometry.snapAdjustDeg(0.0, 90.0, 60.0) - 15.0) < 0.001)
    check("snap bounded by half sweep",
        kotlin.math.abs(SenseGeometry.snapAdjustDeg(30.0, 72.0, 200.0)) <= 36.0)
    check("tick full at rest", SenseGeometry.tickAmplitude(0.0) == 178)
    check("tick weakens with speed, floored",
        SenseGeometry.tickAmplitude(12.0) == 71 &&
            SenseGeometry.tickAmplitude(100.0) == 71)

    println("SenseGeometryTest: all passed")
}
