package com.zachery.omnidevient.probe

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.zachery.omnidevient.authority.Authority
import com.zachery.omnidevient.broker.BrokerClient
import com.zachery.omnidevient.broker.SelfStart
import com.zachery.omnidevient.door.DoorBoard
import com.zachery.omnidevient.voice.VoiceGate
import com.zachery.omnidevient.pipeline.Pipeline

/**
 * Headless probe entry point for the Day 2 organs. The shell harness
 * fires these broadcasts (am broadcast) and reads the JSON the organ
 * writes via ProbeSink — proof without ever touching the real screen.
 * Exported so the shell (rish/am) can reach it; it only runs internal
 * self-tests and state reads, and every result is written to the
 * app's own files.
 */
class ProbeReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "Omnidevient/Probe"
        const val ACTION_A11Y = "com.zachery.omnidevient.probe.A11Y"
        const val ACTION_SYSTEM = "com.zachery.omnidevient.probe.SYSTEM"
        const val ACTION_FOLD = "com.zachery.omnidevient.probe.FOLD"
        const val ACTION_CROWN = "com.zachery.omnidevient.probe.CROWN"
        const val ACTION_XAPP = "com.zachery.omnidevient.probe.XAPP"
        const val ACTION_RESOURCE = "com.zachery.omnidevient.probe.RESOURCE"
        const val ACTION_VOICEACT = "com.zachery.omnidevient.probe.VOICEACT"
        const val ACTION_CALL = "com.zachery.omnidevient.probe.CALL"
        const val ACTION_HEALTH = "com.zachery.omnidevient.probe.HEALTH"
        const val ACTION_FORGE = "com.zachery.omnidevient.probe.FORGE"
        const val ACTION_CHAINS = "com.zachery.omnidevient.probe.CHAINS"
        const val ACTION_BRAIN = "com.zachery.omnidevient.probe.BRAIN"
        const val ACTION_CONVO = "com.zachery.omnidevient.probe.CONVO"
        const val ACTION_SPLITBRAIN = "com.zachery.omnidevient.probe.SPLITBRAIN"
        const val ACTION_SUITE = "com.zachery.omnidevient.probe.SUITE"
        const val ACTION_E3 = "com.zachery.omnidevient.probe.E3"
        const val ACTION_E2 = "com.zachery.omnidevient.probe.E2"
        const val ACTION_E2S = "com.zachery.omnidevient.probe.E2S"
        const val ACTION_DOOR = "com.zachery.omnidevient.probe.DOOR"
        const val ACTION_DOORFIT = "com.zachery.omnidevient.probe.DOORFIT"
        const val ACTION_VOICE = "com.zachery.omnidevient.probe.VOICE"
        const val ACTION_VOICE60 = "com.zachery.omnidevient.probe.VOICE60"
        const val ACTION_PIPE = "com.zachery.omnidevient.probe.PIPE"
        const val ACTION_HANDS = "com.zachery.omnidevient.probe.HANDS"
        const val ACTION_GEST = "com.zachery.omnidevient.probe.GEST"
        const val ACTION_ROUTINES = "com.zachery.omnidevient.probe.ROUTINES"
        const val ACTION_EDITOR = "com.zachery.omnidevient.probe.EDITOR"
        const val ACTION_DASH = "com.zachery.omnidevient.probe.DASH"
        const val ACTION_POWERS = "com.zachery.omnidevient.probe.POWERS"
        const val ACTION_SENSE = "com.zachery.omnidevient.probe.SENSE"
        const val ACTION_CONSOLE = "com.zachery.omnidevient.probe.CONSOLE"
        const val ACTION_SWEEP = "com.zachery.omnidevient.probe.SWEEP"
        const val ACTION_CODELIB = "com.zachery.omnidevient.probe.CODELIB"
        const val ACTION_SHIZUKU = "com.zachery.omnidevient.probe.SHIZUKU"
        const val ACTION_MODULES = "com.zachery.omnidevient.probe.MODULES"
        const val ACTION_ROLES = "com.zachery.omnidevient.probe.ROLES"
        const val ACTION_A11YFULL = "com.zachery.omnidevient.probe.A11YFULL"
        const val ACTION_DEVTOOLS = "com.zachery.omnidevient.probe.DEVTOOLS"
        const val ACTION_HANDSTOOLS = "com.zachery.omnidevient.probe.HANDSTOOLS"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action in ProbeDispatch.LONG_ACTIONS) {
            // Long probes outlive the ~60 s broadcast goAsync window
            // (the HANDS fusion probe was ANR-killed mid-run on
            // 2026-11-25). Hand them to the foreground engine, whose
            // lifetime is the service's, and return at once.
            try {
                val svc = Intent(context, com.zachery.omnidevient.engine.EngineService::class.java)
                    .putExtra(com.zachery.omnidevient.engine.EngineService.EXTRA_PROBE, action)
                context.startForegroundService(svc)
            } catch (e: Exception) {
                Log.w(TAG, "engine handoff failed for $action", e)
            }
            return
        }
        val pending = goAsync()
        Thread {
            try {
                ProbeDispatch.run(context, action)
            } finally {
                pending.finish()
            }
        }.start()
    }
}
