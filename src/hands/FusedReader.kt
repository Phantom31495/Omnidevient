package com.zachery.omnidevient.hands

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.door.OmniAccessibilityService
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * H2 — the fused reader (Q25, corrected by lane-h1h2): every read
 * is THREE legs, and the read returns a verdict, never a shrug.
 *
 *  Leg 1 — ELEMENTS: window enumeration first (getWindows, per
 *  display), then a deep traversal including virtual children.
 *  An empty declaration is per-window and only after enumeration
 *  (divergence 4).
 *  Leg 2 — PIXELS: for our own hands display, the ImageReader
 *  frame statistics; for any display, the accessibility
 *  takeScreenshot. Near-zero variance on a live, resumed window
 *  is the GPU-black signature (divergence 2). OCR rides this leg
 *  and promotes pixel text to pseudo-elements (divergence 3).
 *  Leg 3 — STRUCTURE/STATE: what the app IS and whether it is
 *  alive — package, launcher, intent surface, process — the leg
 *  that speaks when both reading channels are empty
 *  (divergence 5).
 *
 * Fusion states: AGREE · ELEMENT_ONLY · PIXEL_ONLY_CANVAS (OCR
 * found the text) · PIXEL_ONLY_UNTEXTURED (ink, no text) ·
 * GPU_BLACK_BOTH (both channels empty, app alive and resumed) ·
 * APP_NOT_RUNNING · SESSION_DEAD · READER_UNAVAILABLE.
 */
object FusedReader {

    data class NodeBox(
        val text: String, val desc: String, val cls: String,
        val viewId: String, val bounds: Rect, val clickable: Boolean
    )

    data class WindowRead(
        val displayId: Int, val pkg: String, val title: String,
        val nodes: List<NodeBox>, val type: Int
    )

    data class Fusion(
        val pkg: String,
        val displayId: Int,
        val state: String,
        val elementCount: Int,
        val windowsSeen: Int,
        val pixelMean: Double,
        val pixelVariance: Double,
        val inkFraction: Double,
        val ocrState: String,
        val ocrElements: List<OcrEngine.PseudoElement>,
        val processAlive: Boolean,
        val resumedActivity: String,
        val detail: String,
        val windowPkgs: List<String> = emptyList()
    ) {
        fun toJson(): JSONObject {
            val ocrArr = JSONArray()
            for (e in ocrElements) {
                ocrArr.put(JSONObject().put("text", e.text)
                    .put("bounds", "${e.left},${e.top},${e.right},${e.bottom}"))
            }
            val sample = JSONArray()
            return JSONObject()
                .put("pkg", pkg).put("displayId", displayId).put("state", state)
                .put("windowPkgs", JSONArray(windowPkgs))
                .put("elements", elementCount).put("windowsSeen", windowsSeen)
                .put("pixelMean", pixelMean).put("pixelVariance", pixelVariance)
                .put("inkFraction", inkFraction)
                .put("ocrState", ocrState).put("ocr", ocrArr)
                .put("processAlive", processAlive).put("resumed", resumedActivity)
                .put("detail", detail).put("sampleNodes", sample)
        }
    }

    private const val MAX_NODES = 800

    /** Enumerate windows first, then traverse deep (divergence 4). */
    fun readElements(service: OmniAccessibilityService, displayFilter: Int = -1): List<WindowRead> {
        var out = enumerateWindows(service, displayFilter)
        if (out.isEmpty() && displayFilter > 0) {
            // Accessibility window registration lags a young
            // display — one settle-and-retry before believing
            // "no windows" (Day 3 fitting evidence).
            try { Thread.sleep(900) } catch (e: InterruptedException) { }
            out = enumerateWindows(service, displayFilter)
        }
        if (out.isEmpty() && displayFilter < 0) {
            // fallback for unfiltered reads only: the active root.
            // (For a display-scoped read the active window belongs
            // to the DEFAULT display and would pollute the fusion —
            // vc21 fitting evidence.)
            val root = try { service.rootInActiveWindow } catch (e: Exception) { null }
            if (root != null) {
                val nodes = mutableListOf<NodeBox>()
                traverse(root, nodes, 0)
                out += WindowRead(0, root.packageName?.toString() ?: "", "", nodes, -1)
                try { root.recycle() } catch (e: Exception) { }
            }
        }
        return out
    }

    private fun enumerateWindows(
        service: OmniAccessibilityService, displayFilter: Int
    ): List<WindowRead> {
        val out = mutableListOf<WindowRead>()
        val windows: List<AccessibilityWindowInfo> = try {
            service.windows ?: emptyList()
        } catch (e: Exception) { emptyList() }
        for (w in windows) {
            val did = if (Build.VERSION.SDK_INT >= 30) w.displayId else 0
            if (displayFilter >= 0 && did != displayFilter) continue
            val root = try { w.root } catch (e: Exception) { null } ?: continue
            val nodes = mutableListOf<NodeBox>()
            traverse(root, nodes, 0)
            val pkg = root.packageName?.toString() ?: ""
            out += WindowRead(did, pkg, w.title?.toString() ?: "", nodes, w.type)
            try { root.recycle() } catch (e: Exception) { }
        }
        return out
    }

    private fun traverse(node: AccessibilityNodeInfo, out: MutableList<NodeBox>, depth: Int) {
        if (out.size >= MAX_NODES || depth > 40) return
        val bounds = Rect()
        try { node.getBoundsInScreen(bounds) } catch (e: Exception) { }
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        if (text.isNotEmpty() || desc.isNotEmpty() || node.isClickable || bounds.width() > 0) {
            out += NodeBox(
                text, desc, node.className?.toString() ?: "",
                node.viewIdResourceName ?: "", Rect(bounds), node.isClickable
            )
        }
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null } ?: continue
            traverse(child, out, depth + 1)
            try { child.recycle() } catch (e: Exception) { }
        }
    }

    @Volatile var lastScreenshotError: String = ""
        private set

    /** takeScreenshot for an arbitrary display via D1 (API 30+).
     *  One retry after a pause: the platform rate-limits this call
     *  (ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) and a failed
     *  first attempt must not silently zero the pixel leg. */
    fun screenshotDisplay(service: OmniAccessibilityService, displayId: Int): Bitmap? {
        if (Build.VERSION.SDK_INT < 30) return null
        for (attempt in 0..1) {
            val latch = CountDownLatch(1)
            var bmp: Bitmap? = null
            var err = ""
            try {
                val executor = Executors.newSingleThreadExecutor()
                service.takeScreenshot(displayId, executor, object :
                    android.accessibilityservice.AccessibilityService.TakeScreenshotCallback {
                    override fun onSuccess(result: android.accessibilityservice.AccessibilityService.ScreenshotResult) {
                        try {
                            val buffer = result.hardwareBuffer
                            bmp = Bitmap.wrapHardwareBuffer(buffer, result.colorSpace)
                            buffer.close()
                        } catch (e: Exception) { err = "wrap: ${e.message}" }
                        latch.countDown()
                    }
                    override fun onFailure(errorCode: Int) { err = "errorCode=$errorCode"; latch.countDown() }
                })
                if (!latch.await(8, TimeUnit.SECONDS)) err = "timeout"
            } catch (e: Exception) { err = "${e.javaClass.simpleName}: ${e.message}" }
            lastScreenshotError = err
            if (bmp != null) return bmp
            if (attempt == 0) Thread.sleep(1_600)
        }
        return null
    }

    fun bitmapStats(source: Bitmap): Triple<Double, Double, Double> {
        // HARDWARE bitmaps (a11y screenshots) reject getPixels —
        // measure a software copy (vc16 crash lesson).
        val bmp = if (Build.VERSION.SDK_INT >= 26 &&
            source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false) ?: return Triple(-1.0, -1.0, -1.0)
        } else source
        val w = bmp.width; val h = bmp.height
        val step = 6
        var n = 0L; var sum = 0.0; var sumSq = 0.0; var ink = 0L
        val row = IntArray(w)
        var y = 0
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val c = row[x]
                val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                sum += lum; sumSq += lum * lum; n++
                x += step
            }
            y += step
        }
        if (n == 0L) return Triple(-1.0, -1.0, -1.0)
        val mean = sum / n
        val variance = sumSq / n - mean * mean
        y = 0; var n2 = 0L
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val c = row[x]
                val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                if (Math.abs(lum - mean) > 24.0) ink++
                n2++
                x += step
            }
            y += step
        }
        return Triple(mean, variance, if (n2 > 0) ink.toDouble() / n2 else -1.0)
    }

    /** Structure/state leg: what the app is, and whether it lives. */
    fun structureLeg(context: Context, pkg: String): JSONObject {
        val pm = context.packageManager
        val out = JSONObject()
        try {
            val info = pm.getPackageInfo(pkg, 0)
            out.put("installed", true).put("versionName", info.versionName ?: "")
                .put("versionCode", info.longVersionCode)
        } catch (e: PackageManager.NameNotFoundException) {
            out.put("installed", false)
            return out
        }
        val launcher = pm.getLaunchIntentForPackage(pkg)?.component?.flattenToShortString() ?: ""
        out.put("launcher", launcher)
        val actions = listOf(
            Intent.ACTION_MAIN, Intent.ACTION_VIEW, Intent.ACTION_SEND,
            Intent.ACTION_EDIT, Intent.ACTION_PICK, Intent.ACTION_GET_CONTENT
        )
        val surface = JSONArray()
        for (a in actions) {
            val intent = Intent(a).setPackage(pkg)
            val resolved = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            if (resolved.isNotEmpty()) surface.put(a.substringAfterLast('.'))
        }
        out.put("intentSurface", surface)
        val pid = BrokerLane.exec("pidof $pkg")
        out.put("processAlive", pid.ok && pid.stdout.trim().isNotEmpty())
            .put("pid", pid.stdout.trim())
        val top = BrokerLane.exec("dumpsys activity activities | grep -E 'topResumedActivity|ResumedActivity' | head -4")
        val resumedLine = top.stdout.lines().firstOrNull { it.contains(pkg) }?.trim() ?: ""
        out.put("resumedOnSomeDisplay", resumedLine)
        return out
    }

    /**
     * THE FUSED READ. Reads the target package wherever it lives
     * (a window naming it), fuses the three legs, classifies.
     */
    fun read(context: Context, pkg: String, displayId: Int): Fusion {
        val service = OmniAccessibilityService.instance
        val structure = structureLeg(context, pkg)
        val processAlive = structure.optBoolean("processAlive", false)
        val resumed = structure.optString("resumedOnSomeDisplay", "")
        if (service == null) {
            return Fusion(pkg, displayId, "READER_UNAVAILABLE", 0, 0, -1.0, -1.0, -1.0,
                "NOT_RUN", emptyList(), processAlive, resumed,
                "D1 accessibility service is not bound; elements and screenshots unavailable")
        }
        val windows = readElements(service, displayId)
        val mine = windows.filter { it.pkg == pkg }
        val elementCount = mine.sumOf { it.nodes.size }
        // Pixel leg: own display -> ImageReader stats; else screenshot.
        var mean = -1.0; var variance = -1.0; var ink = -1.0
        var shotBitmap: Bitmap? = null
        if (displayId == HandsDisplay.displayId && HandsDisplay.displayId > 0) {
            HandsDisplay.refreshStats()
            mean = HandsDisplay.frameMean; variance = HandsDisplay.frameVariance
            ink = HandsDisplay.frameInkFraction
            shotBitmap = HandsDisplay.snapshotBitmap(context)
            if (mean < 0 || shotBitmap == null) {
                // Second pixel witness: the a11y takeScreenshot of
                // our own display. On a TRUSTED display this works
                // from the app side, and it doubles as the OCR
                // source when the server's snapshot file is not
                // readable across the uid boundary (FUSE).
                val bmp = screenshotDisplay(service, displayId)
                if (bmp != null) {
                    if (mean < 0) {
                        val stats = bitmapStats(bmp)
                        mean = stats.first; variance = stats.second; ink = stats.third
                    }
                    if (shotBitmap == null) shotBitmap = bmp
                }
            }
        } else {
            val bmp = screenshotDisplay(service, displayId)
            if (bmp != null) {
                val stats = bitmapStats(bmp)
                mean = stats.first; variance = stats.second; ink = stats.third
                shotBitmap = bmp
            }
        }
        val pixelsBlack = variance in 0.0..1.0 && ink in 0.0..0.001
        val pixelsHaveInk = ink > 0.01
        // OCR tier runs when pixels carry any structure but
        // elements are empty (a sparse terminal's ink fraction is
        // small — the trigger is "not black", not "busy").
        var ocr = OcrEngine.OcrResult("NOT_RUN", emptyList(), "")
        val pixelsStructured = variance > 0.5 && ink > 0.0003
        if (shotBitmap != null && pixelsStructured && elementCount == 0) {
            ocr = OcrEngine.recognize(context, shotBitmap)
        }
        val state: String
        val detail: String
        when {
            displayId > 0 && displayId == HandsDisplay.displayId && !HandsDisplay.stateJson(context).optBoolean("alive") -> {
                state = "SESSION_DEAD"; detail = "the hands display session is not alive; supervisor rebuild is the next move"
            }
            elementCount > 0 && pixelsHaveInk -> {
                state = "AGREE"; detail = "elements and pixels both describe the window"
            }
            elementCount > 0 && pixelsBlack -> {
                state = "ELEMENT_ONLY"; detail = "elements present; pixels black (rendering failure on this display; elements carry the read)"
            }
            elementCount > 0 -> {
                state = "ELEMENT_ONLY"; detail = "elements present; pixel leg inconclusive (variance=$variance ink=$ink)"
            }
            elementCount == 0 && pixelsStructured && ocr.state == "OCR_TEXT" -> {
                state = "PIXEL_ONLY_CANVAS"; detail = "zero elements; text lives only in pixels; OCR recovered ${ocr.elements.size} pseudo-elements"
            }
            elementCount == 0 && (pixelsHaveInk || pixelsStructured) -> {
                state = "PIXEL_ONLY_UNTEXTURED"; detail = "zero elements; pixels carry ink but OCR state=${ocr.state} (${ocr.detail}); reader-miss or icon-only surface"
            }
            elementCount == 0 && pixelsBlack && processAlive -> {
                state = "GPU_BLACK_BOTH"; detail = "both reading channels empty while the process is alive and resumed — GPU-black class (run #9 shape); structure leg is the witness"
            }
            elementCount == 0 && !processAlive -> {
                state = "APP_NOT_RUNNING"; detail = "no elements, no pixels, no process — the app is simply not running on this display"
            }
            else -> {
                state = "BOTH_EMPTY_UNRESOLVED"; detail = "elements=0 variance=$variance ink=$ink alive=$processAlive; cause not pinned — recorded, not smoothed over"
            }
        }
        return Fusion(
            pkg, displayId, state, elementCount, windows.size,
            mean, variance, ink, ocr.state, ocr.elements,
            processAlive, resumed, detail,
            windows.map { "${it.pkg}:${it.nodes.size}nodes" }
        )
    }
}
