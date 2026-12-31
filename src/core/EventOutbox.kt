package com.zachery.omnidevient.core

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * Fold-in (Ziggster Assist → Omnidevient): the event outbox.
 *
 * Ziggster Assist's agent core wrote every sense event to a JSONL
 * outbox (APP_ENTER, APP_EXIT, DEVICE_STATE, NOTIFICATION,
 * VERSION_DIFF, HEARTBEAT, ACTION, SPOKE…) that its operator line
 * consumed. Omnidevient's hub heart replaced the transport, but the
 * on-device event record is its own capability — the being's senses
 * leave a durable, inspectable trail on the phone itself.
 *
 * Appends are serialized on a single background executor: callers
 * include the accessibility service's event thread, which must
 * never block on file IO. The file is capped by line count so the
 * record cannot grow without bound.
 */
object EventOutbox {

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "omni-outbox").apply { isDaemon = true }
    }

    private const val MAX_LINES = 2000

    @Volatile private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    private fun file(context: Context): File {
        val dir = File(context.getExternalFilesDir(null), "outbox").apply { mkdirs() }
        return File(dir, "events.jsonl")
    }

    /** Record one event. Fire-and-forget; never throws into a caller. */
    fun record(context: Context, type: String, detail: JSONObject = JSONObject()) {
        val ctx = context.applicationContext ?: appContext ?: return
        io.execute {
            try {
                val line = JSONObject()
                    .put("type", type)
                    .put("atMs", System.currentTimeMillis())
                    .put("detail", detail)
                    .toString()
                val f = file(ctx)
                f.appendText(line + "\n")
                trim(f)
            } catch (e: Exception) {
                // the outbox must never take a sense down with it
            }
        }
    }

    private fun trim(f: File) {
        try {
            val lines = f.readLines()
            if (lines.size > MAX_LINES) {
                f.writeText(lines.takeLast(MAX_LINES).joinToString("\n") + "\n")
            }
        } catch (e: Exception) { }
    }

    /** Synchronous tail read for probes/face (call off the main thread). */
    fun tail(context: Context, n: Int): List<String> = try {
        val f = file(context)
        if (f.isFile) f.readLines().takeLast(n) else emptyList()
    } catch (e: Exception) { emptyList() }

    fun count(context: Context): Int = try {
        val f = file(context)
        if (f.isFile) f.readLines().size else 0
    } catch (e: Exception) { 0 }
}
