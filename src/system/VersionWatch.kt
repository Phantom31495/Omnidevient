package com.zachery.omnidevient.system

import android.content.Context
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import java.io.File

/**
 * Fold-in (Ziggster Assist → Omnidevient): version snapshots + diff.
 *
 * Ziggster Assist's snapshot sense recorded installed package
 * versions and diffed them across runs, so an app changing under
 * the operator was a noticed event, not a surprise. Here the same
 * sense lives in the system layer: a snapshot writes
 * pkg→versionCode for every installed package; a diff reports
 * added / removed / changed, lands a VERSION_DIFF event in the
 * outbox, and persists as probe evidence.
 */
object VersionWatch {

    fun snapshotMap(context: Context): Map<String, Long> {
        val pm = context.packageManager
        val out = mutableMapOf<String, Long>()
        try {
            for (pi in pm.getInstalledPackages(0)) {
                out[pi.packageName] = pi.longVersionCode
            }
        } catch (e: Exception) { }
        return out
    }

    data class Diff(val added: List<String>, val removed: List<String>, val changed: List<String>) {
        fun isEmpty(): Boolean = added.isEmpty() && removed.isEmpty() && changed.isEmpty()
        fun toJson(): JSONObject = JSONObject()
            .put("added", org.json.JSONArray(added))
            .put("removed", org.json.JSONArray(removed))
            .put("changed", org.json.JSONArray(changed))
    }

    /** Pure diff — exercised directly by the probe with synthetic maps. */
    fun diff(old: Map<String, Long>, new: Map<String, Long>): Diff {
        val added = (new.keys - old.keys).sorted()
        val removed = (old.keys - new.keys).sorted()
        val changed = old.keys.intersect(new.keys)
            .filter { old[it] != new[it] }
            .map { "$it ${old[it]} -> ${new[it]}" }
            .sorted()
        return Diff(added, removed, changed)
    }

    private fun snapshotFile(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "probe").apply { mkdirs() }
        return File(dir, "version-snapshot.json")
    }

    private fun readStored(context: Context): Map<String, Long>? = try {
        val f = snapshotFile(context)
        if (!f.isFile) null else {
            val obj = JSONObject(f.readText())
            val map = mutableMapOf<String, Long>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                map[k] = obj.optLong(k)
            }
            map
        }
    } catch (e: Exception) { null }

    private fun store(context: Context, map: Map<String, Long>) {
        val obj = JSONObject()
        for ((k, v) in map) obj.put(k, v)
        snapshotFile(context).writeText(obj.toString())
    }

    /** Take a snapshot; diff against the stored one; record any change. Returns the diff + counts. */
    fun run(context: Context): JSONObject {
        val now = snapshotMap(context)
        val prev = readStored(context)
        val d = if (prev == null) Diff(emptyList(), emptyList(), emptyList()) else diff(prev, now)
        store(context, now)
        if (prev != null && !d.isEmpty()) {
            EventOutbox.record(context, "VERSION_DIFF", d.toJson())
        }
        return JSONObject()
            .put("packages", now.size)
            .put("hadBaseline", prev != null)
            .put("diff", d.toJson())
    }

    fun runProbe(context: Context): String {
        // 1) The pure diff, proven on synthetic maps.
        val synthetic = diff(
            mapOf("a" to 1L, "b" to 2L, "c" to 3L),
            mapOf("a" to 1L, "b" to 5L, "d" to 1L)
        )
        val syntheticOk = synthetic.added == listOf("d") &&
            synthetic.removed == listOf("c") &&
            synthetic.changed == listOf("b 2 -> 5")
        // 2) The real sense: snapshot now, then again — the second
        // run must diff empty against the first.
        val first = run(context)
        val second = run(context)
        val secondDiff = second.getJSONObject("diff")
        val stableOk = secondDiff.getJSONArray("added").length() == 0 &&
            secondDiff.getJSONArray("removed").length() == 0 &&
            secondDiff.getJSONArray("changed").length() == 0
        val out = JSONObject()
            .put("organ", "VERSION_WATCH")
            .put("syntheticDiffOk", syntheticOk)
            .put("synthetic", synthetic.toJson())
            .put("firstRun", first)
            .put("secondRunStable", stableOk)
            .put("allOk", syntheticOk && stableOk && first.optInt("packages") > 50)
        val json = out.toString()
        ProbeSink.write(context, "version-watch", json)
        return json
    }
}
