package com.zachery.omnidevient.roles

import android.content.Context
import android.graphics.Typeface
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import com.zachery.omnidevient.face.OmniTokens
import com.zachery.omnidevient.face.Palette

/**
 * FORGE — "Omni's roles" toggles section (v2.10.0). One row per
 * role component Omni declares: live state read from the system
 * (RoleBoard), plain words, and one big button that deep-links
 * to the exact Android Settings screen where Zachary's tap
 * enables it. The buttons change nothing by themselves —
 * declaring is code, enabling is his tap, and no toggle here
 * ever seizes a default programmatically.
 *
 * Built as plain views so MainActivity's glass pass dresses them
 * like every other Forge row.
 */
object RoleTogglesView {

    fun build(context: Context, palette: Palette, report: (String) -> Unit): View {
        val dp = { v: Int -> (v * context.resources.displayMetrics.density).toInt() }
        val col = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }

        fun head(s: String) = TextView(context).apply {
            text = s
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
            setPadding(0, dp(14), 0, dp(4))
        }
        fun body(s: String) = TextView(context).apply {
            text = s
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, dp(2), 0, dp(2))
        }
        fun bigButton(label: String, work: () -> String): Button = Button(context).apply {
            text = label
            textSize = OmniTokens.TYPE_BODY
            minHeight = dp(56)
            isAllCaps = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(3), 0, dp(3)) }
            setOnClickListener { report(work()) }
        }

        col.addView(head("Omni's roles — declared, your tap enables"))
        col.addView(body(
            "Omni declares a home face, a digital assistant, a keyboard, an " +
                "accessibility service, and a notification listener. Declaring " +
                "makes Omni eligible; Android only lets you switch each one on, " +
                "in Settings. Each button below opens the exact Settings screen " +
                "for that role — nothing changes until you tap there."
        ))

        val states = try {
            RoleBoard.evaluate(context)
        } catch (e: Exception) {
            col.addView(body("Role states couldn't be read: ${e.message}"))
            return col
        }
        for (state in states) {
            col.addView(body(
                "${state.def.label} — ${RoleLogic.stateWords(state.verdict, state.holder)}"
            ))
            col.addView(body(state.def.tapWords))
            col.addView(bigButton("Open Settings: ${state.def.label}") {
                val opened = RoleBoard.openSettings(context, state.def)
                if (opened != null)
                    "Settings opened for ${state.def.label}. The pick there is yours; come back and this row re-reads the real state."
                else
                    "Couldn't open a Settings screen for ${state.def.label} on this build — nothing was changed."
            })
            if (state.def.id == "ime") {
                col.addView(bigButton("Pick the current keyboard…") {
                    if (RoleBoard.openImePicker(context))
                        "Keyboard picker opened. Picking is your tap; the Omnidevient keyboard appears there after you turn it on in Settings."
                    else
                        "Couldn't open the keyboard picker — nothing was changed."
                })
                col.addView(bigButton("Omnidevient keyboard settings") {
                    try {
                        context.startActivity(
                            android.content.Intent(context, ImeSettingsActivity::class.java)
                        )
                        "Keyboard settings opened."
                    } catch (e: Exception) {
                        "Couldn't open keyboard settings: ${e.message}"
                    }
                })
            }
        }
        return col
    }
}
