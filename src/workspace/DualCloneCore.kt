package com.zachery.omnidevient.workspace

/**
 * OMNI WORKSPACE DUAL-CLONE CORE — pure logic, no Android imports.
 * Grade: PARTIAL (host-proven logic; on-phone profile/clone proof owed).
 * Spec: DUAL-CLONE-WORKSPACE-2026-12-23.md
 *
 * Model: one Omni crown (Device Owner, personal profile) provisions a
 * managed/work profile; each Muse agent gets a clone slot = (profile,
 * package, account-label) with isolated app data by Android user
 * separation. Agents synchronize ONLY through the shared ledger below
 * (append-only ops, vector clock, deterministic merge) — never by
 * sharing credentials or app-private data across profiles.
 */
object DualCloneCore {

    enum class ProfileKind { PERSONAL, MANAGED_WORK, CLONE_USER }
    enum class CloneState { PLANNED, PROVISIONING, READY, PAUSED, FAILED, RETIRED }
    enum class Grade { EXACT, PARTIAL, DESIGN_ONLY, MISSING }

    data class AgentSlot(
        val agentId: String,            // e.g. "merlin", "arthur"
        val profile: ProfileKind,
        val userId: Int,                // Android user id; -1 until provisioned
        val packageName: String,        // cloned app, e.g. com.facebook.aura
        val accountLabel: String,       // human label, never a credential
        val state: CloneState = CloneState.PLANNED
    ) {
        /** Isolation key: same package in two users = two data sandboxes. */
        val isolationKey: String get() = "$userId:$packageName"
    }

    /** Provisioning route decision — honest about platform floors. */
    data class Route(val kind: String, val grade: Grade, val reason: String)

    fun chooseRoute(
        isDeviceOwner: Boolean,
        hasManagedProfile: Boolean,
        samsungDualMessengerSupportsPkg: Boolean
    ): Route = when {
        isDeviceOwner && !hasManagedProfile -> Route(
            "DEVICE_OWNER_MANAGED_PROFILE", Grade.PARTIAL,
            "DevicePolicyManager.createAndManageUser / ACTION_PROVISION_MANAGED_PROFILE; " +
            "then installExistingPackage into profile. Needs Zachary consent tap + on-phone proof.")
        isDeviceOwner && hasManagedProfile -> Route(
            "INSTALL_INTO_EXISTING_PROFILE", Grade.PARTIAL,
            "Device Owner installs existing package for profile user; CrossProfileApps launches it.")
        samsungDualMessengerSupportsPkg -> Route(
            "SAMSUNG_DUAL_MESSENGER", Grade.DESIGN_ONLY,
            "Samsung Dual Messenger clones only allowlisted messenger/social pkgs; not general, not Omni-controlled.")
        else -> Route(
            "NO_ROUTE", Grade.MISSING,
            "Without Device Owner/profile-owner, Android forbids creating users or cloning arbitrary apps.")
    }

    // ---------- Shared ledger: append-only ops, vector clock ----------
    data class Op(
        val opId: String,               // "$agentId:$seq"
        val agentId: String,
        val seq: Long,
        val clock: Map<String, Long>,   // vector clock at creation
        val kind: String,               // STATE|ARTIFACT|BLOCKER|DECISION|NEXT
        val key: String,
        val value: String,
        val wallMs: Long
    )

    class Ledger(val selfId: String) {
        private val ops = LinkedHashMap<String, Op>()
        private val clock = HashMap<String, Long>()
        private var seq = 0L

        fun append(kind: String, key: String, value: String, wallMs: Long): Op {
            seq += 1
            clock[selfId] = seq
            val op = Op("$selfId:$seq", selfId, seq, HashMap(clock), kind, key, value, wallMs)
            ops[op.opId] = op
            return op
        }

        /** Merge remote ops. Idempotent; returns count of new ops. */
        fun merge(remote: List<Op>): Int {
            var added = 0
            for (op in remote) {
                if (ops.putIfAbsent(op.opId, op) == null) added++
                for ((a, s) in op.clock) if (s > (clock[a] ?: 0L)) clock[a] = s
                if (op.agentId == selfId && op.seq > seq) seq = op.seq
            }
            return added
        }

        fun all(): List<Op> = ops.values.sortedWith(compareBy({ it.wallMs }, { it.opId }))
        fun clockSnapshot(): Map<String, Long> = HashMap(clock)

        /** Ops a peer with [peerClock] is missing — delta sync payload. */
        fun deltaFor(peerClock: Map<String, Long>): List<Op> =
            all().filter { it.seq > (peerClock[it.agentId] ?: 0L) }

        /**
         * Current value per key: causal winner. Concurrent writes to same
         * key resolve deterministically (higher clock-sum, then opId) so
         * every twin converges to identical state without a coordinator.
         */
        fun materialize(): Map<String, Op> {
            val best = HashMap<String, Op>()
            for (op in ops.values) {
                val cur = best[op.key]
                if (cur == null || wins(op, cur)) best[op.key] = op
            }
            return best
        }

        private fun wins(a: Op, b: Op): Boolean {
            val aAfter = dominates(a.clock, b.clock)
            val bAfter = dominates(b.clock, a.clock)
            if (aAfter != bAfter) return aAfter
            val sa = a.clock.values.sum(); val sb = b.clock.values.sum()
            if (sa != sb) return sa > sb
            return a.opId > b.opId
        }

        private fun dominates(x: Map<String, Long>, y: Map<String, Long>): Boolean {
            var strict = false
            for ((k, v) in y) { val xv = x[k] ?: 0L; if (xv < v) return false; if (xv > v) strict = true }
            for ((k, v) in x) if (v > (y[k] ?: 0L)) strict = true
            return strict
        }
    }

    // ---------- Cycle gate: twins never end in banter ----------
    data class Cycle(val id: Int, val owner: String, val artifact: String?,
                     val verifiedBy: String?, val nextQueued: String?) {
        fun grade(): Grade = when {
            artifact == null -> Grade.MISSING
            verifiedBy == null || verifiedBy == owner -> Grade.DESIGN_ONLY // builder never grades own work
            nextQueued == null -> Grade.PARTIAL
            else -> Grade.PARTIAL // EXACT only with on-device proof, never host-side
        }
    }

    /** Secrets never enter the ledger or cross profiles. */
    fun ledgerSafe(value: String): Boolean {
        val v = value.lowercase()
        return listOf("password", "token=", "secret=", "api_key", "otp", "cvv")
            .none { v.contains(it) }
    }
}
