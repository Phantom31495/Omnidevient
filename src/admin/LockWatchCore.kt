package com.zachery.omnidevient.admin

/**
 * LOCK WATCH CORE — wrong-code detection slice (2026-12-16,
 * Zachary's research loop: learn new → teach → offer try).
 *
 * // mechanism: Android DeviceAdminReceiver callbacks
 * //   onPasswordFailed(context, intent, user) fires on every
 * //   wrong PIN/password/pattern entry at the keyguard;
 * //   onPasswordSucceeded fires on the right one. Requires the
 * //   <watch-login/> policy in res/xml/omni_device_admin.xml —
 * //   already declared. Omni holds Device Owner (crown), so the
 * //   admin is active by ownership, no extra consent tap.
 * // inputs:  failed/succeeded events with epoch millis
 * // outputs: streak count, alert decision, log line
 * // failure: biometric unlock does NOT fire these callbacks
 * //   (fingerprint/face bypass password path) — named, not hidden
 * // pure logic, no Android imports; adapter = OmniAdminReceiver
 */
object LockWatchCore {

    const val ALERT_STREAK = 3          // alert Zachary at 3 wrong in a row
    const val ALERT_WINDOW_MS = 10 * 60 * 1000L

    data class Event(val atMs: Long, val success: Boolean)
    data class Verdict(val streak: Int, val alert: Boolean, val line: String)

    /** // decide: fold one event into history, return streak+alert */
    fun decide(history: List<Event>, e: Event): Verdict {
        if (e.success) return Verdict(0, false,
            "lockwatch success at=${e.atMs} streak_reset=0")
        val recent = history.filter { !it.success && e.atMs - it.atMs in 0..ALERT_WINDOW_MS }
        // streak = consecutive failures since last success, inside window
        var streak = 1
        for (h in history.asReversed()) {
            if (h.success) break
            if (e.atMs - h.atMs > ALERT_WINDOW_MS) break
            streak++
        }
        val alert = streak >= ALERT_STREAK
        return Verdict(streak, alert,
            "lockwatch FAILED at=${e.atMs} streak=$streak window_failures=${recent.size + 1} alert=$alert")
    }

    /** // lockNow gate: only on Zachary's explicit go, never automatic */
    fun lockAllowed(explicitGo: Boolean, adminActive: Boolean): Boolean =
        explicitGo && adminActive
}
