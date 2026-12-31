package com.zachery.omnidevient.commands

import android.content.Context
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.system.SystemManager

/**
 * THE COMMAND CATALOGUE (Zachary's order, 2026-11-30): every command
 * carries its DETAILS — what it does, which authority rung it needs,
 * and what readback verifies it — and actually executes, through
 * the broker/shell lane (uid 2000), Android CLI surfaces, intents,
 * or Termux RUN_COMMAND. The house law applies to every execution:
 * apply → readback → verify; the result shown is the readback, and
 * a failure reports the tool's own words, never silence.
 *
 * Studied from: src/system/SystemManager.kt (the verified manager
 * surface), src/console/Console.kt (the F5 registry shape),
 * src/editor/TermuxBridge.kt (RUN_COMMAND contract),
 * src/hub/HubClient.kt + src/core/State.kt (link state).
 */
object Catalog {

    data class Cmd(
        val id: String,
        val name: String,
        val details: String,
        val rung: String,
        val readback: String,
        val run: (Context) -> String
    )

    private fun sh(cmd: String): String {
        val r = BrokerLane.exec(cmd)
        return if (r.ok) r.stdout.trim().ifEmpty { "(no output, exit 0)" }
        else "FAILED exit=${r.exitCode}: ${(r.stderr + r.stdout).trim().take(300)}"
    }

    val COMMANDS: List<Cmd> = listOf(
        Cmd(
            "battery", "Device battery",
            "Reads the battery service: level, charging state, health.",
            "Broker shell (uid 2000)", "dumpsys battery fields parsed back",
            { sh("dumpsys battery | grep -E 'level|status|health|AC powered|USB powered' | head -8") }
        ),
        Cmd(
            "storage", "Storage on /data",
            "Shows free/used space on the data partition.",
            "Broker shell (uid 2000)", "df output line for /data",
            { sh("df -h /data | tail -1") }
        ),
        Cmd(
            "foreground", "Foreground app",
            "Names the app and activity currently resumed on the display.",
            "Broker shell (uid 2000)", "topResumedActivity from dumpsys activity",
            { SystemManager.topActivity().ifEmpty { "FAILED: no resumed activity read back" } }
        ),
        Cmd(
            "timeout", "Screen timeout (read)",
            "Reads the system screen-off timeout in milliseconds.",
            "Broker shell (uid 2000)", "settings get settled readback",
            { val v = SystemManager.getSetting("system", "screen_off_timeout"); "screen_off_timeout=$v ms" }
        ),
        Cmd(
            "wifi", "Wi-Fi state",
            "Reads whether Wi-Fi is on, from global settings.",
            "Broker shell (uid 2000)", "settings get global wifi_on",
            { val v = SystemManager.getSetting("global", "wifi_on"); "wifi_on=$v (1=on, 0=off)" }
        ),
        Cmd(
            "apps", "Count my apps",
            "Counts the user apps the system manager can see and manage.",
            "App API (PackageManager)", "listApps size from the live package list",
            { ctx -> "user apps visible: ${SystemManager.listApps(ctx, includeSystem = false).size}" }
        ),
        Cmd(
            "link", "Hub link state",
            "Reports the being's own link state, in the face's plain words.",
            "In-app state (BeingState)", "BeingState.link + last result string",
            { "link=${BeingState.link}; last: ${BeingState.lastBeatResult}" }
        ),
        Cmd(
            "outbox", "Event outbox tail",
            "Counts the senses' event record and shows its newest lines.",
            "In-app store (EventOutbox)", "events.jsonl line count + tail read",
            { ctx ->
                val tail = EventOutbox.tail(ctx, 3).joinToString("\n") { it.take(140) }
                "events recorded (capped file): ${EventOutbox.count(ctx)}\n$tail"
            }
        ),
        Cmd(
            "settings-intent", "Open Android Settings (intent)",
            "Fires the Settings action as an intent and verifies the foreground moved there.",
            "Intent / CLI-API route", "resumed-activity readback after firing",
            { ctx ->
                val r = SystemManager.fireAction(ctx, "android.settings.SETTINGS")
                "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
            }
        ),
        Cmd(
            "termux-echo", "Termux says hello (RUN_COMMAND)",
            "Runs a one-line echo inside Termux through the RUN_COMMAND bridge and reads its result file back.",
            "Termux RUN_COMMAND (app API)", "TermuxBridge result file (exit code + stdout)",
            { ctx ->
                val bridge = com.zachery.omnidevient.editor.TermuxBridge
                bridge.clearResult(ctx)
                val dispatch = bridge.run(
                    ctx, "/data/data/com.termux/files/usr/bin/echo",
                    arrayOf("omnidevient-catalogue-ok"),
                    "/data/data/com.termux/files/home",
                    "Omnidevient catalogue: Termux echo"
                )
                val res = bridge.awaitResult(ctx, 20_000)
                if (res == null) "FAILED: Termux sent no result back within 20 s (dispatch: $dispatch)"
                else "Termux result received: ${res.toString().take(280)}"
            }
        )
    )
}
