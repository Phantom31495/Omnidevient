package com.zachery.omnidevient.face

import android.content.Context
import android.content.res.Configuration
import android.os.BatteryManager
import android.os.StatFs
import android.os.Environment
import com.zachery.omnidevient.core.LearnedStore
import com.zachery.omnidevient.forge.Forge
import com.zachery.omnidevient.system.ResourceManager
import com.zachery.omnidevient.system.SystemManager
import java.util.Calendar

/**
 * PROSPECTS — algorithmic prospect-filling (Zachary's order,
 * 2026-12-02 03:51: "Every needed UI element is to be CONTEXTUAL,
 * and use algorithmic prospects to fill inputs — like sliders,
 * multiple switches/on-offs — and use your most creative design
 * and the technology you're built upon to make me feel
 * understood").
 *
 * A prospect is a control the being generates AT THIS MOMENT from
 * live context — time of day, battery, storage, the device's own
 * current values read back through the organs, and what has
 * verifiably worked for him before (LearnedStore). It arrives
 * PRE-FILLED: a slider sits at the current value with the
 * suggested value named on its face; a switch shows the current
 * state with the suggested state named. He adjusts or confirms —
 * he never enters from zero, and he never hunts a dashboard for
 * the control: the relevant ones come to the conversation.
 *
 * Law:
 * - A prospect is a suggestion, never a silent commit. Moving a
 *   control applies through the SAME verified organ paths as the
 *   Forge (settings writes carry SystemManager's settled
 *   readback; Forge acts carry their own readbacks), the result
 *   is stated once on the card, and every application records the
 *   exact prior value so **Undo** restores it through the same
 *   path.
 * - Generation is deterministic rules over measured context —
 *   fast, predictable, provable — not a language model's guess.
 *   The brain talks; the prospects compute.
 * - Only what is relevant now is generated (capped at 4 on the
 *   face). Absent means not relevant, never greyed-out clutter.
 * - Generation reads device state through the broker-backed
 *   organs, so it runs off the main thread (MainActivity does).
 */
object Prospects {

    enum class Kind { SLIDER, SWITCH, ACTION }

    data class Prospect(
        val id: String,
        val kind: Kind,
        val title: String,
        /** Why this, in his language — one short line, no chatter. */
        val hint: String,
        /** Slider: step labels; index = position. Unused otherwise. */
        val steps: List<String> = emptyList(),
        val currentIndex: Int = 0,
        val suggestedIndex: Int = 0,
        val currentOn: Boolean = false,
        val suggestedOn: Boolean = false,
        val priority: Int = 0,
        /** Apply a slider position / switch state; returns the organ's verified result. */
        val apply: (Context, Int, Boolean) -> String,
        /** Restore the exact value captured at generation time. */
        val undo: (Context) -> String
    )

    private val TIMEOUT_STEPS = listOf("30 sec", "1 min", "2 min", "5 min", "10 min", "30 min", "Never")
    private val TIMEOUT_MS = listOf(30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000, Int.MAX_VALUE)
    private val FONT_STEPS = listOf("0.80", "0.85", "0.90", "0.95", "1.00", "1.10", "1.20", "1.30")

    fun generate(context: Context): List<Prospect> {
        val out = mutableListOf<Prospect>()
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        val nightHours = hour >= 19 || hour < 6
        val lateNight = hour >= 22 || hour < 5
        val bm = context.getSystemService(BatteryManager::class.java)
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val lowBattery = pct in 1..25

        // ---- screen timeout (slider) ----
        try {
            val curMs = SystemManager.getSetting("system", "screen_off_timeout").toIntOrNull() ?: 600_000
            val curIdx = TIMEOUT_MS.indices.minByOrNull { kotlin.math.abs(TIMEOUT_MS[it] - curMs) } ?: 4
            val sugIdx = when {
                lowBattery -> 1
                nightHours -> 1
                else -> 4
            }
            val prior = curMs
            out.add(Prospect(
                id = "timeout", kind = Kind.SLIDER,
                title = "Screen stays on",
                hint = when {
                    lowBattery -> "Battery is at $pct% — shorter saves power"
                    nightHours -> "It's evening — shorter suits the night"
                    else -> "Daytime setting"
                },
                steps = TIMEOUT_STEPS, currentIndex = curIdx, suggestedIndex = sugIdx,
                priority = if (lowBattery) 85 else 55,
                apply = { _, idx, _ ->
                    val r = SystemManager.setSetting("system", "screen_off_timeout", TIMEOUT_MS[idx].toString())
                    "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                },
                undo = { ctx ->
                    val r = SystemManager.setSetting("system", "screen_off_timeout", prior.toString())
                    "${if (r.ok) "OK" else "FAILED"}: restored ${TIMEOUT_STEPS[TIMEOUT_MS.indices.minByOrNull { kotlin.math.abs(TIMEOUT_MS[it] - prior) } ?: curIdx]}"
                }
            ))
        } catch (e: Exception) { }

        // ---- font scale (slider) — readability is a standing need ----
        try {
            val cur = SystemManager.getSetting("system", "font_scale").toFloatOrNull() ?: 1.0f
            val curIdx = FONT_STEPS.indices.minByOrNull { kotlin.math.abs(FONT_STEPS[it].toFloat() - cur) } ?: 4
            val sugIdx = if (curIdx < 4) 4 else curIdx
            val prior = SystemManager.getSetting("system", "font_scale")
            out.add(Prospect(
                id = "font", kind = Kind.SLIDER,
                title = "Text size",
                hint = if (sugIdx > curIdx) "Bigger reads easier" else "Set where your eyes like it",
                steps = FONT_STEPS, currentIndex = curIdx, suggestedIndex = sugIdx,
                priority = 45,
                apply = { _, idx, _ ->
                    val r = SystemManager.setSetting("system", "font_scale", FONT_STEPS[idx])
                    "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                },
                undo = { _ ->
                    val r = SystemManager.setSetting("system", "font_scale", prior)
                    "${if (r.ok) "OK" else "FAILED"}: text size restored to $prior"
                }
            ))
        } catch (e: Exception) { }

        // ---- night mode (switch) ----
        try {
            val curOn = (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val priorMode = when {
                curOn -> "on"
                else -> "off"
            }
            out.add(Prospect(
                id = "night", kind = Kind.SWITCH,
                title = "Night mode",
                hint = when {
                    hour >= 19 -> "It's evening"
                    hour < 6 -> "It's night"
                    else -> "It's daytime"
                },
                currentOn = curOn, suggestedOn = nightHours,
                priority = 60,
                apply = { _, _, on -> Forge.setNightMode(if (on) "on" else "off") },
                undo = { _ -> Forge.setNightMode(priorMode) }
            ))
        } catch (e: Exception) { }

        // ---- immersive (switch) ----
        try {
            val curPc = SystemManager.getSetting("global", "policy_control")
            val curOn = curPc.isNotEmpty() && curPc != "null"
            out.add(Prospect(
                id = "immersive", kind = Kind.SWITCH,
                title = "Full screen (hide the bars)",
                hint = if (lateNight) "For watching and reading at night" else "More room for what's open",
                currentOn = curOn, suggestedOn = lateNight,
                priority = 40,
                apply = { _, _, on -> Forge.setImmersive(if (on) "full" else "off") },
                undo = { _ -> Forge.setImmersive(if (curOn) "full" else "off") }
            ))
        } catch (e: Exception) { }

        // ---- grayscale (switch) ----
        try {
            val cur = SystemManager.getSetting("secure", "accessibility_display_daltonizer_enabled")
            val curOn = cur == "1"
            out.add(Prospect(
                id = "gray", kind = Kind.SWITCH,
                title = "Grayscale (easy on the eyes)",
                hint = if (lateNight) "Late — softer on the eyes" else "Colour stays as it is by day",
                currentOn = curOn, suggestedOn = lateNight,
                priority = if (lateNight) 58 else 30,
                apply = { _, _, on ->
                    val r = SystemManager.setSetting("secure", "accessibility_display_daltonizer_enabled", if (on) "1" else "0")
                    "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                },
                undo = { _ ->
                    val r = SystemManager.setSetting("secure", "accessibility_display_daltonizer_enabled", cur)
                    "${if (r.ok) "OK" else "FAILED"}: grayscale restored"
                }
            ))
        } catch (e: Exception) { }

        // ---- cache trim (action) — only when storage is tight ----
        try {
            val stat = StatFs(Environment.getDataDirectory().path)
            val freePct = if (stat.totalBytes > 0) (stat.availableBytes * 100 / stat.totalBytes).toInt() else 100
            if (freePct < 15) {
                out.add(Prospect(
                    id = "trim", kind = Kind.ACTION,
                    title = "Free up space",
                    hint = "Storage is $freePct% free — trimming caches is safe",
                    priority = 100,
                    apply = { ctx, _, _ ->
                        val r = ResourceManager.trimCaches(ctx)
                        "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                    },
                    undo = { _ -> "Caches rebuild themselves as apps run — nothing to undo." }
                ))
            }
        } catch (e: Exception) { }

        // Learned ordering: prospects whose family has verifiably
        // worked for him before rise. Quiet signal, no chatter.
        val learnedKinds = try {
            LearnedStore.entries(context).takeLast(40)
                .filter { it.optBoolean("verified") }
                .map { it.optString("kind") + ":" + it.optString("key") }
        } catch (e: Exception) { emptyList() }
        val boost = if (learnedKinds.any { it.contains("trim", true) || it.contains("storage", true) }) 5 else 0

        return out.sortedByDescending { it.priority + if (it.id == "trim") boost else 0 }.take(4)
    }
}
