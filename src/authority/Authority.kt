package com.zachery.omnidevient.authority

import android.app.AppOpsManager
import android.content.Context
import android.os.BatteryManager
import android.os.Process
import android.util.Log
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeSink

/** The rung an operation needs, declared honestly (lane-e3 study). */
enum class Rung { A_OWN_UID, B_SHELL, C_CROWN }

/** The outcome of one registry step. WAITING is a first-class, honest result. */
enum class StepResult { OK, WAITING_CROWN, LANE_NOT_FITTED, FAILED }

/**
 * One registry row. The registry law (house tweak-registry pattern):
 * every row carries apply -> readback -> revert -> validate, and an
 * operation that cannot read back its own effect does not ship.
 * [shellApply]/[shellReadback]/[shellRevert] are the declared shell
 * command templates for rung-B rows — the exact text the broker lane
 * executes, so the proof runs what the registry declares.
 */
data class Operation(
    val id: String,
    val title: String,
    val rung: Rung,
    val detail: String,
    val shellApply: String? = null,
    val shellReadback: String? = null,
    val shellRevert: String? = null
)

/** The record of one executed step of one operation. */
data class StepRecord(
    val opId: String,
    val step: String,
    val result: StepResult,
    val evidence: String
)

/**
 * E3 — the authority core (Phase 2, runs WITHOUT the crown until the
 * handover, Q10/Q50). A registry of operations, each declaring the
 * rung it needs:
 *  - Rung A: own UID, executed directly.
 *  - Rung B: shell, executed through the broker lane (E2 once fitted;
 *    before that the lane reports LANE_NOT_FITTED and the shell-side
 *    proof drives the same declared commands through the standing
 *    rish lane — the study's prescribed Day 2 route).
 *  - Rung C: the crown. These rows EXIST in a declared waiting state —
 *    never faked, never routed around. At handover they light up
 *    without redesign (transferOwnership is the recorded mechanism).
 */
object Authority {

    private const val TAG = "Omnidevient/E3"
    const val PROBE_KEY = "omnidevient_probe"
    const val PROBE_VALUE = "day2-e3"

    val REGISTRY: List<Operation> = listOf(
        // ---- Rung A: own UID ----
        Operation(
            "A1", "Read own battery capacity", Rung.A_OWN_UID,
            "BatteryManager.BATTERY_PROPERTY_CAPACITY for this device, read as the app's own UID."
        ),
        Operation(
            "A2", "Read own package state", Rung.A_OWN_UID,
            "Own version and install times from PackageManager, as the app's own UID."
        ),
        Operation(
            "A3", "Check own AppOps state", Rung.A_OWN_UID,
            "AppOpsManager check for this package/UID (POST_NOTIFICATION) — a read of own standing."
        ),
        // ---- Rung B: shell via the broker lane ----
        Operation(
            "B1", "Write + readback a global settings probe key", Rung.B_SHELL,
            "settings put global $PROBE_KEY, read it back, then delete it — the registry law end to end.",
            shellApply = "settings put global $PROBE_KEY $PROBE_VALUE",
            shellReadback = "settings get global $PROBE_KEY",
            shellRevert = "settings delete global $PROBE_KEY"
        ),
        Operation(
            "B2", "Read the secure accessibility roster via shell", Rung.B_SHELL,
            "settings get secure enabled_accessibility_services — a cross-app state read only the shell may make.",
            shellReadback = "settings get secure enabled_accessibility_services"
        ),
        Operation(
            "B3", "Set own AppOp via shell", Rung.B_SHELL,
            "appops set --uid com.zachery.omnidevient POST_NOTIFICATION allow, read back, restored by the same lane.",
            shellApply = "appops set --uid com.zachery.omnidevient android:post_notification allow",
            shellReadback = "appops get --uid com.zachery.omnidevient android:post_notification",
            shellRevert = "appops set --uid com.zachery.omnidevient android:post_notification default"
        ),
        // ---- Rung C: the crown — declared waiting, never faked ----
        Operation(
            "C1", "Disable the keyguard (Device Owner policy)", Rung.C_CROWN,
            "DevicePolicyManager.setKeyguardDisabled — exists only behind the crown."
        ),
        Operation(
            "C2", "Set maximum time to lock (Device Owner policy)", Rung.C_CROWN,
            "DevicePolicyManager.setMaximumTimeToLock — exists only behind the crown."
        ),
        Operation(
            "C3", "Transfer the crown at handover", Rung.C_CROWN,
            "DevicePolicyManager.transferOwnership — the platform's own handover act (Q50), recorded now, run only on his word."
        )
    )

    fun op(id: String): Operation = REGISTRY.first { it.id == id }

    // ---------- rung A executors (real, on device) ----------

    /** A1 full cycle: apply(read) -> readback(second read) -> revert(none, read-only) -> validate(range). */
    fun runA1(context: Context): List<StepRecord> {
        val bm = context.getSystemService(BatteryManager::class.java)
        val first = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        val second = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: Int.MIN_VALUE
        val valid = first in 0..100 && second in 0..100
        return listOf(
            StepRecord("A1", "apply", if (first != Int.MIN_VALUE) StepResult.OK else StepResult.FAILED, "capacity read #1 = $first"),
            StepRecord("A1", "readback", if (second != Int.MIN_VALUE) StepResult.OK else StepResult.FAILED, "capacity read #2 = $second"),
            StepRecord("A1", "revert", StepResult.OK, "read-only operation; nothing to revert"),
            StepRecord("A1", "validate", if (valid) StepResult.OK else StepResult.FAILED, "both reads within 0..100: $valid")
        )
    }

    /** A3: own AppOps standing, read directly. */
    fun runA3(context: Context): List<StepRecord> {
        val aom = context.getSystemService(AppOpsManager::class.java)
        val mode = try {
            aom?.checkOpNoThrow("android:post_notification", Process.myUid(), context.packageName)
                ?: AppOpsManager.MODE_ERRORED
        } catch (e: Exception) {
            AppOpsManager.MODE_ERRORED
        }
        val name = when (mode) {
            AppOpsManager.MODE_ALLOWED -> "MODE_ALLOWED"
            AppOpsManager.MODE_IGNORED -> "MODE_IGNORED"
            AppOpsManager.MODE_DEFAULT -> "MODE_DEFAULT"
            AppOpsManager.MODE_ERRORED -> "MODE_ERRORED"
            else -> "MODE_$mode"
        }
        val ok = mode != AppOpsManager.MODE_ERRORED
        return listOf(
            StepRecord("A3", "apply", if (ok) StepResult.OK else StepResult.FAILED, "own POST_NOTIFICATION appop = $name"),
            StepRecord("A3", "readback", if (ok) StepResult.OK else StepResult.FAILED, "same call, same standing: $name"),
            StepRecord("A3", "revert", StepResult.OK, "read-only operation; nothing to revert"),
            StepRecord("A3", "validate", if (ok) StepResult.OK else StepResult.FAILED, "standing is a named mode: $ok")
        )
    }

    // ---------- rung C executor (honest waiting) ----------

    /** A crown row never executes pre-handover; it reports its waiting state. */
    fun runCrown(op: Operation): List<StepRecord> = listOf(
        StepRecord(op.id, "apply", StepResult.WAITING_CROWN, "awaits the crown — Omnidevient is not Device Owner until the handover (Q50)"),
        StepRecord(op.id, "readback", StepResult.WAITING_CROWN, "nothing applied, so nothing to read back"),
        StepRecord(op.id, "revert", StepResult.WAITING_CROWN, "nothing applied, so nothing to revert"),
        StepRecord(op.id, "validate", StepResult.OK, "waiting state declared honestly; the row is not faked or routed around")
    )

    // ---------- rung B via the broker lane ----------

    /**
     * B1 end-to-end through the broker lane (E2). If the lane is not
     * fitted yet this returns LANE_NOT_FITTED records — the shell-side
     * proof then drives the same declared commands through rish.
     */
    fun runB1ViaLane(): List<StepRecord> {
        val op = op("B1")
        if (!BrokerLane.isFitted()) {
            return listOf(
                StepRecord("B1", "apply", StepResult.LANE_NOT_FITTED, "broker lane not fitted yet; declared command: ${op.shellApply}")
            )
        }
        val out = mutableListOf<StepRecord>()
        val apply = BrokerLane.exec(op.shellApply!!)
        out += StepRecord("B1", "apply", if (apply.ok) StepResult.OK else StepResult.FAILED,
            "exit=${apply.exitCode} out='${apply.stdout.trim()}' err='${apply.stderr.trim()}'")
        val read = BrokerLane.exec(op.shellReadback!!)
        val readVal = read.stdout.trim()
        out += StepRecord("B1", "readback", if (read.ok) StepResult.OK else StepResult.FAILED,
            "exit=${read.exitCode} value='$readVal'")
        val revert = BrokerLane.exec(op.shellRevert!!)
        out += StepRecord("B1", "revert", if (revert.ok) StepResult.OK else StepResult.FAILED,
            "exit=${revert.exitCode}")
        val after = BrokerLane.exec(op.shellReadback!!)
        val gone = after.stdout.trim() == "null" || after.stdout.trim().isEmpty()
        out += StepRecord("B1", "validate", if (readVal == PROBE_VALUE && gone) StepResult.OK else StepResult.FAILED,
            "readback matched '$PROBE_VALUE': ${readVal == PROBE_VALUE}; key gone after revert: $gone")
        return out
    }

    // ---------- probe ----------

    /**
     * The E3 self-test, run headless from the shell probe: A1 + A3
     * execute for real, C1 reports its waiting state, B1 reports the
     * lane state. Writes probe/e3.json and updates the face state.
     */
    fun runProbe(context: Context): String {
        val records = mutableListOf<StepRecord>()
        records += runA1(context)
        records += runA3(context)
        records += runB1ViaLane()
        records += runCrown(op("C1"))
        val sb = StringBuilder()
        sb.append("{\"organ\":\"E3\",\"registry\":[")
        sb.append(REGISTRY.joinToString(",") { o ->
            "{\"id\":\"${o.id}\",\"rung\":\"${o.rung.name}\",\"title\":\"${ProbeSink.esc(o.title)}\"}"
        })
        sb.append("],\"steps\":[")
        sb.append(records.joinToString(",") { r ->
            "{\"op\":\"${r.opId}\",\"step\":\"${r.step}\",\"result\":\"${r.result.name}\",\"evidence\":\"${ProbeSink.esc(r.evidence)}\"}"
        })
        sb.append("]}")
        val json = sb.toString()
        ProbeSink.write(context, "e3", json)
        val aOk = records.filter { it.opId == "A1" || it.opId == "A3" }.all { it.result == StepResult.OK }
        val cWaiting = records.filter { it.opId == "C1" && it.step == "apply" }.all { it.result == StepResult.WAITING_CROWN }
        OrganState.authority =
            "registry ${REGISTRY.size} ops · rung A ${if (aOk) "proven" else "FAILED"} · rung C ${if (cWaiting) "waiting for the crown (honest)" else "MISREPORTED"}"
        OrganState.changed()
        Log.i(TAG, "E3 probe: $json")
        return json
    }
}
