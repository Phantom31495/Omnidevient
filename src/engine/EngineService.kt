package com.zachery.omnidevient.engine

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.IBinder
import android.util.Log
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.hub.HubClient

/**
 * The engine room's first resident: a foreground service whose only
 * Phase 1 job is keeping the hub heart beating while the being
 * exists. Later organs move in behind this same door.
 */
class EngineService : Service() {

    companion object {
        private const val TAG = "Omnidevient/Engine"
        private const val CHANNEL = "heart"
        private const val NOTIF_ID = 1
        const val EXTRA_PROBE = "probe_action"
        const val EXTRA_CONTROL_SCOPE = "control_scope"
        const val EXTRA_CONTROL_ACTION = "control_action"

        fun start(context: Context) {
            val intent = Intent(context, EngineService::class.java)
            context.startForegroundService(intent)
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, EngineService::class.java))
        }
    }

    private val stateListener: () -> Unit = { refreshNotification() }

    // H1 session supervisor: the hands display is created with the
    // engine and heartbeat every 30 s; death is rebuilt, and the
    // state is written to hands/session.json (never assumed).
    // QPR2-FLAG (2026-12-25): in-process Handler timer, not a
    // self-broadcast. It dies with the process; START_STICKY +
    // BootReceiver rebuild it. Chains TIME/INTERVAL ride this
    // tick, so a killed engine delays chains until restart —
    // AlarmManager replacement needs his exact-alarm grant call.
    private val supervisorHandler = android.os.Handler(android.os.Looper.getMainLooper())
    private val supervisorTick = object : Runnable {
        override fun run() {
            try {
                com.zachery.omnidevient.hands.HandsDisplay.heartbeat(applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "hands supervisor tick failed", e)
            }
            try {
                com.zachery.omnidevient.chains.Chains.tick(applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "chains tick failed", e)
            }
            try {
                com.zachery.omnidevient.brain.DeepQueue.pumpAsync(applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "deep queue pump failed", e)
            }
            try {
                // Slot-watch: role-holder drift vs his chosen set
                // (self-throttled to 60 s; alert-only unless his
                // per-slot flip-back flag is on).
                com.zachery.omnidevient.roles.SlotWatch.tick(applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "slot-watch tick failed", e)
            }
            supervisorHandler.postDelayed(this, 30_000)
        }
    }

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(CHANNEL, "Omnidevient engine", NotificationManager.IMPORTANCE_LOW)
        )
        startForeground(NOTIF_ID, buildNotification())
        // Why did the last process die? Record the platform's
        // historical exit reasons (Memory Limiter / anomaly name
        // themselves) before anything else can overwrite the trail.
        com.zachery.omnidevient.core.ExitReasonLogger.recordPriorExits(applicationContext)
        com.zachery.omnidevient.core.EventOutbox.init(applicationContext)
        // One-time learning-memory seed (his existing records,
        // re-expressed; prefs-guarded inside).
        try { com.zachery.omnidevient.core.LearnedStore.seedIfNeeded(applicationContext) } catch (e: Exception) { }
        com.zachery.omnidevient.voice.SpeakBack.init(applicationContext)
        HubClient.start(applicationContext)
        // Direct-access daemon rides with the engine (2026-12-22):
        // outbound relay FGS, START_STICKY, boot-restarted below.
        try {
            com.zachery.omnidevient.hands.HandsRelay.startDaemon(applicationContext)
        } catch (e: Exception) {
            Log.w(TAG, "hands relay daemon start failed", e)
        }
        BeingState.addListener(stateListener)
        try {
            com.zachery.omnidevient.hands.HandsDisplay.ensure(applicationContext)
            supervisorHandler.postDelayed(supervisorTick, 30_000)
        } catch (e: Exception) {
            Log.w(TAG, "hands display start failed", e)
        }
        Log.i(TAG, "Engine service created; heart started")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // Long-probe door: ProbeReceiver hands runs that exceed the
        // broadcast goAsync window to this service; they execute on
        // a worker thread under the service's foreground lifetime.
        // Continual control notification + flash (Zachary 2026-12-22):
        // scope foreground|vscreen starts it, "end" clears it, an
        // action extra appends a completed-action line in place.
        val controlScope = intent?.getStringExtra(EXTRA_CONTROL_SCOPE)
        val controlAction = intent?.getStringExtra(EXTRA_CONTROL_ACTION)
        // Merged into HandsWatch (one organ: flash + banner +
        // continual notification, accessibility overlay).
        val watchMode = if (controlScope == "vscreen") "background" else "foreground"
        if (controlScope == "end") {
            com.zachery.omnidevient.hands.HandsWatch.signal(applicationContext, "end", "", "")
        } else if (controlAction != null) {
            com.zachery.omnidevient.hands.HandsWatch.signal(applicationContext, "action", watchMode, controlAction)
        } else if (controlScope != null) {
            com.zachery.omnidevient.hands.HandsWatch.signal(applicationContext, "start", watchMode, "")
        }
        val probe = intent?.getStringExtra(EXTRA_PROBE)
        if (probe != null) {
            Thread {
                com.zachery.omnidevient.probe.ProbeDispatch.run(applicationContext, probe)
            }.start()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        BeingState.removeListener(stateListener)
        supervisorHandler.removeCallbacks(supervisorTick)
        HubClient.stop()
        super.onDestroy()
        Log.i(TAG, "Engine service destroyed; heart stopped")
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun buildNotification(): Notification {
        // Dream State workstream F: the hub heart keeps beating as a
        // mechanism, but no heartbeat chatter appears on any
        // user-facing surface — this notification included. It
        // states presence and link, nothing about beats.
        val text = when (BeingState.link) {
            com.zachery.omnidevient.core.LinkState.LIVE ->
                "Omnidevient is running — linked"
            com.zachery.omnidevient.core.LinkState.UNPROVISIONED ->
                "Omnidevient is running — link waiting for its secret"
            com.zachery.omnidevient.core.LinkState.AUTH_FAILED ->
                "Omnidevient is running — link refused its secret"
            else -> "Omnidevient is running"
        }
        return Notification.Builder(this, CHANNEL)
            .setContentTitle("Omnidevient")
            .setContentText(text)
            .setSmallIcon(android.R.drawable.presence_online)
            .setOngoing(true)
            .build()
    }

    private fun refreshNotification() {
        try {
            getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, buildNotification())
        } catch (e: Exception) {
            Log.w(TAG, "Notification refresh failed", e)
        }
    }
}

/** Restarts the heart after a reboot. Defensive: a refused start is logged, never a crash. */
class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) {
            try {
                EngineService.start(context)
            } catch (e: Exception) {
                Log.w("Omnidevient/Engine", "Boot start refused by the platform", e)
            }
            try {
                com.zachery.omnidevient.hands.HandsRelay.startDaemon(context)
            } catch (e: Exception) {
                Log.w("Omnidevient/Engine", "hands relay boot start refused", e)
            }
            try {
                com.zachery.omnidevient.chains.Chains.tick(context)
            } catch (e: Exception) {
                Log.w("Omnidevient/Engine", "chains boot tick failed", e)
            }
        }
    }
}
