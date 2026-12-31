package com.zachery.omnidevient.core

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File

/**
 * Exit-reason logging (2026-12-25, Android 17 QPR2 audit).
 *
 * On every engine start, reads the platform's historical process
 * exit records for this package and appends any not yet recorded
 * to filesDir/exit-reasons.jsonl, plus one logcat line per record
 * (tag Omnidevient/ExitReason). Memory Limiter (reason 17 on
 * QPR2, REASON_OTHER + "MemoryLimiter:AnonSwap" description on
 * 17.0/QPR1) and anomaly kills (reason 18) name themselves via
 * ExitReasonCore. Dedupe is by exit timestamp, persisted in
 * prefs, so restarts never double-record. Read-only against the
 * platform; failure is logged, never a crash, and never blocks
 * startup (runs on a worker thread).
 */
object ExitReasonLogger {

    private const val TAG = "Omnidevient/ExitReason"
    private const val PREFS = "exit-reasons"
    private const val KEY_LAST_SEEN_MS = "lastSeenExitMs"

    fun recordPriorExits(context: Context) {
        val appCtx = context.applicationContext
        Thread {
            try {
                recordNow(appCtx)
            } catch (e: Exception) {
                Log.w(TAG, "exit-reason read failed", e)
            }
        }.apply { isDaemon = true; name = "exit-reason-logger"; start() }
    }

    /** getSubReason() postdates compile SDK 35; read it when the
     *  running platform supplies it, -1 when it does not. */
    private fun subReasonOf(info: android.app.ApplicationExitInfo): Int = try {
        info.javaClass.getMethod("getSubReason").invoke(info) as Int
    } catch (e: Exception) { -1 }

    private fun recordNow(context: Context) {
        if (Build.VERSION.SDK_INT < 30) {
            Log.i(TAG, "historical exit reasons unavailable before API 30 (sdk=${Build.VERSION.SDK_INT})")
            return
        }
        val am = context.getSystemService(ActivityManager::class.java) ?: return
        val exits = am.getHistoricalProcessExitReasons(null, 0, 10)
        if (exits.isEmpty()) {
            Log.i(TAG, "no prior exit records supplied by platform")
            return
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastSeen = prefs.getLong(KEY_LAST_SEEN_MS, 0L)
        val fresh = exits.filter { it.timestamp > lastSeen }
            .sortedBy { it.timestamp }
        if (fresh.isEmpty()) {
            val newest = exits.maxOf { it.timestamp }
            val v = ExitReasonCore.classify(
                exits.first().reason, exits.first().description)
            Log.i(TAG, "prior exit already recorded: ${v.name} at $newest")
            return
        }
        val file = File(context.filesDir, "exit-reasons.jsonl")
        val now = System.currentTimeMillis()
        val lines = fresh.map { info ->
            ExitReasonCore.recordJson(
                timestampMs = info.timestamp,
                pid = info.pid,
                reason = info.reason,
                subreason = subReasonOf(info),
                status = info.status,
                importance = info.importance,
                pssKb = info.pss,
                rssKb = info.rss,
                processName = info.processName,
                description = info.description,
                recordedAtMs = now
            )
        }
        file.appendText(lines.joinToString("\n", postfix = "\n"))
        prefs.edit().putLong(KEY_LAST_SEEN_MS, fresh.maxOf { it.timestamp }).apply()
        for (info in fresh) {
            val v = ExitReasonCore.classify(info.reason, info.description)
            Log.i(
                TAG,
                "prior exit ${v.name} reason=${info.reason} subreason=${subReasonOf(info)} " +
                    "status=${info.status} pid=${info.pid} at=${info.timestamp} " +
                    "desc=${info.description ?: ""} — ${v.explanation}"
            )
        }
    }
}
