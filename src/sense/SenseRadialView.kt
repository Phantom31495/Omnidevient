package com.zachery.omnidevient.sense

import android.animation.ValueAnimator
import android.content.Context
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.MotionEvent
import android.view.animation.DecelerateInterpolator
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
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
import com.zachery.omnidevient.face.OmniTokens
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

/**
 * SENSE RADIAL — Jetpack Compose 3D rebuild (Zachary's order
 * 2026-12-16 21:24 CST: "Make it in compose and 3d", after the
 * Canvas wheel rendered washed-out pink with white-on-white
 * labels). Same functions, segments, touch targets and release
 * behaviour as the Canvas version; only the rendering changed:
 * layered bevels, drop shadows, radial/linear gradients, a
 * raised centre hub, touch tilt/parallax, and a press state
 * that depresses the highlighted segment.
 *
 * Contrast contract (white labels, WCAG ratio vs segment base):
 * inner #3B1470 13.1:1, middle #0E5A34 8.6:1, outer #5B21B6
 * 9.0:1, centre #1E0845 16.9:1; highlight #00E676 takes black
 * labels at 12.6:1. The wheel carries its own opaque dark
 * ground, so it reads over any app or theme.
 *
 * Interaction (unchanged): collapsed pill drags/snaps, tap or
 * 350 ms hold opens; hold-open is Finger Control (slide, radius
 * picks ring, angle picks segment, RELEASE launches, centre
 * cancels); tap-open drag-turns the grabbed ring 1:1, fling
 * settles snapped, tap launches, double-tap centre collapses.
 * ACTION_CANCEL never fires.
 */
class SenseRadialView(context: Context) : AbstractComposeView(context),
    LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {

    enum class Glow { IDLE, LISTENING, WORKING }

    data class Segment(val id: String, val label: String)

    // ---- Compose hosting owners (overlay window root) ----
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

    // ---- public API (unchanged) ----
    var glow: Glow by mutableStateOf(Glow.IDLE)
    var organHealth: com.zachery.omnidevient.door.A11yCore.OrganHealth?
        by mutableStateOf(null)
    var dimmed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            animateDim(if (value) DIM_ALPHA else 1f)
        }
    var expanded: Boolean by mutableStateOf(false)
        private set
    var rings: List<List<Segment>> = emptyList()
    var onFire: ((String) -> Unit)? = null
    var onOpenRequest: (() -> Unit)? = null
    var onCloseRequest: (() -> Unit)? = null
    var onMoved: (() -> Unit)? = null
    var onDragDelta: ((Int, Int) -> Unit)? = null

    // ---- render state ----
    private var highlightRing by mutableIntStateOf(-1)
    private var highlightSeg by mutableIntStateOf(-1)
    private var expandProgress by mutableFloatStateOf(0f)
    private var dimFactor by mutableFloatStateOf(1f)
    private var pressFactor by mutableFloatStateOf(1f)
    private var tiltX by mutableFloatStateOf(0f)
    private var tiltY by mutableFloatStateOf(0f)
    private var frame by mutableIntStateOf(0)
    private val ringOffsetDeg = FloatArray(3)
    private var expandAnimator: ValueAnimator? = null
    private var miscAnimator: ValueAnimator? = null
    private var settleAnimator: ValueAnimator? = null
    private var continuousGesture = false
    private var grabRing = -1
    private var lastAngDeg = 0.0
    private var lastMoveMs = 0L
    private var angVelDegPerSec = 0.0
    private var turnTravelDeg = 0.0
    private var lastTickMs = 0L
    private var lastCentreTapMs = 0L
    private var downX = 0f; private var downY = 0f
    private var lastRawX = 0f; private var lastRawY = 0f
    private var dragging = false

    private val longPressOpen = Runnable {
        if (!dragging && !expanded) {
            continuousGesture = true
            onOpenRequest?.invoke() ?: open()
        }
    }

    private fun reducedMotion(): Boolean = try {
        Settings.Global.getFloat(
            context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f
        ) == 0f
    } catch (e: Exception) { false }

    private fun animateTo(from: Float, to: Float, durMs: Long,
                          apply: (Float) -> Unit, expand: Boolean = false,
                          done: (() -> Unit)? = null) {
        if (expand) expandAnimator?.cancel() else miscAnimator?.cancel()
        if (reducedMotion() || durMs <= 0) { apply(to); done?.invoke(); return }
        val anim = ValueAnimator.ofFloat(from, to).apply {
            duration = durMs
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { apply(it.animatedValue as Float) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(a: android.animation.Animator) { done?.invoke() }
            })
            start()
        }
        if (expand) expandAnimator = anim else miscAnimator = anim
    }

    private fun animateDim(target: Float) =
        animateTo(dimFactor, target, OmniTokens.DUR_FAST_MS, { dimFactor = it })

    private fun vibrateTick(velRadPerSec: Double = 0.0, force: Boolean = false) {
        val now = android.os.SystemClock.uptimeMillis()
        if (!force && now - lastTickMs < 45) return
        lastTickMs = now
        try {
            val v = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            v.vibrate(VibrationEffect.createOneShot(
                14, SenseGeometry.tickAmplitude(velRadPerSec)))
        } catch (e: Exception) { }
    }

    fun open() {
        expanded = true; highlightRing = -1; highlightSeg = -1
        animateTo(expandProgress, 1f, OmniTokens.DUR_MED_MS,
            { expandProgress = it }, expand = true)
    }

    fun closeAnimated(done: () -> Unit) {
        highlightRing = -1; highlightSeg = -1
        tiltX = 0f; tiltY = 0f
        animateTo(expandProgress, 0f, OmniTokens.DUR_EXIT_MS,
            { expandProgress = it }, expand = true) {
            expanded = false; done()
        }
    }

    fun close() {
        expandAnimator?.cancel(); miscAnimator?.cancel()
        expanded = false; expandProgress = 0f
        highlightRing = -1; highlightSeg = -1
        tiltX = 0f; tiltY = 0f
    }

    // ---------------- Compose surface ----------------

    @Composable
    override fun Content() {
        val measurer = rememberTextMeasurer()
        val f = frame // read so ring rotations recompose
        Canvas(
            Modifier.graphicsLayer {
                if (expanded) {
                    rotationY = tiltX
                    rotationX = tiltY
                    cameraDistance = 14f * density
                }
                alpha = dimFactor
            }
        ) {
            val cx = size.width / 2f; val cy = size.height / 2f
            if (!expanded) {
                drawPill(cx, cy, min(size.width, size.height) / 2f - 4f)
            } else {
                drawRadial(measurer, cx, cy, min(size.width, size.height) / 2f - 6f)
            }
        }
    }

    private fun DrawScope.drawOmniMark(cx: Float, cy: Float, r: Float,
                                       orbit: Color, core: Color, satellite: Color) {
        drawCircle(orbit, r * 0.62f, Offset(cx, cy),
            style = Stroke(width = r * 0.13f))
        drawCircle(core, r * 0.24f, Offset(cx, cy))
        val sx = cx + r * 0.62f * cos(Math.toRadians(-45.0)).toFloat()
        val sy = cy + r * 0.62f * sin(Math.toRadians(-45.0)).toFloat()
        drawCircle(satellite, r * 0.17f, Offset(sx, sy))
    }

    private fun DrawScope.drawPill(cx: Float, cy: Float, rIn: Float) {
        val r = rIn * pressFactor
        // drop shadow, then raised radial-gradient body
        drawCircle(Color.Black.copy(alpha = 0.55f), r, Offset(cx, cy + r * 0.10f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF4C1D95), Color(0xFF1E0845), Color(0xFF0B0218)),
                center = Offset(cx - r * 0.35f, cy - r * 0.35f), radius = r * 1.6f),
            r, Offset(cx, cy))
        drawCircle(
            when (glow) {
                Glow.IDLE -> Color(0xFF00E676)
                Glow.LISTENING -> Color(0xFF22C55E)
                Glow.WORKING -> Color(0xFFC084FC)
            },
            r - 3f, Offset(cx, cy), style = Stroke(width = 7f))
        // specular top arc
        drawArc(Color.White.copy(alpha = 0.35f), -160f, 140f, false,
            topLeft = Offset(cx - r + 6f, cy - r + 6f),
            size = Size((r - 6f) * 2f, (r - 6f) * 2f),
            style = Stroke(width = 3f, cap = StrokeCap.Round))
        drawOmniMark(cx, cy, r * 0.78f,
            Color(0xFF00E676), Color.White, Color(0xFFC084FC))
        val health = organHealth
        if (health != null) {
            val dot = when (health) {
                com.zachery.omnidevient.door.A11yCore.OrganHealth.LIVE ->
                    Color(0xFF00E676)
                com.zachery.omnidevient.door.A11yCore.OrganHealth.DEGRADED ->
                    Color(0xFFF59E0B)
                com.zachery.omnidevient.door.A11yCore.OrganHealth.ENABLED_NOT_BOUND ->
                    Color(0xFFFF6B5E)
                com.zachery.omnidevient.door.A11yCore.OrganHealth.NOT_ENABLED ->
                    Color(0xFF9CA3AF)
            }
            val dotR = r * 0.16f
            val dx = cx - r * 0.62f; val dy = cy + r * 0.62f
            drawCircle(dot, dotR, Offset(dx, dy))
            drawCircle(Color(0xFF0B0218), dotR, Offset(dx, dy),
                style = Stroke(width = 2f))
        }
    }

    // ring gradient stops: dark inner edge -> base -> bevel light
    private val ringStops = listOf(
        Triple(Color(0xFF1E0845), Color(0xFF3B1470), Color(0xFF7C3AED)),
        Triple(Color(0xFF052E1B), Color(0xFF0E5A34), Color(0xFF22C55E)),
        Triple(Color(0xFF2E1065), Color(0xFF5B21B6), Color(0xFFA855F7))
    )

    private fun DrawScope.drawRadial(measurer: TextMeasurer,
                                     cx: Float, cy: Float, maxRIn: Float) {
        val maxR = maxRIn * (0.35f + 0.65f * expandProgress)
        val ringInner = listOf(maxR * 0.30f, maxR * 0.55f, maxR * 0.78f)
        val ringOuter = listOf(maxR * 0.53f, maxR * 0.76f, maxR * 0.99f)
        // opaque backing disc with depth: shadow, gradient, rim
        drawCircle(Color.Black.copy(alpha = 0.60f), maxR,
            Offset(cx, cy + maxR * 0.045f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF241040), Color(0xFF12042B), Color(0xFF07010F)),
                center = Offset(cx - maxR * 0.3f, cy - maxR * 0.3f),
                radius = maxR * 1.7f),
            maxR, Offset(cx, cy))
        drawCircle(Color(0xFF00E676), maxR - 2f, Offset(cx, cy),
            style = Stroke(width = 3f))

        for (ring in rings.indices) {
            val segs = rings[ring]
            if (segs.isEmpty() || ring > 2) continue
            val sweep = 360f / segs.size
            val band = ringOuter[ring] - ringInner[ring]
            val midR = (ringInner[ring] + ringOuter[ring]) / 2f
            val (dark, base, light) = ringStops[ring]
            for (i in segs.indices) {
                val start = -90f + ringOffsetDeg[ring] + i * sweep + 1.5f
                val highlighted = ring == highlightRing && i == highlightSeg
                // highlighted segment raises out of the wheel;
                // press depresses it back (pressFactor < 1)
                val lift = if (highlighted) band * 0.10f * pressFactor else 0f
                val rOut = ringOuter[ring] + lift
                val rIn = ringInner[ring] + lift * 0.4f
                val path = annulusPath(cx, cy, rIn, rOut, start, sweep - 3f)
                // drop shadow under the segment slab
                val shadowPath = annulusPath(cx, cy + band * 0.07f,
                    rIn, rOut, start, sweep - 3f)
                drawPath(shadowPath,
                    Color.Black.copy(alpha = if (highlighted) 0.65f else 0.45f))
                val midA = Math.toRadians((start + sweep / 2f).toDouble())
                val cosA = cos(midA).toFloat(); val sinA = sin(midA).toFloat()
                val brush = if (highlighted) Brush.linearGradient(
                    listOf(Color(0xFF00E676), Color(0xFF00C853), Color(0xFF009624)),
                    start = Offset(cx + rIn * cosA, cy + rIn * sinA),
                    end = Offset(cx + rOut * cosA, cy + rOut * sinA))
                else Brush.linearGradient(
                    listOf(dark, base, base, light),
                    start = Offset(cx + rIn * cosA, cy + rIn * sinA),
                    end = Offset(cx + rOut * cosA, cy + rOut * sinA))
                drawPath(path, brush)
                // bevels: bright outer lip, dark inner lip, seams
                drawArc(if (highlighted) Color.White.copy(alpha = 0.8f)
                        else light.copy(alpha = 0.85f),
                    start, sweep - 3f, false,
                    topLeft = Offset(cx - rOut + 2f, cy - rOut + 2f),
                    size = Size((rOut - 2f) * 2f, (rOut - 2f) * 2f),
                    style = Stroke(width = 3f, cap = StrokeCap.Round))
                drawArc(Color.Black.copy(alpha = 0.55f),
                    start, sweep - 3f, false,
                    topLeft = Offset(cx - rIn - 2f, cy - rIn - 2f),
                    size = Size((rIn + 2f) * 2f, (rIn + 2f) * 2f),
                    style = Stroke(width = 3f, cap = StrokeCap.Round))
                drawPath(path, Color(0xFF07010F), style = Stroke(width = 2.5f))
                // icon + label
                val fg = if (highlighted) Color.Black else Color.White
                val iconR = band * 0.17f
                val ix = cx + (midR + band * 0.18f + lift * 0.7f) * cosA
                val iy = cy + (midR + band * 0.18f + lift * 0.7f) * sinA
                drawIcon(SenseGeometry.iconFor(segs[i].id), ix, iy, iconR, fg)
                val label = SenseGeometry.shortLabel(segs[i].label)
                val arcWidth = Math.toRadians(sweep.toDouble()).toFloat() * midR * 0.92f
                var fontPx = band * 0.32f
                var layout = measurer.measure(label, labelStyle(fg, fontPx, density))
                while (layout.size.width > arcWidth && fontPx > 12f) {
                    fontPx *= 0.9f
                    layout = measurer.measure(label, labelStyle(fg, fontPx, density))
                }
                val lx = cx + (midR - band * 0.20f + lift * 0.7f) * cosA
                val ly = cy + (midR - band * 0.20f + lift * 0.7f) * sinA
                drawText(layout, topLeft = Offset(
                    lx - layout.size.width / 2f, ly - layout.size.height / 2f))
            }
        }
        // raised centre hub: shadow, sphere gradient, rim, mark
        val hubR = maxR * 0.28f
        drawCircle(Color.Black.copy(alpha = 0.65f), hubR,
            Offset(cx, cy + hubR * 0.12f))
        drawCircle(
            Brush.radialGradient(
                listOf(Color(0xFF4C1D95), Color(0xFF1E0845), Color(0xFF0B0218)),
                center = Offset(cx - hubR * 0.4f, cy - hubR * 0.4f),
                radius = hubR * 1.8f),
            hubR, Offset(cx, cy))
        drawCircle(Color(0xFF00E676), hubR - 2f, Offset(cx, cy),
            style = Stroke(width = 3f))
        drawArc(Color.White.copy(alpha = 0.4f), -160f, 140f, false,
            topLeft = Offset(cx - hubR + 5f, cy - hubR + 5f),
            size = Size((hubR - 5f) * 2f, (hubR - 5f) * 2f),
            style = Stroke(width = 3f, cap = StrokeCap.Round))
        drawOmniMark(cx, cy - maxR * 0.07f, maxR * 0.15f,
            Color(0xFF00E676), Color.White, Color(0xFFC084FC))
        val centre = if (highlightRing in rings.indices &&
            highlightSeg in rings[highlightRing].indices)
            rings[highlightRing][highlightSeg].label else "release"
        var fontPx = maxR * 0.105f
        var layout = measurer.measure(centre, labelStyle(Color.White, fontPx, density))
        while (layout.size.width > maxR * 0.56f && fontPx > 13f) {
            fontPx *= 0.9f
            layout = measurer.measure(centre, labelStyle(Color.White, fontPx, density))
        }
        drawText(layout, topLeft = Offset(
            cx - layout.size.width / 2f,
            cy + maxR * 0.17f - layout.size.height / 2f))
    }

    private fun labelStyle(color: Color, fontPx: Float, density: Float) = TextStyle(
        color = color, fontSize = (fontPx / density).sp, fontWeight = FontWeight.Bold,
        shadow = androidx.compose.ui.graphics.Shadow(
            color = Color.Black.copy(alpha = 0.8f),
            offset = Offset(0f, 1.5f), blurRadius = 4f))

    private fun annulusPath(cx: Float, cy: Float, rIn: Float, rOut: Float,
                            start: Float, sweep: Float): Path = Path().apply {
        arcTo(Rect(cx - rOut, cy - rOut, cx + rOut, cy + rOut),
            start, sweep, true)
        arcTo(Rect(cx - rIn, cy - rIn, cx + rIn, cy + rIn),
            start + sweep, -sweep, false)
        close()
    }

    private fun DrawScope.drawIcon(icon: SenseGeometry.Icon,
                                   cx: Float, cy: Float, r: Float, color: Color) {
        val stroke = Stroke(width = (r * 0.22f).coerceAtLeast(1.5f),
            cap = StrokeCap.Round)
        fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
            drawLine(color, Offset(cx + x1, cy + y1), Offset(cx + x2, cy + y2),
                strokeWidth = stroke.width, cap = StrokeCap.Round)
        when (icon) {
            SenseGeometry.Icon.EYE -> {
                drawOval(color, topLeft = Offset(cx - r, cy - r * 0.62f),
                    size = Size(r * 2f, r * 1.24f), style = stroke)
                drawCircle(color, r * 0.32f, Offset(cx, cy))
            }
            SenseGeometry.Icon.EAR -> {
                drawArc(color, -70f, 140f, false,
                    topLeft = Offset(cx - r * 0.7f, cy - r),
                    size = Size(r * 1.4f, r * 2f), style = stroke)
                drawArc(color, -70f, 140f, false,
                    topLeft = Offset(cx - r * 0.25f, cy - r * 0.55f),
                    size = Size(r * 0.8f, r * 1.1f), style = stroke)
            }
            SenseGeometry.Icon.NOTE -> {
                for (k in -1..1) line(-r * 0.8f, k * r * 0.55f,
                    r * (if (k == 1) 0.3f else 0.8f), k * r * 0.55f)
            }
            SenseGeometry.Icon.ASK -> {
                drawArc(color, 180f, 270f, false,
                    topLeft = Offset(cx - r * 0.55f, cy - r),
                    size = Size(r * 1.1f, r * 1.1f), style = stroke)
                drawCircle(color, r * 0.16f, Offset(cx, cy + r * 0.72f))
            }
            SenseGeometry.Icon.PLAY -> {
                val p = Path().apply {
                    moveTo(cx - r * 0.55f, cy - r * 0.8f)
                    lineTo(cx + r * 0.85f, cy)
                    lineTo(cx - r * 0.55f, cy + r * 0.8f); close()
                }
                drawPath(p, color)
            }
            SenseGeometry.Icon.SCRIPT, SenseGeometry.Icon.CODE -> {
                line(-r * 0.25f, -r * 0.8f, -r * 0.9f, 0f)
                line(-r * 0.9f, 0f, -r * 0.25f, r * 0.8f)
                line(r * 0.25f, -r * 0.8f, r * 0.9f, 0f)
                line(r * 0.9f, 0f, r * 0.25f, r * 0.8f)
            }
            SenseGeometry.Icon.ARROW -> {
                line(-r * 0.85f, r * 0.85f, r * 0.7f, -r * 0.7f)
                line(r * 0.7f, -r * 0.7f, -r * 0.1f, -r * 0.7f)
                line(r * 0.7f, -r * 0.7f, r * 0.7f, r * 0.1f)
            }
            SenseGeometry.Icon.GEAR -> {
                drawCircle(color, r * 0.45f, Offset(cx, cy), style = stroke)
                for (k in 0 until 6) {
                    val a = Math.toRadians((k * 60).toDouble())
                    line(r * 0.62f * cos(a).toFloat(), r * 0.62f * sin(a).toFloat(),
                        r * 0.95f * cos(a).toFloat(), r * 0.95f * sin(a).toFloat())
                }
            }
            SenseGeometry.Icon.BATTERY -> {
                drawRoundRect(color, topLeft = Offset(cx - r, cy - r * 0.55f),
                    size = Size(r * 1.75f, r * 1.1f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.2f),
                    style = stroke)
                drawRect(color, topLeft = Offset(cx - r * 0.75f, cy - r * 0.32f),
                    size = Size(r * 0.9f, r * 0.64f))
                drawRect(color, topLeft = Offset(cx + r * 0.82f, cy - r * 0.25f),
                    size = Size(r * 0.18f, r * 0.5f))
            }
            SenseGeometry.Icon.STORAGE -> {
                drawOval(color, topLeft = Offset(cx - r * 0.85f, cy - r * 0.95f),
                    size = Size(r * 1.7f, r * 0.6f), style = stroke)
                line(-r * 0.85f, -r * 0.65f, -r * 0.85f, r * 0.65f)
                line(r * 0.85f, -r * 0.65f, r * 0.85f, r * 0.65f)
                drawArc(color, 0f, 180f, false,
                    topLeft = Offset(cx - r * 0.85f, cy + r * 0.35f),
                    size = Size(r * 1.7f, r * 0.6f), style = stroke)
            }
            SenseGeometry.Icon.WINDOW -> {
                drawRoundRect(color, topLeft = Offset(cx - r * 0.85f, cy - r * 0.85f),
                    size = Size(r * 1.7f, r * 1.7f),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(r * 0.2f),
                    style = stroke)
                line(-r * 0.85f, -r * 0.35f, r * 0.85f, -r * 0.35f)
            }
            SenseGeometry.Icon.PULSE -> {
                val p = Path().apply {
                    moveTo(cx - r, cy); lineTo(cx - r * 0.35f, cy)
                    lineTo(cx - r * 0.1f, cy - r * 0.8f)
                    lineTo(cx + r * 0.25f, cy + r * 0.7f)
                    lineTo(cx + r * 0.45f, cy); lineTo(cx + r, cy)
                }
                drawPath(p, color, style = stroke)
            }
            SenseGeometry.Icon.MOON -> {
                drawArc(color, 55f, 250f, false,
                    topLeft = Offset(cx - r * 0.85f, cy - r * 0.95f),
                    size = Size(r * 1.7f, r * 1.9f), style = stroke)
                drawArc(color, 115f, 190f, false,
                    topLeft = Offset(cx - r * 0.15f, cy - r * 0.8f),
                    size = Size(r * 1.2f, r * 1.6f), style = stroke)
            }
            SenseGeometry.Icon.FOCUS -> {
                drawCircle(color, r * 0.8f, Offset(cx, cy), style = stroke)
                drawCircle(color, r * 0.28f, Offset(cx, cy))
            }
            SenseGeometry.Icon.DOT ->
                drawCircle(color, r * 0.4f, Offset(cx, cy))
        }
    }

    // ---------------- touch (unchanged behaviour) ----------------

    private fun pick(x: Float, y: Float): Pair<Int, Int> {
        val cx = width / 2f; val cy = height / 2f
        val dx = x - cx; val dy = y - cy
        val dist = hypot(dx, dy)
        val maxR = min(width, height) / 2f - 6f
        val frac = dist / maxR
        val ring = when {
            frac < 0.30f -> -1
            frac < 0.54f -> 0
            frac < 0.77f -> 1
            frac <= 1.05f -> 2
            else -> -1
        }
        if (ring < 0 || ring >= rings.size || rings[ring].isEmpty()) return -1 to -1
        var ang = Math.toDegrees(atan2(dy, dx).toDouble()) + 90.0 -
            ringOffsetDeg[ring]
        ang = ((ang % 360.0) + 360.0) % 360.0
        val seg = (ang / (360.0 / rings[ring].size)).toInt() % rings[ring].size
        return ring to seg
    }

    private fun angleDeg(x: Float, y: Float): Double =
        Math.toDegrees(atan2(y - height / 2f, x - width / 2f).toDouble())

    private fun settleRing(ring: Int, thumbAngDeg: Double) {
        if (ring !in 0..2 || ring >= rings.size || rings[ring].isEmpty()) return
        settleAnimator?.cancel()
        val sweep = 360.0 / rings[ring].size
        val from = ringOffsetDeg[ring].toDouble()
        val flung = from + SenseGeometry.flingTravelDeg(angVelDegPerSec)
        val target = flung + SenseGeometry.snapAdjustDeg(flung, sweep, thumbAngDeg)
        if (kotlin.math.abs(target - from) < 0.05) {
            ringOffsetDeg[ring] = target.toFloat(); frame++; return
        }
        if (reducedMotion()) {
            ringOffsetDeg[ring] = target.toFloat(); frame++; return
        }
        val dur = (220 + kotlin.math.abs(target - from) * 1.2).toLong()
            .coerceIn(220, 700)
        settleAnimator = ValueAnimator.ofFloat(from.toFloat(), target.toFloat()).apply {
            duration = dur
            interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener {
                ringOffsetDeg[ring] = it.animatedValue as Float
                frame++
                val (r, sg) = pick(width / 2f + (min(width, height) / 2f - 6f) * 0.9f *
                    cos(Math.toRadians(thumbAngDeg)).toFloat(),
                    height / 2f + (min(width, height) / 2f - 6f) * 0.9f *
                    sin(Math.toRadians(thumbAngDeg)).toFloat())
                if (r == ring && sg != highlightSeg) {
                    highlightSeg = sg
                    vibrateTick(Math.toRadians(angVelDegPerSec))
                }
            }
            start()
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.rawX; downY = event.rawY
                lastRawX = event.rawX; lastRawY = event.rawY
                dragging = false
                settleAnimator?.cancel()
                animateTo(pressFactor, 0.96f, OmniTokens.DUR_INSTANT_MS,
                    { pressFactor = it })
                if (!expanded) {
                    continuousGesture = false
                    postDelayed(longPressOpen, 350)
                } else {
                    val (r, _) = pick(event.x, event.y)
                    grabRing = r
                    lastAngDeg = angleDeg(event.x, event.y)
                    lastMoveMs = event.eventTime
                    angVelDegPerSec = 0.0
                    turnTravelDeg = 0.0
                    updateHighlight(event.x, event.y)
                    updateTilt(event.x, event.y)
                }
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (expanded) {
                    val ang = angleDeg(event.x, event.y)
                    val dAng = SenseGeometry.wrapDeltaDeg(lastAngDeg, ang)
                    val dt = (event.eventTime - lastMoveMs).coerceAtLeast(1)
                    if (dt <= 100) {
                        val inst = dAng * 1000.0 / dt
                        angVelDegPerSec = angVelDegPerSec * 0.6 + inst * 0.4
                    }
                    if (!continuousGesture && grabRing in 0..2) {
                        ringOffsetDeg[grabRing] =
                            (ringOffsetDeg[grabRing] + dAng).toFloat()
                        turnTravelDeg += kotlin.math.abs(dAng)
                        frame++
                    }
                    lastAngDeg = ang; lastMoveMs = event.eventTime
                    updateHighlight(event.x, event.y)
                    updateTilt(event.x, event.y)
                } else {
                    val totalDx = event.rawX - downX
                    val totalDy = event.rawY - downY
                    if (!dragging && hypot(totalDx, totalDy) > 14f) dragging = true
                    if (dragging) {
                        onDragDelta?.invoke((event.rawX - lastRawX).toInt(),
                            (event.rawY - lastRawY).toInt())
                    }
                    lastRawX = event.rawX; lastRawY = event.rawY
                }
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressOpen)
                animateTo(pressFactor, 1f, OmniTokens.DUR_INSTANT_MS,
                    { pressFactor = it })
                tiltX = 0f; tiltY = 0f
                if (expanded && !continuousGesture && grabRing in 0..2)
                    settleRing(grabRing, angleDeg(event.x, event.y))
                if (expanded && continuousGesture)
                    closeAnimated { onCloseRequest?.invoke() }
                continuousGesture = false; dragging = false
                return true
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressOpen)
                animateTo(pressFactor, 1f, OmniTokens.DUR_INSTANT_MS,
                    { pressFactor = it })
                tiltX = 0f; tiltY = 0f
                if (expanded) {
                    val (r, s) = pick(event.x, event.y)
                    val turned = !continuousGesture && turnTravelDeg > 6.0
                    when {
                        turned -> {
                            if (event.eventTime - lastMoveMs > 80)
                                angVelDegPerSec = 0.0
                            settleRing(grabRing, angleDeg(event.x, event.y))
                        }
                        r < 0 && !continuousGesture &&
                            event.eventTime - lastCentreTapMs < 300 -> {
                            lastCentreTapMs = 0
                            closeAnimated { onCloseRequest?.invoke() }
                        }
                        r < 0 && !continuousGesture -> {
                            lastCentreTapMs = event.eventTime
                        }
                        else -> {
                            val fireId = if (r >= 0 && s >= 0 && r < rings.size &&
                                s < rings[r].size) rings[r][s].id else null
                            if (fireId != null) vibrateTick(0.0, force = true)
                            closeAnimated {
                                onCloseRequest?.invoke()
                                if (fireId != null) onFire?.invoke(fireId)
                            }
                        }
                    }
                    continuousGesture = false
                } else if (dragging) {
                    onMoved?.invoke()
                } else {
                    onOpenRequest?.invoke() ?: open()
                }
                dragging = false
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    private fun updateHighlight(x: Float, y: Float) {
        val (r, s) = pick(x, y)
        if (r != highlightRing || s != highlightSeg) {
            highlightRing = r; highlightSeg = s
            if (r >= 0) vibrateTick(Math.toRadians(angVelDegPerSec))
        }
    }

    /** Touch parallax: the wheel tilts toward the finger. */
    private fun updateTilt(x: Float, y: Float) {
        val maxR = min(width, height) / 2f
        if (maxR <= 0f) return
        tiltX = ((x - width / 2f) / maxR).coerceIn(-1f, 1f) * 7f
        tiltY = -((y - height / 2f) / maxR).coerceIn(-1f, 1f) * 7f
    }

    companion object {
        private const val DIM_ALPHA = 0.72f
    }
}
