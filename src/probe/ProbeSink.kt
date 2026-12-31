package com.zachery.omnidevient.probe

import android.content.Context
import android.util.Log
import java.io.File

/**
 * Probe result sink. Every Day 2 organ's self-test writes one JSON
 * document per run into the app's external files dir under probe/,
 * where the shell test harness reads it back (rish cat) as device
 * evidence. The same text is logged to logcat under the organ's tag.
 * Nothing here touches the UI; probes run headless by design (the
 * real screen is never used for proof).
 */
object ProbeSink {

    fun write(context: Context, name: String, json: String) {
        try {
            val dir = File(context.getExternalFilesDir(null), "probe")
            if (!dir.exists()) dir.mkdirs()
            File(dir, "$name.json").writeText(json)
        } catch (e: Exception) {
            Log.w("Omnidevient/Probe", "probe write failed for $name", e)
        }
    }

    /** Minimal JSON string escaping for the flat documents probes emit. */
    fun esc(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\"", "\\\"")
        .replace("\n", "\\n")
        .replace("\r", "\\r")
}
