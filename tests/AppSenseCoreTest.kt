import com.zachery.omnidevient.appsense.AppSenseCore
import com.zachery.omnidevient.appsense.AppSenseCore.Action
import com.zachery.omnidevient.appsense.AppSenseCore.SenseEvent

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

private fun ev(pkg: String, action: Action, label: String, at: Long) =
    SenseEvent(pkg, action, label, "", at)

fun main() {
    // ---- privacy sanitization: typed text never enters the log ----
    val typed = AppSenseCore.sanitize(
        SenseEvent("com.example.chat", Action.TEXT, "my secret message", "EditText", 1_000))
    check("typed text never stored", typed.label.isEmpty())
    val pw = AppSenseCore.sanitize(
        SenseEvent("com.example.bank", Action.CLICK, "hunter2", "password field", 1_000))
    check("password-context label redacted", pw.label == "[redacted]")
    val long = AppSenseCore.sanitize(ev("com.example.a", Action.CLICK, "x".repeat(300), 1_000))
    check("label truncated to 80", long.label.length == 80)
    check("own package excluded from sensing",
        !AppSenseCore.shouldSense("com.zachery.omnidevient"))
    check("other apps sensed", AppSenseCore.shouldSense("com.example.a"))
    check("blank package not sensed", !AppSenseCore.shouldSense(""))

    // ---- structured log: coalesce, query, dwell ----
    val log = AppSenseCore.Log(capacity = 100)
    log.add(ev("com.example.a", Action.WINDOW, "Home", 0))
    log.add(ev("com.example.a", Action.CLICK, "Play", 1_000))
    log.add(ev("com.example.a", Action.CLICK, "Play", 1_400))   // coalesces
    log.add(ev("com.example.b", Action.WINDOW, "Inbox", 61_000))
    log.add(ev("com.example.b", Action.CLICK, "Send", 62_000))
    check("repeat within 800ms coalesced with count",
        log.all().size == 4 && log.all()[1].count == 2)
    check("query by package", log.query(pkg = "com.example.b").size == 2)
    check("query by action", log.query(action = Action.WINDOW).size == 2)
    check("query since", log.query(sinceMs = 61_000).size == 2)
    check("query limit keeps newest", log.query(limit = 1).single().label == "Send")
    val dwell = log.dwellMs(nowMs = 121_000)
    check("dwell from window changes", dwell["com.example.a"] == 61_000L &&
        dwell["com.example.b"] == 60_000L)
    val small = AppSenseCore.Log(capacity = 3)
    repeat(5) { small.add(ev("com.example.a", Action.CLICK, "b$it", it * 5_000L)) }
    check("ring capacity enforced, oldest dropped",
        small.all().size == 3 && small.all().first().label == "b2")

    // ---- JSONL round-trip (queryable on-device file format) ----
    val line = AppSenseCore.encode(ev("com.example.a", Action.CLICK, "Say \"hi\" \\ now", 42))
    val back = AppSenseCore.decode(line)
    check("jsonl round-trip survives quotes/backslash",
        back != null && back.label == "Say \"hi\" \\ now" && back.atMs == 42L)
    check("garbage line decodes to null, never throws",
        AppSenseCore.decode("not json at all") == null)

    // ---- shortcut mining: repeated sequence -> ranked proposal ----
    val events = mutableListOf<SenseEvent>()
    var t = 0L
    repeat(4) {
        events += ev("com.example.music", Action.WINDOW, "Library", t); t += 2_000
        events += ev("com.example.music", Action.CLICK, "Playlists", t); t += 2_000
        events += ev("com.example.music", Action.CLICK, "Morning Mix", t); t += 2_000
        events += ev("com.example.music", Action.CLICK, "Play", t); t += 300_000 // session gap
    }
    // a rarer sequence: only twice, below the proposal floor
    repeat(2) {
        events += ev("com.example.mail", Action.WINDOW, "Inbox", t); t += 2_000
        events += ev("com.example.mail", Action.CLICK, "Compose", t); t += 300_000
    }
    val proposals = AppSenseCore.mine(events)
    check("repeated sequence mined", proposals.isNotEmpty())
    val top = proposals.first()
    check("top proposal is the 4x music flow",
        top.frequency == 4 && top.steps.size == 4 &&
            top.steps.first().pkg == "com.example.music")
    check("subsumed shorter n-grams pruned",
        proposals.none { it.frequency == 4 && it.steps.size < 4 })
    check("below-floor sequence not proposed",
        proposals.none { it.steps.any { s -> s.pkg == "com.example.mail" } })
    check("time saved estimated positive", top.estSavedMsPerUse > 0 &&
        top.score == top.frequency * top.estSavedMsPerUse)
    check("proposal id deterministic",
        AppSenseCore.mine(events).first().id == top.id)
    check("empty history mines nothing", AppSenseCore.mine(emptyList()).isEmpty())

    // ---- replay plan + destructive word-gate ----
    val plan = AppSenseCore.replayPlan(top, wordGiven = false)
    check("safe proposal replays in one tap", plan.allowed && plan.steps.size == 4 &&
        plan.steps.first().kind == AppSenseCore.StepKind.LAUNCH)
    val destructive = AppSenseCore.Proposal(
        id = "x", steps = listOf(
            AppSenseCore.Step("com.example.files", AppSenseCore.StepKind.LAUNCH, ""),
            AppSenseCore.Step("com.example.files", AppSenseCore.StepKind.TAP, "Delete forever")),
        frequency = 5, estSavedMsPerUse = 900)
    check("destructive step detected", destructive.destructive)
    check("destructive replay blocked without his word",
        !AppSenseCore.replayPlan(destructive, wordGiven = false).allowed)
    check("destructive replay allowed with his word",
        AppSenseCore.replayPlan(destructive, wordGiven = true).allowed)
    check("send/pay labels are destructive-class",
        AppSenseCore.isDestructiveLabel("Send money") &&
            AppSenseCore.isDestructiveLabel("Pay now") &&
            !AppSenseCore.isDestructiveLabel("Play"))

    println("AppSenseCoreTest: ALL PASS")
}
