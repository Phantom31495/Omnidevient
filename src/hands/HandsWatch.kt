package com.zachery.omnidevient.hands

import android.accessibilityservice.AccessibilityService
import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.TextView
import com.zachery.omnidevient.core.EventOutbox
import org.json.JSONObject

/**
 * HANDS WATCH — the flash screen (Zachary's order, 2026-12-22):
 * while Merlin controls the foreground OR works the VScreen
 * background display, Omni shows it on the main screen: a brief
 * full-screen flash at start, then a persistent non-touchable
 * watch banner + edge frame listing completed actions, cleared
 * when control ends. Hosted as TYPE_ACCESSIBILITY_OVERLAY from
 * OmniAccessibilityService (SenseOverlay pattern) — no
 * Appear-on-top grant needed. FLAG_NOT_TOUCHABLE throughout:
 * his screen stays his; the watch never eats a touch.
 *
 * Trigger channels (all land in [signal]):
 *  1. Broadcast com.zachery.omnidevient.hands.WATCH
 *     extras: state=start|action|end, mode=foreground|background,
 *     action=<completed action line>. (rish/am lane)
 *  2. Deep link omnidevient://watch?state=..&mode=..&action=..
 *     via HandsWatchActivity (DroidPod open-url lane).
 *  3. Notification marker: OmniNotificationListener sees a
 *     notification whose title starts MERLIN-CONTROL and mirrors
 *     it (Zachary-ordered integration with the continual
 *     notification; only that marker's text is read).
 *
 * Safety: auto-expire 90 s after the last signal, so a dead
 * controller can never leave the watch stuck on his screen.
 */
object HandsWatch {

    const val ACTION_WATCH = "com.zachery.omnidevient.hands.WATCH"
    private const val EXPIRE_MS = 90_000L
    private const val MAX_ACTIONS = 6

    private val main = Handler(Looper.getMainLooper())
    @Volatile private var service: AccessibilityService? = null
    private var wm: WindowManager? = null
    private var frame: View? = null
    private var banner: TextView? = null
    private var flash: View? = null
    @Volatile var active: Boolean = false
        private set
    @Volatile var mode: String = ""
        private set
    private val actions = ArrayDeque<String>()
    private val expire = Runnable { clear("expired") }

    fun host(svc: AccessibilityService) { service = svc }

    private fun dp(c: Context, v: Int): Int =
        (v * c.resources.displayMetrics.density).toInt()

    @Synchronized
    fun signal(ctx: Context, state: String, modeIn: String, action: String) {
        main.post {
            when (state) {
                "start" -> {
                    mode = modeIn.ifEmpty { "foreground" }
                    actions.clear()
                    if (action.isNotEmpty()) actions.addLast(action)
                    show(ctx, flashNow = true)
                }
                "action" -> {
                    if (!active) { mode = modeIn.ifEmpty { "foreground" }; show(ctx, flashNow = true) }
                    if (action.isNotEmpty()) {
                        actions.addLast(action)
                        while (actions.size > MAX_ACTIONS) actions.removeFirst()
                    }
                    render()
                    postNotification(ctx)
                }
                "end" -> clear("end")
            }
            if (active) {
                main.removeCallbacks(expire)
                main.postDelayed(expire, EXPIRE_MS)
            }
            EventOutbox.record(ctx, "HANDSWATCH", JSONObject()
                .put("state", state).put("mode", mode)
                .put("active", active).put("actions", actions.size))
        }
    }

    private fun overlayParams(w: Int, h: Int, gravity: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            w, h,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply { this.gravity = gravity }

    private fun show(ctx: Context, flashNow: Boolean) {
        val svc = service ?: return
        if (wm == null) wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = ctx.resources.displayMetrics
        if (frame == null) {
            // Edge frame: full-screen, transparent center, bright
            // border — visible in peripheral vision, blocks nothing.
            val f = View(ctx).apply {
                background = GradientDrawable().apply {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(ctx, 6), Color.argb(220, 0, 229, 255))
                    cornerRadius = dp(ctx, 18).toFloat()
                }
                contentDescription = "Merlin is controlling this screen"
            }
            try {
                wm?.addView(f, overlayParams(dm.widthPixels, dm.heightPixels, Gravity.TOP or Gravity.START))
                frame = f
            } catch (e: Exception) { return }
        }
        if (banner == null) {
            val b = TextView(ctx).apply {
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(dp(ctx, 14), dp(ctx, 8), dp(ctx, 14), dp(ctx, 8))
                background = GradientDrawable().apply {
                    setColor(Color.argb(215, 8, 24, 32))
                    setStroke(dp(ctx, 1), Color.argb(255, 0, 229, 255))
                    cornerRadius = dp(ctx, 14).toFloat()
                }
            }
            val p = overlayParams(
                (dm.widthPixels * 0.92f).toInt(),
                WindowManager.LayoutParams.WRAP_CONTENT,
                Gravity.TOP or Gravity.CENTER_HORIZONTAL
            ).apply { y = dp(ctx, 36) }
            try { wm?.addView(b, p); banner = b } catch (e: Exception) { }
        }
        active = true
        render()
        postNotification(ctx)
        if (flashNow) flashOnce(ctx)
    }

    /** The flash: one brief full-screen wash, then gone. */
    private fun flashOnce(ctx: Context) {
        val dm = ctx.resources.displayMetrics
        val v = View(ctx).apply { setBackgroundColor(Color.argb(90, 0, 229, 255)) }
        try {
            wm?.addView(v, overlayParams(dm.widthPixels, dm.heightPixels, Gravity.TOP or Gravity.START))
            flash = v
            main.postDelayed({
                try { wm?.removeView(v) } catch (e: Exception) { }
                if (flash === v) flash = null
            }, 350)
        } catch (e: Exception) { }
    }

    /** Continual notification half (merged from the parallel
     *  ControlIndicator lane, 2026-12-22): one ongoing
     *  notification, fixed id, action list, cleared at end.
     *  Title matches notify.py's Termux route so whichever lane
     *  posts, Zachary sees one shape. */
    private fun postNotification(ctx: Context) {
        try {
            val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
            nm.createNotificationChannel(
                NotificationChannel("omni-control", "Merlin control",
                    NotificationManager.IMPORTANCE_LOW))
            val where = if (mode == "background")
                "Background display (VScreen)" else "Foreground screen"
            val body = where + " — actions completed:\n" +
                (actions.joinToString("\n") { "✓ $it" }.ifEmpty { "(starting)" })
            nm.notify(7301, Notification.Builder(ctx, "omni-control")
                .setContentTitle("Merlin is controlling")
                .setContentText(actions.lastOrNull() ?: where)
                .setStyle(Notification.BigTextStyle().bigText(body))
                .setSmallIcon(android.R.drawable.presence_online)
                .setOngoing(true).setOnlyAlertOnce(true).build())
        } catch (e: Exception) { }
    }

    private fun render() {
        val head = if (mode == "background")
            "◉ MERLIN — background display (VScreen)"
        else
            "◉ MERLIN — controlling foreground"
        val body = actions.joinToString("\n") { "✓ $it" }
        banner?.text = if (body.isEmpty()) head else "$head\n$body"
    }

    @Synchronized
    fun clear(why: String) {
        main.post {
            main.removeCallbacks(expire)
            try { frame?.let { wm?.removeView(it) } } catch (e: Exception) { }
            try { banner?.let { wm?.removeView(it) } } catch (e: Exception) { }
            try { flash?.let { wm?.removeView(it) } } catch (e: Exception) { }
            frame = null; banner = null; flash = null
            active = false; mode = ""; actions.clear()
            try {
                service?.getSystemService(NotificationManager::class.java)?.cancel(7301)
            } catch (e: Exception) { }
        }
    }
}

/** Broadcast trigger (rish/am lane). */
class HandsWatchReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        HandsWatch.signal(
            context,
            intent.getStringExtra("state") ?: "action",
            intent.getStringExtra("mode") ?: "foreground",
            intent.getStringExtra("action") ?: ""
        )
    }
}

/** Deep-link trigger (DroidPod open-url lane): fires and finishes
 *  immediately; translucent, no history, excluded from recents. */
class HandsWatchActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val u = intent?.data
        HandsWatch.signal(
            this,
            u?.getQueryParameter("state") ?: "action",
            u?.getQueryParameter("mode") ?: "foreground",
            u?.getQueryParameter("action") ?: ""
        )
        finish()
        overridePendingTransition(0, 0)
    }
}
