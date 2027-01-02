package com.zachery.omnidevient.absorb.parity

import java.security.KeyPairGenerator
private var passed = 0; private var failed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") } else { failed++; println("FAIL $name") }
}

fun main() {
    // Module signer: real RSA sign/verify roundtrip + tamper refusal
    val kp = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    val certDer = ByteArray(64) { it.toByte() } // stand-in DER bytes; fingerprint = sha256
    val (spec, payload) = ModuleSignerCore.firstHouseModule()
    val signed = ModuleSignerCore.signPackage(spec, payload, certDer, kp.private)
    check("sign ok", signed is ModuleSignerCore.SignResult.Ok)
    val entries = (signed as ModuleSignerCore.SignResult.Ok).entries
    check("verify ok", ModuleSignerCore.verifySigned(entries, kp.public))
    check("fingerprint", signed.signerFingerprint == ModuleSignerCore.sha256Hex(certDer))
    val tampered = entries.toMutableMap()
    tampered["action.sh"] = "echo pwned".toByteArray()
    check("tamper refused", !ModuleSignerCore.verifySigned(tampered, kp.public))
    val other = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    check("wrong key refused", !ModuleSignerCore.verifySigned(entries, other.public))
    check("manifest rendered", String(entries[ModuleSignerCore.MANIFEST]!!).contains("id=house-hello"))
    check("missing entry refused", ModuleSignerCore.signPackage(spec, emptyMap(), certDer, kp.private)
        is ModuleSignerCore.SignResult.Refused)
    check("reserved name refused", ModuleSignerCore.signPackage(spec,
        payload + ("module.sig" to "x".toByteArray()), certDer, kp.private) is ModuleSignerCore.SignResult.Refused)
    check("zip slip refused", !ModuleSignerCore.safeEntryPath("../evil.sh") &&
        !ModuleSignerCore.safeEntryPath("/abs.sh") && ModuleSignerCore.safeEntryPath("lib/util.sh"))
    val plan = ModuleSignerCore.extractPlan("/data/modules", spec, entries)
    check("extract plan MODDIR", plan != null && plan.env["MODDIR"] == "/data/modules/house-hello" &&
        plan.files.all { it.startsWith("/data/modules/house-hello/") })
    check("extract plan slip null", ModuleSignerCore.extractPlan("/data", spec,
        mapOf("../x" to byteArrayOf(1))) == null)
    check("service decision", ModuleSignerCore.serviceDecision(true, true, true, false) ==
        ModuleSignerCore.ServiceDecision.START &&
        ModuleSignerCore.serviceDecision(true, false, true, false) ==
        ModuleSignerCore.ServiceDecision.SKIP_UNVERIFIED)

    // Hands gap: selector, swipe, keys, batch, settings, install, estop, files, pairing, settle
    val els = listOf(
        HandsGapCore.Element(0, "Pay now", "", "id/pay", "Button", 0, 0, 100, 50, true, false),
        HandsGapCore.Element(1, "Search", "search box", "id/q", "EditText", 0, 60, 100, 110, true, true),
    )
    check("selector text", HandsGapCore.find(els, HandsGapCore.Selector(text = "pay")).size == 1)
    check("selector editable", HandsGapCore.find(els, HandsGapCore.Selector(editableOnly = true)).single().index == 1)
    check("stale element", HandsGapCore.sameElement(els[0], els[0].copy(left = 2)) &&
        !HandsGapCore.sameElement(els[0], els[0].copy(text = "Other")))
    val swipe = HandsGapCore.swipePlan("up", 1080, 2400)
    check("swipe plan", swipe is HandsGapCore.SwipePlan.Ok && swipe.strokes.single().y1 > swipe.strokes.single().y2)
    check("swipe refused", HandsGapCore.swipePlan("diagonal", 1080, 2400) is HandsGapCore.SwipePlan.Refused)
    check("gesture caps", HandsGapCore.validateGesture(List(21) {
        HandsGapCore.Stroke(0f, 0f, 1f, 1f, 100) }) != null)
    check("key global", HandsGapCore.pressKeyPlan("back").route == HandsGapCore.KeyRoute.GLOBAL_ACTION)
    check("key refused", HandsGapCore.pressKeyPlan("power").route == HandsGapCore.KeyRoute.REFUSED)
    val steps = listOf(HandsGapCore.BatchStep("open", false),
        HandsGapCore.BatchStep("Pay", true), HandsGapCore.BatchStep("done", false))
    val held = HandsGapCore.runBatch(steps, { false }) { true }
    check("batch spend holds", held.completed == listOf("open") && held.stoppedAt == 1)
    val failedStep = HandsGapCore.runBatch(steps, { true }) { it.label != "Pay" }
    check("batch stops on failure", failedStep.completed == listOf("open") && failedStep.stoppedAt == 1)
    val allOk = HandsGapCore.runBatch(steps, { true }) { true }
    check("batch completes", allOk.completed.size == 3 && allOk.stoppedAt == null)
    check("setting ok", HandsGapCore.validateSetting("global", "adb_enabled", "1") == null)
    check("setting unlisted", HandsGapCore.validateSetting("global", "evil_key", "1") != null)
    check("setting bad value", HandsGapCore.validateSetting("global", "adb_enabled", "7") != null)
    check("install gate ok", HandsGapCore.installGate("AA", "aa", "BB", "bb", true).allowed)
    check("install gate wrong cert", !HandsGapCore.installGate("XX", "aa", "BB", "bb", true).allowed)
    check("install gate needs tap", !HandsGapCore.installGate("AA", "aa", "BB", "bb", false).allowed)
    val estop = HandsGapCore.Estop(); estop.pause()
    check("estop freezes act not read", !estop.allows(HandsGapCore.Tier.ACT) && estop.allows(HandsGapCore.Tier.READ))
    check("estop agent cannot resume", !estop.resume(byOperator = false) && estop.paused)
    check("estop operator resumes", estop.resume(byOperator = true) && !estop.paused)
    check("file scope", HandsGapCore.fileAccessAllowed("/sdcard/Download/a.txt", listOf("/sdcard/Download")) &&
        !HandsGapCore.fileAccessAllowed("/sdcard/Download/../keystore", listOf("/sdcard/Download")) &&
        !HandsGapCore.fileAccessAllowed("/etc/passwd", listOf("/sdcard/Download")))
    val pairing = HandsGapCore.PairingRegistry()
    check("pairing needs approval", !pairing.pair("c1", HandsGapCore.ClientScope.READ, false))
    pairing.pair("c1", HandsGapCore.ClientScope.READ, true)
    check("pairing scope", pairing.mayCall("c1", HandsGapCore.Tier.READ) &&
        !pairing.mayCall("c1", HandsGapCore.Tier.ACT) && !pairing.mayCall("nobody", HandsGapCore.Tier.READ))
    pairing.revoke("c1")
    check("pairing revoked", !pairing.mayCall("c1", HandsGapCore.Tier.READ))
    val settle = HandsGapCore.SettleDetector(3)
    check("settle", !settle.poll("a") && !settle.poll("a") && settle.poll("a") && !settle.poll("b"))

    println("ParitySignerHandsTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
