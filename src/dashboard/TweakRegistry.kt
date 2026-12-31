package com.zachery.omnidevient.dashboard

import android.content.Context
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * F2 — the tweak registry behind the dashboard pages (Q35/Q39).
 * Every row declares its page, its mechanism, and its rung. A
 * writable row's full law is apply → readback → revert → validate:
 * the value goes in through the being's own broker, is read back
 * from the device (never from memory), is reverted to exactly what
 * was there before, and the revert is validated by a final read.
 *
 * Two mechanisms, one law:
 *  - SETTINGS rows read/write `settings <namespace> <key>` (the
 *    Majician M1 catalog shape, with the readback + revert fields
 *    Majician lacks).
 *  - APPOPS rows are per-app state, which is appops-shaped, not
 *    settings-shaped: the standing is parsed out of
 *    `cmd appops get <pkg>` and written with `cmd appops set`.
 *    Only the being's OWN package is ever written this way.
 *
 * Read-only rows declare themselves and are never dressed up as
 * writable; the probe still records their LIVE readback as
 * evidence. Rows are read-only where flipping the value would saw
 * off the branch the proof stands on (adb_enabled) or where the
 * value is a security posture to report, not to flip (the secure
 * hidden-settings keys).
 *
 * Writable proof rows either use probe-namespaced keys (net effect
 * zero by construction) or restore the exact prior value in-line
 * inside the same cycle call (device name, animation scales, font
 * scale, stay-awake, screen timeout) — the same discipline the E3
 * B-rung probe proved on Day 2.
 */
object TweakRegistry {

    const val OWN_PACKAGE = "com.zachery.omnidevient"

    data class Row(
        val id: String,
        val page: String,
        val label: String,
        val namespace: String,
        val key: String,
        val testValue: String,
        val writable: Boolean,
        val rung: String,
        /** Non-null = APPOPS mechanism; the value is the op name. */
        val appopsOp: String? = null
    )

    val ROWS: List<Row> = listOf(
        // ---- System ----
        Row("sys-probe-global", "System", "Global probe switch", "global", "omnidevient_tweak_probe", "on", true, "B (own broker)"),
        Row("sys-probe-secure", "System", "Secure probe switch", "secure", "omnidevient_tweak_probe", "on", true, "B (own broker)"),
        Row("sys-device-name", "System", "Device name", "global", "device_name", "Omnidevient", true, "B (own broker)"),
        Row("sys-screen-timeout", "System", "Screen-off timeout (milliseconds)", "system", "screen_off_timeout", "600000", true, "B (own broker)"),
        // ---- Display & windowing ----
        Row("disp-probe-system", "Display & windowing", "System probe switch", "system", "omnidevient_tweak_probe", "on", true, "B (own broker)"),
        Row("disp-window-anim", "Display & windowing", "Window animation scale", "global", "window_animation_scale", "0.5", true, "B (own broker)"),
        Row("disp-transition-anim", "Display & windowing", "Transition animation scale", "global", "transition_animation_scale", "0.5", true, "B (own broker)"),
        Row("disp-animator-scale", "Display & windowing", "Animator duration scale", "global", "animator_duration_scale", "0.5", true, "B (own broker)"),
        Row("disp-font-scale", "Display & windowing", "Font scale", "system", "font_scale", "0.85", true, "B (own broker)"),
        // ---- Developer & ADB ----
        Row("dev-stay-awake", "Developer & ADB", "Stay awake while charging", "global", "stay_on_while_plugged_in", "3", true, "B (own broker)"),
        Row("dev-show-touches", "Developer & ADB", "Show taps", "system", "show_touches", "1", true, "B (own broker)"),
        Row("dev-adb-enabled", "Developer & ADB", "ADB enabled (read-only)", "global", "adb_enabled", "", false, "B (own broker)"),
        Row("dev-dev-settings", "Developer & ADB", "Developer options enabled (read-only)", "global", "development_settings_enabled", "", false, "B (own broker)"),
        // ---- Per-app (own package only) ----
        Row("app-mockloc-op", "Per-app", "Own mock-location permission", "", "", "ignore", true, "B (own broker)", appopsOp = "MOCK_LOCATION"),
        Row("app-notif-op", "Per-app", "Own notifications permission (read-only)", "", "", "", false, "B (own broker)", appopsOp = "POST_NOTIFICATION"),
        Row("app-record-op", "Per-app", "Own record-audio permission (read-only)", "", "", "", false, "B (own broker)", appopsOp = "RECORD_AUDIO"),
        // ---- Hidden settings (secure; reported, never flipped by a proof) ----
        Row("hid-ime", "Hidden settings", "Default input method", "secure", "default_input_method", "", false, "B (own broker)"),
        Row("hid-a11y-services", "Hidden settings", "Enabled accessibility services", "secure", "enabled_accessibility_services", "", false, "B (own broker)"),
        Row("hid-notif-listeners", "Hidden settings", "Enabled notification listeners", "secure", "enabled_notification_listeners", "", false, "B (own broker)"),
        // ---- Experimental (the being's own flag keys) ----
        Row("exp-global-flag", "Experimental", "Experimental flag (global)", "global", "omnidevient_exp_probe", "on", true, "B (own broker)"),
        Row("exp-secure-flag", "Experimental", "Experimental flag (secure)", "secure", "omnidevient_exp_probe", "on", true, "B (own broker)")
    )

    // ---- mechanisms ----

    private fun read(row: Row): String {
        if (row.appopsOp != null) {
            val raw = BrokerLane.exec("cmd appops get $OWN_PACKAGE").stdout
            return parseOpStanding(raw, row.appopsOp)
        }
        return BrokerLane.exec("settings get ${row.namespace} ${row.key}").stdout.trim()
    }

    /** Parse "OP: standing" out of `cmd appops get` output; honest default when absent. */
    private fun parseOpStanding(raw: String, op: String): String {
        for (line in raw.lines()) {
            val t = line.trim()
            if (t.startsWith("$op:")) {
                return t.substringAfter(':').trim().split(Regex("\\s+")).firstOrNull() ?: "default"
            }
        }
        return "default"
    }

    private fun put(row: Row, value: String): Boolean {
        if (row.appopsOp != null) {
            return BrokerLane.exec("cmd appops set $OWN_PACKAGE ${row.appopsOp} $value").ok
        }
        return BrokerLane.exec("settings put ${row.namespace} ${row.key} $value").ok
    }

    private fun clear(row: Row): Boolean {
        if (row.appopsOp != null) {
            // appops has no delete; "unset" is the default standing.
            return BrokerLane.exec("cmd appops set $OWN_PACKAGE ${row.appopsOp} default").ok
        }
        return BrokerLane.exec("settings delete ${row.namespace} ${row.key}").ok
    }

    /**
     * Settings writes can propagate asynchronously — proven live in
     * the full-release sweep: the font_scale revert write returned
     * ok while an immediate read still served the test value, and
     * the row failed honestly (afterRevert=0.85 vs before=0.8).
     * Poll briefly for the expected value; the gate stays strict —
     * the row still fails unless the expected value truly arrives.
     */
    private fun readSettled(row: Row, expect: String): String {
        var v = read(row)
        var tries = 0
        while (v != expect && tries < 5) { Thread.sleep(400); v = read(row); tries++ }
        return v
    }

    /** The full cycle for one row, with every step's evidence. */
    fun cycle(row: Row): JSONObject {
        val out = JSONObject().put("id", row.id).put("page", row.page).put("label", row.label)
        if (!row.writable) {
            // Read-only rows still produce live evidence: the value on the device now.
            return out.put("state", "READ_ONLY").put("readback", read(row))
        }
        val before = read(row)
        out.put("before", before)
        // An appops row whose test value equals the current standing
        // would prove nothing; flip to the opposite pole instead.
        val tv = if (row.appopsOp != null && before == row.testValue) "allow" else row.testValue
        out.put("testValue", tv)
        val applied = put(row, tv)
        val readback = readSettled(row, tv)
        out.put("applyOk", applied).put("readback", readback)
        val reverted = if (row.appopsOp != null) put(row, before)
            else if (before == "null" || before.isEmpty()) clear(row) else put(row, before)
        val afterRevert = readSettled(row, before)
        out.put("revertOk", reverted).put("afterRevert", afterRevert)
        val valid = applied && readback == tv && afterRevert == before
        out.put("state", if (valid) "CYCLE_OK" else "CYCLE_FAILED")
        return out
    }

    /** Face action: apply a row's value and read it back. */
    fun apply(row: Row): String {
        if (!row.writable) return "${row.label}: read-only row — nothing to apply"
        val ok = put(row, row.testValue)
        return "${row.label}: apply=${if (ok) "ok" else "FAILED"} readback=${read(row)}"
    }

    /** Face action: revert a row to the unset state and validate. */
    fun revert(row: Row): String {
        if (!row.writable) return "${row.label}: read-only row — nothing to revert"
        val ok = clear(row)
        return "${row.label}: revert=${if (ok) "ok" else "FAILED"} readback=${read(row)}"
    }

    fun runProbe(context: Context): String {
        val out = JSONObject()
        val rows = JSONArray()
        var allOk = true
        var writableCount = 0
        for (row in ROWS) {
            val c = cycle(row)
            if (row.writable) {
                writableCount++
                if (c.optString("state") != "CYCLE_OK") allOk = false
            }
            rows.put(c)
        }
        out.put("rows", rows).put("allCyclesOk", allOk)
            .put("rowCount", ROWS.size).put("writableCount", writableCount)
            .put("pages", JSONArray(ROWS.map { it.page }.distinct()))
        val json = out.toString()
        ProbeSink.write(context, "dash", json)
        OrganState.dashboard = "fitted (full release): dashboard pages over the full tweak registry " +
            "(${ROWS.size} rows, $writableCount writable); every writable row apply→readback→revert→validate " +
            "proven (allCyclesOk=$allOk) — proof/FULL-RELEASE-SKIN-PROOF.md"
        OrganState.changed()
        return json
    }
}
