package com.zachery.omnidevient.shizuku

/**
 * Headless tests for the Shizuku gate core. Pure Kotlin, no Android:
 * compile ShizukuGate.kt + this file with kotlinc and run main().
 * Exit code 0 = all pass. Run via tests/run-tests.sh.
 */
private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

private fun tier(cmd: String) = ShizukuGate.classify(cmd).tier

fun main() {
    // Read allowlist.
    check("id is read", tier("id") == ShizukuGate.Tier.READ)
    check("settings get is read", tier("settings get global device_name") == ShizukuGate.Tier.READ)
    check("pm list is read", tier("pm list packages") == ShizukuGate.Tier.READ)
    check("dumpsys is read", tier("dumpsys battery") == ShizukuGate.Tier.READ)
    check("compound reads stay read", tier("id; getprop ro.build.id") == ShizukuGate.Tier.READ)
    check("empty is read", tier("  ") == ShizukuGate.Tier.READ)

    // Act: unknown or mutating-but-not-gated.
    check("unknown verb is act", tier("frobnicate --all") == ShizukuGate.Tier.ACT)
    check("wm size with value is act", tier("wm size 1080x2340") == ShizukuGate.Tier.ACT)
    check("redirection is act", tier("echo hi > /data/local/tmp/x") == ShizukuGate.Tier.ACT)
    check("substitution is act", tier("echo \$(cat /proc/version)") == ShizukuGate.Tier.ACT)
    check("read then act is act", tier("id && frobnicate") == ShizukuGate.Tier.ACT)

    // Gated: destructive + spend, anywhere in the line.
    check("rm is gated", tier("rm -rf /data/local/tmp/x") == ShizukuGate.Tier.GATED)
    check("pm uninstall is gated", tier("pm uninstall com.example") == ShizukuGate.Tier.GATED)
    check("settings put is gated", tier("settings put global x 1") == ShizukuGate.Tier.GATED)
    check("reboot is gated", tier("reboot") == ShizukuGate.Tier.GATED)
    check("gated segment poisons compound", tier("id; rm -rf /x") == ShizukuGate.Tier.GATED)
    check("pipe to gated is gated", tier("pm list packages | xargs pm uninstall") == ShizukuGate.Tier.GATED)
    check("sh -c cannot hide rm", tier("sh -c 'rm -rf /x'") == ShizukuGate.Tier.GATED)
    check("su cannot hide rm", tier("su -c rm -rf /x") == ShizukuGate.Tier.GATED)
    check("system redirection is gated", tier("echo x > /system/etc/x") == ShizukuGate.Tier.GATED)
    check("spend phrase is gated", tier("am start -a android.intent.action.VIEW checkout") == ShizukuGate.Tier.GATED)
    check("input tap is gated", tier("input tap 500 500") == ShizukuGate.Tier.GATED)
    check("cmd role holder change is gated",
        tier("cmd role add-role-holder android.app.role.HOME com.example") == ShizukuGate.Tier.GATED)

    // Single-use approval: bound, expiring, one-shot.
    val gate = ShizukuGate.ApprovalGate(ttlMs = 1_000)
    val cmd = "rm -rf /data/local/tmp/x"
    check("no token no consume", !gate.consume(null, cmd, 0))
    val token = gate.issue(cmd, 0)
    check("wrong command refused", !gate.consume(token, "rm -rf /other", 10))
    check("wrong token refused", !gate.consume("deadbeef", cmd, 10))
    check("approved command consumes once", gate.consume(token, cmd, 20))
    check("replay refused", !gate.consume(token, cmd, 30))
    val token2 = gate.issue(cmd, 0)
    check("expired refused", !gate.consume(token2, cmd, 2_000))
    check("expiry clears pending", !gate.hasPending(2_001))
    val token3 = gate.issue(cmd, 0)
    gate.decline()
    check("decline leaves nothing pending", !gate.consume(token3, cmd, 10) && !gate.hasPending(10))
    val old = gate.issue(cmd, 0)
    gate.issue("pm uninstall com.example", 0)
    check("new approval supersedes old", !gate.consume(old, cmd, 10))

    // Health verdicts: tonight's failure named in plain words.
    fun obs(
        manager: Boolean = true, received: Boolean = true, alive: Boolean = true,
        replied: Boolean = true, waited: Long = 0, granted: Boolean = true,
        uid: Int = 2000, battery: Boolean? = true
    ) = ShizukuGate.Observation(manager, received, alive, replied, waited, granted, uid, battery)

    check("ready", ShizukuGate.health(obs()).health == ShizukuGate.Health.READY)
    check("manager absent", ShizukuGate.health(obs(manager = false)).health == ShizukuGate.Health.MANAGER_ABSENT)
    check("server not running",
        ShizukuGate.health(obs(received = false, replied = false)).health == ShizukuGate.Health.SERVER_NOT_RUNNING)
    check("binder dead", ShizukuGate.health(obs(alive = false)).health == ShizukuGate.Health.BINDER_DEAD)
    val timeout = ShizukuGate.health(obs(replied = false, waited = 30_000, granted = false))
    check("attach timeout", timeout.health == ShizukuGate.Health.ATTACH_TIMEOUT)
    check("timeout names battery block", timeout.plain.contains("battery", ignoreCase = true))
    check("timeout remedy is unrestricted", timeout.remedy.contains("Unrestricted"))
    check("timeout says not live", timeout.plain.contains("NOT live"))
    check("permission needed",
        ShizukuGate.health(obs(granted = false)).health == ShizukuGate.Health.PERMISSION_NEEDED)
    check("ready warns on optimized battery",
        ShizukuGate.health(obs(battery = false)).plain.contains("battery", ignoreCase = true))

    println("ShizukuGateTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
