package com.zachery.omnidevient.system

import android.content.Context
import com.zachery.omnidevient.broker.BrokerClient
import com.zachery.omnidevient.broker.SelfStart
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.door.A11yEngine
import com.zachery.omnidevient.engine.EngineService
import com.zachery.omnidevient.hub.HubClient
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject

/**
 * RESILIENCE / SELF-HEALING (Zachary's gap order, 2026-11-30 —
 * the lane died overnight twice; this is the answer that does
 * not need his tap): a plain per-leg health picture, and a
 * recovery pass that re-establishes everything re-establishable
 * from inside the app:
 *   - broker: re-attach (the broker server is shell-side; if the
 *     SERVER itself is dead, only Shizuku's Start revives its
 *     parentage — stated plainly as his-tap, never disguised);
 *   - hub link: restart the engine + retry after auth failure;
 *   - accessibility: merge-enable via SystemManager (never
 *     overwrite), which rebinds when the platform allows;
 *   - engine: start the foreground service.
 * Boot persistence stands on the fitted legs: BootReceiver →
 * EngineService (fitted Day 1) and the broker's self-start leg
 * (fitted Day 2). Broker wording comes from live readings via
 * BrokerHealthText — never a hardcoded state (the old constant
 * NO_ENDPOINT string misdiagnosed a dead broker server as a
 * pairing problem on 2026-12-13).
 */
object LaneHealth {

    fun status(context: Context): JSONObject {
        val broker = BrokerClient.isGranted()
        val a11y = A11yEngine.isBound()
        val link = BeingState.link.name
        return JSONObject()
            .put("brokerAttached", broker)
            .put("accessibilityBound", a11y)
            .put("hubLink", link)
            .put("hubLastResult", BeingState.lastBeatResult)
            .put("brokerSelfStart", BrokerHealthText.describe(broker, SelfStart.lastState))
            .put("plain", plain(context, broker, a11y, link))
    }

    private fun plain(context: Context, broker: Boolean, a11y: Boolean, link: String): String {
        val down = mutableListOf<String>()
        if (!broker) down.add("broker lane (shell power) — server may be down; Shizuku+ Start is the tap that revives it")
        if (!a11y) down.add("accessibility engine — recoverable from here via merge-enable")
        if (link != "LIVE") down.add("hub link ($link) — recoverable from here via engine restart")
        return if (down.isEmpty()) "All legs up: broker attached, accessibility bound, hub linked."
        else "Down: ${down.joinToString("; ")}."
    }

    fun statusText(context: Context): String {
        val s = status(context)
        android.util.Log.i("Omnidevient/LaneHealth",
            "leg_check broker=${s.optBoolean("brokerAttached")} " +
                "a11y=${s.optBoolean("accessibilityBound")} hub=${s.optString("hubLink")}")
        return s.optString("plain")
    }

    /** Re-establish everything that does not need his tap. Reports per leg. */
    fun recover(context: Context): String {
        val lines = mutableListOf<String>()
        val attached = try { BrokerClient.attach() } catch (e: Exception) { false }
        lines.add("broker re-attach: ${if (BrokerClient.isGranted()) "attached (uid 2000 lane live)" else "still down — if the broker server itself died, Shizuku+ Start (his tap) is the revival; attach returned $attached"}")
        if (!A11yEngine.isBound()) {
            val r = SystemManager.ensureOwnAccessibility(context)
            lines.add("accessibility merge-enable: ${if (r.ok) "BOUND again" else "held — ${r.detail}"}")
        } else lines.add("accessibility: already bound, untouched")
        try {
            EngineService.stop(context)
            HubClient.retryAfterAuthFailure()
            EngineService.start(context)
            lines.add("hub link: engine restarted; the heart re-registers on its own cycle")
        } catch (e: Exception) {
            lines.add("hub link: engine restart failed — ${e.javaClass.simpleName}: ${e.message}")
        }
        EventOutbox.record(context, "RECOVERY", JSONObject().put("report", lines.joinToString(" | ").take(280)))
        return lines.joinToString("\n")
    }

    fun runProbe(context: Context): String {
        val s = status(context)
        val ok = s.optBoolean("brokerAttached") && s.optBoolean("accessibilityBound")
        val out = JSONObject().put("organ", "LANE_HEALTH").put("status", s)
            .put("allOk", ok)
        val json = out.toString()
        ProbeSink.write(context, "lane-health", json)
        // Real-time telemetry, failure-only (Zachary's order,
        // 2026-11-30): a down leg is streamed to the hub the
        // moment it is seen, under the job contract (service
        // "telemetry"). Silence means healthy — a green check
        // posts nothing.
        if (!ok) {
            HubClient.postJob(
                "TELEMETRY: leg down", "telemetry",
                JSONObject().put("plain", s.optString("plain"))
                    .put("brokerAttached", s.optBoolean("brokerAttached"))
                    .put("accessibilityBound", s.optBoolean("accessibilityBound"))
                    .put("hubLink", s.optString("hubLink"))
            ) { _, _ -> }
        }
        return json
    }
}
