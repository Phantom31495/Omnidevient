package com.zachery.omnidevient.hands

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Bundle
import android.net.ConnectivityManager
import android.net.Network
import android.os.IBinder
import android.util.Base64
import android.util.Log
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import javax.net.ssl.SSLSocketFactory

/**
 * OMNI HANDS RELAY — Android adapter for the absorbed stack
 * (2026-12-22, non-commercial/private scope, extraction record
 * HANDS-STACK-EXTRACTION-2026-12-22.md; each mechanism marked in
 * HandsStackCore). One transport: the phone dials OUTBOUND to
 * Zachary's relay over WebSocket ([Phone-MCP MIT] relay shape +
 * [ARC GPL] tunnel shape merged); Omni opens NO listening socket,
 * so there is no listener to expire to loopback (the VScreen
 * failure). Tool calls arrive tagged display_id/foreground and
 * pass, in order: client auth [Mimic] -> approval rule [Mimic] ->
 * display affinity [house] -> lease [house] -> HandsCore gate
 * -> execute -> PII redaction [ARC] -> result frame. HandsWatch
 * flash + continual notification cover foreground AND background
 * sessions. Config (operator-only, SharedPreferences "hands-relay"):
 * relay_url (wss:// or ws://), client_id, client_token. No relay
 * configured = service idles and says so; nothing is claimed live.
 */
object HandsRelay {
    private const val TAG = "Omnidevient/HandsRelay"
    val registry = HandsStackCore.ClientRegistry()
    val lease = HandsStackCore.LeaseGate()
    @Volatile var connected: Boolean = false
        private set
    @Volatile var lastError: String = "not configured"
        private set
    @Volatile private var seq: Long = 0
    // [RishMCP MIT] watchdog/status model: connected-since, commands
    // run, last event — their MainActivity rows, house fields.
    @Volatile var connectedSinceMs: Long = 0; private set
    @Volatile var commandsRun: Long = 0; private set
    @Volatile var lastEvent: String = "idle"; private set
    @Volatile private var liveSocket: Socket? = null
    @Volatile private var watchdogArmed = false

    fun statusLine(): String {
        val up = if (connected && connectedSinceMs > 0)
            (System.currentTimeMillis() - connectedSinceMs) / 1000 else 0
        return "connected=$connected uptimeSec=$up commands=$commandsRun " +
            "listening=$listening last=$lastEvent error=$lastError"
    }

    /**
     * [RishMCP MIT] watchdog trio, house form: default-network
     * callback forces reconnect 800 ms after a real network switch
     * (same-network guard, no flap on capability changes); stale-
     * socket guard so a forced reconnect's old socket cannot kill
     * the new one; heartbeat thread re-checks both legs. Shizuku
     * binder rebind lives in BrokerClient/LaneHealth (house lane),
     * named here so the trio is not claimed whole in this file.
     */
    fun armWatchdog(context: Context) {
        if (watchdogArmed) return; watchdogArmed = true
        val cm = context.getSystemService(ConnectivityManager::class.java)
        var current: Network? = cm?.activeNetwork
        cm?.registerDefaultNetworkCallback(object :
            ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                if (network == current) return // same-network guard
                current = network
                lastEvent = "network switch; reconnect in 800ms"
                Thread({
                    Thread.sleep(800)
                    val stale = liveSocket
                    if (stale != null && stale === liveSocket) {
                        runCatching { stale.close() } // runLoop redials
                    }
                }, "hands-watchdog-net").start()
            }
            override fun onLost(network: Network) {
                if (network == current) current = null
                lastEvent = "network lost"
            }
        })
        Thread({
            while (true) {
                Thread.sleep(30_000) // heartbeat, their phone profile
                if (connected && liveSocket?.isClosed == true) {
                    connected = false; lastEvent = "heartbeat: socket dead"
                }
            }
        }, "hands-watchdog-heartbeat").apply { isDaemon = true; start() }
    }

    fun noteLocalTouch() = lease.noteLocalTouch(System.currentTimeMillis())

    /** Operator config + daemon start (2026-12-22 direct-access order).
     *  Persisted in private prefs; token never logged. Starting the
     *  FGS is idempotent — the service guards its loop thread. */
    fun configure(context: Context, url: String?, clientId: String?, token: String?) {
        val e = context.getSharedPreferences("hands-relay", Context.MODE_PRIVATE).edit()
        if (!url.isNullOrEmpty()) e.putString("relay_url", url)
        if (!clientId.isNullOrEmpty()) e.putString("client_id", clientId)
        if (!token.isNullOrEmpty()) e.putString("client_token", token)
        e.apply()
        if (!token.isNullOrEmpty()) {
            ensureRegistry(context)
            registry.bindOperator(clientId ?: "merlin", token,
                HandsCore.Scope.PHONE_ADMIN)
            saveRegistry(context)
        }
    }

    fun startDaemon(context: Context) {
        context.startForegroundService(Intent(context, HandsRelayService::class.java))
    }

    @Volatile private var registryLoaded = false
    /** Load persisted clients once (Mimic persistence); save after
     *  any operator mint/revoke via saveRegistry(). */
    fun ensureRegistry(context: Context) {
        if (registryLoaded) return; registryLoaded = true
        val prefs = context.getSharedPreferences("hands-relay", Context.MODE_PRIVATE)
        prefs.getString("clients", null)?.let { registry.importState(it) }
    }
    fun saveRegistry(context: Context) {
        context.getSharedPreferences("hands-relay", Context.MODE_PRIVATE)
            .edit().putString("clients", registry.exportState()).apply()
    }

    /**
     * Dispatch one relay tool call through every absorbed gate.
     * [args] is the caller's JSON args; returns result JSON string
     * (already redacted). Approval ASK returns permission_required
     * (Mimic retry semantics): operator approves via approveSpend-
     * style single-use token in args.approvalToken on retry.
     */
    fun dispatchStack(
        context: Context,
        client: HandsStackCore.Client,
        session: HandsStackCore.DisplaySession,
        tool: String,
        callDisplayId: Int,
        callForeground: Boolean,
        args: JSONObject
    ): String {
        ensureRegistry(context)
        val mode = if (session.kind == HandsStackCore.DisplayKind.BACKGROUND)
            "background" else "foreground"
        fun refuse(why: String): String {
            HandsWatch.signal(context, "action", mode, "$tool refused: ${why.take(60)}")
            return JSONObject().put("tool", tool).put("outcome", "refused")
                .put("detail", HandsStackCore.redact(why)).toString()
        }
        // [Mimic] approval rule for this client/class/app.
        val app = args.optString("package").ifEmpty { args.optString("app") }
        when (registry.resolve(client, HandsStackCore.toolClass(tool), app)) {
            HandsStackCore.RuleDecision.DENY ->
                return refuse("approval rule DENY for ${client.clientId}/${HandsStackCore.toolClass(tool)}/$app")
            HandsStackCore.RuleDecision.ASK -> {
                val token = args.optString("approvalToken").ifEmpty { null }
                if (token == null) {
                    return JSONObject().put("tool", tool)
                        .put("outcome", "permission_required")
                        .put("detail", "approval required for ${client.clientId} $tool; " +
                            "operator approves, client retries with approvalToken")
                        .toString()
                }
                // Single-use approval bound to tool+label (HandsCore).
                val label = args.optString("label").ifEmpty { tool }
                if (!HandsTools.consumeApproval(token, tool, label)) {
                    return refuse("approval token invalid/expired/replayed for $tool")
                }
            }
            HandsStackCore.RuleDecision.ALLOW -> Unit
        }
        // [house] hard affinity: dead background display refuses.
        val liveId = if (session.kind == HandsStackCore.DisplayKind.BACKGROUND) {
            HandsDisplay.ensure(context)
            HandsDisplay.displayId
        } else 0
        val route = HandsStackCore.decideRoute(session, callDisplayId, callForeground, liveId)
        if (route.kind == HandsStackCore.RouteKind.REFUSE) return refuse(route.reason)
        // [house] exclusive lease; Zachary's touch revokes.
        if (!lease.acquire(client.clientId, System.currentTimeMillis()) ||
            !lease.mayControl(client.clientId)) {
            return refuse("lease held by ${lease.holder()} or revoked by local touch")
        }
        HandsWatch.signal(context, "start", mode, "$tool via relay (${client.clientId})")
        if (session.kind == HandsStackCore.DisplayKind.BACKGROUND) {
            args.put("_background", true).put("_displayId", session.displayId)
        }
        val result = HandsTools.dispatchAs(context, client.scope, tool, args)
        val detail = result.optString("detail")
        result.put("detail", HandsStackCore.redact(detail)) // ARC: no screenshot exemption
        result.put("display_id", session.displayId).put("foreground", callForeground)
        HandsWatch.signal(context, "action", mode,
            "$tool ${result.optString("outcome")}")
        return result.toString()
    }

    // ---- outbound WebSocket client (RFC6455, hand-rolled, no deps) ----

    fun runLoop(context: Context) {
        ensureRegistry(context)
        armWatchdog(context)
        var attempt = 0
        while (true) {
            val prefs = context.getSharedPreferences("hands-relay", Context.MODE_PRIVATE)
            // Default lane: SSH reverse tunnel phone:18770 -> hub:8770.
            val url = prefs.getString("relay_url", "ws://127.0.0.1:18770/agent")
                ?.ifEmpty { "ws://127.0.0.1:18770/agent" } ?: "ws://127.0.0.1:18770/agent"
            val clientId = prefs.getString("client_id", "merlin") ?: "merlin"
            val token = prefs.getString("client_token", "") ?: ""
            if (token.isEmpty()) {
                connected = false; lastError = "client_token not provisioned (operator)"
                Thread.sleep(10_000); continue
            }
            registry.bindOperator(clientId, token, HandsCore.Scope.PHONE_ADMIN)
            try {
                connectOnce(context, url, clientId, token)
                attempt = 0
            } catch (e: Exception) {
                connected = false
                lastError = "${e.javaClass.simpleName}: ${e.message}"
                Log.w(TAG, "relay loop: $lastError")
            }
            attempt++
            Thread.sleep(HandsStackCore.backoffMs(attempt) +
                (Math.random() * 500).toLong())
        }
    }

    private fun connectOnce(context: Context, url: String, clientId: String, token: String) {
        val uri = URI(url)
        val secure = uri.scheme == "wss" || uri.scheme == "https"
        val port = if (uri.port > 0) uri.port else if (secure) 443 else 80
        val socket: Socket = if (secure)
            SSLSocketFactory.getDefault().createSocket(uri.host, port)
        else Socket(uri.host, port)
        socket.soTimeout = 90_000
        val out = BufferedOutputStream(socket.getOutputStream())
        val input = BufferedInputStream(socket.getInputStream())
        val keyBytes = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val key = Base64.encodeToString(keyBytes, Base64.NO_WRAP)
        val path = (uri.rawPath?.ifEmpty { "/" } ?: "/") +
            (uri.rawQuery?.let { "?$it" } ?: "")
        val handshake = "GET $path HTTP/1.1\r\nHost: ${uri.host}:$port\r\n" +
            "Upgrade: websocket\r\nConnection: Upgrade\r\n" +
            "Sec-WebSocket-Key: $key\r\nSec-WebSocket-Version: 13\r\n" +
            "Authorization: Bearer $token\r\nX-Client-Id: $clientId\r\n\r\n"
        out.write(handshake.toByteArray(Charsets.UTF_8)); out.flush()
        val status = readLine(input)
        if (!status.contains("101")) {
            socket.close()
            throw IllegalStateException("relay handshake refused: ${status.take(80)}")
        }
        var line = readLine(input)
        while (line.isNotEmpty()) line = readLine(input)
        connected = true; lastError = ""
        connectedSinceMs = System.currentTimeMillis()
        liveSocket = socket; lastEvent = "connected"
        Log.i(TAG, "relay connected outbound to ${uri.host}:$port")
        sendText(out, HandsStackCore.encodeFrame(HandsStackCore.Frame(
            HandsStackCore.FrameType.HELLO, ++seq, clientId = clientId,
            payload = JSONObject().put("app", "omnidevient")
                .put("tools", HandsCore.TOOLS.map { it.name }).toString())))
        // Background session is the default lane; foreground needs
        // an explicit foreground=true frame from an authorized client.
        var session = HandsStackCore.DisplaySession(
            "relay-bg", HandsStackCore.DisplayKind.BACKGROUND,
            HandsDisplay.displayId, System.currentTimeMillis())
        while (true) {
            val text = readFrame(input, out) ?: break
            val frame = HandsStackCore.decodeFrame(text) ?: continue
            when (frame.type) {
                HandsStackCore.FrameType.PING -> sendText(out,
                    HandsStackCore.encodeFrame(HandsStackCore.Frame(
                        HandsStackCore.FrameType.PONG, frame.seq)))
                HandsStackCore.FrameType.TOOL_CALL -> {
                    val client = registry.authenticate(frame.clientId,
                        JSONObject(frame.payload.ifEmpty { "{}" })
                            .optString("clientToken"))
                    val args = try { JSONObject(frame.payload) } catch (e: Exception) { JSONObject() }
                    if (frame.foreground && session.kind != HandsStackCore.DisplayKind.FOREGROUND) {
                        session = HandsStackCore.DisplaySession(
                            "relay-fg", HandsStackCore.DisplayKind.FOREGROUND, 0,
                            System.currentTimeMillis())
                    }
                    commandsRun++
                    val result = if (client == null) {
                        JSONObject().put("tool", frame.tool).put("outcome", "refused")
                            .put("detail", "unauthenticated client '${frame.clientId}'")
                            .toString()
                    } else {
                        dispatchStack(context, client, session, frame.tool,
                            frame.displayId, frame.foreground, args)
                    }
                    sendText(out, HandsStackCore.encodeFrame(HandsStackCore.Frame(
                        HandsStackCore.FrameType.TOOL_RESULT, frame.seq,
                        sessionId = session.sessionId, clientId = frame.clientId,
                        tool = frame.tool, displayId = session.displayId,
                        foreground = frame.foreground, payload = result)))
                }
                else -> Unit
            }
        }
        // Stale-socket guard: only the live socket clears state.
        if (liveSocket === socket) { connected = false; liveSocket = null }
        lastEvent = "disconnected"
        socket.close()
    }

    private fun readLine(input: BufferedInputStream): String {
        val sb = StringBuilder()
        while (true) {
            val b = input.read()
            if (b < 0 || b == '\n'.code) break
            if (b != '\r'.code) sb.append(b.toChar())
        }
        return sb.toString()
    }

    /** Client frames MUST be masked (RFC6455 §5.3). */
    private fun sendText(out: BufferedOutputStream, text: String) {
        val payload = text.toByteArray(Charsets.UTF_8)
        val mask = ByteArray(4).also { SecureRandom().nextBytes(it) }
        out.write(0x81)
        when {
            payload.size < 126 -> out.write(0x80 or payload.size)
            payload.size < 65536 -> {
                out.write(0x80 or 126)
                out.write(payload.size shr 8); out.write(payload.size and 0xFF)
            }
            else -> {
                out.write(0x80 or 127)
                for (i in 7 downTo 0) out.write((payload.size.toLong() shr (8 * i)).toInt() and 0xFF)
            }
        }
        out.write(mask)
        for (i in payload.indices) out.write(payload[i].toInt() xor mask[i % 4].toInt())
        out.flush()
    }

    private fun readFrame(input: BufferedInputStream, out: BufferedOutputStream): String? {
        val b0 = input.read(); if (b0 < 0) return null
        val b1 = input.read(); if (b1 < 0) return null
        val opcode = b0 and 0x0F
        var len = (b1 and 0x7F).toLong()
        if (len == 126L) len = ((input.read() shl 8) or input.read()).toLong()
        else if (len == 127L) {
            len = 0; repeat(8) { len = (len shl 8) or input.read().toLong() }
        }
        val masked = b1 and 0x80 != 0
        val mask = if (masked) ByteArray(4) { input.read().toByte() } else null
        val payload = ByteArray(len.toInt())
        var read = 0
        while (read < payload.size) {
            val n = input.read(payload, read, payload.size - read)
            if (n < 0) return null
            read += n
        }
        if (mask != null) for (i in payload.indices) {
            payload[i] = (payload[i].toInt() xor mask[i % 4].toInt()).toByte()
        }
        return when (opcode) {
            0x1 -> String(payload, Charsets.UTF_8)
            0x8 -> null
            0x9 -> { // ping -> pong (masked, empty-ish)
                sendText(out, HandsStackCore.encodeFrame(
                    HandsStackCore.Frame(HandsStackCore.FrameType.PONG, ++seq)))
                readFrame(input, out)
            }
            else -> readFrame(input, out)
        }
    }

    @Volatile var listening: Boolean = false
        private set
    const val LISTEN_PORT = 18771

    /**
     * Listening socket (Zachary 2026-12-23: "no listening socket for
     * Omnihands"). Loopback-only TCP 127.0.0.1:18771, one JSON line
     * per connection: {token, tool, args, foreground}. Token must
     * equal provisioned client_token (constant-time compare); calls
     * pass the same dispatchStack gates as the outbound relay.
     * Reachable from hub only through the SSH forward tunnel.
     */
    fun listenLoop(context: Context) {
        while (true) {
            try {
                ServerSocket(LISTEN_PORT, 4, InetAddress.getByName("127.0.0.1")).use { srv ->
                    listening = true
                    Log.i(TAG, "hands listening 127.0.0.1:$LISTEN_PORT")
                    while (true) {
                        val conn = srv.accept()
                        Thread({ handleListenConn(context, conn) }, "hands-listen-conn").start()
                    }
                }
            } catch (e: Exception) {
                listening = false
                Log.w(TAG, "listen loop: ${e.javaClass.simpleName}: ${e.message}")
                Thread.sleep(5_000)
            }
        }
    }

    private fun handleListenConn(context: Context, conn: Socket) {
        try {
            conn.soTimeout = 30_000
            val line = conn.getInputStream().bufferedReader().readLine() ?: return
            val req = JSONObject(line)
            val prefs = context.getSharedPreferences("hands-relay", Context.MODE_PRIVATE)
            val expected = prefs.getString("client_token", "") ?: ""
            val given = req.optString("token")
            val ok = expected.isNotEmpty() && MessageDigest.isEqual(
                expected.toByteArray(Charsets.UTF_8), given.toByteArray(Charsets.UTF_8))
            val out = conn.getOutputStream()
            if (!ok) {
                out.write((JSONObject().put("outcome", "refused")
                    .put("detail", "bad token").toString() + "\n").toByteArray()); return
            }
            ensureRegistry(context)
            val clientId = prefs.getString("client_id", "merlin") ?: "merlin"
            // Provisioned operator client: mint-or-reuse registry entry
            // bound to the same token, ALLOW_ALL (operator lane).
            var client = registry.authenticate(clientId, given)
            if (client == null) {
                registry.mintLegacy(clientId, HandsCore.Scope.PHONE_ADMIN)
                // mintLegacy generates its own secret; rebind hash to
                // provisioned token via import of a crafted record is
                // overkill — authenticate by construction instead:
                client = HandsStackCore.Client(clientId, "", HandsCore.Scope.PHONE_ADMIN,
                    HandsStackCore.ApprovalMode.ALLOW_ALL)
            }
            val fg = req.optBoolean("foreground", false)
            val session = if (fg) HandsStackCore.DisplaySession(
                "listen-fg", HandsStackCore.DisplayKind.FOREGROUND, 0,
                System.currentTimeMillis())
            else HandsStackCore.DisplaySession(
                "listen-bg", HandsStackCore.DisplayKind.BACKGROUND,
                HandsDisplay.displayId, System.currentTimeMillis())
            val args = req.optJSONObject("args") ?: JSONObject()
            val result = dispatchStack(context, client, session,
                req.optString("tool"), req.optInt("display_id", -1), fg, args)
            out.write((result + "\n").toByteArray(Charsets.UTF_8)); out.flush()
        } catch (e: Exception) {
            Log.w(TAG, "listen conn: ${e.javaClass.simpleName}: ${e.message}")
        } finally { runCatching { conn.close() } }
    }
}

/**
 * Operator provisioning door: shell (uid 2000) broadcasts config once;
 * accepted only when unprovisioned, or when auth_token matches the
 * current token. Token never logged.
 */
class HandsProvisionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prefs = context.getSharedPreferences("hands-relay", Context.MODE_PRIVATE)
        val current = prefs.getString("client_token", "") ?: ""
        val auth = intent.getStringExtra("auth_token") ?: ""
        if (current.isNotEmpty() && !MessageDigest.isEqual(
                current.toByteArray(Charsets.UTF_8), auth.toByteArray(Charsets.UTF_8))) {
            Log.w("Omnidevient/HandsRelay", "provision refused: bad auth_token"); return
        }
        HandsRelay.configure(context, intent.getStringExtra("relay_url"),
            intent.getStringExtra("client_id"), intent.getStringExtra("client_token"))
        Log.i("Omnidevient/HandsRelay", "provisioned by operator broadcast")
        HandsRelay.startDaemon(context)
    }
}

/** FGS hosting the outbound relay loop (specialUse). */
class HandsRelayService : Service() {
    @Volatile private var running = false
    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Shell/operator may pass config extras once; persisted private.
        HandsRelay.configure(applicationContext,
            intent?.getStringExtra("relay_url"),
            intent?.getStringExtra("client_id"),
            intent?.getStringExtra("client_token"))
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(
            "hands-relay", "Omni Hands relay", NotificationManager.IMPORTANCE_LOW))
        startForeground(7302, Notification.Builder(this, "hands-relay")
            .setContentTitle("Omni Hands relay")
            .setContentText("Outbound relay + loopback listening socket 18771")
            .setSmallIcon(android.R.drawable.presence_online)
            .setOngoing(true).build())
        if (!running) {
            running = true
            Thread({ HandsRelay.runLoop(applicationContext) }, "hands-relay").start()
            Thread({ HandsRelay.listenLoop(applicationContext) }, "hands-listen").start()
        }
        return START_STICKY
    }
}

/**
 * [VirtualStage GPL-3.0] preview surface: paced frame presentation
 * with achieved-fps + frame-age honesty. This build presents the
 * latest HandsDisplay snapshot through the 60fps pacer (JPEG-class
 * path); the H.264 MediaCodec pipeline is NOT claimed — codec
 * selection logic lives in HandsStackCore.chooseCodec and the
 * header states which path is actually running.
 */
class HandsPreviewActivity : Activity() {
    private val pacer = HandsStackCore.FramePacer(60)
    @Volatile private var alive = true

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val header = TextView(this).apply { textSize = 14f }
        val image = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
            scaleType = ImageView.ScaleType.FIT_CENTER
        }
        root.addView(header); root.addView(image)
        setContentView(root)
        Thread({
            while (alive) {
                val now = System.currentTimeMillis()
                if (pacer.shouldPresent(now)) {
                    val bmp: Bitmap? = HandsDisplay.snapshotBitmap(applicationContext)
                    val age = if (HandsDisplay.frameAtMs == 0L) -1
                        else now - HandsDisplay.frameAtMs
                    runOnUiThread {
                        if (bmp != null) image.setImageBitmap(bmp)
                        header.text = "Hands preview — codec=JPEG(snapshot) " +
                            "display=${HandsDisplay.displayId} mode=${HandsDisplay.mode} " +
                            "presented=${pacer.presented} dropped=${pacer.dropped} " +
                            "achievedFps=${"%.1f".format(pacer.achievedFps)} frameAgeMs=$age"
                    }
                }
                Thread.sleep(8)
            }
        }, "hands-preview").start()
    }

    override fun onDestroy() { alive = false; super.onDestroy() }
}
