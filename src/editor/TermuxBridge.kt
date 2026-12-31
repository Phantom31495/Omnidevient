package com.zachery.omnidevient.editor

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import org.json.JSONObject
import java.io.File

/**
 * F4's Termux leg — the RUN_COMMAND result-file contract into the
 * phone's EXTERNAL Termux (no fork, per the lane-f4 study):
 *
 *  - The command is fired as a RUN_COMMAND intent at Termux's
 *    RunCommandService (allow-external-apps=true is set in his
 *    Termux properties; this app declares
 *    com.termux.permission.RUN_COMMAND).
 *  - Results return on a PendingIntent this app owns; the receiver
 *    records EVERY extra verbatim into termux-result.json — the
 *    contract is read from what Termux actually sends back, never
 *    assumed.
 *  - The same run's stdout/stderr/exit are also mirrored by the
 *    command itself into a result directory on shared storage when
 *    the caller wraps it so (the probe's build script does), which
 *    is the file channel that survives caller death.
 */
object TermuxBridge {

    private const val TAG = "Omnidevient/Termux"
    const val TERMUX_PKG = "com.termux"
    private const val RUN_COMMAND_ACTION = "com.termux.RUN_COMMAND"
    private const val SERVICE_CLASS = "com.termux.app.RunCommandService"
    const val RESULT_ACTION = "com.zachery.omnidevient.editor.TERMUX_RESULT"

    @Volatile var lastResult: JSONObject? = null
        private set

    fun resultFile(context: Context): File =
        File(context.getExternalFilesDir(null), "termux-result.json")

    /** Fire a background RUN_COMMAND. Returns the dispatch outcome. */
    fun run(context: Context, executable: String, args: Array<String>, workdir: String, label: String): String {
        return try {
            val resultIntent = Intent(RESULT_ACTION).setPackage(context.packageName)
            val pending = PendingIntent.getBroadcast(
                context, 4217, resultIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
            )
            val intent = Intent(RUN_COMMAND_ACTION).apply {
                setClassName(TERMUX_PKG, SERVICE_CLASS)
                putExtra("com.termux.RUN_COMMAND_PATH", executable)
                putExtra("com.termux.RUN_COMMAND_ARGUMENTS", args)
                putExtra("com.termux.RUN_COMMAND_WORKDIR", workdir)
                putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
                putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", 0)
                putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", label)
                putExtra("com.termux.RUN_COMMAND_PENDING_INTENT", pending)
            }
            context.startService(intent)
            "DISPATCHED"
        } catch (e: Exception) {
            Log.w(TAG, "RUN_COMMAND dispatch failed", e)
            "DISPATCH_FAILED: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    /** Poll for the recorded result (the receiver writes it). */
    fun awaitResult(context: Context, timeoutMs: Long): JSONObject? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            lastResult?.let { return it }
            val f = resultFile(context)
            if (f.isFile) {
                try { return JSONObject(f.readText()) } catch (e: Exception) { /* still being written */ }
            }
            Thread.sleep(400)
        }
        return lastResult
    }

    fun clearResult(context: Context) {
        lastResult = null
        try { resultFile(context).delete() } catch (e: Exception) { }
    }

    fun record(context: Context, intent: Intent) {
        val out = JSONObject().put("receivedAtMs", System.currentTimeMillis())
        val extras = intent.extras
        if (extras != null) {
            for (key in extras.keySet()) {
                val v = extras.get(key)
                when (v) {
                    is Bundle -> {
                        val inner = JSONObject()
                        for (k2 in v.keySet()) inner.put(k2, v.get(k2)?.toString()?.take(4000) ?: "null")
                        out.put(key, inner)
                    }
                    else -> out.put(key, v?.toString()?.take(4000) ?: "null")
                }
            }
        }
        lastResult = out
        try { resultFile(context).writeText(out.toString()) } catch (e: Exception) { }
        Log.i(TAG, "termux result recorded: ${out.toString().take(300)}")
    }
}

/** Receives the RUN_COMMAND result PendingIntent from Termux. */
class TermuxResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        TermuxBridge.record(context.applicationContext, intent)
    }
}
