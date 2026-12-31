package com.zachery.omnidevient.door

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.zachery.omnidevient.face.MainActivity

/**
 * The ASSIST activity half of the digital-assistant declaration
 * (v2.10.0). Tonight's phone query found ASSIST activities for
 * Google, Muse, Pulse, and Tasker — Omni declared the
 * VoiceInteractionService triple but no ASSIST activity, so the
 * system had no front door to hand an assist gesture to.
 *
 * Declared, not seized: this only makes Omni an eligible
 * assistant candidate. Becoming the default assistant is
 * Zachary's tap in Settings → Default apps → Digital assistant.
 * When the system does send an assist intent here, it lands on
 * Omni's Talk surface and this activity finishes at once.
 */
class AssistActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        })
        finish()
    }
}
