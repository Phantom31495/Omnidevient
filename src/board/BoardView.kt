package com.zachery.omnidevient.board

import android.app.Activity
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.Palette
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * The board's face: four groups — Needs input, Working, Done,
 * Failed — each listing the real jobs the hub reports in that
 * state, with the job's true status word on every row. Groups with
 * no jobs say so plainly; nothing is padded and nothing is hidden.
 *
 * A job that needs input carries one control: "See what this job
 * needs", which opens the job's own record (its payload and
 * result, verbatim) right under the row. That is a reading, not an
 * action — the board never acts on a job and never sends anything.
 * The only other control refreshes the read.
 */
object BoardView {

    private val GROUP_TITLES = listOf(
        BoardGroup.NEEDS_INPUT to "Needs input",
        BoardGroup.WORKING to "Working",
        BoardGroup.DONE to "Done",
        BoardGroup.FAILED to "Failed",
        BoardGroup.OTHER to "Other states — as the hub reports them"
    )

    private val EMPTY_LINES = mapOf(
        BoardGroup.NEEDS_INPUT to "No jobs are waiting on you.",
        BoardGroup.WORKING to "Nothing is working right now.",
        BoardGroup.DONE to "No finished jobs on the board.",
        BoardGroup.FAILED to "No failed jobs on the board.",
        BoardGroup.OTHER to "No jobs in other states."
    )

    fun render(act: Activity, body: LinearLayout, palette: Palette) {
        body.removeAllViews()
        body.addView(head(act, palette, "Background work — every job on one board"))
        body.addView(text(act, palette, readLine()))
        val problem = JobBoard.lastReadProblem
        if (problem != null && JobBoard.lastReadMs != 0L) {
            body.addView(text(act, palette, problem))
        }
        val refresh = Button(act).apply {
            text = "Refresh the jobs board"
            minHeight = dp(act, 52)
            setOnClickListener { JobBoard.refresh(act) }
        }
        body.addView(refresh)

        val groups = JobBoard.grouped()
        for ((group, title) in GROUP_TITLES) {
            val rows = groups[group].orEmpty()
            if (group == BoardGroup.OTHER && rows.isEmpty()) continue
            body.addView(head(act, palette, "$title (${rows.size})"))
            if (rows.isEmpty()) {
                body.addView(muted(act, palette, EMPTY_LINES.getValue(group)))
            }
            for (job in rows) {
                // Each job is a glass card (v2.8.0); the row words
                // are plain — the service name and the node id are
                // metadata and stay in the job's own record, one
                // tap down on the jobs that ask for input.
                body.addView(text(act, palette, jobLine(job)).apply {
                    background = Glass.panel(act, palette, Glass.RADIUS_CARD, alpha = palette.raisedAlpha)
                    setPadding(dp(act, 12), dp(act, 10), dp(act, 12), dp(act, 10))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(0, dp(act, 4), 0, dp(act, 4)) }
                })
                if (group == BoardGroup.NEEDS_INPUT) {
                    body.addView(needsOpener(act, palette, job))
                }
            }
        }
        Glass.glassify(body, palette)
    }

    private fun readLine(): String {
        val last = JobBoard.lastReadMs
        return when {
            JobBoard.readInFlight && last == 0L -> "Reading the hub's job board…"
            last == 0L && JobBoard.lastReadProblem != null -> JobBoard.lastReadProblem!!
            last == 0L -> "The board has not read the hub yet."
            JobBoard.readInFlight -> "Refreshing… showing the read from ${clock(last)}."
            else -> "Updated ${clock(last)} · ${JobBoard.jobs.size} jobs on the board."
        }
    }

    private fun jobLine(job: BoardJob): String {
        val name = job.title.ifBlank { "(untitled job)" }
        val pct = if (job.progress > 0) " · ${job.progress}%" else ""
        return "$name\n  ${job.status}$pct"
    }

    /** The one control a needs-input job carries: open its record. */
    private fun needsOpener(act: Activity, palette: Palette, job: BoardJob): View {
        val wrap = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        val detail = text(act, palette, detailText(job))
        detail.visibility = View.GONE
        val btn = Button(act).apply {
            text = "See what this job needs"
            minHeight = dp(act, 52)
            setOnClickListener {
                detail.visibility = if (detail.visibility == View.VISIBLE) View.GONE else View.VISIBLE
            }
        }
        wrap.addView(btn)
        wrap.addView(detail)
        return wrap
    }

    private fun detailText(job: BoardJob): String {
        val sb = StringBuilder()
        sb.append("Job ${job.id}\n")
        sb.append("Status: ${job.status}\n")
        if (job.detailLines.isEmpty()) {
            sb.append("What it needs: the job's record names no specific input — its payload is empty.")
        } else {
            sb.append("What it needs, from the job's own record:\n")
            for (line in job.detailLines) sb.append("  $line\n")
        }
        val r = job.result
        if (!r.isNullOrBlank()) sb.append("Result so far: $r")
        return sb.toString().trimEnd()
    }

    private fun clock(ms: Long): String =
        SimpleDateFormat("HH:mm", Locale.US).format(Date(ms))

    private fun head(act: Activity, palette: Palette, s: String): TextView = TextView(act).apply {
        text = s
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text)
        setPadding(0, dp(act, 14), 0, dp(act, 4))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        )
    }

    private fun text(act: Activity, palette: Palette, s: String): TextView = TextView(act).apply {
        text = s
        textSize = 14f
        setTextColor(palette.text)
        setPadding(0, dp(act, 2), 0, dp(act, 2))
    }

    private fun muted(act: Activity, palette: Palette, s: String): TextView = TextView(act).apply {
        text = s
        textSize = 14f
        setTextColor(palette.muted)
        setPadding(0, dp(act, 2), 0, dp(act, 2))
    }

    private fun dp(act: Activity, v: Int): Int = (v * act.resources.displayMetrics.density).toInt()
}
