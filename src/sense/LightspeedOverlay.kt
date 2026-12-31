package com.zachery.omnidevient.sense

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import com.zachery.omnidevient.door.OmniAccessibilityService

/**
 * LIGHTSPEED OVERLAY HOST (2026-12-23) — Android side of LightspeedCore.
 * Raw View touch spine (dispatch/intercept/onTouch, DOWN-first) instead of
 * Compose pointerInput: the mechanism that moves where MousePad didn't.
 * Geometric window set, all TYPE_ACCESSIBILITY_OVERLAY (2032), no overlay
 * permission. DEFAULT OFF: Zachary removed both floating widgets
 * 2026-12-23; this host attaches only when pref lightspeed_enabled=true
 * (his explicit opt-in), never on service connect by default.
 * Grade PARTIAL until S24 differential proof; Lightspeed stays installed.
 */
object LightspeedOverlay {
    @Volatile var attached = false; private set
    private var windows = mutableListOf<View>()
    private var wm: WindowManager? = null
    private var service: OmniAccessibilityService? = null
    private var failures = 0
    private val handler = Handler(Looper.getMainLooper())
    var lastAction: String = ""; private set
    var cloakOn: Boolean = false; private set

    fun enabled(ctx: Context): Boolean =
        ctx.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)
            .getBoolean("lightspeed_enabled", false)

    fun attachIfEnabled(svc: OmniAccessibilityService) {
        if (!enabled(svc)) { detach(); return }
        attach(svc)
    }

    @Synchronized
    fun attach(svc: OmniAccessibilityService) {
        if (attached) return
        service = svc
        val manager = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        wm = manager
        val dm = svc.resources.displayMetrics
        val specs = LightspeedCore.windowSet(dm.widthPixels, dm.heightPixels)
        // Only touchable strips + pill + sentinel attach in this lane;
        // fullscreen visual/sidebars attach when Cruise/Cockpit opens (owed).
        for (spec in specs) {
            if (spec.name.startsWith("visual") || spec.name.startsWith("sidebar") ||
                spec.name == "hud-topbar") continue
            val view: View = when {
                spec.name.startsWith("deflector") -> DeflectorView(svc,
                    if (spec.name.endsWith("left")) LightspeedCore.Edge.LEFT else LightspeedCore.Edge.RIGHT)
                spec.name == "hud-pill" -> HudPillView(svc)
                else -> View(svc) // 1x1 sentinel, NOT_TOUCHABLE
            }
            val lp = WindowManager.LayoutParams(
                spec.widthPx, spec.heightPx, LightspeedCore.TYPE_A11Y_OVERLAY,
                spec.flags, PixelFormat.TRANSLUCENT
            ).apply {
                gravity = when (spec.name) {
                    "deflector-left" -> Gravity.START or Gravity.CENTER_VERTICAL
                    "deflector-right" -> Gravity.END or Gravity.CENTER_VERTICAL
                    "hud-pill" -> Gravity.TOP or Gravity.CENTER_HORIZONTAL
                    else -> Gravity.TOP or Gravity.START
                }
            }
            try { manager.addView(view, lp); windows += view } catch (e: Exception) { failures++ }
        }
        attached = windows.isNotEmpty()
        scheduleWatchdog()
    }

    @Synchronized
    fun detach() {
        handler.removeCallbacksAndMessages(null)
        val manager = wm
        for (v in windows) try { manager?.removeView(v) } catch (e: Exception) { }
        windows.clear(); attached = false
    }

    private fun scheduleWatchdog() {
        handler.postDelayed({
            val svc = service ?: return@postDelayed
            val verdict = LightspeedCore.watchdog(
                serviceAlive = OmniAccessibilityService.instance != null,
                windowsAttached = windows.size, expectedWindows = 4,
                consecutiveFailures = failures)
            if (verdict.revive && enabled(svc)) {
                failures++
                val keep = service; detach(); if (keep != null) attach(keep)
            } else {
                if (!verdict.revive) failures = 0
                if (attached) scheduleWatchdog()
            }
        }, LightspeedCore.WATCHDOG_PERIOD_MS)
    }

    fun perform(action: LightspeedCore.OmniAction) {
        val svc = service ?: return
        lastAction = action.name
        when (action) {
            LightspeedCore.OmniAction.BACK ->
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            LightspeedCore.OmniAction.HOME ->
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
            LightspeedCore.OmniAction.RECENTS ->
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS)
            LightspeedCore.OmniAction.SPLIT_SCREEN ->
                svc.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            LightspeedCore.OmniAction.TOGGLE_CLOAK -> {
                cloakOn = !cloakOn
                writeSecureToggle(svc, "omni_master_cloak", if (cloakOn) 1 else 0)
            }
            // Cruise/Cockpit surfaces: spine + pick math proven in core;
            // full station UI is the owed next lane, named not faked.
            LightspeedCore.OmniAction.OPEN_CRUISE,
            LightspeedCore.OmniAction.OPEN_COCKPIT,
            LightspeedCore.OmniAction.NONE -> { }
        }
    }

    /** WRITE_SECURE_SETTINGS toggle with readback; returns read value or -1. */
    fun writeSecureToggle(ctx: Context, key: String, value: Int): Int {
        if (key !in LightspeedCore.SECURE_TOGGLES) return -1
        return try {
            Settings.Secure.putInt(ctx.contentResolver, key, value)
            Settings.Secure.getInt(ctx.contentResolver, key, -1)
        } catch (e: Exception) { -1 }
    }

    /** Bot Macro replay: clamped stroke, completion/cancellation proof. */
    fun replayMacro(stroke: LightspeedCore.MacroStroke, onDone: (Boolean, String) -> Unit) {
        val svc = service ?: run { onDone(false, "service not bound"); return }
        if (stroke.points.isEmpty()) { onDone(false, "empty stroke"); return }
        val path = Path()
        path.moveTo(stroke.points[0].first, stroke.points[0].second)
        for (i in 1 until stroke.points.size) path.lineTo(stroke.points[i].first, stroke.points[i].second)
        if (stroke.points.size == 1) path.lineTo(stroke.points[0].first + 1f, stroke.points[0].second)
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, stroke.startMs, stroke.durationMs))
            .build()
        val accepted = svc.dispatchGesture(gesture,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(g: GestureDescription?) = onDone(true, "completed")
                override fun onCancelled(g: GestureDescription?) = onDone(false, "cancelled")
            }, handler)
        if (!accepted) onDone(false, "rejected immediately")
    }

    /** Raw touch spine view: DOWN recorded first, slop classifies after. */
    open class SpineView(ctx: Context) : FrameLayout(ctx) {
        protected val slop: Int = ViewConfiguration.get(ctx).scaledTouchSlop
        protected var state = LightspeedCore.SpineState()
        protected var tracker: VelocityTracker? = null
        var onVerdict: ((LightspeedCore.SpineVerdict, Float, Float) -> Unit)? = null

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    state = LightspeedCore.spineDown(ev.rawX, ev.rawY, ev.eventTime)
                    tracker?.recycle(); tracker = VelocityTracker.obtain()
                    tracker?.addMovement(ev)
                }
                MotionEvent.ACTION_MOVE -> {
                    tracker?.addMovement(ev)
                    state = LightspeedCore.spineMove(state, ev.rawX, ev.rawY, slop)
                }
                MotionEvent.ACTION_UP -> {
                    tracker?.addMovement(ev)
                    val verdict = LightspeedCore.spineUp(state, ev.rawX, ev.rawY, ev.eventTime,
                        LightspeedCore.tapRadiusPx(resources.displayMetrics.density, slop))
                    onVerdict?.invoke(verdict, ev.rawX, ev.rawY)
                    state = LightspeedCore.SpineState()
                    tracker?.recycle(); tracker = null
                }
                MotionEvent.ACTION_CANCEL -> {
                    onVerdict?.invoke(LightspeedCore.SpineVerdict.CANCELLED, ev.rawX, ev.rawY)
                    state = LightspeedCore.SpineState()
                    tracker?.recycle(); tracker = null
                }
            }
            return super.dispatchTouchEvent(ev)
        }
        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean =
            state.phase != LightspeedCore.SpinePhase.IDLE
        override fun onTouchEvent(ev: MotionEvent): Boolean = true
    }

    class DeflectorView(ctx: Context, private val edge: LightspeedCore.Edge) : SpineView(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(90, 0, 255, 200) }
        init {
            onVerdict = { verdict, _, _ -> perform(LightspeedCore.deflectorAction(edge, verdict)) }
        }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 18f, 18f, paint)
        }
    }

    class HudPillView(ctx: Context) : SpineView(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(160, 20, 20, 30) }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = 36f; textAlign = Paint.Align.CENTER
        }
        init { onVerdict = { verdict, _, _ ->
            if (verdict == LightspeedCore.SpineVerdict.TAP)
                perform(LightspeedCore.OmniAction.OPEN_CRUISE)
            invalidate()
        } }
        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 36f, 36f, paint)
            val hud = LightspeedCore.hudFor(
                LightspeedCore.OmniAction.values().firstOrNull { it.name == lastAction }
                    ?: LightspeedCore.OmniAction.NONE, cloakOn)
            canvas.drawText(hud.pillText.ifEmpty { "Omni" }, width / 2f, height / 2f + 12f, textPaint)
        }
    }
}
