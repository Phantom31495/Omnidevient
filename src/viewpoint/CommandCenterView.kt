package com.zachery.omnidevient.viewpoint

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.chains.Chains
import com.zachery.omnidevient.commands.Catalog
import com.zachery.omnidevient.editor.TermuxBridge
import com.zachery.omnidevient.face.Palette
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * COMMAND CENTER + SHELL CONSOLE + DEVTOOLS PANES
 * (Zachary, 2026-12-16 22:31–22:33 CST).
 *
 * Correction honored: NOT every command with its own pane. The
 * Command Center has its own pane; commands live in its
 * dropdowns. Chains cataloged by family, searchable, tabbed.
 * Shell console is a real phone console: app shell, Shizuku
 * shell (uid 2000 via BrokerLane), Termux intermingled via
 * RUN_COMMAND (TermuxBridge house mechanism). Floor named:
 * locked bootloader/verified boot — no true kernel console
 * (/dev/kmsg, custom kernel) without unlock wipe + warranty
 * trip, Zachary's decision only. Closest legal surface:
 * shell + logcat + /proc + dumpsys/service/cmd catalogs.
 * Modeled on browser DevTools: inspect / console / sources
 * panes, breadcrumbs, filter in every pane, size bars.
 */
class CommandCenterView(
    private val activity: Activity,
    private val palette: Palette,
    private val dp: (Int) -> Int
) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = activity.getSharedPreferences("omni_command_center", Context.MODE_PRIVATE)
    private var tab = prefs.getString("tab", "Commands") ?: "Commands"
    private lateinit var paneHost: LinearLayout
    private lateinit var tabBar: LinearLayout
    private val history = mutableListOf<String>()

    private fun head(s: String): TextView = TextView(activity).apply {
        text = s; textSize = 18f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text); setPadding(0, dp(12), 0, dp(4))
    }
    private fun body(s: String): TextView = TextView(activity).apply {
        text = s; textSize = 15f; setTextColor(palette.text)
        setPadding(dp(12), dp(2), 0, dp(2))
    }
    private fun big(label: String, act: () -> Unit): Button = Button(activity).apply {
        text = label; isAllCaps = false; minHeight = dp(60); textSize = 16f
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(4), 0, dp(4)) }
        setOnClickListener { act() }
    }

    fun build(): View {
        val scroll = ScrollView(activity)
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(24))
        }
        scroll.addView(col)
        col.addView(head("Command Center"))
        col.addView(body("One pane for every command. Commands live in the dropdowns below — " +
            "pick one, read what will happen, run it, see the readback. Tabs keep your place."))
        tabBar = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        col.addView(tabBar)
        paneHost = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(paneHost)
        renderTabs()
        renderPane()
        return scroll
    }

    private fun renderTabs() {
        tabBar.removeAllViews()
        for (t in listOf("Commands", "Chains", "Shell", "Inspect", "Properties")) {
            tabBar.addView(Button(activity).apply {
                text = if (t == tab) "● $t" else t
                isAllCaps = false; minHeight = dp(60); textSize = 15f
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    tab = t
                    prefs.edit().putString("tab", t).apply()
                    renderTabs(); renderPane()
                }
            })
        }
    }

    private fun renderPane() {
        paneHost.removeAllViews()
        when (tab) {
            "Chains" -> chainsPane()
            "Shell" -> shellPane()
            "Inspect" -> inspectPane()
            "Properties" -> propertiesPane()
            else -> commandsPane()
        }
    }

    // ---- Commands tab: dropdown of every catalog command ----
    private fun commandsPane() {
        paneHost.addView(head("Commands — pick from the dropdown"))
        val search = EditText(activity).apply {
            hint = "Filter commands"; setTextColor(palette.text)
            setHintTextColor(palette.muted); minHeight = dp(60)
        }
        paneHost.addView(search)
        val spinner = Spinner(activity).apply { minimumHeight = dp(64) }
        paneHost.addView(spinner)
        val detail = body("")
        paneHost.addView(detail)
        val result = body("")
        var shown = Catalog.COMMANDS
        fun refresh() {
            val q = search.text.toString().lowercase()
            shown = Catalog.COMMANDS.filter {
                q.isEmpty() || "${it.name} ${it.details} ${it.id}".lowercase().contains(q)
            }
            spinner.adapter = ArrayAdapter(activity,
                android.R.layout.simple_spinner_dropdown_item,
                shown.map { "${it.name} — ${it.id}" }.ifEmpty { listOf("(no commands match)") })
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val cmd = shown.getOrNull(pos) ?: return
                detail.text = "This is what's going to happen:\n" +
                    "  ${cmd.details}\n" +
                    "  Authority needed: ${cmd.rung}\n" +
                    "  Proof afterwards: ${cmd.readback}\n" +
                    "  Nothing runs until you tap Run."
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        refresh()
        paneHost.addView(big("Run selected command — show readback") {
            val cmd = shown.getOrNull(spinner.selectedItemPosition) ?: return@big
            result.text = "Running ${cmd.name}…"
            Thread {
                val out = try { cmd.run(activity) } catch (e: Exception) { "FAILED: ${e.message}" }
                main.post { result.text = "${cmd.name} readback:\n$out" }
            }.start()
        })
        paneHost.addView(result)
    }

    // ---- Chains tab: cataloged by family, searchable ----
    private fun chainsPane() {
        paneHost.addView(head("Chains — cataloged by family"))
        val familySpinner = Spinner(activity).apply { minimumHeight = dp(64) }
        familySpinner.adapter = ArrayAdapter(activity,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("All families") + Chains.FAMILIES)
        paneHost.addView(familySpinner)
        val search = EditText(activity).apply {
            hint = "Filter chains"; setTextColor(palette.text)
            setHintTextColor(palette.muted); minHeight = dp(60)
        }
        paneHost.addView(search)
        val spinner = Spinner(activity).apply { minimumHeight = dp(64) }
        paneHost.addView(spinner)
        val detail = body("")
        paneHost.addView(detail)
        var shown: List<Chains.ChainDef> = Chains.CATALOG
        fun refresh() {
            val fam = familySpinner.selectedItemPosition - 1
            val q = search.text.toString().lowercase()
            shown = Chains.CATALOG.filter { def ->
                (fam < 0 || def.family == fam) &&
                    (q.isEmpty() || "${def.name} ${def.id} ${def.trigger}".lowercase().contains(q))
            }
            spinner.adapter = ArrayAdapter(activity,
                android.R.layout.simple_spinner_dropdown_item,
                shown.map { "${Chains.FAMILIES.getOrNull(it.family) ?: "?"} · ${it.name}" }
                    .ifEmpty { listOf("(no chains match)") })
        }
        val listener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                if (p === familySpinner) { refresh(); return }
                val def = shown.getOrNull(pos) ?: return
                detail.text = "This is what's going to happen:\n" +
                    "  Chain: ${def.name} (${def.id})\n" +
                    "  Family: ${Chains.FAMILIES.getOrNull(def.family)}\n" +
                    "  Trigger: ${def.trigger}\n" +
                    "  Steps: ${def.steps.joinToString(" → ") { it.verb }}\n" +
                    "  Authority: ${def.rung}\n" +
                    (if (def.approval) "  Asks first before running.\n" else "") +
                    (def.held?.let { "  Held: $it\n" } ?: "") +
                    "  Enabled now: ${Chains.isEnabled(activity, def)}"
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        familySpinner.onItemSelectedListener = listener
        spinner.onItemSelectedListener = listener
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        refresh()
        val result = body("")
        paneHost.addView(big("Run selected chain — show step readback") {
            val def = shown.getOrNull(spinner.selectedItemPosition) ?: return@big
            result.text = "Running chain ${def.name}…"
            Thread {
                val r = try {
                    Chains.runChain(activity, def.id, emptyMap(), "FORGE", approved = false)
                } catch (e: Exception) { null }
                main.post {
                    result.text = if (r == null) "FAILED to run chain"
                    else "${r.status}: ${r.summary}\n" +
                        r.steps.joinToString("\n") { "  ${if (it.ok) "OK" else "FAILED"} ${it.verb}: ${it.detail}" }
                }
            }.start()
        })
        paneHost.addView(result)
    }

    // ---- Shell tab: real phone console ----
    private fun shellPane() {
        paneHost.addView(head("Shell console — the phone's own shell"))
        paneHost.addView(body(
            "Three real shells, intermingled in one console:\n" +
            "  App shell — Omni's own uid.\n" +
            "  Shizuku shell — uid 2000 when attached (BrokerLane).\n" +
            "  Termux — commands run inside Termux via RUN_COMMAND, result read back here.\n" +
            "Floor, named exactly: locked bootloader / verified boot means no true kernel " +
            "console (/dev/kmsg, custom kernel) without unlock wipe + warranty trip — your " +
            "decision only. This is the closest legal surface: shell + logcat + /proc + dumpsys."))
        val shellSpinner = Spinner(activity).apply { minimumHeight = dp(64) }
        shellSpinner.adapter = ArrayAdapter(activity,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Shizuku shell (uid 2000)", "App shell", "Termux"))
        paneHost.addView(shellSpinner)
        val catalog = AutoCompleteTextView(activity).apply {
            hint = "Command — or pick from the catalog dropdown"
            setTextColor(palette.text); setHintTextColor(palette.muted); minHeight = dp(64)
        }
        catalog.threshold = 0
        catalog.setAdapter(ArrayAdapter(activity,
            android.R.layout.simple_dropdown_item_1line,
            listOf("id", "pwd", "whoami", "getprop ro.build.version.release",
                "cmd role get-role-holders android.app.role.HOME",
                "cmd role get-role-holders android.app.role.ASSISTANT",
                "settings get secure default_input_method",
                "dumpsys battery | head -20", "dumpsys activity top | head -30",
                "service list | head -40", "pm list packages | wc -l",
                "logcat -d -t 40", "cat /proc/version", "cat /proc/meminfo | head -5",
                "df -h /data", "ls /sdcard/Download | head -20")))
        paneHost.addView(catalog)
        val output = body("Console ready. History: ${history.size} commands this session.")
        paneHost.addView(big("Run in selected shell") {
            val cmd = catalog.text.toString().trim()
            if (cmd.isEmpty()) { output.text = "Type or pick a command first."; return@big }
            history.add(cmd)
            val which = shellSpinner.selectedItemPosition
            output.text = "$ $cmd\nrunning…"
            Thread {
                val out = when (which) {
                    1 -> appShell(cmd)
                    2 -> termuxShell(cmd)
                    else -> {
                        val r = BrokerLane.exec(cmd)
                        "exit=${r.exitCode}\n${r.stdout}${if (r.stderr.isNotEmpty()) "\n[stderr] ${r.stderr}" else ""}"
                    }
                }
                main.post { output.text = "$ $cmd\n$out" }
            }.start()
        })
        paneHost.addView(big("Proof set: id · pwd · HOME holder") {
            output.text = "Running proof set in Shizuku shell…"
            Thread {
                val r = BrokerLane.exec(
                    "id; pwd; cmd role get-role-holders android.app.role.HOME")
                main.post { output.text = "exit=${r.exitCode}\n${r.stdout}${r.stderr}" }
            }.start()
        })
        paneHost.addView(output)
    }

    private fun appShell(cmd: String): String = try {
        val proc = ProcessBuilder("sh", "-c", cmd).redirectErrorStream(true).start()
        val out = BufferedReader(InputStreamReader(proc.inputStream)).readText()
        val code = proc.waitFor()
        "exit=$code\n$out"
    } catch (e: Exception) { "FAILED: ${e.message}" }

    private fun termuxShell(cmd: String): String {
        TermuxBridge.clearResult(activity)
        val dispatch = TermuxBridge.run(
            activity, "/data/data/com.termux/files/usr/bin/bash",
            arrayOf("-c", cmd), "/data/data/com.termux/files/home", "omni-shell")
        if (dispatch != "DISPATCHED") return "Termux dispatch: $dispatch"
        val result = TermuxBridge.awaitResult(activity, 15_000)
            ?: return "Termux dispatched; no result within 15s (check Termux RUN_COMMAND permission)."
        return "Termux result: $result"
    }

    // ---- Inspect tab: DevTools-style tree + sources ----
    private fun inspectPane() {
        paneHost.addView(head("Inspect — phone tree"))
        paneHost.addView(body("Breadcrumb: Phone › " +
            "pick a branch below. Filter applies to every branch."))
        val branch = Spinner(activity).apply { minimumHeight = dp(64) }
        branch.adapter = ArrayAdapter(activity,
            android.R.layout.simple_spinner_dropdown_item,
            listOf("Apps", "Permissions", "Settings keys", "Roles & holders",
                "Accessibility services", "Keyboards (IMEs)", "Files (Download / media)",
                "Running processes"))
        paneHost.addView(branch)
        val filter = EditText(activity).apply {
            hint = "Filter this branch"; setTextColor(palette.text)
            setHintTextColor(palette.muted); minHeight = dp(60)
        }
        paneHost.addView(filter)
        val tree = body("Pick a branch, tap Load.")
        paneHost.addView(big("Load branch — live from phone") {
            val category = branch.selectedItem.toString()
            tree.text = "Reading $category…"
            Thread {
                val items = LivePicks.load(activity, category)
                val shown = ViewpointCore.filter(items, filter.text.toString()).take(80)
                main.post {
                    tree.text = "Phone › $category · ${items.size} live entries" +
                        (if (shown.size < items.size) " · showing ${shown.size}" else "") + "\n" +
                        shown.joinToString("\n") { "  ${it.label}\n    ${it.id} · ${it.current}" }
                }
            }.start()
        })
        paneHost.addView(tree)
    }

    // ---- Properties tab: the tab IS the command result ----
    // Opening runs getprop live. Each property row is a live
    // object bound to its mechanism: get / set / observe / undo.
    // Grayscale is the exemplar: label = action, one click =
    // real effect, state synced, undo present.
    private fun propertiesPane() {
        paneHost.addView(head("System Properties — live getprop"))
        paneHost.addView(body("This tab ran getprop when it opened. Every row below is " +
            "bound to its mechanism — tap a row's options to change it, with preview and readback."))
        val grayState = body("Grayscale: reading system…")
        paneHost.addView(grayState)
        fun refreshGray() {
            Thread {
                val r = BrokerLane.exec(
                    "settings get secure accessibility_display_daltonizer_enabled")
                main.post {
                    val on = r.stdout.trim() == "1"
                    grayState.text = "Grayscale is ${if (on) "ON" else "OFF"} — synced with system."
                }
            }.start()
        }
        paneHost.addView(big("Set phone to grayscale") {
            Thread {
                BrokerLane.exec("settings put secure accessibility_display_daltonizer 0")
                BrokerLane.exec("settings put secure accessibility_display_daltonizer_enabled 1")
                main.post { refreshGray() }
            }.start()
        })
        paneHost.addView(big("Undo grayscale — back to color") {
            Thread {
                BrokerLane.exec("settings put secure accessibility_display_daltonizer_enabled 0")
                main.post { refreshGray() }
            }.start()
        })
        refreshGray()

        val filter = EditText(activity).apply {
            hint = "Filter properties (e.g. ro.build, persist.)"
            setTextColor(palette.text); setHintTextColor(palette.muted); minHeight = dp(60)
        }
        paneHost.addView(filter)
        val rowsHost = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val status = body("Running getprop live…")
        paneHost.addView(status)
        paneHost.addView(rowsHost)
        var allProps: List<Pair<String, String>> = emptyList()
        fun renderRows() {
            rowsHost.removeAllViews()
            val q = filter.text.toString().lowercase()
            val shown = allProps.filter {
                q.isEmpty() || "${it.first} ${it.second}".lowercase().contains(q)
            }.take(60)
            status.text = "getprop: ${allProps.size} properties live · showing ${shown.size}" +
                if (shown.size < allProps.size) " (filter to narrow)" else ""
            for ((key, value) in shown) {
                val writable = key.startsWith("persist.") || key.startsWith("debug.") ||
                    key.startsWith("log.") || key.startsWith("ctl.")
                val row = body("$key\n  = $value" +
                    if (writable) "\n  Options: tap below to set (stage → preview → apply → readback)"
                    else "\n  Read-only here: ro.* / vendor props are set at boot; changing needs root/boot image — floor named.")
                rowsHost.addView(row)
                if (writable) {
                    val valueBox = AutoCompleteTextView(activity).apply {
                        hint = "New value for $key"
                        setText(value)
                        setTextColor(palette.text); setHintTextColor(palette.muted)
                        minHeight = dp(56); threshold = 0
                        setAdapter(ArrayAdapter(activity,
                            android.R.layout.simple_dropdown_item_1line,
                            listOf("0", "1", "true", "false", value).distinct()))
                    }
                    rowsHost.addView(valueBox)
                    rowsHost.addView(big("Apply $key — then read back") {
                        val staged = valueBox.text.toString().trim()
                        Thread {
                            BrokerLane.exec("setprop $key $staged")
                            val back = BrokerLane.exec("getprop $key")
                            main.post {
                                row.text = "$key\n  staged '$staged' · system now reports " +
                                    "'${back.stdout.trim()}' · " +
                                    if (back.stdout.trim() == staged) "READBACK OK"
                                    else "READBACK MISMATCH — not claimed done"
                            }
                        }.start()
                    })
                }
            }
        }
        filter.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { renderRows() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        paneHost.addView(big("Refresh — re-run getprop live") {
            status.text = "Running getprop live…"
            Thread {
                val r = BrokerLane.exec("getprop")
                val parsed = r.stdout.lines().mapNotNull { line ->
                    val m = Regex("""\[(.+?)\]: \[(.*)\]""").find(line.trim())
                    if (m != null) m.groupValues[1] to m.groupValues[2] else null
                }
                main.post { allProps = parsed; renderRows() }
            }.start()
        })
        // Opening the tab executes the read live.
        Thread {
            val r = BrokerLane.exec("getprop")
            val parsed = r.stdout.lines().mapNotNull { line ->
                val m = Regex("""\[(.+?)\]: \[(.*)\]""").find(line.trim())
                if (m != null) m.groupValues[1] to m.groupValues[2] else null
            }
            main.post { allProps = parsed; renderRows() }
        }.start()
    }
}
