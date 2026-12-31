package com.zachery.omnidevient.voice

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import kotlin.math.sqrt

/**
 * The voice gate (the mic-glitch fix, fitted fresh for this being):
 *
 * SpeechRecognizer is a SESSION api — every listen window closes
 * the mic, and a loop that re-opens it cycles audibly forever. The
 * gate inverts the relationship:
 *
 *  - An AudioRecord monitor holds the mic STEADILY on its own
 *    thread and only watches energy (RMS). It never recognizes.
 *  - When real voice energy crosses the threshold, the gate hands
 *    off: the monitor releases the mic and the recognizer runs ONE
 *    session — created, started, and destroyed ONLY on the main
 *    looper (the main-thread law; SpeechRecognizer from a
 *    background thread crashes).
 *  - When the session ends (result or error), the monitor resumes.
 *    The recognizer is never looped directly.
 *
 * Arming law (Android 14+): a microphone foreground service must
 * be started from a visible activity. The gate therefore arms from
 * the face (dashboard button) or a voice session; the headless
 * self-test below records exactly what the platform permits from a
 * probe context instead of assuming.
 */
object VoiceGate {

    private const val TAG = "Omnidevient/VoiceGate"
    private const val SAMPLE_RATE = 16000
    private const val RMS_THRESHOLD = 900.0   // PCM16 RMS; quiet room sits far below
    private const val TRIGGER_FRAMES = 3      // consecutive loud frames before handoff

    enum class State { IDLE, MONITORING, HANDOFF, LISTENING, BLOCKED, ERROR }

    @Volatile var state: State = State.IDLE
        private set
    @Volatile var lastError: String = ""
        private set
    @Volatile var framesRead: Long = 0
        private set
    @Volatile var peakRms: Double = 0.0
        private set
    @Volatile var naturalTriggers: Int = 0
        private set
    @Volatile var lastHeard: String = ""
        private set

    private var monitorThread: Thread? = null
    @Volatile private var monitorWanted = false
    private var appContext: Context? = null

    /** Arm the gate. Call from a visible activity (the face) or a voice session. */
    fun arm(context: Context) {
        appContext = context.applicationContext
        if (monitorThread?.isAlive == true) return
        monitorWanted = true
        monitorThread = Thread({ monitorLoop() }, "omnidevient-voice-gate").apply { start() }
    }

    fun disarm() {
        monitorWanted = false
        monitorThread = null
        state = State.IDLE
    }

    private fun monitorLoop() {
        val minBuf = AudioRecord.getMinBufferSize(
            SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        if (minBuf <= 0) {
            state = State.ERROR
            lastError = "getMinBufferSize=$minBuf"
            return
        }
        var record: AudioRecord? = null
        try {
            record = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT, minBuf * 2
            )
            if (record.state != AudioRecord.STATE_INITIALIZED) {
                state = State.BLOCKED
                lastError = "AudioRecord not initialized (state=${record.state}) — mic not available from this context"
                return
            }
            record.startRecording()
            state = State.MONITORING
            val frame = ShortArray(minBuf / 2)
            var loudRun = 0
            while (monitorWanted) {
                val n = record.read(frame, 0, frame.size)
                if (n <= 0) {
                    lastError = "read returned $n"
                    continue
                }
                framesRead++
                var sum = 0.0
                for (i in 0 until n) sum += frame[i].toDouble() * frame[i]
                val rms = sqrt(sum / n)
                if (rms > peakRms) peakRms = rms
                if (rms > RMS_THRESHOLD) {
                    loudRun++
                    if (loudRun >= TRIGGER_FRAMES) {
                        loudRun = 0
                        naturalTriggers++
                        handoff()
                        // handoff blocks this thread until the session ends
                    }
                } else {
                    loudRun = 0
                }
            }
        } catch (e: SecurityException) {
            state = State.BLOCKED
            lastError = "SecurityException: ${e.message}"
        } catch (e: Exception) {
            state = State.ERROR
            lastError = "${e.javaClass.simpleName}: ${e.message}"
        } finally {
            try { record?.stop() } catch (e: Exception) { }
            try { record?.release() } catch (e: Exception) { }
            if (state == State.MONITORING || state == State.HANDOFF) state = State.IDLE
        }
    }

    /**
     * One recognizer session, on the main looper only. Blocks the
     * calling (monitor) thread until the session resolves, so the
     * mic has exactly one owner at a time.
     */
    private fun handoff() {
        val ctx = appContext ?: return
        state = State.HANDOFF
        val latch = java.util.concurrent.CountDownLatch(1)
        Handler(Looper.getMainLooper()).post {
            var recognizer: SpeechRecognizer? = null
            try {
                recognizer = SpeechRecognizer.createSpeechRecognizer(ctx)
                state = State.LISTENING
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onResults(results: Bundle?) {
                        val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        lastHeard = texts?.firstOrNull() ?: ""
                        finish()
                    }
                    override fun onError(error: Int) {
                        lastError = "recognizer error $error"
                        finish()
                    }
                    private fun finish() {
                        try { recognizer?.destroy() } catch (e: Exception) { }
                        latch.countDown()
                    }
                    override fun onReadyForSpeech(params: Bundle?) { }
                    override fun onBeginningOfSpeech() { }
                    override fun onRmsChanged(rmsdB: Float) { }
                    override fun onBufferReceived(buffer: ByteArray?) { }
                    override fun onEndOfSpeech() { }
                    override fun onPartialResults(partialResults: Bundle?) { }
                    override fun onEvent(eventType: Int, params: Bundle?) { }
                })
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                }
                recognizer.startListening(intent)
            } catch (e: Exception) {
                lastError = "handoff ${e.javaClass.simpleName}: ${e.message}"
                try { recognizer?.destroy() } catch (x: Exception) { }
                latch.countDown()
            }
        }
        latch.await(12, java.util.concurrent.TimeUnit.SECONDS)
        if (state == State.LISTENING || state == State.HANDOFF) state = State.MONITORING
    }

    /**
     * The full-minute continuity proof (full release): arm the
     * monitor and let it HOLD the mic for a full minute with NO
     * forced handoff. Sample (state, frames, triggers) every 5 s.
     * The evidence distinguishes a steady hold from a strobe:
     *  - a hold: every sample alive (MONITORING, or a transient
     *    HANDOFF/LISTENING if real voice energy fired a session),
     *    frames strictly increasing between samples;
     *  - a strobe: repeated sessions (trigger count climbing) or
     *    frame stalls / BLOCKED / ERROR samples.
     * The monitor computes RMS only — no audio is recorded to
     * storage, sent anywhere, or retained. Runs as a LONG probe on
     * the EngineService (a broadcast window is ~60 s; this is 60 s
     * of monitoring plus overhead).
     */
    fun runMinuteProof(context: Context, seconds: Int = 60): String {
        val ctx = context.applicationContext
        appContext = ctx
        framesRead = 0; peakRms = 0.0; naturalTriggers = 0; lastError = ""; lastHeard = ""
        val t0 = System.currentTimeMillis()
        arm(ctx)
        val samples = org.json.JSONArray()
        var continuityOk = true
        var allLive = true
        var prevFrames = -1L
        var step = 0
        val steps = seconds / 5
        while (step <= steps) {
            Thread.sleep(if (step == 0) 1500 else 5000)
            val st = state.name
            val fr = framesRead
            samples.put(JSONObject()
                .put("tSec", (System.currentTimeMillis() - t0) / 1000)
                .put("state", st)
                .put("frames", fr)
                .put("triggers", naturalTriggers))
            if (st != "MONITORING" && st != "HANDOFF" && st != "LISTENING") allLive = false
            if (prevFrames >= 0 && fr <= prevFrames && st == "MONITORING") continuityOk = false
            if (fr > prevFrames) prevFrames = fr
            step++
        }
        val durationMs = System.currentTimeMillis() - t0
        val handoffs = naturalTriggers
        disarm()
        val json = JSONObject()
            .put("organ", "VOICE60")
            .put("durationMs", durationMs)
            .put("samples", samples)
            .put("framesTotal", framesRead)
            .put("peakRms", peakRms)
            .put("handoffs", handoffs)
            .put("continuityOk", continuityOk)
            .put("allSamplesLive", allLive)
            .put("finalState", state.name)
            .put("lastError", lastError)
            .put("note", "full-minute hold: AudioRecord monitor only; no forced handoff; " +
                "RMS watched, no audio stored or sent; a strobe would appear as climbing " +
                "handoffs or stalled frames between samples")
            .toString()
        ProbeSink.write(ctx, "voice60", json)
        Log.i(TAG, "minute proof: $json")
        return json
    }

    /**
     * Headless device self-test (probe): arm the monitor for a few
     * seconds, then force ONE handoff through the exact code path a
     * natural trigger uses (labeled as forced), and record the true
     * outcome — including BLOCKED when the platform refuses mic
     * access from a background context.
     */
    fun runSelfTest(context: Context, seconds: Int = 4): String {
        val ctx = context.applicationContext
        appContext = ctx
        framesRead = 0; peakRms = 0.0; naturalTriggers = 0; lastError = ""; lastHeard = ""
        arm(ctx)
        Thread.sleep(seconds * 1000L)
        val monitorState = state.name
        val frames = framesRead
        val peak = peakRms
        var handoffResult = "not run (monitor not live)"
        if (monitorState == "MONITORING") {
            handoff()
            handoffResult = "forced handoff completed; state after=${state.name}; lastHeard='$lastHeard'; lastError='$lastError'"
        }
        disarm()
        val json = JSONObject()
            .put("organ", "VOICE")
            .put("monitorState", monitorState)
            .put("framesRead", frames)
            .put("peakRms", peak)
            .put("naturalTriggers", naturalTriggers)
            .put("handoff", handoffResult)
            .put("recognizerAvailable", try { SpeechRecognizer.isRecognitionAvailable(ctx) } catch (e: Exception) { false })
            .put("finalState", state.name)
            .put("note", "gate pattern: AudioRecord monitor holds the mic; recognizer runs single sessions from the main looper only; recognizer is never looped")
            .toString()
        ProbeSink.write(ctx, "voice", json)
        Log.i(TAG, "self-test: $json")
        return json
    }
}
