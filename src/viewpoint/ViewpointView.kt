package com.zachery.omnidevient.viewpoint

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.os.StatFs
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
import com.zachery.omnidevient.forge.Forge
import com.zachery.omnidevient.system.SystemManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * VIEWPOINT surface (2026-12-16): category dropdown -> searchable
 * live dropdown -> viewpoint pane -> stage -> preview -> apply ->
 * readback, with a monitor line. Open layout, no nested cards:
 * headings and rules only. Big tap targets (hands hurt).
 * Writes: Forge editable settings only, validated, read back.
 * Role/IME/a11y/overlay selections are monitor-only by floor.
 */
class ViewpointView(
    private val activity: Activity,
    private val palette: Palette,
    private val dp: (Int) -> Int
) {
    private val main = Handler(Looper.getMainLooper())
    private var items: List<ViewpointCore.PickItem> = emptyList()
    private var shown: List<ViewpointCore.PickItem> = emptyList()
    private var selected: ViewpointCore.PickItem? = null
    private var category: String = ViewpointCore.CATEGORIES[2]

    private lateinit var monitor: TextView
    private lateinit var pane: TextView
    private lateinit var search: EditText
    private lateinit var itemSpinner: Spinner
    private lateinit var valueInput: EditText
    private lateinit var result: TextView

    private fun clock(): String =
        SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())

    private fun head(s: String): TextView = TextView(activity).apply {
        text = s; textSize = 18f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text); setPadding(0, dp(14), 0, dp(4))
    }

    private fun body(s: String): TextView = TextView(activity).apply {
        text = s; textSize = 15f; setTextColor(palette.text)
        setPadding(dp(12), dp(2), 0, dp(2))
    }

    private fun bigButton(label: String, onTap: () -> Unit): Button = Button(activity).apply {
        text = label; isAllCaps = false; textSize = 16f; minHeight = dp(60)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(4), 0, dp(4)) }
        setOnClickListener { onTap() }
    }

    fun build(): View {
        val scroll = ScrollView(activity)
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(24))
        }
        scroll.addView(col)

        col.addView(head("Viewpoint — pick it, see it, then act"))
        col.addView(body("Every dropdown below is filled live from this phone. " +
            "Selecting shows exactly what the thing is, its current state, " +
            "and what applying will do — before anything happens."))
        monitor = body("MONITOR starting…")
        col.addView(monitor)
        // Progressive disclosure (2026-12-16): explanation is NOT
        // jammed on the front screen. ? opens the hidden help doc.
        val helpDoc = body(
            "HOW THIS SCREEN WORKS, FROM ZERO\n" +
            "  1. Pick a kind of thing (apps, permissions, settings…).\n" +
            "  2. The dropdown fills with real entries read live from this phone — nothing typed from memory.\n" +
            "  3. Selecting one shows its viewpoint: what it is, what the phone says right now, " +
            "what permission level changing it needs, and exactly what applying will do.\n" +
            "  4. For settings, type a new value, tap Preview to see old -> new, then Apply. " +
            "Omni writes it, reads it back from the phone, and shows whether the readback matches.\n" +
            "  5. Roles, keyboard, accessibility and overlays are monitor-only here: changing them " +
            "is a consent tap in their own screens, so this pane watches and explains, never silently flips.\n" +
            "  Undo: stage the old value shown in the viewpoint and apply again.\n" +
            "  Terms: a package is an app's unique name; a permission rung is how much authority " +
            "a change needs; readback means asking the phone again after a change to prove it took."
        ).apply { visibility = View.GONE }
        col.addView(bigButton("?  If you don't understand it, tap here to understand it") {
            helpDoc.visibility = if (helpDoc.visibility == View.GONE) View.VISIBLE else View.GONE
        })
        col.addView(helpDoc)

        col.addView(head("1 · What kind of thing"))
        val catSpinner = Spinner(activity).apply { minimumHeight = dp(60) }
        catSpinner.adapter = ArrayAdapter(activity,
            android.R.layout.simple_spinner_dropdown_item, ViewpointCore.CATEGORIES)
        catSpinner.setSelection(ViewpointCore.CATEGORIES.indexOf(category))
        col.addView(catSpinner)

        col.addView(head("2 · Search, then pick from the live list"))
        search = EditText(activity).apply {
            hint = "Type to filter — name, package, key, state"
            setTextColor(palette.text); setHintTextColor(palette.muted)
            minHeight = dp(60); textSize = 16f
        }
        col.addView(search)
        itemSpinner = Spinner(activity).apply { minimumHeight = dp(64) }
        col.addView(itemSpinner)

        col.addView(head("3 · Viewpoint — what you are looking at"))
        pane = body("Loading live data…").apply { textSize = 15f }
        col.addView(pane)

        col.addView(head("4 · Stage a value (settings only), preview, apply"))
        valueInput = EditText(activity).apply {
            hint = "New value for the selected setting"
            setTextColor(palette.text); setHintTextColor(palette.muted)
            minHeight = dp(60); textSize = 16f
        }
        col.addView(valueInput)
        col.addView(bigButton("Preview staged change (nothing applied)") { refreshPane() })
        col.addView(bigButton("Apply staged value — then read back") { applyStaged() })
        col.addView(bigButton("Refresh live data") { loadCategory() })
        result = body("")
        col.addView(result)

        catSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                val next = ViewpointCore.CATEGORIES[pos]
                if (next != category || items.isEmpty()) { category = next; loadCategory() }
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        itemSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, id: Long) {
                selected = shown.getOrNull(pos)
                refreshPane()
            }
            override fun onNothingSelected(p: AdapterView<*>?) {}
        }
        search.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { applyFilter() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        loadCategory()
        return scroll
    }

    private fun liveExtra(): String {
        val bm = activity.getSystemService(BatteryManager::class.java)
        val batt = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val freeGb = try {
            val st = StatFs(android.os.Environment.getDataDirectory().path)
            st.availableBytes / 1_000_000_000.0
        } catch (e: Exception) { -1.0 }
        return "battery $batt% · storage free ${"%.1f".format(freeGb)} GB"
    }

    private fun loadCategory() {
        pane.text = "Reading live $category from this phone…"
        Thread {
            val loaded = LivePicks.load(activity, category)
            main.post {
                items = loaded
                applyFilter()
                monitor.text = RustCore.monitorLine(category, items.size, selected?.id ?: "", clock(), liveExtra())
            }
        }.start()
    }

    private fun applyFilter() {
        if (!::search.isInitialized) return
        shown = ViewpointCore.filter(items, search.text.toString())
        itemSpinner.adapter = ArrayAdapter(activity,
            android.R.layout.simple_spinner_dropdown_item,
            shown.map { it.dropdownLine }.ifEmpty { listOf("(no live entries match)") })
        selected = shown.firstOrNull()
        refreshPane()
    }

    private fun refreshPane() {
        if (!::pane.isInitialized) return
        pane.text = ViewpointCore.preview(category, selected, valueInput.text.toString().trim())
        monitor.text = RustCore.monitorLine(category, items.size, selected?.id ?: "", clock(), liveExtra())
    }

    private fun applyStaged() {
        val item = selected
        val staged = valueInput.text.toString().trim()
        if (item == null) { result.text = "Nothing selected — pick from the dropdown first."; return }
        val row = Forge.EDIT_ROWS.firstOrNull { "${it.namespace}/${it.key}" == item.id }
        if (row == null) {
            result.text = "Monitor-only selection: ${item.id}\n" +
                "This pane does not write roles, keyboards, accessibility, overlays, or other apps. " +
                "Its owning surface does, with its own readback. Nothing was changed."
            refreshPane(); return
        }
        if (staged.isEmpty()) {
            result.text = "Type a value first — current is '${item.current}'. Nothing applied."
            return
        }
        result.text = "Applying ${row.label}: '${item.current}' -> '$staged' …"
        Thread {
            val r = Forge.setRow(row, staged)
            val reread = SystemManager.getSetting(row.namespace, row.key)
            main.post {
                result.text = "$r\n" + RustCore.readbackVerdict(staged, reread)
                loadCategory()
            }
        }.start()
    }
}

/** Attach live dropdown suggestions to a free-text input (package/permission/path). */
fun attachLiveSuggestions(
    activity: Activity,
    input: android.widget.AutoCompleteTextView,
    load: (Context) -> List<String>
) {
    input.threshold = 1
    Thread {
        val values = try { load(activity) } catch (e: Exception) { emptyList() }
        Handler(Looper.getMainLooper()).post {
            input.setAdapter(ArrayAdapter(activity,
                android.R.layout.simple_dropdown_item_1line, values))
        }
    }.start()
}
