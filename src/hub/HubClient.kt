package com.zachery.omnidevient.hub

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.util.Log
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.LinkState
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/**
 * E5 — the hub heart (Phase 1 skeleton).
 *
 * Registers this being as a hub node and heartbeats every 60 s,
 * honouring the proven clients' contract:
 * - Base: the phone reaches the hub at 127.0.0.1:18443 (reverse tunnel).
 * - Auth: Bearer secret on every call. The secret is read from a
 *   provisioned file in the app's external files dir — never
 *   hardcoded, never logged, never in a bundle.
 * - Heartbeat 404 -> re-register. 401 -> hard stop and report
 *   (AUTH_FAILED), never a retry loop against a refused secret.
 * - No secret file -> UNPROVISIONED with a plain reason on the face;
 *   the loop keeps watching, so provisioning takes effect on its own.
 *
 * All socket work runs on this client's own HandlerThread; nothing
 * here ever touches the main thread.
 */
object HubClient {

    private const val TAG = "Omnidevient/Hub"
    const val NODE_ID = "omnidevient"
    private const val BASE_CONST = "http://127.0.0.1:18443"

    /**
     * The hub base URL. Default behaviour is byte-identical to
     * the constant; the "hub_base_override" pref is a deliberate
     * test seam written by NOTHING except the SPLITBRAIN probe
     * (it proves the reflex tier with the link down, then removes
     * the pref and restores the link as part of the proof).
     */
    private fun base(): String {
        val ctx = appContext ?: return BASE_CONST
        return try {
            ctx.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)
                .getString("hub_base_override", null) ?: BASE_CONST
        } catch (e: Exception) { BASE_CONST }
    }
    private const val TICK_MS = 60_000L
    // Fallback only (v2.1.0, STUDY-DATABASE-COMPONENTS §3): the
    // live version is resolved from PackageManager in start() —
    // this hand-maintained constant read "0.4.0" in the hub
    // registry all through v2.0.0 because nothing ever bumped it.
    private const val APP_VERSION_FALLBACK = "2.1.0"
    @Volatile private var appVersion: String = APP_VERSION_FALLBACK
    private val APP_VERSION: String get() = appVersion

    private var thread: HandlerThread? = null
    private var handler: Handler? = null
    private var appContext: Context? = null
    private var registered: Boolean = false
    private var authFailed: Boolean = false

    fun start(context: Context) {
        if (thread != null) return
        appContext = context.applicationContext
        try {
            val pi = context.packageManager.getPackageInfo(context.packageName, 0)
            if (!pi.versionName.isNullOrEmpty()) appVersion = pi.versionName!!
        } catch (e: Exception) { }
        val t = HandlerThread("omnidevient-hub")
        t.start()
        thread = t
        handler = Handler(t.looper)
        handler?.post { tick() }
        Log.i(TAG, "Hub heart started")
    }

    fun stop() {
        handler?.removeCallbacksAndMessages(null)
        thread?.quitSafely()
        handler = null
        thread = null
        registered = false
        Log.i(TAG, "Hub heart stopped")
    }

    /** Re-arm after an auth failure (dashboard action). */
    fun retryAfterAuthFailure() {
        if (!authFailed) return
        authFailed = false
        registered = false
        setState(LinkState.LINK_DOWN, null, "retrying after auth failure")
        handler?.post { tick() }
    }

    private fun tick() {
        try {
            beat()
        } catch (e: Exception) {
            Log.w(TAG, "tick failed", e)
        }
        // QPR2-FLAG: Handler loop inside the foreground-service
        // process, not a self-broadcast keep-alive. Process death
        // stops beats until START_STICKY/boot restart; exit reason
        // is now recorded by ExitReasonLogger on engine start.
        handler?.postDelayed({ tick() }, TICK_MS)
    }

    private fun beat() {
        val ctx = appContext ?: return
        if (authFailed) return
        val secret = readSecret(ctx)
        if (secret == null) {
            setState(
                LinkState.UNPROVISIONED,
                "The hub secret has not been provisioned yet. " +
                    "Place the hub secret file in this app's files folder and the heart links itself.",
                "waiting for provisioning"
            )
            return
        }
        if (!registered) {
            setState(LinkState.REGISTERING, null, "registering")
            val code = post(
                "/register", secret,
                """{"node_id":"$NODE_ID","meta":{"app":"omnidevient","version":"$APP_VERSION","kind":"phone-being","phase":"organs"}}"""
            )
            when (code) {
                200 -> {
                    registered = true
                    Log.i(TAG, "Registered as $NODE_ID")
                }
                401 -> return authStop()
                else -> {
                    setState(LinkState.LINK_DOWN, downReason(), "register returned $code")
                    return
                }
            }
        }
        val vitals = vitalsJson(ctx)
        val code = post("/heartbeat", secret, """{"node_id":"$NODE_ID","vitals":$vitals}""")
        when (code) {
            200 -> {
                BeingState.heartbeats++
                BeingState.lastHeartbeatMs = System.currentTimeMillis()
                setState(LinkState.LIVE, null, "heartbeat ok")
                // The link just proved itself: pump the deep queue
                // (single-flight; early-exits on an empty fold).
                try { com.zachery.omnidevient.brain.DeepQueue.pumpAsync(ctx) } catch (e: Exception) { }
            }
            404 -> {
                // The hub forgot us (restart): re-register next tick.
                registered = false
                setState(LinkState.LINK_DOWN, null, "hub asked for re-registration")
            }
            401 -> authStop()
            else -> setState(LinkState.LINK_DOWN, downReason(), "heartbeat returned $code")
        }
    }

    private fun authStop() {
        authFailed = true
        setState(
            LinkState.AUTH_FAILED,
            "The hub refused this being's secret. The heart has stopped rather than argue. " +
                "Re-provision the secret, then tap Restart heart on the dashboard.",
            "auth refused (401)"
        )
        Log.w(TAG, "Hub returned 401 — heart stopped by contract")
    }

    private fun downReason(): String =
        "The hub cannot be reached from this phone right now. " +
            "Heartbeats resume on their own when the link returns."

    private fun setState(link: LinkState, plainError: String?, beatResult: String) {
        BeingState.link = link
        BeingState.plainError = plainError
        BeingState.lastBeatResult = beatResult
        BeingState.changed()
    }

    private fun readSecret(ctx: Context): String? {
        val dir = ctx.getExternalFilesDir(null) ?: return null
        val f = File(dir, "hub_secret")
        if (!f.isFile) return null
        return try {
            f.readText().trim().ifEmpty { null }
        } catch (e: Exception) {
            null
        }
    }

    private fun vitalsJson(ctx: Context): String {
        var pct = -1
        var charging = false
        try {
            val bm = ctx.getSystemService(BatteryManager::class.java)
            pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
            val sticky = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val status = sticky?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
        } catch (e: Exception) {
            // vitals are best-effort; a missing battery never stops the heart
        }
        val uptimeS = SystemClock.elapsedRealtime() / 1000
        return """{"battery_pct":$pct,"charging":$charging,"app_version":"$APP_VERSION","device_uptime_s":$uptimeS,"link":"skeleton"}"""
    }

    /**
     * One-shot read of the hub's job board (GET /jobs) for the
     * Background Work Command Center. Runs on the heart thread; the
     * callback fires on that same thread. Body is non-null only on
     * a 200. Codes: -1 transport failure, -2 heart not running,
     * -3 no secret provisioned; otherwise the HTTP code.
     */
    fun fetchJobs(onDone: (body: String?, code: Int) -> Unit) {
        val h = handler
        if (h == null) {
            onDone(null, -2)
            return
        }
        h.post {
            val ctx = appContext
            val secret = ctx?.let { readSecret(it) }
            if (ctx == null || secret == null) {
                onDone(null, -3)
                return@post
            }
            val (body, code) = get("/jobs?limit=100", secret)
            onDone(body, code)
        }
    }

    /**
     * Post a job to the hub's board (POST /jobs — the shared job
     * contract: {node_id, service, title, payload} → {job_id}).
     * The brain uses this to hand depth work to the hub/Muse.
     * Callback: (HTTP code or negative transport code, jobId?).
     */
    fun postJob(title: String, service: String, payload: org.json.JSONObject, onDone: (Int, String?) -> Unit) {
        val h = handler
        if (h == null) { onDone(-2, null); return }
        h.post {
            val ctx = appContext
            val secret = ctx?.let { readSecret(it) }
            if (ctx == null || secret == null) { onDone(-3, null); return@post }
            val body = org.json.JSONObject()
                .put("node_id", NODE_ID).put("service", service)
                .put("title", title).put("payload", payload).toString()
            val (resp, code) = postWithBody("/jobs", secret, body)
            val jobId = try { resp?.let { org.json.JSONObject(it).optString("job_id") } } catch (e: Exception) { null }
            onDone(code, jobId)
        }
    }

    private fun postWithBody(path: String, secret: String, body: String): Pair<String?, Int> {
        var conn: java.net.HttpURLConnection? = null
        return try {
            conn = (java.net.URL(base() + path).openConnection() as java.net.HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $secret")
                setRequestProperty("Content-Type", "application/json")
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val resp = try { (if (code in 200..299) conn.inputStream else conn.errorStream)?.readBytes()?.toString(Charsets.UTF_8) } catch (e: Exception) { null }
            resp to code
        } catch (e: Exception) {
            null to -1
        } finally {
            conn?.disconnect()
        }
    }

    /** GET with the Bearer secret. Returns (body on 200 else null, HTTP code or -1). */
    private fun get(path: String, secret: String): Pair<String?, Int> {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(base() + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("Authorization", "Bearer $secret")
            }
            val code = conn.responseCode
            val body = if (code == 200) {
                try { conn.inputStream?.readBytes()?.toString(Charsets.UTF_8) } catch (e: Exception) { null }
            } else {
                try { conn.errorStream?.readBytes() } catch (e: Exception) { /* drain only */ }
                null
            }
            body to code
        } catch (e: Exception) {
            Log.w(TAG, "GET $path transport failure: ${e.javaClass.simpleName}")
            null to -1
        } finally {
            conn?.disconnect()
        }
    }

    /** POST JSON with the Bearer secret. Returns the HTTP code, or -1 on transport failure. */
    private fun post(path: String, secret: String, body: String): Int {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(base() + path).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $secret")
            }
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            // Drain so the connection closes cleanly; the body is never logged (it can echo meta).
            try { conn.inputStream?.readBytes() } catch (e: Exception) { /* error stream path */ }
            code
        } catch (e: Exception) {
            Log.w(TAG, "POST $path transport failure: ${e.javaClass.simpleName}")
            -1
        } finally {
            conn?.disconnect()
        }
    }
}
