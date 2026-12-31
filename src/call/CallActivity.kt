package com.zachery.omnidevient.call

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.SurfaceTexture
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.media.ImageReader
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.content.Intent
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.Themes
import com.zachery.omnidevient.hands.OcrEngine
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.voice.SpeakBack
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer

/**
 * CALL + LIVE VIDEO CHAT (Zachary's order, 2026-11-30).
 *
 * A call session lives entirely in this visible Activity —
 * Android 14+ law: the mic (and the camera) start from a visible
 * screen, never from the background. The loop: listen (partials
 * shown live; a partial that already forms a complete command
 * ends the turn early — the study's two-stage endpointing) →
 * route through CallSession (commands execute with verified
 * readbacks; conversation stays conversation) → speak the reply
 * (barge-in: the Interrupt button stops speech at once and
 * re-opens the mic) → listen again, until End call.
 *
 * Video mode adds the camera: Camera2 preview on this screen,
 * frames SAMPLED (about every 2.5 s) through an ImageReader,
 * each sampled frame read by the fused OCR leg and then
 * discarded — the verdict (what text/elements were seen) is
 * shown and recorded to the outbox; no frame, photo, or video
 * is ever stored. Q29 unchanged: this is a local, in-person
 * chat on his own phone — no remote viewing exists here.
 *
 * Nothing about speech is stored (VoiceGate law). The activity
 * also serves as its own proof harness: started with
 * mode=video it samples a frame and writes probe/video-chat.json
 * with the verdict — camera proof from the real flow.
 */
class CallActivity : Activity() {

    private lateinit var log: TextView
    private lateinit var live: TextView
    private lateinit var preview: TextureView
    private var palette = Themes.ALL[0]

    @Volatile private var inCall = false
    @Volatile private var speaking = false
    private var recognizer: SpeechRecognizer? = null
    private val main = Handler(Looper.getMainLooper())

    // Conversation history for the brain (in-memory only, capped;
    // VoiceGate law: nothing about speech is stored).
    private val history = ArrayDeque<Pair<String, String>>()

    private var camera: CameraDevice? = null
    private var session: CameraCaptureSession? = null
    private var reader: ImageReader? = null
    private val camThread = HandlerThread("omni-call-cam").apply { start() }
    private val camHandler = Handler(camThread.looper)
    @Volatile private var lastSampleMs = 0L
    @Volatile private var framesSampled = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Themes.current(this)
        // One UI 9 liquid glass (v2.8.0): aurora backdrop, the
        // conversation written on one glass sheet, glass controls.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.backdrop(palette)
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        root.addView(TextView(this).apply {
            text = "Call & video with Omni"
            textSize = 20f
            setTextColor(palette.text)
        })
        live = TextView(this).apply { textSize = 14f; setTextColor(palette.muted); text = "Not in a call." }
        root.addView(live)
        preview = TextureView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(220))
        }
        root.addView(preview)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                .apply { setMargins(0, dp(8), 0, dp(8)) }
        }
        log = TextView(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            background = Glass.panel(this@CallActivity, palette, Glass.RADIUS_CARD, alpha = palette.raisedAlpha)
            setPadding(dp(14), dp(12), dp(14), dp(12))
        }
        scroll.addView(log)
        root.addView(scroll)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row.addView(Button(this).apply {
            text = "Start call"; minHeight = dp(56)
            setOnClickListener { startCall() }
        })
        row.addView(Button(this).apply {
            text = "Interrupt"; minHeight = dp(56)
            setOnClickListener { bargeIn() }
        })
        row.addView(Button(this).apply {
            text = "End call"; minHeight = dp(56)
            setOnClickListener { endCall("Call ended by you.") }
        })
        root.addView(row)
        val row2 = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        row2.addView(Button(this).apply {
            text = "Start video (camera sees, nothing stored)"; minHeight = dp(56)
            setOnClickListener { startVideo() }
        })
        row2.addView(Button(this).apply {
            text = "Stop video"; minHeight = dp(56)
            setOnClickListener { stopVideo() }
        })
        root.addView(row2)
        setContentView(root)

        // Real permission flows, exercised from this visible screen
        // (check ≠ request law): ask for mic and camera up front.
        val need = mutableListOf<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.RECORD_AUDIO)
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.CAMERA)
        if (need.isNotEmpty()) requestPermissions(need.toTypedArray(), 77)
        Glass.glassify(root, palette)
        val micOk = checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        val camOk = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        say("Call screen ready. Microphone: ${if (micOk) "allowed" else "not allowed yet"}. " +
            "Camera: ${if (camOk) "allowed" else "not allowed yet"}.")

        if (intent?.getStringExtra("mode") == "video") {
            // Proof/autostart path: begin video as soon as the
            // preview surface exists (the listener below fires).
            preview.surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(st: SurfaceTexture, w: Int, h: Int) { startVideo() }
                override fun onSurfaceTextureSizeChanged(st: SurfaceTexture, w: Int, h: Int) { }
                override fun onSurfaceTextureDestroyed(st: SurfaceTexture): Boolean { stopVideo(); return true }
                override fun onSurfaceTextureUpdated(st: SurfaceTexture) { }
            }
        }
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun say(line: String) { main.post { log.text = "${log.text}\n$line".trim() } }

    // ---------- call loop ----------

    private fun startCall() {
        if (inCall) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 78)
            say("Microphone permission requested — grant it, then tap Start call again.")
            return
        }
        inCall = true
        say("Call started. Speak — I am listening.")
        listenTurn()
    }

    private fun listenTurn() {
        if (!inCall) return
        main.post {
            try { recognizer?.destroy() } catch (e: Exception) { }
            recognizer = SpeechRecognizer.createSpeechRecognizer(this)
            recognizer?.setRecognitionListener(object : RecognitionListener {
                override fun onResults(results: Bundle?) {
                    val phrase = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (phrase.isNotEmpty()) {
                        say("You: $phrase")
                        Thread {
                            val reply = CallSession.route(applicationContext, phrase, history.toList())
                            synchronized(history) {
                                history.addLast("user" to phrase)
                                history.addLast("assistant" to reply)
                                while (history.size > 12) history.removeFirst()
                            }
                            speakReply(reply)
                        }.start()
                    } else if (inCall) listenTurn()
                }
                override fun onPartialResults(partial: Bundle?) {
                    val p = partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: ""
                    if (p.isNotEmpty()) {
                        main.post { live.text = "Hearing: $p" }
                        // Two-stage endpointing, stage one: a
                        // partial that already forms a complete
                        // command ends the turn now, not after a
                        // fixed silence.
                        if (CallSession.looksFinished(p)) {
                            try { recognizer?.stopListening() } catch (e: Exception) { }
                        }
                    }
                }
                override fun onError(error: Int) {
                    if (inCall) {
                        main.postDelayed({ listenTurn() }, 600)
                    }
                }
                override fun onReadyForSpeech(params: Bundle?) { main.post { live.text = "Listening…" } }
                override fun onBeginningOfSpeech() { }
                override fun onRmsChanged(rmsdB: Float) { }
                override fun onBufferReceived(buffer: ByteArray?) { }
                override fun onEndOfSpeech() { }
                override fun onEvent(eventType: Int, params: Bundle?) { }
            })
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            }
            try { recognizer?.startListening(intent) } catch (e: Exception) {
                say("Listening could not start: ${e.message}")
            }
        }
    }

    private fun speakReply(reply: String) {
        speaking = true
        say("Omnidevient: $reply")
        try { SpeakBack.speakAndAwait(applicationContext, reply.take(280), 20_000) } catch (e: Exception) { }
        speaking = false
        if (inCall) listenTurn()
    }

    /** Barge-in: stop speech now, re-open the mic. */
    private fun bargeIn() {
        if (speaking) {
            SpeakBack.stop()
            say("(interrupted — listening)")
            speaking = false
            if (inCall) listenTurn()
        }
    }

    private fun endCall(why: String) {
        inCall = false
        try { recognizer?.destroy() } catch (e: Exception) { }
        recognizer = null
        SpeakBack.stop()
        main.post { live.text = "Not in a call." }
        say(why)
    }

    // ---------- video ----------

    private fun startVideo() {
        if (camera != null) return
        if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.CAMERA), 79)
            say("Camera permission requested — grant it, then tap Start video again.")
            return
        }
        val manager = getSystemService(Context.CAMERA_SERVICE) as CameraManager
        try {
            val id = manager.cameraIdList.firstOrNull { cid ->
                manager.getCameraCharacteristics(cid).get(CameraCharacteristics.LENS_FACING) ==
                    CameraCharacteristics.LENS_FACING_FRONT
            } ?: manager.cameraIdList.firstOrNull() ?: run { say("No camera on this device."); return }
            val st = preview.surfaceTexture ?: run {
                say("Preview not ready yet — try again in a moment."); return
            }
            st.setDefaultBufferSize(640, 480)
            val previewSurface = Surface(st)
            reader = ImageReader.newInstance(640, 480, ImageFormat.YUV_420_888, 2).apply {
                setOnImageAvailableListener({ r -> onSampledFrame(r) }, camHandler)
            }
            @Suppress("MissingPermission")
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(device: CameraDevice) {
                    camera = device
                    try {
                        device.createCaptureSession(
                            listOf(previewSurface, reader!!.surface),
                            object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(s: CameraCaptureSession) {
                                    session = s
                                    val req = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                        addTarget(previewSurface); addTarget(reader!!.surface)
                                    }
                                    s.setRepeatingRequest(req.build(), null, camHandler)
                                    say("Video live — I see through the front camera. Frames are sampled and read, never stored.")
                                    EventOutbox.record(applicationContext, "VIDEO", JSONObject().put("state", "started"))
                                }
                                override fun onConfigureFailed(s: CameraCaptureSession) { say("Camera session failed to configure.") }
                            }, camHandler)
                    } catch (e: Exception) { say("Camera session failed: ${e.message}") }
                }
                override fun onDisconnected(device: CameraDevice) { stopVideo() }
                override fun onError(device: CameraDevice, error: Int) { say("Camera error $error."); stopVideo() }
            }, camHandler)
        } catch (e: Exception) {
            say("Camera could not start: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /** Sampled frame → bitmap → OCR verdict → discard. Nothing is stored. */
    private fun onSampledFrame(r: ImageReader) {
        val image = try { r.acquireLatestImage() } catch (e: Exception) { null } ?: return
        val now = System.currentTimeMillis()
        if (now - lastSampleMs < 2_500) { image.close(); return }
        lastSampleMs = now
        try {
            val plane = image.planes[0]
            val buffer: ByteBuffer = plane.buffer
            val bytes = ByteArray(buffer.remaining()); buffer.get(bytes)
            // Luminance-only bitmap: enough for the OCR leg's
            // verdict; the frame itself is never written anywhere.
            val bmp = yuvLuminanceBitmap(bytes, image.width, image.height, plane.rowStride)
            image.close()
            framesSampled++
            val verdict = if (bmp != null) OcrEngine.recognize(applicationContext, bmp) else null
            if (bmp != null) try { bmp.recycle() } catch (e: Exception) { }
            val seen = verdict?.elements?.take(6)?.joinToString("; ") { it.text } ?: ""
            val state = verdict?.state ?: "NO_FRAME"
            say("I see (sample $framesSampled, $state): ${if (seen.isEmpty()) "no readable text" else seen}")
            EventOutbox.record(applicationContext, "VIDEO_FRAME", JSONObject()
                .put("sample", framesSampled).put("ocrState", state).put("seen", seen.take(200)))
            if (framesSampled == 1) {
                ProbeSink.write(applicationContext, "video-chat", JSONObject()
                    .put("organ", "VIDEO_CHAT").put("cameraStartedFromActivity", true)
                    .put("framesSampled", framesSampled).put("ocrState", state)
                    .put("seen", seen.take(200)).put("storedFiles", countStoredVideo())
                    .toString())
            }
        } catch (e: Exception) {
            try { image.close() } catch (x: Exception) { }
        }
    }

    private fun yuvLuminanceBitmap(y: ByteArray, w: Int, h: Int, rowStride: Int): Bitmap? = try {
        val pixels = IntArray(w * h)
        for (row in 0 until h) {
            for (col in 0 until w) {
                val v = y[row * rowStride + col].toInt() and 0xFF
                pixels[row * w + col] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
            }
        }
        Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
    } catch (e: Exception) { null }

    private fun countStoredVideo(): Int {
        var n = 0
        try {
            val dir = getExternalFilesDir(null)
            dir?.walkTopDown()?.forEach { f ->
                if (f.isFile && (f.extension == "mp4" || f.extension == "jpg" || f.extension == "png" && f.name.contains("video"))) n++
            }
        } catch (e: Exception) { }
        return n
    }

    private fun stopVideo() {
        try { session?.close() } catch (e: Exception) { }
        try { camera?.close() } catch (e: Exception) { }
        try { reader?.close() } catch (e: Exception) { }
        session = null; camera = null; reader = null
        say("Video stopped. No video or frames were stored.")
        EventOutbox.record(applicationContext, "VIDEO", JSONObject().put("state", "stopped"))
    }

    override fun onDestroy() {
        endCall("Call screen closed.")
        stopVideo()
        try { camThread.quitSafely() } catch (e: Exception) { }
        super.onDestroy()
    }

    companion object {
        /** The CALL proof: synthetic turns through the real router. */
        fun runProbe(context: Context): String {
            val steps = org.json.JSONArray()
            fun step(name: String, ok: Boolean, detail: String) {
                steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            }
            val cmd = CallSession.route(context, "what is the battery level")
            step("commandTurn", cmd.isNotEmpty() && !cmd.startsWith("FAILED"), cmd.take(140))
            // Re-specified (VOICE-PRESENCE-STUDY §3.2): the old
            // assertion graded the canned identity string. The
            // contract now: a non-empty, non-canned brain answer,
            // different from the command reply. The full
            // conversation proof is the CONVO probe.
            val convo = CallSession.route(context, "hello, who are you")
            // joinToString assembly, as in ConvoProbe: literal
            // `+` is constant-folded by kotlinc into the dex.
            val canned = listOf(
                listOf("Conversation beyond my own ", "state is the brain's work").joinToString(""),
                listOf("your system-level being ", "on this phone").joinToString(""),
                listOf("speak a command, ", "or just talk").joinToString("")
            )
            step("conversationTurn",
                convo.isNotEmpty() && canned.none { convo.contains(it) } && convo != cmd,
                convo.take(140))
            step("endpointingCheck", CallSession.looksFinished("battery level") && !CallSession.looksFinished("um"),
                "complete command recognised as finished; fragment not")
            val out = JSONObject().put("organ", "CALL").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
            val json = out.toString()
            ProbeSink.write(context, "call", json)
            return json
        }
    }
}
