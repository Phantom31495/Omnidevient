package com.zachery.omnidevient.sense

import android.accessibilityservice.AccessibilityService
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.WindowManager
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.zachery.omnidevient.door.OmniAccessibilityService
import kotlinx.coroutines.delay
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * MOUSE PAD — touchpad joystick + expandable mouse keys
 * (Zachary's order 2026-12-16 21:30 CST). Compose + 3D to match
 * the Sense wheel. The centre stick moves a visible cursor
 * overlay; LC/RC/Wheel/Extra1/Extra2 act at the cursor with
 * real UI interaction via the accessibility service's
 * dispatchGesture — Zachary's own hand driving his own input
 * device, so the agent-lane real-display gate does not apply.
 *
 * System-settings mapping (read live 2026-12-16, S24):
 *  LC     -> pointer_speed=-2, mouse_pointer_color, size_step
 *  RC     -> mouse_secondary_button_option=1, _app=null
 *            (dumpsys input: Mouse button behavior S/T/B/F=1/3/2/4)
 *  Wheel  -> mouse_scrolling_speed=7,
 *            touchpad_scrolling_direction=1
 *  Extra1 -> mouse_additional_1_option=2,
 *            mouse_additional_1_app=YouTube HomeActivity
 *  Extra2 -> NO mouse_additional_2_* exists in system settings
 *            (verified absent); mapped to the closest real
 *            system action (Back/Recents/Home global actions),
 *            divergence named in the expand panel.
 *  Stick speed also honours accessibility_mouse_keys_max_speed
 *  and _acceleration (Android mouse-keys settings).
 * Expand panels read/write those real Settings.System/Secure
 * values — no fake local copies.
 */
object PadCfg {
    var deadzonePct by mutableIntStateOf(18)
    var padSizeDp by mutableIntStateOf(168)
    var padShape by mutableStateOf("circle")
    var glowPct by mutableIntStateOf(70)
    var darkenPct by mutableIntStateOf(55)
    var tapWindowMs by mutableIntStateOf(450)
    // resting-circle offset from bottom-right corner, dp
    var restXDp by mutableIntStateOf(18)
    var restYDp by mutableIntStateOf(96)
    var sensitivityPct by mutableIntStateOf(100)
    var curveExpX10 by mutableIntStateOf(16)
    // GUI fix 2026-12-23: rest circle shows by default. Before
    // this, MousePad only attached via Sense wheel cat:mouse
    // toggle, so after every update/reboot it simply was not
    // there (Zachary: "it doesn't show up"). Persisted so his
    // explicit hide sticks across restarts.
    var enabled by mutableStateOf(false) // REMOVED 2026-12-23: floating MousePad off by default
    private var loaded = false
    fun load(ctx: Context) {
        if (loaded) return; loaded = true
        val prefs = ctx.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)
        deadzonePct = prefs.getInt("pad_deadzone_pct", 18)
        padSizeDp = prefs.getInt("pad_size_dp", 168)
        padShape = prefs.getString("pad_shape", "circle") ?: "circle"
        glowPct = prefs.getInt("pad_glow_pct", 70)
        darkenPct = prefs.getInt("pad_darken_pct", 55)
        tapWindowMs = prefs.getInt("pad_tap_window_ms", 450)
        restXDp = prefs.getInt("pad_rest_x_dp", 18)
        restYDp = prefs.getInt("pad_rest_y_dp", 96)
        sensitivityPct = prefs.getInt("pad_sensitivity_pct", 100)
        curveExpX10 = prefs.getInt("pad_curve_exp_x10", 16)
        enabled = prefs.getBoolean("pad_enabled", false)
    }
    fun save(ctx: Context) {
        ctx.getSharedPreferences("omnidevient", Context.MODE_PRIVATE).edit()
            .putInt("pad_deadzone_pct", PadCfg.deadzonePct)
            .putInt("pad_size_dp", PadCfg.padSizeDp).putString("pad_shape", PadCfg.padShape)
            .putInt("pad_glow_pct", PadCfg.glowPct).putInt("pad_darken_pct", PadCfg.darkenPct)
            .putInt("pad_tap_window_ms", PadCfg.tapWindowMs)
            .putInt("pad_rest_x_dp", PadCfg.restXDp)
            .putInt("pad_rest_y_dp", PadCfg.restYDp)
            .putInt("pad_sensitivity_pct", PadCfg.sensitivityPct)
            .putInt("pad_curve_exp_x10", PadCfg.curveExpX10)
            .putBoolean("pad_enabled", PadCfg.enabled).apply()
    }
}


// Hidden @hide settings keys throw SecurityException on read (S+);
// guard every access, fall back to documented default (2026-12-16).
private fun safeGetInt(ctx: Context, key: String, def: Int): Int =
    try { Settings.System.getInt(ctx.contentResolver, key, def) }
    catch (e: Exception) { def }
private fun safePutInt(ctx: Context, key: String, v: Int) {
    try { Settings.System.putInt(ctx.contentResolver, key, v) } catch (e: Exception) { }
}

object MousePad {

    private var wm: WindowManager? = null
    private var padView: ComposeHostView? = null
    private var cursorView: ComposeHostView? = null
    private var padParams: WindowManager.LayoutParams? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    @Volatile var attached: Boolean = false
        private set

    // cursor position in display px, centre start
    var cursorX by mutableFloatStateOf(540f)
    var cursorY by mutableFloatStateOf(900f)
    var cursorColor by mutableIntStateOf(0xFFFE887C.toInt())
    var lastAction by mutableStateOf("pad ready")
    // Zachary 2026-12-16 23:36: at rest just a little circle
    // bottom-right; finger down pops the full pad UI up.
    var popped by mutableStateOf(false)

    /** Resize the pad window: 64dp resting circle anchored
     *  bottom-right, or the full pad sheet. */
    fun applyWindowShape(ctx: Context) {
        val p = padParams ?: return
        if (popped) {
            p.width = WindowManager.LayoutParams.MATCH_PARENT
            p.height = dp(ctx, 540)
            p.gravity = Gravity.BOTTOM or Gravity.START
            p.x = 0; p.y = dp(ctx, 24)
        } else {
            p.width = dp(ctx, 64); p.height = dp(ctx, 64)
            p.gravity = Gravity.BOTTOM or Gravity.END
            p.x = dp(ctx, PadCfg.restXDp); p.y = dp(ctx, PadCfg.restYDp)
        }
        try { wm?.updateViewLayout(padView, p) } catch (e: Exception) { }
    }

    private fun dp(c: Context, v: Int): Int =
        (v * c.resources.displayMetrics.density).toInt()

    // REMOVED 2026-12-23 (Zachary: "remove both floating widgets",
    // cursor doesn't move): MousePad overlay + rest circle + cursor
    // must NOT attach/show on boot, service connect, update, deep
    // link, or Sense-wheel toggle. Pad/traversal code retained
    // dormant/excisable; toggle/attachIfEnabled/attach are the
    // choke points and force persisted pad_enabled=false.
    fun toggle(svc: AccessibilityService) {
        PadCfg.load(svc)
        PadCfg.enabled = false; PadCfg.save(svc); detach()
        lastAction = "MousePad removed 2026-12-23; not attached"
    }

    /** Service-connect entry: show the rest circle unless
     *  Zachary explicitly hid it. Also heals stale state —
     *  if a previous service instance died without detach
     *  (update/reboot), `attached` lied and toggle no-opped. */
    fun attachIfEnabled(svc: AccessibilityService) {
        PadCfg.load(svc)
        PadCfg.enabled = false; PadCfg.save(svc); detach()
    }

    fun attach(svc: AccessibilityService) {
        // REMOVED 2026-12-23: hard gate, see toggle().
        PadCfg.load(svc); PadCfg.enabled = false; PadCfg.save(svc); detach(); return
        @Suppress("UNREACHABLE_CODE")
        if (attached && padView?.windowToken != null) return
        if (attached) detach()
        val ctx: Context = svc
        wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = ctx.resources.displayMetrics
        cursorX = dm.widthPixels / 2f
        cursorY = dm.heightPixels * 0.38f
        cursorColor = Settings.System.getInt(
            ctx.contentResolver, "mouse_pointer_color", 0xFFFE887C.toInt())

        val cursor = ComposeHostView(ctx) { CursorGlyph() }
        cursorView = cursor
        val cSize = dp(ctx, 44)
        cursorParams = WindowManager.LayoutParams(
            cSize, cSize,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = cursorX.toInt(); y = cursorY.toInt()
        }

        PadCfg.load(ctx)
        popped = false
        val pad = ComposeHostView(ctx) { PadSurface(ctx) }
        padView = pad
        padParams = WindowManager.LayoutParams(
            dp(ctx, 64), dp(ctx, 64),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.END
            x = dp(ctx, PadCfg.restXDp); y = dp(ctx, PadCfg.restYDp)
        }
        try {
            wm?.addView(cursor, cursorParams)
            wm?.addView(pad, padParams)
            attached = true
        } catch (e: Exception) {
            lastAction = "attach failed: ${e.message}"
            detach()
        }
    }

    fun detach() {
        try { padView?.let { wm?.removeView(it) } } catch (e: Exception) { }
        try { cursorView?.let { wm?.removeView(it) } } catch (e: Exception) { }
        padView = null; cursorView = null; wm = null
        attached = false
    }

    private fun moveCursor(dx: Float, dy: Float, ctx: Context) {
        val dm = ctx.resources.displayMetrics
        cursorX = (cursorX + dx).coerceIn(0f, dm.widthPixels - 1f)
        cursorY = (cursorY + dy).coerceIn(0f, dm.heightPixels - 1f)
        val p = cursorParams ?: return
        p.x = cursorX.toInt(); p.y = cursorY.toInt()
        try { wm?.updateViewLayout(cursorView, p) } catch (e: Exception) { }
    }

    // ---- real interaction at the cursor ----
    private fun gesture(points: List<Pair<Float, Float>>, durationMs: Long,
                        what: String) {
        val svc = OmniAccessibilityService.instance
        if (svc == null) { lastAction = "$what: accessibility not bound"; return }
        val path = Path()
        path.moveTo(points[0].first, points[0].second)
        for (i in 1 until points.size) path.lineTo(points[i].first, points[i].second)
        val desc = android.accessibilityservice.GestureDescription.Builder()
            .addStroke(android.accessibilityservice.GestureDescription
                .StrokeDescription(path, 0, durationMs))
            .build()
        val ok = svc.dispatchGesture(desc,
            object : AccessibilityService.GestureResultCallback() {
                override fun onCompleted(
                    g: android.accessibilityservice.GestureDescription?) {
                    lastAction = "$what completed @${cursorX.toInt()},${cursorY.toInt()}"
                }
                override fun onCancelled(
                    g: android.accessibilityservice.GestureDescription?) {
                    lastAction = "$what cancelled by platform"
                }
            }, Handler(Looper.getMainLooper()))
        if (!ok) lastAction = "$what refused by platform"
    }

    fun leftClick() = gesture(listOf(cursorX to cursorY), 60, "LC")
    fun rightClick() = gesture(listOf(cursorX to cursorY), 650, "RC long-press")
    fun middleClick() = gesture(listOf(cursorX to cursorY), 60, "Wheel click")
    fun dragFromTo(x0: Float, y0: Float) =
        gesture(listOf(x0 to y0, cursorX to cursorY), 450, "LC drag")
    fun scroll(ctx: Context, dy: Float) {
        val speed = safeGetInt(ctx, "mouse_scrolling_speed", 7)
        val dir = safeGetInt(ctx, "touchpad_scrolling_direction", 1)
        val amount = dy * (0.6f + speed * 0.18f) * if (dir == 1) 1f else -1f
        gesture(listOf(cursorX to cursorY, cursorX to cursorY - amount),
            220, "Wheel scroll")
    }

    fun extra1(ctx: Context) {
        val app = Settings.System.getString(
            ctx.contentResolver, "mouse_additional_1_app")
        val option = Settings.System.getInt(
            ctx.contentResolver, "mouse_additional_1_option", -1)
        if (app != null && app.contains("/")) {
            val cn = ComponentName.unflattenFromString(app)
            if (cn != null) {
                try {
                    ctx.startActivity(Intent(Intent.ACTION_MAIN)
                        .setComponent(cn)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    lastAction = "Extra1 (option=$option) opened ${cn.packageName}"
                    return
                } catch (e: Exception) {
                    lastAction = "Extra1 launch failed: ${e.message}"
                    return
                }
            }
        }
        lastAction = "Extra1: no app set in mouse_additional_1_app"
    }

    fun extra2(action: Int) {
        val svc = OmniAccessibilityService.instance
        if (svc == null) { lastAction = "Extra2: accessibility not bound"; return }
        val ok = svc.performGlobalAction(action)
        lastAction = "Extra2 global action $action ${if (ok) "done" else "refused"}"
    }

    // ---- Compose surfaces ----
    @Composable
    private fun CursorGlyph() {
        val color = Color(cursorColor)
        Canvas(Modifier.fillMaxSize()) {
            val p = ComposePath().apply {
                moveTo(2f, 2f)
                lineTo(2f, size.height * 0.78f)
                lineTo(size.width * 0.30f, size.height * 0.58f)
                lineTo(size.width * 0.48f, size.height * 0.95f)
                lineTo(size.width * 0.64f, size.height * 0.88f)
                lineTo(size.width * 0.46f, size.height * 0.52f)
                lineTo(size.width * 0.78f, size.height * 0.52f)
                close()
            }
            drawPath(p, Color.Black.copy(alpha = 0.55f))
            // offset copy as outline/shadow, then coloured face
            drawPath(p, color)
            drawPath(p, Color.White,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.5f))
        }
    }

    /** Resting state (Zachary 23:36): just a little circle
     *  bottom-right. Finger down pops the full pad up;
     *  drag repositions the circle (persisted). */
    @Composable
    private fun RestCircle(ctx: Context) {
        var pressed by mutableStateOf(false)
        var moveMode by mutableStateOf(false)
        Box(Modifier.fillMaxSize().shadow(12.dp, CircleShape)
            .clip(CircleShape)
            .background(Brush.radialGradient(listOf(
                if (pressed) Color(0xFF00E676) else Color(0xFF7C3AED),
                Color(0xFF3B1470), Color(0xFF1E0845))))
            .pointerInput(Unit) {
                // RAW press (v2.12.3 root-cause fix): detectDragGestures
                // waited for touch slop, so finger-down/tap never popped
                // the pad. onPress fires on the down event itself.
                // Long-press = explicit move mode (locked otherwise).
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = {
                        popped = true; applyWindowShape(ctx)
                        lastAction = "pad popped up (locked stick)"
                    },
                    onLongPress = {
                        moveMode = true
                        lastAction = "move mode: drag circle, release to lock"
                    })
            }
            .pointerInput(Unit) {
                detectDragGestures(
                    onDragEnd = { if (moveMode) { moveMode = false; PadCfg.save(ctx)
                        lastAction = "circle locked at ${PadCfg.restXDp},${PadCfg.restYDp}dp" } },
                    onDragCancel = { moveMode = false }
                ) { change, drag ->
                    if (moveMode) {
                        change.consume()
                        val dens = ctx.resources.displayMetrics.density
                        PadCfg.restXDp = (PadCfg.restXDp -
                            (drag.x / dens).roundToInt()).coerceIn(0, 320)
                        PadCfg.restYDp = (PadCfg.restYDp -
                            (drag.y / dens).roundToInt()).coerceIn(0, 640)
                        applyWindowShape(ctx)
                    }
                }
            },
            contentAlignment = Alignment.Center) {
            Text("◉", color = Color(0xFF00E676), fontSize = 28.sp,
                fontWeight = FontWeight.Bold)
        }
    }

    @Composable
    private fun PadSurface(ctx: Context) {
        var expandedKey by mutableStateOf<String?>(null)
        PadCfg.load(ctx)
        var touching by mutableStateOf(false)
        var dragOut by mutableStateOf(false)
        var tapCount by mutableIntStateOf(0)
        var lastTapMs by mutableStateOf(0L)
        var text4 by mutableStateOf(
            ctx.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)
                .getString("mousepad_text4", "Copy") ?: "Copy")
        LaunchedEffect(tapCount) {
            if (tapCount == 0) return@LaunchedEffect
            delay(520)
            val count = tapCount
            tapCount = 0
            if (count == 1) {
                val dm = ctx.resources.displayMetrics
                cursorX = dm.widthPixels / 2f
                cursorY = dm.heightPixels * 0.38f
                moveCursor(0f, 0f, ctx)
                lastAction = "tap1: cursor recentered"
            } else {
                lastAction = TapContext.fire(ctx, count.coerceAtMost(4), text4)
            }
        }
        var stick by mutableStateOf(Offset.Zero)
        var rawTouch by mutableStateOf("no touch yet")
        // floating-origin thumbstick state (px, stick-local):
        // base anchors where the thumb lands, nub clamps to
        // Rmax, base follows past the rim (adaptive drift)
        var stickOrigin by mutableStateOf<Offset?>(null)
        var nubPos by mutableStateOf<Offset?>(null)
        var lastStickReleaseMs by mutableStateOf(0L)
        LaunchedEffect(lastStickReleaseMs) {
            if (lastStickReleaseMs == 0L) return@LaunchedEffect
            delay(6000)
            if (popped && !touching) {
                popped = false; applyWindowShape(ctx)
                lastAction = "pad resting — tap circle to pop up"
            }
        }
        var lcDragStart by mutableStateOf<Pair<Float, Float>?>(null)
        var x2Action by mutableIntStateOf(AccessibilityService.GLOBAL_ACTION_BACK)

        // stick velocity loop: LaunchedEffect(Unit) — keying on
        // stick cancelled/restarted the loop on every move event
        // (v2.12.3 root-cause fix). Settings reads guarded: hidden
        // keys throw SecurityException (mouse_scrolling_speed crash
        // 2026-12-16 23:36), unguarded reads killed this loop.
        LaunchedEffect(Unit) {
            while (true) {
                val st = stick
                if (st != Offset.Zero) {
                    val pointerSpeed = safeGetInt(ctx, "pointer_speed", -2)
                    val maxSpeed = try { Settings.Secure.getInt(
                        ctx.contentResolver,
                        "accessibility_mouse_keys_max_speed", 6) }
                        catch (e: Exception) { 6 }
                    val accel = try { Settings.Secure.getFloat(
                        ctx.contentResolver,
                        "accessibility_mouse_keys_acceleration", 0.5f) }
                        catch (e: Exception) { 0.5f }
                    val mag = hypot(st.x, st.y).coerceAtMost(1f)
                    val base = (14f + (pointerSpeed + 7) * 2.2f) *
                        (0.5f + maxSpeed / 12f) * (0.6f + accel)
                    val v = base * (PadCfg.sensitivityPct / 100f) *
                        Math.pow(mag.toDouble(),
                            PadCfg.curveExpX10 / 10.0).toFloat()
                    if (mag > 0.02f) moveCursor(st.x / mag * v, st.y / mag * v, ctx)
                }
                delay(16)
            }
        }

        if (!popped) { RestCircle(ctx); return }
        Column(
            Modifier.fillMaxSize().padding(horizontal = 14.dp)
                .shadow(18.dp, RoundedCornerShape(28.dp))
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.verticalGradient(listOf(
                    Color(0xFF2A0A4A), Color(0xFF12042B), Color(0xFF07010F))))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // TOP TAP ZONE: quick 2/3/4 taps fire context
            // functions; single tap recenters the cursor.
            Row(Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Brush.horizontalGradient(listOf(
                    Color(0xFF3B1470), Color(0xFF1E0845))))
                .background(
                    if (dragOut) Color.Black.copy(alpha = PadCfg.darkenPct / 100f)
                    else if (touching)
                        Color(0xFF00E676).copy(alpha = PadCfg.glowPct / 200f)
                    else Color.Transparent)
                .pointerInput(PadCfg.deadzonePct, PadCfg.padSizeDp) {
                    var downPos = Offset.Zero
                    detectTapGestures(
                        onPress = { offset ->
                            downPos = offset
                            touching = true; dragOut = false
                            try { awaitRelease() } finally {
                                touching = false; dragOut = false
                            }
                        },
                        onTap = {
                            val now = System.currentTimeMillis()
                            tapCount = if (now - lastTapMs < PadCfg.tapWindowMs)
                                (tapCount + 1).coerceAtMost(4) else 1
                            lastTapMs = now
                        })
                }
                .pointerInput(PadCfg.deadzonePct, PadCfg.padSizeDp) {
                    // movement past deadzone radius (% of pad
                    // radius) = drag: darken + cancel tap count;
                    // back inside restores tap state
                    detectDragGestures(
                        onDragStart = { touching = true },
                        onDragEnd = { touching = false; dragOut = false },
                        onDragCancel = { touching = false; dragOut = false }
                    ) { change, _ ->
                        val dzPx = PadCfg.padSizeDp.dp.toPx() / 2f *
                            PadCfg.deadzonePct / 100f
                        val d = hypot(
                            change.position.x - change.previousPosition.x +
                                (change.position.x - size.width / 2f) * 0f,
                            change.position.y - size.height / 2f)
                        dragOut = d > dzPx
                        if (dragOut) tapCount = 0
                    }
                }.padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically) {
                Text("MOUSE PAD · tap ×2 ×3 ×4", color = Color.White,
                    fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (i in 1..4) {
                        Box(Modifier.size(16.dp).clip(CircleShape)
                            .background(if (i <= tapCount)
                                Color(0xFF00E676) else Color(0xFF07010F)))
                    }
                }
                Text("TAP ▾", color = Color(0xFF00E676), fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        expandedKey = if (expandedKey == "TAP") null else "TAP"
                    }.padding(6.dp))
                Text("✕", color = Color.White, fontSize = 20.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable {
                        popped = false; applyWindowShape(ctx)
                        lastAction = "pad resting — tap circle to pop up"
                    }.padding(6.dp))
            }
            Text(lastAction, color = Color(0xFF00E676), fontSize = 12.sp,
                fontWeight = FontWeight.Bold)
            Text("stick x=%.2f y=%.2f mag=%.2f %s cursor=%d,%d".format(
                    stick.x, stick.y, hypot(stick.x, stick.y),
                    when { dragOut -> "DRAG"; touching -> "TOUCH"
                        else -> "idle" },
                    cursorX.toInt(), cursorY.toInt()) + "  " + rawTouch,
                color = Color.White, fontSize = 12.sp,
                fontWeight = FontWeight.Bold)
            // FOCUS TRAVERSAL controls (Switch/TalkBack mechanism):
            // NEXT/PREV = Tab cycle, arrows = directional jump,
            // OK = activate node, hold OK = long-click.
            Text(FocusTraversal.status, color = Color(0xFF7DD3FC),
                fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                TravKey("◀ PREV") { FocusTraversal.prev(ctx) }
                TravKey("▲") { FocusTraversal.move(ctx, FocusCore.Dir.UP) }
                TravKey("▼") { FocusTraversal.move(ctx, FocusCore.Dir.DOWN) }
                TravKey("◁") { FocusTraversal.move(ctx, FocusCore.Dir.LEFT) }
                TravKey("▷") { FocusTraversal.move(ctx, FocusCore.Dir.RIGHT) }
                TravKey("NEXT ▶") { FocusTraversal.next(ctx) }
            }
            Row(Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly) {
                TravKey("OK activate") { FocusTraversal.activate(ctx) }
                TravKey("OK long") { FocusTraversal.activate(ctx, long = true) }
                TravKey("Back") { FocusTraversal.global(
                    AccessibilityService.GLOBAL_ACTION_BACK, "Back") }
                TravKey("Home") { FocusTraversal.global(
                    AccessibilityService.GLOBAL_ACTION_HOME, "Home") }
                TravKey("Recents") { FocusTraversal.global(
                    AccessibilityService.GLOBAL_ACTION_RECENTS, "Recents") }
            }
            if (expandedKey != null) {
                ExpandPanel(ctx, expandedKey!!, x2Action, text4, { x2Action = it }) { v -> text4 = v; ctx.getSharedPreferences("omnidevient", Context.MODE_PRIVATE).edit().putString("mousepad_text4", v).apply() }
            }
            // MOUSE-SHAPED LAYOUT (Zachary 23:38): LC/RC side
            // by side above the stick like mouse buttons, X1/X2
            // dropdowns on the right, Wheel dropdown bottom.
            Column(Modifier.fillMaxWidth().weight(1f),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly) {
                    MouseKey("LC", expandedKey == "LC",
                        onTap = { leftClick() },
                        onLong = {
                            lcDragStart = cursorX to cursorY
                            lastAction = "LC drag armed — move stick, tap LC to drop"
                        },
                        onExpand = {
                            expandedKey = if (expandedKey == "LC") null else "LC"
                        })
                    MouseKey("RC", expandedKey == "RC",
                        onTap = { rightClick() }, onLong = { rightClick() },
                        onExpand = {
                            expandedKey = if (expandedKey == "RC") null else "RC"
                        })
                }
                Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically) {
            val stickShape = when (PadCfg.padShape) {
                "square" -> RoundedCornerShape(36.dp)
                "oval" -> RoundedCornerShape(percent = 50)
                else -> CircleShape
            }
            Box(Modifier.size(
                    width = PadCfg.padSizeDp.dp,
                    height = if (PadCfg.padShape == "oval")
                        (PadCfg.padSizeDp * 0.78f).dp else PadCfg.padSizeDp.dp)
                .shadow(14.dp, stickShape)
                .clip(stickShape)
                .background(Brush.radialGradient(listOf(
                    Color(0xFF3B1470), Color(0xFF12042B),
                    Color(0xFF07010F))))
                .background(
                    if (dragOut)
                        Color.Black.copy(alpha = PadCfg.darkenPct / 100f)
                    else if (touching)
                        Color(0xFF00E676).copy(alpha = PadCfg.glowPct / 200f)
                    else Color.Transparent)
                .pointerInput(PadCfg.deadzonePct) {
                    // LOCKED-IN-PLACE stick (Zachary 2026-12-17):
                    // base fixed at pad centre, never floats/drifts.
                    // RAW pointer events, no touch-slop gate —
                    // detectDragGestures swallowed small movements
                    // and finger-down, so input read as dead.
                    // Every down/move/up updates readout instantly.
                    awaitPointerEventScope {
                        while (true) {
                            val down = awaitPointerEvent().changes
                                .firstOrNull { it.pressed } ?: continue
                            val centre = Offset(size.width / 2f,
                                size.height / 2f)
                            val rMax = minOf(size.width, size.height) / 2f * 0.82f
                            touching = true
                            var change = down
                            while (change.pressed) {
                                val v = change.position - centre
                                val len = hypot(v.x, v.y)
                                val clamped = if (len > rMax && len > 0f)
                                    v / len * rMax else v
                                nubPos = centre + clamped
                                val norm = (len / rMax).coerceAtMost(1f)
                                val dz = PadCfg.deadzonePct / 100f
                                dragOut = norm > dz
                                if (dragOut) tapCount = 0
                                val scaled = if (norm <= dz) 0f
                                    else (norm - dz) / (1f - dz)
                                stick = if (len > 0f && scaled > 0f)
                                    v / len * scaled else Offset.Zero
                                rawTouch = "TOUCH ${change.position.x.toInt()}," +
                                    "${change.position.y.toInt()} " +
                                    (if (dragOut) "DRAG" else "in-deadzone")
                                change.consume()
                                change = awaitPointerEvent().changes
                                    .firstOrNull { it.id == down.id }
                                    ?: break
                            }
                            stick = Offset.Zero
                            nubPos = null
                            touching = false; dragOut = false
                            rawTouch = "released"
                            lastStickReleaseMs = System.currentTimeMillis()
                        }
                    }
                },
                contentAlignment = Alignment.Center) {
                Canvas(Modifier.fillMaxSize()) {
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val origin = c // locked base
                    val rMax = minOf(size.width, size.height) / 2f * 0.82f
                    val dz = PadCfg.deadzonePct / 100f
                    // rim + deadzone rings around the
                    // floating origin
                    drawCircle(Color(0xFF7C3AED), rMax, origin,
                        style = androidx.compose.ui.graphics
                            .drawscope.Stroke(width = 3f))
                    drawCircle(
                        if (dragOut) Color(0xFFFF6B5E)
                            else Color(0xFF00E676),
                        rMax * dz, origin,
                        style = androidx.compose.ui.graphics
                            .drawscope.Stroke(width = 3f))
                }
                Box(Modifier.offset {
                    val c = Offset(
                        PadCfg.padSizeDp.dp.toPx() / 2f,
                        (if (PadCfg.padShape == "oval")
                            PadCfg.padSizeDp * 0.78f
                            else PadCfg.padSizeDp.toFloat()).dp.toPx() / 2f)
                    val n = nubPos ?: c
                    IntOffset((n.x - c.x).roundToInt(),
                        (n.y - c.y).roundToInt())
                }.size(64.dp).shadow(10.dp, CircleShape).clip(CircleShape)
                    .background(Brush.radialGradient(listOf(
                        if (touching && !dragOut) Color(0xFF00E676)
                            else Color(0xFF7C3AED),
                        Color(0xFF3B1470), Color(0xFF1E0845)))),
                    contentAlignment = Alignment.Center) {
                    Text("◉", color = Color(0xFF00E676), fontSize = 26.sp,
                        fontWeight = FontWeight.Bold)
                }
            }
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        MouseKey("X1 ▾", expandedKey == "X1", small = true,
                            onTap = { extra1(ctx) }, onLong = { extra1(ctx) },
                            onExpand = {
                                expandedKey =
                                    if (expandedKey == "X1") null else "X1"
                            })
                        MouseKey("X2 ▾", expandedKey == "X2", small = true,
                            onTap = { extra2(x2Action) },
                            onLong = { extra2(x2Action) },
                            onExpand = {
                                expandedKey =
                                    if (expandedKey == "X2") null else "X2"
                            })
                    }
                }
                Row(Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.Center) {
                    WheelKey(expandedKey == "Wheel",
                        onTap = { middleClick() },
                        onScroll = { dy -> scroll(ctx, dy) },
                        onExpand = {
                            expandedKey =
                                if (expandedKey == "Wheel") null else "Wheel"
                        })
                    Text("Wheel ▾", color = Color.White, fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            expandedKey =
                                if (expandedKey == "Wheel") null else "Wheel"
                        }.padding(10.dp))
                }
            }

            if (lcDragStart != null) {
                Text("LC drag armed from ${lcDragStart!!.first.toInt()}," +
                    "${lcDragStart!!.second.toInt()} — tap here to drop",
                    color = Color.Black, fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color(0xFF00E676))
                        .clickable {
                            val s = lcDragStart!!
                            lcDragStart = null
                            dragFromTo(s.first, s.second)
                        }.padding(10.dp))
            }
        }
    }

    @Composable
    private fun TravKey(label: String, onTap: () -> Unit) {
        Text(label, color = Color.Black, fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF7DD3FC))
                .pointerInput(label) { detectTapGestures(onTap = { onTap() }) }
                .padding(horizontal = 10.dp, vertical = 9.dp))
    }

    @Composable
    private fun MouseKey(label: String, expanded: Boolean, small: Boolean = false,
                         onTap: () -> Unit, onLong: () -> Unit,
                         onExpand: () -> Unit) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(if (small) 54.dp else 74.dp)
                .shadow(10.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.verticalGradient(listOf(
                    Color(0xFF5B21B6), Color(0xFF2E1065), Color(0xFF160538))))
                .pointerInput(label) {
                    detectTapGestures(onTap = { onTap() },
                        onLongPress = { onLong() })
                },
                contentAlignment = Alignment.Center) {
                Text(label, color = Color.White,
                    fontSize = if (small) 17.sp else 22.sp,
                    fontWeight = FontWeight.Bold)
            }
            Text(if (expanded) "▴ options" else "▾ options",
                color = Color(0xFF00E676), fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onExpand() }.padding(4.dp))
        }
    }

    @Composable
    private fun WheelKey(expanded: Boolean, onTap: () -> Unit,
                         onScroll: (Float) -> Unit, onExpand: () -> Unit) {
        var acc by mutableFloatStateOf(0f)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.size(width = 84.dp, height = 84.dp)
                .shadow(10.dp, RoundedCornerShape(20.dp))
                .clip(RoundedCornerShape(20.dp))
                .background(Brush.verticalGradient(listOf(
                    Color(0xFF16A34A), Color(0xFF0E5A34), Color(0xFF052E1B))))
                .pointerInput(Unit) {
                    detectDragGestures(onDragEnd = { acc = 0f }) { change, drag ->
                        change.consume()
                        acc += drag.y
                        if (kotlin.math.abs(acc) > 60f) {
                            onScroll(acc)
                            acc = 0f
                        }
                    }
                }
                .pointerInput(Unit) { detectTapGestures(onTap = { onTap() }) },
                contentAlignment = Alignment.Center) {
                Text("⇅\nWheel", color = Color.White, fontSize = 16.sp,
                    fontWeight = FontWeight.Bold)
            }
            Text(if (expanded) "▴ options" else "▾ options",
                color = Color(0xFF00E676), fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { onExpand() }.padding(4.dp))
        }
    }

    @Composable
    private fun ExpandPanel(ctx: Context, key: String, x2Action: Int,
                            text4: String, setX2: (Int) -> Unit,
                            setText4: (String) -> Unit) {
        var tick by mutableIntStateOf(0)
        val t = tick
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp))
            .background(Color(0xFF1E0845)).padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (key) {
                "TAP" -> {
                    Text("Top-zone tap counts by focused-UI context:\n" +
                        "Text: ×2 select word · ×3 select all · ×4 $text4 (tap to cycle)\n" +
                        "Scrollable: ×2 page down · ×3 jump end · ×4 jump top\n" +
                        "Button: ×2 activate · ×3 long-press · ×4 inspect\n" +
                        "List item: ×2 open · ×3 long-press · ×4 context\n" +
                        "No focus: ×2 notifications · ×3 quick settings · ×4 recents\n" +
                        "Single tap: cursor recenter.",
                        color = Color.White, fontSize = 13.sp,
                        modifier = Modifier.clickable {
                            setText4(when (text4) {
                                "Copy" -> "Paste"; "Paste" -> "Cut"
                                else -> "Copy"
                            })
                        }.padding(4.dp))
                    SettingSlider("deadzone % of pad radius", PadCfg.deadzonePct, 0, 60) {
                        PadCfg.deadzonePct = it; PadCfg.save(ctx)
                    }
                    SettingSlider("pad size dp", PadCfg.padSizeDp, 120, 220) {
                        PadCfg.padSizeDp = it; PadCfg.save(ctx)
                    }
                    SettingSlider("tap glow %", PadCfg.glowPct, 0, 100) {
                        PadCfg.glowPct = it; PadCfg.save(ctx)
                    }
                    SettingSlider("drag darken %", PadCfg.darkenPct, 0, 90) {
                        PadCfg.darkenPct = it; PadCfg.save(ctx)
                    }
                    SettingSlider("tap window ms", PadCfg.tapWindowMs, 200, 900) {
                        PadCfg.tapWindowMs = it; PadCfg.save(ctx)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("circle", "square", "oval").forEach { shape ->
                            Text(shape,
                                color = if (PadCfg.padShape == shape) Color.Black
                                    else Color.White,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(if (PadCfg.padShape == shape)
                                        Color(0xFF00E676) else Color(0xFF3B1470))
                                    .clickable { PadCfg.padShape = shape; PadCfg.save(ctx) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp))
                        }
                    }
                }
                "LC" -> {
                    val speed = Settings.System.getInt(
                        ctx.contentResolver, "pointer_speed", -2)
                    SettingSlider("pointer_speed (system)", speed, -7, 7) { v ->
                        Settings.System.putInt(ctx.contentResolver,
                            "pointer_speed", v); tick++
                    }
                    val sizeStep = Settings.System.getInt(
                        ctx.contentResolver, "mouse_pointer_size_step", 1)
                    SettingSlider("mouse_pointer_size_step", sizeStep, 0, 5) { v ->
                        Settings.System.putInt(ctx.contentResolver,
                            "mouse_pointer_size_step", v); tick++
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(0xFFFE887C, 0xFF00E676, 0xFFC084FC,
                            0xFFFFFFFF, 0xFF38BDF8).forEach { c ->
                            Box(Modifier.size(34.dp).clip(CircleShape)
                                .background(Color(c.toInt()))
                                .clickable {
                                    Settings.System.putInt(ctx.contentResolver,
                                        "mouse_pointer_color", c.toInt())
                                    cursorColor = c.toInt(); tick++
                                })
                        }
                        Text("mouse_pointer_color", color = Color.White,
                            fontSize = 12.sp)
                    }
                }
                "RC" -> {
                    val opt = Settings.System.getInt(ctx.contentResolver,
                        "mouse_secondary_button_option", -1)
                    val app = Settings.System.getString(ctx.contentResolver,
                        "mouse_secondary_button_app")
                    Text("mouse_secondary_button_option=$opt  app=$app\n" +
                        "dumpsys input button behavior S/T/B/F=(1/3/2/4). " +
                        "RC here = long-press/context at cursor.",
                        color = Color.White, fontSize = 13.sp)
                }
                "Wheel" -> {
                    val speed = safeGetInt(ctx, "mouse_scrolling_speed", 7)
                    SettingSlider("mouse_scrolling_speed", speed, 1, 10) { v ->
                        safePutInt(ctx, "mouse_scrolling_speed", v); tick++
                    }
                    val dir = safeGetInt(ctx, "touchpad_scrolling_direction", 1)
                    Text("touchpad_scrolling_direction=$dir — tap to flip",
                        color = Color(0xFF00E676), fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            Settings.System.putInt(ctx.contentResolver,
                                "touchpad_scrolling_direction",
                                if (dir == 1) 0 else 1); tick++
                        }.padding(4.dp))
                }
                "X1" -> {
                    val opt = Settings.System.getInt(ctx.contentResolver,
                        "mouse_additional_1_option", -1)
                    val app = Settings.System.getString(ctx.contentResolver,
                        "mouse_additional_1_app")
                    Text("mouse_additional_1_option=$opt\napp=$app\n" +
                        "X1 opens that app — the system's own setup.",
                        color = Color.White, fontSize = 13.sp)
                }
                else -> {
                    Text("No mouse_additional_2_* exists in this phone's " +
                        "system settings (verified 2026-12-16). X2 maps to " +
                        "the closest real system action:",
                        color = Color.White, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf("Back" to AccessibilityService.GLOBAL_ACTION_BACK,
                            "Recents" to AccessibilityService.GLOBAL_ACTION_RECENTS,
                            "Home" to AccessibilityService.GLOBAL_ACTION_HOME
                        ).forEach { (label, action) ->
                            Text(label,
                                color = if (x2Action == action) Color.Black
                                    else Color.White,
                                fontSize = 14.sp, fontWeight = FontWeight.Bold,
                                modifier = Modifier.clip(RoundedCornerShape(12.dp))
                                    .background(if (x2Action == action)
                                        Color(0xFF00E676) else Color(0xFF3B1470))
                                    .clickable { setX2(action) }
                                    .padding(horizontal = 14.dp, vertical = 8.dp))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun SettingSlider(label: String, value: Int, min: Int, max: Int,
                              onSet: (Int) -> Unit) {
        Column {
            Text("$label = $value", color = Color.White, fontSize = 13.sp,
                fontWeight = FontWeight.Bold)
            Box(Modifier.fillMaxWidth().height(34.dp)
                .clip(RoundedCornerShape(17.dp))
                .background(Color(0xFF07010F))
                .pointerInput(label) {
                    detectDragGestures { change, _ ->
                        change.consume()
                        val frac = (change.position.x / size.width)
                            .coerceIn(0f, 1f)
                        onSet(min + (frac * (max - min)).roundToInt())
                    }
                }
                .pointerInput(label) {
                    detectTapGestures { offset ->
                        val frac = (offset.x / size.width).coerceIn(0f, 1f)
                        onSet(min + (frac * (max - min)).roundToInt())
                    }
                }) {
                val frac = (value - min).toFloat() / (max - min)
                Box(Modifier.fillMaxWidth(frac.coerceIn(0.04f, 1f))
                    .height(34.dp).clip(RoundedCornerShape(17.dp))
                    .background(Brush.horizontalGradient(listOf(
                        Color(0xFF5B21B6), Color(0xFF00E676)))))
            }
        }
    }
}

/** Compose host for overlay windows: own lifecycle/saved-state/
 *  view-model owners, same pattern as SenseRadialView. */
class ComposeHostView(
    context: Context,
    private val content: @Composable () -> Unit
) : AbstractComposeView(context), LifecycleOwner,
    SavedStateRegistryOwner, ViewModelStoreOwner {
    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle get() = lifecycleRegistry
    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry
        get() = savedStateController.savedStateRegistry
    override val viewModelStore: ViewModelStore = ViewModelStore()

    init {
        savedStateController.performRestore(null)
        setViewTreeLifecycleOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        setViewTreeViewModelStoreOwner(this)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lifecycleRegistry.currentState = Lifecycle.State.RESUMED
    }

    override fun onDetachedFromWindow() {
        lifecycleRegistry.currentState = Lifecycle.State.DESTROYED
        super.onDetachedFromWindow()
    }

    @Composable
    override fun Content() { content() }
}

/**
 * TAP-COUNT CONTEXT FUNCTIONS (Zachary's order 2026-12-16
 * 21:33 CST): the top zone of the pad counts quick taps —
 * 2/3/4 within a 450 ms inter-tap window — and fires a function
 * chosen by the context of the focused UI element (accessibility
 * input focus first, else the node under the cursor). Single
 * tap = cursor recenter, harmless. Joystick drags never reach
 * the top zone, so movement cannot trigger tap functions.
 *
 * Context table (visible + editable in the pad's TAP panel;
 * the 4-tap text action cycles Copy/Paste/Cut):
 *  text field : 2 select word, 3 select all, 4 copy|paste|cut
 *  scrollable : 2 page down, 3 jump to end, 4 jump to top
 *  button     : 2 activate, 3 long-press menu, 4 inspect
 *  list item  : 2 open, 3 long-press/multi-select, 4 context
 *  no focus   : 2 notifications, 3 quick settings, 4 recents
 */
object TapContext {
    enum class Kind { TEXT, SCROLLABLE, BUTTON, LIST_ITEM, NONE }

    fun focusedNode(): android.view.accessibility.AccessibilityNodeInfo? {
        val svc = OmniAccessibilityService.instance ?: return null
        val root = try { svc.rootInActiveWindow } catch (e: Exception) { null }
            ?: return null
        root.findFocus(android.view.accessibility.AccessibilityNodeInfo.FOCUS_INPUT)
            ?.let { return it }
        root.findFocus(
            android.view.accessibility.AccessibilityNodeInfo.FOCUS_ACCESSIBILITY)
            ?.let { return it }
        return nodeAt(root, MousePad.cursorX, MousePad.cursorY)
    }

    private fun nodeAt(
        node: android.view.accessibility.AccessibilityNodeInfo,
        x: Float, y: Float
    ): android.view.accessibility.AccessibilityNodeInfo? {
        val rect = android.graphics.Rect()
        node.getBoundsInScreen(rect)
        if (!rect.contains(x.toInt(), y.toInt())) return null
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            nodeAt(child, x, y)?.let { return it }
        }
        return node
    }

    fun kindOf(
        node: android.view.accessibility.AccessibilityNodeInfo?
    ): Kind {
        if (node == null) return Kind.NONE
        if (node.isEditable) return Kind.TEXT
        var p = node.parent
        var inList = false
        while (p != null) {
            if (p.collectionInfo != null) inList = true
            p = p.parent
        }
        if (inList && node.isClickable) return Kind.LIST_ITEM
        if (node.isScrollable) return Kind.SCROLLABLE
        if (node.isClickable || node.isCheckable) return Kind.BUTTON
        return Kind.NONE
    }

    fun fire(ctx: Context, count: Int, text4: String): String {
        val svc = OmniAccessibilityService.instance
            ?: return "tap$count: accessibility not bound"
        val node = focusedNode()
        val kind = kindOf(node)
        val label = node?.let {
            (it.text ?: it.contentDescription ?: it.className ?: "?").toString()
                .take(40)
        } ?: "none"
        fun act(action: Int, args: android.os.Bundle? = null): Boolean =
            node?.performAction(action, args) ?: false
        val A = android.view.accessibility.AccessibilityNodeInfo::class.java
        val result = when (kind) {
            Kind.TEXT -> when (count) {
                2 -> {
                    val text = node?.text?.toString() ?: ""
                    val at = (node?.textSelectionStart ?: 0)
                        .coerceIn(0, text.length)
                    var s = at; var e = at
                    while (s > 0 && !text[s - 1].isWhitespace()) s--
                    while (e < text.length && !text[e].isWhitespace()) e++
                    val args = android.os.Bundle().apply {
                        putInt(android.view.accessibility.AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_START_INT, s)
                        putInt(android.view.accessibility.AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_END_INT, e)
                    }
                    "select word [$s,$e) -> " + act(
                        android.view.accessibility.AccessibilityNodeInfo
                            .ACTION_SET_SELECTION, args)
                }
                3 -> {
                    val len = node?.text?.length ?: 0
                    val args = android.os.Bundle().apply {
                        putInt(android.view.accessibility.AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_START_INT, 0)
                        putInt(android.view.accessibility.AccessibilityNodeInfo
                            .ACTION_ARGUMENT_SELECTION_END_INT, len)
                    }
                    "select all ($len) -> " + act(
                        android.view.accessibility.AccessibilityNodeInfo
                            .ACTION_SET_SELECTION, args)
                }
                else -> {
                    val action = when (text4) {
                        "Paste" -> android.view.accessibility
                            .AccessibilityNodeInfo.ACTION_PASTE
                        "Cut" -> android.view.accessibility
                            .AccessibilityNodeInfo.ACTION_CUT
                        else -> android.view.accessibility
                            .AccessibilityNodeInfo.ACTION_COPY
                    }
                    "$text4 -> " + act(action)
                }
            }
            Kind.SCROLLABLE -> when (count) {
                2 -> "page down -> " + act(android.view.accessibility
                    .AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                3 -> {
                    var n = 0
                    repeat(8) {
                        if (act(android.view.accessibility
                                .AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)) n++
                    }
                    "jump to end ($n scrolls)"
                }
                else -> {
                    var n = 0
                    repeat(8) {
                        if (act(android.view.accessibility
                                .AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD)) n++
                    }
                    "jump to top ($n scrolls)"
                }
            }
            Kind.BUTTON, Kind.LIST_ITEM -> when (count) {
                2 -> "activate -> " + act(android.view.accessibility
                    .AccessibilityNodeInfo.ACTION_CLICK)
                3 -> "long-press -> " + act(android.view.accessibility
                    .AccessibilityNodeInfo.ACTION_LONG_CLICK)
                else -> if (kind == Kind.LIST_ITEM) {
                    val ctxAction = try {
                        A.getField("ACTION_CONTEXT_CLICK").getInt(null)
                    } catch (e: Exception) { -1 }
                    if (ctxAction > 0) "context -> " + act(ctxAction)
                    else "inspect: $label ${node?.className}"
                } else "inspect: $label ${node?.className} " +
                    "clickable=${node?.isClickable} checkable=${node?.isCheckable} " +
                    "checked=${node?.isChecked}"
            }
            Kind.NONE -> {
                val action = when (count) {
                    2 -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
                    3 -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
                    else -> AccessibilityService.GLOBAL_ACTION_RECENTS
                }
                "global $action -> " + svc.performGlobalAction(action)
            }
        }
        return "tap$count [$kind $label] $result"
    }
}
