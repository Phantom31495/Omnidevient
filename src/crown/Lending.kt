package com.zachery.omnidevient.crown

/**
 * LENDING — the pure authorization core of the crown lending proxy
 * (Q13 ruling 2026-11-19: case-by-case lending on Zachary's word;
 * Dhizuku PATTERN, never Dhizuku's GPL code).
 *
 * No Android imports on purpose: every decision this file makes is
 * headless-testable (tests/LendingTest.kt). The service shell
 * (LendingService) resolves the caller's identity from the Binder
 * UID and the installed package's signing cert, then asks here.
 *
 * Default-deny: the allowlist ships EMPTY. A client exists only
 * because Zachary added it in Omni's Crown screen, which captures
 * the package's cert SHA-256 live at add time. Revocation is one
 * tap and takes effect on the next call (the store is re-read per
 * request, never cached across calls).
 */
object Lending {

    /** Operations Omni will perform for an authorized client.
     *  Each maps to exactly one DevicePolicyManager call in the
     *  service. The catalog is deliberately bounded and reversible:
     *  every op here can be undone by the same op with the flag
     *  flipped, or is a pure query.
     *
     *  DELIBERATELY EXCLUDED, forever, through this proxy:
     *   - wipe / factory reset (irreversible)
     *   - password reset / lock-screen credential changes
     *   - crown transfer (the crown moves only through Omni's own
     *     guarded UI, on Zachary's word — never lent)
     *   - uninstall (no public DPM API; BLOCK_UNINSTALL is the
     *     reversible neighbour and is what we lend instead)
     *   - policy surfaces with device-wide posture effects
     *     (camera is lent only as a scoped, logged toggle because
     *     Zachary's own tools ask for it; screen-capture, keyguard,
     *     and restriction bundles stay owner-only) */
    enum class Op(val code: Int, val scope: String, val label: String) {
        QUERY_STATUS(1, "query", "Ask crown status"),
        SET_HIDDEN(2, "hide", "Hide / unhide an app"),
        SET_SUSPENDED(3, "suspend", "Suspend / unsuspend an app"),
        LOCK_NOW(4, "lock", "Lock the screen now"),
        SET_CAMERA_DISABLED(5, "camera", "Disable / enable camera"),
        SET_UNINSTALL_BLOCKED(6, "uninstall-block", "Block / unblock uninstall");

        companion object {
            fun byCode(code: Int): Op? = entries.firstOrNull { it.code == code }
            fun byScope(scope: String): Op? = entries.firstOrNull { it.scope == scope }
        }
    }

    /** One authorized client: package + cert pin + granted scopes. */
    data class Entry(
        val pkg: String,
        val certSha256: String,
        val scopes: Set<String>,
        val addedAtEpochMs: Long
    ) {
        fun encode(): String =
            listOf(pkg, certSha256.lowercase(), scopes.sorted().joinToString(","), addedAtEpochMs.toString())
                .joinToString("\t")

        companion object {
            fun decode(line: String): Entry? {
                val parts = line.trim().split("\t")
                if (parts.size != 4) return null
                val (pkg, cert, scopesCsv, added) = parts
                if (pkg.isBlank() || cert.length != 64) return null
                val scopes = scopesCsv.split(",").map { it.trim() }
                    .filter { it.isNotEmpty() }.toSet()
                if (scopes.any { Op.byScope(it) == null }) return null
                return Entry(pkg, cert.lowercase(), scopes, added.toLongOrNull() ?: return null)
            }
        }
    }

    sealed class Decision {
        data class Allow(val entry: Entry) : Decision()
        data class Deny(val reason: String) : Decision()
    }

    /** Packages a lent op may never target, whoever asks: Omni
     *  itself (no self-hiding the owner), the return-trip target,
     *  and the platform's own crown-adjacent packages. */
    val PROTECTED_TARGETS = setOf(
        "com.zachery.omnidevient",
        "com.zachery.ziggyassist",
        "android",
        "com.android.systemui",
        "com.android.settings"
    )

    /**
     * The whole authorization question, answered purely:
     * caller package + caller cert (both resolved live by the
     * service from the Binder UID — never taken from the request
     * payload) + requested op + optional target package.
     */
    fun authorize(
        entries: List<Entry>,
        callerPkg: String?,
        callerCertSha256: String?,
        op: Op?,
        targetPkg: String?
    ): Decision {
        if (op == null) return Decision.Deny("unknown operation code")
        if (callerPkg.isNullOrBlank()) return Decision.Deny("caller package unresolved")
        if (callerCertSha256.isNullOrBlank()) return Decision.Deny("caller cert unreadable")
        val entry = entries.firstOrNull { it.pkg == callerPkg }
            ?: return Decision.Deny("not on the allowlist (default-deny)")
        if (!entry.certSha256.equals(callerCertSha256, ignoreCase = true)) {
            return Decision.Deny("cert mismatch for $callerPkg")
        }
        if (op.scope !in entry.scopes) {
            return Decision.Deny("scope '${op.scope}' not granted to $callerPkg")
        }
        if (targetPkg != null && targetPkg in PROTECTED_TARGETS) {
            return Decision.Deny("target $targetPkg is protected")
        }
        return Decision.Allow(entry)
    }

    /** Allowlist file codec: one entry per line, tab-separated.
     *  Malformed lines are skipped, never fatal — a corrupt line
     *  must not widen or crash the gate; it just doesn't grant. */
    fun encodeAll(entries: List<Entry>): String =
        entries.joinToString("\n") { it.encode() } + if (entries.isEmpty()) "" else "\n"

    fun decodeAll(text: String): List<Entry> =
        text.lineSequence().mapNotNull { if (it.isBlank()) null else Entry.decode(it) }.toList()

    /** One ledger line. Tab-separated, append-only, human-readable:
     *  epochMs, callerPkg, op scope, target, verdict, detail. */
    fun ledgerLine(
        epochMs: Long, callerPkg: String, op: Op?, targetPkg: String?,
        allowed: Boolean, detail: String
    ): String = listOf(
        epochMs.toString(),
        callerPkg.ifBlank { "?" },
        op?.scope ?: "?",
        targetPkg ?: "-",
        if (allowed) "ALLOW" else "DENY",
        detail.replace("\t", " ").replace("\n", " ")
    ).joinToString("\t")
}
