package com.zachery.omnidevient.hands

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * OMNI HANDS CORE — the pure gate/dispatch logic for the 17-tool
 * surface (spec: omni-hands-tool-spec-2026-12-15, Zachary's
 * 2026-12-13 order). No Android imports: every decision here is
 * headless-testable (tests/HandsCoreTest.kt), same law as
 * crown/Lending.kt and shizuku/ShizukuGate.kt. The Android adapter
 * is HandsTools.kt; it may only execute what [decide] allows.
 *
 * Spend is a GATE CLASS, not a tool: an act whose target label
 * matches the spend lexicon is HELD before it executes and released
 * only by a single-use approval bound to that exact tool+label,
 * issued through the operator path (no tool can issue it).
 */
object HandsCore {

    enum class Tier { READ, ACT, ADMIN }

    /** Consent scopes, ordered: a session may call tools at or below its tier. */
    enum class Scope(val tier: Tier) {
        PHONE_READ(Tier.READ), PHONE_ACT(Tier.ACT), PHONE_ADMIN(Tier.ADMIN)
    }

    data class Tool(val name: String, val tier: Tier, val summary: String)

    /** The exact 17-tool surface: 6 read / 6 act / 5 admin. */
    val TOOLS: List<Tool> = listOf(
        Tool("phone_status", Tier.READ, "Device, battery, lock, foreground app, lane health"),
        Tool("screen_snapshot", Tier.READ, "Numbered element list of the current screen; diff vs last"),
        Tool("screenshot", Tier.READ, "JPEG screenshot, only when pixels are needed"),
        Tool("list_apps", Tier.READ, "Launchable apps with package names"),
        Tool("notifications", Tier.READ, "Current notifications, sensitive apps redacted"),
        Tool("wait_for", Tier.READ, "Wait until the screen settles or text appears"),
        Tool("launch_app", Tier.ACT, "Launch app by package"),
        Tool("tap", Tier.ACT, "Tap element by snapshot number or label"),
        Tool("type_text", Tier.ACT, "Type into focused field; secrets never plain"),
        Tool("swipe", Tier.ACT, "Swipe/scroll in a direction"),
        Tool("press_key", Tier.ACT, "Back, home, recents, enter"),
        Tool("batch", Tier.ACT, "Run a short path of taps as one call"),
        Tool("shell", Tier.ADMIN, "Scoped shell command, allowlisted verbs"),
        Tool("install_app", Tier.ADMIN, "Install APK from approved source only"),
        Tool("set_setting", Tier.ADMIN, "Change a system setting by key"),
        Tool("pause", Tier.ADMIN, "Pause agent control instantly (estop)"),
        Tool("audit_log", Tier.ADMIN, "Read the session audit ledger")
    )

    fun tool(name: String): Tool? = TOOLS.firstOrNull { it.name == name }

    class Session(val scope: Scope) {
        @Volatile var paused: Boolean = false
        @Volatile var revoked: Boolean = false
    }

    enum class DecisionKind { ALLOW, REFUSE, HOLD_SPEND }

    data class Decision(val kind: DecisionKind, val reason: String)

    // ---- spend lexicon (spec verbatim; label match, case-insensitive) ----
    private val SPEND_PHRASES = listOf(
        "pay", "buy now", "buy with", "place order", "checkout",
        "start subscription", "transfer", "send money",
        "confirm purchase", "delete account"
    )

    /** True when a target label is spend-shaped. Word-boundary for short verbs. */
    fun isSpendLabel(label: String): Boolean {
        val l = label.trim().lowercase()
        if (l.isEmpty()) return false
        return SPEND_PHRASES.any { phrase ->
            if (phrase.contains(' ')) l.contains(phrase)
            else Regex("""(^|[^a-z])${Regex.escape(phrase)}([^a-z]|$)""").containsMatchIn(l)
        }
    }

    // ---- sensitive-app guard (banking/wallet class, package-shape match) ----
    private val SENSITIVE_MARKERS = listOf(
        "bank", "wallet", "paypal", "venmo", "cashapp", "chime",
        "coinbase", "binance", "klarna", "afterpay", "gpay",
        "google.android.apps.walletnfcrel", "samsung.android.spay"
    )

    fun isSensitivePackage(pkg: String): Boolean {
        val p = pkg.lowercase()
        return SENSITIVE_MARKERS.any { p.contains(it) }
    }

    /**
     * The one gate every tool call passes, in order:
     * revoked -> unknown tool -> scope -> paused (act/admin) ->
     * sensitive foreground (act/admin) -> secret typing -> spend hold.
     * [targetLabel] is the resolved label for tap/batch steps;
     * [foregroundPkg] the package the act would land in;
     * [passwordField]/[secret] describe a type_text call.
     */
    fun decide(
        session: Session,
        toolName: String,
        targetLabel: String = "",
        foregroundPkg: String = "",
        passwordField: Boolean = false,
        secret: Boolean = false
    ): Decision {
        if (session.revoked) return Decision(DecisionKind.REFUSE, "session revoked by operator")
        val tool = tool(toolName)
            ?: return Decision(DecisionKind.REFUSE, "unknown tool '$toolName' (surface is exactly ${TOOLS.size} tools)")
        if (tool.tier.ordinal > session.scope.tier.ordinal) {
            return Decision(DecisionKind.REFUSE,
                "tool '$toolName' needs ${tool.tier} scope; session holds ${session.scope} — refused, not downgraded")
        }
        if (session.paused && tool.tier != Tier.READ && toolName != "pause") {
            return Decision(DecisionKind.REFUSE, "paused (estop): act/admin frozen, reads continue")
        }
        if (tool.tier != Tier.READ && foregroundPkg.isNotEmpty() && isSensitivePackage(foregroundPkg)) {
            return Decision(DecisionKind.REFUSE,
                "sensitive-app guard: act refused inside '$foregroundPkg' whatever the scope")
        }
        if (toolName == "type_text" && passwordField && !secret) {
            return Decision(DecisionKind.REFUSE,
                "plain text refused in a password/OTP field; use the secret path")
        }
        if (tool.tier == Tier.ACT && isSpendLabel(targetLabel)) {
            return Decision(DecisionKind.HOLD_SPEND,
                "spend gate: '$targetLabel' held for Zachary's single-use approval — nothing executed")
        }
        return Decision(DecisionKind.ALLOW, "allowed under ${session.scope}")
    }

    // ---- single-use spend approval, bound to tool+label ----

    fun spendHash(toolName: String, targetLabel: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest("$toolName\n${targetLabel.trim().lowercase()}".toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * At most one pending approval. Issuing replaces any prior one;
     * a token is consumed by exactly one matching check, before
     * expiry. Decline/revoke leaves nothing pending. Issuance is
     * operator-only by construction: no entry in [TOOLS] reaches it.
     */
    class SpendGate(private val ttlMs: Long = 120_000) {
        private data class Pending(val token: String, val hash: String, val expiresAtMs: Long)
        @Volatile private var pending: Pending? = null
        private val random = SecureRandom()

        @Synchronized
        fun issue(toolName: String, targetLabel: String, nowMs: Long): String {
            val bytes = ByteArray(18).also { random.nextBytes(it) }
            val token = bytes.joinToString("") { "%02x".format(it) }
            pending = Pending(token, spendHash(toolName, targetLabel), nowMs + ttlMs)
            return token
        }

        @Synchronized
        fun consume(token: String?, toolName: String, targetLabel: String, nowMs: Long): Boolean {
            val p = pending ?: return false
            if (nowMs > p.expiresAtMs) { pending = null; return false }
            if (token == null || token != p.token) return false
            if (spendHash(toolName, targetLabel) != p.hash) return false
            pending = null
            return true
        }

        @Synchronized fun decline() { pending = null }

        @Synchronized
        fun hasPending(nowMs: Long): Boolean {
            val p = pending ?: return false
            if (nowMs > p.expiresAtMs) { pending = null; return false }
            return true
        }
    }

    // ---- audit ledger (append-only; secret values never recorded) ----

    data class AuditEntry(val atMs: Long, val tool: String, val outcome: String, val detail: String)

    class AuditLedger(private val cap: Int = 500) {
        private val entries = mutableListOf<AuditEntry>()

        @Synchronized
        fun record(atMs: Long, tool: String, outcome: String, detail: String) {
            entries += AuditEntry(atMs, tool, outcome, detail.take(300))
            while (entries.size > cap) entries.removeAt(0)
        }

        @Synchronized
        fun read(): List<AuditEntry> = entries.toList()
    }

    // ---- numbered snapshot + diff (the token-cheap screen format) ----

    /** Render labels as a numbered list; identical repeat renders as diff-only. */
    fun renderSnapshot(labels: List<String>, previousSignature: String?): Pair<String, String> {
        val signature = MessageDigest.getInstance("SHA-256")
            .digest(labels.joinToString("\n").toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
        if (signature == previousSignature) return "no change" to signature
        val body = labels.mapIndexed { i, l -> "${i + 1}. $l" }.joinToString("\n")
        return body to signature
    }
}
