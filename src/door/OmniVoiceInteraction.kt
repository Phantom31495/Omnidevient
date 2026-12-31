package com.zachery.omnidevient.door

import android.content.Intent
import android.os.Bundle
import android.service.voice.VoiceInteractionService
import android.service.voice.VoiceInteractionSession
import android.service.voice.VoiceInteractionSessionService
import android.speech.RecognitionService
import android.speech.SpeechRecognizer
import com.zachery.omnidevient.face.MainActivity

/**
 * D3 — the digital-assistant channel: the VoiceInteractionService
 * triple, declared and ready. Becoming the DEFAULT assistant is
 * his Settings pick (or his role grant) — the board reports the
 * role state truthfully instead of claiming it.
 *
 * Hardened v2.10.0: the session now actually shows Omni's Talk
 * surface when the system summons the assistant (before, onShow
 * was the empty default — an assist gesture would have shown
 * nothing), and the recognition service answers its caller with
 * an honest error instead of hanging it forever (empty callbacks
 * left any RecognitionService client waiting with no result and
 * no error). Real recognition rides the voice gate (organ 4)
 * inside Omni; this service does not pretend to be a general
 * recognizer for other apps yet, and says so via the error code.
 */
class OmniVoiceInteractionService : VoiceInteractionService()

class OmniVoiceSessionService : VoiceInteractionSessionService() {
    override fun onNewSession(args: Bundle?): VoiceInteractionSession =
        object : VoiceInteractionSession(this@OmniVoiceSessionService) {
            override fun onShow(args: Bundle?, showFlags: Int) {
                super.onShow(args, showFlags)
                // The assistant was summoned: land on Talk, then
                // step aside so Back behaves like a normal app.
                try {
                    startVoiceActivity(
                        Intent(context, MainActivity::class.java).apply {
                            addFlags(
                                Intent.FLAG_ACTIVITY_NEW_TASK or
                                    Intent.FLAG_ACTIVITY_CLEAR_TOP
                            )
                        }
                    )
                } catch (e: Exception) {
                    // No surface to show is a failure we swallow
                    // only here — the session must still hide
                    // cleanly below instead of wedging SystemUI.
                }
                hide()
            }
        }
}

/**
 * The recognition half of the triple. Honest stub: every listen
 * request is answered immediately with ERROR_CLIENT (this
 * recognizer is not fitted for other apps; Omni's own dictation
 * rides the voice gate). A caller gets a definite answer in
 * milliseconds instead of hanging on empty callbacks.
 */
class OmniRecognitionService : RecognitionService() {
    override fun onStartListening(intent: Intent?, listener: Callback?) {
        try {
            listener?.error(SpeechRecognizer.ERROR_CLIENT)
        } catch (e: Exception) {
            // Caller already gone; nothing to answer.
        }
    }
    override fun onCancel(listener: Callback?) { }
    override fun onStopListening(listener: Callback?) { }
}
