package com.zachery.omnidevient.probe

import android.content.Context
import android.util.Log
import com.zachery.omnidevient.authority.Authority
import com.zachery.omnidevient.broker.BrokerClient
import com.zachery.omnidevient.broker.SelfStart
import com.zachery.omnidevient.door.DoorBoard
import com.zachery.omnidevient.pipeline.Pipeline
import com.zachery.omnidevient.voice.VoiceGate

/**
 * The one dispatch table for headless probes, shared by
 * ProbeReceiver (short probes) and EngineService (long probes).
 *
 * Why two doors: a broadcast's goAsync() window is ~60 s on this
 * device — the Day 3 fusion probe runs for minutes and was
 * ANR-killed mid-run on 2026-11-25 (exit-info reason=ANR,
 * subreason=BROADCAST OF INTENT ANR). Long probes therefore ride
 * the foreground EngineService, whose lifetime is the service's,
 * not the broadcast's.
 */
object ProbeDispatch {

    private const val TAG = "Omnidevient/Probe"

    /** Actions whose runs can exceed the broadcast window. */
    val LONG_ACTIONS = setOf(
        ProbeReceiver.ACTION_A11Y,
        ProbeReceiver.ACTION_XAPP,
        ProbeReceiver.ACTION_RESOURCE,
        ProbeReceiver.ACTION_VOICEACT,
        ProbeReceiver.ACTION_CALL,
        ProbeReceiver.ACTION_HEALTH,
        ProbeReceiver.ACTION_FORGE,
        ProbeReceiver.ACTION_CHAINS,
        ProbeReceiver.ACTION_SENSE,
        ProbeReceiver.ACTION_BRAIN,
        ProbeReceiver.ACTION_CONVO,
        ProbeReceiver.ACTION_SPLITBRAIN,
        ProbeReceiver.ACTION_SUITE,
        ProbeReceiver.ACTION_SYSTEM,
        ProbeReceiver.ACTION_FOLD,
        ProbeReceiver.ACTION_HANDS,
        ProbeReceiver.ACTION_GEST,
        ProbeReceiver.ACTION_ROUTINES,
        ProbeReceiver.ACTION_EDITOR,
        ProbeReceiver.ACTION_DASH,
        ProbeReceiver.ACTION_POWERS,
        ProbeReceiver.ACTION_SWEEP,
        ProbeReceiver.ACTION_DEVTOOLS,
        ProbeReceiver.ACTION_VOICE60
    )

    fun run(context: Context, action: String?) {
        val app = context.applicationContext
        try {
            when (action) {
                ProbeReceiver.ACTION_A11Y -> com.zachery.omnidevient.door.A11yEngine.runProbe(app)
                ProbeReceiver.ACTION_XAPP -> com.zachery.omnidevient.door.A11yEngine.runCrossAppProbe(app)
                ProbeReceiver.ACTION_RESOURCE -> com.zachery.omnidevient.system.ResourceManager.runProbe(app)
                ProbeReceiver.ACTION_VOICEACT -> com.zachery.omnidevient.voice.VoiceActions.runProbe(app)
                ProbeReceiver.ACTION_CALL -> com.zachery.omnidevient.call.CallActivity.runProbe(app)
                ProbeReceiver.ACTION_HEALTH -> com.zachery.omnidevient.system.LaneHealth.runProbe(app)
                ProbeReceiver.ACTION_FORGE -> com.zachery.omnidevient.forge.Forge.runProbe(app)
                ProbeReceiver.ACTION_CHAINS -> com.zachery.omnidevient.chains.Chains.runProbe(app)
                ProbeReceiver.ACTION_SENSE -> com.zachery.omnidevient.sense.SenseProbe.runProbe(app)
                ProbeReceiver.ACTION_BRAIN -> com.zachery.omnidevient.brain.Brain.runProbe(app)
                ProbeReceiver.ACTION_CONVO -> com.zachery.omnidevient.call.ConvoProbe.runProbe(app)
                ProbeReceiver.ACTION_SPLITBRAIN -> com.zachery.omnidevient.brain.SplitBrainProbe.runProbe(app)
                ProbeReceiver.ACTION_SUITE -> Suite.run(app)
                ProbeReceiver.ACTION_SYSTEM -> com.zachery.omnidevient.system.SystemManager.runProbe(app)
                ProbeReceiver.ACTION_CROWN -> com.zachery.omnidevient.system.Crown.runProbe(app)
                ProbeReceiver.ACTION_FOLD -> FoldProbe.run(app)
                ProbeReceiver.ACTION_E3 -> Authority.runProbe(app)
                ProbeReceiver.ACTION_E2 -> BrokerClient.runProbe(app)
                ProbeReceiver.ACTION_E2S -> SelfStart.runProbe(app)
                ProbeReceiver.ACTION_DOOR -> DoorBoard.runProbe(app)
                ProbeReceiver.ACTION_DOORFIT -> DoorBoard.fitChannels(app)
                ProbeReceiver.ACTION_VOICE -> VoiceGate.runSelfTest(app)
                ProbeReceiver.ACTION_VOICE60 -> VoiceGate.runMinuteProof(app)
                ProbeReceiver.ACTION_PIPE -> Pipeline.runProbe(app)
                ProbeReceiver.ACTION_HANDS -> com.zachery.omnidevient.hands.HandsProbe.runFusion(app)
                ProbeReceiver.ACTION_GEST -> com.zachery.omnidevient.hands.HandsProbe.runGestures(app)
                ProbeReceiver.ACTION_ROUTINES -> com.zachery.omnidevient.routines.RoutineProbe.run(app)
                ProbeReceiver.ACTION_EDITOR -> com.zachery.omnidevient.editor.EditorProbe.run(app)
                ProbeReceiver.ACTION_DASH -> com.zachery.omnidevient.dashboard.DashboardProbe.run(app)
                ProbeReceiver.ACTION_POWERS -> com.zachery.omnidevient.face.Powers.runProbe(app)
                ProbeReceiver.ACTION_CONSOLE -> com.zachery.omnidevient.console.ConsoleEngine.runProbe(app)
                ProbeReceiver.ACTION_SWEEP -> SweepProbe.run(app)
                ProbeReceiver.ACTION_CODELIB -> com.zachery.omnidevient.sense.SenseCatalog.runLibraryProbe(app)
                ProbeReceiver.ACTION_SHIZUKU -> com.zachery.omnidevient.shizuku.ShizukuBridge.runProbe(app)
                ProbeReceiver.ACTION_MODULES -> com.zachery.omnidevient.modules.ModuleRuntime.runProbe(app)
                ProbeReceiver.ACTION_ROLES -> com.zachery.omnidevient.roles.RolesProbe.runProbe(app)
                // A11YFULL is read-only and fast: short broadcast path, no EngineService.
                ProbeReceiver.ACTION_A11YFULL -> com.zachery.omnidevient.door.A11yFullProbe.run(app)
                ProbeReceiver.ACTION_DEVTOOLS -> com.zachery.omnidevient.devtools.DevTools.runProbe(app)
                // HANDSTOOLS is read-tier only and fast: short broadcast path.
                ProbeReceiver.ACTION_HANDSTOOLS -> com.zachery.omnidevient.hands.HandsTools.runProbe(app)
                else -> Log.w(TAG, "unknown probe action: $action")
            }
        } catch (e: Exception) {
            Log.w(TAG, "probe failed: $action", e)
        }
    }
}
