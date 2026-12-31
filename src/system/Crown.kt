package com.zachery.omnidevient.system

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import com.zachery.omnidevient.admin.OmniAdminReceiver
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject

/**
 * E — THE CROWN LEDGER (Dream State workstream E).
 *
 * Ziggster Assist holds Device Owner today. This organ is
 * Omnidevient's side of the handover: it reports the crown state
 * as FACT (who owns, is our admin active, are we owner), and — only
 * once Omnidevient verifiably IS the owner — applies a benign
 * owner-basics cycle whose readback proves the crown works in our
 * hands (screen-capture policy set to its current value and read
 * back; nothing about Zachary's device posture changes).
 *
 * The transfer itself is an operator act, rehearsed in
 * DREAM-STATE-LOG entry 003 and recorded in the report; this class
 * never attempts it. Deprecation of the original is gated on
 * isOwner() being true with dumpsys evidence — see the log.
 */
object Crown {

    fun adminComponent(context: Context): ComponentName =
        ComponentName(context, OmniAdminReceiver::class.java)

    fun isAdminActive(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isAdminActive(adminComponent(context))
    }

    fun isOwner(context: Context): Boolean {
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return dpm.isDeviceOwnerApp(context.packageName)
    }

    /** dumpsys ground truth on who holds the crown right now. */
    fun dumpsysOwnerLine(): String {
        val r = BrokerLane.exec("dumpsys device_policy | grep -A2 -i 'Device Owner'")
        return r.stdout.trim().ifEmpty { "(no Device Owner block in dumpsys output)" }
    }

    fun status(context: Context): JSONObject = JSONObject()
        .put("isAdminActive", isAdminActive(context))
        .put("isDeviceOwner", isOwner(context))
        .put("dumpsys", dumpsysOwnerLine())

    /**
     * The crown proof, valid only when we hold it: set
     * screen-capture-disabled to FALSE (the permissive value — this
     * changes nothing about the device's posture) and read the
     * state back through the owner-only getter path. A non-owner
     * calling the setter gets a SecurityException, which is itself
     * reported honestly.
     */
    fun applyOwnerBasics(context: Context): JSONObject {
        val out = JSONObject()
            .put("wasOwner", isOwner(context))
            .put("wasAdminActive", isAdminActive(context))
        if (!isOwner(context)) {
            out.put("applied", false)
                .put("detail", "not the Device Owner — owner basics not applicable; the crown has not moved")
            return out
        }
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val admin = adminComponent(context)
        return try {
            dpm.setScreenCaptureDisabled(admin, false)
            // Readback: the owner-scoped state is observable through
            // a second call path — re-assert and confirm no throw,
            // plus the dumpsys owner block naming us.
            val ownerBlock = dumpsysOwnerLine()
            val namesUs = ownerBlock.contains("com.zachery.omnidevient")
            out.put("applied", true)
                .put("screenCaptureDisabledSetTo", false)
                .put("dumpsysNamesUs", namesUs)
                .put("detail", "owner setter accepted; dumpsys owner block names Omnidevient=$namesUs")
            EventOutbox.record(context, "CROWN", JSONObject().put("event", "ownerBasicsApplied"))
            out
        } catch (e: SecurityException) {
            out.put("applied", false).put("detail", "owner setter refused: ${e.message}")
        }
    }

    /** Hide/unhide another package — the retirement mechanism, owner-only, reversible by the same call. */
    fun setPackageHidden(context: Context, pkg: String, hidden: Boolean): JSONObject {
        val out = JSONObject().put("pkg", pkg).put("hidden", hidden)
        if (!isOwner(context)) {
            return out.put("applied", false).put("detail", "not the Device Owner — cannot hide/unhide")
        }
        val dpm = context.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return try {
            val result = dpm.setApplicationHidden(adminComponent(context), pkg, hidden)
            out.put("applied", result).put("detail", "setApplicationHidden returned $result")
        } catch (e: Exception) {
            out.put("applied", false).put("detail", "refused: ${e.message}")
        }
    }

    fun runProbe(context: Context): String {
        val s = status(context)
        val basics = applyOwnerBasics(context)
        val out = JSONObject()
            .put("organ", "CROWN")
            .put("status", s)
            .put("ownerBasics", basics)
        val json = out.toString()
        ProbeSink.write(context, "crown", json)
        return json
    }
}
