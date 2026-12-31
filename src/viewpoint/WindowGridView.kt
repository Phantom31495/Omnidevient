package com.zachery.omnidevient.viewpoint

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zachery.omnidevient.face.Palette

/**
 * WINDOW MANAGER section (Zachary, 2026-12-16 22:24 CST):
 * panels like windows in a sheet — move them across the grid,
 * resize them, resize the input boxes inside so he can see in.
 * Drag a panel header sideways to swap it with its neighbour;
 * big tap alternatives (◀ ▶ − +) because hands hurt.
 * Layout (order + sizes + input heights) persists in prefs.
 */
class WindowGridView(
    private val activity: Activity,
    private val palette: Palette,
    private val dp: (Int) -> Int
) {
    private val prefs = activity.getSharedPreferences("omni_window_grid", Context.MODE_PRIVATE)

    data class Panel(val id: String, val title: String, val hint: String)

    private val panels = listOf(
        Panel("monitor", "Monitor", "Live state line — roles, shell, battery, storage."),
        Panel("viewpoint", "Viewpoint", "Pick from live dropdowns, see exactly what it is."),
        Panel("forge", "Forge", "Editable settings, per-app toolkit, debloat."),
        Panel("system", "System", "Hands on apps, intents, learned record."),
        Panel("talk", "Talk input", "Type or speak — the input box below resizes."),
        Panel("notes", "Scratch", "A big see-inside box for notes and pasted text.")
    )

    private lateinit var grid: LinearLayout
    private lateinit var status: TextView

    private fun order(): MutableList<String> {
        val saved = prefs.getString("order", null)?.split(",")?.filter { it.isNotEmpty() }
        val ids = panels.map { it.id }
        return if (saved != null && saved.toSet() == ids.toSet()) saved.toMutableList()
        else ids.toMutableList()
    }

    private fun saveOrder(o: List<String>) =
        prefs.edit().putString("order", o.joinToString(",")).apply()

    private fun sizeOf(id: String): Int = prefs.getInt("size_$id", 1).coerceIn(1, 3)
    private fun inputH(id: String): Int = prefs.getInt("input_$id", 72).coerceIn(48, 360)

    fun build(): View {
        val scroll = ScrollView(activity)
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(24))
        }
        scroll.addView(col)
        col.addView(TextView(activity).apply {
            text = "Windows — move and resize"
            textSize = 19f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.text)
            setPadding(0, dp(10), 0, dp(4))
        })
        col.addView(TextView(activity).apply {
            text = "Drag a panel title sideways to move it, or use the big ◀ ▶ buttons. " +
                "− / + resize the panel. Box − / Box + resize the input inside so you can see in. " +
                "Layout is saved and survives relaunch."
            textSize = 15f; setTextColor(palette.text)
        })
        status = TextView(activity).apply {
            textSize = 14f; setTextColor(palette.muted); setPadding(0, dp(6), 0, dp(6))
        }
        col.addView(status)
        grid = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        col.addView(grid)
        col.addView(Button(activity).apply {
            text = "Reset layout to default"; isAllCaps = false; minHeight = dp(60); textSize = 16f
            setOnClickListener {
                prefs.edit().clear().apply()
                status.text = "Layout reset — default order and sizes restored."
                render()
            }
        })
        render()
        return scroll
    }

    private fun render() {
        grid.removeAllViews()
        val ord = order()
        // Sheet-like rows of two columns; size 2-3 spans wider/taller.
        var i = 0
        while (i < ord.size) {
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
            val first = panels.first { it.id == ord[i] }
            row.addView(panelView(first, ord))
            if (sizeOf(first.id) < 3 && i + 1 < ord.size) {
                val second = panels.first { it.id == ord[i + 1] }
                row.addView(panelView(second, ord))
                i += 2
            } else i += 1
            grid.addView(row)
        }
        status.text = "Order: ${ord.joinToString(" → ")} · saved on this phone."
    }

    private fun panelView(panel: Panel, ord: MutableList<String>): View {
        val size = sizeOf(panel.id)
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, size.toFloat()
            ).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }
        }
        val title = TextView(activity).apply {
            text = "⠿ ${panel.title}  ·  size $size"
            textSize = 16f; typeface = Typeface.DEFAULT_BOLD; setTextColor(palette.text)
            minHeight = dp(52); gravity = Gravity.CENTER_VERTICAL
        }
        // Drag header sideways past a threshold to swap with neighbour.
        var downX = 0f
        title.setOnTouchListener { v, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { downX = e.rawX; true }
                MotionEvent.ACTION_UP -> {
                    val dx = e.rawX - downX
                    if (dx > dp(70)) move(panel.id, +1)
                    else if (dx < -dp(70)) move(panel.id, -1)
                    v.performClick(); true
                }
                else -> true
            }
        }
        box.addView(title)
        box.addView(TextView(activity).apply {
            text = panel.hint; textSize = 13f; setTextColor(palette.muted)
        })
        val input = EditText(activity).apply {
            hint = "See inside ${panel.title}…"
            setTextColor(palette.text); setHintTextColor(palette.muted)
            textSize = 15f
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(inputH(panel.id)))
            gravity = Gravity.TOP
        }
        box.addView(input)
        val controls = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        fun ctl(label: String, act: () -> Unit): Button = Button(activity).apply {
            text = label; isAllCaps = false; minHeight = dp(56); textSize = 15f
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { act() }
        }
        controls.addView(ctl("◀ Move") { move(panel.id, -1) })
        controls.addView(ctl("Move ▶") { move(panel.id, +1) })
        controls.addView(ctl("− Size") {
            prefs.edit().putInt("size_${panel.id}", (sizeOf(panel.id) - 1).coerceAtLeast(1)).apply(); render()
        })
        controls.addView(ctl("+ Size") {
            prefs.edit().putInt("size_${panel.id}", (sizeOf(panel.id) + 1).coerceAtMost(3)).apply(); render()
        })
        box.addView(controls)
        val boxControls = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        boxControls.addView(ctl("Box −") {
            prefs.edit().putInt("input_${panel.id}", (inputH(panel.id) - 36).coerceAtLeast(48)).apply(); render()
        })
        boxControls.addView(ctl("Box +") {
            prefs.edit().putInt("input_${panel.id}", (inputH(panel.id) + 36).coerceAtMost(360)).apply(); render()
        })
        boxControls.addView(ctl("Expand") {
            prefs.edit().putInt("input_${panel.id}", 300).apply(); render()
        })
        box.addView(boxControls)
        return box
    }

    private fun move(id: String, delta: Int) {
        // Rust core layout state machine (Kotlin fallback inside RustCore).
        val result = RustCore.layoutMove(order().joinToString(","), id, delta)
        val parts = result.split("|", limit = 2)
        if (parts.size == 2 && parts[1].startsWith("MOVED")) {
            saveOrder(parts[0].split(",").filter { it.isNotEmpty() })
            render()
            status.text = "Moved $id ${if (delta > 0) "right/down" else "left/up"} — layout saved."
        } else {
            status.text = parts.getOrNull(1) ?: result
        }
    }
}
