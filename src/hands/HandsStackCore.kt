package com.zachery.omnidevient.hands

import java.security.MessageDigest
import java.security.SecureRandom

/**
 * OMNI HANDS STACK CORE — pure mechanisms absorbed 2026-12-22 under
 * Zachary's non-commercial/private-use scope (extraction record:
 * HANDS-STACK-EXTRACTION-2026-12-22.md). No Android imports; every
 * decision headless-testable (tests/HandsStackCoreTest.kt). Each
 * section is marked source+licence and excisable as a unit before
 * any distribution/commercial use. Fresh house synthesis; no source
 * file copied.
 */
object HandsStackCore {

    // ============================================================
    // [House — Zachary never-fallback rule] hard display affinity
    // + exclusive lease + local-touch revokes. [Phone-MCP — MIT]
    // per-session display binding, same-session serialization.
    // ============================================================

    enum class DisplayKind { BACKGROUND, FOREGROUND }

    /** One control session bound to exactly one display. */
    class DisplaySession(
        val sessionId: String,
        val kind: DisplayKind,
        val displayId: Int,
        val grantedAtMs: Long
    ) {
        @Volatile var leaseHolder: String = ""
        @Volatile var leaseAtMs: Long = 0
        @Volatile var touchRevokedAtMs: Long = 0
    }

    enum class RouteKind { ALLOW, REFUSE }

    data class Route(val kind: RouteKind, val reason: String)

    /**
     * The never-fallback law: a BACKGROUND session whose display is
     * dead is REFUSED — it never lands on the main screen. A call
     * tagged with a different display_id than the session's is
     * refused. FOREGROUND work requires the caller to mark it
     * explicitly (foreground=true); unmarked work is background.
     */
    fun decideRoute(
        session: DisplaySession,
        callDisplayId: Int,
        callForeground: Boolean,
        liveDisplayId: Int
    ): Route {
        if (session.kind == DisplayKind.BACKGROUND) {
            if (callForeground) return Route(RouteKind.REFUSE,
                "background session ${session.sessionId} cannot take foreground-marked work")
            if (liveDisplayId <= 0 || liveDisplayId != session.displayId) return Route(
                RouteKind.REFUSE,
                "DISPLAY_DEAD_NO_FALLBACK: session display ${session.displayId} not live " +
                    "(live=$liveDisplayId); refused, never falls back to main screen")
            if (callDisplayId > 0 && callDisplayId != session.displayId) return Route(
                RouteKind.REFUSE,
                "display_id mismatch: call tagged $callDisplayId, session bound ${session.displayId}")
            return Route(RouteKind.ALLOW, "background display ${session.displayId}")
        }
        // FOREGROUND session: only explicitly marked calls.
        if (!callForeground) return Route(RouteKind.REFUSE,
            "foreground session requires explicit foreground=true marking")
        if (callDisplayId > 0 && callDisplayId != 0) return Route(RouteKind.REFUSE,
            "foreground call tagged display $callDisplayId; main screen is display 0")
        return Route(RouteKind.ALLOW, "foreground (explicitly marked)")
    }

    /** Exclusive lease: one holder; local touch after grant revokes. */
    class LeaseGate {
        @Volatile private var holder: String = ""
        @Volatile private var grantedAtMs: Long = 0
        @Volatile private var lastTouchMs: Long = 0

        @Synchronized
        fun acquire(clientId: String, nowMs: Long): Boolean {
            if (holder.isNotEmpty() && holder != clientId && !revokedByTouch()) return false
            holder = clientId; grantedAtMs = nowMs
            return true
        }

        @Synchronized fun noteLocalTouch(nowMs: Long) { lastTouchMs = nowMs }

        /** Zachary's touch is the stopping point: touch after the
         *  lease grant revokes remote control immediately. */
        @Synchronized
        fun revokedByTouch(): Boolean =
            holder.isNotEmpty() && lastTouchMs > grantedAtMs

        @Synchronized
        fun mayControl(clientId: String): Boolean =
            holder == clientId && !revokedByTouch()

        @Synchronized fun release(clientId: String) {
            if (holder == clientId) { holder = ""; grantedAtMs = 0 }
        }

        @Synchronized fun holder(): String = holder
    }

    // ============================================================
    // [Mimic — GPL-3.0] per-client tokens, pairing-code mint,
    // approval rules exact (class,app) > (class,*) > mode,
    // permission_required retry. Mint/revoke operator-only.
    // ============================================================

    enum class ApprovalMode { ALLOW_ALL, ASK, DENY }
    enum class RuleDecision { ALLOW, DENY, ASK }

    class Client(
        val clientId: String,
        val tokenHash: String,
        val scope: HandsCore.Scope,
        @Volatile var mode: ApprovalMode = ApprovalMode.ASK
    ) {
        // key: "CLASS|app" or "CLASS|*"
        val rules = mutableMapOf<String, RuleDecision>()
    }

    fun hashToken(token: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(token.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    class ClientRegistry {
        private val clients = mutableMapOf<String, Client>()
        private val random = SecureRandom()
        @Volatile private var pairingCodeHash: String = ""
        @Volatile private var pairingExpiresMs: Long = 0

        private fun mintSecret(bytes: Int): String {
            val b = ByteArray(bytes).also { random.nextBytes(it) }
            return b.joinToString("") { "%02x".format(it) }
        }

        /** Operator-only (GUI): open a one-time pairing window.
         *  Returns the code to show Zachary; only its hash is kept. */
        @Synchronized
        fun openPairing(nowMs: Long, ttlMs: Long = 300_000): String {
            val code = mintSecret(6)
            pairingCodeHash = hashToken(code)
            pairingExpiresMs = nowMs + ttlMs
            return code
        }

        /** Redeem pairing code -> fresh per-client token (shown once,
         *  stored hashed). Window closes on success or expiry. A
         *  remote client can neither mint extra tokens nor revoke
         *  peers: there is no tool path to openPairing/revoke. */
        @Synchronized
        fun redeemPairing(code: String, clientId: String,
                          scope: HandsCore.Scope, nowMs: Long): String? {
            if (pairingCodeHash.isEmpty() || nowMs > pairingExpiresMs) {
                pairingCodeHash = ""; return null
            }
            if (!MessageDigest.isEqual(hashToken(code).toByteArray(), pairingCodeHash.toByteArray())) return null
            pairingCodeHash = ""; pairingExpiresMs = 0
            val token = mintSecret(24)
            clients[clientId] = Client(clientId, hashToken(token), scope)
            return token
        }

        /** Operator-only legacy mint for clients that cannot pair. */
        @Synchronized
        fun mintLegacy(clientId: String, scope: HandsCore.Scope): String {
            val token = mintSecret(24)
            clients[clientId] = Client(clientId, hashToken(token), scope)
            return token
        }

        /** Operator provisioning: bind clientId to an existing token
         *  (hash only stored), ALLOW_ALL operator lane. */
        @Synchronized
        fun bindOperator(clientId: String, token: String, scope: HandsCore.Scope) {
            clients[clientId] = Client(clientId, hashToken(token), scope,
                ApprovalMode.ALLOW_ALL)
        }

        @Synchronized fun revoke(clientId: String) { clients.remove(clientId) }

        @Synchronized
        fun authenticate(clientId: String, token: String): Client? {
            val c = clients[clientId] ?: return null
            return if (MessageDigest.isEqual(hashToken(token).toByteArray(), c.tokenHash.toByteArray())) c else null
        }

        @Synchronized fun client(clientId: String): Client? = clients[clientId]
        @Synchronized fun clientIds(): List<String> = clients.keys.toList()

        /** Persistence (Mimic TokenStore shape): clients survive
         *  process death. Format per line, tab-separated:
         *  clientId, tokenHash, scope, mode, rules(k=v;k=v).
         *  Hashes only; raw tokens never serialized. */
        @Synchronized fun exportState(): String =
            clients.values.joinToString("\n") { c ->
                listOf(c.clientId, c.tokenHash, c.scope.name, c.mode.name,
                    c.rules.entries.joinToString(";") { "${it.key}=${it.value.name}" }
                ).joinToString("\t")
            }

        @Synchronized fun importState(state: String): Int {
            var n = 0
            for (line in state.lineSequence()) {
                val f = line.split("\t"); if (f.size < 4) continue
                val scope = runCatching { HandsCore.Scope.valueOf(f[2]) }.getOrNull() ?: continue
                val c = Client(f[0], f[1], scope)
                runCatching { c.mode = ApprovalMode.valueOf(f[3]) }
                if (f.size > 4) for (r in f[4].split(";")) {
                    val kv = r.split("="); if (kv.size == 2)
                        runCatching { c.rules[kv[0]] = RuleDecision.valueOf(kv[1]) }
                }
                clients[c.clientId] = c; n++
            }
            return n
        }

        /** Rule resolution: exact (class,app) beats (class,*)
         *  wildcard, else the client's mode decides. READ class is
         *  exempt from ASK (status/pair pattern), never from DENY. */
        fun resolve(client: Client, toolClass: String, app: String): RuleDecision {
            client.rules["$toolClass|$app"]?.let { return it }
            client.rules["$toolClass|*"]?.let { return it }
            return when (client.mode) {
                ApprovalMode.ALLOW_ALL -> RuleDecision.ALLOW
                ApprovalMode.DENY -> RuleDecision.DENY
                ApprovalMode.ASK ->
                    if (toolClass == "READ") RuleDecision.ALLOW else RuleDecision.ASK
            }
        }
    }

    /** Tool class for approval rules: READ/ACT/ADMIN from HandsCore. */
    fun toolClass(toolName: String): String =
        HandsCore.tool(toolName)?.tier?.name ?: "UNKNOWN"

    // ============================================================
    // [ARC — GPL-3.0-or-later] PII redaction before data leaves
    // the phone. Deterministic pattern layer only; ARC's ML
    // detector is NOT absorbed (named divergence).
    // ============================================================

    private val REDACTIONS: List<Pair<Regex, String>> = listOf(
        // card numbers (13-19 digits, optional separators) first
        Regex("""\b(?:\d[ -]?){12,18}\d\b""") to "[card]",
        Regex("""\b\d{3}-\d{2}-\d{4}\b""") to "[ssn]",
        Regex("""[\w.+-]+@[\w-]+\.[\w.-]+""") to "[email]",
        Regex("""\b(?:\+?1[ .-]?)?\(?\d{3}\)?[ .-]\d{3}[ .-]\d{4}\b""") to "[phone]",
        Regex("""(?i)\b(?:otp|code|pin)\s*[:#]?\s*\d{4,8}\b""") to "[otp]",
        Regex("""\b\d{4,8}\b(?=\s*(?:is your|verification|one-time))""") to "[otp]"
    )

    fun redact(text: String): String {
        var out = text
        for ((re, tag) in REDACTIONS) out = re.replace(out, tag)
        return out
    }

    fun containsPii(text: String): Boolean = redact(text) != text

    // ============================================================
    // [Phone-MCP — MIT] + [ARC — GPL] one outbound transport:
    // phone dials out, no listening socket. Frame protocol +
    // reconnect backoff are pure; the socket adapter is
    // HandsRelayService. Same-session calls serialize.
    // ============================================================

    enum class FrameType { HELLO, TOOL_CALL, TOOL_RESULT, PING, PONG, ERROR }

    data class Frame(
        val type: FrameType,
        val seq: Long,
        val sessionId: String = "",
        val clientId: String = "",
        val tool: String = "",
        val displayId: Int = -1,
        val foreground: Boolean = false,
        val payload: String = ""
    )

    /** Wire format: one JSON object per WebSocket text frame.
     *  Hand-rolled escaping — no JSON lib in the pure core. */
    fun encodeFrame(f: Frame): String {
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
        return "{\"type\":\"${f.type.name.lowercase()}\",\"seq\":${f.seq}," +
            "\"session\":\"${esc(f.sessionId)}\",\"client\":\"${esc(f.clientId)}\"," +
            "\"tool\":\"${esc(f.tool)}\",\"display_id\":${f.displayId}," +
            "\"foreground\":${f.foreground},\"payload\":\"${esc(f.payload)}\"}"
    }

    /** Minimal field extraction for our own wire format. */
    fun decodeFrame(json: String): Frame? {
        fun str(key: String): String {
            val m = Regex("\"$key\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(json)
                ?: return ""
            val raw = m.groupValues[1]
            val sb = StringBuilder()
            var i = 0
            while (i < raw.length) {
                if (raw[i] == '\\' && i + 1 < raw.length) {
                    when (raw[i + 1]) {
                        'n' -> sb.append('\n'); 'r' -> sb.append('\r')
                        't' -> sb.append('\t'); '"' -> sb.append('"')
                        '\\' -> sb.append('\\'); else -> sb.append(raw[i + 1])
                    }
                    i += 2
                } else { sb.append(raw[i]); i++ }
            }
            return sb.toString()
        }
        fun num(key: String): Long =
            Regex("\"$key\"\\s*:\\s*(-?\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull() ?: -1
        val type = try {
            FrameType.valueOf(str("type").uppercase())
        } catch (e: Exception) { return null }
        return Frame(
            type = type,
            seq = num("seq"),
            sessionId = str("session"),
            clientId = str("client"),
            tool = str("tool"),
            displayId = num("display_id").toInt(),
            foreground = Regex("\"foreground\"\\s*:\\s*true").containsMatchIn(json),
            payload = str("payload")
        )
    }

    /** Reconnect backoff: 1s doubling to 30s cap [RishMCP MIT], deterministic
     *  (jitter added by adapter). A dead relay never spins. */
    fun backoffMs(attempt: Int): Long {
        if (attempt <= 0) return 1_000
        var ms = 1_000L
        repeat(attempt.coerceAtMost(6)) { ms *= 2 }
        return ms.coerceAtMost(30_000)
    }

    // ============================================================
    // [VirtualStage — GPL-3.0] preview pacing: 60fps budget,
    // drop late frames, H264 preferred with JPEG fallback,
    // achieved-fps honesty. Full MediaCodec pipeline is the
    // adapter's job and is NOT claimed until frames prove it.
    // ============================================================

    enum class PreviewCodec { H264, JPEG }

    fun chooseCodec(h264Available: Boolean, encoderWithinLimits: Boolean): PreviewCodec =
        if (h264Available && encoderWithinLimits) PreviewCodec.H264 else PreviewCodec.JPEG

    class FramePacer(val targetFps: Int = 60) {
        private val budgetMs = 1000.0 / targetFps
        @Volatile private var lastPresentedMs: Long = -1
        @Volatile var presented: Long = 0; private set
        @Volatile var dropped: Long = 0; private set
        private var windowStartMs: Long = -1
        private var windowCount: Long = 0
        @Volatile var achievedFps: Double = 0.0; private set

        /** True if this frame should present now; late frames drop
         *  rather than queue (preview never lags behind reality). */
        @Synchronized
        fun shouldPresent(nowMs: Long): Boolean {
            if (lastPresentedMs >= 0 && nowMs - lastPresentedMs < budgetMs) {
                dropped++; return false
            }
            lastPresentedMs = nowMs
            presented++
            if (windowStartMs < 0) { windowStartMs = nowMs; windowCount = 0 }
            windowCount++
            val span = nowMs - windowStartMs
            if (span >= 1000) {
                achievedFps = windowCount * 1000.0 / span
                windowStartMs = nowMs; windowCount = 0
            }
            return true
        }

        /** Idle reaping shape: preview resources release after idle. */
        fun idleExpired(nowMs: Long, idleLimitMs: Long = 30_000): Boolean =
            lastPresentedMs >= 0 && nowMs - lastPresentedMs > idleLimitMs
    }
}
