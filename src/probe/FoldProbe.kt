package com.zachery.omnidevient.probe

import android.content.Context
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.system.VersionWatch
import com.zachery.omnidevient.voice.SpeakBack
import org.json.JSONArray
import org.json.JSONObject

/**
 * D — THE FOLD-IN PROOF (Dream State workstream D).
 *
 * Runs the three Ziggster Assist capabilities re-implemented as
 * native Omnidevient modules for this build — the event outbox,
 * version snapshots+diff, and speak-back — and writes one verdict
 * document. The full fold-in ledger (every inventoried function →
 * its Omni module → its proof) lives in DREAM-STATE-REPORT.md;
 * this probe is the device evidence for the newly folded rows.
 */
object FoldProbe {

    fun run(context: Context) {
        val parts = JSONArray()

        // 1) Event outbox: record a marker, then read it back from disk.
        val marker = "fold-probe-${System.currentTimeMillis()}"
        EventOutbox.record(context, "FOLD_PROBE", JSONObject().put("marker", marker))
        // The outbox writes on its own executor; give it a moment,
        // then require the marker in the on-disk tail.
        var found = false
        var tries = 0
        while (tries < 20 && !found) {
            try { Thread.sleep(250) } catch (e: InterruptedException) { }
            found = EventOutbox.tail(context, 50).any { it.contains(marker) }
            tries++
        }
        parts.put(JSONObject().put("module", "EventOutbox")
            .put("ok", found)
            .put("detail", "marker ${if (found) "read back from events.jsonl" else "NOT found in outbox tail"}; totalLines=${EventOutbox.count(context)}"))

        // 2) Version watch: synthetic diff + live double-snapshot stability.
        val vw = JSONObject(VersionWatch.runProbe(context))
        parts.put(JSONObject().put("module", "VersionWatch")
            .put("ok", vw.optBoolean("allOk"))
            .put("detail", "packages=${vw.optJSONObject("firstRun")?.optInt("packages")}; syntheticOk=${vw.optBoolean("syntheticDiffOk")}; stable=${vw.optBoolean("secondRunStable")}"))

        // 3) Speak-back: one short utterance, proven by onDone.
        val sb = JSONObject(SpeakBack.runProbe(context))
        parts.put(JSONObject().put("module", "SpeakBack")
            .put("ok", sb.optBoolean("allOk"))
            .put("detail", sb.optJSONObject("result")?.optString("detail") ?: ""))

        val out = JSONObject()
            .put("organ", "FOLD_IN")
            .put("parts", parts)
            .put("allOk", (0 until parts.length()).all { parts.getJSONObject(it).optBoolean("ok") })
        ProbeSink.write(context, "fold-in", out.toString())
    }
}
