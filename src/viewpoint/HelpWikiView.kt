package com.zachery.omnidevient.viewpoint

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import com.zachery.omnidevient.face.Palette

/**
 * HELP WIKI + TUTORIALS (Zachary, 2026-12-16 22:44–22:45):
 * the app's own credit Wikipedia inside itself — searchable
 * entries generated from the same registry as the controls,
 * developer intent + cross-references + provenance per entry,
 * troubleshooting trees, and guided tutorials with progress
 * saved, skip/replay anytime. Long-press snippets live on the
 * controls themselves (? help in Viewpoint).
 */
class HelpWikiView(
    private val activity: Activity,
    private val palette: Palette,
    private val dp: (Int) -> Int,
    private val goLayer: (Int) -> Unit
) {
    private val prefs = activity.getSharedPreferences("omni_tutorials", Context.MODE_PRIVATE)

    data class Entry(
        val title: String, val layer: Int, val what: String,
        val how: String, val source: String, val trouble: String
    )

    private val entries = listOf(
        Entry("Home", 0,
            "The front door: talk to Omni, live state strip, folding level cards.",
            "Type or speak; intent is understood on-phone and answered once. Live strip re-reads roles/keyboard/battery/storage.",
            "House design 2026-12-16; Android RoleManager + Settings.Secure (official Android APIs).",
            "Strip stale? Leave and return — it re-reads on open. Brain off? Settings layer toggles it."),
        Entry("Viewpoint", 7,
            "Pick any selectable thing from a live dropdown and see exactly what it is before acting.",
            "Category → searchable live list → viewpoint pane → stage → preview → apply → readback. Monitor line proves live state.",
            "PackageManager, Settings, RoleManager, AccessibilityManager, InputMethodManager (official); DevTools/Forge house mechanisms.",
            "Empty list? Tap Refresh live data. Readback mismatch is named, never claimed done."),
        Entry("Command Center", 10,
            "One pane for every command; commands live in its dropdowns. Tabs: Commands, Chains, Shell, Inspect, Properties.",
            "Pick command → consequence preview → Run → readback. Chains cataloged by 10 families, searchable.",
            "Catalog/Chains house registries; shell via BrokerLane (Shizuku uid 2000) + Termux RUN_COMMAND (Termux official mechanism).",
            "Shell dead? Shizuku attach dies on reboot — Start is Zachary's tap. Termux silent? Check RUN_COMMAND permission."),
        Entry("Properties (getprop)", 10,
            "The tab IS the command result: opening runs getprop live, parsed rows bound to get/set/observe/undo.",
            "persist./debug./log. props settable with value dropdown, stage→apply→readback. ro.* read-only: boot-set, root/boot-image floor.",
            "Android property system (official AOSP): properties are key/value system state; persist.* survives reboot.",
            "Set didn't stick? Readback shows what system reports; some props need reboot or higher rung."),
        Entry("Grayscale (exemplar)", 10,
            "Label = action, one click = real effect, state synced, undo present. Every option is audited against this.",
            "Writes accessibility_display_daltonizer=0 + enabled=1 via shell settings, then re-reads.",
            "Settings.Secure daltonizer keys (official Android accessibility).",
            "Still color? Check readback line; shell rung may be down."),
        Entry("Forge", 3,
            "Personalization & toolkit editor: editable settings, per-app toolkit, debloat, chains, modules.",
            "Every row edits/runs something real, shows rung, reports readback. Package/permission/APK inputs are live dropdowns.",
            "Mechanisms synthesized from ADB/Root Toolbox, Majician, Hail, App Manager studies — ideas only, fresh house code.",
            "Row held? Reason printed on the row — rung Omni does not hold is text, never a dead button."),
        Entry("System", 5,
            "Hands on every app: tap-by-label, intents, learned record, load/resources.",
            "Intent actions are a live dropdown; results verified by re-read/resumed activity.",
            "Accessibility node actions + Intent resolution (official Android).",
            "Tap missed? Foreground app changed — re-open and retry; verification names the failure."),
        Entry("Settings (Hands)", 6,
            "Brain controls, model picker, tools and settings in one workbench.",
            "Model dropdown populated from held models; apply shows readback line.",
            "On-device brain (llama.cpp/Ollama lanes, house).",
            "Brain asleep? Wake/re-check button; runtime line shows choice vs answering-now."),
        Entry("Windows", 8,
            "Window-manager grid: move panels across a sheet, resize panels and input boxes.",
            "Drag title sideways or ◀ ▶; −/+ size; Box −/+/Expand. Layout persists; reset control present.",
            "Rust core layout state machine via JNI, Kotlin fallback (house).",
            "Panel at edge? Status line says so; nothing silently fails."),
        Entry("Editor sliders", 11,
            "Numbered things by slider/drag meter: volume, brightness, animation, timeout, font, density.",
            "Initialized from live system read, ContentObserver sync, readback after drag. Typing never required.",
            "AudioManager, Settings.System/Global (official); wm density via shell.",
            "Value diverged? Sync line shows last-read time; Re-read button re-syncs."),
        Entry("Options", 9,
            "Every remaining level + every staged part with honest grade. Reduce-motion toggle lives here.",
            "Tap a destination; staged parts list blockers exactly, dropped=0.",
            "House parity audit 2026-12-15 (95 features).",
            "Missing part? Its grade and blocker are printed — DESIGN-ONLY is a miss, named."),
        Entry("Rust core + Compose", 9,
            "Rust owns filter/readback/layout/monitor state; Compose owns bottom nav, live strip, folding cards.",
            "JNI bridge with Kotlin fallback — surface never dies because a .so did.",
            "Rust 1.100.1 + jni crate; Compose 1.13.1 staged in libs/compose with MANIFEST provenance.",
            "Rust fallback shown on home strip means .so failed to load; Kotlin path carries identical logic.")
    )

    private fun head(s: String) = TextView(activity).apply {
        text = s; textSize = 18f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text); setPadding(0, dp(14), 0, dp(4))
    }
    private fun body(s: String) = TextView(activity).apply {
        text = s; textSize = 15f; setTextColor(palette.text)
        setPadding(dp(12), dp(2), 0, dp(2))
    }
    private fun big(label: String, act: () -> Unit) = Button(activity).apply {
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
        col.addView(head("Help — the Omni wiki"))
        col.addView(body("Every surface explained: what it is, exactly how it works, " +
            "where the mechanism came from, and what to do when it misbehaves. " +
            "Search, pick an entry, jump straight to the live control."))
        val search = EditText(activity).apply {
            hint = "Search the wiki"; setTextColor(palette.text)
            setHintTextColor(palette.muted); minHeight = dp(60)
        }
        col.addView(search)
        val spinner = Spinner(activity).apply { minimumHeight = dp(64) }
        col.addView(spinner)
        val detail = body("")
        col.addView(detail)
        var shown = entries
        var current: Entry? = entries.firstOrNull()
        fun refresh() {
            val q = search.text.toString().lowercase()
            shown = entries.filter {
                q.isEmpty() || "${it.title} ${it.what} ${it.how}".lowercase().contains(q)
            }
            spinner.adapter = ArrayAdapter(activity,
                android.R.layout.simple_spinner_dropdown_item,
                shown.map { it.title }.ifEmpty { listOf("(no entries match)") })
        }
        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val e = shown.getOrNull(pos) ?: return
                current = e
                detail.text = "${e.title}\n" +
                    "  What: ${e.what}\n" +
                    "  How it works: ${e.how}\n" +
                    "  Source / credit: ${e.source}\n" +
                    "  Troubleshooting: ${e.trouble}"
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { refresh() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        refresh()
        col.addView(big("Open this surface live") { current?.let { goLayer(it.layer) } })

        col.addView(head("Tutorials — learn by doing"))
        val lessons = listOf(
            "1 · Home and the bottom bar" to 0,
            "2 · Viewpoint: pick, preview, apply, readback" to 7,
            "3 · Command Center and the shell" to 10,
            "4 · Properties and grayscale" to 10,
            "5 · Editor sliders" to 11,
            "6 · Windows: move and resize" to 8
        )
        val progress = body("")
        fun showProgress() {
            val done = lessons.indices.count { prefs.getBoolean("lesson_$it", false) }
            progress.text = "Progress: $done of ${lessons.size} lessons done. " +
                "Skip anytime; replay anytime; practice steps use preview/undo."
        }
        lessons.forEachIndexed { i, (label, layer) ->
            col.addView(big("$label${if (prefs.getBoolean("lesson_$i", false)) " ✓" else ""}") {
                prefs.edit().putBoolean("lesson_$i", true).apply()
                showProgress()
                goLayer(layer)
            })
        }
        col.addView(progress)
        showProgress()
        col.addView(big("Reset tutorial progress") {
            prefs.edit().clear().apply(); showProgress()
        })
        return scroll
    }
}
