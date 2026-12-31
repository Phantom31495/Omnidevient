package com.zachery.omnidevient.probe

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * THE SELF-VERIFICATION HARNESS (Zachary's gap order,
 * 2026-11-30): the whole proof suite as one repeatable run —
 * the same probes, in the protocol's order, with each verdict
 * read back from its own evidence file (never from the dispatch).
 * Run after every build; a red row names exactly what decayed.
 * The VM-side twin is tools/run-all-probes.sh.
 *
 * Remove-the-Fix discipline: the suite includes the regression
 * probes (E2/DOOR/DASH/POWERS) beside the Dream proofs, so a
 * fix that breaks an older organ shows up in the same run.
 */
object Suite {

    private val RUNS: List<Pair<String, String>> = listOf(
        "E2" to "e2.json",
        "DOOR" to "door.json",
        "DASH" to "dash.json",
        "POWERS" to "powers.json",
        "A11Y" to "a11y-engine.json",
        "XAPP" to "cross-app.json",
        "FOLD" to "fold-in.json",
        "RESOURCE" to "resource-manager.json",
        "VOICEACT" to "voice-actions.json",
        "CALL" to "call.json",
        "CONVO" to "convo.json",
        "HEALTH" to "lane-health.json",
        "FORGE" to "forge.json",
        "CHAINS" to "chains.json",
        "SENSE" to "sense.json",
        "BRAIN" to "brain.json",
        "SPLITBRAIN" to "splitbrain.json",
        "CROWN" to "crown.json",
        "CODELIB" to "codelib.json",
        // SYSTEM is LAST: its silent self-install step restarts this process.
        // suite.json is rewritten after EVERY row, so the record survives it.
        "SYSTEM" to "system-manager.json"
    )

    private fun actionOf(name: String): String = "com.zachery.omnidevient.probe.$name"

    private fun verdict(context: Context, fileName: String, sinceMs: Long): Pair<Boolean, String> {
        val f = File(context.getExternalFilesDir(null), "probe/$fileName")
        if (!f.isFile) return false to "no evidence file"
        if (f.lastModified() < sinceMs) return false to "evidence is STALE (predates this suite run)"
        return try {
            val j = JSONObject(f.readText())
            val ok = when {
                j.has("allOk") -> j.optBoolean("allOk")
                j.has("allCyclesOk") -> j.optBoolean("allCyclesOk")
                fileName == "e2.json" -> j.optBoolean("attachedGranted")
                fileName == "crown.json" -> true // status probe: reporting truthfully IS the pass
                fileName == "lane-health.json" -> j.optBoolean("allOk")
                else -> j.toString().contains("\"ok\":true")
            }
            ok to j.toString().take(160)
        } catch (e: Exception) {
            false to "evidence unreadable: ${e.message}"
        }
    }

    /** Run the full suite (call off the main thread). Writes probe/suite.json. */
    fun run(context: Context): String {
        val started = System.currentTimeMillis()
        val rows = org.json.JSONArray()
        fun writeSuite(complete: Boolean): String {
            val out = JSONObject().put("organ", "SUITE").put("rows", rows)
                .put("allOk", (0 until rows.length()).all { rows.getJSONObject(it).optBoolean("ok") })
                .put("complete", complete)
                .put("ranAtMs", started)
            val json = out.toString()
            ProbeSink.write(context, "suite", json)
            return json
        }
        for ((name, fileName) in RUNS) {
            try { ProbeDispatch.run(context, actionOf(name)) } catch (e: Exception) { }
            val (ok, detail) = verdict(context, fileName, started)
            rows.put(JSONObject().put("probe", name).put("ok", ok).put("detail", detail))
            writeSuite(false) // write-ahead: the record survives SYSTEM's process restart
        }
        return writeSuite(true)
    }
}
