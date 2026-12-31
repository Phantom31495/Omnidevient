package com.zachery.omnidevient.hands

import android.content.Context
import android.util.Log
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.door.OmniAccessibilityService
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * The Day 3 hands proof driver (headless, Q49): fits the H1
 * session, runs the H2 fused-read proof set — the control (our own
 * face), the GPU-black case (Image Toolbox), the reader-miss case
 * (MP Manager), the canvas-text case (Yantra) — and the H4
 * compiler + verified dispatch set. Everything is read back from
 * the device; nothing here assumes.
 */
object HandsProbe {

    private const val TAG = "Omnidevient/HandsProbe"
    private const val OWN = "com.zachery.omnidevient"
    private const val IMAGE_TOOLBOX = "ru.tech.imageresizershrinker"
    private const val MP_MANAGER = "io.github.abdurazaaqmohammed.MPManager"
    private const val YANTRA = "com.coderGtm.yantra.pro"

    fun runFusion(context: Context): String {
        val out = JSONObject()
        val sessionOk = HandsDisplay.ensure(context)
        HandsDisplay.heartbeat(context)
        out.put("session", HandsDisplay.stateJson(context).put("ensureOk", sessionOk))
        // unfiltered window census: where windows actually live
        val svc0 = OmniAccessibilityService.instance
        if (svc0 != null) {
            val census = JSONArray()
            for (w in FusedReader.readElements(svc0, -1)) {
                census.put(JSONObject().put("displayId", w.displayId).put("pkg", w.pkg)
                    .put("nodes", w.nodes.size).put("type", w.type))
            }
            out.put("windowCensusBefore", census)
        }
        out.put("ocrAvailability", OcrEngine.availability(context))
        val cases = JSONArray()
        // frame-delivery timeline on the control launch: which
        // pixel witness delivers, and when (Day 3 fitting evidence)
        val timeline = JSONArray()
        val t0 = HandsDisplay.launchApp(context, OWN)
        timeline.put(JSONObject().put("launch", t0))
        for (i in 1..4) {
            Thread.sleep(1_200)
            HandsDisplay.refreshStats(force = true)
            val svc = OmniAccessibilityService.instance
            var shotVar = -1.0
            if (svc != null) {
                val bmp = FusedReader.screenshotDisplay(svc, HandsDisplay.displayId)
                if (bmp != null) shotVar = FusedReader.bitmapStats(bmp).second
            }
            timeline.put(JSONObject()
                .put("t", i).put("framesReceived", HandsDisplay.framesReceived)
                .put("readerVariance", HandsDisplay.frameVariance)
                .put("screenshotVariance", shotVar)
                .put("screenshotError", FusedReader.lastScreenshotError))
        }
        out.put("frameTimeline", timeline)
        // control: our own face on our own display
        cases.put(fusionCase(context, OWN, "control-own-face"))
        cases.put(fusionCase(context, IMAGE_TOOLBOX, "gpu-black-case"))
        cases.put(fusionCase(context, MP_MANAGER, "reader-miss-case"))
        cases.put(fusionCase(context, YANTRA, "canvas-text-case"))
        out.put("cases", cases)
        val json = out.toString()
        ProbeSink.write(context, "hands", json)
        Log.i(TAG, "fusion probe: $json")
        val states = (0 until cases.length()).joinToString(", ") {
            val c = cases.getJSONObject(it)
            "${c.getString("case")}=${c.getJSONObject("fusion").getString("state")}"
        }
        OrganState.hands = "fitted (Day 3): own display session live (id=${HandsDisplay.displayId}); fused reads: $states — proof/DAY3-H1H2-PROOF.md"
        OrganState.changed()
        return json
    }

    private fun fusionCase(context: Context, pkg: String, label: String): JSONObject {
        val launch = HandsDisplay.launchApp(context, pkg)
        Thread.sleep(5_000)
        HandsDisplay.heartbeat(context)
        // Window registration on a young display lags the launch;
        // poll briefly for the target's window before the fused
        // read so slow registration is not misread as a miss.
        val svc = OmniAccessibilityService.instance
        if (svc != null) {
            var waited = 0
            while (waited < 5) {
                val wins = FusedReader.readElements(svc, HandsDisplay.displayId)
                if (wins.any { it.pkg == pkg }) break
                Thread.sleep(800)
                waited++
            }
        }
        val fusion = FusedReader.read(context, pkg, HandsDisplay.displayId)
        val fj = fusion.toJson()
        fj.put("screenshotError", FusedReader.lastScreenshotError)
        fj.put("framesReceived", HandsDisplay.framesReceived)
        fj.put("frameError", HandsDisplay.frameError)
        fj.put("snapshotNote", HandsDisplay.lastSnapshotNote)
        // sample node texts for the record (first 8 non-empty)
        val service = OmniAccessibilityService.instance
        if (service != null) {
            val wins = FusedReader.readElements(service, HandsDisplay.displayId)
            val texts = JSONArray()
            for (w in wins.filter { it.pkg == pkg }) {
                for (n in w.nodes) {
                    val t = n.text.ifEmpty { n.desc }
                    if (t.isNotEmpty() && texts.length() < 8) texts.put(t.take(60))
                }
            }
            fj.put("sampleTexts", texts)
        }
        return JSONObject().put("case", label).put("launch", launch).put("fusion", fj)
    }

    fun runGestures(context: Context): String {
        val out = JSONObject()
        out.put("session", HandsDisplay.stateJson(context))
        // compiler fixtures
        val plans = JSONArray()
        plans.put(GestureCompiler.tap(540f, 1200f).toJson())
        plans.put(GestureCompiler.doubleTap(540f, 1200f).toJson())
        plans.put(GestureCompiler.longPress(540f, 1200f).toJson())
        plans.put(GestureCompiler.scrollDown(540f, 700f, 1700f).toJson())
        plans.put(GestureCompiler.stressPlan().toJson())
        val invalid = GestureCompiler.Plan(
            "invalidNegative",
            listOf(GestureCompiler.Stroke(listOf(-5f to 100f, 100f to 100f), 0, 100))
        )
        plans.put(invalid.toJson())
        out.put("plans", plans)
        // verified dispatch on the own display: scroll MP Manager's surface
        val launch = HandsDisplay.launchApp(context, MP_MANAGER)
        Thread.sleep(4_000)
        val scroll = GestureCompiler.scrollDown(540f, 700f, 1700f)
        val dispatch = Hands.dispatchOnOwnDisplay(context, scroll, MP_MANAGER)
        out.put("dispatchOwnDisplay", JSONObject()
            .put("launch", launch)
            .put("transport", dispatch.transport)
            .put("ok", dispatch.ok)
            .put("detail", dispatch.detail))
        // the real-display path must refuse without his word
        val gated = Hands.dispatchRealDisplay(context, GestureCompiler.tap(100f, 100f))
        out.put("dispatchRealDisplay", JSONObject()
            .put("transport", gated.transport).put("ok", gated.ok).put("detail", gated.detail))
        // inbound vocabulary so far
        val counts = JSONObject()
        for ((k, v) in OmniAccessibilityService.inboundCounts()) counts.put(k, v)
        out.put("inboundCounts", counts)
        // touch classifier fixtures
        val cls = JSONObject()
        cls.put("tapSeq", GestureCompiler.classifyTouch(listOf(
            Triple(100f, 100f, 0L), Triple(101f, 100f, 80L))))
        cls.put("longSeq", GestureCompiler.classifyTouch(listOf(
            Triple(100f, 100f, 0L), Triple(100f, 101f, 700L))))
        cls.put("swipeUpSeq", GestureCompiler.classifyTouch(listOf(
            Triple(300f, 900f, 0L), Triple(300f, 300f, 200L))))
        out.put("touchClassifier", cls)
        val json = out.toString()
        ProbeSink.write(context, "gestures", json)
        Log.i(TAG, "gesture probe: $json")
        OrganState.gestures = "fitted (Day 3): compiler chunks/validates to the AOSP caps; own-display dispatch verified by fused re-read (ok=${dispatch.ok}); real-display D1 path GATED_NO_WORD — proof/DAY3-H4-PROOF.md"
        OrganState.changed()
        return json
    }
}
