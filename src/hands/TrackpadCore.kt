package com.zachery.omnidevient.hands

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min

/**
 * Trackpad mode prototype — PortalPad absorption (AAR run 1, 2026-12-27).
 *
 * Mechanism studied from PortalPad v1.5-beta (MIT, Smart-Home-User/PortalPad;
 * attribution preserved here per licence): a privileged shell organ owns a
 * virtual/external display and injects display-targeted input; the trackpad
 * face turns phone-surface touches into cursor motion + tap/drag/scroll on
 * that display. This is fresh house code implementing that mechanism shape —
 * no PortalPad source copied.
 *
 * Omni mapping: the shell organ is Omni's existing broker lane reached via
 * OmniShizuku (the ONE broker; never a second), input rides `input -d
 * <displayId>` exactly as Gestures.kt already does for the H1 workplace.
 * This core is pure Kotlin (no Android) so it host-tests; the Android face
 * (touch surface + cursor overlay) is NOT built yet.
 *
 * Grade: PARTIAL (host-proven math/classification/command shaping only).
 * EXACT requires on-S24 differential logs vs PortalPad with an external
 * display attached. Air Mouse and Remote are checklist-only, not here.
 */
object TrackpadCore {

    data class Bounds(val width: Int, val height: Int) {
        init { require(width > 0 && height > 0) { "bounds must be positive" } }
    }

    data class Cursor(val x: Float, val y: Float)

    /** One classified intent from the touch surface. */
    sealed class Intent {
        data class Move(val cursor: Cursor) : Intent()
        data class Tap(val cursor: Cursor) : Intent()
        data class LongPress(val cursor: Cursor) : Intent()
        data class DragStart(val cursor: Cursor) : Intent()
        data class DragMove(val cursor: Cursor) : Intent()
        data class DragEnd(val cursor: Cursor) : Intent()
        /** Positive dy = scroll down (content moves up), PortalPad convention. */
        data class Scroll(val cursor: Cursor, val dy: Float) : Intent()
        /** scale > 1 = pinch out / zoom in. */
        data class Pinch(val cursor: Cursor, val scale: Float) : Intent()
    }

    /**
     * Cursor state + pointer acceleration. Slow finger = 1:1 precision,
     * fast finger gains up to [maxGain] — the trackpad feel PortalPad's
     * InputInjector owns; constants are house-chosen, not copied, and are
     * a named divergence until differential tuning on device.
     */
    class Session(
        val bounds: Bounds,
        val displayId: Int,
        start: Cursor = Cursor(bounds.width / 2f, bounds.height / 2f),
        val sensitivity: Float = 1.6f,
        val maxGain: Float = 2.5f
    ) {
        var cursor: Cursor = clamp(start)
            private set
        var dragging: Boolean = false
            private set

        private fun clamp(c: Cursor) = Cursor(
            c.x.coerceIn(0f, bounds.width - 1f),
            c.y.coerceIn(0f, bounds.height - 1f)
        )

        /** Acceleration curve: gain grows with finger speed (px/ms). */
        fun gain(speedPxPerMs: Float): Float =
            1f + (maxGain - 1f) * min(1f, speedPxPerMs / 2.0f)

        /** Relative finger delta -> cursor move intent (clamped to display). */
        fun moveBy(dx: Float, dy: Float, dtMs: Long): Intent {
            val speed = if (dtMs > 0) hypot(dx, dy) / dtMs else 0f
            val g = sensitivity * gain(speed)
            cursor = clamp(Cursor(cursor.x + dx * g, cursor.y + dy * g))
            return if (dragging) Intent.DragMove(cursor) else Intent.Move(cursor)
        }

        fun tap(): Intent = Intent.Tap(cursor)
        fun longPress(): Intent = Intent.LongPress(cursor)

        fun dragStart(): Intent { dragging = true; return Intent.DragStart(cursor) }
        fun dragEnd(): Intent { dragging = false; return Intent.DragEnd(cursor) }

        /** Two-finger vertical delta -> scroll; horizontal ignored (divergence:
         *  PortalPad also maps horizontal scroll; house v1 vertical only). */
        fun scrollBy(dy: Float): Intent = Intent.Scroll(cursor, dy * sensitivity)

        fun pinch(scale: Float): Intent =
            Intent.Pinch(cursor, scale.coerceIn(0.2f, 5f))

        /** Session restoration: serialize cursor+display+bounds so a
         *  disconnect/restart can restore the same session shape.
         *  PortalPad saves per-resolution windows/sessions; house v1 saves
         *  cursor + display identity only (named divergence). */
        fun snapshot(): String =
            "v1|display=$displayId|w=${bounds.width}|h=${bounds.height}" +
            "|x=${cursor.x}|y=${cursor.y}|drag=$dragging"

        companion object {
            fun restore(s: String): Session? {
                val parts = s.split("|")
                if (parts.firstOrNull() != "v1") return null
                val kv = parts.drop(1).mapNotNull {
                    val i = it.indexOf('='); if (i < 0) null
                    else it.substring(0, i) to it.substring(i + 1)
                }.toMap()
                val display = kv["display"]?.toIntOrNull() ?: return null
                val w = kv["w"]?.toIntOrNull() ?: return null
                val h = kv["h"]?.toIntOrNull() ?: return null
                val x = kv["x"]?.toFloatOrNull() ?: return null
                val y = kv["y"]?.toFloatOrNull() ?: return null
                if (w <= 0 || h <= 0) return null
                val sess = Session(Bounds(w, h), display, Cursor(x, y))
                if (kv["drag"] == "true") sess.dragStart()
                return sess
            }
        }
    }

    /**
     * Touch classifier: raw surface events -> intents.
     * 1 finger quick + still = tap; 1 finger held still = long-press;
     * 1 finger held then moved = drag; 2 fingers vertical = scroll;
     * 2 fingers spread change = pinch. Thresholds house-chosen.
     */
    class Classifier(
        val tapMaxMs: Long = 250,
        val longPressMs: Long = 500,
        val slopPx: Float = 24f
    ) {
        enum class Phase { DOWN, MOVE, UP }
        data class Touch(val phase: Phase, val pointers: Int,
                         val x: Float, val y: Float, val tMs: Long,
                         val spanPx: Float = 0f)

        private var downAt = 0L
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var lastT = 0L
        private var lastSpan = 0f
        private var moved = false
        private var dragArmed = false

        fun onTouch(session: Session, t: Touch): List<Intent> {
            val out = mutableListOf<Intent>()
            when (t.phase) {
                Phase.DOWN -> {
                    downAt = t.tMs; downX = t.x; downY = t.y
                    lastX = t.x; lastY = t.y; lastT = t.tMs
                    lastSpan = t.spanPx; moved = false; dragArmed = false
                }
                Phase.MOVE -> {
                    val dx = t.x - lastX; val dy = t.y - lastY
                    val dt = (t.tMs - lastT).coerceAtLeast(1)
                    if (hypot(t.x - downX, t.y - downY) > slopPx) moved = true
                    when {
                        t.pointers >= 2 && lastSpan > 0f &&
                            abs(t.spanPx - lastSpan) > slopPx -> {
                            out += session.pinch(t.spanPx / lastSpan)
                            lastSpan = t.spanPx
                        }
                        t.pointers >= 2 -> out += session.scrollBy(dy)
                        dragArmed -> out += session.moveBy(dx, dy, dt)
                        moved && t.tMs - downAt >= longPressMs -> {
                            dragArmed = true
                            out += session.dragStart()
                            out += session.moveBy(dx, dy, dt)
                        }
                        moved -> out += session.moveBy(dx, dy, dt)
                    }
                    lastX = t.x; lastY = t.y; lastT = t.tMs
                }
                Phase.UP -> {
                    val held = t.tMs - downAt
                    when {
                        dragArmed -> out += session.dragEnd()
                        !moved && held >= longPressMs -> out += session.longPress()
                        !moved && held <= tapMaxMs -> out += session.tap()
                    }
                    dragArmed = false
                }
            }
            return out
        }
    }

    /**
     * Intent -> broker shell command, same `input -d` lane Gestures.kt uses.
     * Move/DragMove emit nothing (cursor is overlay-only until a press —
     * divergence: PortalPad injects hover/pointer events continuously;
     * shell `input` has no hover verb, so house v1 presses at cursor).
     * Returns null when no injection is needed.
     */
    fun commandFor(displayId: Int, intent: Intent): String? {
        fun c(v: Float) = v.toInt()
        return when (intent) {
            is Intent.Move, is Intent.DragMove, is Intent.DragStart -> null
            is Intent.Tap ->
                "input -d $displayId tap ${c(intent.cursor.x)} ${c(intent.cursor.y)}"
            is Intent.LongPress ->
                "input -d $displayId swipe ${c(intent.cursor.x)} ${c(intent.cursor.y)} " +
                "${c(intent.cursor.x)} ${c(intent.cursor.y)} 600"
            is Intent.DragEnd ->
                "input -d $displayId tap ${c(intent.cursor.x)} ${c(intent.cursor.y)}"
            is Intent.Scroll -> {
                val y2 = (intent.cursor.y - intent.dy).toInt()
                "input -d $displayId swipe ${c(intent.cursor.x)} ${c(intent.cursor.y)} " +
                "${c(intent.cursor.x)} $y2 120"
            }
            is Intent.Pinch -> {
                // Shell input has no pinch verb; approximate with a
                // two-point drag note for the broker organ. DESIGN-ONLY
                // until the shell organ grows injectPinch parity.
                null
            }
        }
    }
}
