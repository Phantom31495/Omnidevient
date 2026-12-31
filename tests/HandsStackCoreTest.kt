package com.zachery.omnidevient.hands

/** Headless differential tests for the absorbed stack mechanisms. */
private var passed = 0
private var failed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

fun main() {
    val allow = HandsStackCore.RouteKind.ALLOW
    val refuse = HandsStackCore.RouteKind.REFUSE

    // Oktobot affinity: background session, live display.
    val bg = HandsStackCore.DisplaySession("s1", HandsStackCore.DisplayKind.BACKGROUND, 7, 0)
    check("bg call on bound display allowed",
        HandsStackCore.decideRoute(bg, 7, false, 7).kind == allow)
    check("bg untagged call allowed on bound display",
        HandsStackCore.decideRoute(bg, -1, false, 7).kind == allow)
    check("bg dead display refused, no fallback",
        HandsStackCore.decideRoute(bg, 7, false, -1).reason.contains("NO_FALLBACK"))
    check("bg replaced display refused",
        HandsStackCore.decideRoute(bg, 7, false, 9).kind == refuse)
    check("bg display_id mismatch refused",
        HandsStackCore.decideRoute(bg, 3, false, 7).kind == refuse)
    check("bg session rejects foreground-marked work",
        HandsStackCore.decideRoute(bg, 7, true, 7).kind == refuse)

    // Foreground: explicit marking only.
    val fg = HandsStackCore.DisplaySession("s2", HandsStackCore.DisplayKind.FOREGROUND, 0, 0)
    check("fg marked call allowed",
        HandsStackCore.decideRoute(fg, 0, true, 0).kind == allow)
    check("fg unmarked call refused",
        HandsStackCore.decideRoute(fg, 0, false, 0).kind == refuse)
    check("fg call tagged bg display refused",
        HandsStackCore.decideRoute(fg, 7, true, 0).kind == refuse)

    // Lease: exclusive, touch revokes.
    val lease = HandsStackCore.LeaseGate()
    check("lease acquire", lease.acquire("merlin", 100))
    check("lease exclusive", !lease.acquire("other", 110))
    check("holder may control", lease.mayControl("merlin"))
    lease.noteLocalTouch(120)
    check("touch revokes", lease.revokedByTouch() && !lease.mayControl("merlin"))
    check("after touch revoke, new lease possible", lease.acquire("other", 130))
    lease.release("other")
    check("release frees", lease.acquire("merlin", 140))

    // Mimic registry: pairing one-time, hashed tokens, rules.
    val reg = HandsStackCore.ClientRegistry()
    val code = reg.openPairing(nowMs = 0)
    check("wrong pairing code refused",
        reg.redeemPairing("deadbeef", "merlin", HandsCore.Scope.PHONE_ACT, 10) == null)
    val token = reg.redeemPairing(code, "merlin", HandsCore.Scope.PHONE_ACT, 20)
    check("pairing mints token", token != null && token.length == 48)
    check("pairing window closed after redeem",
        reg.redeemPairing(code, "evil", HandsCore.Scope.PHONE_ADMIN, 30) == null)
    check("authenticate good token", reg.authenticate("merlin", token!!) != null)
    check("authenticate bad token refused", reg.authenticate("merlin", "nope") == null)
    val code2 = reg.openPairing(nowMs = 0, ttlMs = 100)
    check("expired pairing refused",
        reg.redeemPairing(code2, "late", HandsCore.Scope.PHONE_READ, 200) == null)
    val client = reg.client("merlin")!!
    check("default ASK: read allowed",
        reg.resolve(client, "READ", "any.app") == HandsStackCore.RuleDecision.ALLOW)
    check("default ASK: act asks",
        reg.resolve(client, "ACT", "any.app") == HandsStackCore.RuleDecision.ASK)
    client.rules["ACT|*"] = HandsStackCore.RuleDecision.ALLOW
    check("wildcard rule applies",
        reg.resolve(client, "ACT", "any.app") == HandsStackCore.RuleDecision.ALLOW)
    client.rules["ACT|bank.app"] = HandsStackCore.RuleDecision.DENY
    check("exact rule beats wildcard",
        reg.resolve(client, "ACT", "bank.app") == HandsStackCore.RuleDecision.DENY)
    client.mode = HandsStackCore.ApprovalMode.DENY
    client.rules.clear()
    check("deny mode denies read too",
        reg.resolve(client, "READ", "any.app") == HandsStackCore.RuleDecision.DENY)
    reg.revoke("merlin")
    check("revoked client cannot authenticate", reg.authenticate("merlin", token) == null)

    // ARC redaction.
    check("email redacted", HandsStackCore.redact("mail zack@example.com ok") == "mail [email] ok")
    check("phone redacted", HandsStackCore.redact("call 555-123-4567") == "call [phone]")
    check("card redacted", !HandsStackCore.redact("4111 1111 1111 1111").contains("4111"))
    check("ssn redacted", HandsStackCore.redact("123-45-6789") == "[ssn]")
    check("otp redacted", HandsStackCore.redact("Your code: 123456").contains("[otp]"))
    check("plain text untouched", HandsStackCore.redact("Settings Wi-Fi Bluetooth") == "Settings Wi-Fi Bluetooth")
    check("containsPii", HandsStackCore.containsPii("a@b.co") && !HandsStackCore.containsPii("hello"))

    // Relay frames round-trip + backoff.
    val f = HandsStackCore.Frame(HandsStackCore.FrameType.TOOL_CALL, 42, "s1", "merlin",
        "tap", 7, false, "{\"label\":\"Say \\\"hi\\\"\\nnow\"}")
    val back = HandsStackCore.decodeFrame(HandsStackCore.encodeFrame(f))
    check("frame round-trip", back == f)
    check("bad frame refused", HandsStackCore.decodeFrame("{\"type\":\"bogus\"}") == null)
    check("backoff grows and caps",
        HandsStackCore.backoffMs(0) == 1000L && HandsStackCore.backoffMs(3) == 8000L &&
            HandsStackCore.backoffMs(20) == 30_000L)

    // VirtualStage pacing/codec.
    check("h264 chosen when available",
        HandsStackCore.chooseCodec(true, true) == HandsStackCore.PreviewCodec.H264)
    check("jpeg fallback when encoder over limits",
        HandsStackCore.chooseCodec(true, false) == HandsStackCore.PreviewCodec.JPEG)
    val pacer = HandsStackCore.FramePacer(60)
    check("first frame presents", pacer.shouldPresent(0))
    check("frame inside 60fps budget drops", !pacer.shouldPresent(8))
    check("frame after budget presents", pacer.shouldPresent(17))
    check("idle expiry", pacer.idleExpired(17 + 31_000))

    // Mimic persistence: export/import round-trip, hashes only.
    val regP = HandsStackCore.ClientRegistry()
    val tok = regP.mintLegacy("merlin", HandsCore.Scope.PHONE_ACT)
    regP.client("merlin")!!.rules["ACT|*"] = HandsStackCore.RuleDecision.ASK
    val state = regP.exportState()
    check("export carries no raw token", !state.contains(tok))
    val reg2 = HandsStackCore.ClientRegistry()
    check("import restores client", reg2.importState(state) == 1 &&
        reg2.authenticate("merlin", tok) != null &&
        reg2.authenticate("merlin", "wrong") == null &&
        reg2.client("merlin")!!.rules["ACT|*"] == HandsStackCore.RuleDecision.ASK)

    println("HandsStackCore: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
