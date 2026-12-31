package com.zachery.omnidevient.devtools

import android.app.Activity
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.OmniTokens
import com.zachery.omnidevient.face.Palette

/**
 * DEVTOOLS FACE — hands-first surfaces inside the Forge
 * (v2.10.0). Tap targets are full-width 56dp rows; typing is
 * optional everywhere a tap can carry it (bucket chips, preset
 * chips, tappable package rows). House tokens only: Palette
 * colours, Glass controls/fields, OmniTokens type steps. Text
 * labels carry meaning — no stock glyphs, no icon fonts.
 *
 * Wiring: MainActivity.renderForge calls render() once; every
 * control binds to DevTools (live reads on a background thread,
 * result posted back — the Forge act() law).
 */
object DevToolsView {

    fun render(activity: Activity, body: LinearLayout, palette: Palette) {
        val main = Handler(Looper.getMainLooper())
        fun dp(v: Int): Int = (v * activity.resources.displayMetrics.density).toInt()

        fun head(text: String): TextView = TextView(activity).apply {
            this.text = text
            textSize = OmniTokens.TYPE_TITLE
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
            setPadding(0, dp(16), 0, dp(4))
        }
        fun bodyText(text: String): TextView = TextView(activity).apply {
            this.text = text
            textSize = OmniTokens.TYPE_BODY_SM
            setTextColor(palette.text)
            setPadding(0, dp(2), 0, dp(2))
        }
        fun field(hint: String, multiLine: Boolean = false): AutoCompleteTextView = AutoCompleteTextView(activity).apply {
            this.hint = hint
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            textSize = OmniTokens.TYPE_BODY
            background = Glass.field(activity, palette)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            minHeight = dp(56)
            if (multiLine) {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
                minLines = 3
                gravity = Gravity.TOP
            }
        }

        val result = bodyText("").apply {
            textSize = OmniTokens.TYPE_CAPTION
            setTextIsSelectable(true)
        }

        fun run(label: String, work: () -> String) {
            result.text = "Working: $label…"
            Thread {
                val out = try { work() }
                catch (e: Exception) { "failed: ${e.javaClass.simpleName}: ${e.message}" }
                main.post { result.text = out }
            }.start()
        }
        fun actionButton(label: String, primary: Boolean = false, danger: Boolean = false,
                         onTap: () -> Unit): Button = Button(activity).apply {
            text = label
            minHeight = dp(56)
            textSize = OmniTokens.TYPE_BODY
            isAllCaps = false
            background = Glass.control(activity, palette, primary = primary, danger = danger)
            setTextColor(when {
                danger -> palette.danger
                primary -> Glass.onAccent(palette.accent)
                else -> palette.text
            })
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6) }
            setOnClickListener { onTap() }
        }
        fun act(label: String, primary: Boolean = false, danger: Boolean = false,
                work: () -> String) {
            body.addView(actionButton(label, primary, danger) { run(label, work) })
        }
        /** A row of equal tap chips; returns the setter for the chosen value. */
        fun chipRow(labels: List<Pair<String, String>>, initial: String,
                    onPick: (String) -> Unit) {
            val row = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
            val buttons = mutableListOf<Pair<String, Button>>()
            fun paint(chosen: String) {
                for ((value, b) in buttons) {
                    val active = value == chosen
                    b.background = Glass.control(activity, palette, primary = active)
                    b.setTextColor(if (active) Glass.onAccent(palette.accent) else palette.text)
                }
            }
            for ((label, value) in labels) {
                val b = Button(activity).apply {
                    text = label
                    minHeight = dp(52)
                    textSize = OmniTokens.TYPE_BODY_SM
                    isAllCaps = false
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { marginEnd = dp(6); topMargin = dp(6) }
                    setOnClickListener { paint(value); onPick(value) }
                }
                buttons.add(value to b)
                row.addView(b)
            }
            body.addView(row)
            paint(initial)
        }

        // ---------- package inspector ----------
        body.addView(head("DevTools — package inspector"))
        body.addView(bodyText(
            "Every installed package, read live: version, size, targetSdk, " +
                "dangerous grants, installer, signing fingerprint, exported components. " +
                "Tap a bucket, tap List, tap a package to inspect it."))
        var bucket = "all"
        chipRow(
            listOf("All" to "all", "My apps" to "user", "System" to "system",
                "Dangerous" to "dangerous", "Special" to "special"),
            initial = "all"
        ) { bucket = it }
        val search = field("Search by name or package (optional)")
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(activity, search) { com.zachery.omnidevient.viewpoint.LivePicks.packageNames(it) }
        body.addView(search)
        val rowsHost = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val pkgField = field("Package to inspect, e.g. com.zachery.omnidevient")
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(activity, pkgField) { com.zachery.omnidevient.viewpoint.LivePicks.packageNames(it) }
        pkgField.setText(DevTools.SELF)

        body.addView(actionButton("List packages", primary = true) {
            val q = search.text.toString()
            val b = bucket
            result.text = "Working: reading the live package list…"
            Thread {
                val out = try {
                    val all = DevTools.listPackages(activity)
                    val shown = DevTools.filterPackages(all, q, b)
                    shown to all.size
                } catch (e: Exception) { null }
                main.post {
                    rowsHost.removeAllViews()
                    if (out == null) {
                        result.text = "failed: package list unreadable"
                    } else {
                        val (shown, total) = out
                        result.text = "${shown.size} of $total packages" +
                            (if (shown.size > 60) " — showing first 60, narrow the search" else "") +
                            ". Tap one to inspect it."
                        for (p in shown.take(60)) {
                            val label = "${p.label} · v${p.versionName} · " +
                                DevToolsCore.formatBytes(p.sizeBytes) + " · sdk${p.targetSdk}" +
                                (if (p.dangerousGranted > 0) " · ${p.dangerousGranted} dangerous" else "") +
                                (if (!p.enabled) " · DISABLED" else "") + "\n${p.pkg}"
                            rowsHost.addView(actionButton(label) {
                                pkgField.setText(p.pkg)
                                run("Inspect ${p.label}") { DevTools.inspectText(activity, p.pkg) }
                            })
                        }
                    }
                }
            }.start()
        })
        body.addView(rowsHost)
        body.addView(pkgField)
        act("Inspect that package in full") {
            val pkg = pkgField.text.toString().trim()
            if (pkg.isEmpty()) "type or tap a package first" else DevTools.inspectText(activity, pkg)
        }

        // ---------- permission auditor ----------
        body.addView(head("DevTools — permission auditor"))
        body.addView(bodyText(
            "Dangerous grants across every app, and who holds the strong keys right now: " +
                "accessibility, device admin, overlay, install-packages, notification listeners."))
        act("Run the full permission audit", primary = true) { DevTools.auditText(activity) }
        act("Who holds the strong keys") { DevTools.holdersText(activity) }

        // ---------- intent playground ----------
        body.addView(head("DevTools — intent playground"))
        body.addView(bodyText(
            "Build an intent, preview where it resolves, then fire it. " +
                "Another app's exported component needs a confirming second tap; " +
                "a non-exported one is refused with the reason."))
        val specField = field(
            "action=android.settings.SETTINGS\n" +
                "component=com.example/.MainActivity\n" +
                "data=package:com.example\nextra:query=weather", multiLine = true)
        specField.setText("action=android.settings.SETTINGS")
        for ((label, spec) in DevTools.PRESETS) {
            body.addView(actionButton("Preset: $label") {
                specField.setText(spec)
                result.text = "Preset loaded: $label — tap Preview to see where it resolves."
            })
        }
        body.addView(specField)

        fun parsedSpec(): Pair<DevToolsCore.IntentSpec?, String> {
            val parsed = DevToolsCore.parseIntentSpec(specField.text.toString())
            val spec = parsed.spec
            return if (spec == null)
                null to "Spec refused:\n" + parsed.errors.joinToString("\n") { "  $it" }
            else spec to ""
        }
        act("Preview where it resolves") {
            val (spec, err) = parsedSpec()
            if (spec == null) err else DevTools.resolvePreview(activity, spec)
        }
        var armedSpec: String? = null
        lateinit var fireButton: Button
        fireButton = actionButton("Fire the intent", danger = true) {
            val (spec, err) = parsedSpec()
            if (spec == null) {
                result.text = err
                return@actionButton
            }
            val specText = specField.text.toString()
            val confirmed = armedSpec == specText
            result.text = "Working: firing…"
            Thread {
                val out = try { DevTools.fire(activity, spec, confirmed) }
                catch (e: Exception) { "failed: ${e.javaClass.simpleName}: ${e.message}" }
                main.post {
                    result.text = out
                    if (out.startsWith("CONFIRM:")) {
                        armedSpec = specText
                        fireButton.text = "Tap again to CONFIRM firing into another app"
                    } else {
                        armedSpec = null
                        fireButton.text = "Fire the intent"
                    }
                }
            }.start()
        }
        body.addView(fireButton)

        body.addView(head("DevTools result"))
        body.addView(result)
    }
}
