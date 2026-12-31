package com.zachery.omnidevient.board

import android.content.Context
import android.util.Log
import com.zachery.omnidevient.hub.HubClient
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The Background Work Command Center's model (Day 2 organ).
 *
 * The hub's job board is the one source of truth: jobs are read
 * from GET /jobs exactly as the hub reports them, and every row on
 * the face carries the job's true status string verbatim. The four
 * groups are a filing of those true strings, never a rewrite:
 *
 *   needs-input — needs_input, needs-input, awaiting_input,
 *                 input_needed
 *   working     — queued, running, working, in_progress,
 *                 in-progress, started, pending, active
 *   done        — done, complete, completed, success, succeeded,
 *                 finished, ok
 *   failed      — failed, failure, error, errored, crashed
 *
 * A status outside that vocabulary is NOT filed under a group it
 * does not belong to: it lands in OTHER and the face shows it under
 * its own word, so nothing is hidden and nothing is invented.
 *
 * The board only reads. It never creates, updates, or acts on a
 * job, and it sends nothing.
 */
data class BoardJob(
    val id: String,
    val title: String,
    val service: String,
    val status: String,
    val progress: Int,
    val result: String?,
    val nodeId: String,
    /** The job's payload, flattened to readable "key: value" lines. */
    val detailLines: List<String>
)

enum class BoardGroup { NEEDS_INPUT, WORKING, DONE, FAILED, OTHER }

object JobBoard {

    private const val TAG = "Omnidevient/Board"
    private const val MIN_REFRESH_MS = 8_000L

    @Volatile var jobs: List<BoardJob> = emptyList()
        private set

    /** Epoch ms of the last successful read; 0 = never read yet. */
    @Volatile var lastReadMs: Long = 0L
        private set

    /** Plain reason the last read failed, or null when it succeeded. */
    @Volatile var lastReadProblem: String? = null
        private set

    @Volatile var readInFlight: Boolean = false
        private set

    private var lastAttemptMs: Long = 0L
    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    private fun changed() {
        for (l in listeners) {
            try { l() } catch (e: Exception) { /* a broken listener never breaks the board */ }
        }
    }

    fun groupOf(status: String): BoardGroup = when (status.trim().lowercase()) {
        "needs_input", "needs-input", "awaiting_input", "input_needed" -> BoardGroup.NEEDS_INPUT
        "queued", "running", "working", "in_progress", "in-progress",
        "started", "pending", "active" -> BoardGroup.WORKING
        "done", "complete", "completed", "success", "succeeded",
        "finished", "ok" -> BoardGroup.DONE
        "failed", "failure", "error", "errored", "crashed" -> BoardGroup.FAILED
        else -> BoardGroup.OTHER
    }

    fun grouped(): Map<BoardGroup, List<BoardJob>> = jobs.groupBy { groupOf(it.status) }

    /**
     * Read the hub's job board once. Throttled and single-flight:
     * a call inside the minimum interval or while a read is running
     * is a no-op, so the face can ask freely on every tick.
     */
    fun refresh(context: Context) {
        val now = System.currentTimeMillis()
        if (readInFlight || now - lastAttemptMs < MIN_REFRESH_MS) return
        readInFlight = true
        lastAttemptMs = now
        HubClient.fetchJobs { body, code ->
            try {
                when {
                    body != null -> {
                        jobs = parse(body)
                        lastReadMs = System.currentTimeMillis()
                        lastReadProblem = null
                    }
                    code == -3 -> lastReadProblem =
                        "The hub secret has not been provisioned, so the board cannot read the hub yet."
                    code == 401 -> lastReadProblem =
                        "The hub refused this being's secret, so the board cannot read it."
                    else -> lastReadProblem =
                        "The hub could not be reached just now, so this is the last read the board has."
                }
            } catch (e: Exception) {
                Log.w(TAG, "job board parse failed", e)
                lastReadProblem = "The hub's answer could not be read as a job board."
            } finally {
                readInFlight = false
                changed()
            }
        }
    }

    private fun parse(body: String): List<BoardJob> {
        val root = JSONObject(body)
        val arr = root.optJSONArray("jobs") ?: return emptyList()
        val out = ArrayList<BoardJob>(arr.length())
        for (i in 0 until arr.length()) {
            val j = arr.optJSONObject(i) ?: continue
            val payload = j.optJSONObject("payload")
            val lines = mutableListOf<String>()
            if (payload != null) {
                val keys = payload.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    lines.add("$k: ${payload.opt(k)}")
                }
            }
            out.add(
                BoardJob(
                    id = j.optString("job_id", ""),
                    title = j.optString("title", ""),
                    service = j.optString("service", "misc"),
                    status = j.optString("status", ""),
                    progress = j.optInt("progress", 0),
                    result = if (j.isNull("result")) null else j.optString("result"),
                    nodeId = j.optString("node_id", ""),
                    detailLines = lines
                )
            )
        }
        return out
    }
}
