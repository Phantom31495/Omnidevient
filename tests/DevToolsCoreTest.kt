package com.zachery.omnidevient.devtools

/**
 * Headless tests for the DevTools pure core: permission
 * classification, fingerprint formatting, intent spec parsing,
 * the firing guard, risk flags, enabled-list parsing.
 * Exit code 0 = all pass. Run via tests/run-tests.sh.
 */
private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

fun main() {
    val core = DevToolsCore

    // Permission classification.
    check("camera dangerous", core.classify("android.permission.CAMERA") == DevToolsCore.PermClass.DANGEROUS)
    check("read sms dangerous", core.classify("android.permission.READ_SMS") == DevToolsCore.PermClass.DANGEROUS)
    check("overlay special", core.classify("android.permission.SYSTEM_ALERT_WINDOW") == DevToolsCore.PermClass.SPECIAL)
    check("a11y bind special", core.classify("android.permission.BIND_ACCESSIBILITY_SERVICE") == DevToolsCore.PermClass.SPECIAL)
    check("device admin special", core.classify("android.permission.BIND_DEVICE_ADMIN") == DevToolsCore.PermClass.SPECIAL)
    check("install special", core.classify("android.permission.REQUEST_INSTALL_PACKAGES") == DevToolsCore.PermClass.SPECIAL)
    check("all-files special", core.classify("android.permission.MANAGE_EXTERNAL_STORAGE") == DevToolsCore.PermClass.SPECIAL)
    check("internet normal", core.classify("android.permission.INTERNET") == DevToolsCore.PermClass.NORMAL)
    check("unknown platform normal", core.classify("android.permission.SOME_FUTURE_THING") == DevToolsCore.PermClass.NORMAL)
    check("custom perm custom", core.classify("com.termux.permission.RUN_COMMAND") == DevToolsCore.PermClass.CUSTOM)
    check("short name", core.shortName("android.permission.CAMERA") == "CAMERA")

    // Permission summary.
    val summary = core.summarizePermissions(
        listOf(
            "android.permission.CAMERA", "android.permission.RECORD_AUDIO",
            "android.permission.INTERNET", "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.CAMERA"
        ),
        setOf("android.permission.CAMERA", "android.permission.INTERNET")
    )
    check("summary dedupes requested", summary.requested == 4)
    check("summary granted", summary.granted == 2)
    check("summary dangerous requested", summary.dangerousRequested == 2)
    check("summary dangerous granted", summary.dangerousGranted == 1)
    check("summary dangerous names", summary.dangerousGrantedNames == listOf("CAMERA"))
    check("summary special names", summary.specialRequested == listOf("SYSTEM_ALERT_WINDOW"))
    check("summary empty", core.summarizePermissions(emptyList(), emptySet()).requested == 0)

    // Fingerprints.
    val hex = core.sha256Hex("omnidevient".toByteArray())
    check("sha256 is 64 hex", core.isSha256Hex(hex))
    check("sha256 known vector",
        core.sha256Hex(ByteArray(0)) ==
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")
    check("isSha256Hex rejects short", !core.isSha256Hex("abcd"))
    check("isSha256Hex rejects null", !core.isSha256Hex(null))
    check("isSha256Hex rejects non-hex", !core.isSha256Hex("z".repeat(64)))
    check("fingerprint colon pairs", core.formatFingerprint("ab12cd") == "AB:12:CD")
    check("fingerprint strips separators", core.formatFingerprint("ab:12 cd") == "AB:12:CD")
    check("fingerprint empty", core.formatFingerprint("") == "(no fingerprint)")
    check("short fingerprint truncates",
        core.shortFingerprint(hex).endsWith(":…") &&
            core.shortFingerprint(hex).split(":").size == 9)
    check("short fingerprint keeps short", core.shortFingerprint("ab12") == "AB:12")

    // Sizes.
    check("bytes", core.formatBytes(512) == "512 B")
    check("kilobytes", core.formatBytes(1536) == "1.5 KB")
    check("megabytes", core.formatBytes(5L * 1024 * 1024) == "5.0 MB")
    check("gigabytes", core.formatBytes(2L * 1024 * 1024 * 1024) == "2.0 GB")
    check("negative unknown", core.formatBytes(-1) == "unknown size")

    // Risk flags.
    check("old targetSdk flagged",
        core.riskFlags(28, 0, 0, 10, "com.android.vending", false, false)
            .any { it.contains("old targetSdk 28") })
    check("modern clean no flags",
        core.riskFlags(34, 1, 2, 10, "com.android.vending", false, false).isEmpty())
    check("wide exported flagged",
        core.riskFlags(34, 0, 526, 795, "com.android.vending", false, false)
            .any { it.contains("526 of 795") })
    check("sideload flagged",
        core.riskFlags(34, 0, 0, 10, null, false, false)
            .any { it.contains("no installer") })
    check("system no-installer not flagged",
        core.riskFlags(34, 0, 0, 10, null, true, false).isEmpty())
    check("debuggable flagged",
        core.riskFlags(34, 0, 0, 10, "x", false, true).any { it.contains("debuggable") })
    check("many dangerous flagged",
        core.riskFlags(34, 9, 0, 10, "x", false, false).any { it.contains("9 dangerous") })

    // Enabled-component list parsing.
    check("a11y list parse",
        core.parseEnabledComponentPackages(
            "com.a/.Svc:com.b/com.b.Svc:com.a/.Other") == listOf("com.a", "com.b"))
    check("a11y list null", core.parseEnabledComponentPackages(null).isEmpty())
    check("a11y list blank", core.parseEnabledComponentPackages("  ").isEmpty())
    check("components parse",
        core.parseEnabledComponents("com.a/.Svc:garbage:com.b/.Svc") ==
            listOf("com.a/.Svc", "com.b/.Svc"))

    // Component expansion.
    check("expand shorthand",
        core.expandComponent("com.example/.Main") == "com.example/com.example.Main")
    check("expand full",
        core.expandComponent("com.example/com.example.Main") == "com.example/com.example.Main")
    check("expand rejects no slash", core.expandComponent("com.example") == null)
    check("expand rejects empty class", core.expandComponent("com.example/") == null)
    check("expand rejects spaces", core.expandComponent("com example/.Main") == null)

    // Intent spec parsing.
    val good = core.parseIntentSpec(
        "action=android.settings.SETTINGS\nextra:query=a b\nextra-int:n=3\n" +
            "extra-long:when=42\nextra-bool:flag=true\ncategory=android.intent.category.DEFAULT")
    check("spec parses", good.spec != null && good.errors.isEmpty())
    check("spec action", good.spec?.action == "android.settings.SETTINGS")
    check("spec string extra with space", good.spec?.extras?.get("query") == "a b")
    check("spec int extra", good.spec?.intExtras?.get("n") == 3)
    check("spec long extra", good.spec?.longExtras?.get("when") == 42L)
    check("spec bool extra", good.spec?.boolExtras?.get("flag") == true)
    check("spec category", good.spec?.categories == listOf("android.intent.category.DEFAULT"))
    check("spec default kind activity", good.spec?.kind == "activity")

    val comp = core.parseIntentSpec("kind=broadcast; component=com.example/.Receiver; data=package:com.example")
    check("spec semicolons + broadcast", comp.spec?.kind == "broadcast")
    check("spec component expanded", comp.spec?.component == "com.example/com.example.Receiver")
    check("spec component package", comp.spec?.componentPackage == "com.example")
    check("spec data", comp.spec?.data == "package:com.example")

    check("spec empty refused", core.parseIntentSpec("  ").spec == null)
    check("spec no action/component refused",
        core.parseIntentSpec("extra:x=1").errors.any { it.contains("action or a component") })
    check("spec unknown key refused",
        core.parseIntentSpec("action=a.b.C\nbogus=1").spec == null)
    check("spec bad int refused",
        core.parseIntentSpec("action=a.b.C\nextra-int:n=banana").spec == null)
    check("spec bad bool refused",
        core.parseIntentSpec("action=a.b.C\nextra-bool:f=yes").spec == null)
    check("spec bad kind refused",
        core.parseIntentSpec("kind=service\naction=a.b.C").spec == null)
    check("spec bad component refused",
        core.parseIntentSpec("component=noslash").spec == null)
    check("spec clause without equals refused",
        core.parseIntentSpec("action a.b.C").spec == null)
    check("spec errors accumulate",
        core.parseIntentSpec("bogus=1\nalso-bad").errors.size >= 2)

    // The firing guard.
    val self = "com.zachery.omnidevient"
    val actionOnly = core.parseIntentSpec("action=android.settings.SETTINGS").spec!!
    check("guard action-only allows",
        core.guard(actionOnly, self, null, confirmed = false) is DevToolsCore.Guard.Allow)
    val own = core.parseIntentSpec("component=$self/.console.ConsoleActivity").spec!!
    check("guard own component allows even non-exported",
        core.guard(own, self, false, confirmed = false) is DevToolsCore.Guard.Allow)
    val other = core.parseIntentSpec("component=com.android.settings/.Settings").spec!!
    check("guard other exported needs confirm",
        core.guard(other, self, true, confirmed = false) is DevToolsCore.Guard.NeedsConfirm)
    check("guard other exported confirmed allows",
        core.guard(other, self, true, confirmed = true) is DevToolsCore.Guard.Allow)
    check("guard other unknown exported needs confirm",
        core.guard(other, self, null, confirmed = false) is DevToolsCore.Guard.NeedsConfirm)
    check("guard other non-exported refused",
        core.guard(other, self, false, confirmed = true) is DevToolsCore.Guard.Refuse)
    check("guard empty refused",
        core.guard(DevToolsCore.IntentSpec(), self, null, confirmed = true)
            is DevToolsCore.Guard.Refuse)

    println("DevToolsCoreTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
