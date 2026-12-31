package com.zachery.omnidevient.sense

import android.content.Context
import android.content.Intent
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.chains.Chains
import com.zachery.omnidevient.commands.Catalog
import java.io.File

/**
 * SENSE RADIAL — the intents library + the full device coding
 * library (Zachary's order, 2026-12-02). A SURFACE over the
 * existing organs, not a reimplementation: catalogue commands are
 * Catalog.COMMANDS themselves, chains are Chains.CATALOG itself,
 * shell snippets run through the broker rung (BrokerLane), code
 * snippets open in Omni's own editor (the F4 scratch file), and
 * intents fire through SystemManager's verified fire path or an
 * explicit component intent with editable extras.
 *
 * Every entry is bound to a real function. An entry whose rung is
 * missing reports that honestly when fired — nothing is faked.
 */
object SenseCatalog {

    // ---------------- intents library ----------------

    data class IntentEntry(
        val id: String,
        val name: String,
        val kind: String,            // ACTION | DEEP_LINK | OMNI
        val action: String = "",
        val data: String = "",
        val component: String = "",  // pkg/class for OMNI entries
        val extras: Map<String, String> = emptyMap(),
        val detail: String = ""
    )

    val INTENTS: List<IntentEntry> = listOf(
        IntentEntry("sys-settings", "Android Settings", "ACTION",
            action = "android.settings.SETTINGS", detail = "The system Settings home."),
        IntentEntry("wifi-settings", "Wi-Fi settings", "ACTION",
            action = "android.settings.WIFI_SETTINGS", detail = "Wi-Fi network list."),
        IntentEntry("bt-settings", "Bluetooth settings", "ACTION",
            action = "android.settings.BLUETOOTH_SETTINGS", detail = "Bluetooth pairing and devices."),
        IntentEntry("app-settings", "App info — Omnidevient", "ACTION",
            action = "android.settings.APPLICATION_DETAILS_SETTINGS",
            data = "package:com.zachery.omnidevient", detail = "Omni's own app-info page."),
        IntentEntry("a11y-settings", "Accessibility settings", "ACTION",
            action = "android.settings.ACCESSIBILITY_SETTINGS", detail = "Where Omni's service is enabled."),
        IntentEntry("dev-settings", "Developer options", "ACTION",
            action = "android.settings.APPLICATION_DEVELOPMENT_SETTINGS", detail = "Developer options page."),
        IntentEntry("battery-settings", "Battery settings", "ACTION",
            action = "android.settings.BATTERY_SAVER_SETTINGS", detail = "Battery saver and usage."),
        IntentEntry("display-settings", "Display settings", "ACTION",
            action = "android.settings.DISPLAY_SETTINGS", detail = "Brightness, timeout, font."),
        IntentEntry("sound-settings", "Sound settings", "ACTION",
            action = "android.settings.SOUND_SETTINGS", detail = "Volumes and tones."),
        IntentEntry("storage-settings", "Storage settings", "ACTION",
            action = "android.settings.INTERNAL_STORAGE_SETTINGS", detail = "Internal storage breakdown."),
        IntentEntry("dial", "Dial a number", "DEEP_LINK",
            action = Intent.ACTION_DIAL, data = "tel:5550100",
            extras = mapOf(), detail = "Opens the dialer pre-filled; nothing is called until he taps call."),
        IntentEntry("web-search", "Web search", "DEEP_LINK",
            action = "android.intent.action.WEB_SEARCH",
            extras = mapOf("query" to "weather Ohatchee Alabama"),
            detail = "ACTION_WEB_SEARCH with an editable query extra."),
        IntentEntry("maps", "Maps — Ohatchee", "DEEP_LINK",
            action = Intent.ACTION_VIEW, data = "geo:33.788,-86.263?q=Ohatchee,+AL",
            detail = "Geo deep link; the query extra is editable before firing."),
        IntentEntry("omni-talk", "Omni — Talk face", "OMNI",
            component = "com.zachery.omnidevient/com.zachery.omnidevient.face.MainActivity",
            detail = "Omni's own conversation face."),
        IntentEntry("omni-editor", "Omni — code editor", "OMNI",
            component = "com.zachery.omnidevient/com.zachery.omnidevient.editor.EditorActivity",
            detail = "The F4 Sora editor."),
        IntentEntry("omni-console", "Omni — console", "OMNI",
            component = "com.zachery.omnidevient/com.zachery.omnidevient.console.ConsoleActivity",
            detail = "The F5 console behind its gate."),
        IntentEntry("omni-call", "Omni — voice call", "OMNI",
            component = "com.zachery.omnidevient/com.zachery.omnidevient.call.CallActivity",
            detail = "Omni's live voice-call face.")
    )

    fun searchIntents(q: String): List<IntentEntry> {
        val needle = q.lowercase().trim()
        if (needle.isEmpty()) return INTENTS
        return INTENTS.filter {
            it.name.lowercase().contains(needle) || it.action.lowercase().contains(needle) ||
                it.kind.lowercase().contains(needle) || it.detail.lowercase().contains(needle)
        }
    }

    // ---------------- code library ----------------

    data class CodeEntry(
        val id: String,
        val name: String,
        val kind: String,   // COMMAND | SNIPPET | CHAIN | BUILD | SKILL
        val lang: String,   // shell | kotlin | python | chain | card
        val body: String,
        val detail: String,
        val approval: Boolean = false,
        val category: String = "Commands"  // sheet filter bucket
    )

    /** Sheet filter buckets, in display order (2026-12-13 skills wave). */
    val CATEGORIES = listOf(
        "All", "Security", "Gamedev", "House/Ops",
        "Chains", "Commands", "ADB/rish", "Build", "Snippets"
    )

    /**
     * The house skills, on-device (Zachary's order 2026-12-13:
     * "edit the code resource with new skills"). One entry per
     * custom skill, distilled into assets/skills.json by
     * tools/gen_skill_library.py — name + plain summary + detail;
     * skill bodies never ship in the APK. A skill that implies a
     * harmless read-only command carries it as payload and runs on
     * tap; every other skill opens as a readable card. The next
     * skills wave is a data edit (re-run the generator), not code.
     */
    @Volatile private var skillCache: List<CodeEntry>? = null

    fun skillEntries(context: Context): List<CodeEntry> {
        skillCache?.let { return it }
        val out = mutableListOf<CodeEntry>()
        try {
            val raw = context.assets.open("skills.json").bufferedReader().readText()
            val arr = org.json.JSONObject(raw).optJSONArray("entries")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    val e = arr.optJSONObject(i) ?: continue
                    val payload = e.optString("payload")
                    out.add(CodeEntry(
                        id = e.optString("id"),
                        name = e.optString("name"),
                        kind = "SKILL",
                        lang = if (payload.isNotEmpty()) "shell" else "card",
                        body = payload,
                        detail = e.optString("summary") + "\n\n" + e.optString("detail") +
                            "\n\nHouse skill: " + e.optString("source") +
                            " — ask Merlin to run this skill for the full playbook." +
                            if (payload.isNotEmpty())
                                "\nTap runs this read-only check: $payload" else "",
                        category = e.optString("category", "House/Ops")
                    ))
                }
            }
        } catch (ex: Exception) {
            // Honest empty: the probe reports the count, nothing faked.
        }
        skillCache = out
        return out
    }

    private fun shOk(cmd: String): String {
        val r = BrokerLane.exec(cmd)
        return if (r.ok) r.stdout.trim().ifEmpty { "(no output, exit 0)" }
        else "FAILED exit=${r.exitCode}: ${(r.stderr + r.stdout).trim().take(400)}"
    }

    /** The live catalogue: Catalog commands + 100 chains + shell/CLI
     *  command sets + code snippets + build commands. */
    fun codeLibrary(context: Context): List<CodeEntry> {
        val out = mutableListOf<CodeEntry>()
        for (c in Catalog.COMMANDS) {
            out.add(CodeEntry("cmd:${c.id}", c.name, "COMMAND", "shell",
                c.details, "Catalogue command — rung: ${c.rung}; readback: ${c.readback}",
                category = "Commands"))
        }
        for (ch in Chains.CATALOG) {
            out.add(CodeEntry("chain:${ch.id}", ch.name, "CHAIN", "chain",
                ch.id, "Chain — family ${ch.family}, trigger ${Chains.triggerLabel(context, ch)}" +
                    if (ch.approval) " — APPROVAL class (ask-first)" else "",
                approval = ch.approval, category = "Chains"))
        }
        out.addAll(listOf(
            CodeEntry("sh:wm-size", "Display size (wm size)", "COMMAND", "shell",
                "wm size", "ADB/rish command set — reads the display size from the shell rung.", category = "ADB/rish"),
            CodeEntry("sh:wm-density", "Display density (wm density)", "COMMAND", "shell",
                "wm density", "ADB/rish command set — reads the display density.", category = "ADB/rish"),
            CodeEntry("sh:uptime", "Uptime + load", "COMMAND", "shell",
                "uptime", "Shell — how long the phone has been up and its load.", category = "ADB/rish"),
            CodeEntry("sh:meminfo", "Memory summary", "COMMAND", "shell",
                "cat /proc/meminfo | head -5", "Shell — MemTotal/MemFree/MemAvailable.", category = "ADB/rish"),
            CodeEntry("sh:packages", "Count installed packages", "COMMAND", "shell",
                "pm list packages | wc -l", "ADB/rish command set — package count readback.", category = "ADB/rish"),
            CodeEntry("sh:props", "Device model + Android version", "COMMAND", "shell",
                "getprop ro.product.model; getprop ro.build.version.release", "ADB/rish command set.", category = "ADB/rish"),
            CodeEntry("snip:kotlin-readback", "Kotlin — settings readback pattern", "SNIPPET", "kotlin",
                "// apply -> readback -> verify (the house law)\n" +
                    "val before = SystemManager.getSetting(\"system\", \"screen_off_timeout\")\n" +
                    "val put = SystemManager.setSetting(\"system\", \"screen_off_timeout\", \"600000\")\n" +
                    "val after = SystemManager.getSetting(\"system\", \"screen_off_timeout\")\n" +
                    "check(after == \"600000\") { \"readback mismatch: \$before -> \$after\" }",
                "Opens in Omni's editor (F4 scratch file).", category = "Snippets"),
            CodeEntry("snip:python-hello", "Python — hello from Termux", "SNIPPET", "python",
                "print('hello from the Sense script runner')",
                "Runs through the Termux python3 lane; output + exit code shown live.", category = "Snippets"),
            CodeEntry("snip:shell-loop", "Shell — count probe files", "SNIPPET", "shell",
                "ls /storage/emulated/0/Android/data/com.zachery.omnidevient/files/probe/ | wc -l",
                "Runs on the broker rung; output + exit code shown.", category = "Snippets"),
            CodeEntry("build:omni", "Build Omnidevient (phone)", "BUILD", "shell",
                "cd ~/omnidevient-src && VERSION_CODE=291 VERSION_NAME=2.9.1 ./build-phone.sh",
                "The house build: aapt2 -> kotlinc -> d8 -> zip (STORED gates) -> sign -> gates. " +
                    "Runs in Termux; long — the console sheet shows live output.", approval = true, category = "Build")
        ))
        out.addAll(skillEntries(context))
        return out
    }

    fun searchCode(context: Context, q: String): List<CodeEntry> {
        val needle = q.lowercase().trim()
        val all = codeLibrary(context)
        if (needle.isEmpty()) return all
        return all.filter {
            it.name.lowercase().contains(needle) || it.body.lowercase().contains(needle) ||
                it.kind.lowercase().contains(needle) || it.detail.lowercase().contains(needle) ||
                it.category.lowercase().contains(needle)
        }
    }

    /** Run a code-library entry for real. Returns (ok, output). */
    fun runCode(context: Context, e: CodeEntry, approved: Boolean): Pair<Boolean, String> {
        if (e.kind == "SKILL") {
            // Knowledge card: the tap opens the card — never dead.
            // Payload skill: card first, then its read-only check
            // runs on the broker rung and reports honestly (broker
            // down = the card still shows, the check says why).
            if (e.body.isEmpty()) return true to "${e.name} — ${e.category} skill\n\n${e.detail}"
            val out = shOk(e.body)
            return (!out.startsWith("FAILED")) to
                "${e.name} — ${e.category} skill\n\n${e.detail}\n\nCheck: ${e.body}\n$out"
        }
        if (e.approval && !approved) {
            return false to "ASK FIRST: '${e.name}' is approval class — it runs only with his explicit confirm. Nothing was changed."
        }
        return when {
            e.id.startsWith("cmd:") -> {
                val cmd = Catalog.COMMANDS.firstOrNull { "cmd:${it.id}" == e.id }
                    ?: return false to "FAILED: catalogue entry ${e.id} no longer exists"
                val out = try { cmd.run(context) } catch (ex: Exception) { "FAILED: ${ex.message}" }
                (!out.startsWith("FAILED")) to out
            }
            e.id.startsWith("chain:") -> {
                val id = e.id.removePrefix("chain:")
                val r = Chains.runChain(context, id, emptyMap(), "SENSE", approved)
                (r.status == "OK") to "${r.status}: ${r.summary}"
            }
            e.kind == "SNIPPET" && e.lang == "python" ->
                SenseActions.runScriptBody(context, "python", e.body)
            e.kind == "SNIPPET" && e.lang == "kotlin" ->
                openInEditor(context, e.body)
            else -> { // shell command / build via the broker rung or Termux
                if (e.kind == "BUILD") SenseActions.runScriptBody(context, "termux", e.body)
                else { val out = shOk(e.body); (!out.startsWith("FAILED")) to out }
            }
        }
    }

    /** Open a snippet in Omni's editor: it lands in the F4 scratch
     *  file (same app, writable) and the editor is launched on it. */
    fun openInEditor(context: Context, text: String): Pair<Boolean, String> = try {
        val dir = File(context.filesDir, "scratch").apply { mkdirs() }
        val f = File(dir, "Main.kt")
        f.writeText(text)
        val readback = f.readText().length
        val intent = Intent().setClassName(
            "com.zachery.omnidevient",
            "com.zachery.omnidevient.editor.EditorActivity"
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true to "opened in the editor — scratch file readback $readback chars"
    } catch (e: Exception) {
        false to "FAILED: editor open: ${e.message}"
    }

    /**
     * CODELIB probe (2026-12-13 skills wave) — on-device proof the
     * library edit landed: total + per-category counts, a search
     * hit on a new skill, one knowledge card opens, one command
     * entry fires harmlessly. The command fire uses the in-process
     * catalogue hub-link read (no broker dependency — the broker
     * binder is down awaiting his pairing code, and this build
     * does not depend on it). Verdicts land in probe/codelib.json
     * via ProbeSink; nothing here touches his screen.
     */
    fun runLibraryProbe(context: Context): String {
        val steps = org.json.JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(org.json.JSONObject().put("step", name).put("ok", ok)
                .put("detail", detail.take(500)))
        }
        val all = codeLibrary(context)
        val byCat = all.groupingBy { it.category }.eachCount()
        val skills = all.count { it.kind == "SKILL" }
        step("libraryCounts", all.size >= 300 && skills >= 180,
            "total=${all.size} skills=$skills byCategory=$byCat")
        val hit = searchCode(context, "audio design")
            .firstOrNull { it.kind == "SKILL" }
        step("skillSearchHit", hit != null,
            if (hit != null) "search 'audio design' -> ${hit.id} (${hit.category})"
            else "search 'audio design' found no skill entry")
        val card = all.firstOrNull { it.kind == "SKILL" && it.body.isEmpty() }
        val (cardOk, cardOut) = if (card != null) runCode(context, card, false)
            else false to "no knowledge-card skill entry"
        step("knowledgeCardOpens", cardOk && cardOut.length > 80,
            "'${card?.name}': ${cardOut.take(220)}")
        val cmd = all.firstOrNull { it.id == "cmd:link" }
        val (cmdOk, cmdOut) = if (cmd != null) runCode(context, cmd, false)
            else false to "cmd:link missing"
        step("commandEntryFires", cmdOk, "'${cmd?.name}': ${cmdOut.take(220)}")
        val payloads = all.count { it.kind == "SKILL" && it.body.isNotEmpty() }
        step("skillPayloads", payloads >= 10,
            "$payloads skills carry a read-only on-device check; brokerAttached=" +
                com.zachery.omnidevient.broker.BrokerLane.isFitted() +
                " (payload checks report honestly while the broker is down)")
        val allOk = (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") }
        val json = org.json.JSONObject().put("organ", "CODE_LIBRARY")
            .put("steps", steps).put("allOk", allOk).toString()
        com.zachery.omnidevient.probe.ProbeSink.write(context, "codelib", json)
        return json
    }
}
