package com.zachery.omnidevient.door

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import android.speech.SpeechRecognizer
import com.zachery.omnidevient.broker.BrokerClient
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import java.io.File

/**
 * The D1–D6 readiness board (lane-d-channels-study): six channels,
 * each reporting its REAL state on this device, over the privilege
 * ladder — native intents first, the broker's shell second,
 * accessibility last. States are read live (settings, package
 * manager, and the state files the services themselves write);
 * nothing on this board is a declaration dressed as a fact.
 *
 * Fitting acts (enable D1, allow D5) run through Omnidevient's OWN
 * broker and are recorded with their outputs; both are reversible
 * through the same lane (fit actions append/allow, revert removes
 * exactly our own entries and nothing else).
 */
object DoorBoard {

    const val PKG = "com.zachery.omnidevient"
    val A11Y_COMPONENT = "$PKG/.door.OmniAccessibilityService"
    val NOTIF_COMPONENT = "$PKG/.door.OmniNotificationListener"
    val VIS_COMPONENT = "$PKG/.door.OmniVoiceInteractionService"

    data class Channel(
        val id: String, val name: String, val state: String, val detail: String
    )

    fun evaluate(context: Context): List<Channel> {
        val out = mutableListOf<Channel>()

        // D1 — accessibility
        val enabledA11y = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: ""
        val a11yDeclared = enabledA11y.split(':').any { it.equals(A11Y_COMPONENT, true) || it.contains(PKG) }
        val a11yLive = readDoorState(context, "a11y.json")
        out += Channel(
            "D1", "Accessibility",
            when {
                a11yLive?.optBoolean("connected") == true -> "LIVE"
                a11yDeclared -> "ENABLED_NOT_BOUND"
                else -> "DECLARED_NOT_ENABLED"
            },
            "in enabled list: $a11yDeclared; service state file: ${a11yLive?.toString() ?: "none"}"
        )

        // D2 — voice access (the function, built in-house)
        val recognitionAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (e: Exception) { false }
        val micGranted = context.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        out += Channel(
            "D2", "Voice access (dictation function)",
            if (recognitionAvailable) "FUNCTION_PRESENT" else "NO_RECOGNIZER",
            "in-house function (not Google's app); platform recognizer available: $recognitionAvailable; " +
                "RECORD_AUDIO granted to us: $micGranted; live dictation rides the voice gate (organ 4)"
        )

        // D3 — digital assistant
        val vis = Settings.Secure.getString(context.contentResolver, "voice_interaction_service") ?: ""
        val assistant = Settings.Secure.getString(context.contentResolver, "assistant") ?: ""
        val oursDefault = vis.contains(PKG) || assistant.contains(PKG)
        out += Channel(
            "D3", "Digital assistant",
            if (oursDefault) "DEFAULT" else "DECLARED_NOT_DEFAULT",
            "voice_interaction_service='$vis'; assistant='$assistant'; the default-assistant pick is his Settings act"
        )

        // D4 — wake word
        val sherpaDir = File(context.filesDir, "sherpa")
        val enginePresent = sherpaDir.isDirectory && (sherpaDir.list()?.isNotEmpty() == true)
        out += Channel(
            "D4", "Wake word",
            if (enginePresent) "ENGINE_PRESENT" else "WAITING_ENGINE",
            "sherpa-onnx KWS is the studied engine; its runtime + model are not vendored on the phone yet; " +
                "the arming path (mic foreground service from a visible activity) is the voice gate (organ 4)"
        )

        // D5 — notification trigger
        val enabledListeners = Settings.Secure.getString(
            context.contentResolver, "enabled_notification_listeners"
        ) ?: ""
        val listenerAllowed = enabledListeners.split(':').any { it.contains(PKG) }
        val notifLive = readDoorState(context, "notif.json")
        out += Channel(
            "D5", "Notification trigger",
            when {
                notifLive?.optBoolean("connected") == true -> "LIVE"
                listenerAllowed -> "ALLOWED_NOT_BOUND"
                else -> "DECLARED_NOT_ALLOWED"
            },
            "in enabled listeners: $listenerAllowed; listener state file: ${notifLive?.toString() ?: "none"}; " +
                "this fitting records package + time only, never content"
        )

        // D6 — gesture activity
        val d1Live = out[0].state == "LIVE"
        out += Channel(
            "D6", "Gesture activity",
            if (d1Live) "DISPATCH_READY" else "DECLARED_WAITING_D1",
            "activity declared; compiler limits ≤${GestureCompiler.MAX_STROKES} strokes / ≤${GestureCompiler.MAX_TOTAL_MS} ms; " +
                "dispatch rides D1 and is callback-verified"
        )
        return out
    }

    private fun jsonOf(r: BrokerClient.ExecResult): JSONObject = JSONObject()
        .put("ok", r.ok).put("exit", r.exitCode)
        .put("stdout", r.stdout.take(300)).put("stderr", r.stderr.take(200))

    private fun readDoorState(context: Context, name: String): JSONObject? {
        return try {
            val f = File(File(context.getExternalFilesDir(null), "door"), name)
            if (f.isFile) JSONObject(f.readText()) else null
        } catch (e: Exception) { null }
    }

    fun runProbe(context: Context): String {
        val channels = evaluate(context)
        val arr = org.json.JSONArray()
        for (c in channels) {
            arr.put(JSONObject().put("id", c.id).put("name", c.name)
                .put("state", c.state).put("detail", c.detail))
        }
        val json = JSONObject().put("organ", "D").put("channels", arr).toString()
        ProbeSink.write(context, "door", json)
        return json
    }

    /**
     * The fitting acts, through the being's own broker:
     * D1 — append our component to enabled_accessibility_services
     * (preserving every existing entry) + accessibility_enabled=1.
     * D5 — cmd notification allow_listener for our component.
     * Outputs recorded to probe/door-fit.json.
     */
    fun fitChannels(context: Context): String {
        val results = JSONObject()
        val current = BrokerClient.exec("settings get secure enabled_accessibility_services")
        val currentVal = current.stdout.trim().let { if (it == "null") "" else it }
        if (current.ok && !currentVal.split(':').any { it.contains(PKG) }) {
            val newVal = if (currentVal.isEmpty()) A11Y_COMPONENT else "$currentVal:$A11Y_COMPONENT"
            val put = BrokerClient.exec("settings put secure enabled_accessibility_services $newVal")
            results.put("d1Append", put.let { jsonOf(it) })
            val on = BrokerClient.exec("settings put secure accessibility_enabled 1")
            results.put("d1EnableFlag", on.let { jsonOf(it) })
        } else {
            results.put("d1Append", JSONObject().put("skipped", true)
                .put("reason", if (current.ok) "already present" else "read failed: ${current.stderr}"))
        }
        val allow = BrokerClient.exec("cmd notification allow_listener $NOTIF_COMPONENT")
        results.put("d5Allow", allow.let { jsonOf(it) })
        val json = JSONObject().put("organ", "D-fit").put("results", results).toString()
        ProbeSink.write(context, "door-fit", json)
        return json
    }

    /** Revert the fitting acts — removes exactly our own entries, nothing else. */
    fun revertChannels(context: Context): String {
        val results = JSONObject()
        val current = BrokerClient.exec("settings get secure enabled_accessibility_services")
        val currentVal = current.stdout.trim().let { if (it == "null") "" else it }
        if (current.ok) {
            val kept = currentVal.split(':').filter { it.isNotEmpty() && !it.contains(PKG) }
            val put = BrokerClient.exec(
                "settings put secure enabled_accessibility_services ${kept.joinToString(":")}"
            )
            results.put("d1Remove", put.let { jsonOf(it) })
        }
        val disallow = BrokerClient.exec("cmd notification disallow_listener $NOTIF_COMPONENT")
        results.put("d5Disallow", disallow.let { jsonOf(it) })
        val json = JSONObject().put("organ", "D-revert").put("results", results).toString()
        ProbeSink.write(context, "door-revert", json)
        return json
    }

    /**
     * The D6 gesture compiler's law (AOSP limits, from the house
     * record): at most 20 strokes, at most 60 s total including
     * lead-in, non-negative bounds, positive durations. Validation
     * happens BEFORE dispatch; dispatch acceptance is never treated
     * as execution (the service's GestureResultCallback decides).
     */
    object GestureCompiler {
        const val MAX_STROKES = 20
        const val MAX_TOTAL_MS = 60_000L

        fun validate(strokes: Int, totalMs: Long): String? = when {
            strokes < 1 -> "no strokes"
            strokes > MAX_STROKES -> "too many strokes: $strokes > $MAX_STROKES"
            totalMs <= 0 -> "non-positive duration"
            totalMs > MAX_TOTAL_MS -> "too long: $totalMs > $MAX_TOTAL_MS"
            else -> null
        }
    }
}
