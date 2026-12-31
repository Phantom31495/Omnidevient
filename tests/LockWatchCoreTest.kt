package com.zachery.omnidevient.admin

// host tests: streak, alert threshold, window expiry, success reset, lock gate
fun main() {
    var pass = 0; var fail = 0
    fun check(name: String, cond: Boolean) { if (cond) pass++ else { fail++; println("FAIL $name") } }
    val t = 1_000_000L
    val h1 = listOf(LockWatchCore.Event(t, false))
    check("streak2", LockWatchCore.decide(h1, LockWatchCore.Event(t + 1000, false)).streak == 2)
    check("no-alert-2", !LockWatchCore.decide(h1, LockWatchCore.Event(t + 1000, false)).alert)
    val h2 = h1 + LockWatchCore.Event(t + 1000, false)
    check("alert-3", LockWatchCore.decide(h2, LockWatchCore.Event(t + 2000, false)).alert)
    check("success-resets", LockWatchCore.decide(h2, LockWatchCore.Event(t + 2000, true)).streak == 0)
    check("window-expires", LockWatchCore.decide(h2, LockWatchCore.Event(t + 11 * 60 * 1000, false)).streak == 1)
    check("lock-needs-go", !LockWatchCore.lockAllowed(false, true))
    check("lock-needs-admin", !LockWatchCore.lockAllowed(true, false))
    check("lock-allowed", LockWatchCore.lockAllowed(true, true))
    println("LockWatchCore: $pass pass, $fail fail")
    if (fail > 0) kotlin.system.exitProcess(1)
}
