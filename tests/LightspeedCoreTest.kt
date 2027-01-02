import com.zachery.omnidevient.sense.LightspeedCore
import com.zachery.omnidevient.sense.LightspeedCore.SpinePhase
import com.zachery.omnidevient.sense.LightspeedCore.SpineState
import com.zachery.omnidevient.sense.LightspeedCore.spineDown
import com.zachery.omnidevient.sense.LightspeedCore.spineMove
import com.zachery.omnidevient.sense.LightspeedCore.SpineVerdict
import com.zachery.omnidevient.sense.LightspeedCore.spineUp
import com.zachery.omnidevient.sense.LightspeedCore.tapRadiusPx
import com.zachery.omnidevient.sense.LightspeedCore.velocityPxPerSec
import com.zachery.omnidevient.sense.LightspeedCore.windowSet
import com.zachery.omnidevient.sense.LightspeedCore.FLAG_NOT_TOUCHABLE
import com.zachery.omnidevient.sense.LightspeedCore.Edge
import com.zachery.omnidevient.sense.LightspeedCore.OmniAction
import com.zachery.omnidevient.sense.LightspeedCore.deflectorAction
import com.zachery.omnidevient.sense.LightspeedCore.cruisePick
import com.zachery.omnidevient.sense.LightspeedCore.cockpitPick
import com.zachery.omnidevient.sense.LightspeedCore.CockpitPick
import com.zachery.omnidevient.sense.LightspeedCore.gearCounterRotation
import com.zachery.omnidevient.sense.LightspeedCore.hudFor
import com.zachery.omnidevient.sense.LightspeedCore.Cursor
import com.zachery.omnidevient.sense.LightspeedCore.trackpadMove
import com.zachery.omnidevient.sense.LightspeedCore.clampTapMs
import com.zachery.omnidevient.sense.LightspeedCore.clampSwipeMs
import com.zachery.omnidevient.sense.LightspeedCore.macroFromPath
import com.zachery.omnidevient.sense.LightspeedCore.watchdog
import com.zachery.omnidevient.sense.LightspeedCore.automationAllowed

var passed = 0
fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    passed++; println("ok $name")
}
fun main() {
    // Spine: DOWN immediate, slop classifies after, small move still DOWN (not swallowed)
    var s = spineDown(100f, 500f, 0)
    check("down phase", s.phase == SpinePhase.DOWN)
    s = spineMove(s, 103f, 502f, 24)
    check("small move stays DOWN, state kept", s.phase == SpinePhase.DOWN && s.maxDist > 0f)
    s = spineMove(s, 100f, 700f, 24)
    check("vertical drag", s.phase == SpinePhase.DRAG_VERTICAL)
    check("tap verdict", spineUp(spineDown(0f,0f,0), 5f, 5f, 100, 72f) == SpineVerdict.TAP)
    check("long press", spineUp(spineDown(0f,0f,0), 5f, 5f, 600, 72f) == SpineVerdict.LONG_PRESS)
    check("swipe right", spineUp(spineMove(spineDown(0f,0f,0),300f,10f,24),300f,10f,200,72f) == SpineVerdict.SWIPE_RIGHT)
    check("tap radius max(24dp,slop)", tapRadiusPx(3f, 24) == 72f && tapRadiusPx(1f, 40) == 40f)
    check("velocity", velocityPxPerSec(0f,0f,0,100f,0f,100) == 1000f)
    // Window set geometric pass-through
    val ws = windowSet(1080, 2340)
    check("8 windows", ws.size == 8)
    check("strips narrow touchable", ws.filter { it.name.startsWith("deflector") }.all { it.widthPx == 36 && it.touchable })
    check("visual not touchable", ws.first { it.name == "visual-fullscreen" }.let { !it.touchable && (it.flags and FLAG_NOT_TOUCHABLE) != 0 })
    check("sentinel 1x1", ws.first { it.name == "sentinel-1x1" }.widthPx == 1)
    // Deflectors
    check("left inward=back", deflectorAction(Edge.LEFT, SpineVerdict.SWIPE_RIGHT) == OmniAction.BACK)
    check("right inward=back", deflectorAction(Edge.RIGHT, SpineVerdict.SWIPE_LEFT) == OmniAction.BACK)
    check("outward none", deflectorAction(Edge.LEFT, SpineVerdict.SWIPE_LEFT) == OmniAction.NONE)
    check("down=cruise", deflectorAction(Edge.LEFT, SpineVerdict.SWIPE_DOWN) == OmniAction.OPEN_CRUISE)
    // Cruise two-axis + cancel
    check("cruise cancel at edge", cruisePick(0.5f, 10f, 6, 8).cancelled)
    val pick = cruisePick(0.5f, 36f + 90f * 2 + 5f, 6, 8)
    check("cruise cat/item", !pick.cancelled && pick.category == 3 && pick.item == 2)
    check("cruise clamps item", cruisePick(0.99f, 10000f, 6, 8).item == 7)
    // Cockpit rings
    check("cockpit east slot0 outer", cockpitPick(200f, 0f, 8, 100f) == CockpitPick(1, 0))
    check("cockpit south inner", cockpitPick(0f, 50f, 8, 100f) == CockpitPick(0, 2))
    check("gear counter-rotation", gearCounterRotation(90f, 8, 12) == -60f)
    // HUD
    check("hud text", hudFor(OmniAction.BACK, false).pillText == "Back")
    check("hud cloak", hudFor(OmniAction.TOGGLE_CLOAK, true).pillText == "Cloak off")
    // Trackpad + macros
    val c = trackpadMove(Cursor(500f, 500f), 10f, 0f, 1080, 2340)
    check("trackpad moves+accel", c.x > 510f)
    check("trackpad clamps", trackpadMove(Cursor(1079f, 0f), 500f, -500f, 1080, 2340).x == 1079f)
    check("tap clamp", clampTapMs(5) == 35L && clampTapMs(99999) == 2500L)
    check("swipe clamp", clampSwipeMs(5) == 60L && clampSwipeMs(99999) == 5000L)
    check("macro tap", macroFromPath(listOf(10f to 10f, 12f to 11f), 10, 72f).durationMs == 35L)
    check("macro swipe", macroFromPath(listOf(0f to 0f, 400f to 0f), 300, 72f).durationMs == 300L)
    // Watchdog
    check("watchdog healthy", !watchdog(true, 4, 4, 0).revive)
    check("watchdog revive dead", watchdog(false, 0, 4, 0).revive)
    check("watchdog backoff", watchdog(false, 0, 4, 2).nextDelayMs == 80_000L)
    // Toggles/automation opt-in
    check("automation opt-in gate", automationAllowed("STEALTH_CLOAK", true) && !automationAllowed("STEALTH_CLOAK", false))
    check("automation unknown denied", !automationAllowed("WIPE", true))
    println("LightspeedCoreTest: $passed/$passed PASS")
}
