package com.zachery.omnidevient.hands

import android.accessibilityservice.GestureDescription
import android.content.Context
import android.graphics.Path
import android.os.Handler
import android.os.Looper
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.door.DoorBoard
import com.zachery.omnidevient.door.OmniAccessibilityService
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/**
 * H4 — the gesture compiler (Q28, lane-d take #15, lane-h1h2):
 * named gesture intents compile to stroke plans; plans are chunked
 * to the AOSP caps (≤20 strokes, ≤60 s per dispatch, lead-in
 * counted) and validated BEFORE dispatch; dispatch is verified —
 * by GestureResultCallback on the D1 path, and by a fused re-read
 * on the broker-input path. Accepted is never treated as executed.
 *
 * Transports, in ladder order:
 *  - OWN DISPLAY (the H1 workplace): the broker's `input -d` lane.
 *    A polyline stroke is approximated by chained straight swipes
 *    (the shell input verb's shape) — the approximation is named
 *    in the plan, never hidden.
 *  - REAL DISPLAY (D1 dispatchGesture): the platform aims this API
 *    at the default display only. It is ARMED but gated behind his
 *    word (Q23) — a face-set flag that defaults off. Without the
 *    flag, dispatch returns GATED_NO_WORD and nothing moves.
 *
 * Inbound vocabulary: D1's event stream (clicks, scrolls, touch
 * interactions, window changes) plus this app's own surfaces
 * (GestureActivity's touch classifier: tap / long-press / swipes
 * by geometry) compile into named inbound intents.
 */
object GestureCompiler {

    data class Stroke(val points: List<Pair<Float, Float>>, val startMs: Long, val durationMs: Long)
    data class Plan(
        val name: String,
        val strokes: List<Stroke>,
        val notes: String = ""
    ) {
        val totalMs: Long
            get() = strokes.maxOfOrNull { it.startMs + it.durationMs } ?: 0
        /** Chunked to the caps: ≤20 strokes and ≤60 s span per chunk. */
        fun chunks(): List<List<Stroke>> {
            val out = mutableListOf<List<Stroke>>()
            var current = mutableListOf<Stroke>()
            var spanStart = 0L
            for (s in strokes) {
                val wouldSpan = (s.startMs + s.durationMs) - spanStart
                if (current.isNotEmpty() && (current.size >= DoorBoard.GestureCompiler.MAX_STROKES || wouldSpan > DoorBoard.GestureCompiler.MAX_TOTAL_MS)) {
                    out += current
                    current = mutableListOf()
                    spanStart = s.startMs
                }
                if (current.isEmpty()) spanStart = s.startMs
                current += s
            }
            if (current.isNotEmpty()) out += current
            return out
        }
        fun validate(): String? {
            if (strokes.isEmpty()) return "empty plan"
            for (s in strokes) {
                if (s.points.isEmpty()) return "stroke with no points"
                if (s.durationMs <= 0) return "non-positive stroke duration"
                for ((x, y) in s.points) if (x < 0 || y < 0) return "negative point bounds"
            }
            for (chunk in chunks()) {
                val span = chunk.maxOf { it.startMs + it.durationMs } - chunk.minOf { it.startMs }
                val err = DoorBoard.GestureCompiler.validate(chunk.size, span)
                if (err != null) return "chunk invalid: $err"
            }
            return null
        }
        fun toJson(): JSONObject {
            val arr = JSONArray()
            for (s in strokes) {
                val pts = JSONArray()
                for ((x, y) in s.points) pts.put(JSONArray().put(x.toDouble()).put(y.toDouble()))
                arr.put(JSONObject().put("points", pts).put("startMs", s.startMs).put("durationMs", s.durationMs))
            }
            return JSONObject().put("name", name).put("strokes", arr)
                .put("totalMs", totalMs).put("chunks", chunks().size)
                .put("valid", validate() ?: "OK").put("notes", notes)
        }
    }

    fun tap(x: Float, y: Float): Plan =
        Plan("tap", listOf(Stroke(listOf(x to y), 0, 60)))

    fun doubleTap(x: Float, y: Float): Plan =
        Plan("doubleTap", listOf(
            Stroke(listOf(x to y), 0, 50),
            Stroke(listOf(x to y), 140, 50)
        ))

    fun longPress(x: Float, y: Float, ms: Long = 600): Plan =
        Plan("longPress", listOf(Stroke(listOf(x to y), 0, ms)))

    fun swipe(name: String, x1: Float, y1: Float, x2: Float, y2: Float, ms: Long = 300): Plan =
        Plan(name, listOf(Stroke(listOf(x1 to y1, x2 to y2), 0, ms)))

    fun scrollDown(cx: Float, top: Float, bottom: Float): Plan =
        swipe("scrollDown", cx, bottom, cx, top, 320)

    fun scrollUp(cx: Float, top: Float, bottom: Float): Plan =
        swipe("scrollUp", cx, top, cx, bottom, 320)

    /** A deliberately oversized plan (45 strokes) — the chunking proof fixture. */
    fun stressPlan(): Plan {
        val strokes = (0 until 45).map { i ->
            Stroke(listOf(100f + i * 10 to 400f, 100f + i * 10 to 900f), i * 100L, 80)
        }
        return Plan("stress45", strokes, "compiler fixture: must chunk into ≥3 valid chunks")
    }

    /** Classify a raw touch sequence from our own surfaces into a named intent (Q28 blend). */
    fun classifyTouch(points: List<Triple<Float, Float, Long>>): String {
        if (points.size < 2) return "tap"
        val first = points.first(); val last = points.last()
        val dx = last.first - first.first
        val dy = last.second - first.second
        val dist = Math.hypot(dx.toDouble(), dy.toDouble())
        val dur = last.third - first.third
        return when {
            dist < 24 && dur >= 500 -> "longPress"
            dist < 24 -> "tap"
            abs(dx) > abs(dy) && dx > 0 -> "swipeRight"
            abs(dx) > abs(dy) -> "swipeLeft"
            dy > 0 -> "swipeDown"
            else -> "swipeUp"
        }
    }
}

/** Dispatch + verification. */
object Hands {

    data class DispatchResult(val transport: String, val ok: Boolean, val detail: String)

    /** Content signature for verification re-reads: element texts + pixel ink. */
    fun contentSignature(context: Context, pkg: String, displayId: Int): String {
        val f = FusedReader.read(context, pkg, displayId)
        return "${f.state}|el=${f.elementCount}|ink=${"%.4f".format(f.inkFraction)}|ocr=${f.ocrElements.joinToString(",") { it.text.take(24) }}"
    }

    /**
     * Dispatch a plan onto the H1 workplace display through the
     * broker input lane, then verify by fused re-read: the read
     * after must differ from the read before (or match the expected
     * state the caller names). Returns the evidence either way.
     */
    fun dispatchOnOwnDisplay(context: Context, plan: GestureCompiler.Plan, verifyPkg: String): DispatchResult {
        val err = plan.validate()
        if (err != null) return DispatchResult("BROKER_INPUT", false, "plan invalid: $err")
        val displayId = HandsDisplay.displayId
        if (displayId <= 0) return DispatchResult("BROKER_INPUT", false, "hands display not alive")
        val before = contentSignature(context, verifyPkg, displayId)
        val results = mutableListOf<String>()
        var allOk = true
        for (chunk in plan.chunks()) {
            for (stroke in chunk) {
                val r = dispatchStrokeViaInput(displayId, stroke)
                results += r
                if (!r.startsWith("exit=0")) allOk = false
            }
        }
        Thread.sleep(450)
        val after = contentSignature(context, verifyPkg, displayId)
        val changed = before != after
        return DispatchResult(
            "BROKER_INPUT", allOk && changed,
            "strokes=${results.size} allExit0=$allOk contentChanged=$changed before='$before' after='$after'"
        )
    }

    private fun dispatchStrokeViaInput(displayId: Int, stroke: GestureCompiler.Stroke): String {
        val pts = stroke.points
        if (pts.size == 1) {
            val (x, y) = pts[0]
            val verb = if (stroke.durationMs >= 450) {
                "swipe ${x.toInt()} ${y.toInt()} ${x.toInt()} ${y.toInt()} ${stroke.durationMs}"
            } else {
                "tap ${x.toInt()} ${y.toInt()}"
            }
            val r = BrokerLane.exec("input -d $displayId $verb")
            return "exit=${r.exitCode}"
        }
        // polyline: chained straight swipes (named approximation)
        var ok = true
        for (i in 0 until pts.size - 1) {
            val (x1, y1) = pts[i]; val (x2, y2) = pts[i + 1]
            val segMs = (stroke.durationMs / (pts.size - 1)).coerceAtLeast(50)
            val r = BrokerLane.exec("input -d $displayId swipe ${x1.toInt()} ${y1.toInt()} ${x2.toInt()} ${y2.toInt()} $segMs")
            if (!r.ok) ok = false
        }
        return if (ok) "exit=0" else "exit=nonzero-chain"
    }

    /**
     * The D1 path — aimed by the platform at the REAL display.
     * Gated behind his word (Q23): the flag lives in the app's
     * prefs and only the face can set it. Default off. When the
     * flag is on, dispatch is callback-verified per chunk.
     */
    fun dispatchRealDisplay(context: Context, plan: GestureCompiler.Plan): DispatchResult {
        val allowed = context.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)
            .getBoolean("hands_real_word", false)
        if (!allowed) {
            return DispatchResult("D1_REAL_DISPLAY", false,
                "GATED_NO_WORD: his word for the real screen has not been given; nothing dispatched")
        }
        val err = plan.validate()
        if (err != null) return DispatchResult("D1_REAL_DISPLAY", false, "plan invalid: $err")
        val service = OmniAccessibilityService.instance
            ?: return DispatchResult("D1_REAL_DISPLAY", false, "D1 service not bound")
        var allOk = true
        val details = mutableListOf<String>()
        for (chunk in plan.chunks()) {
            val builder = GestureDescription.Builder()
            for (s in chunk) {
                val path = Path()
                path.moveTo(s.points[0].first, s.points[0].second)
                for (i in 1 until s.points.size) path.lineTo(s.points[i].first, s.points[i].second)
                builder.addStroke(GestureDescription.StrokeDescription(path, s.startMs, s.durationMs))
            }
            val latch = CountDownLatch(1)
            var completed = false
            var cancelled = false
            val accepted = service.dispatchGesture(
                builder.build(),
                object : android.accessibilityservice.AccessibilityService.GestureResultCallback() {
                    override fun onCompleted(g: GestureDescription?) { completed = true; latch.countDown() }
                    override fun onCancelled(g: GestureDescription?) { cancelled = true; latch.countDown() }
                },
                Handler(Looper.getMainLooper())
            )
            latch.await(5, TimeUnit.SECONDS)
            details += "accepted=$accepted completed=$completed cancelled=$cancelled"
            if (!accepted || !completed) allOk = false
        }
        return DispatchResult("D1_REAL_DISPLAY", allOk, details.joinToString("; "))
    }
}
