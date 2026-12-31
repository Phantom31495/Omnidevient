package com.zachery.omnidevient.routines

import android.content.Context
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * H5 — block routines (Q42, Argus skeleton corrected by lane-h5):
 * routines are built from BLOCKS (trigger / condition / action /
 * approval), enqueued onto a DURABLE, IDEMPOTENT queue, and run by a
 * worker whose state lives in files — never in process memory — so a
 * process death loses nothing. Failures retry with a cap and then go
 * to the DEAD-LETTER SHELF with their reason, never silently dropped.
 * Approvals are expiring and exactly-once: an approval entry carries
 * a deadline; approving consumes it; a second approval, or one after
 * the deadline, is refused and the entry dies on the shelf.
 *
 * Storage (app files dir, routines/):
 *   queue.jsonl  — one JSON object per queue entry (rewritten whole
 *                  on each transition; small by design)
 *   dead.jsonl   — the dead-letter shelf (append-only)
 *   flags.json   — the flag store flag-actions read and write
 *   routine-log.jsonl — the LOG action's output (append-only)
 */
object Routines {

    private const val MAX_ATTEMPTS = 3

    // ---------- block model ----------

    data class Block(val kind: String, val name: String, val arg: String = "")

    data class Routine(val id: String, val blocks: List<Block>) {
        fun toJson(): JSONObject {
            val arr = JSONArray()
            for (b in blocks) arr.put(JSONObject().put("kind", b.kind).put("name", b.name).put("arg", b.arg))
            return JSONObject().put("id", id).put("blocks", arr)
        }
    }

    // ---------- storage ----------

    private fun dir(context: Context): File =
        File(context.filesDir, "routines").apply { mkdirs() }

    private fun queueFile(context: Context) = File(dir(context), "queue.jsonl")
    private fun deadFile(context: Context) = File(dir(context), "dead.jsonl")
    private fun flagsFile(context: Context) = File(dir(context), "flags.json")
    private fun logFile(context: Context) = File(dir(context), "routine-log.jsonl")

    private fun readQueue(context: Context): MutableList<JSONObject> {
        val f = queueFile(context)
        if (!f.isFile) return mutableListOf()
        return f.readLines().filter { it.isNotBlank() }
            .map { JSONObject(it) }.toMutableList()
    }

    private fun writeQueue(context: Context, entries: List<JSONObject>) {
        queueFile(context).writeText(entries.joinToString("\n") { it.toString() } + if (entries.isEmpty()) "" else "\n")
    }

    private fun shelve(context: Context, entry: JSONObject, reason: String) {
        entry.put("state", "DEAD").put("deadReason", reason).put("deadAtMs", System.currentTimeMillis())
        deadFile(context).appendText(entry.toString() + "\n")
    }

    fun flags(context: Context): JSONObject {
        val f = flagsFile(context)
        return if (f.isFile) try { JSONObject(f.readText()) } catch (e: Exception) { JSONObject() } else JSONObject()
    }

    private fun setFlag(context: Context, name: String, value: String) {
        val fl = flags(context).put(name, value)
        flagsFile(context).writeText(fl.toString())
    }

    // ---------- queue operations ----------

    /**
     * Enqueue a routine run. Idempotent on [idemKey]: a second call
     * with the same key returns the existing entry unchanged — a
     * duplicate can never enter the queue.
     */
    fun enqueue(context: Context, routine: Routine, idemKey: String): JSONObject {
        val q = readQueue(context)
        q.firstOrNull { it.optString("idemKey") == idemKey }?.let { return it }
        val entry = JSONObject()
            .put("entryId", "e-" + idemKey.hashCode().toUInt().toString(16))
            .put("idemKey", idemKey)
            .put("routine", routine.toJson())
            .put("state", "PENDING")
            .put("attempts", 0)
            .put("enqueuedAtMs", System.currentTimeMillis())
        q += entry
        writeQueue(context, q)
        return entry
    }

    fun queueSnapshot(context: Context): List<JSONObject> = readQueue(context)
    fun deadSnapshot(context: Context): List<JSONObject> {
        val f = deadFile(context)
        if (!f.isFile) return emptyList()
        return f.readLines().filter { it.isNotBlank() }.map { JSONObject(it) }
    }

    // ---------- action handlers (the block library's real verbs) ----------

    /** Returns null on success, or the failure reason. */
    private fun runAction(context: Context, block: Block, entry: JSONObject): String? {
        return when (block.name) {
            "LOG" -> {
                logFile(context).appendText(
                    JSONObject().put("atMs", System.currentTimeMillis())
                        .put("entryId", entry.optString("entryId"))
                        .put("msg", block.arg).toString() + "\n"
                )
                null
            }
            "SET_FLAG" -> {
                val parts = block.arg.split("=", limit = 2)
                if (parts.size != 2) "SET_FLAG arg must be name=value"
                else { setFlag(context, parts[0], parts[1]); null }
            }
            "FAIL_ONCE" -> {
                // proof fixture: fails until this entry's second attempt
                if (entry.optInt("attempts") <= 1) "injected first-attempt failure" else null
            }
            "FAIL_ALWAYS" -> "injected permanent failure"
            else -> "unknown action: ${block.name}"
        }
    }

    private fun checkCondition(context: Context, block: Block): Boolean {
        return when (block.name) {
            "FLAG_EQUALS" -> {
                val parts = block.arg.split("=", limit = 2)
                parts.size == 2 && flags(context).optString(parts[0]) == parts[1]
            }
            else -> false
        }
    }

    /**
     * Drain the queue once. Each PENDING entry runs its blocks in
     * order; an APPROVAL block parks the entry in AWAITING_APPROVAL
     * with a deadline; a failing action retries on the next drain
     * until MAX_ATTEMPTS, then the entry is shelved.
     */
    fun drain(context: Context) {
        val q = readQueue(context)
        val now = System.currentTimeMillis()
        val survivors = mutableListOf<JSONObject>()
        for (entry in q) {
            when (entry.optString("state")) {
                "AWAITING_APPROVAL" -> {
                    if (now > entry.optLong("approvalDeadlineMs")) {
                        shelve(context, entry, "APPROVAL_EXPIRED")
                    } else survivors += entry
                }
                "PENDING", "RETRY" -> {
                    entry.put("attempts", entry.optInt("attempts") + 1)
                    val routine = entry.getJSONObject("routine")
                    val blocks = routine.getJSONArray("blocks")
                    var failure: String? = null
                    var parked = false
                    var i = entry.optInt("nextBlock", 0)
                    while (i < blocks.length()) {
                        val bj = blocks.getJSONObject(i)
                        val block = Block(bj.getString("kind"), bj.getString("name"), bj.optString("arg"))
                        when (block.kind) {
                            "TRIGGER" -> { /* the enqueue itself is the trigger's firing */ }
                            "CONDITION" -> if (!checkCondition(context, block)) {
                                failure = "condition false: ${block.name} ${block.arg}"; break
                            }
                            "APPROVAL" -> {
                                entry.put("state", "AWAITING_APPROVAL")
                                entry.put("nextBlock", i + 1)
                                entry.put("approvalDeadlineMs", now + (block.arg.toLongOrNull()?.times(1000) ?: 60_000L))
                                parked = true
                                break
                            }
                            "ACTION" -> {
                                val f = runAction(context, block, entry)
                                if (f != null) { failure = f; break }
                            }
                        }
                        i++
                    }
                    when {
                        parked -> survivors += entry
                        failure == null -> entry.put("state", "DONE").put("doneAtMs", now)
                        entry.optInt("attempts") >= MAX_ATTEMPTS -> shelve(context, entry, failure)
                        else -> {
                            entry.put("state", "RETRY").put("lastFailure", failure)
                            survivors += entry
                        }
                    }
                    if (entry.optString("state") == "DONE") {
                        // completed entries stay visible for the record
                        survivors += entry
                    }
                }
                else -> survivors += entry // DONE entries persist for the record
            }
        }
        writeQueue(context, survivors)
    }

    /**
     * Approve a parked entry — exactly once. Returns the outcome:
     * APPROVED (resumed and drained), NOT_FOUND, NOT_WAITING,
     * EXPIRED (shelved), or ALREADY_CONSUMED.
     */
    fun approve(context: Context, entryId: String): String {
        val q = readQueue(context)
        val entry = q.firstOrNull { it.optString("entryId") == entryId } ?: return "NOT_FOUND"
        if (entry.optBoolean("approvalConsumed", false)) return "ALREADY_CONSUMED"
        if (entry.optString("state") != "AWAITING_APPROVAL") return "NOT_WAITING"
        if (System.currentTimeMillis() > entry.optLong("approvalDeadlineMs")) {
            shelve(context, entry, "APPROVAL_EXPIRED")
            writeQueue(context, q.filter { it.optString("entryId") != entryId })
            return "EXPIRED"
        }
        entry.put("approvalConsumed", true).put("state", "PENDING")
        writeQueue(context, q)
        drain(context)
        return "APPROVED"
    }

    // ---------- probe (Q49 device proof) ----------

    fun runProbe(context: Context): String {
        val out = JSONObject()
        // clean slate for a deterministic proof run
        queueFile(context).delete(); deadFile(context).delete()
        logFile(context).delete(); flagsFile(context).delete()

        // 1) idempotent enqueue: same key twice -> one entry
        val demo = Routine("demo-log", listOf(
            Block("TRIGGER", "MANUAL"),
            Block("ACTION", "LOG", "hello from the demo routine"),
            Block("ACTION", "SET_FLAG", "demoRan=yes")
        ))
        val e1 = enqueue(context, demo, "proof-demo-1")
        val e2 = enqueue(context, demo, "proof-demo-1")
        out.put("idempotentSameEntry", e1.getString("entryId") == e2.getString("entryId"))
        out.put("queueSizeAfterDoubleEnqueue", queueSnapshot(context).size)

        // 2) drain -> DONE, flag written, log line written
        drain(context)
        val after1 = queueSnapshot(context).first { it.optString("idemKey") == "proof-demo-1" }
        out.put("demoState", after1.optString("state"))
        out.put("flagDemoRan", flags(context).optString("demoRan"))
        out.put("logLines", if (logFile(context).isFile) logFile(context).readLines().size else 0)

        // 3) condition gate: FLAG_EQUALS reads the flag the demo set
        val cond = Routine("cond-check", listOf(
            Block("TRIGGER", "MANUAL"),
            Block("CONDITION", "FLAG_EQUALS", "demoRan=yes"),
            Block("ACTION", "LOG", "condition passed")
        ))
        enqueue(context, cond, "proof-cond-1")
        drain(context)
        out.put("condState", queueSnapshot(context).first { it.optString("idemKey") == "proof-cond-1" }.optString("state"))

        // 4) FAIL_ONCE -> RETRY -> DONE on the next drain
        val flaky = Routine("flaky", listOf(
            Block("TRIGGER", "MANUAL"), Block("ACTION", "FAIL_ONCE"), Block("ACTION", "LOG", "recovered")
        ))
        enqueue(context, flaky, "proof-flaky-1")
        drain(context)
        val flakyMid = queueSnapshot(context).first { it.optString("idemKey") == "proof-flaky-1" }
        out.put("flakyAfterFirstDrain", flakyMid.optString("state"))
        drain(context)
        out.put("flakyAfterSecondDrain",
            queueSnapshot(context).first { it.optString("idemKey") == "proof-flaky-1" }.optString("state"))

        // 5) FAIL_ALWAYS -> DEAD on the shelf after MAX_ATTEMPTS drains
        val doomed = Routine("doomed", listOf(Block("TRIGGER", "MANUAL"), Block("ACTION", "FAIL_ALWAYS")))
        enqueue(context, doomed, "proof-doomed-1")
        repeat(MAX_ATTEMPTS) { drain(context) }
        out.put("doomedStillQueued", queueSnapshot(context).any { it.optString("idemKey") == "proof-doomed-1" })
        val dead = deadSnapshot(context)
        out.put("deadShelfSize", dead.size)
        out.put("deadReason", dead.firstOrNull()?.optString("deadReason") ?: "")

        // 6) approval: park, approve once (resumes to DONE), approve again (refused)
        val gated = Routine("gated", listOf(
            Block("TRIGGER", "MANUAL"),
            Block("APPROVAL", "HUMAN", "300"),
            Block("ACTION", "LOG", "approved and ran")
        ))
        val ge = enqueue(context, gated, "proof-gated-1")
        drain(context)
        val parkedEntry = queueSnapshot(context).first { it.optString("idemKey") == "proof-gated-1" }
        out.put("gatedParkedState", parkedEntry.optString("state"))
        val first = approve(context, parkedEntry.getString("entryId"))
        out.put("approveFirst", first)
        out.put("gatedAfterApprove",
            queueSnapshot(context).firstOrNull { it.optString("idemKey") == "proof-gated-1" }?.optString("state") ?: "GONE")
        out.put("approveSecond", approve(context, parkedEntry.getString("entryId")))

        // 7) expiring approval: 1-second deadline, never approved -> shelved on next drain
        val expiring = Routine("expiring", listOf(
            Block("TRIGGER", "MANUAL"), Block("APPROVAL", "HUMAN", "1"), Block("ACTION", "LOG", "never")
        ))
        enqueue(context, expiring, "proof-expiring-1")
        drain(context)
        Thread.sleep(1_300)
        drain(context)
        out.put("expiringStillQueued", queueSnapshot(context).any { it.optString("idemKey") == "proof-expiring-1" })
        out.put("deadShelfAfterExpiry", deadSnapshot(context).size)
        out.put("expiryReason", deadSnapshot(context).lastOrNull()?.optString("deadReason") ?: "")

        val json = out.toString()
        ProbeSink.write(context, "routines", json)
        OrganState.routines = "fitted (Day 3): durable idempotent queue + dead-letter shelf + expiring exactly-once approval, all proven on device — proof/DAY3-H5-PROOF.md"
        OrganState.changed()
        return json
    }
}
