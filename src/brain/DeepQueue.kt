package com.zachery.omnidevient.brain

import android.content.Context
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.hub.HubClient
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * THE DEEP QUEUE (SPLIT-BRAIN-MEMORY-DESIGN §2.5) — the deep
 * tier's durable on-phone queue. A deep ask (Muse, through the
 * hub) is written to disk FIRST, posted when the link allows, and
 * tracked until its answer surfaces in the conversation exactly
 * once. The Planner never waits on the hub: enqueue is a local
 * file append; the pump runs on its own thread.
 *
 * Storage: append-only state lines folded on read (the hub
 * server's own fold is the model): one create line, then update
 * lines per localId. States: QUEUED -> SENT -> ANSWERED ->
 * DELIVERED; FAILED is terminal with a plain reason (post refused,
 * job failed on the board, or 24 h in SENT with no answer).
 *
 * The worker contract (§2.5.3): a VM-side worker polls
 * GET /jobs?service=brain&status=queued for node omnidevient and
 * posts /jobs/update {status:"done", result:{answer:...}}. Until
 * a worker honours it, entries wait and fail their TTL honestly.
 */
object DeepQueue {

    private const val MAX_LINES = 200
    private const val SENT_TTL_MS = 24L * 60 * 60 * 1000
    private val lock = Any()
    private val pumping = AtomicBoolean(false)

    private fun file(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "deepqueue").apply { mkdirs() }
        return File(dir, "deep-queue.jsonl")
    }

    private fun append(context: Context, line: JSONObject) {
        synchronized(lock) {
            try {
                val f = file(context)
                f.appendText(line.toString() + "\n")
                val raw = f.readLines().filter { it.isNotBlank() }
                if (raw.size > MAX_LINES) {
                    // Drop the oldest DELIVERED lines first; a
                    // pending ask is never dropped by rotation.
                    val folded = fold(context)
                    val delivered = folded.values
                        .filter { it.optString("state") == "DELIVERED" }
                        .sortedBy { it.optLong("enqueuedAtMs") }
                        .map { it.optString("localId") }.toSet()
                    var excess = raw.size - MAX_LINES
                    val kept = raw.filter { lineStr ->
                        if (excess <= 0) return@filter true
                        val id = try { JSONObject(lineStr).optString("localId") } catch (e: Exception) { "" }
                        if (id in delivered) { excess--; false } else true
                    }
                    f.writeText(kept.joinToString("\n") + "\n")
                }
            } catch (e: Exception) { }
        }
    }

    /** Current state of every entry, folded from the state lines. */
    fun fold(context: Context): Map<String, JSONObject> {
        val out = linkedMapOf<String, JSONObject>()
        try {
            val f = file(context)
            if (!f.isFile) return out
            for (line in f.readLines()) {
                val j = try { JSONObject(line) } catch (e: Exception) { continue }
                val id = j.optString("localId")
                if (id.isEmpty()) continue
                when (j.optString("op")) {
                    "create" -> out[id] = JSONObject()
                        .put("localId", id)
                        .put("request", j.optString("request"))
                        .put("from", j.optString("from"))
                        .put("enqueuedAtMs", j.optLong("atMs"))
                        .put("state", "QUEUED")
                    "update" -> out[id]?.let { cur ->
                        j.optString("state").takeIf { it.isNotEmpty() }?.let { cur.put("state", it) }
                        j.optString("jobId").takeIf { it.isNotEmpty() }?.let { cur.put("jobId", it) }
                        j.optString("answer").takeIf { it.isNotEmpty() }?.let { cur.put("answer", it) }
                        j.optString("reason").takeIf { it.isNotEmpty() }?.let { cur.put("reason", it) }
                        if (j.has("atMs")) cur.put("lastAtMs", j.optLong("atMs"))
                    }
                }
            }
        } catch (e: Exception) { }
        return out
    }

    fun pending(context: Context): List<JSONObject> =
        fold(context).values.filter {
            it.optString("state") in listOf("QUEUED", "SENT", "ANSWERED")
        }

    fun entry(context: Context, localId: String): JSONObject? = fold(context)[localId]

    /** Durable enqueue: the ask exists on this phone before any
     *  network is touched. Returns the localId. */
    fun enqueue(context: Context, request: String, from: String): String {
        val localId = "dq-" + UUID.randomUUID().toString().replace("-", "").take(12)
        append(context, JSONObject()
            .put("op", "create").put("localId", localId)
            .put("request", request.take(1200)).put("from", from)
            .put("atMs", System.currentTimeMillis()))
        return localId
    }

    private fun update(context: Context, localId: String, state: String, extra: JSONObject = JSONObject()) {
        val line = JSONObject()
            .put("op", "update").put("localId", localId).put("state", state)
            .put("atMs", System.currentTimeMillis())
        for (k in extra.keys()) line.put(k, extra.get(k))
        append(context, line)
    }

    /** Fire-and-forget pump on its own thread (the call sites are
     *  conversation threads and the hub heart — neither may block). */
    fun pumpAsync(context: Context) {
        val app = context.applicationContext
        Thread { pump(app) }.apply { name = "omni-deeppump"; isDaemon = true }.start()
    }

    private val DONE_WORDS = setOf("done", "complete", "completed", "success", "succeeded", "finished", "ok")
    private val FAILED_WORDS = setOf("failed", "failure", "error", "cancelled", "canceled", "refused")

    /**
     * One pump pass (§2.5.2): post up to 3 QUEUED entries, fold
     * SENT entries against the board once, expire stale SENT,
     * surface the oldest ANSWERED exactly once. Single-flight.
     */
    fun pump(context: Context) {
        if (!pumping.compareAndSet(false, true)) return
        try {
            val folded = fold(context)
            if (folded.isEmpty()) return
            // 1) post QUEUED, oldest first, max 3.
            val queued = folded.values.filter { it.optString("state") == "QUEUED" }
                .sortedBy { it.optLong("enqueuedAtMs") }.take(3)
            for (e in queued) {
                val latch = CountDownLatch(1)
                var code = -99; var jobId: String? = null
                HubClient.postJob("Brain depth request", "brain",
                    JSONObject().put("request", e.optString("request"))
                        .put("from", e.optString("from", "planner"))
                        .put("localId", e.optString("localId"))
                ) { c, j -> code = c; jobId = j; latch.countDown() }
                latch.await(12, TimeUnit.SECONDS)
                when {
                    code in 200..299 && !jobId.isNullOrEmpty() ->
                        update(context, e.optString("localId"), "SENT", JSONObject().put("jobId", jobId))
                    code == -1 || code == -2 || code == -3 -> return // link down: stop this pass
                    else ->
                        update(context, e.optString("localId"), "FAILED",
                            JSONObject().put("reason", "hub refused the post (code $code)"))
                }
            }
            // 2) fold SENT against the board (one fetch per pump).
            val sent = fold(context).values.filter { it.optString("state") == "SENT" }
            if (sent.isNotEmpty()) {
                val latch = CountDownLatch(1)
                var body: String? = null; var code = -99
                HubClient.fetchJobs { b, c -> body = b; code = c; latch.countDown() }
                latch.await(12, TimeUnit.SECONDS)
                val jobsById = HashMap<String, JSONObject>()
                if (code == 200 && body != null) {
                    try {
                        val arr = JSONObject(body).optJSONArray("jobs")
                        if (arr != null) for (i in 0 until arr.length()) {
                            val j = arr.getJSONObject(i)
                            jobsById[j.optString("job_id")] = j
                        }
                    } catch (e: Exception) { }
                }
                val now = System.currentTimeMillis()
                for (e in sent) {
                    val id = e.optString("localId")
                    val job = jobsById[e.optString("jobId")]
                    val status = job?.optString("status")?.trim()?.lowercase().orEmpty()
                    when {
                        job != null && status in DONE_WORDS -> {
                            val answer = job.optJSONObject("result")?.optString("answer").orEmpty()
                            if (answer.isNotEmpty()) {
                                update(context, id, "ANSWERED", JSONObject().put("answer", answer.take(4000)))
                            } else {
                                update(context, id, "FAILED",
                                    JSONObject().put("reason", "the hub job finished without an answer"))
                            }
                        }
                        job != null && status in FAILED_WORDS ->
                            update(context, id, "FAILED", JSONObject().put("reason",
                                job.optJSONObject("result")?.optString("reason")?.takeIf { it.isNotEmpty() }
                                    ?: "the hub job failed"))
                        now - e.optLong("enqueuedAtMs") > SENT_TTL_MS ->
                            update(context, id, "FAILED",
                                JSONObject().put("reason", "no answer came through the hub in 24 hours"))
                    }
                }
            }
            // 3) surface the oldest ANSWERED exactly once: the
            // DELIVERED line is written BEFORE the face sees it, so
            // a process death loses the utterance, never duplicates
            // it (at-most-once speech, at-least-once record).
            val answered = fold(context).values.filter { it.optString("state") == "ANSWERED" }
                .sortedBy { it.optLong("enqueuedAtMs") }
            val oldest = answered.firstOrNull() ?: return
            val id = oldest.optString("localId")
            update(context, id, "DELIVERED")
            val labelled = "Muse, through the hub: " + oldest.optString("answer")
            EventOutbox.record(context, "DEEP_ANSWER", JSONObject()
                .put("localId", id).put("jobId", oldest.optString("jobId"))
                .put("answer", oldest.optString("answer").take(300)))
            BeingState.pendingDeep = labelled
            BeingState.changed()
        } catch (e: Exception) {
            // the queue must never take a caller down with it
        } finally {
            pumping.set(false)
        }
    }
}
