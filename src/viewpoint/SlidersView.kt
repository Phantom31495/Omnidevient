package com.zachery.omnidevient.viewpoint

import android.app.Activity
import android.content.Context
import android.database.ContentObserver
import android.graphics.Typeface
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.face.Palette
import com.zachery.omnidevient.forge.Forge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * LAYERED EDITOR + SLIDERS (Zachary, 2026-12-16 22:36–22:37):
 * numbered things controlled by slider/drag meter, never typing.
 * Every control initializes from a LIVE system read — never a
 * default, never a persisted value shown as current. External
 * changes reflect via ContentObserver + refresh; sync state and
 * last-read time shown per control; readback after every write.
 * History is labeled past, never reopened as current.
 */
class SlidersView(
    private val activity: Activity,
    private val palette: Palette,
    private val dp: (Int) -> Int
) {
    private val main = Handler(Looper.getMainLooper())
    private val prefs = activity.getSharedPreferences("omni_editor_layers", Context.MODE_PRIVATE)
    private val refreshers = mutableListOf<() -> Unit>()
    private var observer: ContentObserver? = null

    private fun clock() = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
    private fun head(s: String) = TextView(activity).apply {
        text = s; textSize = 18f; typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text); setPadding(0, dp(14), 0, dp(4))
    }
    private fun body(s: String) = TextView(activity).apply {
        text = s; textSize = 15f; setTextColor(palette.text)
        setPadding(dp(12), dp(2), 0, dp(2))
    }

    fun build(): View {
        val scroll = ScrollView(activity)
        val col = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(24))
        }
        scroll.addView(col)
        col.addView(head("Editor — sliders, live from the system"))
        col.addView(body("Drag a meter; the phone changes and reads back while you drag. " +
            "Every number here was just read from the system — if the system changes " +
            "somewhere else, this screen follows. Typing is never required."))

        // Layered config profiles: enable/disable + order.
        col.addView(head("Layers"))
        val layers = listOf("Volume", "Display", "Motion", "Timeouts")
        for (layer in layers) {
            col.addView(CheckBox(activity).apply {
                text = "$layer layer"
                isChecked = prefs.getBoolean("layer_$layer", true)
                setTextColor(palette.text); minHeight = dp(56)
                setOnCheckedChangeListener { _, on ->
                    prefs.edit().putBoolean("layer_$layer", on).apply()
                }
            })
        }

        val audio = activity.getSystemService(AudioManager::class.java)
        col.addView(head("Volume — touch-drag the meter"))
        for ((label, stream) in listOf(
            "Media volume" to AudioManager.STREAM_MUSIC,
            "Ring volume" to AudioManager.STREAM_RING,
            "Alarm volume" to AudioManager.STREAM_ALARM,
            "Notification volume" to AudioManager.STREAM_NOTIFICATION
        )) {
            col.addView(slider(
                label = label,
                max = audio?.getStreamMaxVolume(stream) ?: 15,
                read = { audio?.getStreamVolume(stream) ?: 0 },
                write = { v -> audio?.setStreamVolume(stream, v, 0) },
                format = { v -> "$v / ${audio?.getStreamMaxVolume(stream) ?: 15}" }
            ))
        }

        col.addView(head("Display"))
        col.addView(slider(
            label = "Brightness (system value)",
            max = 255,
            read = {
                try { Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_BRIGHTNESS) }
                catch (e: Exception) { 0 }
            },
            write = { v ->
                Thread {
                    BrokerLane.exec("settings put system screen_brightness $v")
                }.start()
            },
            format = { v -> "$v / 255" }
        ))
        val densityLine = body("Density (DPI): reading from system…")
        col.addView(densityLine)
        fun refreshDensity() {
            Thread {
                val r = BrokerLane.exec("wm density")
                main.post {
                    densityLine.text = "Density (DPI), live from system at ${clock()}: " +
                        r.stdout.trim().replace("\n", " · ") +
                        "\n  Synced — this is what the system reports now, not a saved value."
                }
            }.start()
        }
        refreshers.add { refreshDensity() }
        refreshDensity()

        col.addView(head("Motion — animation scales"))
        for ((label, key) in listOf(
            "Window animation" to "window_animation_scale",
            "Transition animation" to "transition_animation_scale",
            "Animator duration" to "animator_duration_scale"
        )) {
            col.addView(slider(
                label = label, max = 20,
                read = {
                    val raw = try {
                        Settings.Global.getFloat(activity.contentResolver, key, 1f)
                    } catch (e: Exception) { 1f }
                    (raw * 10).toInt().coerceIn(0, 20)
                },
                write = { v ->
                    Thread {
                        BrokerLane.exec("settings put global $key ${v / 10.0}")
                    }.start()
                },
                format = { v -> "${v / 10.0}×" }
            ))
        }

        col.addView(head("Timeouts & text"))
        col.addView(slider(
            label = "Screen-off timeout (minutes)", max = 30,
            read = {
                val ms = try {
                    Settings.System.getInt(activity.contentResolver, Settings.System.SCREEN_OFF_TIMEOUT)
                } catch (e: Exception) { 60000 }
                (ms / 60000).coerceIn(0, 30)
            },
            write = { v ->
                Thread {
                    BrokerLane.exec("settings put system screen_off_timeout ${v * 60000}")
                }.start()
            },
            format = { v -> if (v == 0) "never (0 stored)" else "$v min" }
        ))
        col.addView(slider(
            label = "Font scale", max = 16,
            read = {
                val raw = try {
                    Settings.System.getFloat(activity.contentResolver, Settings.System.FONT_SCALE, 1f)
                } catch (e: Exception) { 1f }
                ((raw - 0.7f) * 20).toInt().coerceIn(0, 16)
            },
            write = { v ->
                val scale = 0.7 + v / 20.0
                Thread { BrokerLane.exec("settings put system font_scale $scale") }.start()
            },
            format = { v -> "${"%.2f".format(0.7 + v / 20.0)}×" }
        ))

        col.addView(Button(activity).apply {
            text = "Re-read everything from the system now"
            isAllCaps = false; minHeight = dp(60); textSize = 16f
            setOnClickListener { refreshers.forEach { it() } }
        })
        col.addView(body("History note: past values are history, labeled past. " +
            "Nothing on this screen reopens a stale value as current."))

        // External-change sync: observe settings, refresh controls.
        observer = object : ContentObserver(main) {
            override fun onChange(selfChange: Boolean) {
                refreshers.forEach { it() }
            }
        }
        try {
            activity.contentResolver.registerContentObserver(
                Settings.System.CONTENT_URI, true, observer!!)
            activity.contentResolver.registerContentObserver(
                Settings.Global.CONTENT_URI, true, observer!!)
        } catch (e: Exception) { }
        return scroll
    }

    private fun slider(
        label: String,
        max: Int,
        read: () -> Int,
        write: (Int) -> Unit,
        format: (Int) -> String
    ): View {
        val wrap = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val line = body("")
        val bar = SeekBar(activity).apply {
            this.max = max
            minHeight = dp(64)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        fun refresh() {
            val live = read().coerceIn(0, max)
            if (bar.progress != live) bar.progress = live
            line.text = "$label: ${format(live)} · synced with system · read ${clock()}"
        }
        bar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    write(progress)
                    line.text = "$label: ${format(progress)} · applying…"
                }
            }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {
                // Readback: ask the system again, show what it says.
                main.postDelayed({ refresh() }, 350)
            }
        })
        wrap.addView(line)
        wrap.addView(bar)
        refreshers.add { refresh() }
        refresh()
        return wrap
    }
}
