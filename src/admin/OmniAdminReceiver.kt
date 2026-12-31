package com.zachery.omnidevient.admin

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.zachery.omnidevient.core.EventOutbox
import org.json.JSONObject

/**
 * E — Omnidevient's crown component: the DeviceAdminReceiver the
 * Device Owner handover names (design synthesis Part 5, row E3).
 * Mirrors Ziggster Assist's ZiggyAdminReceiver shape — the component
 * the transferOwnership / set-device-owner act requires to exist
 * and be declared BEFORE the crown can move.
 *
 * Until the crown is Omnidevient's, this receiver is inert: it
 * holds no policy and applies none. Its enable/disable lifecycle
 * lands in the event outbox so the handover attempt leaves a
 * firsthand record.
 */
class OmniAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) {
        Log.i(TAG, "admin enabled")
        EventOutbox.record(context, "ADMIN", JSONObject().put("event", "enabled"))
    }

    override fun onDisabled(context: Context, intent: Intent) {
        Log.w(TAG, "admin disabled")
        EventOutbox.record(context, "ADMIN", JSONObject().put("event", "disabled"))
    }

    override fun onProfileProvisioningComplete(context: Context, intent: Intent) {
        Log.i(TAG, "profile provisioning complete")
        EventOutbox.record(context, "ADMIN", JSONObject().put("event", "provisioningComplete"))
    }

    /**
     * Crown readiness (CROWN-TRANSFER-STUDY §4): the receive
     * callback for a DevicePolicyManager.transferOwnership
     * handover. Records the moment and reads back the bundle the
     * losing owner sent. The transfer itself is never attempted
     * from this app — it is the current owner's act, on his word.
     */
    override fun onTransferOwnershipComplete(context: Context, bundle: android.os.PersistableBundle?) {
        Log.i(TAG, "ownership transfer complete — the crown has moved")
        var from = ""
        try {
            val dpm = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
            val b = bundle ?: dpm?.transferOwnershipBundle
            from = b?.getString("from") ?: ""
        } catch (e: Exception) { }
        EventOutbox.record(context, "ADMIN", JSONObject()
            .put("event", "transferOwnershipComplete").put("from", from))
        try { com.zachery.omnidevient.system.Crown.applyOwnerBasics(context) } catch (e: Exception) { }
    }

    // // lockwatch: wrong-code detection (2026-12-16 slice).
    // // onPasswordFailed fires per wrong PIN/password/pattern;
    // // needs <watch-login/> (declared). Biometrics bypass this
    // // path — named limit. Log + alert via EventOutbox; lockNow
    // // NEVER automatic, only Zachary's explicit go (Forge face).
    override fun onPasswordFailed(context: Context, intent: Intent, user: android.os.UserHandle) {
        val now = System.currentTimeMillis()
        val prefs = context.getSharedPreferences("lockwatch", Context.MODE_PRIVATE)
        val hist = prefs.getString("events", "")!!.split(";").filter { it.isNotEmpty() }
            .map { val p = it.split(":"); LockWatchCore.Event(p[0].toLong(), p[1] == "1") }
        val v = LockWatchCore.decide(hist, LockWatchCore.Event(now, false))
        prefs.edit().putString("events",
            (hist + LockWatchCore.Event(now, false)).takeLast(50)
                .joinToString(";") { "${it.atMs}:${if (it.success) 1 else 0}" }).apply()
        Log.w(TAG, v.line)
        EventOutbox.record(context, "LOCKWATCH", JSONObject()
            .put("event", "passwordFailed").put("streak", v.streak).put("alert", v.alert))
    }

    override fun onPasswordSucceeded(context: Context, intent: Intent, user: android.os.UserHandle) {
        Log.i(TAG, "lockwatch success")
        EventOutbox.record(context, "LOCKWATCH", JSONObject().put("event", "passwordSucceeded"))
    }

    companion object {
        const val TAG = "Omnidevient/Admin"
        const val COMPONENT = "com.zachery.omnidevient/com.zachery.omnidevient.admin.OmniAdminReceiver"
    }
}
