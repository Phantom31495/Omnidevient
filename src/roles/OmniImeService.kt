package com.zachery.omnidevient.roles

import android.content.Context
import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.LinearLayout
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.OmniTokens
import com.zachery.omnidevient.face.Palette
import com.zachery.omnidevient.face.Themes

/**
 * THE OMNI KEYBOARD — InputMethodService, declared not enabled
 * (v2.10.0). Turning it on is Zachary's tap in Settings →
 * Keyboard list; switching to it is his tap in the system
 * keyboard picker. This service never enables or selects itself.
 *
 * Real basics, hands-first: big keys (≥56dp tall), letters /
 * symbols / numeric layers chosen from the field's inputType,
 * shift-once + caps (double-tap), a three-word suggestion strip
 * from a small built-in dictionary, backspace with long-press
 * repeat, editor-action enter, hide and switch-keyboard keys.
 *
 * Privacy law: typed text is never stored, logged, or sent
 * anywhere. The composing word lives in memory for suggestions
 * and is cleared when the field finishes; password fields get
 * no suggestions at all.
 */
class OmniImeService : InputMethodService() {

    companion object {
        const val PREFS = "omni_ime"
        const val KEY_SUGGESTIONS = "suggestions"
        const val KEY_AUTOCAP = "autocap"
    }

    private var state = RoleLogic.KbState()
    private var palette: Palette? = null
    private var root: LinearLayout? = null
    private var suggestionRow: LinearLayout? = null
    private var keyRows: LinearLayout? = null
    private var passwordField = false
    private var lastShiftTapMs = 0L
    private val repeatHandler = Handler(Looper.getMainLooper())
    private var repeatRunnable: Runnable? = null

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun pref(key: String, default: Boolean): Boolean =
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(key, default)

    override fun onCreateInputView(): View {
        val p = Themes.current(this)
        palette = p
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.backdrop(p)
            setPadding(dp(6), dp(6), dp(6), dp(6))
        }
        suggestionRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        keyRows = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
        col.addView(suggestionRow)
        col.addView(keyRows)
        root = col
        rebuildKeys()
        return col
    }

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        val type = info?.inputType ?: InputType.TYPE_CLASS_TEXT
        val cls = type and InputType.TYPE_MASK_CLASS
        val variation = type and InputType.TYPE_MASK_VARIATION
        passwordField = cls == InputType.TYPE_CLASS_TEXT && (
            variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            )
        val layer = when (cls) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE,
            InputType.TYPE_CLASS_DATETIME -> RoleLogic.Layer.NUMERIC
            else -> RoleLogic.Layer.LETTERS
        }
        state = RoleLogic.KbState(layer = layer)
        if (layer == RoleLogic.Layer.LETTERS && pref(KEY_AUTOCAP, true)) {
            val before = currentInputConnection?.getTextBeforeCursor(2, 0)?.toString()
            if (RoleLogic.shouldAutoCap(before)) {
                state = state.copy(shift = RoleLogic.Shift.ONCE)
            }
        }
        rebuildKeys()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopRepeat()
        state = state.copy(composing = "")
        super.onFinishInputView(finishingInput)
    }

    override fun onEvaluateFullscreenMode(): Boolean = false

    private fun keyLabel(key: String): String = when (key) {
        "SHIFT" -> if (state.shift == RoleLogic.Shift.CAPS) "⇪ CAPS"
                   else if (state.shift == RoleLogic.Shift.ONCE) "⇧ Shift"
                   else "⇧"
        "DEL" -> "⌫"
        "ENTER" -> "↵ Enter"
        "SPACE" -> "Space"
        "SYM" -> "?123"
        "ABC" -> "ABC"
        else -> if (state.shift != RoleLogic.Shift.OFF && key.length == 1)
            key.uppercase() else key
    }

    private fun rebuildKeys() {
        val p = palette ?: return
        val rowsHost = keyRows ?: return
        rowsHost.removeAllViews()
        for (row in RoleLogic.rowsFor(state.layer)) {
            val rowView = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            for (key in row) {
                val weight = when (key) {
                    "SPACE" -> 4f
                    "SHIFT", "DEL", "ENTER", "SYM", "ABC" -> 1.6f
                    else -> 1f
                }
                val b = Button(this).apply {
                    text = keyLabel(key)
                    textSize = if (key.length > 1) OmniTokens.TYPE_BODY_SM else OmniTokens.TYPE_TITLE
                    minHeight = dp(56)
                    minWidth = 0
                    isAllCaps = false
                    background = Glass.control(this@OmniImeService, p,
                        primary = key == "ENTER")
                    setTextColor(
                        if (key == "ENTER") Glass.onAccent(p.accent) else p.text
                    )
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, weight
                    ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                    setOnClickListener { onKey(key) }
                    if (key == "DEL") {
                        setOnLongClickListener {
                            startRepeat()
                            true
                        }
                        // Repeat lives only while the finger is down.
                        setOnTouchListener { _, event ->
                            if (event.action == android.view.MotionEvent.ACTION_UP ||
                                event.action == android.view.MotionEvent.ACTION_CANCEL
                            ) stopRepeat()
                            false
                        }
                    }
                }
                rowView.addView(b)
            }
            rowsHost.addView(rowView)
        }
        // Bottom utility row: hide + switch keyboard (his tap picks).
        val util = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun utilButton(label: String, key: String): Button = Button(this).apply {
            text = label
            textSize = OmniTokens.TYPE_BODY_SM
            minHeight = dp(48)
            isAllCaps = false
            background = Glass.control(this@OmniImeService, p)
            setTextColor(p.muted)
            layoutParams = LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
            ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            setOnClickListener { onKey(key) }
        }
        util.addView(utilButton("Hide keyboard", "HIDE"))
        util.addView(utilButton("Switch keyboard…", "SWITCH"))
        rowsHost.addView(util)
        rebuildSuggestions()
    }

    private fun rebuildSuggestions() {
        val p = palette ?: return
        val host = suggestionRow ?: return
        host.removeAllViews()
        if (passwordField || !pref(KEY_SUGGESTIONS, true)) return
        val words = RoleLogic.completions(state.composing)
        for (word in words) {
            val b = Button(this).apply {
                text = word
                textSize = OmniTokens.TYPE_BODY
                minHeight = dp(48)
                isAllCaps = false
                background = Glass.control(this@OmniImeService, p)
                setTextColor(p.text)
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                setOnClickListener {
                    val ic = currentInputConnection ?: return@setOnClickListener
                    val (deleteCount, commit) = RoleLogic.acceptSuggestion(state, word)
                    if (deleteCount > 0) ic.deleteSurroundingText(deleteCount, 0)
                    ic.commitText(commit, 1)
                    state = state.copy(composing = "", shift = RoleLogic.Shift.OFF)
                    rebuildKeys()
                }
            }
            host.addView(b)
        }
    }

    private fun onKey(rawKey: String) {
        // Double-tap shift = caps lock (the pure machine takes "CAPS").
        var key = rawKey
        if (rawKey == "SHIFT") {
            val now = System.currentTimeMillis()
            if (now - lastShiftTapMs < 350) key = "CAPS"
            lastShiftTapMs = now
        }
        val (next, effect) = RoleLogic.applyKey(state, key)
        state = next
        val ic = currentInputConnection
        when (effect) {
            is RoleLogic.KbEffect.Commit -> ic?.commitText(effect.text, 1)
            RoleLogic.KbEffect.Delete -> ic?.deleteSurroundingText(1, 0)
            RoleLogic.KbEffect.Enter -> {
                val action = currentInputEditorInfo?.imeOptions
                    ?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
                val sent = if (action != EditorInfo.IME_ACTION_NONE &&
                    action != EditorInfo.IME_ACTION_UNSPECIFIED
                ) ic?.performEditorAction(action) == true else false
                if (!sent) ic?.commitText("\n", 1)
            }
            RoleLogic.KbEffect.Hide -> requestHideSelf(0)
            RoleLogic.KbEffect.SwitchIme -> RoleBoard.openImePicker(this)
            RoleLogic.KbEffect.None -> { }
        }
        rebuildKeys()
    }

    private fun startRepeat() {
        stopRepeat()
        val r = object : Runnable {
            override fun run() {
                currentInputConnection?.deleteSurroundingText(1, 0)
                state = state.copy(composing = state.composing.dropLast(1))
                repeatHandler.postDelayed(this, 60)
            }
        }
        repeatRunnable = r
        repeatHandler.postDelayed(r, 350)
        // Any key rebuild (next tap) or finish stops the repeat;
        // also self-stop after 5 s so it can never run away.
        repeatHandler.postDelayed({ stopRepeat() }, 5000)
    }

    private fun stopRepeat() {
        repeatRunnable?.let { repeatHandler.removeCallbacks(it) }
        repeatRunnable = null
    }
}
