package com.zachery.omnidevient.roles

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.shizuku.ShizukuBridge
import org.json.JSONArray
import org.json.JSONObject

/**
 * SLOT-WATCH — the Android side (operate slice 2, 2026-12-15).
 * Watches the six default-app slots (HOME, ASSISTANT, IME, SMS,
 * DIALER, BROWSER) for holder drift against the holders Zachary
 * chose, because on 2026-12-15 Pulse took HOME and ASSISTANT
 * silently and HOME moved again by midnight. Pure decisions live
 * in [SlotWatchCore]; this file only reads, persists, alerts, and
 * — solely under his per-slot authorization flag — flips back.
 *
 * Reads (no privilege needed): RoleManager.getRoleHolders is
 * @SystemApi (compile-proven against the SDK stub), so each slot
 * is read by its public route — HOME/BROWSER by resolveActivity,
 * ASSISTANT/IME by Settings.Secure, SMS by
 * Telephony.Sms.getDefaultSmsPackage, DIALER by
 * TelecomManager.defaultDialerPackage. Same holders the shell's
 * `cmd role get-role-holders` reports, read from inside.
 * Chosen holders and authorization flags live in prefs
 * "slotwatch" and are written ONLY through [setChosen] /
 * [setFlipBackAuthorized] / [adoptCurrentAsChosen], which exist
 * for Zachary's own action in the face — nothing here calls them
 * on its own, and a fresh install watches with every slot
 * UNCHOSEN (reported, never alerted, never guessed).
 *
 * Flip-back rung: shell uid through the Shizuku bridge.
 * `cmd role add-role-holder` is a GATED phrase in ShizukuGate, so
 * execution presents the gate's single-use token — minted here
 * only inside the authorized path, bound to the exact command,
 * and logged (SLOT_FLIPBACK) with its result either way. Flag
 * OFF (the default) means alert-only, forever, until he flips it.
 *
 * Cadence: [tick] is called from EngineService's 30 s supervisor;
 * it self-throttles to one real check per [CHECK_INTERVAL_MS].
 */
object SlotWatch {

    private const val TAG = "Omnidevient/SlotWatch"
    private const val PREFS = "slotwatch"
    private const val CHANNEL = "slot-watch"
    private const val CHECK_INTERVAL_MS = 60_000L

    @Volatile private var lastCheckMs: Long = 0L

    // ---------- Zachary's records (written only on his action) ----------

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun chosen(context: Context): Map<String, String?> =
        SlotWatchCore.decodeChosen(prefs(context).getString("chosen", null))

    /** Record his chosen holder for one slot; blank clears it back to UNCHOSEN. */
    fun setChosen(context: Context, slotId: String, holder: String?) {
        SlotWatchCore.slot(slotId) // validates the id
        val next = chosen(context).toMutableMap()
        if (holder.isNullOrBlank()) next.remove(slotId) else next[slotId] = holder.trim()
        prefs(context).edit()
            .putString("chosen", SlotWatchCore.encodeChosen(next)).apply()
        EventOutbox.record(context, "SLOT_CHOSEN_SET",
            JSONObject().put("slot", slotId).put("holder", holder ?: JSONObject.NULL))
    }

    /**
     * Adopt whoever holds every slot right now as the chosen set.
     * For his explicit "these are mine, watch them" action only —
     * adopting after a steal would bless the thief, so the face
     * must show current holders before offering this.
     */
    fun adoptCurrentAsChosen(context: Context): Map<String, String?> {
        val now = readActual(context)
        prefs(context).edit()
            .putString("chosen", SlotWatchCore.encodeChosen(now)).apply()
        EventOutbox.record(context, "SLOT_CHOSEN_ADOPTED",
            JSONObject().put("chosen", SlotWatchCore.encodeChosen(now)))
        return now
    }

    fun flipBackAuthorized(context: Context, slotId: String): Boolean =
        prefs(context).getBoolean("auth_$slotId", false)

    /** His standing authorization for automatic flip-back on one slot. Default OFF. */
    fun setFlipBackAuthorized(context: Context, slotId: String, authorized: Boolean) {
        SlotWatchCore.slot(slotId)
        prefs(context).edit().putBoolean("auth_$slotId", authorized).apply()
        EventOutbox.record(context, "SLOT_FLIPBACK_AUTH",
            JSONObject().put("slot", slotId).put("authorized", authorized))
    }

    // ---------- live reads ----------

    private fun secure(context: Context, key: String): String? = try {
        Settings.Secure.getString(context.contentResolver, key)
            ?.takeIf { it.isNotBlank() }
    } catch (e: Exception) { null }

    private fun resolvePkg(context: Context, intent: Intent): String? = try {
        context.packageManager.resolveActivity(
            intent, android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    } catch (e: Exception) { null }

    /** Current holder per slot; null = unreadable/none, said so downstream. */
    fun readActual(context: Context): Map<String, String?> =
        SlotWatchCore.SLOTS.associate { def ->
            val holder: String? = try {
                when (def.id) {
                    "home" -> resolvePkg(context, Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_HOME))
                    "assistant" -> secure(context, "voice_interaction_service")
                        ?: secure(context, "assistant")
                    "ime" -> secure(context, Settings.Secure.DEFAULT_INPUT_METHOD)
                    "sms" -> android.provider.Telephony.Sms
                        .getDefaultSmsPackage(context)
                    "dialer" -> context
                        .getSystemService(android.telecom.TelecomManager::class.java)
                        ?.defaultDialerPackage
                    "browser" -> resolvePkg(context, Intent(Intent.ACTION_VIEW,
                        android.net.Uri.parse("http://example.com")))
                    else -> null
                }
            } catch (e: Exception) {
                Log.w(TAG, "readActual(${def.id}) failed", e); null
            }
            def.id to holder?.takeIf { it.isNotBlank() }
        }

    fun evaluateNow(context: Context): List<SlotWatchCore.SlotState> =
        SlotWatchCore.evaluate(chosen(context), readActual(context))

    // ---------- the watch ----------

    /** Supervisor entry: throttled; never throws into the engine. */
    fun tick(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastCheckMs < CHECK_INTERVAL_MS) return
        lastCheckMs = now
        try {
            check(context, now)
        } catch (e: Exception) {
            Log.w(TAG, "slot-watch check failed", e)
        }
    }

    /**
     * One full check: evaluate, diff against alert marks, log +
     * alert each event, flip back where (and only where) his flag
     * authorizes it. Returns the states for probes/face.
     */
    fun check(context: Context, nowMs: Long = System.currentTimeMillis()):
        List<SlotWatchCore.SlotState> {
        val states = evaluateNow(context)
        val marks = loadMarks(context)
        val (events, nextMarks) = SlotWatchCore.diff(states, marks, nowMs)
        saveMarks(context, nextMarks)
        for (event in events) {
            val s = event.state
            when (event) {
                is SlotWatchCore.Event.DriftDetected,
                is SlotWatchCore.Event.DriftStillPresent -> {
                    val authorized = flipBackAuthorized(context, s.slot.id)
                    EventOutbox.record(context, "SLOT_DRIFT", JSONObject()
                        .put("slot", s.slot.id)
                        .put("chosen", s.chosen ?: JSONObject.NULL)
                        .put("actual", s.actual ?: JSONObject.NULL)
                        .put("repeat", event is SlotWatchCore.Event.DriftStillPresent)
                        .put("flipBackAuthorized", authorized))
                    alert(context, s, authorized)
                    if (authorized) flipBack(context, s)
                }
                is SlotWatchCore.Event.DriftCleared -> {
                    EventOutbox.record(context, "SLOT_CLEARED", JSONObject()
                        .put("slot", s.slot.id)
                        .put("holder", s.actual ?: JSONObject.NULL))
                }
            }
        }
        return states
    }

    /**
     * Execute a planned flip-back. Reached only with the flag ON;
     * the core re-plans and refuses anything else, so a caller bug
     * cannot turn this into an unauthorized role change. The
     * GATED command runs under a single-use token minted for this
     * exact line under his standing authorization; result logged
     * and re-read — success is the holder actually being back,
     * not the command merely exiting 0.
     */
    fun flipBack(context: Context, state: SlotWatchCore.SlotState): String {
        val authorized = flipBackAuthorized(context, state.slot.id)
        return when (val plan = SlotWatchCore.planFlipBack(state, authorized)) {
            is SlotWatchCore.FlipBackPlan.Refused -> {
                EventOutbox.record(context, "SLOT_FLIPBACK_REFUSED", JSONObject()
                    .put("slot", state.slot.id).put("reason", plan.reason))
                "REFUSED: ${plan.reason}"
            }
            is SlotWatchCore.FlipBackPlan.Ready -> {
                val token = ShizukuBridge.approveGated(plan.command)
                val result = ShizukuBridge.rish(plan.command, token)
                val after = readActual(context)[state.slot.id]
                val restored = after != null && state.chosen != null &&
                    SlotWatchCore.isChosenHolder(state.slot, state.chosen, after)
                EventOutbox.record(context, "SLOT_FLIPBACK", JSONObject()
                    .put("slot", state.slot.id)
                    .put("command", plan.command)
                    .put("ok", result.ok)
                    .put("exitCode", result.exitCode)
                    .put("detail", result.detail)
                    .put("holderAfter", after ?: JSONObject.NULL)
                    .put("restored", restored))
                if (restored) "RESTORED: ${state.slot.id} back to $after"
                else "NOT_RESTORED: ${state.slot.id} holder is ${after ?: "unreadable"} " +
                    "after flip-back (exit=${result.exitCode}, ${result.detail})"
            }
        }
    }

    // ---------- alert ----------

    private fun alert(context: Context, state: SlotWatchCore.SlotState, authorized: Boolean) {
        try {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(NotificationChannel(
                CHANNEL, "Slot watch — default app changes",
                NotificationManager.IMPORTANCE_HIGH))
            // Tap opens the exact Settings screen for this slot:
            // his hand, one tap away, never ours.
            val intent = Intent(state.slot.settingsAction)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val pending = PendingIntent.getActivity(
                context, state.slot.id.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val body = SlotWatchCore.alertBody(state, authorized)
            val notif = Notification.Builder(context, CHANNEL)
                .setContentTitle(SlotWatchCore.alertTitle(state))
                .setContentText(body)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setSmallIcon(android.R.drawable.stat_sys_warning)
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            nm.notify(7300 + SlotWatchCore.SLOTS.indexOf(state.slot), notif)
        } catch (e: Exception) {
            // The outbox event already landed; a failed alert is
            // logged, never fatal to the watch.
            Log.w(TAG, "slot-watch alert failed for ${state.slot.id}", e)
        }
    }

    // ---------- alert marks persistence ----------

    private fun loadMarks(context: Context): Map<String, SlotWatchCore.AlertMark> {
        val raw = prefs(context).getString("marks", null) ?: return emptyMap()
        return try {
            val obj = JSONObject(raw)
            obj.keys().asSequence().mapNotNull { id ->
                val m = obj.optJSONObject(id) ?: return@mapNotNull null
                id to SlotWatchCore.AlertMark(
                    m.optString("sig"), m.optLong("atMs"))
            }.toMap()
        } catch (e: Exception) { emptyMap() }
    }

    private fun saveMarks(context: Context, marks: Map<String, SlotWatchCore.AlertMark>) {
        val obj = JSONObject()
        for ((id, m) in marks) {
            obj.put(id, JSONObject().put("sig", m.signature).put("atMs", m.atMs))
        }
        prefs(context).edit().putString("marks", obj.toString()).apply()
    }

    // ---------- probe ----------

    /**
     * On-device proof surface: chosen vs actual per slot, verdicts,
     * authorization flags. Reads + one check pass (which alerts on
     * genuine new drift — that is the organ working, not a side
     * effect to hide). allOk = every slot readable; drift itself
     * is reported, never gated, because holding is Zachary's call.
     */
    fun runProbe(context: Context): String {
        val states = check(context)
        val arr = JSONArray()
        for (s in states) {
            arr.put(JSONObject()
                .put("slot", s.slot.id)
                .put("label", s.slot.label)
                .put("role", s.slot.roleName ?: JSONObject.NULL)
                .put("chosen", s.chosen ?: JSONObject.NULL)
                .put("actual", s.actual ?: JSONObject.NULL)
                .put("verdict", s.verdict.name)
                .put("flipBackAuthorized", flipBackAuthorized(context, s.slot.id)))
        }
        val allReadable = states.all { it.actual != null }
        val json = JSONObject()
            .put("organ", "SLOTWATCH")
            .put("slots", arr)
            .put("allReadable", allReadable)
            .put("allOk", allReadable)
            .put("note", "drift alerts + logs; flip-back only under his per-slot " +
                "authorization flag (default off); unchosen slots never alert")
            .toString()
        ProbeSink.write(context, "slotwatch", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "SLOTWATCH"))
        return json
    }
}
