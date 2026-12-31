package com.zachery.omnidevient.shizuku

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * SHIZUKU GATE — the pure approval-tier core of the Shizuku bridge
 * organ (v2.10.0). No Android imports: every decision here is
 * headless-testable (tests/ShizukuGateTest.kt), same law as
 * crown/Lending.kt.
 *
 * Tiers follow the Omni Hands spec (2026-12-15): read / act, with
 * spend-and-destructive as a GATE CLASS, not a tool. A gated command
 * is held before it executes and released only by a single-use
 * approval token bound to the exact command text; a second gated
 * command stops again, and decline/expiry leaves nothing pending.
 *
 * Classification is default-deny in spirit: only an allowlist of
 * read verbs is READ. Unknown verbs are ACT (they run, but they are
 * never mistaken for reads). The destructive/spend lexicon is
 * GATED wherever it appears — including inside a compound command,
 * whose tier is its most dangerous segment.
 */
object ShizukuGate {

    enum class Tier { READ, ACT, GATED }

    data class Verdict(val tier: Tier, val reason: String)

    // ---- lexicons ----

    /** Verbs that only observe. First token of a segment, basename. */
    private val READ_VERBS = setOf(
        "id", "whoami", "echo", "printf", "date", "uname", "getprop",
        "ls", "cat", "head", "tail", "wc", "df", "du", "free", "uptime",
        "ps", "pwd", "env", "printenv", "which", "stat", "file",
        "md5sum", "sha1sum", "sha256sum", "dumpsys", "logcat",
        "getenforce", "service", "cmd"
    )

    /** Sub-verb shapes that are reads for multi-verb tools. */
    private fun isReadShape(tokens: List<String>): Boolean {
        if (tokens.isEmpty()) return true
        val verb = tokens[0].substringAfterLast('/')
        val rest = tokens.drop(1)
        return when (verb) {
            "settings" -> rest.firstOrNull() in setOf("get", "list")
            "pm" -> rest.firstOrNull() in setOf("list", "path", "dump", "has-feature", "get-max-users")
            "cmd" -> rest.any { it in setOf("get", "list", "get-role-holders", "check", "status") } &&
                rest.none { it in setOf("set", "put", "delete", "add", "remove", "grant", "revoke") }
            "service" -> rest.firstOrNull() in setOf("list", "check")
            "logcat" -> rest.any { it == "-d" || it == "--dump" } || rest.isEmpty()
            "appops" -> rest.firstOrNull() in setOf("get", "query-op", "read-settings")
            "wm" -> rest.size <= 1 // bare `wm size` / `wm density` reads; with a value it writes
            "input" -> false
            else -> verb in READ_VERBS
        }
    }

    /** Destructive or spend-shaped words, gated wherever they appear. */
    private val GATED_VERBS = setOf(
        "rm", "rmdir", "dd", "mkfs", "mke2fs", "wipe", "reboot",
        "shutdown", "poweroff", "halt", "kill", "killall", "pkill",
        "mount", "umount", "chmod", "chown", "chcon", "setenforce",
        "insmod", "rmmod", "flash", "fastboot", "sideload"
    )

    private val GATED_PHRASES = listOf(
        "pm uninstall", "pm clear", "pm disable", "pm suspend",
        "pm hide", "pm grant", "pm revoke", "pm install",
        "settings put", "settings delete",
        "svc data", "svc wifi", "svc bluetooth", "svc nfc", "svc power",
        "cmd role add-role-holder", "cmd role remove-role-holder",
        "cmd device_policy", "dpm ", "locksettings",
        "am force-stop", "am kill", "am start", "am broadcast",
        "input tap", "input swipe", "input keyevent", "input text",
        "appops set", "cmd appops set",
        "deviceidle force", "battery set", "battery unplug",
        "factory", "wipe-data", "master-clear",
        // spend lexicon (Omni Hands): a shell line that pays is gated
        "pay ", "buy ", "checkout", "place order", "transfer ",
        "send money", "confirm purchase", "delete account",
        "start subscription"
    )

    /**
     * Classify one shell command line. Compound lines (`;`, `&&`,
     * `||`, `|`, newline) take the tier of their most dangerous
     * segment. Command substitution `$(...)`/backticks and output
     * redirection escalate to at least ACT; redirection onto a
     * system path is GATED.
     */
    fun classify(command: String): Verdict {
        val cmd = command.trim()
        if (cmd.isEmpty()) return Verdict(Tier.READ, "empty command")
        val lower = cmd.lowercase()
        for (phrase in GATED_PHRASES) {
            if (lower.contains(phrase)) {
                return Verdict(Tier.GATED, "gated phrase '$phrase' — held for Zachary's single-use approval")
            }
        }
        if (Regex(""">>?\s*/(system|vendor|product|data/system|proc|sys)/""").containsMatchIn(lower)) {
            return Verdict(Tier.GATED, "redirection onto a system path — held for approval")
        }
        var tier = Tier.READ
        var reason = "read-only verbs only"
        for (segment in splitSegments(cmd)) {
            val tokens = tokenize(segment)
            if (tokens.isEmpty()) continue
            val verb = tokens[0].substringAfterLast('/').lowercase()
            // Peel wrappers so `su -c rm ...` / `sh -c '...'` cannot hide a verb.
            val inner = unwrap(tokens)
            if (inner != null) {
                val v = classify(inner)
                if (v.tier.ordinal > tier.ordinal) { tier = v.tier; reason = v.reason }
                continue
            }
            when {
                verb in GATED_VERBS -> return Verdict(Tier.GATED, "destructive verb '$verb' — held for Zachary's single-use approval")
                isReadShape(tokens) -> Unit
                else -> if (tier == Tier.READ) {
                    tier = Tier.ACT; reason = "verb '$verb' is not on the read allowlist"
                }
            }
        }
        if (cmd.contains("$(") || cmd.contains('`')) {
            if (tier == Tier.READ) { tier = Tier.ACT; reason = "command substitution is never a plain read" }
        }
        if (Regex(""">>?[^&]""").containsMatchIn(cmd) && tier == Tier.READ) {
            tier = Tier.ACT; reason = "output redirection writes somewhere"
        }
        return Verdict(tier, reason)
    }

    private fun splitSegments(cmd: String): List<String> =
        cmd.split(Regex("""&&|\|\||;|\||\n""")).map { it.trim() }.filter { it.isNotEmpty() }

    private fun tokenize(segment: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var quote: Char? = null
        for (c in segment) {
            when {
                quote != null -> if (c == quote) quote = null else cur.append(c)
                c == '\'' || c == '"' -> quote = c
                c.isWhitespace() -> if (cur.isNotEmpty()) { out.add(cur.toString()); cur.clear() }
                else -> cur.append(c)
            }
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out
    }

    /** `sh -c X`, `su -c X`, `bash -c X` → X; `xargs rm` style → joined tail. */
    private fun unwrap(tokens: List<String>): String? {
        val verb = tokens[0].substringAfterLast('/').lowercase()
        if (verb in setOf("sh", "bash", "su", "rish")) {
            val i = tokens.indexOf("-c")
            if (i >= 0 && i + 1 < tokens.size) return tokens.drop(i + 1).joinToString(" ")
            if (verb == "su" && tokens.size > 1) return tokens.drop(1).joinToString(" ")
        }
        if (verb == "xargs" && tokens.size > 1) return tokens.drop(1).joinToString(" ")
        if (verb == "env" && tokens.size > 1) {
            val rest = tokens.drop(1).dropWhile { it.contains('=') || it.startsWith("-") }
            if (rest.isNotEmpty()) return rest.joinToString(" ")
        }
        return null
    }

    // ---- single-use approval (the spend-gate pattern) ----

    fun commandHash(command: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(command.trim().toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * Holds at most one pending approval. Issuing replaces any prior
     * pending approval (decline-by-supersede leaves nothing stale).
     * A token is bound to one command hash, expires, and is consumed
     * by exactly one successful check — replay always fails.
     */
    class ApprovalGate(private val ttlMs: Long = 120_000) {
        private data class Pending(val token: String, val hash: String, val expiresAtMs: Long)
        @Volatile private var pending: Pending? = null
        private val random = SecureRandom()

        @Synchronized
        fun issue(command: String, nowMs: Long): String {
            val bytes = ByteArray(18).also { random.nextBytes(it) }
            val token = bytes.joinToString("") { "%02x".format(it) }
            pending = Pending(token, commandHash(command), nowMs + ttlMs)
            return token
        }

        /** True exactly once, only for the approved command, before expiry. */
        @Synchronized
        fun consume(token: String?, command: String, nowMs: Long): Boolean {
            val p = pending ?: return false
            if (nowMs > p.expiresAtMs) { pending = null; return false }
            if (token == null || token != p.token) return false
            if (commandHash(command) != p.hash) return false
            pending = null
            return true
        }

        @Synchronized
        fun decline() { pending = null }

        @Synchronized
        fun hasPending(nowMs: Long): Boolean {
            val p = pending ?: return false
            if (nowMs > p.expiresAtMs) { pending = null; return false }
            return true
        }
    }

    // ---- attach health, in plain words ----

    enum class Health {
        READY,                 // attached + granted
        PERMISSION_NEEDED,     // attached, not granted
        ATTACH_TIMEOUT,        // binder arrived, server never answered attach (tonight's failure)
        SERVER_NOT_RUNNING,    // manager installed, no binder
        MANAGER_ABSENT,        // no Shizuku-family manager identity on the phone
        BINDER_DEAD            // binder was here, died
    }

    data class Observation(
        val managerInstalled: Boolean,
        val binderReceived: Boolean,
        val binderAlive: Boolean,
        val attachReplied: Boolean,
        val attachWaitedMs: Long,
        val permissionGranted: Boolean,
        val serverUid: Int,
        val batteryUnrestricted: Boolean? // null = could not read
    )

    data class HealthVerdict(val health: Health, val plain: String, val remedy: String)

    /** Attach reply should land in well under this; past it, it is a timeout, not patience. */
    const val ATTACH_TIMEOUT_MS = 5_000L

    fun health(o: Observation): HealthVerdict = when {
        !o.managerInstalled -> HealthVerdict(
            Health.MANAGER_ABSENT,
            "No Shizuku-family manager is on this phone, so there is no shell server for Omni to attach to. Omni's own broker lane is separate and unaffected.",
            "Install/start Shizuku+ (or Shevery — one server only, never both), then this organ attaches on its own."
        )
        o.binderReceived && !o.binderAlive -> HealthVerdict(
            Health.BINDER_DEAD,
            "The Shizuku server was attached and then died. The bridge is down; nothing is being run through it.",
            "Open Shizuku+ and tap Start to revive the server."
        )
        !o.binderReceived -> HealthVerdict(
            Health.SERVER_NOT_RUNNING,
            "The Shizuku manager is installed but its server is not running — no binder has reached Omni. This is the state after a reboot: the server does not survive one.",
            "Open Shizuku+ and tap Start (wireless-debugging start). If attach then times out, set Shizuku+ Battery to Unrestricted first."
        )
        !o.attachReplied && o.attachWaitedMs >= ATTACH_TIMEOUT_MS -> HealthVerdict(
            Health.ATTACH_TIMEOUT,
            "Attach timed out: the Shizuku server sent Omni its binder but never answered the attach — the exact failure from 2026-12-15, when battery optimization was strangling the server and rish hung the same way. The bridge is NOT live; no command has run through it.",
            "Settings → Apps → Shizuku+ → Battery → Unrestricted (same for Termux and Pulse), then open Shizuku+ → Start, and tap Allow if it asks to authorize Omni."
        )
        !o.attachReplied -> HealthVerdict(
            Health.ATTACH_TIMEOUT,
            "Attach is still waiting for the server's answer (${o.attachWaitedMs} ms so far). Not live yet.",
            "Give it a few seconds; if it passes ${ATTACH_TIMEOUT_MS / 1000}s it is the battery-optimization block — set Shizuku+ Battery to Unrestricted."
        )
        !o.permissionGranted -> HealthVerdict(
            Health.PERMISSION_NEEDED,
            "Attached to the Shizuku server (uid ${o.serverUid}) but Omni is not authorized yet, so no command will run.",
            "Tap Allow on the Shizuku authorization prompt for Omnidevient (or authorize it inside Shizuku+)."
        )
        else -> HealthVerdict(
            Health.READY,
            "Shizuku bridge live: attached and authorized, server uid ${o.serverUid}${if (o.serverUid == 2000) " (shell)" else if (o.serverUid == 0) " (root)" else ""}." +
                if (o.batteryUnrestricted == false) " Warning: the manager's battery is still optimized — that is what strangled attach on 2026-12-15; set it Unrestricted so this survives." else "",
            ""
        )
    }
}
