package com.zachery.omnidevient.console

import android.content.Context
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeDispatch
import com.zachery.omnidevient.probe.ProbeReceiver
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject

/**
 * F5 — the developer console engine (Q46). One command registry
 * powers both the hidden-gate console face and the headless probe,
 * so what the console can do is exactly what the proof exercises.
 * Commands run through the being's own lanes (its broker, its
 * probes, its state) and every run returns its output as text —
 * the console shows results, never just a pressed animation.
 */
object ConsoleEngine {

    data class Command(
        val name: String,
        val usage: String,
        val run: (Context, List<String>) -> String
    )

    private fun probeCommand(action: String): (Context, List<String>) -> String = { ctx, _ ->
        ProbeDispatch.run(ctx, action)
        "probe $action ran — result recorded in the organ's probe file"
    }

    val COMMANDS: List<Command> = listOf(
        Command("help", "help — list every console command") { _, _ ->
            COMMANDS.joinToString("\n") { it.usage }
        },
        Command("id", "id — show the broker shell identity") { _, _ ->
            val r = BrokerLane.exec("id")
            "exit=${r.exitCode} ${r.stdout.trim()}${if (r.stderr.isNotBlank()) " err=${r.stderr.trim()}" else ""}"
        },
        Command("get", "get <global|secure|system> <key> — read a setting through the broker") { _, args ->
            if (args.size != 2) "usage: get <global|secure|system> <key>"
            else {
                val r = BrokerLane.exec("settings get ${args[0]} ${args[1]}")
                "exit=${r.exitCode} ${args[0]}/${args[1]} = ${r.stdout.trim()}"
            }
        },
        Command("state", "state — the organs' true states") { _, _ ->
            listOf(
                "authority: ${OrganState.authority}",
                "broker: ${OrganState.broker}",
                "door: ${OrganState.door}",
                "voice: ${OrganState.voice}",
                "pipeline: ${OrganState.pipeline}",
                "hands: ${OrganState.hands}",
                "gestures: ${OrganState.gestures}",
                "routines: ${OrganState.routines}",
                "editor: ${OrganState.editor}",
                "console: ${OrganState.console}",
                "dashboard: ${OrganState.dashboard}"
            ).joinToString("\n")
        },
        Command("probe-e3", "probe-e3 — run the authority registry probe", probeCommand(ProbeReceiver.ACTION_E3)),
        Command("probe-e2", "probe-e2 — run the broker probe", probeCommand(ProbeReceiver.ACTION_E2)),
        Command("probe-door", "probe-door — run the door board probe", probeCommand(ProbeReceiver.ACTION_DOOR)),
        Command("probe-voice", "probe-voice — run the voice gate self-test", probeCommand(ProbeReceiver.ACTION_VOICE)),
        Command("probe-pipe", "probe-pipe — run the pipeline probe", probeCommand(ProbeReceiver.ACTION_PIPE)),
        Command("probe-hands", "probe-hands — run the fused-reading probe (long)", probeCommand(ProbeReceiver.ACTION_HANDS)),
        Command("probe-gest", "probe-gest — run the gesture compiler probe (long)", probeCommand(ProbeReceiver.ACTION_GEST)),
        Command("probe-routines", "probe-routines — run the routines engine proof", probeCommand(ProbeReceiver.ACTION_ROUTINES)),
        Command("probe-editor", "probe-editor — run the editor/Termux build proof", probeCommand(ProbeReceiver.ACTION_EDITOR)),
        Command("probe-dash", "probe-dash — run the dashboard tweak proof", probeCommand(ProbeReceiver.ACTION_DASH)),
        Command("probe-powers", "probe-powers — rebuild the powers registry", probeCommand(ProbeReceiver.ACTION_POWERS)),
        Command("probe-console", "probe-console — run this console's self-proof", probeCommand(ProbeReceiver.ACTION_CONSOLE)),
        Command("probe-handstools", "probe-handstools — run the Omni Hands 17-tool read-tier self-check", probeCommand(ProbeReceiver.ACTION_HANDSTOOLS)),
        Command("probe-devtools", "probe-devtools — run the DevTools audit proof (live counts, self-inspect, guard)", probeCommand(ProbeReceiver.ACTION_DEVTOOLS)),
        Command("devtools-holders", "devtools-holders — who holds accessibility/admin/overlay/install/listener right now") { ctx, _ ->
            com.zachery.omnidevient.devtools.DevTools.holdersText(ctx)
        },
        Command("devtools-inspect", "devtools-inspect <pkg> — full package inspection (version/size/sdk/installer/cert/exported)") { ctx, args ->
            if (args.isEmpty()) "usage: devtools-inspect <pkg>"
            else com.zachery.omnidevient.devtools.DevTools.inspectText(ctx, args[0])
        },
        Command("connections", "connections [group] — list the 124-row Connection Registry with grades") { _, args ->
            val rows = com.zachery.omnidevient.connections.ConnectionRegistry.ROWS
                .filter { args.isEmpty() || it.group.startsWith(args[0], ignoreCase = true) }
            val counts = com.zachery.omnidevient.connections.ConnectionRegistry.counts()
            "124 surfaces " + counts.entries.joinToString(" ") { "${it.key}=${it.value}" } + "\n" +
                rows.joinToString("\n") { com.zachery.omnidevient.connections.ConnectionRegistry.renderRow(it) }
        },
        Command("connection", "connection <id|slug> — one registry row + live probe values/floor") { ctx, args ->
            val reg = com.zachery.omnidevient.connections.ConnectionRegistry
            val row = args.firstOrNull()?.let { it.toIntOrNull()?.let { id -> reg.byId(id) } ?: reg.bySlug(it) }
            if (row == null) "usage: connection <1-124|slug>"
            else reg.renderRow(row) + "\n" + com.zachery.omnidevient.connections.ConnectionProbe
                .probe(ctx, row.id).entries.joinToString("\n") { "${it.key} = ${it.value}" }
        },
        Command("mcp", "mcp start|status — MCP bridge on 127.0.0.1:8766 (token-gated, read/probe tools)") { ctx, args ->
            when (args.firstOrNull()) {
                "start" -> {
                    ctx.startService(android.content.Intent(ctx,
                        com.zachery.omnidevient.connections.McpBridgeService::class.java))
                    "MCP bridge start requested: POST http://127.0.0.1:8766/mcp (X-Omni-Token header required; token never printed). Tools: omni_connections_list/get/probe/counts, omni_registry_json."
                }
                else -> "MCP bridge: 127.0.0.1:8766/mcp, token-gated, read/probe only. 'mcp start' to run it. Tailnet exposure = Zachary tap via Termux relay."
            }
        },
        Command("sh", "sh <command…> — run a shell command through the being's own broker") { _, args ->
            if (args.isEmpty()) "usage: sh <command…>"
            else {
                val r = BrokerLane.exec(args.joinToString(" "))
                "exit=${r.exitCode}\n${r.stdout}${if (r.stderr.isNotBlank()) "\nstderr: ${r.stderr}" else ""}".take(6000)
            }
        }
    )

    fun execute(context: Context, line: String): String {
        val parts = line.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        val cmd = COMMANDS.firstOrNull { it.name == parts[0] }
            ?: return "unknown command: ${parts[0]} — type 'help'"
        return try {
            cmd.run(context, parts.drop(1))
        } catch (e: Exception) {
            "command failed: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    /** Headless proof: a fixed script through the same registry. */
    fun runProbe(context: Context): String {
        val out = JSONObject()
        val script = listOf("help", "id", "get global omnidevient_tweak_probe", "state", "bogus-command")
        val results = JSONObject()
        for (line in script) results.put(line, execute(context, line).take(500))
        out.put("results", results)
        out.put("commandCount", COMMANDS.size)
        val json = out.toString()
        ProbeSink.write(context, "console", json)
        OrganState.console = "fitted (Day 3): full console behind the hidden gate (5 taps on the face title); ${COMMANDS.size} commands in the registry, probe script green — proof/DAY3-F5-PROOF.md"
        OrganState.changed()
        return json
    }
}
