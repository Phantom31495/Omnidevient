package com.zachery.omnidevient.absorb.history

/**
 * CONTROL GUARD CORE — foreground-control orders with no computing home:
 * 2026-12-22 his touch is the stopping point (background never interrupts
 * foreground; driving stops at touch until re-drive); no keyboard showing
 * during foreground control; continual notification listing completed
 * actions + Omni flash while controlling foreground/VScreen;
 * 2026-12-17 allow-all + four special-access grants (Appear on top, All
 * files, Modify system settings, Alarms & reminders) read back live,
 * none self-granted. Pure state machine; Android shell feeds touch /
 * grant readbacks in. Host -> PARTIAL until S24 proof.
 */
object ControlGuardCore {

    enum class ControlState { IDLE, DRIVING, TOUCH_STOPPED }
    enum class Surface { FOREGROUND, VSCREEN, BACKGROUND }

    data class Session(
        val state: ControlState = ControlState.IDLE,
        val surface: Surface = Surface.BACKGROUND,
        val completedActions: List<String> = emptyList(),
        val keyboardShowing: Boolean = false
    ) {
        /** Continual notification + flash required while driving fg/VScreen. */
        val indicatorRequired: Boolean
            get() = state == ControlState.DRIVING && surface != Surface.BACKGROUND
        val notificationText: String
            get() = if (completedActions.isEmpty()) "Omni controlling: no actions yet"
                    else "Omni controlling: " + completedActions.joinToString("; ")
    }

    fun startDrive(s: Session, surface: Surface): Session =
        if (s.state == ControlState.TOUCH_STOPPED) s // stays stopped until re-drive
        else s.copy(state = ControlState.DRIVING, surface = surface)

    /** His touch stops driving immediately, from any driving surface. */
    fun onUserTouch(s: Session): Session =
        if (s.state == ControlState.DRIVING) s.copy(state = ControlState.TOUCH_STOPPED) else s

    /** Only an explicit re-drive resumes after a touch-stop. */
    fun reDrive(s: Session, surface: Surface): Session =
        s.copy(state = ControlState.DRIVING, surface = surface)

    fun stop(s: Session): Session = s.copy(state = ControlState.IDLE)

    data class ActionVerdict(val allowed: Boolean, val reason: String)

    fun mayAct(s: Session, action: String, showsKeyboard: Boolean): ActionVerdict = when {
        s.state == ControlState.TOUCH_STOPPED ->
            ActionVerdict(false, "touch-stopped: his touch is the stopping point until re-drive")
        s.state != ControlState.DRIVING ->
            ActionVerdict(false, "not driving")
        s.surface == Surface.FOREGROUND && (showsKeyboard || s.keyboardShowing) ->
            ActionVerdict(false, "no keyboard during foreground control")
        action.isBlank() -> ActionVerdict(false, "blank action")
        else -> ActionVerdict(true, "allowed on ${s.surface}")
    }

    fun recordCompleted(s: Session, action: String): Session =
        s.copy(completedActions = s.completedActions + action)

    // ---- four special-access grants + allow-all readback verdict ----
    enum class SpecialGrant(val settingsPath: String) {
        APPEAR_ON_TOP("Settings > Apps > Special access > Appear on top > Omnidevient > Allow"),
        ALL_FILES("Settings > Apps > Special access > All files access > Omnidevient > Allow"),
        MODIFY_SYSTEM_SETTINGS("Settings > Apps > Special access > Modify system settings > Omnidevient > Allow"),
        ALARMS_REMINDERS("Settings > Apps > Special access > Alarms & reminders > Omnidevient > Allow")
    }

    data class GrantVerdict(
        val granted: List<SpecialGrant>, val owed: List<SpecialGrant>,
        val allGranted: Boolean, val tapList: List<String>
    )

    /** Readback is truth: a grant counts only when read back granted. */
    fun grantVerdict(readback: Map<SpecialGrant, Boolean>): GrantVerdict {
        val granted = SpecialGrant.values().filter { readback[it] == true }
        val owed = SpecialGrant.values().filter { readback[it] != true }
        return GrantVerdict(granted, owed, owed.isEmpty(), owed.map { it.settingsPath })
    }

    /** Allow-all never touches HOME/ASSISTANT/IME holders on ambiguity. */
    fun allowAllMayTouchHolder(holderExplicitlyNamed: Boolean): Boolean =
        holderExplicitlyNamed
}
