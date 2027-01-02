import com.zachery.omnidevient.absorb.history.ControlGuardCore.Session
import com.zachery.omnidevient.absorb.history.ControlGuardCore.Surface
import com.zachery.omnidevient.absorb.history.ControlGuardCore.ControlState
import com.zachery.omnidevient.absorb.history.ControlGuardCore.SpecialGrant
import com.zachery.omnidevient.absorb.history.ControlGuardCore.startDrive
import com.zachery.omnidevient.absorb.history.ControlGuardCore.onUserTouch
import com.zachery.omnidevient.absorb.history.ControlGuardCore.reDrive
import com.zachery.omnidevient.absorb.history.ControlGuardCore.mayAct
import com.zachery.omnidevient.absorb.history.ControlGuardCore.recordCompleted
import com.zachery.omnidevient.absorb.history.ControlGuardCore.grantVerdict
import com.zachery.omnidevient.absorb.history.ControlGuardCore.allowAllMayTouchHolder

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name"); println("ok: $name")
}

fun main() {
    var s = startDrive(Session(), Surface.FOREGROUND)
    check("driving foreground", s.state == ControlState.DRIVING && s.indicatorRequired)
    check("action allowed", mayAct(s, "tap", showsKeyboard = false).allowed)
    check("keyboard action refused foreground", !mayAct(s, "type", showsKeyboard = true).allowed)
    s = recordCompleted(s, "opened Settings")
    check("notification lists completed", s.notificationText.contains("opened Settings"))
    s = onUserTouch(s)
    check("touch stops", s.state == ControlState.TOUCH_STOPPED)
    check("no act after touch", !mayAct(s, "tap", false).allowed)
    check("startDrive does not resume touch-stop",
        startDrive(s, Surface.FOREGROUND).state == ControlState.TOUCH_STOPPED)
    s = reDrive(s, Surface.VSCREEN)
    check("explicit re-drive resumes", s.state == ControlState.DRIVING && s.indicatorRequired)
    check("background no indicator",
        !startDrive(Session(), Surface.BACKGROUND).indicatorRequired)
    check("idle cannot act", !mayAct(Session(), "tap", false).allowed)

    val none = grantVerdict(emptyMap())
    check("four grants owed with tap list", none.owed.size == 4 && none.tapList.size == 4 &&
        !none.allGranted)
    val all = grantVerdict(SpecialGrant.values().associateWith { true })
    check("all four read back granted", all.allGranted && all.owed.isEmpty())
    val partial = grantVerdict(mapOf(SpecialGrant.APPEAR_ON_TOP to true))
    check("partial grants exact owed", partial.granted.size == 1 && partial.owed.size == 3)
    check("allow-all holder untouched unless named",
        !allowAllMayTouchHolder(false) && allowAllMayTouchHolder(true))
    println("ControlGuardCoreTest: ALL PASS")
}
