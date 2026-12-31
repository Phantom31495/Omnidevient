package com.zachery.omnidevient.assist

/**
 * ASSIST CORE — Ziggster Assist merged into Omnidevient (Zachary's
 * order 2026-12-25: one full-access main system, Assist inside Omni,
 * not separate; all accessibility functions through the ONE
 * OmniAccessibilityService, one grant).
 *
 * Pure logic, no Android imports, headless-tested
 * (tests/AssistCoreTest.kt). The Android shells that feed it are
 * the existing singletons: OmniNotificationListener (notification
 * text in) and OmniAccessibilityService (screen/field context in,
 * tap-to-copy / fill actions out). No second accessibility service
 * is created for Assist — dedupe is the point.
 *
 * Grade: PARTIAL. Computing is real and tested host-side; on-phone
 * differential proof vs Ziggster Assist v3.9.2 is still owed.
 */
object AssistCore {

    // ---- verification-code extraction (tap-to-copy) ----

    private val CODE_HINT = Regex(
        "(?i)\\b(code|otp|verification|verify|passcode|pin|2fa|one[- ]time)\\b"
    )
    private val CODE_TOKEN = Regex("\\b(\\d{4,8})\\b")
    private val GROUPED_TOKEN = Regex("\\b(\\d{3})[- ](\\d{3})\\b")

    /** Extract a verification code, or null. Hint-gated: bare
     *  numbers (amounts, years, tracking) never surface. */
    fun extractCode(text: String): String? {
        if (!CODE_HINT.containsMatchIn(text)) return null
        GROUPED_TOKEN.find(text)?.let { return it.groupValues[1] + it.groupValues[2] }
        return CODE_TOKEN.find(text)?.groupValues?.get(1)
    }

    // ---- Termux error -> suggested fix ----

    data class Fix(val pattern: String, val suggestion: String)

    private val FIXES = listOf(
        Fix("command not found", "pkg install <command>  # or: pkg search <command>"),
        Fix("permission denied", "chmod +x <file>  # check shebang/owner if it persists"),
        Fix("no such file or directory", "ls -la  # verify path/case; pwd shows where you are"),
        Fix("unable to locate package", "pkg update && pkg upgrade  # then retry install"),
        Fix("dpkg was interrupted", "dpkg --configure -a"),
        Fix("address already in use", "ss -tlnp  # find holder, kill or pick another port"),
        Fix("connection refused", "check the service is running and the port matches"),
        Fix("exec format error", "wrong architecture binary — get the aarch64 build"),
    )

    fun termuxFix(errorText: String): String? {
        val lower = errorText.lowercase()
        return FIXES.firstOrNull { lower.contains(it.pattern) }?.suggestion
    }

    // ---- shell-command autocorrect ----

    private val KNOWN = listOf(
        "ls", "cd", "pwd", "cat", "grep", "find", "chmod", "chown", "mkdir",
        "rm", "cp", "mv", "tar", "curl", "wget", "ssh", "git", "python3",
        "pip", "pkg", "apt", "dpkg", "termux-setup-storage", "rish", "pm",
        "am", "dumpsys", "logcat", "settings", "input", "screencap",
    )

    /** Nearest known command within edit distance 2, else null.
     *  Exact known commands return themselves (no correction). */
    fun autocorrectShell(word: String): String? {
        val w = word.trim().lowercase()
        if (w.isEmpty() || w in KNOWN) return if (w in KNOWN) w else null
        return KNOWN.map { it to distance(w, it) }
            .filter { it.second in 1..2 }
            .minByOrNull { it.second }?.first
    }

    private fun distance(a: String, b: String): Int {
        val dp = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            var prev = dp[0]; dp[0] = i
            for (j in 1..b.length) {
                val tmp = dp[j]
                dp[j] = minOf(dp[j] + 1, dp[j - 1] + 1,
                    prev + if (a[i - 1] == b[j - 1]) 0 else 1)
                prev = tmp
            }
        }
        return dp[b.length]
    }

    // ---- smart-reply ranking (learned from his reply history) ----

    /** Rank candidate replies by how often Zachary used each before;
     *  unseen candidates keep their order after seen ones. */
    fun rankReplies(candidates: List<String>, historyCounts: Map<String, Int>): List<String> =
        candidates.withIndex()
            .sortedWith(compareByDescending<IndexedValue<String>> { historyCounts[it.value] ?: 0 }
                .thenBy { it.index })
            .map { it.value }

    // ---- smart-reply history store (pure; shell persists it) ----

    /** Record one used reply. Caps distinct replies at [cap],
     *  pruning least-used (ties: lexicographically last) so the
     *  store cannot grow without bound. Blank replies ignored. */
    fun recordReply(counts: Map<String, Int>, reply: String, cap: Int = 200): Map<String, Int> {
        val r = reply.trim()
        if (r.isEmpty()) return counts
        val next = counts.toMutableMap()
        next[r] = (next[r] ?: 0) + 1
        while (next.size > cap) {
            val victim = next.entries.filter { it.key != r }.minWithOrNull(
                compareBy<Map.Entry<String, Int>> { it.value }.thenByDescending { it.key }) ?: break
            next.remove(victim.key)
        }
        return next
    }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n").replace("\r", "\\r")

    private fun unesc(s: String): String {
        val out = StringBuilder(); var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                out.append(when (s[i + 1]) { 't' -> '\t'; 'n' -> '\n'; 'r' -> '\r'; else -> s[i + 1] })
                i += 2
            } else { out.append(s[i]); i++ }
        }
        return out.toString()
    }

    /** One "count<TAB>escaped-reply" line per entry, count-desc. */
    fun serializeReplyHistory(counts: Map<String, Int>): String =
        counts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .joinToString("\n") { "${it.value}\t${esc(it.key)}" }

    /** Tolerant parse: malformed lines skipped, never throws. */
    fun parseReplyHistory(raw: String?): Map<String, Int> {
        if (raw.isNullOrEmpty()) return emptyMap()
        val out = mutableMapOf<String, Int>()
        for (line in raw.lineSequence()) {
            val tab = line.indexOf('\t'); if (tab <= 0) continue
            val count = line.substring(0, tab).toIntOrNull() ?: continue
            val reply = unesc(line.substring(tab + 1)).trim()
            if (reply.isNotEmpty() && count > 0) out[reply] = count
        }
        return out
    }
}
