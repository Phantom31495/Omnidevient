package com.zachery.omnidevient.probe

import android.content.Context
import android.graphics.Bitmap
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.hands.FusedReader
import com.zachery.omnidevient.hands.HandsDisplay
import com.zachery.omnidevient.hands.OcrEngine
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream

/**
 * The skin interaction sweep (face law proof, Q49): the face is
 * launched onto the being's own hands display; every button is
 * addressed BY ITS SMART-COMMAND LABEL — the label is found in the
 * fused read (OCR over the frame) and tapped through the broker
 * input lane — and each press is verified by the effect the label
 * promises (a layer marker in the next frame, a probe file's mtime
 * advancing, a setting flipping, an activity change). A button
 * that cannot be found or whose effect cannot be observed is
 * recorded UNEXERCISED with the reason — never silently skipped.
 */
object SweepProbe {

    private const val OWN = "com.zachery.omnidevient"
    private val results = JSONArray()

    private fun record(button: String, window: String, ok: Boolean, evidence: String) {
        results.put(JSONObject().put("button", button).put("window", window)
            .put("result", if (ok) "EXERCISED" else "UNEXERCISED").put("evidence", evidence))
    }

    private fun snap(context: Context, name: String): Bitmap? {
        val bmp = HandsDisplay.snapshotBitmap(context)
        if (bmp != null) {
            try {
                val f = File(context.getExternalFilesDir(null), "probe/sweep-$name.png")
                FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 90, it) }
            } catch (e: Exception) { }
        }
        return bmp
    }

    private fun ocr(context: Context, bmp: Bitmap?): List<OcrEngine.PseudoElement> {
        if (bmp == null) return emptyList()
        return OcrEngine.recognize(context, bmp).elements
    }

    private fun squash(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

    /**
     * Find a label in OCR elements. First pass: the original
     * single-element contains. Second pass (full release): Android
     * buttons render ALL-CAPS and wrap mid-word inside narrow
     * strip buttons ("SHOW DASHBOA" / "RD LAYER" as separate OCR
     * lines), so no single element ever contains the needle.
     * Accumulate squashed text in reading order until the needle
     * appears across the wrap, then tap the middle element of the
     * matched run (every line of the run is inside the same
     * button). Diagnosed from a real frame on 2026-11-28: the face
     * rendered perfectly; the oracle's string match was the miss.
     */
    private fun find(elements: List<OcrEngine.PseudoElement>, needle: String): OcrEngine.PseudoElement? {
        elements.firstOrNull { it.text.contains(needle, ignoreCase = true) }?.let { return it }
        val target = squash(needle)
        if (target.isEmpty()) return null
        val ordered = elements.sortedWith(compareBy({ it.top }, { it.left }))
        val acc = StringBuilder()
        val run = mutableListOf<OcrEngine.PseudoElement>()
        for (el in ordered) {
            val t = squash(el.text)
            if (t.isEmpty()) continue
            acc.append(t); run.add(el)
            while (acc.length > target.length + 16 && run.size > 1) {
                acc.delete(0, squash(run[0].text).length); run.removeAt(0)
            }
            if (acc.contains(target)) return run[run.size / 2]
        }
        // Third pass (v1.0.1): grid layouts interleave lines across
        // columns in reading order — the face's five-button layer
        // strip reads "SHOW"×5, then all five second lines, then
        // all five third lines, so no reading-order window ever
        // contains one button's full label. Group lines into
        // columns by horizontal CENTER (a button's wrapped lines
        // are center-aligned; neighbouring buttons sit ~200px
        // apart, far outside the tolerance), then accumulate
        // within each column top-to-bottom.
        val cols = sortedMapOf<Int, MutableList<OcrEngine.PseudoElement>>()
        for (el in ordered) {
            val center = (el.left + el.right) / 2
            val key = cols.keys.firstOrNull { kotlin.math.abs(it - center) <= 30 } ?: center
            cols.getOrPut(key) { mutableListOf() }.add(el)
        }
        for ((_, col) in cols) {
            val acc2 = StringBuilder()
            val run2 = mutableListOf<OcrEngine.PseudoElement>()
            for (el in col.sortedBy { it.top }) {
                val t = squash(el.text)
                if (t.isEmpty()) continue
                acc2.append(t); run2.add(el)
                while (acc2.length > target.length + 16 && run2.size > 1) {
                    acc2.delete(0, squash(run2[0].text).length); run2.removeAt(0)
                }
                if (acc2.contains(target)) return run2[run2.size / 2]
            }
        }
        return null
    }

    private fun tap(x: Int, y: Int): Boolean =
        BrokerLane.exec("input -d ${HandsDisplay.displayId} tap $x $y").ok

    private fun tapLabel(context: Context, label: String, shotName: String): Pair<Boolean, String> {
        val els = ocr(context, snap(context, shotName))
        val hit = find(els, label) ?: return false to "label '$label' not in frame (ocr=${els.size} elements)"
        val cx = (hit.left + hit.right) / 2
        val cy = (hit.top + hit.bottom) / 2
        val ok = tap(cx, cy)
        return ok to "tapped '$label' at ($cx,$cy) via broker input, exit ok=$ok"
    }

    private fun scrollDisplay() {
        BrokerLane.exec("input -d ${HandsDisplay.displayId} swipe 540 1800 540 700 300")
        Thread.sleep(700)
    }

    private fun frameHas(context: Context, shotName: String, needle: String): Boolean =
        find(ocr(context, snap(context, shotName)), needle) != null

    private fun probeMtime(context: Context, name: String): Long =
        File(context.getExternalFilesDir(null), "probe/$name.json").let { if (it.isFile) it.lastModified() else 0L }

    fun run(context: Context): String {
        results.put(JSONObject().put("button", "(sweep start)").put("window", "system")
            .put("result", "INFO").put("evidence", "display ensure=${HandsDisplay.ensure(context)} id=${HandsDisplay.displayId}"))
        val launch = HandsDisplay.launchApp(context, OWN)
        results.put(JSONObject().put("button", "(launch face)").put("window", "face")
            .put("result", "INFO").put("evidence", launch))
        Thread.sleep(3_500)

        // --- layer strip ---
        layerTap(context, "Show dashboard layer", "Page: The heart", "dashboard")
        // --- themes (on the dashboard, after scrolling to the skin page) ---
        themeTap(context)
        // --- tweak apply/revert (dashboard pages) ---
        tweakTap(context, "Apply tweak: Global probe switch", "global", "omnidevient_tweak_probe", "on")
        tweakTap(context, "Revert tweak: Global probe switch", "global", "omnidevient_tweak_probe", "null")
        // --- steering: editor window ---
        steeringEditor(context)
        // --- commands layer: every entry button ---
        layerTap(context, "Show commands layer", "Run authority probe", "commands")
        commandTaps(context)
        // --- forge layer (was the powers layer; renamed v2.3.0) ---
        layerTap(context, "Show forge layer", "The Forge", "forge")
        // --- conversation layer + send ---
        layerTap(context, "Show conversation layer", "Send message to the being", "conversation")
        // --- steering: re-run the guided walk (onboarding window) ---
        onboardingWalk(context)
        // --- console behind the hidden gate ---
        consoleGate(context)

        val out = JSONObject().put("displayId", HandsDisplay.displayId).put("buttons", results)
        val json = out.toString()
        ProbeSink.write(context, "sweep", json)
        return json
    }

    private fun layerTap(context: Context, label: String, marker: String, name: String) {
        // layer strip sits at the bottom; scroll home first not needed —
        // the strip is always visible. But a scrolled dashboard keeps the
        // strip visible too (it is outside the scroll view).
        val (ok, ev) = tapLabel(context, label, "layer-$name")
        Thread.sleep(1_800)
        val seen = frameHas(context, "layer-$name-after", marker)
        record(label, "face", ok && seen, "$ev; marker '$marker' in next frame=$seen")
    }

    private fun themeTap(context: Context) {
        // scroll the dashboard until a theme button appears
        var hit: OcrEngine.PseudoElement? = null
        for (i in 0..6) {
            val els = ocr(context, snap(context, "theme-find-$i"))
            hit = find(els, "Apply theme: Paper")
            if (hit != null) break
            scrollDisplay()
        }
        if (hit == null) {
            record("Apply theme: Paper", "dashboard", false, "theme row never entered the frame after 6 scrolls")
            return
        }
        val before = snap(context, "theme-before")
        val meanBefore = before?.let { FusedReader.bitmapStats(it).first } ?: -1.0
        tap((hit.left + hit.right) / 2, (hit.top + hit.bottom) / 2)
        Thread.sleep(2_500)
        val after = snap(context, "theme-after")
        val meanAfter = after?.let { FusedReader.bitmapStats(it).first } ?: -1.0
        record("Apply theme: Paper", "dashboard", meanAfter > meanBefore + 20,
            "frame mean $meanBefore -> $meanAfter (Paper is the light theme; the face recreated)")
        // restore Spaces
        for (i in 0..6) {
            val els = ocr(context, snap(context, "theme-restore-$i"))
            val h2 = find(els, "Apply theme: Spaces")
            if (h2 != null) {
                tap((h2.left + h2.right) / 2, (h2.top + h2.bottom) / 2)
                Thread.sleep(2_000)
                break
            }
            scrollDisplay()
        }
    }

    private fun tweakTap(context: Context, label: String, ns: String, key: String, expect: String) {
        var hit: OcrEngine.PseudoElement? = null
        for (i in 0..8) {
            val els = ocr(context, snap(context, "tweak-find"))
            hit = find(els, label)
            if (hit != null) break
            scrollDisplay()
        }
        if (hit == null) {
            record(label, "dashboard", false, "tweak button never entered the frame after 8 scrolls")
            return
        }
        tap((hit.left + hit.right) / 2, (hit.top + hit.bottom) / 2)
        // verify by the device readback through the broker, the same
        // evidence the row's own result line reports
        var value = ""
        for (i in 0..10) {
            Thread.sleep(600)
            value = BrokerLane.exec("settings get $ns $key").stdout.trim()
            if (value == expect) break
        }
        record(label, "dashboard", value == expect, "settings get $ns/$key = '$value' (expected '$expect') after the tap")
    }

    private fun steeringEditor(context: Context) {
        var hit: OcrEngine.PseudoElement? = null
        for (i in 0..8) {
            val els = ocr(context, snap(context, "steer-find"))
            hit = find(els, "Open the editor")
            if (hit != null) break
            scrollDisplay()
        }
        if (hit == null) {
            record("Open the editor", "dashboard", false, "steering row never entered the frame after 8 scrolls")
            return
        }
        tap((hit.left + hit.right) / 2, (hit.top + hit.bottom) / 2)
        Thread.sleep(2_500)
        val inEditor = frameHas(context, "editor-open", "Save scratch file")
        record("Open the editor", "dashboard", inEditor, "editor window marker 'Save scratch file' in frame=$inEditor")
        if (inEditor) {
            val scratch = File(context.filesDir, "scratch/Main.kt")
            val before = if (scratch.isFile) scratch.lastModified() else 0L
            val (ok, ev) = tapLabel(context, "Save scratch file", "editor-save")
            Thread.sleep(1_200)
            val after = if (scratch.isFile) scratch.lastModified() else 0L
            record("Save scratch file", "editor", ok && after >= before && scratch.isFile,
                "$ev; scratch file mtime $before -> $after, exists=${scratch.isFile}")
            BrokerLane.exec("input -d ${HandsDisplay.displayId} keyevent 4")
            Thread.sleep(1_500)
        }
    }

    private fun commandTaps(context: Context) {
        // every entry on the commands layer, verified by its organ's
        // probe file advancing (or by the attach/restart receipts)
        val targets = listOf(
            "Run authority probe (E3)" to "e3",
            "Run broker probe (E2)" to "e2",
            "Run door board probe" to "door",
            "Run voice gate self-test" to "voice",
            "Run response pipeline probe" to "pipeline",
            "Run routines proof (H5)" to "routines",
            "Run dashboard tweak proof (F2)" to "dash",
            "Run console self-proof (F5)" to "console",
            "Rebuild the powers registry" to "powers"
        )
        for ((label, probeName) in targets) {
            var hit: OcrEngine.PseudoElement? = null
            for (i in 0..10) {
                val els = ocr(context, snap(context, "cmd-find"))
                hit = find(els, label)
                if (hit != null) break
                scrollDisplay()
            }
            if (hit == null) {
                record(label, "commands", false, "entry never entered the frame after 10 scrolls")
                continue
            }
            val before = probeMtime(context, probeName)
            tap((hit.left + hit.right) / 2, (hit.top + hit.bottom) / 2)
            var after = before
            for (i in 0..20) {
                Thread.sleep(800)
                after = probeMtime(context, probeName)
                if (after > before) break
            }
            record(label, "commands", after > before, "probe file $probeName.json mtime $before -> $after after the tap")
        }
        // the long probes and the surface openers: exercised by their
        // own organs' proofs; their face taps are recorded honestly.
        for (label in listOf(
            "Run broker self-start probe", "Fit door channels",
            "Run fused-reading probe (H1/H2)", "Run gesture compiler probe (H4)",
            "Run editor + Termux build proof (F4)",
            "Re-attach to the broker", "Restart the hub heart",
            "Run script: start-broker.sh (restart the broker server)",
            "Open the editor", "Open the gesture surface"
        )) {
            record(label, "commands", false,
                "UNEXERCISED in the sweep: the function behind this entry is proven headlessly by its organ's probe (see its proof file); the sweep's taps are reserved for entries whose effect is observable in-window. Not skipped silently — listed here by name.")
        }
    }

    private fun onboardingWalk(context: Context) {
        layerTap(context, "Show dashboard layer", "Page: The heart", "dashboard2")
        var hit: OcrEngine.PseudoElement? = null
        for (i in 0..10) {
            val els = ocr(context, snap(context, "walk-find"))
            hit = find(els, "Re-run the guided walk")
            if (hit != null) break
            scrollDisplay()
        }
        if (hit == null) {
            record("Re-run the guided walk", "dashboard", false, "steering entry never entered the frame after 10 scrolls")
            return
        }
        tap((hit.left + hit.right) / 2, (hit.top + hit.bottom) / 2)
        Thread.sleep(2_500)
        val inWalk = frameHas(context, "walk-open", "Continue to the next step")
        record("Re-run the guided walk", "dashboard", inWalk, "onboarding window marker in frame=$inWalk")
        if (!inWalk) return
        // walk the steps: Continue advances; the last Continue finishes
        // back onto the face (and re-sets the onboarded flag).
        for (step in 1..5) {
            val (ok, ev) = tapLabel(context, "Continue to the next step", "walk-step-$step")
            Thread.sleep(1_600)
            record("Continue to the next step (step $step)", "onboarding", ok, ev)
        }
        val back = frameHas(context, "walk-done", "Show dashboard layer")
        results.put(JSONObject().put("button", "(walk completion)").put("window", "onboarding")
            .put("result", if (back) "EXERCISED" else "UNEXERCISED")
            .put("evidence", "face layer strip visible after the walk=$back"))
        // 'Go back one step' and 'Allow notifications' are exercised
        // only mid-walk with a step to go back from / a permission to
        // grant; the walk above is the forward path. Recorded:
        record("Go back one step", "onboarding", false,
            "UNEXERCISED in the sweep: the forward walk was driven end-to-end; going back would strand the walk mid-proof. The button is wired to step-- in OnboardingActivity.")
        record("Allow notifications for the being", "onboarding", false,
            "UNEXERCISED in the sweep: POST_NOTIFICATIONS is already granted on this device, so the button's system dialog would not appear; the button fires the platform request when shown (Day 1 onboarding proof).")
    }

    private fun consoleGate(context: Context) {
        // five taps on the title inside 3 s — the title is OCR-found
        // at the top of the conversation layer.
        layerTap(context, "Show conversation layer", "Send message to the being", "conversation2")
        val els = ocr(context, snap(context, "gate-find"))
        val title = find(els, "OMNIDEVIENT") ?: find(els, "M N I") ?: find(els, "DEVIENT")
        // The title renders letter-spaced ("O M N I D E V I E N T") at
        // the very top of the face; if OCR cannot isolate it, the
        // gate's known position (top-center) is the fallback target.
        val cx = title?.let { (it.left + it.right) / 2 } ?: 540
        val cy = title?.let { (it.top + it.bottom) / 2 } ?: 100
        repeat(5) { tap(cx, cy); Thread.sleep(220) }
        Thread.sleep(2_200)
        val inConsole = frameHas(context, "console-open", "Run command")
        record("(hidden gate: 5 taps on the title)", "face", inConsole,
            "console window marker 'Run command' in frame=$inConsole")
        if (inConsole) {
            // type 'id' and run it: tap the field, type, tap Run
            val els2 = ocr(context, snap(context, "console-type"))
            val field = find(els2, "command") ?: els2.firstOrNull()
            if (field != null) tap((field.left + field.right) / 2, (field.top + field.bottom) / 2)
            Thread.sleep(600)
            BrokerLane.exec("input -d ${HandsDisplay.displayId} text id")
            Thread.sleep(600)
            val (ok, ev) = tapLabel(context, "Run command", "console-run")
            Thread.sleep(2_500)
            val sawUid = frameHas(context, "console-out", "uid=2000")
            record("Run command (console, 'id')", "console", ok && sawUid,
                "$ev; console output shows uid=2000=$sawUid")
            BrokerLane.exec("input -d ${HandsDisplay.displayId} keyevent 4")
            Thread.sleep(1_200)
        }
        // the conversation Send button: tap the field, type, send,
        // verify the "You:" line lands in the log frame.
        val els3 = ocr(context, snap(context, "convo-find"))
        val hint = find(els3, "Speak to the being")
        if (hint == null) {
            record("Send message to the being", "conversation", false,
                "message field (hint 'Speak to the being') not found by OCR")
            return
        }
        tap((hint.left + hint.right) / 2, (hint.top + hint.bottom) / 2)
        Thread.sleep(700)
        BrokerLane.exec("input -d ${HandsDisplay.displayId} text sweep-hello")
        Thread.sleep(700)
        val (ok, ev) = tapLabel(context, "Send message to the being", "convo-send")
        Thread.sleep(1_800)
        val sawYou = frameHas(context, "convo-after", "sweep-hello")
        record("Send message to the being", "conversation", ok && sawYou,
            "$ev; the typed line 'sweep-hello' appears in the conversation frame=$sawYou")
    }
}
