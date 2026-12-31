package com.zachery.omnidevient.crown

/**
 * Headless tests for the lending authorization core. Pure Kotlin,
 * no Android: compile Lending.kt + this file with kotlinc and run
 * main(). Exit code 0 = all pass. Run via tests/run-tests.sh.
 */
private var passed = 0
private var failed = 0

private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") }
    else { failed++; println("FAIL $name") }
}

fun main() {
    val certA = "a".repeat(64)
    val certB = "b".repeat(64)
    val client = Lending.Entry("com.example.client", certA, setOf("query", "hide"), 1_700_000_000_000)
    val entries = listOf(client)

    // Default-deny: empty allowlist refuses everything.
    check("empty allowlist denies query",
        Lending.authorize(emptyList(), "com.example.client", certA, Lending.Op.QUERY_STATUS, null)
            is Lending.Decision.Deny)
    // Unlisted caller denied even with a real cert.
    check("unlisted caller denied",
        Lending.authorize(entries, "com.other.app", certA, Lending.Op.QUERY_STATUS, null)
            is Lending.Decision.Deny)
    // Listed caller, granted scope, matching cert: allowed.
    check("listed+cert+scope allowed",
        Lending.authorize(entries, "com.example.client", certA, Lending.Op.SET_HIDDEN, "com.some.app")
            is Lending.Decision.Allow)
    // Cert mismatch denied (re-signed app loses its grant).
    check("cert mismatch denied",
        Lending.authorize(entries, "com.example.client", certB, Lending.Op.QUERY_STATUS, null)
            is Lending.Decision.Deny)
    // Scope not granted denied.
    check("ungranted scope denied",
        Lending.authorize(entries, "com.example.client", certA, Lending.Op.LOCK_NOW, null)
            is Lending.Decision.Deny)
    // Unknown op denied.
    check("unknown op denied",
        Lending.authorize(entries, "com.example.client", certA, null, null)
            is Lending.Decision.Deny)
    // Unresolved caller denied.
    check("null caller denied",
        Lending.authorize(entries, null, certA, Lending.Op.QUERY_STATUS, null)
            is Lending.Decision.Deny)
    check("null cert denied",
        Lending.authorize(entries, "com.example.client", null, Lending.Op.QUERY_STATUS, null)
            is Lending.Decision.Deny)
    // Protected targets denied even for a fully-granted client.
    val full = Lending.Entry("com.example.client", certA,
        Lending.Op.entries.map { it.scope }.toSet(), 1L)
    check("protected target Omni denied",
        Lending.authorize(listOf(full), "com.example.client", certA,
            Lending.Op.SET_HIDDEN, "com.zachery.omnidevient") is Lending.Decision.Deny)
    check("protected target ZA denied",
        Lending.authorize(listOf(full), "com.example.client", certA,
            Lending.Op.SET_SUSPENDED, "com.zachery.ziggyassist") is Lending.Decision.Deny)
    check("protected target Settings denied",
        Lending.authorize(listOf(full), "com.example.client", certA,
            Lending.Op.SET_UNINSTALL_BLOCKED, "com.android.settings") is Lending.Decision.Deny)
    // Every op code round-trips and scopes are unique.
    check("op codes unique", Lending.Op.entries.map { it.code }.distinct().size == Lending.Op.entries.size)
    check("op scopes unique", Lending.Op.entries.map { it.scope }.distinct().size == Lending.Op.entries.size)
    check("op byCode round-trip",
        Lending.Op.entries.all { Lending.Op.byCode(it.code) == it })
    check("unknown code is null", Lending.Op.byCode(99) == null)
    // No wipe/password/transfer op exists in the catalog.
    check("no destructive op in catalog",
        Lending.Op.entries.none { it.scope.contains("wipe") || it.scope.contains("password") ||
            it.scope.contains("transfer") || it.scope == "uninstall" })

    // Allowlist codec round-trip.
    val two = listOf(client, Lending.Entry("com.two.app", certB, setOf("lock"), 42L))
    check("codec round-trip", Lending.decodeAll(Lending.encodeAll(two)) == two)
    check("empty codec", Lending.encodeAll(emptyList()) == "" && Lending.decodeAll("").isEmpty())
    // Malformed lines skipped, good lines survive.
    val mixed = "garbage line\n" + client.encode() + "\ncom.bad\tshort\tquery\t1\n"
    check("malformed lines skipped", Lending.decodeAll(mixed) == listOf(client))
    // Unknown scope in a stored line invalidates that entry.
    check("unknown stored scope rejected",
        Lending.decodeAll("com.x.app\t$certA\twipe\t1\n").isEmpty())
    // Cert case-insensitivity.
    check("cert case-insensitive",
        Lending.authorize(entries, "com.example.client", certA.uppercase(),
            Lending.Op.QUERY_STATUS, null) is Lending.Decision.Allow)

    // Ledger line shape: 6 tab fields, verdict word, sanitized detail.
    val line = Lending.ledgerLine(123L, "com.example.client", Lending.Op.SET_HIDDEN,
        "com.some.app", false, "denied\twith\ttabs\nand newline")
    val fields = line.split("\t")
    check("ledger has 6 fields", fields.size == 6)
    check("ledger verdict DENY", fields[4] == "DENY")
    check("ledger detail sanitized", !fields[5].contains("\t") && !fields[5].contains("\n"))
    val allowLine = Lending.ledgerLine(1L, "p", Lending.Op.QUERY_STATUS, null, true, "ok")
    check("ledger verdict ALLOW", allowLine.split("\t")[4] == "ALLOW")

    println("LendingTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
