package com.zachery.omnidevient.hands

/** Host tests for TrackpadCore (PortalPad trackpad prototype, PARTIAL). */
private var passed = 0
private var failed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

fun main() {
    val s = TrackpadCore.Session(TrackpadCore.Bounds(1920, 1080), displayId = 7)

    // Cursor starts centered, moves with sensitivity, clamps to display.
    check("starts centered", s.cursor.x == 960f && s.cursor.y == 540f)
    s.moveBy(10f, 0f, 100) // slow: gain ~1.075, sens 1.6
    check("slow move near 1.6x", s.cursor.x in 975f..978f)
    val fast = TrackpadCore.Session(TrackpadCore.Bounds(1920, 1080), 7)
    fast.moveBy(10f, 0f, 1) // fast: max gain
    check("fast move gains more", fast.cursor.x > s.cursor.x + 20f)
    s.moveBy(100000f, 100000f, 16)
    check("clamps to bounds", s.cursor.x == 1919f && s.cursor.y == 1079f)
    s.moveBy(-100000f, -100000f, 16)
    check("clamps to origin", s.cursor.x == 0f && s.cursor.y == 0f)

    // Classifier: tap / long-press / drag / scroll / pinch.
    val sess = TrackpadCore.Session(TrackpadCore.Bounds(1920, 1080), 7)
    val cl = TrackpadCore.Classifier()
    fun touch(p: TrackpadCore.Classifier.Phase, ptr: Int, x: Float, y: Float,
              t: Long, span: Float = 0f) =
        cl.onTouch(sess, TrackpadCore.Classifier.Touch(p, ptr, x, y, t, span))

    touch(TrackpadCore.Classifier.Phase.DOWN, 1, 100f, 100f, 0)
    val tap = touch(TrackpadCore.Classifier.Phase.UP, 1, 102f, 101f, 120)
    check("quick still = tap", tap.singleOrNull() is TrackpadCore.Intent.Tap)

    touch(TrackpadCore.Classifier.Phase.DOWN, 1, 100f, 100f, 1000)
    val lp = touch(TrackpadCore.Classifier.Phase.UP, 1, 100f, 100f, 1700)
    check("held still = long-press", lp.singleOrNull() is TrackpadCore.Intent.LongPress)

    touch(TrackpadCore.Classifier.Phase.DOWN, 1, 100f, 100f, 2000)
    val dragMove = touch(TrackpadCore.Classifier.Phase.MOVE, 1, 200f, 100f, 2700)
    check("held then moved = drag start+move",
        dragMove.firstOrNull() is TrackpadCore.Intent.DragStart &&
        dragMove.lastOrNull() is TrackpadCore.Intent.DragMove)
    val dragEnd = touch(TrackpadCore.Classifier.Phase.UP, 1, 200f, 100f, 2800)
    check("drag release = drag end", dragEnd.singleOrNull() is TrackpadCore.Intent.DragEnd)

    touch(TrackpadCore.Classifier.Phase.DOWN, 2, 100f, 100f, 3000, 200f)
    val scroll = touch(TrackpadCore.Classifier.Phase.MOVE, 2, 100f, 140f, 3050, 200f)
    check("two-finger vertical = scroll", scroll.singleOrNull() is TrackpadCore.Intent.Scroll)

    touch(TrackpadCore.Classifier.Phase.DOWN, 2, 100f, 100f, 4000, 200f)
    val pinch = touch(TrackpadCore.Classifier.Phase.MOVE, 2, 100f, 100f, 4050, 300f)
    val pinchIntent = pinch.singleOrNull() as? TrackpadCore.Intent.Pinch
    check("two-finger spread = pinch 1.5x", pinchIntent != null && pinchIntent.scale == 1.5f)

    // Command shaping on the broker input -d lane.
    val cur = TrackpadCore.Cursor(500f, 300f)
    check("tap command", TrackpadCore.commandFor(7, TrackpadCore.Intent.Tap(cur)) ==
        "input -d 7 tap 500 300")
    check("move injects nothing", TrackpadCore.commandFor(7, TrackpadCore.Intent.Move(cur)) == null)
    check("pinch unproven = no command (DESIGN-ONLY)",
        TrackpadCore.commandFor(7, TrackpadCore.Intent.Pinch(cur, 1.5f)) == null)
    check("scroll command targets display",
        TrackpadCore.commandFor(7, TrackpadCore.Intent.Scroll(cur, 80f))
            ?.startsWith("input -d 7 swipe 500 300 500 ") == true)

    // Session restoration roundtrip + rejection of garbage.
    val snap = sess.snapshot()
    val restored = TrackpadCore.Session.restore(snap)
    check("snapshot restores display+bounds+cursor",
        restored != null && restored.displayId == 7 &&
        restored.bounds == sess.bounds && restored.cursor == sess.cursor)
    check("garbage snapshot rejected", TrackpadCore.Session.restore("nope") == null)
    check("bad bounds rejected",
        TrackpadCore.Session.restore("v1|display=7|w=0|h=9|x=1|y=1|drag=false") == null)

    println("TrackpadCoreTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
