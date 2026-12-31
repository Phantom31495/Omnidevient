package com.zachery.omnidevient.door

import android.content.Context
import android.os.Build
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * A11YFULL — the accessibility organ's on-device verdict probe
 * (v2.10.0). READ-ONLY by design: it never taps, gestures, fires
 * a global action, or captures a screenshot, so it can run while
 * Zachary is using the phone (even on a voice call) without
 * moving his screen. What it proves is the organ's STATE on this
 * device: his grant vs the live binding, capabilities as the
 * platform reports them (not as the XML declares them), windows
 * actually readable, the gesture validator's AOSP caps enforced
 * in memory, the global-action catalog fitted, the screenshot
 * guard chain, Sense hosting, and keep-alive accounting with
 * state-file freshness.
 *
 * Honesty rules: a step that cannot be proven without acting is
 * reported as capability-present, never as exercised. If the
 * service is not enabled or not bound, allOk is false and the
 * detail says which — the probe never papers over the gap.
 * Writes probe/a11y-full.json via ProbeSink.
 */
object A11yFullProbe {

    fun run(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
        }

        val report = A11yAwareness.report(context)
        val enabled = report.optBoolean("enabledInSettings")
        val bound = report.optBoolean("bound")
        val health = report.optString("health")

        step("enabledInSettings", enabled,
            if (enabled) "component present in Settings enabled-accessibility list"
            else "component NOT in Settings enabled list — his grant is absent or was revoked")
        step("bound", bound,
            if (bound) "service instance live, connState=${report.optString("connState")}"
            else "no live service instance (health=$health)")
        step("healthVerdict", health == "LIVE" || health == "DEGRADED",
            "health=$health; ${report.optString("organLine")}")

        val caps = report.optJSONObject("capabilities")
        if (caps == null) {
            step("capabilities", false,
                "unbound — platform capabilities unknown (declaration in XML is not proof)")
        } else {
            val missing = caps.optJSONArray("missing")
            val missingCount = missing?.length() ?: 0
            step("capabilities", missingCount == 0,
                "retrieve=${caps.optBoolean("retrieveWindowContent")} " +
                    "gestures=${caps.optBoolean("performGestures")} " +
                    "screenshot=${caps.optBoolean("takeScreenshot")} " +
                    "viewIds=${caps.optBoolean("reportViewIds")} " +
                    "interactiveWindows=${caps.optBoolean("retrieveInteractiveWindows")} " +
                    "notImportantViews=${caps.optBoolean("includeNotImportantViews")} " +
                    "isAccessibilityTool=${caps.optBoolean("isAccessibilityTool")} " +
                    "missing=${missing?.toString() ?: "[]"}")
        }

        val subscribed = report.optJSONArray("subscribedEventTypes")
        step("eventSubscription", bound && (subscribed?.length() ?: 0) >= 12,
            "platform delivers ${subscribed?.length() ?: 0} event types: ${subscribed?.toString() ?: "[]"}")

        val win = report.optJSONObject("windows")
        step("windowContentReadable",
            bound && win != null && win.optBoolean("rootReadable"),
            "windows=${win?.optInt("count") ?: 0} packages=${win?.optJSONArray("packages")?.toString() ?: "[]"} " +
                "active=${win?.optString("activePackage") ?: ""} rootReadable=${win?.optBoolean("rootReadable") ?: false}")

        // Gesture validator self-check, in memory only — no dispatch.
        val dm = context.resources.displayMetrics
        fun stroke(x: Float, y: Float, start: Long, dur: Long) =
            A11yCore.StrokeSpec(listOf(x to y), start, dur)
        val validOk = A11yCore.validateGesture(
            listOf(stroke(100f, 100f, 0, 60)), dm.widthPixels, dm.heightPixels).isEmpty()
        val tooMany = A11yCore.validateGesture(
            (0..20).map { stroke(100f, 100f, it * 100L, 50) },
            dm.widthPixels, dm.heightPixels).isNotEmpty()
        val tooLong = A11yCore.validateGesture(
            listOf(stroke(100f, 100f, 59_000, 2_000)),
            dm.widthPixels, dm.heightPixels).isNotEmpty()
        val outOfBounds = A11yCore.validateGesture(
            listOf(stroke(dm.widthPixels + 50f, 100f, 0, 60)),
            dm.widthPixels, dm.heightPixels).isNotEmpty()
        val negative = A11yCore.validateGesture(
            listOf(stroke(-1f, 100f, 0, 60)),
            dm.widthPixels, dm.heightPixels).isNotEmpty()
        step("gestureValidatorCaps", validOk && tooMany && tooLong && outOfBounds && negative,
            "validPlanPasses=$validOk 21StrokesRejected=$tooMany spanOver60sRejected=$tooLong " +
                "outOfBoundsRejected=$outOfBounds negativeRejected=$negative " +
                "(display ${dm.widthPixels}x${dm.heightPixels}; nothing dispatched)")

        step("globalActionCatalog", A11yAction.GLOBAL_ACTIONS.size >= 20,
            "${A11yAction.GLOBAL_ACTIONS.size} actions fitted: " +
                A11yAction.GLOBAL_ACTIONS.keys.joinToString(",") +
                " (catalog presence only — no action fired by this probe)")

        step("realDisplayGate",
            true,
            "Q23 word given=${A11yAction.realDisplayWordGiven(context)} " +
                "(default off; coordinate dispatch stays gated until his word)")

        val shotGuard = when {
            Build.VERSION.SDK_INT < 30 -> "API ${Build.VERSION.SDK_INT} < 30 — screenshot unavailable, guard will refuse"
            !bound -> "API ${Build.VERSION.SDK_INT} ok; unbound — guard will refuse until bound"
            caps?.optBoolean("takeScreenshot") == true ->
                "API ${Build.VERSION.SDK_INT} ok, bound, canTakeScreenshot present — capture permitted (not captured by this probe)"
            else -> "bound but platform reports canTakeScreenshot absent — guard will refuse"
        }
        step("screenshotGuardChain",
            Build.VERSION.SDK_INT >= 30 && bound && caps?.optBoolean("takeScreenshot") == true,
            shotGuard)

        val senseAttached = try {
            com.zachery.omnidevient.sense.SenseOverlay.attached
        } catch (e: Exception) { false }
        step("senseHosted", senseAttached || !bound,
            "Sense overlay attached=$senseAttached " +
                "(hosted from this service as TYPE_ACCESSIBILITY_OVERLAY; " +
                "disabled-in-Forge also reads false — check Sense config before calling it a fault)")

        val age = report.optLong("stateAgeMs", -1)
        step("keepAliveState",
            report.optLong("connectCount") >= 1 && age in 0..600_000,
            "connects=${report.optLong("connectCount")} disconnects=${report.optLong("disconnectCount")} " +
                "interrupts=${report.optLong("interruptCount")} " +
                "rejectedTransitions=${report.optLong("rejectedTransitions")} " +
                "stateFileAgeMs=$age windowEvents=${report.optLong("windowEvents")} " +
                "foreground=${report.optString("foregroundPackage")}")

        val allOk = (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") }
        val out = JSONObject()
            .put("organ", "A11Y_FULL")
            .put("readOnly", true)
            .put("health", health)
            .put("steps", steps)
            .put("allOk", allOk)
            .put("report", report)
        val json = out.toString()
        ProbeSink.write(context, "a11y-full", json)
        EventOutbox.record(context, "PROBE", JSONObject()
            .put("organ", "A11Y_FULL").put("allOk", allOk).put("health", health))
        return json
    }
}
