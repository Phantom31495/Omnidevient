package com.zachery.omnidevient.face

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.zachery.omnidevient.engine.EngineService
import java.io.File

/**
 * F7 — the guided walk. First run only (unless re-run from the
 * dashboard): one idea per screen, tap by tap, nothing assumed.
 * Each screen says something true and, where it can, shows the
 * being's actual state rather than a promise.
 */
class OnboardingActivity : Activity() {

    companion object {
        private const val PREFS = "omnidevient"
        private const val KEY_ONBOARDED = "onboarded"
    }

    private lateinit var palette: Palette
    private lateinit var body: LinearLayout
    private var step = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Themes.current(this)
        // One UI 9 liquid glass (v2.8.0): the walk floats on the
        // aurora backdrop; each step is written on one glass sheet.
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.backdrop(palette)
            setPadding(dp(20), dp(28), dp(20), dp(20))
        }
        val sheet = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.panel(this@OnboardingActivity, palette, Glass.RADIUS_PANEL)
            setPadding(dp(22), dp(22), dp(22), dp(18))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { setMargins(0, 0, 0, dp(14)) }
        }
        body = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        sheet.addView(body)
        root.addView(sheet)
        val nav = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val back = Button(this).apply {
            text = "Back"
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(0, 0, dp(6), 0) }
            setOnClickListener { if (step > 0) { step--; render() } }
        }
        val next = Button(this).apply {
            text = "Continue"
            tag = "glass-primary"
            minHeight = dp(56)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                .apply { setMargins(dp(6), 0, 0, 0) }
            setOnClickListener { advance() }
        }
        nav.addView(back)
        nav.addView(next)
        root.addView(nav)
        setContentView(root)
        Glass.glassify(root, palette)
        render()
    }

    private fun advance() {
        if (step >= 4) {
            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean(KEY_ONBOARDED, true).apply()
            EngineService.start(this)
            startActivity(Intent(this, MainActivity::class.java))
            finish()
        } else {
            step++
            render()
        }
    }

    private fun render() {
        body.removeAllViews()
        when (step) {
            0 -> {
                body.addView(title("I am Omnidevient"))
                body.addView(text(
                    "I live on this phone. I am Ziggy's senses, hands and voice here — " +
                        "I see what's on your screen, do what you ask, and speak back. " +
                        "I think on this phone first, and ask Ziggy when I need more."
                ))
                body.addView(text("This walk takes a minute. One idea per screen."))
            }
            1 -> {
                body.addView(title("How I work"))
                body.addView(text(
                    "Underneath is the engine: the connection to Ziggy, the brain, and " +
                        "the power to act. On top is this face — talking with me, and the " +
                        "tools under Hands."
                ))
                body.addView(text(
                    "You steer. Nothing about where I'm heading changes without your hand in it."
                ))
            }
            2 -> {
                body.addView(title("The link to Ziggy"))
                body.addView(text(
                    "The link joins me to Ziggy's hub, so he can see me, send me work, " +
                        "and answer when I ask."
                ))
                val secret = File(getExternalFilesDir(null), "hub_secret")
                body.addView(text(
                    if (secret.isFile) {
                        "Right now: the link key is saved on this phone. The link joins itself when I start."
                    } else {
                        "Right now: the link key isn't saved yet. That is fine — " +
                            "I stand on my own, and the link joins itself the moment the key is placed in my files."
                    }
                ))
            }
            3 -> {
                body.addView(title("Notifications"))
                body.addView(text(
                    "I keep a small notice in your notification shade while I run, so you " +
                        "can always see that I'm alive. Android asks your permission for that."
                ))
                if (Build.VERSION.SDK_INT >= 33 &&
                    checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    val allow = Button(this).apply {
                        text = "Allow notifications"
                        minHeight = dp(52)
                        setOnClickListener {
                            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7)
                        }
                    }
                    body.addView(allow)
                    Glass.glassify(body, palette)
                } else {
                    body.addView(text("Notifications are already allowed."))
                }
                body.addView(text("You can continue either way."))
            }
            else -> {
                body.addView(title("You're ready"))
                body.addView(text(
                    "That's the whole walk. Talk to me from the first screen, or open " +
                        "Hands for the tools. Everything I can do is there — and what I " +
                        "can't do yet, I say plainly."
                ))
                body.addView(text("Tap Continue to step in."))
            }
        }
    }

    private fun title(s: String): TextView = TextView(this).apply {
        text = s
        textSize = 24f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text)
        setPadding(0, 0, 0, dp(16))
    }

    private fun text(s: String): TextView = TextView(this).apply {
        text = s
        textSize = 16f
        setTextColor(palette.text)
        setPadding(0, 0, 0, dp(12))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
