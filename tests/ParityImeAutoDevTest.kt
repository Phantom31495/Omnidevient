package com.zachery.omnidevient.absorb.parity

private var passed = 0; private var failed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") } else { failed++; println("FAIL $name") }
}

fun main() {
    // IME terminal modifiers
    val mm = ImeGapCore.ModifierMachine()
    mm.tap(ImeGapCore.Modifier.CTRL)
    check("ctrl one-shot", mm.state(ImeGapCore.Modifier.CTRL) == ImeGapCore.ModState.ONE_SHOT &&
        mm.metaState() == 4096)
    mm.consumeAfterKey()
    check("one-shot consumed", mm.state(ImeGapCore.Modifier.CTRL) == ImeGapCore.ModState.OFF)
    mm.tap(ImeGapCore.Modifier.ALT, doubleTap = true); mm.consumeAfterKey()
    check("locked persists", mm.state(ImeGapCore.Modifier.ALT) == ImeGapCore.ModState.LOCKED)
    check("terminal keys", ImeGapCore.terminalKeyCode("ESC") == 111 &&
        ImeGapCore.terminalKeyCode("F1") == 131 && ImeGapCore.terminalKeyCode("F12") == 142 &&
        ImeGapCore.terminalKeyCode("F13") == null)
    check("ctrl-c byte", ImeGapCore.ctrlByte('c') == 3)
    // Clipboard
    val clip = ImeGapCore.ClipboardHistory(capacity = 3)
    check("password copy excluded", !clip.add("hunter2", 0, fromPasswordField = true))
    clip.add("one", 0); clip.add("123456", 0, sensitive = true); clip.add("two", 0)
    check("clip newest first", clip.list(0).first().text == "two")
    check("sensitive expires", clip.list(61_000).none { it.text == "123456" })
    check("sensitive detect", ImeGapCore.looksSensitive("123456") && !ImeGapCore.looksSensitive("hello world"))
    // Macros
    val macros = ImeGapCore.MacroStore()
    macros.put("sig", "— Zachary"); macros.put("addr", "line1\nline2")
    check("macro expand in text", macros.expandInText("thanks sig") == "thanks — Zachary")
    val encoded = macros.encode(); val restored = ImeGapCore.MacroStore(); restored.decode(encoded)
    check("macro codec", restored.expand("addr") == "line1\nline2")
    // Glide: path along h-e-l-l-o keys
    val layout = ImeGapCore.qwertyLayout().associateBy { it.ch }
    fun pathOf(word: String) = word.map { layout[it]!!.x to layout[it]!!.y }
    val cands = ImeGapCore.glideCandidates(pathOf("hello"), listOf("hello", "jello", "world", "help"))
    check("glide hello first", cands.firstOrNull() == "hello")
    check("glide wrong start excluded", ImeGapCore.glideScore("world", pathOf("hello"), ImeGapCore.qwertyLayout()) == Double.MAX_VALUE)
    // Predict + autocorrect
    val dict = mapOf("hello" to 100, "help" to 50, "hell" to 10, "world" to 80)
    check("predict", ImeGapCore.predict("hel", dict).first() == "hello")
    check("autocorrect", ImeGapCore.autocorrect("helo", dict) == "hello" &&
        ImeGapCore.autocorrect("hello", dict) == null && ImeGapCore.autocorrect("abc123", dict) == null)
    // Dictation polish + recovery + mode
    check("polish", ImeGapCore.polishTranscript("um hello world period i am here") == "Hello world. I am here.")
    check("polish keeps numbers", ImeGapCore.polishTranscript("call 5551234 at 3").contains("5551234"))
    val rec = ImeGapCore.DictationRecovery(); rec.park("lost words", 0)
    check("recovery park/take", rec.latest() == "lost words" && rec.take() == "lost words" && rec.size() == 0)
    check("dictation mode gate", ImeGapCore.dictationAllowed(ImeGapCore.DictationMode.ON_DEVICE, false, false) &&
        !ImeGapCore.dictationAllowed(ImeGapCore.DictationMode.OWN_KEY_CLOUD, false, true))

    // Automation + store
    val recipe = AutomationStoreCore.Recipe("r1", AutomationStoreCore.TriggerType.TIME, "07:30",
        listOf("launch_app", "tap"), requiresApproval = false)
    check("recipe valid", AutomationStoreCore.validateRecipe(recipe).isEmpty())
    check("recipe admin needs approval", AutomationStoreCore.validateRecipe(
        recipe.copy(actions = listOf("shell"))).isNotEmpty())
    val roundtrip = AutomationStoreCore.decodeRecipes(AutomationStoreCore.encodeRecipes(listOf(recipe)))
    check("recipe codec", roundtrip == listOf(recipe))
    val wd = AutomationStoreCore.Watchdog(AutomationStoreCore.Quota(maxToolCalls = 2), 0)
    check("watchdog calls", wd.onToolCall(0, 0) == AutomationStoreCore.RunVerdict.CONTINUE &&
        wd.onToolCall(0, 0) == AutomationStoreCore.RunVerdict.CONTINUE &&
        wd.onToolCall(0, 0) == AutomationStoreCore.RunVerdict.KILL_TOOL_CALLS)
    val wd2 = AutomationStoreCore.Watchdog(AutomationStoreCore.Quota(maxWallMs = 1000), 0)
    check("watchdog wall", wd2.check(2000, 0) == AutomationStoreCore.RunVerdict.KILL_WALL)
    val gate = AutomationStoreCore.ApprovalGate(ttlMs = 1000); gate.request("a1", 0)
    check("approval agent refused", !gate.approve("a1", 10, byOperator = false))
    check("approval once", gate.approve("a1", 10, byOperator = true) && !gate.approve("a1", 20, byOperator = true))
    val gate2 = AutomationStoreCore.ApprovalGate(ttlMs = 1000); gate2.request("a2", 0)
    check("approval expiry shelves", gate2.shelveIfExpired(2000) == "a2")
    val apps = listOf(
        AutomationStoreCore.AppOwnership("com.house.app", "com.zachery.omnidevient", AutomationStoreCore.Channel.HOUSE_CATALOG),
        AutomationStoreCore.AppOwnership("org.foss.app", "com.android.vending", AutomationStoreCore.Channel.PLAY),
    )
    val findings = AutomationStoreCore.federationAudit(apps, setOf("com.house.app"), setOf("org.foss.app"))
    check("federation audit", findings.size == 1 && findings[0].pkg == "org.foss.app" &&
        findings[0].expected == AutomationStoreCore.Channel.OBTAINIUM)
    val mig = listOf(AutomationStoreCore.MigrationEntry("a", AutomationStoreCore.Channel.PUNKSTORE_QUARANTINE,
        AutomationStoreCore.Channel.PLAY, AutomationStoreCore.MigrationState.MIGRATED))
    check("migration orphan", AutomationStoreCore.migrationOrphans(mig, mapOf("a" to null)) == listOf("a") &&
        AutomationStoreCore.migrationOrphans(mig, mapOf("a" to "com.android.vending")).isEmpty())
    val qApps = listOf(AutomationStoreCore.AppOwnership("bad.app", "punk", AutomationStoreCore.Channel.PUNKSTORE_QUARANTINE))
    val violations = AutomationStoreCore.quarantineViolations(qApps,
        mapOf("bad.app" to AutomationStoreCore.GrantState("bad.app", accessibility = true, deviceAdmin = false, googleSignedIn = true)))
    check("quarantine violations", violations.size == 2)
    check("silent update gate", AutomationStoreCore.silentUpdateAllowed(
        AutomationStoreCore.Channel.HOUSE_CATALOG, true, true, true) &&
        !AutomationStoreCore.silentUpdateAllowed(AutomationStoreCore.Channel.PLAY, true, true, true))
    val retained = listOf(
        AutomationStoreCore.RetainedApk("a", 1, 100, 0),
        AutomationStoreCore.RetainedApk("a", 2, 100, 10),
        AutomationStoreCore.RetainedApk("b", 1, 100, 20),
    )
    val (keep, evict) = AutomationStoreCore.retentionPlan(retained, 150)
    check("retention budget", keep.size == 1 && keep[0].pkg == "b" && evict.size == 2)
    check("release offer", AutomationStoreCore.updateOffer(5,
        AutomationStoreCore.Release(6, "app.apk", "abc")) != null &&
        AutomationStoreCore.updateOffer(6, AutomationStoreCore.Release(6, "app.apk", "abc")) == null)

    // DevTools offline
    check("sha256 known", DevToolsOfflineCore.sha256Hex("abc") ==
        "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
    check("base64 roundtrip", DevToolsOfflineCore.base64Decode(DevToolsOfflineCore.base64Encode("omni")) == "omni")
    val jwt = DevToolsOfflineCore.decodeJwt(
        DevToolsOfflineCore.base64Encode("""{"alg":"none"}""").trimEnd('=') + "." +
        java.util.Base64.getUrlEncoder().withoutPadding().encodeToString("""{"sub":"z","exp":100}""".toByteArray()) + ".sig")
    check("jwt decode+expiry", jwt != null && jwt.expiresAtSec == 100L && DevToolsOfflineCore.jwtExpired(jwt, 200))
    check("jwt invalid", DevToolsOfflineCore.decodeJwt("not-a-jwt") == null)
    // cron: daily 07:30 UTC from 2026-12-23T00:00Z
    val from = java.time.LocalDateTime.of(2026, 12, 23, 0, 0).toEpochSecond(java.time.ZoneOffset.UTC)
    val next = DevToolsOfflineCore.cronNext("30 7 * * *", from)
    check("cron next", next == from + 7 * 3600 + 30 * 60)
    check("cron invalid", DevToolsOfflineCore.cronNext("bogus", from) == null)
    val pretty = DevToolsOfflineCore.jsonPretty("""{"a":[1,2],"b":{"c":true}}""")
    check("json pretty", pretty is DevToolsOfflineCore.JsonResult.Ok && pretty.pretty.contains("\"a\": ["))
    check("json invalid", DevToolsOfflineCore.jsonPretty("""{"a":}""") is DevToolsOfflineCore.JsonResult.Bad)
    check("uuid v4 shape", DevToolsOfflineCore.uuidV4(ByteArray(16) { it.toByte() })
        .matches(Regex("""[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}""")))
    check("hex rgb", DevToolsOfflineCore.hexToRgb("#ff8000") == Triple(255, 128, 0))
    check("component risk", DevToolsOfflineCore.componentRisks(listOf(
        DevToolsOfflineCore.ComponentInfo(".Foo", "activity", exported = true, permission = null, enabled = true),
        DevToolsOfflineCore.ComponentInfo(".Bar", "activity", exported = true, permission = "perm", enabled = true),
    )).size == 1)

    println("ParityImeAutoDevTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
