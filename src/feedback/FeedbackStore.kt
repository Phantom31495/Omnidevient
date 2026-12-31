package com.zachery.omnidevient.feedback

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * Feedback while testing (Zachary's order, 2026-11-29; built v2.1.0
 * from STUDY-DATABASE-COMPONENTS-2026-11-30 §7): the in-app half of
 * the feedback loop. Deliberately the EventOutbox pattern — the
 * app's proven data shape — not a new store: append-only JSONL in
 * the app's external files dir (feedback/feedback.jsonl), one JSON
 * object per entry {part, kind, rating, words, atMs}, appends
 * serialized on a single background executor, capped by line count.
 *
 * Local only: no network send, no new permissions. The face copies
 * the whole list to the clipboard so Zachary can hand it to the
 * Omni chat, where "feedback done" turns it into updates.
 * Reads skip torn lines (a crash mid-append must not lose the rest).
 */
object FeedbackStore {

    val PARTS = listOf(
        "Voice", "Accessibility engine", "System manager", "Face / UI",
        "Shutoff", "Broker / privilege", "Hub link"
    )
    val KINDS = listOf("Works well", "Problem", "Idea", "Change I want")
    val RATINGS = listOf("Works well", "Okay", "Problem", "Not tested yet")

    private const val MAX_LINES = 500

    private fun file(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "feedback").apply { mkdirs() }
        return File(dir, "feedback.jsonl")
    }

    /** Append one entry synchronously (call off the main thread). */
    fun add(context: Context, part: String, kind: String, rating: String, words: String): Boolean = try {
        val line = JSONObject()
            .put("part", part)
            .put("kind", kind)
            .put("rating", rating)
            .put("words", words)
            .put("atMs", System.currentTimeMillis())
            .toString()
        val f = file(context)
        f.appendText(line + "\n")
        val lines = f.readLines()
        if (lines.size > MAX_LINES) {
            f.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
        }
        // Learning memory W-10: a "Change I want" entry is a
        // correction in everything but name — mirror it as an
        // ADVISORY correction (never suppresses until he confirms
        // it on the face).
        if (kind == "Change I want") {
            try {
                com.zachery.omnidevient.core.LearnedStore.recordCorrection(
                    context, "phrase", part, part, "", words, "FEEDBACK", verified = false)
            } catch (e: Exception) { }
        }
        true
    } catch (e: Exception) { false }

    /** All entries, torn lines skipped. Call off the main thread. */
    fun entries(context: Context): List<JSONObject> = try {
        val f = file(context)
        if (!f.isFile) emptyList() else f.readLines().mapNotNull { line ->
            try { JSONObject(line) } catch (e: Exception) { null }
        }
    } catch (e: Exception) { emptyList() }

    fun count(context: Context): Int = entries(context).size

    /** The whole list as plain text, for Copy all → the Omni chat. */
    fun renderAll(context: Context): String {
        val list = entries(context)
        if (list.isEmpty()) return "No feedback recorded yet."
        val sb = StringBuilder("Omnidevient feedback (${list.size} entries)\n")
        for (e in list) {
            sb.append("- [").append(e.optString("part")).append("] ")
                .append(e.optString("kind")).append(" · ").append(e.optString("rating"))
            val w = e.optString("words")
            if (w.isNotEmpty()) sb.append(" — ").append(w)
            sb.append("\n")
        }
        return sb.toString()
    }
}
