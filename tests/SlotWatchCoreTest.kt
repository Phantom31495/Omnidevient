import com.zachery.omnidevient.roles.SlotWatchCore
import com.zachery.omnidevient.roles.SlotWatchCore.Event
import com.zachery.omnidevient.roles.SlotWatchCore.FlipBackPlan
import com.zachery.omnidevient.roles.SlotWatchCore.Verdict

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    // ---- catalog: the six slots Zachary named ----
    check("six slots", SlotWatchCore.SLOTS.size == 6)
    check("slot ids", SlotWatchCore.SLOTS.map { it.id } ==
        listOf("home", "assistant", "ime", "sms", "dialer", "browser"))
    check("role names", SlotWatchCore.slot("home").roleName == "android.app.role.HOME" &&
        SlotWatchCore.slot("assistant").roleName == "android.app.role.ASSISTANT" &&
        SlotWatchCore.slot("sms").roleName == "android.app.role.SMS" &&
        SlotWatchCore.slot("dialer").roleName == "android.app.role.DIALER" &&
        SlotWatchCore.slot("browser").roleName == "android.app.role.BROWSER")
    check("ime is not a RoleManager role", SlotWatchCore.slot("ime").roleName == null)

    // ---- verdicts, replaying 2026-12-15/16 real holders ----
    val home = SlotWatchCore.slot("home")
    check("pulse steal is drift",
        SlotWatchCore.verdict(home, "com.ringside.launcher", "com.umutk.pulse") == Verdict.DRIFTED)
    check("chosen holder held",
        SlotWatchCore.verdict(home, "com.ringside.launcher", "com.ringside.launcher") ==
            Verdict.HELD_AS_CHOSEN)
    check("chosen component matches holder package",
        SlotWatchCore.verdict(home, "com.ringside.launcher/.MainActivity",
            "com.ringside.launcher") == Verdict.HELD_AS_CHOSEN)
    check("unchosen never drifts",
        SlotWatchCore.verdict(home, null, "com.umutk.pulse") == Verdict.UNCHOSEN)
    check("blank chosen is unchosen",
        SlotWatchCore.verdict(home, "  ", "com.umutk.pulse") == Verdict.UNCHOSEN)
    check("unreadable actual is unknown, not drift",
        SlotWatchCore.verdict(home, "com.ringside.launcher", null) == Verdict.UNKNOWN)

    val ime = SlotWatchCore.slot("ime")
    check("ime component exact match, flattened forms equal",
        SlotWatchCore.verdict(ime, "com.zachery.jokerkeyboard/.JokerImeService",
            "com.zachery.jokerkeyboard/com.zachery.jokerkeyboard.JokerImeService") ==
            Verdict.HELD_AS_CHOSEN)
    check("ime same package different service is drift",
        SlotWatchCore.verdict(ime, "com.zachery.jokerkeyboard/.JokerImeService",
            "com.zachery.jokerkeyboard/.OtherService") == Verdict.DRIFTED)
    check("ime package-only chosen matches any of its services",
        SlotWatchCore.verdict(ime, "com.zachery.jokerkeyboard",
            "com.zachery.jokerkeyboard/.JokerImeService") == Verdict.HELD_AS_CHOSEN)

    // ---- evaluate over the live 2026-12-16 read, chosen = that read ----
    val live = mapOf(
        "home" to "com.ringside.launcher",
        "assistant" to "com.umutk.pulse",
        "sms" to "com.google.android.apps.messaging",
        "dialer" to "com.samsung.android.dialer",
        "browser" to "com.android.chrome",
        "ime" to "com.zachery.jokerkeyboard/.JokerImeService"
    )
    check("adopted live set: all held as chosen",
        SlotWatchCore.evaluate(live, live).all { it.verdict == Verdict.HELD_AS_CHOSEN })
    check("empty chosen: all unchosen, zero drift",
        SlotWatchCore.evaluate(emptyMap(), live).all { it.verdict == Verdict.UNCHOSEN })

    // ---- diff: alert once, dedupe, re-alert, clear, re-steal ----
    val chosen = mapOf("home" to "com.ringside.launcher", "assistant" to "com.zachery.omnidevient")
    val stolen = mapOf("home" to "com.umutk.pulse", "assistant" to "com.umutk.pulse")
    val t0 = 1_000_000L
    val (e1, m1) = SlotWatchCore.diff(SlotWatchCore.evaluate(chosen, stolen), emptyMap(), t0)
    check("two steals, two alerts",
        e1.size == 2 && e1.all { it is Event.DriftDetected })
    val (e2, m2) = SlotWatchCore.diff(
        SlotWatchCore.evaluate(chosen, stolen), m1, t0 + 60_000)
    check("same steal inside cooldown: silent", e2.isEmpty() && m2 == m1)
    val (e3, m3) = SlotWatchCore.diff(SlotWatchCore.evaluate(chosen, stolen), m1,
        t0 + SlotWatchCore.REALERT_COOLDOWN_MS)
    check("same steal after cooldown: re-alerts as still-present",
        e3.size == 2 && e3.all { it is Event.DriftStillPresent })
    val newThief = mapOf("home" to "com.other.launcher", "assistant" to "com.umutk.pulse")
    val (e4, _) = SlotWatchCore.diff(SlotWatchCore.evaluate(chosen, newThief), m3,
        t0 + SlotWatchCore.REALERT_COOLDOWN_MS + 60_000)
    check("new thief alerts immediately, old drift stays silent",
        e4.size == 1 && e4[0] is Event.DriftDetected &&
            e4[0].state.slot.id == "home")
    val restored = mapOf("home" to "com.ringside.launcher", "assistant" to "com.zachery.omnidevient")
    val (e5, m5) = SlotWatchCore.diff(SlotWatchCore.evaluate(chosen, restored), m3, t0 + 1)
    check("restored slots clear and drop marks",
        e5.size == 2 && e5.all { it is Event.DriftCleared } && m5.isEmpty())
    val (e6, _) = SlotWatchCore.diff(SlotWatchCore.evaluate(chosen, stolen), m5, t0 + 2)
    check("re-steal after clear alerts fresh",
        e6.size == 2 && e6.all { it is Event.DriftDetected })
    val (e7, m7) = SlotWatchCore.diff(
        SlotWatchCore.evaluate(chosen, mapOf("home" to null, "assistant" to null)), m1, t0 + 3)
    check("unreadable check: no events, marks kept", e7.isEmpty() && m7 == m1)

    // ---- flip-back planning: flag is the whole law ----
    val drifted = SlotWatchCore.evaluate(chosen, stolen).first { it.slot.id == "home" }
    val refused = SlotWatchCore.planFlipBack(drifted, authorized = false)
    check("flag OFF refuses, naming the flag",
        refused is FlipBackPlan.Refused && refused.reason.contains("OFF"))
    val ready = SlotWatchCore.planFlipBack(drifted, authorized = true)
    check("flag ON plans exact add-role-holder for chosen package",
        ready is FlipBackPlan.Ready &&
            ready.command ==
            "cmd role add-role-holder --user 0 android.app.role.HOME com.ringside.launcher")
    val held = SlotWatchCore.evaluate(chosen, restored).first { it.slot.id == "home" }
    check("no drift, no flip-back even authorized",
        SlotWatchCore.planFlipBack(held, authorized = true) is FlipBackPlan.Refused)
    val imeDrift = SlotWatchCore.evaluate(
        mapOf("ime" to "com.zachery.jokerkeyboard/.JokerImeService"),
        mapOf("ime" to "com.samsung.android.honeyboard/.service.HoneyBoardService")
    ).first { it.slot.id == "ime" }
    val imePlan = SlotWatchCore.planFlipBack(imeDrift, authorized = true)
    check("ime flip-back enables then sets chosen component",
        imePlan is FlipBackPlan.Ready && imePlan.command ==
            "ime enable com.zachery.jokerkeyboard/com.zachery.jokerkeyboard.JokerImeService; " +
            "ime set com.zachery.jokerkeyboard/com.zachery.jokerkeyboard.JokerImeService")
    val imePkgOnly = SlotWatchCore.evaluate(
        mapOf("ime" to "com.zachery.jokerkeyboard"),
        mapOf("ime" to "com.samsung.android.honeyboard/.service.HoneyBoardService")
    ).first { it.slot.id == "ime" }
    check("ime package-only chosen refuses rather than guessing a service",
        SlotWatchCore.planFlipBack(imePkgOnly, authorized = true) is FlipBackPlan.Refused)

    // ---- parsing + persistence round-trip ----
    check("parse holders: first package wins",
        SlotWatchCore.parseRoleHolders("com.umutk.pulse\n") == "com.umutk.pulse")
    check("parse holders: empty is none",
        SlotWatchCore.parseRoleHolders("") == null &&
            SlotWatchCore.parseRoleHolders(null) == null &&
            SlotWatchCore.parseRoleHolders("\n  \n") == null)
    val encoded = SlotWatchCore.encodeChosen(live)
    check("chosen encode/decode round-trips",
        SlotWatchCore.decodeChosen(encoded) == live)
    check("decode ignores junk and unknown slots",
        SlotWatchCore.decodeChosen("bogus\nnope=com.x\nhome=com.ringside.launcher\n=orphan") ==
            mapOf("home" to "com.ringside.launcher"))
    check("decode blank is empty", SlotWatchCore.decodeChosen(null).isEmpty())

    // ---- alert words name thief, chosen, and the authorization state ----
    check("alert body names both holders",
        SlotWatchCore.alertBody(drifted, false).contains("com.umutk.pulse") &&
            SlotWatchCore.alertBody(drifted, false).contains("com.ringside.launcher"))
    check("alert body states flag state honestly",
        SlotWatchCore.alertBody(drifted, false).contains("not authorized") &&
            SlotWatchCore.alertBody(drifted, true).contains("authorized"))

    println("SlotWatchCoreTest: all passed")
}
