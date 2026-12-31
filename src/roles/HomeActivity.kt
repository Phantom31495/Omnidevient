package com.zachery.omnidevient.roles

import android.app.Activity
import android.content.Intent
import android.graphics.Typeface
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.MainActivity
import com.zachery.omnidevient.face.OmniTokens
import com.zachery.omnidevient.face.Palette
import com.zachery.omnidevient.face.Themes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * THE HOME FACE — Omnidevient's launcher surface, declared
 * (MAIN + HOME + DEFAULT) and Nexus-face-ready (v2.10.0).
 *
 * Declaring is code; becoming the default Home app is Zachary's
 * tap in Settings → Default apps → Home app. This activity never
 * asks for the role and never sets itself default. Nexus OS Home
 * remains the Dec 13 pick for the front door; this face exists so
 * Omni itself is an eligible candidate with a real, usable
 * surface — clock, two big doors into Omni, and a searchable app
 * list with hands-first targets (≥56dp rows, large type).
 *
 * House skin only: Themes palette + Glass backdrop/controls.
 */
class HomeActivity : Activity() {

    private lateinit var palette: Palette
    private lateinit var appList: LinearLayout
    private var apps: List<RoleLogic.AppEntry> = emptyList()

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Themes.current(this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.backdrop(palette)
            setPadding(dp(16), dp(28), dp(16), dp(16))
        }

        val clock = TextView(this).apply {
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        }
        val dateLine = TextView(this).apply {
            textSize = OmniTokens.TYPE_TITLE
            setTextColor(palette.muted)
            setPadding(0, 0, 0, dp(14))
        }
        fun tickClock() {
            val now = Date()
            clock.text = SimpleDateFormat("h:mm", Locale.US).format(now)
            dateLine.text = SimpleDateFormat("EEEE, MMMM d", Locale.US).format(now)
        }
        tickClock()
        root.addView(clock)
        root.addView(dateLine)

        // Two big doors into Omni — the whole point of this face.
        fun door(label: String, primary: Boolean): Button = Button(this).apply {
            text = label
            textSize = OmniTokens.TYPE_TITLE
            minHeight = dp(64)
            isAllCaps = false
            background = Glass.control(this@HomeActivity, palette, primary = primary)
            setTextColor(if (primary) Glass.onAccent(palette.accent) else palette.text)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(4), 0, dp(4)) }
            setOnClickListener {
                startActivity(Intent(this@HomeActivity, MainActivity::class.java))
            }
        }
        root.addView(door("Talk to Omni", primary = true))
        root.addView(door("Omnidevient — hands, Forge, settings", primary = false))

        val search = EditText(this).apply {
            hint = "Find an app — type a few letters"
            textSize = OmniTokens.TYPE_BODY
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            background = Glass.field(this@HomeActivity, palette)
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(12), 0, dp(8)) }
        }
        root.addView(search)

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        appList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(appList)
        root.addView(scroll)

        val note = TextView(this).apply {
            text = "This is Omnidevient's home face, declared and ready. " +
                "It only becomes your Home app if you pick it in Settings → Default apps → Home app."
            textSize = OmniTokens.TYPE_CAPTION
            setTextColor(palette.muted)
            setPadding(0, dp(10), 0, 0)
        }
        root.addView(note)

        setContentView(root)

        apps = loadApps()
        renderApps("")
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { renderApps(s?.toString() ?: "") }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
        })
    }

    override fun onResume() {
        super.onResume()
        // A launcher must never show a stale clock or a stale list.
        apps = loadApps()
        renderApps("")
    }

    private fun loadApps(): List<RoleLogic.AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = try {
            packageManager.queryIntentActivities(intent, 0)
        } catch (e: Exception) { emptyList() }
        return resolved.mapNotNull { ri ->
            val ai = ri.activityInfo ?: return@mapNotNull null
            RoleLogic.AppEntry(
                label = ri.loadLabel(packageManager)?.toString() ?: ai.packageName,
                pkg = ai.packageName,
                cls = ai.name
            )
        }.distinctBy { it.pkg + "/" + it.cls }
    }

    private fun renderApps(query: String) {
        if (!::appList.isInitialized) return
        appList.removeAllViews()
        val shown = RoleLogic.filterApps(apps, query)
        if (shown.isEmpty()) {
            appList.addView(TextView(this).apply {
                text = if (query.isBlank()) "No launchable apps found."
                       else "No app matches \"$query\"."
                textSize = OmniTokens.TYPE_BODY
                setTextColor(palette.muted)
                setPadding(dp(4), dp(12), dp(4), dp(12))
            })
            return
        }
        for (app in shown) {
            val b = Button(this).apply {
                text = app.label
                textSize = OmniTokens.TYPE_BODY
                minHeight = dp(56)
                isAllCaps = false
                gravity = android.view.Gravity.CENTER_VERTICAL or android.view.Gravity.START
                setPadding(dp(16), 0, dp(16), 0)
                background = Glass.control(this@HomeActivity, palette)
                setTextColor(palette.text)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(3), 0, dp(3)) }
                setOnClickListener {
                    try {
                        startActivity(Intent(Intent.ACTION_MAIN).apply {
                            addCategory(Intent.CATEGORY_LAUNCHER)
                            setClassName(app.pkg, app.cls)
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                    } catch (e: Exception) {
                        text = "${app.label} — didn't open (${e.javaClass.simpleName})"
                    }
                }
            }
            appList.addView(b)
        }
    }
}
