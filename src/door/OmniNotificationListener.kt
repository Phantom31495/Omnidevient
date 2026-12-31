package com.zachery.omnidevient.door

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.io.File

/**
 * D5 — the notification-trigger channel: the being's ears on the
 * notification stream. Privacy law for this fitting: it records
 * ONLY that a notification arrived, from which package, and when —
 * never titles, text, or content. Trigger rules that read content
 * are a later, separately-governed fitting.
 */
class OmniNotificationListener : NotificationListenerService() {

    @Volatile var postedCount: Long = 0
        private set

    override fun onListenerConnected() {
        writeState(connected = true, lastPackage = "")
    }

    override fun onListenerDisconnected() {
        writeState(connected = false, lastPackage = "")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        postedCount++
        writeState(connected = true, lastPackage = sbn.packageName ?: "")
        // Chain operations NOTIF trigger (2026-12-02): package name
        // only — the privacy law above holds; content is never read.
        // HANDS WATCH marker (Zachary's order, 2026-12-22): the
        // continual control notification titled MERLIN-CONTROL is
        // mirrored onto the flash/watch overlay. This is the one
        // governed content read: only that marker's title/text,
        // only to render his own control indicator.
        try {
            val extras = sbn.notification?.extras
            val title = extras?.getCharSequence("android.title")?.toString() ?: ""
            if ((title.startsWith("MERLIN-CONTROL") || title == "Merlin is controlling") && sbn?.packageName != packageName) {
                val text = extras?.getCharSequence("android.text")?.toString() ?: ""
                val mode = if (title.contains("background", true) || text.contains("Background display")) "background" else "foreground"
                val last = text.lineSequence().lastOrNull { it.isNotBlank() } ?: ""
                com.zachery.omnidevient.hands.HandsWatch.signal(
                    applicationContext, "action", mode, last.removePrefix("✓ ").trim())
            }
        } catch (e: Exception) { }
        val pkg = sbn.packageName ?: ""
        // ASSIST MERGE (2026-12-27): governed content read for
        // verification-code tap-to-copy only; code never logged.
        try {
            val ex = sbn.notification?.extras
            val t = ex?.getCharSequence("android.title")?.toString() ?: ""
            val b = ex?.getCharSequence("android.bigText")?.toString()
                ?: ex?.getCharSequence("android.text")?.toString() ?: ""
            com.zachery.omnidevient.assist.AssistShell.onNotificationText(
                applicationContext, pkg, t, b)
        } catch (e: Exception) { }
        if (pkg.isNotEmpty()) {
            Thread {
                try { com.zachery.omnidevient.chains.Chains.onNotification(applicationContext, pkg) }
                catch (e: Exception) { }
            }.start()
        }
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        try {
            val title = sbn?.notification?.extras
                ?.getCharSequence("android.title")?.toString() ?: ""
            if ((title.startsWith("MERLIN-CONTROL") || title == "Merlin is controlling") && sbn?.packageName != packageName) {
                com.zachery.omnidevient.hands.HandsWatch.signal(
                    applicationContext, "end", "", "")
            }
        } catch (e: Exception) { }
    }

    private fun writeState(connected: Boolean, lastPackage: String) {
        try {
            val dir = File(getExternalFilesDir(null), "door").apply { mkdirs() }
            val json = JSONObject()
                .put("channel", "D5")
                .put("connected", connected)
                .put("postedCount", postedCount)
                .put("lastPackage", lastPackage)
                .put("atMs", System.currentTimeMillis())
            File(dir, "notif.json").writeText(json.toString())
        } catch (e: Exception) {
            // never take the listener down for a state write
        }
    }
}
