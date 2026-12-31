package com.zachery.omnidevient.absorb.history

/**
 * BROKER GRANT CORE — P0 reformat queue (2026-12-15 parity audit):
 * broker multi-client persisted grants + prompt/revoke + argv process API
 * + BrokerProvider manifest guard. Current BrokerServer.kt:87-88 grants
 * only MANAGER_PACKAGE into an in-memory HashMap (dies with server).
 * Mechanism (Shizuku-class, reimplemented fresh): per-app authorization,
 * grant store persisted, revoke takes effect next call, argv exec with
 * no shell-string interpolation. Pure Kotlin; Android shell persists the
 * encoded store and shows the prompt. Host -> PARTIAL until S24 proof:
 * second house app attaches, prompt, grant -> id uid 2000, revoke -> denied.
 */
object BrokerGrantCore {

    enum class GrantState { UNKNOWN, GRANTED, DENIED, REVOKED }
    enum class AttachDecision { ALLOW, PROMPT, REFUSE }

    data class Grant(
        val pkg: String, val uid: Int, val certDigest: String,
        val state: GrantState, val grantedAtMs: Long, val lastUsedMs: Long = 0
    )

    /** Identity must match package+uid+cert; a reused uid with new cert re-prompts. */
    fun attachDecision(
        store: Map<String, Grant>, pkg: String, uid: Int,
        certDigest: String, verified: Boolean, managerPkg: String
    ): AttachDecision {
        if (!verified || pkg.isBlank() || uid < 0 || certDigest.isBlank())
            return AttachDecision.REFUSE
        if (pkg == managerPkg) return AttachDecision.ALLOW
        val g = store[pkg] ?: return AttachDecision.PROMPT
        if (g.uid != uid || g.certDigest != certDigest) return AttachDecision.PROMPT
        return when (g.state) {
            GrantState.GRANTED -> AttachDecision.ALLOW
            GrantState.DENIED, GrantState.REVOKED -> AttachDecision.REFUSE
            GrantState.UNKNOWN -> AttachDecision.PROMPT
        }
    }

    fun applyPrompt(store: Map<String, Grant>, pkg: String, uid: Int,
                    certDigest: String, approved: Boolean, nowMs: Long): Map<String, Grant> =
        store + (pkg to Grant(pkg, uid, certDigest,
            if (approved) GrantState.GRANTED else GrantState.DENIED, nowMs))

    /** Revoke is immediate: next attach/exec decision refuses. */
    fun revoke(store: Map<String, Grant>, pkg: String): Map<String, Grant> {
        val g = store[pkg] ?: return store
        return store + (pkg to g.copy(state = GrantState.REVOKED))
    }

    fun mayExec(store: Map<String, Grant>, pkg: String, uid: Int,
                certDigest: String, managerPkg: String): Boolean =
        attachDecision(store, pkg, uid, certDigest, verified = true, managerPkg) ==
            AttachDecision.ALLOW

    // ---- persisted store codec (one grant per line, tab-separated, escaped) ----
    private fun esc(s: String) = s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
    private fun unesc(s: String): String {
        val out = StringBuilder(); var i = 0
        while (i < s.length) {
            if (s[i] == '\\' && i + 1 < s.length) {
                when (s[i + 1]) { 't' -> out.append('\t'); 'n' -> out.append('\n')
                    '\\' -> out.append('\\'); else -> out.append(s[i + 1]) }
                i += 2
            } else { out.append(s[i]); i++ }
        }
        return out.toString()
    }

    fun encode(store: Map<String, Grant>): String =
        store.values.sortedBy { it.pkg }.joinToString("\n") { g ->
            listOf(esc(g.pkg), g.uid.toString(), esc(g.certDigest), g.state.name,
                g.grantedAtMs.toString(), g.lastUsedMs.toString()).joinToString("\t")
        }

    /** Corrupt lines are dropped loudly via count, never silently granted. */
    data class DecodeResult(val store: Map<String, Grant>, val droppedLines: Int)

    fun decode(text: String): DecodeResult {
        val out = LinkedHashMap<String, Grant>(); var dropped = 0
        for (line in text.lines()) {
            if (line.isBlank()) continue
            val p = line.split("\t")
            val g = try {
                if (p.size != 6) null else Grant(unesc(p[0]), p[1].toInt(), unesc(p[2]),
                    GrantState.valueOf(p[3]), p[4].toLong(), p[5].toLong())
            } catch (e: Exception) { null }
            if (g == null || g.pkg.isBlank()) dropped++ else out[g.pkg] = g
        }
        return DecodeResult(out, dropped)
    }

    // ---- argv process API: no shell string, no interpolation ----
    data class ArgvVerdict(val ok: Boolean, val reason: String)

    fun validateArgv(argv: List<String>): ArgvVerdict {
        if (argv.isEmpty()) return ArgvVerdict(false, "empty argv")
        if (argv[0].isBlank()) return ArgvVerdict(false, "blank program")
        if (argv.any { it.contains('\u0000') }) return ArgvVerdict(false, "NUL in argv")
        // Program must be a bare name or absolute path; relative ./ ../ refused.
        if (argv[0].startsWith("./") || argv[0].startsWith("../"))
            return ArgvVerdict(false, "relative program path refused")
        return ArgvVerdict(true, "argv ok: ${argv.size} args, exec without shell")
    }

    /** Provider guard: binder deposit only from root/shell uid (0/2000). */
    fun mayDepositBinder(callerUid: Int): Boolean = callerUid == 0 || callerUid == 2000
}
