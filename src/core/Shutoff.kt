package com.zachery.omnidevient.core

import android.app.Activity
import android.content.Intent
import android.os.Process
import android.util.Log
import com.zachery.omnidevient.engine.EngineService

/**
 * The master shutoff (his order, 2026-11-27; trigger chosen by him
 * the same day: an on-screen button on the face). One tap stops the
 * being FULLY — the engine foreground service goes down (its
 * onDestroy stops the hub heart and the hands supervisor with it),
 * every activity finishes, and this process ends, taking every
 * in-process component — door services, voice gate, probes — with
 * it. Not a hide, not a pause: the process is gone.
 *
 * Deliberately minimal and independent: no broker, hub, or voice
 * machinery is called from here, and the final step runs on a bare
 * thread with no Looper, so the shutoff still fires when the rest
 * of the app is misbehaving. The stop order matters: stopService
 * first marks the START_STICKY engine stopped, so the platform
 * does not resurrect it after the process ends.
 *
 * It changes nothing outside this app: no keyboard/IME settings,
 * no notification-listener settings, no other app is touched.
 */
object Shutoff {

    private const val TAG = "Omnidevient/Shutoff"
    private const val GRACE_MS = 400L

    fun now(activity: Activity) {
        val app = activity.applicationContext
        try {
            app.stopService(Intent(app, EngineService::class.java))
        } catch (e: Exception) {
            Log.w(TAG, "engine stop refused; process end still proceeds", e)
        }
        try {
            activity.finishAffinity()
        } catch (e: Exception) {
            Log.w(TAG, "finishAffinity failed; process end still proceeds", e)
        }
        Thread {
            try {
                Thread.sleep(GRACE_MS)
            } catch (_: InterruptedException) {
                // Interrupted means end it now, not later.
            }
            Process.killProcess(Process.myPid())
            System.exit(0)
        }.start()
    }
}
