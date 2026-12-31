package com.zachery.omnidevient.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Fold-in (Ziggster Assist → Omnidevient): speak-back.
 *
 * Ziggster Assist's voice surface spoke its results back — for a
 * user whose hands hurt, a spoken answer is not a garnish, it is
 * the interface. Omnidevient's VoiceGate proved the listening half
 * (on-device recognition, nothing stored, nothing sent). This is
 * the speaking half: Android TTS, on-device voices, a short queue,
 * consecutive-duplicate suppression (Ziggster's stutter lesson),
 * and a SPOKE event in the outbox for every utterance that
 * actually completes — proof is the UtteranceProgressListener's
 * onDone, never the enqueue call.
 */
object SpeakBack {

    @Volatile private var tts: TextToSpeech? = null
    @Volatile private var ready = false
    @Volatile private var lastText: String = ""
    @Volatile private var lastAt: Long = 0

    private val initLatch = CountDownLatch(1)

    fun init(context: Context) {
        if (tts != null) return
        val appCtx = context.applicationContext
        tts = TextToSpeech(appCtx) { status ->
            if (status == TextToSpeech.SUCCESS) {
                try { tts?.language = Locale.US } catch (e: Exception) { }
                ready = true
            }
            initLatch.countDown()
        }
    }

    fun awaitReady(timeoutMs: Long = 4_000): Boolean {
        if (ready) return true
        return try {
            initLatch.await(timeoutMs, TimeUnit.MILLISECONDS) && ready
        } catch (e: InterruptedException) { ready }
    }

    /**
     * Speak [text]. Returns after the utterance COMPLETES (or the
     * timeout passes), with the listener's verdict. Consecutive
     * duplicates within 5 s are suppressed, as Ziggster learned.
     */
    /** Barge-in (call mode): stop current speech at once. */
    fun stop() {
        try { tts?.stop() } catch (e: Exception) { }
    }

    fun speakAndAwait(context: Context, text: String, timeoutMs: Long = 20_000): JSONObject {
        val out = JSONObject().put("text", text)
        if (!awaitReady()) {
            return out.put("spoken", false).put("detail", "TTS engine not ready")
        }
        val now = System.currentTimeMillis()
        if (text == lastText && now - lastAt < 5_000) {
            return out.put("spoken", false).put("detail", "duplicate suppressed (Ziggster stutter rule)")
        }
        lastText = text
        lastAt = now
        val engine = tts ?: return out.put("spoken", false).put("detail", "no TTS engine")
        val done = CountDownLatch(1)
        // Written by the TTS thread before countDown; the latch's
        // happens-before edge makes it visible after await returns.
        var error: String? = null
        val id = "omni-speak-${now}"
        engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { }
            override fun onDone(utteranceId: String?) { done.countDown() }
            @Deprecated("deprecated in API level")
            override fun onError(utteranceId: String?) {
                error = "utterance error"
                done.countDown()
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                error = "utterance error code=$errorCode"
                done.countDown()
            }
        })
        val queued = engine.speak(text, TextToSpeech.QUEUE_ADD, null, id)
        if (queued != TextToSpeech.SUCCESS) {
            return out.put("spoken", false).put("detail", "speak() refused: $queued")
        }
        val finished = try {
            done.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) { false }
        val spoken = finished && error == null
        if (spoken) {
            EventOutbox.record(context, "SPOKE", JSONObject().put("len", text.length))
        }
        return out.put("spoken", spoken)
            .put("detail", when {
                spoken -> "utterance completed (onDone)"
                error != null -> error ?: "error"
                else -> "no onDone within ${timeoutMs}ms — completion unverified"
            })
    }

    fun runProbe(context: Context): String {
        init(context)
        val res = speakAndAwait(context, "Omnidevient dream state. Speak back is live.")
        val out = JSONObject()
            .put("organ", "SPEAK_BACK")
            .put("result", res)
            .put("allOk", res.optBoolean("spoken"))
        val json = out.toString()
        ProbeSink.write(context, "speak-back", json)
        return json
    }
}
