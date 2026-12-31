package com.zachery.omnidevient.broker

import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.os.Process
import android.util.Log
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * The broker's wire contract — Omnidevient's OWN descriptor and
 * permission names, never Shizuku's (lane-e2 study, Q11).
 * Transaction codes mirror the studied mechanism's shape:
 * 1 = remote exec (the transactRemote-class work surface),
 * 14 = attachApplication, plus small typed calls.
 */
object BrokerContract {
    const val DESCRIPTOR = "com.zachery.omnidevient.broker.IBroker"
    const val PERMISSION = "com.zachery.omnidevient.broker.permission.BROKER"
    const val MANAGER_PACKAGE = "com.zachery.omnidevient"
    const val API_VERSION = 1

    const val CODE_EXEC: Int = 1
    const val CODE_GET_UID: Int = 2
    const val CODE_PING: Int = 3
    const val CODE_ATTACH: Int = 14

    // Day 3 (H1): the shell-owned TRUSTED hands display. The
    // reference background-display implementation prefers a
    // shell-created trusted display; an app-owned display on this
    // device composites nothing (vc10–vc20 evidence). The server
    // owns the display + frame pump; the manager reads stats and
    // snapshots over these codes.
    const val CODE_DISPLAY_CREATE: Int = 21
    const val CODE_DISPLAY_STATS: Int = 22
    const val CODE_DISPLAY_SNAPSHOT: Int = 23
    const val CODE_DISPLAY_RELEASE: Int = 24

    const val DENIED_EXIT = -13
}

/**
 * The server half of E2, living in the same APK as the manager (the
 * app). It is NOT an Android component: it is a plain main() started
 * by the app_process route inside a shell —
 *
 *   CLASSPATH=<omnidevient.apk> app_process /system/bin \
 *       com.zachery.omnidevient.broker.BrokerServer
 *
 * — so the process runs as shell (2000), exactly the studied Shizuku
 * mechanism: the manager app never holds privilege; this process is
 * the privilege, and it serves only its own manager package in this
 * fitting (attach verifies package ownership of the calling UID
 * against PackageManager before any grant).
 *
 * On start it deposits its binder into the manager's own exported
 * provider (the provider-binder channel), then loops forever,
 * re-depositing periodically so an app-process restart heals itself.
 */
object BrokerServer {

    private const val TAG = "Omnidevient/BrokerServer"

    private val grants = HashMap<Int, Boolean>() // uid -> granted

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return try {
                when (code) {
                    IBinder.INTERFACE_TRANSACTION -> {
                        reply?.writeString(BrokerContract.DESCRIPTOR)
                        true
                    }
                    BrokerContract.CODE_PING -> true
                    BrokerContract.CODE_GET_UID -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        reply?.writeInt(Process.myUid())
                        true
                    }
                    BrokerContract.CODE_ATTACH -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        val pkg = data.readString() ?: ""
                        data.readInt() // client api version, recorded by shape
                        val uid = getCallingUid()
                        val verified = verifyPackageForUid(pkg, uid)
                        val granted = verified && pkg == BrokerContract.MANAGER_PACKAGE
                        synchronized(grants) { grants[uid] = granted }
                        Log.i(TAG, "attach pkg=$pkg uid=$uid verified=$verified granted=$granted")
                        reply?.writeInt(if (granted) 1 else 0)
                        reply?.writeInt(Process.myUid())
                        reply?.writeString("omnidevient-broker/${BrokerContract.API_VERSION}")
                        true
                    }
                    BrokerContract.CODE_DISPLAY_CREATE -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        val uid = getCallingUid()
                        val granted = synchronized(grants) { grants[uid] } == true
                        if (!granted) {
                            reply?.writeInt(-1); reply?.writeString("broker: caller not attached/granted")
                        } else {
                            val w = data.readInt(); val h = data.readInt(); val dpi = data.readInt()
                            val r = ShellDisplay.create(w, h, dpi)
                            reply?.writeInt(r.first)
                            reply?.writeString(r.second)
                        }
                        true
                    }
                    BrokerContract.CODE_DISPLAY_STATS -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        reply?.writeString(ShellDisplay.statsJson())
                        true
                    }
                    BrokerContract.CODE_DISPLAY_SNAPSHOT -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        val uid = getCallingUid()
                        val granted = synchronized(grants) { grants[uid] } == true
                        val path = data.readString() ?: ""
                        if (!granted) {
                            reply?.writeInt(-1); reply?.writeString("broker: caller not attached/granted")
                        } else {
                            val r = ShellDisplay.snapshot(path)
                            reply?.writeInt(r.first)
                            reply?.writeString(r.second)
                        }
                        true
                    }
                    BrokerContract.CODE_DISPLAY_RELEASE -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        ShellDisplay.release()
                        reply?.writeInt(0)
                        true
                    }
                    BrokerContract.CODE_EXEC -> {
                        data.enforceInterface(BrokerContract.DESCRIPTOR)
                        val uid = getCallingUid()
                        val granted = synchronized(grants) { grants[uid] } == true
                        val command = data.readString() ?: ""
                        if (!granted) {
                            reply?.writeInt(BrokerContract.DENIED_EXIT)
                            reply?.writeString("")
                            reply?.writeString("broker: caller not attached/granted")
                            true
                        } else {
                            val r = runShell(command)
                            reply?.writeInt(r.first)
                            reply?.writeString(r.second)
                            reply?.writeString(r.third)
                            true
                        }
                    }
                    else -> super.onTransact(code, data, reply, flags)
                }
            } catch (e: Exception) {
                Log.w(TAG, "transact $code failed", e)
                try {
                    reply?.writeInt(BrokerContract.DENIED_EXIT)
                    reply?.writeString("")
                    reply?.writeString("broker error: ${e.javaClass.simpleName}")
                } catch (ignored: Exception) { }
                true
            }
        }
    }

    /** Package-ownership verification, the attach gate: the named package must belong to the calling UID. */
    private fun verifyPackageForUid(pkg: String, uid: Int): Boolean {
        return try {
            val smClass = Class.forName("android.os.ServiceManager")
            val pmBinder = smClass.getMethod("getService", String::class.java)
                .invoke(null, "package") as IBinder
            val stubClass = Class.forName("android.content.pm.IPackageManager\$Stub")
            val pm = stubClass.getMethod("asInterface", IBinder::class.java)
                .invoke(null, pmBinder)
            val m = pm.javaClass.getMethod(
                "getPackageUid", String::class.java,
                Long::class.javaPrimitiveType, Int::class.javaPrimitiveType
            )
            val ownerUid = m.invoke(pm, pkg, 0L, 0) as Int
            ownerUid == uid
        } catch (e: Exception) {
            Log.w(TAG, "package verification failed closed", e)
            false
        }
    }

    private fun runShell(command: String): Triple<Int, String, String> {
        return try {
            val proc = Runtime.getRuntime().exec(arrayOf("/system/bin/sh", "-c", command))
            val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
            val err = BufferedReader(InputStreamReader(proc.errorStream)).readText()
            val exit = proc.waitFor()
            Triple(exit, out, err)
        } catch (e: Exception) {
            Triple(-1, "", "exec failed: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /**
     * Deposit our binder into the manager app's provider, through
     * ActivityManager's content-provider channel — the route the
     * studied mechanism uses (a shell process has no usable app
     * Context for this). Fails soft: the deposit loop retries.
     */
    private fun deposit(): Boolean {
        return try {
            val bundle = android.os.Bundle()
            bundle.putBinder("binder", binder)
            bundle.putInt("pid", Process.myPid())
            bundle.putInt("uid", Process.myUid())

            val amClass = Class.forName("android.app.ActivityManager")
            val am = amClass.getMethod("getService").invoke(null)
            val holder = am.javaClass.getMethod(
                "getContentProviderExternal", String::class.java,
                Int::class.javaPrimitiveType, IBinder::class.java, String::class.java
            ).invoke(am, BrokerProviderAuthority, 0, null, "omnidevient_broker")
                ?: throw IllegalStateException("no provider holder")
            val provider = holder.javaClass.getField("provider").get(holder)

            // IContentProvider.call — AttributionSource signature (API 31+),
            // falling back to the calling-package signature.
            try {
                val asBuilderClass = Class.forName("android.content.AttributionSource\$Builder")
                val attribution = asBuilderClass
                    .getConstructor(Int::class.javaPrimitiveType)
                    .newInstance(Process.myUid())
                asBuilderClass.getMethod("setPackageName", String::class.java)
                    .invoke(attribution, "com.android.shell")
                val source = asBuilderClass.getMethod("build").invoke(attribution)
                provider.javaClass.getMethod(
                    "call",
                    Class.forName("android.content.AttributionSource"),
                    String::class.java, String::class.java, String::class.java,
                    android.os.Bundle::class.java
                ).invoke(provider, source, BrokerProviderAuthority, "depositBinder", null, bundle)
            } catch (e: java.lang.reflect.InvocationTargetException) {
                throw e
            } catch (e: Exception) {
                provider.javaClass.getMethod(
                    "call", String::class.java, String::class.java, String::class.java,
                    String::class.java, android.os.Bundle::class.java
                ).invoke(provider, "com.android.shell", BrokerProviderAuthority, "depositBinder", null, bundle)
            }
            true
        } catch (e: Exception) {
            val cause = if (e is java.lang.reflect.InvocationTargetException) e.targetException ?: e else e
            Log.w(TAG, "deposit failed: ${cause.javaClass.simpleName}: ${cause.message}")
            false
        }
    }

    private const val BrokerProviderAuthority = "com.zachery.omnidevient.broker"

    @JvmStatic
    fun main(args: Array<String>) {
        try {
            Process::class.java.getMethod("setArgV0", String::class.java)
                .invoke(null, "omnidevient_broker")
        } catch (e: Exception) { }
        android.os.Looper.prepareMainLooper()
        Log.i(TAG, "broker server starting: uid=${Process.myUid()} pid=${Process.myPid()}")
        installTermHandler()
        // The system context must be built on a Looper thread
        // (this one) — binder threads cannot create ActivityThread.
        ShellDisplay.prewarm()
        // Deposit loop: heal across manager-process restarts.
        Thread {
            while (true) {
                deposit()
                try { Thread.sleep(20_000) } catch (e: InterruptedException) { break }
            }
        }.apply { isDaemon = true; name = "broker-deposit" }.start()
        android.os.Looper.loop()
    }

    /**
     * SIGTERM must actually stop the broker (proven 2026-12-13:
     * the old pid ignored SIGTERM and needed kill -9, which the
     * post-install restart should never require). app_process
     * swallows the JVM's default termination, so install an
     * explicit handler reflectively (sun.misc.Signal is not in
     * the compile stub) plus a shutdown hook that releases the
     * hands display. Fully guarded: if the reflective route is
     * unavailable the broker still serves, exactly as before.
     */
    private fun installTermHandler() {
        try {
            Runtime.getRuntime().addShutdownHook(Thread {
                Log.i(TAG, "broker server stopping (shutdown hook)")
                try { ShellDisplay.release() } catch (e: Exception) { }
            })
        } catch (e: Exception) {
            Log.w(TAG, "shutdown hook failed: ${e.message}")
        }
        try {
            val signalClass = Class.forName("sun.misc.Signal")
            val handlerClass = Class.forName("sun.misc.SignalHandler")
            val handler = java.lang.reflect.Proxy.newProxyInstance(
                handlerClass.classLoader, arrayOf(handlerClass)
            ) { _, _, _ ->
                Log.i(TAG, "broker server stopping (SIGTERM)")
                try { ShellDisplay.release() } catch (e: Exception) { }
                kotlin.system.exitProcess(0)
            }
            val term = signalClass.getConstructor(String::class.java).newInstance("TERM")
            signalClass.getMethod("handle", signalClass, handlerClass)
                .invoke(null, term, handler)
            Log.i(TAG, "SIGTERM handler installed")
        } catch (e: Exception) {
            Log.w(TAG, "SIGTERM handler unavailable, kill -9 remains the fallback: ${e.message}")
        }
    }
}

/**
 * The shell-owned hands display (H1), living in the broker server
 * process (uid 2000). Created through the system context's
 * DisplayManager with the TRUSTED flag an app process cannot use;
 * the flag ladder is tried in order and the winning flags are
 * reported, never assumed. A pump thread owns the ImageReader:
 * frames are counted, measured (sampled mean/variance/ink), and
 * the latest is kept for snapshots the manager requests as files.
 */
object ShellDisplay {

    private const val TAG = "Omnidevient/ShellDisplay"

    // VIRTUAL_DISPLAY_FLAG_TRUSTED is @hide: 1 shl 10 (AOSP).
    private const val FLAG_TRUSTED = 1 shl 10
    private const val FLAG_PUBLIC = 1
    private const val FLAG_OWN_CONTENT_ONLY = 8

    @Volatile private var vd: android.hardware.display.VirtualDisplay? = null
    @Volatile private var reader: android.media.ImageReader? = null
    private var thread: android.os.HandlerThread? = null

    @Volatile var displayId: Int = -1
        private set
    @Volatile var flagsUsed: Int = -1
        private set
    @Volatile var frames: Long = 0
        private set
    @Volatile var frameAtMs: Long = 0
        private set
    @Volatile var mean: Double = -1.0
        private set
    @Volatile var variance: Double = -1.0
        private set
    @Volatile var ink: Double = -1.0
        private set
    @Volatile var lastError: String = ""
        private set
    @Volatile private var latest: android.graphics.Bitmap? = null

    @Volatile private var cachedContext: android.content.Context? = null

    /**
     * Build the system context ONCE. This must run on a thread
     * with a Looper: ActivityThread's constructor creates its H
     * handler, which binder threads cannot do (device-proven
     * 2026-11-25: Handler.<init> throws from onTransact). The
     * server's main thread pre-warms it after preparing the main
     * looper; create() only reads the cache.
     */
    fun prewarm() {
        try { cachedContext = buildSystemContext() } catch (e: Exception) {
            lastError = "prewarm: ${rootMsg(e)}"
            Log.w(TAG, "system context prewarm failed: $lastError", e)
        }
    }

    private fun buildSystemContext(): android.content.Context {
        val atClass = Class.forName("android.app.ActivityThread")
        val at = try {
            atClass.getMethod("systemMain").invoke(null)
        } catch (e: java.lang.reflect.InvocationTargetException) {
            val ctor = atClass.getDeclaredConstructor().apply { isAccessible = true }
            val fresh = ctor.newInstance()
            val create = atClass.getDeclaredMethod("createSystemContext")
                .apply { isAccessible = true }
            try { create.invoke(fresh) } catch (e2: Exception) {
                throw RuntimeException("createSystemContext: ${rootMsg(e2)}", e2)
            }
            fresh
        }
        val sys = atClass.getMethod("getSystemContext").invoke(at) as android.content.Context
        // The system context attributes calls to package "android",
        // which DisplayManagerService rejects for a shell caller
        // ("packageName must match the owner uid", device-proven
        // 2026-11-25). Re-attribute to the shell's own package —
        // the caller's true identity (uid 2000).
        return try {
            sys.createPackageContext(
                "com.android.shell",
                android.content.Context.CONTEXT_IGNORE_SECURITY
            )
        } catch (e: Exception) {
            Log.w(TAG, "shell package context failed, using system context: ${e.message}")
            sys
        }
    }

    private fun systemContext(): android.content.Context {
        return cachedContext ?: throw IllegalStateException(
            "system context not prewarmed (server main must call ShellDisplay.prewarm)"
        )
    }

    private fun rootMsg(e: Throwable): String {
        var t: Throwable = e
        while (t.cause != null && t.cause !== t) t = t.cause!!
        return "${t.javaClass.simpleName}: ${t.message}"
    }

    @Synchronized
    fun create(w: Int, h: Int, dpi: Int): Pair<Int, String> {
        if (vd != null && displayId > 0) return Pair(displayId, "already created flags=$flagsUsed")
        return try {
            if (thread == null) {
                thread = android.os.HandlerThread("broker-display").apply { start() }
            }
            val handler = android.os.Handler(thread!!.looper)
            val r = android.media.ImageReader.newInstance(
                w, h, android.graphics.PixelFormat.RGBA_8888, 3
            )
            r.setOnImageAvailableListener({ ir ->
                try {
                    val img = ir.acquireLatestImage() ?: return@setOnImageAvailableListener
                    val bmp = imageToBitmap(img, w, h)
                    img.close()
                    if (bmp != null) {
                        frames++
                        frameAtMs = System.currentTimeMillis()
                        val s = stats(bmp)
                        mean = s.first; variance = s.second; ink = s.third
                        val old = latest
                        latest = bmp
                        old?.recycle()
                    }
                } catch (e: Exception) {
                    lastError = "frame: ${e.javaClass.simpleName}: ${e.message}"
                }
            }, handler)
            reader = r
            val dm = systemContext().getSystemService(
                android.hardware.display.DisplayManager::class.java
            )
            val ladder = intArrayOf(
                FLAG_TRUSTED or FLAG_OWN_CONTENT_ONLY or FLAG_PUBLIC,
                FLAG_TRUSTED or FLAG_OWN_CONTENT_ONLY,
                FLAG_PUBLIC or FLAG_OWN_CONTENT_ONLY,
                FLAG_OWN_CONTENT_ONLY
            )
            var created: android.hardware.display.VirtualDisplay? = null
            var usedFlags = -1
            val fails = StringBuilder()
            for (f in ladder) {
                try {
                    created = dm.createVirtualDisplay(
                        "omnidevient-hands", w, h, dpi, r.surface, f
                    )
                    if (created != null) { usedFlags = f; break }
                    fails.append("flags=$f: null; ")
                } catch (e: Exception) {
                    fails.append("flags=$f: ${rootMsg(e)}; ")
                    Log.w(TAG, "display create flags=$f: ${rootMsg(e)}")
                }
            }
            val lastFail = fails.toString().trim()
            if (created == null) {
                lastError = lastFail
                return Pair(-1, "DISPLAY_CREATE_FAILED: $lastFail")
            }
            // (dm acquisition failures land in the outer catch)
            vd = created
            flagsUsed = usedFlags
            displayId = created.display.displayId
            Log.i(TAG, "shell display created id=$displayId flags=$flagsUsed")
            Pair(displayId, "created flags=$flagsUsed")
        } catch (e: Exception) {
            lastError = rootMsg(e)
            Log.w(TAG, "display create failed: $lastError", e)
            Pair(-1, "DISPLAY_CREATE_FAILED: $lastError")
        }
    }

    private fun imageToBitmap(
        image: android.media.Image, w: Int, h: Int
    ): android.graphics.Bitmap? {
        val plane = image.planes[0]
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowStride = plane.rowStride
        val rowPadding = rowStride - pixelStride * w
        val bmp = android.graphics.Bitmap.createBitmap(
            w + rowPadding / pixelStride, h, android.graphics.Bitmap.Config.ARGB_8888
        )
        bmp.copyPixelsFromBuffer(buffer)
        return if (rowPadding == 0) bmp
        else android.graphics.Bitmap.createBitmap(bmp, 0, 0, w, h)
    }

    /** Sampled statistics — the same measure the manager uses. */
    private fun stats(bmp: android.graphics.Bitmap): Triple<Double, Double, Double> {
        val w = bmp.width; val h = bmp.height
        if (w <= 0 || h <= 0) return Triple(-1.0, -1.0, -1.0)
        val step = 6
        var n = 0L; var sum = 0.0; var sumSq = 0.0
        val row = IntArray(w)
        var y = 0
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val p = row[x]
                val lum = 0.2126 * android.graphics.Color.red(p) +
                    0.7152 * android.graphics.Color.green(p) +
                    0.0722 * android.graphics.Color.blue(p)
                sum += lum; sumSq += lum * lum; n++
                x += step
            }
            y += step
        }
        if (n == 0L) return Triple(-1.0, -1.0, -1.0)
        val m = sum / n
        val v = (sumSq / n) - m * m
        // ink: second pass against the mean
        var inkCount = 0L
        y = 0
        while (y < h) {
            bmp.getPixels(row, 0, w, 0, y, w, 1)
            var x = 0
            while (x < w) {
                val p = row[x]
                val lum = 0.2126 * android.graphics.Color.red(p) +
                    0.7152 * android.graphics.Color.green(p) +
                    0.0722 * android.graphics.Color.blue(p)
                if (kotlin.math.abs(lum - m) > 24.0) inkCount++
                x += step
            }
            y += step
        }
        return Triple(m, v, inkCount.toDouble() / n.toDouble())
    }

    fun statsJson(): String {
        val age = if (frameAtMs == 0L) -1 else System.currentTimeMillis() - frameAtMs
        return "{\"displayId\":$displayId,\"flags\":$flagsUsed,\"frames\":$frames," +
            "\"mean\":$mean,\"variance\":$variance,\"ink\":$ink,\"frameAgeMs\":$age," +
            "\"error\":\"${lastError.replace("\"", "'")}\"}"
    }

    @Synchronized
    fun snapshot(path: String): Pair<Int, String> {
        val bmp = latest ?: return Pair(-1, "no frame yet (frames=$frames)")
        return try {
            val file = java.io.File(path)
            file.parentFile?.mkdirs()
            java.io.FileOutputStream(file).use { out ->
                bmp.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
            }
            // The manager runs as another uid; loosen the file so
            // its decode is not FUSE-denied (best effort — the a11y
            // screenshot remains the OCR source of first resort).
            try {
                file.setReadable(true, false)
                file.setWritable(true, false)
            } catch (e: Exception) { }
            Pair(0, "wrote ${file.length()} bytes to $path (frames=$frames)")
        } catch (e: Exception) {
            Pair(-1, "snapshot failed: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    @Synchronized
    fun release() {
        try { vd?.release() } catch (e: Exception) { }
        try { reader?.close() } catch (e: Exception) { }
        vd = null; reader = null
        displayId = -1; flagsUsed = -1
        frames = 0; frameAtMs = 0
        mean = -1.0; variance = -1.0; ink = -1.0
        latest?.recycle(); latest = null
    }
}
