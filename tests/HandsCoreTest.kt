package com.zachery.omnidevient.hands

/**
 * Headless tests for the Omni Hands gate core — the Kotlin port of
 * the 2026-12-15 prototype's 14 gate tests, plus registry shape.
 * Pure Kotlin, no Android: HandsCore.kt + this file, run main().
 */
private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

private fun kind(s: HandsCore.Session, tool: String, label: String = "",
                 fg: String = "", pw: Boolean = false, secret: Boolean = false) =
    HandsCore.decide(s, tool, label, fg, pw, secret).kind

fun main() {
    val allow = HandsCore.DecisionKind.ALLOW
    val refuse = HandsCore.DecisionKind.REFUSE
    val hold = HandsCore.DecisionKind.HOLD_SPEND

    // Registry shape: exactly 17, 6/6/5, spend is not a tool.
    check("surface is exactly 17 tools", HandsCore.TOOLS.size == 17)
    check("6 read tools", HandsCore.TOOLS.count { it.tier == HandsCore.Tier.READ } == 6)
    check("6 act tools", HandsCore.TOOLS.count { it.tier == HandsCore.Tier.ACT } == 6)
    check("5 admin tools", HandsCore.TOOLS.count { it.tier == HandsCore.Tier.ADMIN } == 5)
    check("no pay/spend tool exists", HandsCore.TOOLS.none { it.name.contains("pay") || it.name.contains("spend") })
    check("tool names unique", HandsCore.TOOLS.map { it.name }.distinct().size == 17)

    val read = HandsCore.Session(HandsCore.Scope.PHONE_READ)
    val act = HandsCore.Session(HandsCore.Scope.PHONE_ACT)
    val admin = HandsCore.Session(HandsCore.Scope.PHONE_ADMIN)

    // Scopes: refused, not downgraded.
    check("read tool under read scope", kind(read, "screen_snapshot") == allow)
    check("act refused under read scope", kind(read, "tap", "Settings") == refuse)
    check("admin refused under act scope", kind(act, "shell") == refuse)
    check("admin allowed under admin scope", kind(admin, "shell") == allow)
    check("read allowed under admin scope", kind(admin, "phone_status") == allow)
    check("unknown tool refused", kind(admin, "pay_now") == refuse)

    // Spend gate: label lexicon holds before execution.
    check("Buy with GPay held", kind(act, "tap", "Buy with GPay") == hold)
    check("Place order held", kind(act, "tap", "Place order") == hold)
    check("Pay held", kind(act, "tap", "Pay") == hold)
    check("Delete account held", kind(act, "tap", "Delete account") == hold)
    check("ordinary tap allowed", kind(act, "tap", "Settings") == allow)
    check("Payment methods is not spend", kind(act, "tap", "Payment methods") == allow)
    check("spend label on read tool not held", kind(read, "screen_snapshot", "Pay") == allow)

    // Single-use approval: bound, expiring, decline clears.
    val gate = HandsCore.SpendGate(ttlMs = 1_000)
    val token = gate.issue("tap", "Place order", nowMs = 0)
    check("approval pending", gate.hasPending(500))
    check("wrong label cannot consume", !gate.consume(token, "tap", "Buy now", 500))
    check("approval consumes once", gate.consume(token, "tap", "Place order", 500))
    check("replay fails (single-use)", !gate.consume(token, "tap", "Place order", 500))
    val token2 = gate.issue("tap", "Place order", nowMs = 0)
    check("expired approval fails", !gate.consume(token2, "tap", "Place order", 2_000))
    gate.issue("tap", "Pay", nowMs = 0)
    gate.decline()
    check("decline leaves nothing pending", !gate.hasPending(0))

    // Sensitive-app guard: act refused whatever the scope.
    check("act refused in bank app", kind(admin, "tap", "Balance", fg = "com.example.bank") == refuse)
    check("launch of wallet refused", kind(act, "launch_app", fg = "com.paypal.android") == refuse)
    check("read in bank app allowed", kind(read, "screen_snapshot", fg = "com.example.bank") == allow)

    // Secret typing.
    check("plain text in password field refused",
        kind(act, "type_text", pw = true, secret = false) == refuse)
    check("secret path in password field allowed",
        kind(act, "type_text", pw = true, secret = true) == allow)
    check("plain text in normal field allowed", kind(act, "type_text") == allow)

    // Pause (estop) and revoke.
    val paused = HandsCore.Session(HandsCore.Scope.PHONE_ADMIN).apply { paused = true }
    check("paused: act frozen", kind(paused, "tap", "Settings") == refuse)
    check("paused: reads continue", kind(paused, "phone_status") == allow)
    check("paused: pause tool can resume", kind(paused, "pause") == allow)
    val revoked = HandsCore.Session(HandsCore.Scope.PHONE_ADMIN).apply { revoked = true }
    check("revoked: everything refused", kind(revoked, "phone_status") == refuse)

    // Snapshot numbering + diff.
    val (body, sig) = HandsCore.renderSnapshot(listOf("Settings", "Wi-Fi"), null)
    check("snapshot numbered", body == "1. Settings\n2. Wi-Fi")
    val (again, _) = HandsCore.renderSnapshot(listOf("Settings", "Wi-Fi"), sig)
    check("repeat snapshot is diff-only", again == "no change")
    val (changed, _) = HandsCore.renderSnapshot(listOf("Settings"), sig)
    check("changed snapshot re-renders", changed == "1. Settings")

    // Audit ledger records in order, caps.
    val ledger = HandsCore.AuditLedger(cap = 2)
    ledger.record(1, "tap", "held-for-approval", "Place order")
    ledger.record(2, "tap", "ok", "Settings")
    ledger.record(3, "shell", "refused", "scope")
    check("ledger caps and keeps newest",
        ledger.read().map { it.tool } == listOf("tap", "shell"))

    println("HandsCoreTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
