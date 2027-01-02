package com.zachery.omnidevient.assist

fun main() {
    var n = 0
    fun eq(a: Any?, b: Any?, label: String) {
        check(a == b) { "$label: expected $b got $a" }; n++
    }
    eq(AssistCore.extractCode("Your verification code is 482913"), "482913", "code6")
    eq(AssistCore.extractCode("OTP: 123-456 do not share"), "123456", "grouped")
    eq(AssistCore.extractCode("You paid 482913 cents"), null, "no-hint")
    eq(AssistCore.extractCode("code expires soon"), null, "no-token")
    eq(AssistCore.termuxFix("bash: foo: command not found") != null, true, "fix-cnf")
    eq(AssistCore.termuxFix("all good"), null, "fix-none")
    eq(AssistCore.autocorrectShell("gti"), "git", "auto-git")
    eq(AssistCore.autocorrectShell("git"), "git", "auto-exact")
    eq(AssistCore.autocorrectShell("zzzzzz"), null, "auto-none")
    eq(AssistCore.rankReplies(listOf("ok", "yes", "later"), mapOf("later" to 5, "ok" to 1)),
        listOf("later", "ok", "yes"), "rank")
    var hist = emptyMap<String, Int>()
    hist = AssistCore.recordReply(hist, "later"); hist = AssistCore.recordReply(hist, "later")
    hist = AssistCore.recordReply(hist, "ok"); hist = AssistCore.recordReply(hist, "  ")
    eq(hist, mapOf("later" to 2, "ok" to 1), "hist-record")
    eq(AssistCore.parseReplyHistory(AssistCore.serializeReplyHistory(hist)), hist, "hist-roundtrip")
    eq(AssistCore.parseReplyHistory("garbage\n3\ta\tb\n0\tx\n2\tok"), mapOf("a\tb" to 3, "ok" to 2), "hist-parse-tolerant")
    eq(AssistCore.parseReplyHistory(null), emptyMap<String, Int>(), "hist-null")
    var capped = mapOf("a" to 5, "b" to 1, "c" to 3)
    capped = AssistCore.recordReply(capped, "d", cap = 3)
    eq(capped, mapOf("a" to 5, "c" to 3, "d" to 1), "hist-cap-prune")
    eq(AssistCore.rankReplies(listOf("ok", "later"), hist), listOf("later", "ok"), "rank-from-store")
    println("AssistCoreTest PASS $n")
}
