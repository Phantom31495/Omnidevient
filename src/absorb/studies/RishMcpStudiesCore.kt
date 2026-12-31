package com.zachery.omnidevient.absorb.studies
// RishMCP v0.5.0 (MIT) gaps ONLY: exec discipline, 800ms network watchdog,
// stale-socket guard, 30s heartbeat, 1s->30s backoff already live in
// src/hands/HandsShell.kt + HandsRelay.kt + HandsStackCore.kt — not
// duplicated. Here: wire-frame codec, pending registry, device identity,
// provision/auth safety, per-session serialization. PARTIAL host logic.
object RishMcpStudiesCore {
    // Wire protocol: relay->phone {type:exec,reqId,cmd,timeoutMs};
    // phone->relay {type:result,reqId,code,stdout,stderr,truncated,durationMs}.
    // Any other type is dropped (proven: raw JSON-RPC dropped, 504).
    const val MIN_TIMEOUT_MS = 1000L; const val MAX_TIMEOUT_MS = 600_000L
    const val DEFAULT_TIMEOUT_MS = 60_000L; const val GRACE_MS = 2000L
    fun clampTimeout(ms: Long?): Long = (ms ?: DEFAULT_TIMEOUT_MS).coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
    fun waitMs(timeoutMs: Long): Long = clampTimeout(timeoutMs) + GRACE_MS
    fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"")
        .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")
    fun unesc(s: String): String = s.replace("\\n", "\n").replace("\\r", "\r")
        .replace("\\t", "\t").replace("\\\"", "\"").replace("\\\\", "\\")
    fun execFrame(reqId: String, cmd: String, timeoutMs: Long?): String =
        "{\"type\":\"exec\",\"reqId\":\"${esc(reqId)}\",\"cmd\":\"${esc(cmd)}\",\"timeoutMs\":${clampTimeout(timeoutMs)}}"
    data class ExecRequest(val reqId: String, val cmd: String, val timeoutMs: Long)
    fun parseExecFrame(json: String): ExecRequest? {
        if (strField(json, "type") != "exec") return null // drop rule
        val reqId = strField(json, "reqId") ?: return null
        val cmd = strField(json, "cmd") ?: return null
        val t = Regex("\"timeoutMs\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()
        return ExecRequest(reqId, cmd, clampTimeout(t))
    }
    data class ResultFrame(val reqId: String, val code: Int, val stdout: String,
                           val stderr: String, val truncated: Boolean, val durationMs: Long)
    fun resultFrame(r: ResultFrame): String =
        "{\"type\":\"result\",\"reqId\":\"${esc(r.reqId)}\",\"code\":${r.code}," +
        "\"stdout\":\"${esc(r.stdout)}\",\"stderr\":\"${esc(r.stderr)}\"," +
        "\"truncated\":${r.truncated},\"durationMs\":${r.durationMs}}"
    fun parseResultFrame(json: String): ResultFrame? {
        if (strField(json, "type") != "result") return null
        val reqId = strField(json, "reqId") ?: return null
        val code = Regex("\"code\"\\s*:\\s*(-?\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull() ?: return null
        val dur = Regex("\"durationMs\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull() ?: 0
        return ResultFrame(reqId, code, strField(json, "stdout") ?: "", strField(json, "stderr") ?: "",
            json.contains("\"truncated\":true") || json.contains("\"truncated\": true"), dur)
    }
    fun strField(json: String, name: String): String? =
        Regex("\"$name\"\\s*:\\s*\"((?:[^\"\\\\]|\\\\.)*)\"").find(json)?.groupValues?.get(1)?.let { unesc(it) }
    /** Backend-down / no-device / timeout: code -1 result, never silence. */
    fun failureResult(reqId: String, reason: String): ResultFrame =
        ResultFrame(reqId, -1, "", reason, false, 0)
    // Pending registry: reqId matching, timeout+grace expiry, replace-on-
    // reconnect fails pending calls, device identity + status.
    data class DeviceIdentity(val deviceId: String, val name: String, val sdk: Int,
                              val kind: String, val version: String, val versionCode: Int)
    fun parseIdentityQuery(query: String): DeviceIdentity? {
        val m = query.removePrefix("?").split('&').mapNotNull {
            val p = it.split('=', limit = 2); if (p.size == 2) p[0] to p[1] else null }.toMap()
        val id = m["deviceId"] ?: return null
        return DeviceIdentity(id, m["name"] ?: "", m["sdk"]?.toIntOrNull() ?: 0,
            m["kind"] ?: "phone", m["ver"] ?: "", m["vc"]?.toIntOrNull() ?: 0)
    }
    fun identityQuery(d: DeviceIdentity): String = // token NEVER in query (house rule)
        "deviceId=${d.deviceId}&name=${d.name}&sdk=${d.sdk}&kind=${d.kind}&ver=${d.version}&vc=${d.versionCode}"
    fun staleAgent(d: DeviceIdentity, latestVersionCode: Int): Boolean = d.versionCode < latestVersionCode
    class PendingRegistry {
        private val pending = linkedMapOf<String, Long>() // reqId -> deadlineMs
        fun register(reqId: String, nowMs: Long, timeoutMs: Long): Long {
            val deadline = nowMs + waitMs(timeoutMs); pending[reqId] = deadline; return deadline }
        fun complete(reqId: String): Boolean = pending.remove(reqId) != null
        fun expired(nowMs: Long): List<String> {
            val dead = pending.filterValues { nowMs > it }.keys.toList()
            dead.forEach { pending.remove(it) }; return dead }
        /** Reconnect with same device id replaces stale socket, fails pending. */
        fun failAll(reason: String): List<ResultFrame> {
            val out = pending.keys.map { failureResult(it, reason) }; pending.clear(); return out }
        fun count(): Int = pending.size
    }
    data class DeviceStatus(val identity: DeviceIdentity?, val connected: Boolean,
                            val pending: Int, val commandsRun: Long, val connectedSinceMs: Long)
    fun statusLine(s: DeviceStatus, nowMs: Long): String =
        "device=${s.identity?.deviceId ?: "none"} connected=${s.connected} pending=${s.pending} " +
        "commands=${s.commandsRun} uptimeMs=${if (s.connected) maxOf(0, nowMs - s.connectedSinceMs) else 0}"
    // MCP translation decisions (relay side): tools/list local, run_shell ->
    // exec frame, list_devices -> status. Raw JSON-RPC never forwarded.
    fun mcpDecision(method: String, tool: String?): String = when {
        method == "tools/list" -> "local:run_shell,list_devices"
        method == "tools/call" && tool == "run_shell" -> "translate:exec-frame"
        method == "tools/call" && tool == "list_devices" -> "local:status"
        else -> "refused:unknown-method" }
    // Provision/auth safety: refuse default maintainer relay, unauthenticated
    // reprovision, query token. Constant-time compare.
    fun constantTimeEquals(a: String, b: String): Boolean {
        if (a.length != b.length) return false
        var diff = 0; for (i in a.indices) diff = diff or (a[i].code xor b[i].code); return diff == 0 }
    fun provisionVerdict(relayUrl: String, token: String, currentToken: String?,
                         presentedCurrent: String?): String = when {
        relayUrl.contains("mcp.turin.my") -> "refused:default-maintainer-relay"
        token.isBlank() -> "idle:blank-token-connects-nowhere"
        currentToken != null && (presentedCurrent == null ||
            !constantTimeEquals(presentedCurrent, currentToken)) -> "refused:reprovision-needs-current-token"
        !relayUrl.startsWith("wss://") && !relayUrl.startsWith("ws://127.0.0.1") &&
            !relayUrl.startsWith("ws://localhost") -> "refused:plaintext-nonloopback"
        else -> "allowed" }
    fun authVerdict(headerToken: String?, queryToken: String?, expected: String): String = when {
        headerToken != null && constantTimeEquals(headerToken, expected) -> "allowed:header"
        queryToken != null -> "refused:token-in-query" // logs/proxies; house rule
        else -> "refused:401-pre-upgrade" }
    // Serialization: lane per session (not their single-thread head-of-line).
    class SessionLanes {
        private val busy = mutableSetOf<String>(); private val queues = mutableMapOf<String, ArrayDeque<String>>()
        fun submit(session: String, reqId: String): String =
            if (busy.add(session)) "run:$reqId"
            else { queues.getOrPut(session) { ArrayDeque() }.addLast(reqId); "queued:$reqId" }
        fun finish(session: String): String? {
            val next = queues[session]?.removeFirstOrNull()
            if (next == null) busy.remove(session)
            return next?.let { "run:$it" } }
        fun queued(session: String): Int = queues[session]?.size ?: 0
    }
    /** Boot restart only if previously enabled; START_STICKY decision. */
    fun bootDecision(wasEnabled: Boolean): String = if (wasEnabled) "restart:sticky" else "stay-off"
    /** Heartbeat profile: 30s phone, 90s watch. */
    fun heartbeatMs(kind: String): Long = if (kind == "watch") 90_000 else 30_000
}
