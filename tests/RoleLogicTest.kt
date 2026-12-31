import com.zachery.omnidevient.roles.RoleLogic

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    // ---- role catalog: every role declared with an exact Settings screen first ----
    check("five roles declared", RoleLogic.ROLES.size == 5)
    check("home exact screen first",
        RoleLogic.role("home").settingsActions.first() == "android.settings.HOME_SETTINGS")
    check("assistant exact screen first",
        RoleLogic.role("assistant").settingsActions.first() == "android.settings.VOICE_INPUT_SETTINGS")
    check("ime exact screen first",
        RoleLogic.role("ime").settingsActions.first() == "android.settings.INPUT_METHOD_SETTINGS")
    check("a11y exact screen first",
        RoleLogic.role("a11y").settingsActions.first() == "android.settings.ACCESSIBILITY_SETTINGS")
    check("notif exact screen first",
        RoleLogic.role("notif").settingsActions.first() ==
            "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS")
    check("every chain ends at top-level Settings",
        RoleLogic.ROLES.all { it.settingsActions.last() == "android.settings.SETTINGS" })
    check("every component is ours",
        RoleLogic.ROLES.all { it.component.startsWith(RoleLogic.PKG + "/") })

    // ---- verdicts: a declaration is never dressed as a holding ----
    check("not declared", RoleLogic.verdict(false, false, null) == "NOT_DECLARED")
    check("held by omni", RoleLogic.verdict(true, true, null) == "HELD_BY_OMNI")
    check("held by other",
        RoleLogic.verdict(true, false, "com.ringside.launcher/.MainActivity") ==
            "DECLARED_HELD_BY_OTHER")
    check("declared not held, holder unreadable",
        RoleLogic.verdict(true, false, null) == "DECLARED_NOT_HELD")
    check("our own holder string is not 'other'",
        RoleLogic.verdict(true, false, "com.zachery.omnidevient/.roles.HomeActivity") ==
            "DECLARED_NOT_HELD")
    check("state words name the holder",
        RoleLogic.stateWords("DECLARED_HELD_BY_OTHER", "com.ringside.launcher")
            .contains("com.ringside.launcher"))

    // ---- secure-list membership (both flattened forms) ----
    val list = "com.a/.Svc:com.zachery.omnidevient/.door.OmniAccessibilityService:com.b/.Svc"
    check("in list, full form",
        RoleLogic.inSecureList(list, "com.zachery.omnidevient/.door.OmniAccessibilityService"))
    check("in list, package/class form",
        RoleLogic.inSecureList(
            "com.zachery.omnidevient/com.zachery.omnidevient.roles.OmniImeService",
            "com.zachery.omnidevient/.roles.OmniImeService"))
    check("in list, IME subtype suffix",
        RoleLogic.inSecureList(
            "com.a/.Ime;-123:com.zachery.omnidevient/.roles.OmniImeService;456",
            "com.zachery.omnidevient/.roles.OmniImeService"))
    check("not in list",
        !RoleLogic.inSecureList(list, "com.zachery.omnidevient/.roles.OmniImeService"))
    check("empty list", !RoleLogic.inSecureList("", "com.zachery.omnidevient/.x.Y"))
    check("null list", !RoleLogic.inSecureList(null, "com.zachery.omnidevient/.x.Y"))

    // ---- home app filtering ----
    val apps = listOf(
        RoleLogic.AppEntry("Settings", "com.android.settings", ".Settings"),
        RoleLogic.AppEntry("Omnidevient", "com.zachery.omnidevient", ".face.MainActivity"),
        RoleLogic.AppEntry("Setmore", "com.setmore", ".Main"),
        RoleLogic.AppEntry("Camera", "com.sec.camera", ".Camera")
    )
    check("own package excluded from drawer",
        RoleLogic.filterApps(apps, "").none { it.pkg == RoleLogic.PKG })
    check("empty query alphabetical",
        RoleLogic.filterApps(apps, "").map { it.label } ==
            listOf("Camera", "Setmore", "Settings"))
    check("prefix matches first",
        RoleLogic.filterApps(apps, "set").map { it.label } ==
            listOf("Setmore", "Settings"))
    check("package substring matches",
        RoleLogic.filterApps(apps, "sec.cam").map { it.label } == listOf("Camera"))
    check("no match is empty", RoleLogic.filterApps(apps, "zzzz").isEmpty())

    // ---- keyboard state machine ----
    var s = RoleLogic.KbState()
    var fx: RoleLogic.KbEffect
    val r1 = RoleLogic.applyKey(s, "h"); s = r1.first; fx = r1.second
    check("letter commits lowercase",
        fx == RoleLogic.KbEffect.Commit("h") && s.composing == "h")
    val r2 = RoleLogic.applyKey(s, "SHIFT"); s = r2.first
    check("shift once armed", s.shift == RoleLogic.Shift.ONCE)
    val r3 = RoleLogic.applyKey(s, "i"); s = r3.first; fx = r3.second
    check("shift-once uppercases and is spent",
        fx == RoleLogic.KbEffect.Commit("I") && s.shift == RoleLogic.Shift.OFF)
    check("composing tracks word lowercase", s.composing == "hi")
    val r4 = RoleLogic.applyKey(s, "CAPS"); s = r4.first
    val r5 = RoleLogic.applyKey(s, "a"); s = r5.first; fx = r5.second
    check("caps survives a letter",
        fx == RoleLogic.KbEffect.Commit("A") && s.shift == RoleLogic.Shift.CAPS)
    val r6 = RoleLogic.applyKey(s, "SHIFT"); s = r6.first
    check("shift tap clears caps", s.shift == RoleLogic.Shift.OFF)
    val r7 = RoleLogic.applyKey(s, "SPACE"); s = r7.first; fx = r7.second
    check("space commits and clears composing",
        fx == RoleLogic.KbEffect.Commit(" ") && s.composing.isEmpty())
    val r8 = RoleLogic.applyKey(s, "SYM"); s = r8.first
    check("symbols layer", s.layer == RoleLogic.Layer.SYMBOLS)
    val r9 = RoleLogic.applyKey(s, "1"); s = r9.first; fx = r9.second
    check("digit commits, composing cleared",
        fx == RoleLogic.KbEffect.Commit("1") && s.composing.isEmpty())
    val r10 = RoleLogic.applyKey(s, "ABC"); s = r10.first
    check("back to letters", s.layer == RoleLogic.Layer.LETTERS)
    val r11 = RoleLogic.applyKey(s.copy(composing = "abc"), "DEL")
    check("delete effect + composing shrinks",
        r11.second == RoleLogic.KbEffect.Delete && r11.first.composing == "ab")
    check("enter effect",
        RoleLogic.applyKey(s, "ENTER").second == RoleLogic.KbEffect.Enter)
    check("hide effect",
        RoleLogic.applyKey(s, "HIDE").second == RoleLogic.KbEffect.Hide)
    check("switch effect",
        RoleLogic.applyKey(s, "SWITCH").second == RoleLogic.KbEffect.SwitchIme)
    check("every layer has rows with DEL or ENTER",
        RoleLogic.Layer.values().all { layer ->
            RoleLogic.rowsFor(layer).flatten().contains("ENTER")
        })
    check("accept suggestion replaces composing word",
        RoleLogic.acceptSuggestion(RoleLogic.KbState(composing = "hel"), "hello") ==
            (3 to "hello "))

    // ---- completions + auto-cap ----
    check("completions need 2+ letters", RoleLogic.completions("h").isEmpty())
    check("completions prefix-match",
        RoleLogic.completions("hel").contains("help"))
    check("completions exclude the exact word",
        !RoleLogic.completions("help").contains("help"))
    check("completions capped at 3", RoleLogic.completions("th").size <= 3)
    check("auto-cap at empty field", RoleLogic.shouldAutoCap(""))
    check("auto-cap after period", RoleLogic.shouldAutoCap("Done. "))
    check("no auto-cap mid-sentence", !RoleLogic.shouldAutoCap("hello wor"))

    println("RoleLogicTest: all passed")
}
