package com.zachery.omnidevient.workspace

private var passed = 0; private var failed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") } else { failed++; println("FAIL $name") }
}

fun main() {
    // Route honesty
    check("device owner route partial",
        DualCloneCore.chooseRoute(true, false, false).grade == DualCloneCore.Grade.PARTIAL)
    check("no owner no clone missing",
        DualCloneCore.chooseRoute(false, false, false).grade == DualCloneCore.Grade.MISSING)
    check("dual messenger design-only",
        DualCloneCore.chooseRoute(false, false, true).grade == DualCloneCore.Grade.DESIGN_ONLY)

    // Isolation: same package, two users = distinct sandboxes
    val merlin = DualCloneCore.AgentSlot("merlin", DualCloneCore.ProfileKind.PERSONAL, 0, "com.facebook.aura", "zachary")
    val arthur = DualCloneCore.AgentSlot("arthur", DualCloneCore.ProfileKind.MANAGED_WORK, 10, "com.facebook.aura", "arthur")
    check("clone isolation keys differ", merlin.isolationKey != arthur.isolationKey)

    // Ledger convergence: concurrent writes, both merge orders, same winner
    val a = DualCloneCore.Ledger("merlin"); val b = DualCloneCore.Ledger("arthur")
    a.append("STATE", "cycle", "001-merlin", 1000)
    b.append("STATE", "cycle", "001-arthur", 1000)
    a.merge(b.all()); b.merge(a.all())
    check("twins converge", a.materialize()["cycle"]!!.opId == b.materialize()["cycle"]!!.opId)
    check("merge idempotent", a.merge(b.all()) == 0)

    // Causal write beats concurrent winner after sync
    b.append("STATE", "cycle", "002", 2000)
    a.merge(b.deltaFor(a.clockSnapshot()))
    check("causal successor wins", a.materialize()["cycle"]!!.value == "002")
    check("delta empty when synced", b.deltaFor(a.clockSnapshot()).isEmpty())

    // Cycle gate
    check("no artifact missing", DualCloneCore.Cycle(1, "merlin", null, null, null).grade() == DualCloneCore.Grade.MISSING)
    check("self-verify design-only", DualCloneCore.Cycle(1, "merlin", "x", "merlin", "y").grade() == DualCloneCore.Grade.DESIGN_ONLY)
    check("cross-verified capped partial host-side",
        DualCloneCore.Cycle(1, "merlin", "x", "arthur", "y").grade() == DualCloneCore.Grade.PARTIAL)

    // Secret gate
    check("secret refused", !DualCloneCore.ledgerSafe("token=abc"))
    check("status allowed", DualCloneCore.ledgerSafe("omni PARTIAL, ssh down"))

    println("RESULT passed=$passed failed=$failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
