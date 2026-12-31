package com.zachery.omnidevient.sense

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * SENSE RADIAL — on-device store (Zachary's order, 2026-12-02):
 * the floating presence button expanded into a concentric radial
 * command surface. Everything the radial knows lives HERE, on the
 * phone, in the app's own data layer — JSON/JSONL, no SQL, by
 * design (the house law every other store follows):
 *
 * - config (sense/config.json): enabled, size, opacity, which
 *   rings show, base-button spot — written by the Forge with
 *   apply → readback, read by the overlay at attach time.
 * - usage (sense/usage.json): per-action fire counts, learned
 *   ON-DEVICE ONLY from real radial fires. Orders the middle
 *   ring. Erasable from the Forge (eraseUsage) — his usage is
 *   his to wipe.
 * - macros (sense/macros.json): named macros he records; steps
 *   are plain JSON acts (launch / tapText / input / chain /
 *   shell / wait). Shell steps are ask-first class.
 * - scripts (sense/scripts.json): named scripts for the script
 *   runner (shell / termux / python), editable in Omni's editor.
 *
 * A broken store never takes a caller down: reads degrade to
 * defaults/empty, writes report their readback honestly.
 */
object SenseStore {

    data class Config(
        val enabled: Boolean = false, // REMOVED 2026-12-23: floating Sense pill off by default
        val sizeDp: Int = 56,
        val opacity: Float = 0.92f,
        val showInner: Boolean = true,
        val showMiddle: Boolean = true,
        val showOuter: Boolean = true,
        val posX: Int = -1,
        val posY: Int = -1,
        val edge: String = "right"
    )

    private fun dir(context: Context): File =
        File(context.getExternalFilesDir(null), "sense").apply { mkdirs() }

    private fun readJson(context: Context, name: String): JSONObject = try {
        val f = File(dir(context), name)
        if (f.isFile) JSONObject(f.readText()) else JSONObject()
    } catch (e: Exception) { JSONObject() }

    private fun writeJson(context: Context, name: String, j: JSONObject): Boolean = try {
        File(dir(context), name).writeText(j.toString())
        true
    } catch (e: Exception) { false }

    // ---------------- config ----------------

    fun config(context: Context): Config {
        val j = readJson(context, "config.json")
        return Config(
            enabled = j.optBoolean("enabled", false),
            sizeDp = j.optInt("sizeDp", 56).coerceIn(40, 96),
            opacity = j.optDouble("opacity", 0.92).toFloat().coerceIn(0.3f, 1f),
            showInner = j.optBoolean("showInner", true),
            showMiddle = j.optBoolean("showMiddle", true),
            showOuter = j.optBoolean("showOuter", true),
            posX = j.optInt("posX", -1),
            posY = j.optInt("posY", -1),
            edge = j.optString("edge", "right")
        )
    }

    /** Apply → readback: returns the config as re-read from disk. */
    fun setConfig(context: Context, c: Config): Config {
        val j = JSONObject()
            .put("enabled", c.enabled).put("sizeDp", c.sizeDp)
            .put("opacity", c.opacity.toDouble())
            .put("showInner", c.showInner).put("showMiddle", c.showMiddle)
            .put("showOuter", c.showOuter)
            .put("posX", c.posX).put("posY", c.posY).put("edge", c.edge)
        writeJson(context, "config.json", j)
        return config(context)
    }

    fun saveSpot(context: Context, x: Int, y: Int, edge: String) {
        val c = config(context)
        setConfig(context, c.copy(posX = x, posY = y, edge = edge))
    }

    // ---------------- usage learning (on-device only) ----------------

    fun recordUse(context: Context, actionId: String) {
        synchronized(this) {
            val j = readJson(context, "usage.json")
            j.put(actionId, j.optInt(actionId, 0) + 1)
            writeJson(context, "usage.json", j)
        }
    }

    fun usage(context: Context): Map<String, Int> {
        val j = readJson(context, "usage.json")
        val out = mutableMapOf<String, Int>()
        val keys = j.keys()
        while (keys.hasNext()) { val k = keys.next(); out[k] = j.optInt(k, 0) }
        return out
    }

    /** Most-used first; ties broken by id so the order is stable. */
    fun usageOrder(context: Context): List<String> =
        usage(context).entries.sortedWith(
            compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }
        ).map { it.key }

    fun eraseUsage(context: Context): Boolean =
        writeJson(context, "usage.json", JSONObject())

    // ---------------- macros ----------------

    data class Macro(val name: String, val steps: JSONArray)

    fun macros(context: Context): List<Macro> {
        val arr = readJson(context, "macros.json").optJSONArray("macros") ?: JSONArray()
        val out = mutableListOf<Macro>()
        for (i in 0 until arr.length()) {
            val m = arr.optJSONObject(i) ?: continue
            out.add(Macro(m.optString("name"), m.optJSONArray("steps") ?: JSONArray()))
        }
        return out
    }

    fun saveMacro(context: Context, name: String, steps: JSONArray): Boolean {
        val list = macros(context).filter { it.name != name } + Macro(name, steps)
        val arr = JSONArray()
        for (m in list) arr.put(JSONObject().put("name", m.name).put("steps", m.steps))
        return writeJson(context, "macros.json", JSONObject().put("macros", arr))
    }

    fun macro(context: Context, name: String): Macro? =
        macros(context).firstOrNull { it.name == name }

    // ---------------- scripts ----------------

    data class Script(val name: String, val kind: String, val body: String)

    fun scripts(context: Context): List<Script> {
        val arr = readJson(context, "scripts.json").optJSONArray("scripts") ?: JSONArray()
        val out = mutableListOf<Script>()
        for (i in 0 until arr.length()) {
            val s = arr.optJSONObject(i) ?: continue
            out.add(Script(s.optString("name"), s.optString("kind", "shell"), s.optString("body")))
        }
        return out
    }

    fun saveScript(context: Context, name: String, kind: String, body: String): Boolean {
        val list = scripts(context).filter { it.name != name } + Script(name, kind, body)
        val arr = JSONArray()
        for (s in list) arr.put(JSONObject().put("name", s.name).put("kind", s.kind).put("body", s.body))
        return writeJson(context, "scripts.json", JSONObject().put("scripts", arr))
    }

    fun script(context: Context, name: String): Script? =
        scripts(context).firstOrNull { it.name == name }
}
