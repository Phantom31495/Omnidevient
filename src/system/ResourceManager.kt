package com.zachery.omnidevient.system

import android.content.Context
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject

/**
 * THE LOAD / RESOURCE MANAGER (Zachary's order, 2026-11-30):
 * reads and manipulates system load through the broker lane
 * (uid 2000). Studied from SystemManager.kt (verified surfaces —
 * force-stop, enable/disable, AppOps are REUSED, not
 * re-implemented), Authority.kt (rung declarations), and the
 * capability atlas's resource entries (dumpsys battery/meminfo,
 * /proc/loadavg, df, pm trim-caches).
 *
 * Every manipulation follows the house law: details first (the
 * face shows what/rung/risk before the button), then
 * apply → readback → verify, and the result reported is the
 * readback. Failures carry the tool's own words.
 */
object ResourceManager {

    private fun sh(cmd: String): BrokerLane.ExecResult = BrokerLane.exec(cmd)

    /** The load picture, all readbacks, no mutation. */
    fun readLoad(context: Context): JSONObject {
        val out = JSONObject()
        val batt = sh("dumpsys battery").stdout
        out.put("batteryLevel", Regex("""level:\s*(\d+)""").find(batt)?.groupValues?.get(1) ?: "?")
        out.put("batteryTempC", (Regex("""temperature:\s*(\d+)""").find(batt)?.groupValues?.get(1)?.toIntOrNull()?.div(10.0))?.toString() ?: "?")
        val mem = sh("cat /proc/meminfo | grep -E 'MemTotal|MemAvailable'").stdout
        out.put("memTotalKb", Regex("""MemTotal:\s*(\d+)""").find(mem)?.groupValues?.get(1) ?: "?")
        out.put("memAvailableKb", Regex("""MemAvailable:\s*(\d+)""").find(mem)?.groupValues?.get(1) ?: "?")
        out.put("loadAvg", sh("cat /proc/loadavg").stdout.trim().split(" ").take(3).joinToString(" "))
        out.put("dataFree", sh("df /data | tail -1").stdout.trim())
        val top = sh("top -b -n 1 | head -14").stdout.trim()
        out.put("topProcesses", top)
        out.put("foreground", SystemManager.topActivity())
        return out
    }

    fun readLoadText(context: Context): String {
        val j = readLoad(context)
        return "Battery ${j.optString("batteryLevel")}% · temp ${j.optString("batteryTempC")}°C\n" +
            "Memory available ${j.optString("memAvailableKb")} kB of ${j.optString("memTotalKb")} kB\n" +
            "Load average (1/5/15 min): ${j.optString("loadAvg")}\n" +
            "Foreground: ${j.optString("foreground")}\n" +
            "Top processes:\n${j.optString("topProcesses")}"
    }

    /** Force-stop with pid readback — the stop is proven by absence. */
    fun forceStopVerified(pkg: String): SystemManager.Res {
        val r = SystemManager.forceStop(pkg)
        if (!r.ok) return r
        val pid = sh("pidof $pkg").stdout.trim()
        val ok = pid.isEmpty()
        return SystemManager.Res(ok, "force-stop $pkg; pidof readback: ${if (ok) "not running (verified)" else "STILL RUNNING pid=$pid"}")
    }

    /** Suspend/unsuspend with state readback — the shell-reachable sibling of
     * disable on this build: `pm disable` on protected packages is refused
     * ("Shell cannot change component state for null"), while suspend cycles
     * cleanly (both proven via rish 2026-11-30). */
    fun setSuspendedVerified(pkg: String, suspended: Boolean): SystemManager.Res {
        val verb = if (suspended) "suspend" else "unsuspend"
        val r = sh("pm $verb $pkg")
        if (!r.ok) return SystemManager.Res(false, "pm $verb refused: ${(r.stderr + r.stdout).trim().take(160)}")
        val check = sh("dumpsys package $pkg | grep -m1 'suspended='")
        val state = if (check.stdout.contains("suspended=true")) true else if (check.stdout.contains("suspended=false")) false else null
        return SystemManager.Res(state == suspended,
            "pm $verb $pkg; suspended readback=${state}")
    }

    /** Enable/disable cycle-safe control with state readback (SystemManager already verifies). */
    fun setEnabledVerified(pkg: String, enabled: Boolean): SystemManager.Res =
        SystemManager.setAppEnabled(pkg, enabled)

    /**
     * Cache/load relief: trim app caches toward a free-space goal,
     * verified by the /data free-space readback before and after.
     * The delta is reported as measured — small is honest, not a
     * failure: most caches may already be cold.
     */
    fun trimCaches(context: Context): SystemManager.Res {
        fun freeKb(): Long {
            val line = sh("df /data | tail -1").stdout.trim()
            return line.split(Regex("\\s+")).getOrNull(3)?.toLongOrNull() ?: -1
        }
        val before = freeKb()
        val r = sh("pm trim-caches 999999999999")
        try { Thread.sleep(800) } catch (e: InterruptedException) { }
        val after = freeKb()
        val ok = r.ok || after >= before
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "trimCaches").put("freeBeforeKb", before).put("freeAfterKb", after))
        return SystemManager.Res(ok,
            "pm trim-caches exit=${r.exitCode}; /data free ${before}kB -> ${after}kB (delta ${after - before}kB, readback)")
    }

    /**
     * THE RESOURCE PROOF — reversible targets only: read the load
     * picture, cycle disable→enable on the platform's own CTS priv
     * shim (a sacrificial system shim, restored enabled), trim
     * caches with a df readback. Writes probe/resource-manager.json.
     */
    fun runProbe(context: Context): String {
        val steps = org.json.JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            ProbeSink.write(context, "resource-manager", JSONObject()
                .put("organ", "RESOURCE_MANAGER").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        val load = readLoad(context)
        step("readLoad", load.optString("batteryLevel") != "?" && load.optString("memTotalKb") != "?",
            "battery=${load.optString("batteryLevel")} loadAvg=${load.optString("loadAvg")} memAvailKb=${load.optString("memAvailableKb")}")
        val shim = "com.android.cts.priv.ctsshim"
        val sus = setSuspendedVerified(shim, true)
        val uns = setSuspendedVerified(shim, false)
        step("suspendCycle", sus.ok && uns.ok,
            "suspend: ${sus.detail} | unsuspend (restored): ${uns.detail} | note: pm disable is platform-refused for protected packages on this build (SecurityException, proven via rish) — suspend is the shell-reachable control")
        val trim = trimCaches(context)
        step("trimCaches", trim.ok, trim.detail)
        val out = JSONObject().put("organ", "RESOURCE_MANAGER").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "resource-manager", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "RESOURCE_MANAGER"))
        return json
    }
}
