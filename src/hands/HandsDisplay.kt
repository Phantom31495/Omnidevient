package com.zachery.omnidevient.hands

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import android.view.Display
import com.zachery.omnidevient.broker.BrokerClient
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer

/**
 * H1 — the workplace (Q23): Omnidevient's background virtual
 * display and its session supervisor.
 *
 * Two creation modes, in preference order, both device-proven
 * during the Day 3 fitting (vc10–vc20):
 *
 * 1. SHELL mode — the display is created by the own broker server
 *    (uid 2000) with the TRUSTED flag an app process cannot use;
 *    the server owns the frame pump and serves statistics and
 *    snapshot files over the broker. This is the reference
 *    background-display implementation's primary shape.
 * 2. APP mode — an app-owned display (OWN_CONTENT_ONLY | PUBLIC).
 *    On this device it creates and hosts activities, but the
 *    compositor never delivers content to it: zero ImageReader
 *    frames, black screenshots, no accessibility windows. Kept as
 *    a fallback with its limits classified, never hidden.
 *
 * The real display is never touched: apps are launched INTO this
 * display through the broker lane (`am start --display`), and
 * input on this display rides the broker's `input -d` lane.
 */
object HandsDisplay {

    private const val TAG = "Omnidevient/H1"
    const val WIDTH = 1080
    const val HEIGHT = 2340
    const val DPI = 420

    @Volatile private var vd: VirtualDisplay? = null
    @Volatile private var reader: ImageReader? = null

    /** "shell" | "app" | "none" — how the live display was made. */
    @Volatile var mode: String = "none"
        private set
    @Volatile var shellFlags: Int = -1
        private set
    @Volatile var displayId: Int = -1
        private set
    @Volatile var createdAtMs: Long = 0
        private set
    @Volatile var rebuilds: Int = 0
        private set
    @Volatile var heartbeats: Long = 0
        private set
    @Volatile var lastError: String = ""
        private set

    // latest frame statistics (pixel leg), either mode
    @Volatile var frameMean: Double = -1.0
        private set
    @Volatile var frameVariance: Double = -1.0
        private set
    @Volatile var frameInkFraction: Double = -1.0
        private set
    @Volatile var frameAtMs: Long = 0
        private set
    @Volatile var framesReceived: Long = 0
        private set
    @Volatile var frameError: String = ""
        private set
    @Volatile private var latestBitmap: Bitmap? = null

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    @Volatile private var lastShellRefreshMs: Long = 0

    @Synchronized
    fun ensure(context: Context): Boolean {
        if (displayId > 0 && mode != "none") {
            if (mode == "shell") { refreshStats(); if (displayId > 0) return true }
            if (mode == "app" && vd != null) return true
        }
        // Preference 1: the shell-owned trusted display.
        if (BrokerClient.isGranted() || BrokerClient.attach()) {
            val (id, msg) = BrokerClient.displayCreate(WIDTH, HEIGHT, DPI)
            if (id > 0) {
                releaseInternal()
                mode = "shell"
                displayId = id
                createdAtMs = System.currentTimeMillis()
                refreshStats(force = true)
                Log.i(TAG, "shell hands display: id=$id ($msg)")
                writeState(context, alive = true)
                return true
            }
            lastError = "shell display: $msg"
            Log.w(TAG, "shell display create failed: $msg — falling back to app display")
        }
        // Preference 2: the app-owned display (limits classified).
        return createAppDisplay(context)
    }

    /** True only when the LATEST stats read found no server
     *  display. (A sticky error string once poisoned this check:
     *  one transient "gone" reading after a broker restart made
     *  every heartbeat release the live display and recreate it —
     *  frames never flowed again. Liveness must be judged on the
     *  current read, never on a remembered one.) */
    @Volatile var shellGone: Boolean = false
        private set

    /** Pull the server's frame statistics into the local mirrors. */
    fun refreshStats(force: Boolean = false) {
        if (mode != "shell") return
        val now = System.currentTimeMillis()
        if (!force && now - lastShellRefreshMs < 400) return
        lastShellRefreshMs = now
        try {
            val j = JSONObject(BrokerClient.displayStats())
            val id = j.optInt("displayId", -1)
            if (id <= 0) {
                shellGone = true
                frameError = "shell display gone: ${j.optString("error")}"
                return
            }
            shellGone = false
            shellFlags = j.optInt("flags", -1)
            framesReceived = j.optLong("frames", 0)
            frameMean = j.optDouble("mean", -1.0)
            frameVariance = j.optDouble("variance", -1.0)
            frameInkFraction = j.optDouble("ink", -1.0)
            val age = j.optLong("frameAgeMs", -1)
            frameAtMs = if (age >= 0) System.currentTimeMillis() - age else 0
            // The current read governs: replace, never accumulate.
            frameError = j.optString("error", "")
        } catch (e: Exception) {
            frameError = "stats: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    @Synchronized
    private fun createAppDisplay(context: Context): Boolean {
        return try {
            releaseInternal()
            if (thread == null) {
                thread = HandlerThread("hands-display").apply { start() }
                handler = Handler(thread!!.looper)
            }
            val r = ImageReader.newInstance(WIDTH, HEIGHT, PixelFormat.RGBA_8888, 3)
            reader = r
            r.setOnImageAvailableListener({ ir ->
                try {
                    val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                    framesReceived++
                    val bmp = imageToBitmap(img)
                    img.close()
                    if (bmp != null) {
                        computeStats(bmp)
                        val old = latestBitmap
                        latestBitmap = bmp
                        old?.recycle()
                    }
                } catch (e: Exception) {
                    frameError = "${e.javaClass.simpleName}: ${e.message}"
                    Log.w(TAG, "frame read failed", e)
                }
            }, handler)
            val dm = context.getSystemService(DisplayManager::class.java)
            // Flag law, proven across vc10–vc20 (2026-11-25):
            // PUBLIC alone = screen sharing -> SecurityException.
            // OWN_CONTENT_ONLY alone = PRIVATE display (no a11y
            // access, screenshot errorCode=4). PUBLIC|OWN creates
            // and hosts, but this device's compositor delivers no
            // content to an app-owned display — hence shell mode
            // is the primary and this is the classified fallback.
            val display = dm.createVirtualDisplay(
                "omnidevient-hands", WIDTH, HEIGHT, DPI, r.surface,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_OWN_CONTENT_ONLY or
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_PUBLIC
            )
            vd = display
            mode = "app"
            displayId = display.display.displayId
            createdAtMs = System.currentTimeMillis()
            Log.i(TAG, "app hands display created: id=$displayId")
            writeState(context, alive = true)
            true
        } catch (e: Exception) {
            lastError = "${e.javaClass.simpleName}: ${e.message}"
            Log.w(TAG, "display create failed", e)
            writeState(context, alive = false)
            false
        }
    }

    private fun imageToBitmap(image: android.media.Image): Bitmap? {
        val plane = image.planes[0]
        val buffer: ByteBuffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * WIDTH
        val bmp = Bitmap.createBitmap(
            WIDTH + rowPadding / pixelStride, HEIGHT, Bitmap.Config.ARGB_8888
        )
        bmp.copyPixelsFromBuffer(buffer)
        val cropped = Bitmap.createBitmap(bmp, 0, 0, WIDTH, HEIGHT)
        if (cropped !== bmp) bmp.recycle()
        return cropped
    }

    /** Cheap pixel statistics over a sampled grid — the GPU-black
     *  detector of lane-h1h2 divergence 2. */
    private fun computeStats(bmp: Bitmap) {
        val step = 6
        var n = 0L
        var sum = 0.0
        var sumSq = 0.0
        val pixels = IntArray(WIDTH / step + 1)
        var ink = 0L
        var y = 0
        while (y < HEIGHT) {
            bmp.getPixels(pixels, 0, pixels.size, 0, y, pixels.size, 1)
            var x = 0
            while (x < WIDTH) {
                val c = pixels[x / step]
                val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                sum += lum; sumSq += lum * lum; n++
                x += step
            }
            y += step
        }
        if (n == 0L) return
        val mean = sum / n
        val variance = sumSq / n - mean * mean
        y = 0
        var n2 = 0L
        while (y < HEIGHT) {
            bmp.getPixels(pixels, 0, pixels.size, 0, y, pixels.size, 1)
            var x = 0
            while (x < WIDTH) {
                val c = pixels[x / step]
                val lum = 0.299 * ((c shr 16) and 0xFF) + 0.587 * ((c shr 8) and 0xFF) + 0.114 * (c and 0xFF)
                if (Math.abs(lum - mean) > 24.0) ink++
                n2++
                x += step
            }
            y += step
        }
        frameMean = mean
        frameVariance = variance
        frameInkFraction = if (n2 > 0) ink.toDouble() / n2 else -1.0
        frameAtMs = System.currentTimeMillis()
    }

    /** The supervisor's heartbeat: verifies the session is truly
     *  alive, rebuilds when dead. Death is a designed-for state
     *  (lane-h1h2 divergence 1), never a silent assumption. */
    @Synchronized
    fun heartbeat(context: Context): Boolean {
        heartbeats++
        val alive = when (mode) {
            "shell" -> {
                refreshStats(force = true)
                displayId > 0 && !shellGone
            }
            "app" -> {
                val d = vd?.display
                d != null && d.displayId == displayId && d.state != Display.STATE_OFF
            }
            else -> false
        }
        if (!alive) {
            Log.w(TAG, "session dead at heartbeat $heartbeats (mode=$mode); rebuilding")
            rebuilds++
            if (mode == "shell") BrokerClient.displayRelease()
            mode = "none"; displayId = -1
            val ok = ensure(context)
            writeState(context, ok)
            return ok
        }
        writeState(context, alive = true)
        return true
    }

    @Volatile var lastSnapshotNote: String = ""
        private set

    /** The latest frame as a bitmap (OCR's input). Shell mode:
     *  the server writes a PNG into our probe dir; we decode it. */
    fun snapshotBitmap(context: Context): Bitmap? {
        if (mode == "shell") {
            val dir = File(context.getExternalFilesDir(null), "probe").apply { mkdirs() }
            val file = File(dir, "hands-frame.png")
            val (code, msg) = BrokerClient.displaySnapshot(file.absolutePath)
            if (code != 0) {
                lastSnapshotNote = "server: $msg"
                frameError = "snapshot: $msg"
                return null
            }
            val decoded = try { BitmapFactory.decodeFile(file.absolutePath) } catch (e: Exception) { null }
            lastSnapshotNote = "server wrote '${msg.take(60)}'; file=${file.length()}B decoded=${decoded != null}"
            if (decoded == null) frameError = "snapshot decode failed: $lastSnapshotNote"
            return decoded
        }
        return latestBitmap?.let {
            try { it.copy(it.config ?: Bitmap.Config.ARGB_8888, false) } catch (e: Exception) { null }
        }
    }

    /**
     * Launch a package INTO the hands display. The owner route
     * (startActivity with launchDisplayId) is denied for cross-app
     * launches from a background process on this device
     * (SecurityException, BAL — device-proven), so the broker
     * `am start --display` route is the working one. Placement is
     * always verified by fused read, never by exit codes.
     */
    fun launchApp(context: Context, pkg: String): String {
        if (!ensure(context)) return "DISPLAY_DEAD: $lastError"
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
            ?: return "NO_LAUNCHER_COMPONENT for $pkg"
        val comp = intent.component?.flattenToShortString() ?: "?"
        try {
            val options = android.app.ActivityOptions.makeBasic()
            options.launchDisplayId = displayId
            val launch = android.content.Intent(intent)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
            context.startActivity(launch, options.toBundle())
            return "owner-route startActivity -> display $displayId comp=$comp"
        } catch (e: Exception) {
            val r = BrokerLane.exec("am start --display $displayId -n $comp")
            return "owner-route failed (${e.javaClass.simpleName}); broker-route exit=${r.exitCode} out='${r.stdout.trim().take(120)}'"
        }
    }

    fun stateJson(context: Context): JSONObject {
        if (mode == "shell") refreshStats()
        val d = vd?.display
        return JSONObject()
            .put("displayId", displayId)
            .put("mode", mode)
            .put("shellFlags", shellFlags)
            .put("alive", displayId > 0 && mode != "none")
            .put("displayState", d?.state ?: -1)
            .put("createdAtMs", createdAtMs)
            .put("rebuilds", rebuilds)
            .put("heartbeats", heartbeats)
            .put("frameMean", frameMean)
            .put("frameVariance", frameVariance)
            .put("frameInkFraction", frameInkFraction)
            .put("frameAgeMs", if (frameAtMs == 0L) -1 else System.currentTimeMillis() - frameAtMs)
            .put("framesReceived", framesReceived)
            .put("frameError", frameError)
            .put("lastError", lastError)
    }

    private fun writeState(context: Context, alive: Boolean) {
        try {
            val dir = File(context.getExternalFilesDir(null), "hands").apply { mkdirs() }
            val json = stateJson(context).put("alive", alive).put("atMs", System.currentTimeMillis())
            File(dir, "session.json").writeText(json.toString())
            ProbeSink.write(context, "hands-session", json.toString())
        } catch (e: Exception) { /* state writing never kills the organ */ }
    }

    @Synchronized
    fun releaseInternal() {
        try { vd?.release() } catch (e: Exception) { }
        try { reader?.close() } catch (e: Exception) { }
        vd = null; reader = null
        if (mode == "app") { mode = "none"; displayId = -1 }
    }
}
