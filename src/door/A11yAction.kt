package com.zachery.omnidevient.door

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Path
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.hands.FusedReader
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * A11Y ACTION — the executing half of the accessibility organ
 * (v2.10.0). Everything here ACTS on the real display through the
 * bound service: the full global-action catalog, coordinate
 * gesture dispatch, and the screenshot API. Reading state is
 * A11yAwareness; verified node actions (click/set-text/scroll by
 * label) remain A11yEngine. This class never reads to decide —
 * callers pass intent, results report what the platform did.
 *
 * The Q23 line holds exactly as fitted: coordinate dispatch on
 * Zachary's real screen stays behind his word (prefs
 * `hands_real_word`, default off, set only from the face). This
 * build does not change that default or any consent. Global
 * actions and node actions are the organ's own verified operation
 * (Dream State A); screenshot is read-only pixels.
 */
object A11yAction {

    data class Result(val ok: Boolean, val detail: String)

    /**
     * The full global-action catalog the platform exposes
     * (verified against android-35 android.jar). An action the
     * device/API does not support returns false from
     * performGlobalAction and is reported as refused — presence
     * in this table is never dressed up as proof it works.
     */
    val GLOBAL_ACTIONS: Map<String, Int> = linkedMapOf(
        "BACK" to AccessibilityService.GLOBAL_ACTION_BACK,
        "HOME" to AccessibilityService.GLOBAL_ACTION_HOME,
        "RECENTS" to AccessibilityService.GLOBAL_ACTION_RECENTS,
        "NOTIFICATIONS" to AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS,
        "QUICK_SETTINGS" to AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS,
        "POWER_DIALOG" to AccessibilityService.GLOBAL_ACTION_POWER_DIALOG,
        "LOCK_SCREEN" to AccessibilityService.GLOBAL_ACTION_LOCK_SCREEN,
        "TAKE_SCREENSHOT" to AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT,
        "TOGGLE_SPLIT_SCREEN" to AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN,
        "DISMISS_NOTIFICATION_SHADE" to AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE,
        "ACCESSIBILITY_BUTTON" to AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_BUTTON,
        "ACCESSIBILITY_BUTTON_CHOOSER" to AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_BUTTON_CHOOSER,
        "ACCESSIBILITY_SHORTCUT" to AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_SHORTCUT,
        "ACCESSIBILITY_ALL_APPS" to AccessibilityService.GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS,
        "DPAD_UP" to AccessibilityService.GLOBAL_ACTION_DPAD_UP,
        "DPAD_DOWN" to AccessibilityService.GLOBAL_ACTION_DPAD_DOWN,
        "DPAD_LEFT" to AccessibilityService.GLOBAL_ACTION_DPAD_LEFT,
        "DPAD_RIGHT" to AccessibilityService.GLOBAL_ACTION_DPAD_RIGHT,
        "DPAD_CENTER" to AccessibilityService.GLOBAL_ACTION_DPAD_CENTER,
        "KEYCODE_HEADSETHOOK" to AccessibilityService.GLOBAL_ACTION_KEYCODE_HEADSETHOOK
    )

    fun global(context: Context, name: String): Result {
        val service = OmniAccessibilityService.instance
            ?: return Result(false, "accessibility service is not bound")
        val action = GLOBAL_ACTIONS[name.uppercase()]
            ?: return Result(false, "unknown global action '$name' (catalog: ${GLOBAL_ACTIONS.keys.joinToString(",")})")
        val acted = try { service.performGlobalAction(action) } catch (e: Exception) { false }
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "globalFull").put("name", name.uppercase()).put("accepted", acted))
        return Result(acted,
            if (acted) "global ${name.uppercase()} accepted by the platform"
            else "performGlobalAction(${name.uppercase()}) refused (unsupported here, or no window to act on)")
    }

    /** His Q23 word for the real screen. Read-only here; the face owns the flag. */
    fun realDisplayWordGiven(context: Context): Boolean =
        context.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)
            .getBoolean("hands_real_word", false)

    /**
     * One validated coordinate-gesture dispatch on the real
     * display. Validation (A11yCore, AOSP caps) runs BEFORE the
     * gate check so an invalid plan is named invalid even while
     * gated; the gate then decides whether anything moves.
     * Execution is proven by GestureResultCallback.onCompleted —
     * dispatchGesture()==true alone is only acceptance.
     * Multi-chunk plans belong to hands.Hands; this is the single
     * base-level dispatch primitive.
     */
    fun dispatchGesture(
        context: Context,
        strokes: List<A11yCore.StrokeSpec>,
        displayW: Int,
        displayH: Int,
        timeoutMs: Long = 5_000
    ): Result {
        val errors = A11yCore.validateGesture(strokes, displayW, displayH)
        if (errors.isNotEmpty()) {
            return Result(false, "gesture invalid, nothing dispatched: ${errors.joinToString("; ")}")
        }
        if (!realDisplayWordGiven(context)) {
            return Result(false,
                "GATED_NO_WORD: his word for the real screen has not been given; nothing dispatched")
        }
        val service = OmniAccessibilityService.instance
            ?: return Result(false, "accessibility service is not bound")
        val builder = GestureDescription.Builder()
        for (s in strokes) {
            val path = Path()
            path.moveTo(s.points[0].first, s.points[0].second)
            for (i in 1 until s.points.size) path.lineTo(s.points[i].first, s.points[i].second)
            builder.addStroke(GestureDescription.StrokeDescription(path, s.startMs, s.durationMs))
        }
        val latch = CountDownLatch(1)
        var completed = false
        var cancelled = false
        val accepted = try {
            service.dispatchGesture(
                builder.build(),
                object : AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription?) {
                        completed = true; latch.countDown()
                    }
                    override fun onCancelled(g: GestureDescription?) {
                        cancelled = true; latch.countDown()
                    }
                },
                Handler(Looper.getMainLooper())
            )
        } catch (e: Exception) {
            return Result(false, "dispatchGesture threw ${e.javaClass.simpleName}: ${e.message}")
        }
        val finished = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "gestureDispatch").put("strokes", strokes.size)
            .put("accepted", accepted).put("completed", completed).put("cancelled", cancelled))
        return when {
            !accepted -> Result(false, "dispatchGesture refused the gesture (not accepted)")
            completed -> Result(true, "gesture completed (callback-verified, ${strokes.size} strokes)")
            cancelled -> Result(false, "gesture accepted then cancelled by the platform")
            !finished -> Result(false, "gesture accepted; no completion callback within ${timeoutMs}ms (unverified)")
            else -> Result(false, "gesture accepted; callback state unknown (unverified)")
        }
    }

    data class ScreenshotResult(val bitmap: Bitmap?, val detail: String)

    /**
     * Screenshot of a display via the accessibility API (API 30+,
     * canTakeScreenshot). Guarded three ways — API level, bound
     * service, platform-reported capability — and every refusal
     * names which guard stopped it. Pixel capture itself is
     * FusedReader.screenshotDisplay (rate-limit retry, hardware
     * buffer handling), reused rather than duplicated.
     */
    fun screenshot(displayId: Int): ScreenshotResult {
        if (Build.VERSION.SDK_INT < 30) {
            return ScreenshotResult(null,
                "takeScreenshot needs API 30+; this device is API ${Build.VERSION.SDK_INT}")
        }
        val service = OmniAccessibilityService.instance
            ?: return ScreenshotResult(null, "accessibility service is not bound")
        val caps = A11yAwareness.capabilities()
        if (caps != null && !caps.takeScreenshot) {
            return ScreenshotResult(null,
                "platform reports canTakeScreenshot absent for the bound service")
        }
        val bmp = FusedReader.screenshotDisplay(service, displayId)
        return if (bmp != null) {
            ScreenshotResult(bmp, "screenshot captured (${bmp.width}x${bmp.height}, display $displayId)")
        } else {
            ScreenshotResult(null,
                "screenshot failed: ${FusedReader.lastScreenshotError.ifEmpty { "no error recorded" }}")
        }
    }
}
