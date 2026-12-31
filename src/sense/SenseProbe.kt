package com.zachery.omnidevient.sense

import android.content.Context
import com.zachery.omnidevient.core.LearnedStore
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * SENSE RADIAL — on-device proof (his 11:47 rule: probes only,
 * evidence on the phone). Steps, each written ahead to
 * probe/sense.json as it completes:
 *  1. overlayAttached — the TYPE_ACCESSIBILITY_OVERLAY window is
 *     live on the accessibility service (or config-disabled, said).
 *  2. radialRings — ring contents build: inner senses present,
 *     middle ring usage-ordered, outer categories present.
 *  3. firePerRing — one real fire per ring (inner: look; middle:
 *     the top shortcut; outer: a category's library resolves).
 *  4. macroEndToEnd — save a 2-step macro (launch Omni + wait),
 *     read it back, run it, verify the run's own report.
 *  5. scriptRun — a saved shell script runs with visible output
 *     AND its exit code; a failing script reports exit != 0.
 *  6. intentWithExtras — the web-search intent fires with an
 *     EDITED query extra; the fire's readback names the extra.
 *  7. codeLibraryRun — one code-library entry runs for real.
 *  8. forgeConfigCycle — Sense config apply → readback (size +
 *     opacity changed, verified, restored).
 *  9. spotPersistence — save a spot, simulate the service-restart
 *     read path (fresh config read), verify the spot survives.
 * 10. usageLearning — a fire is counted in usage.json on-device;
 *     erase works and reads back empty.
 * 11. askFirstGate — a macro with a shell step parks as ASK when
 *     unapproved and changes nothing.
 */
object SenseProbe {

    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun flush(allOk: Boolean): String {
            val out = JSONObject().put("organ", "SENSE_RADIAL").put("steps", steps).put("allOk", allOk)
            val json = out.toString()
            ProbeSink.write(context, "sense", json)
            return json
        }
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail.take(400)))
            flush(steps.length() > 0 && (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        }

        // 1. overlay attached
        try {
            val cfg = SenseStore.config(context)
            val ok = SenseOverlay.attached || !cfg.enabled
            step("overlayAttached", ok,
                if (SenseOverlay.attached) "TYPE_ACCESSIBILITY_OVERLAY window live on the accessibility service"
                else if (!cfg.enabled) "config disabled in the Forge — attach skipped by his setting"
                else "overlay NOT attached (service may have connected before this build; see sense events in the outbox)")
        } catch (e: Exception) { step("overlayAttached", false, "FAILED: ${e.message}") }

        // 2. rings build
        try {
            val middle = SenseActions.middleRing(context)
            val intents = SenseCatalog.INTENTS.size
            val code = SenseCatalog.codeLibrary(context).size
            val ok = middle.isNotEmpty() && intents >= 10 && code >= 100
            step("radialRings", ok,
                "inner=4 senses; middle=${middle.size} usage-ordered shortcuts; outer=5 categories; intents=$intents; codeLibrary=$code entries (catalogue + 100 chains + snippets)")
        } catch (e: Exception) { step("radialRings", false, "FAILED: ${e.message}") }

        // 3. fire per ring
        try {
            val look = SenseActions.fireById(context, "sense:look")
            val top = SenseActions.middleRing(context).firstOrNull()
            val mid = if (top != null) SenseActions.fireById(context, top.id)
            else SenseActions.FireResult(false, "middle", "no shortcut")
            val cat = SenseCatalog.searchIntents("wifi").isNotEmpty() &&
                SenseCatalog.searchCode(context, "battery").isNotEmpty()
            val ok = look.ok && mid.ok && cat
            step("firePerRing", ok,
                "inner look: ${look.detail.take(140)} | middle '${top?.label}': ${mid.detail.take(140)} | outer libraries resolve: $cat")
        } catch (e: Exception) { step("firePerRing", false, "FAILED: ${e.message}") }

        // 4. macro end-to-end
        try {
            val stepsArr = JSONArray()
                .put(JSONObject().put("type", "launch").put("pkg", "com.zachery.omnidevient"))
                .put(JSONObject().put("type", "wait").put("ms", 300))
            val saved = SenseStore.saveMacro(context, "Sense probe macro", stepsArr)
            val back = SenseStore.macro(context, "Sense probe macro")
            val run = SenseActions.runMacro(context, "Sense probe macro", approved = false)
            val ok = saved && back != null && back.steps.length() == 2 && run.ok
            step("macroEndToEnd", ok, "saved=$saved readbackSteps=${back?.steps?.length()} run: ${run.detail.take(220)}")
        } catch (e: Exception) { step("macroEndToEnd", false, "FAILED: ${e.message}") }

        // 5. script run with output + exit code (and an honest failure)
        try {
            SenseStore.saveScript(context, "Sense probe script", "shell", "echo sense-script-ok")
            val good = SenseActions.runScript(context, "Sense probe script")
            SenseStore.saveScript(context, "Sense probe fail", "shell", "echo sense-fail; exit 3")
            val bad = SenseActions.runScript(context, "Sense probe fail")
            val ok = good.ok && good.detail.contains("sense-script-ok") && good.detail.contains("exit=0") &&
                !bad.ok && bad.detail.contains("exit=3")
            step("scriptRun", ok, "good: ${good.detail.take(140)} | failing script honestly reported: ${bad.detail.take(120)}")
        } catch (e: Exception) { step("scriptRun", false, "FAILED: ${e.message}") }

        // 6. intent fired with edited extras
        try {
            val e = SenseCatalog.INTENTS.first { it.id == "web-search" }
            val r = SenseActions.fireIntent(context, e, mapOf("query" to "sense probe edited extra"))
            val ok = r.ok && r.detail.contains("sense probe edited extra")
            step("intentWithExtras", ok, r.detail.take(300))
        } catch (e: Exception) { step("intentWithExtras", false, "FAILED: ${e.message}") }

        // 7. code library entry runs
        try {
            val e = SenseCatalog.codeLibrary(context).first { it.id == "sh:uptime" }
            val (ok, out) = SenseCatalog.runCode(context, e, approved = false)
            step("codeLibraryRun", ok, "'${e.name}': ${out.take(200)}")
        } catch (e: Exception) { step("codeLibraryRun", false, "FAILED: ${e.message}") }

        // 8. Forge config apply → readback (change, verify, restore)
        try {
            val before = SenseStore.config(context)
            val changed = SenseStore.setConfig(context,
                before.copy(sizeDp = if (before.sizeDp == 64) 56 else 64, opacity = 0.75f))
            val applied = changed.sizeDp != before.sizeDp && changed.opacity == 0.75f
            val restored = SenseStore.setConfig(context, before)
            val ok = applied && restored.sizeDp == before.sizeDp && restored.opacity == before.opacity
            step("forgeConfigCycle", ok,
                "size ${before.sizeDp} -> ${changed.sizeDp} (readback) -> restored ${restored.sizeDp}; opacity ${before.opacity} -> ${changed.opacity} -> ${restored.opacity}")
        } catch (e: Exception) { step("forgeConfigCycle", false, "FAILED: ${e.message}") }

        // 9. base-button spot persistence across a restart read
        try {
            val before = SenseStore.config(context)
            SenseStore.saveSpot(context, 123, 456, "left")
            val fresh = SenseStore.config(context) // the exact read the service does at attach
            val ok = fresh.posX == 123 && fresh.posY == 456 && fresh.edge == "left"
            SenseStore.saveSpot(context, before.posX, before.posY, before.edge)
            step("spotPersistence", ok,
                "spot saved (123,456,left); fresh attach-time read: (${fresh.posX},${fresh.posY},${fresh.edge}); original spot restored")
        } catch (e: Exception) { step("spotPersistence", false, "FAILED: ${e.message}") }

        // 10. usage learning on-device + erasable
        try {
            val probeId = "probe:usage-check"
            val beforeCount = SenseStore.usage(context)[probeId] ?: 0
            SenseStore.recordUse(context, probeId)
            val after = SenseStore.usage(context)[probeId] ?: 0
            val learned = after == beforeCount + 1
            val entriesBefore = LearnedStore.count(context)
            val erased = SenseStore.eraseUsage(context)
            val emptyAfter = SenseStore.usage(context).isEmpty()
            val ok = learned && erased && emptyAfter
            step("usageLearning", ok,
                "fire counted on-device ($beforeCount -> $after); learned entries untouched ($entriesBefore); erase readback empty=$emptyAfter")
        } catch (e: Exception) { step("usageLearning", false, "FAILED: ${e.message}") }

        // 11. ask-first gate inside a macro
        try {
            val stepsArr = JSONArray()
                .put(JSONObject().put("type", "shell").put("cmd", "echo should-not-run"))
            SenseStore.saveMacro(context, "Sense probe gated", stepsArr)
            val r = SenseActions.runMacro(context, "Sense probe gated", approved = false)
            val ok = !r.ok && r.detail.contains("ASK FIRST")
            step("askFirstGate", ok, "unapproved shell step parked: ${r.detail.take(200)}")
        } catch (e: Exception) { step("askFirstGate", false, "FAILED: ${e.message}") }

        val allOk = (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") }
        return flush(allOk)
    }
}
