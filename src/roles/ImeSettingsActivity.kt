package com.zachery.omnidevient.roles

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.OmniTokens
import com.zachery.omnidevient.face.Themes

/**
 * Keyboard settings for the Omni keyboard (the settingsActivity
 * named in res/xml/method.xml). Declared, not enabled: this
 * screen explains the two taps that are Zachary's — turn the
 * keyboard on in Settings, then pick it in the keyboard picker —
 * and holds the keyboard's own two preferences. It never enables
 * or selects the keyboard itself.
 */
class ImeSettingsActivity : Activity() {

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val p = Themes.current(this)
        val prefs = getSharedPreferences(OmniImeService.PREFS, Context.MODE_PRIVATE)

        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.backdrop(p)
            setPadding(dp(16), dp(24), dp(16), dp(16))
        }
        fun head(s: String) = TextView(this).apply {
            text = s
            textSize = OmniTokens.TYPE_DISPLAY
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(p.text)
            setPadding(0, dp(8), 0, dp(6))
        }
        fun body(s: String) = TextView(this).apply {
            text = s
            textSize = OmniTokens.TYPE_BODY
            setTextColor(p.text)
            setPadding(0, dp(4), 0, dp(8))
        }
        val status = body("")
        fun bigButton(label: String, primary: Boolean, work: () -> String): Button =
            Button(this).apply {
                text = label
                textSize = OmniTokens.TYPE_BODY
                minHeight = dp(60)
                isAllCaps = false
                background = Glass.control(this@ImeSettingsActivity, p, primary = primary)
                setTextColor(if (primary) Glass.onAccent(p.accent) else p.text)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(4), 0, dp(4)) }
                setOnClickListener { status.text = work() }
            }

        col.addView(head("Omnidevient keyboard"))
        col.addView(body(
            "A big-key keyboard with word suggestions. It is declared and ready, " +
                "but not switched on — Android only lets you turn a keyboard on, " +
                "in Settings. Omni never enables or picks itself."
        ))
        col.addView(bigButton("Step 1 — Open Settings: keyboard list", primary = true) {
            val opened = RoleBoard.openSettings(this, RoleLogic.role("ime"))
            if (opened != null)
                "Settings opened. Find \"Omnidevient keyboard\" in the list and turn it on — that tap is yours."
            else
                "Couldn't open the keyboard settings screen on this build. Path by hand: Settings → General management → Keyboard list and default."
        })
        col.addView(bigButton("Step 2 — Pick the current keyboard…", primary = false) {
            if (RoleBoard.openImePicker(this))
                "Keyboard picker opened. Pick \"Omnidevient keyboard\" — that tap is yours. (It only appears after Step 1.)"
            else
                "Couldn't open the keyboard picker."
        })

        col.addView(head("Keyboard preferences"))
        fun prefSwitch(label: String, key: String, default: Boolean): Switch =
            Switch(this).apply {
                text = label
                textSize = OmniTokens.TYPE_BODY
                minHeight = dp(56)
                setTextColor(p.text)
                isChecked = prefs.getBoolean(key, default)
                setOnCheckedChangeListener { _, on ->
                    prefs.edit().putBoolean(key, on).apply()
                    status.text = "$label: ${if (on) "on" else "off"} (saved)."
                }
            }
        col.addView(prefSwitch("Word suggestions above the keys",
            OmniImeService.KEY_SUGGESTIONS, true))
        col.addView(prefSwitch("Capitalize the first letter of a sentence",
            OmniImeService.KEY_AUTOCAP, true))
        col.addView(body(
            "What you type is never stored, logged, or sent anywhere. " +
                "Suggestions come from a small built-in word list on this phone."
        ))
        col.addView(status)

        setContentView(ScrollView(this).apply { addView(col) })
    }
}
