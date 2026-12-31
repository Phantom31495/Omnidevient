package com.zachery.omnidevient.face

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.BatteryManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.SeekBar
import android.widget.Switch
import android.animation.LayoutTransition
import android.widget.TextView
import com.zachery.omnidevient.board.BoardView
import com.zachery.omnidevient.board.JobBoard
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.LinkState
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.core.Shutoff
import com.zachery.omnidevient.engine.EngineService
import com.zachery.omnidevient.hub.HubClient
import java.io.File
import kotlin.math.roundToInt

/**
 * F1 — the layered surface (Q2), wearing the Day 3 skin.
 *
 * FACE LAW (his orders, 2026-11-25 21:19 + 21:20): every button in
 * every layer is labeled with the SMART COMMAND it executes — the
 * label names the act — and every labeled button is wired to the
 * real function behind it. There are no dead controls: what cannot
 * run yet says so in plain text (never as a button). Every command
 * and every script belonging to the being is an input on the
 * Commands layer. The console (F5) stays behind its hidden gate:
 * five taps on the title.
 *
 * THE BRAIN-LED SURFACE (Zachary's order, 2026-12-02: "I want it
 * completely done differently. The dashboard's wrong, the commands
 * layer is wrong. The way it repeats itself is wrong."). Two
 * surfaces, no layers to scan: TALK — the conversation, the front
 * door, where intent (typed or spoken) is understood by the
 * on-device brain and the organs and answered ONCE — and HANDS —
 * one deliberate workbench holding the brain controls, the Forge,
 * the system manager, the jobs board, the settings pages, and the
 * developer options (probes + catalogue). The old layer views
 * survive as rooms inside Hands; none is a front door anymore.
 * The 5-second re-render ticker is deleted: the face refreshes on
 * state change, on resume, and after actions — never on a loop,
 * and nothing on it repeats itself. Everything shown is read live
 * from BeingState, OrganState, Brain, or the device — the face
 * never invents a status. Errors follow F6: a plain reason on the
 * face, technical detail one tap down.
 *
 * v2.8.0 (Zachary's feedback round, 2026-12-02): the face wears
 * ONE UI 9 LIQUID GLASS — aurora backdrop, glass sheets with
 * specular rims, floating glass controls (Glass.kt, tokens in
 * Themes.kt) — and every string on it was reworded to plain,
 * clear information: no ids, no raw keys, no counters, no debug
 * labels on the surface. What is technical lives in the developer
 * options and the console, one deliberate step down.
 */
class MainActivity : Activity() {

    companion object {
        private const val PREFS = "omnidevient"
        private const val KEY_ONBOARDED = "onboarded"
        private const val KEY_CONVO = "convo_log"
    }

    private lateinit var palette: Palette
    private lateinit var stateLine: TextView
    private lateinit var brainLine: TextView
    private lateinit var content: FrameLayout
    private lateinit var dashBody: LinearLayout
    private lateinit var boardBody: LinearLayout
    private lateinit var convoBody: LinearLayout
    private lateinit var cmdBody: LinearLayout
    private lateinit var forgeBody: LinearLayout
    private lateinit var sysBody: LinearLayout
    private lateinit var handsBody: LinearLayout
    private lateinit var brainState: TextView
    private lateinit var convoStatus: TextView
    private lateinit var prospectBody: LinearLayout
    @Volatile private var prospectsGenerating = false
    private var bottomNavRef: com.zachery.omnidevient.viewpoint.ComposeBottomNav? = null
    private lateinit var cmdStatus: TextView
    private var layer: Int = 0
    private var titleTaps = mutableListOf<Long>()
    private val ticker = Handler(Looper.getMainLooper())
    private val stateListener: () -> Unit = {
        ticker.post {
            refreshHeader(); refreshBrainLine()
            consumePendingDeep()
            consumePendingSense()
            if (layer == 1) renderDashboard()
            if (layer == 0) renderProspects()
        }
    }

    /**
     * A deep-tier answer surfaces in the conversation exactly
     * once: DeepQueue wrote its DELIVERED line before setting
     * BeingState.pendingDeep; here we append the bubble and clear
     * the volatile. If a call is live, CallSession consumes it
     * instead — whoever takes it first, it is said once.
     */
    private fun consumePendingDeep() {
        val pd = BeingState.pendingDeep ?: return
        BeingState.pendingDeep = null
        appendConvo("Omnidevient", pd)
        if (layer == 0) renderConversation()
    }

    /** A Sense radial result surfaces in the conversation exactly
     *  once — same discipline as consumePendingDeep. */
    private fun consumePendingSense() {
        val ps = BeingState.pendingSense ?: return
        BeingState.pendingSense = null
        appendConvo("Omnidevient", ps)
        if (layer == 0) renderConversation()
    }
    private val boardListener: () -> Unit = {
        ticker.post { if (layer == 4) renderBoard() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_ONBOARDED, false)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
            finish()
            return
        }
        palette = Themes.current(this)
        EngineService.start(this)
        buildSurface()
        handleDeepLink(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    /** omnidevient://watch|pad|home: REMOVED 2026-12-23 — both
     *  floating widgets (Sense pill + MousePad) are removed, so
     *  watch/pad deep links land on the face and attach nothing;
     *  attachIfEnabled is a persisted-off detach gate. */
    private fun handleDeepLink(intent: Intent?) {
        val host = intent?.data?.host ?: return
        if (host == "assist-proof") {
            // Proof trigger (2026-12-29 fix order): exercise the
            // smart-reply history store in-process, since the
            // receiver is not exported. Synthetic replies only.
            try {
                val shell = com.zachery.omnidevient.assist.AssistShell
                shell.recordReply(this, "later")
                shell.recordReply(this, "later")
                shell.recordReply(this, "ok")
                shell.rankedReplies(this, listOf("ok", "later", "yes"))
            } catch (e: Exception) { }
        }
        if (host == "watch" || host == "pad") {
            val svc = com.zachery.omnidevient.door.OmniAccessibilityService.instance
            if (svc != null) {
                try { com.zachery.omnidevient.sense.MousePad.attachIfEnabled(svc) } catch (e: Exception) { }
                try { com.zachery.omnidevient.sense.SenseOverlay.detach() } catch (e: Exception) { }
            }
        }
    }

    // Trackball foreground capture (2026-12-29): record which
    // physical button he pressed while Omni is in front, for the
    // mapping screen's live readout. Never consumes the event.
    override fun dispatchGenericMotionEvent(ev: android.view.MotionEvent): Boolean {
        try {
            if (ev.actionMasked == android.view.MotionEvent.ACTION_BUTTON_PRESS) {
                val code = com.zachery.omnidevient.hands.TrackballCore
                    .codeForButtonState(ev.buttonState)
                if (code != null) {
                    val name = com.zachery.omnidevient.hands.TrackballCore
                        .buttonName(code)
                    com.zachery.omnidevient.hands.TrackballMap.lastButton =
                        "$name at ${java.text.SimpleDateFormat("HH:mm:ss")
                            .format(java.util.Date())}"
                    android.util.Log.i("Omnidevient/Trackball",
                        "trackball_button code=$code")
                }
            }
        } catch (e: Exception) { }
        return super.dispatchGenericMotionEvent(ev)
    }

    override fun onResume() {
        super.onResume()
        if (::content.isInitialized) {
            BeingState.addListener(stateListener)
            JobBoard.addListener(boardListener)
            refreshHeader()
            refreshBrainLine()
            consumePendingDeep()
            try { com.zachery.omnidevient.brain.DeepQueue.pumpAsync(this) } catch (e: Exception) { }
            if (layer == 0) renderProspects()
        }
    }

    override fun onPause() {
        BeingState.removeListener(stateListener)
        JobBoard.removeListener(boardListener)
        super.onPause()
    }

    // ---------- surface ----------

    private fun buildSurface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // One UI 9 liquid glass (v2.8.0, his feedback round):
            // the face floats on the aurora backdrop (Glass), the
            // header is one glass sheet, the doors are a floating
            // glass dock, and every control is a glass pill —
            // tokens in Themes.kt, rendering in Glass.kt.
            background = Glass.backdrop(palette)
            setPadding(dp(16), dp(16), dp(16), dp(12))
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // De-encapsulated home (2026-12-16): open header, no nested card box.
            setPadding(dp(2), dp(6), dp(2), dp(4))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, dp(10)) }
        }
        val title = TextView(this).apply {
            text = "O M N I D E V I E N T"
            textSize = OmniTokens.TYPE_DISPLAY
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
            // The hidden gate (F5/Q46): five taps inside 3 s open
            // the console. Deliberately unlabeled.
            setOnClickListener {
                val now = System.currentTimeMillis()
                titleTaps.add(now)
                titleTaps = titleTaps.filter { now - it < 3_000 }.toMutableList()
                if (titleTaps.size >= 5) {
                    titleTaps.clear()
                    startActivity(Intent(this@MainActivity, com.zachery.omnidevient.console.ConsoleActivity::class.java))
                }
            }
        }
        header.addView(title)
        stateLine = TextView(this).apply {
            textSize = OmniTokens.TYPE_BODY_SM
            setTextColor(palette.muted)
            setPadding(0, dp(4), 0, 0)
        }
        // v2.13.8 his red-cross 2026-12-23: status list removed from home
        brainLine = TextView(this).apply {
            textSize = OmniTokens.TYPE_BODY_SM
            setTextColor(palette.muted)
            setPadding(0, dp(2), 0, 0)
        }
        // v2.13.8: live strip + middle cards row removed (his screenshot)
        root.addView(header)

        // v2.13.8: Shut off Omni button removed from face (his screenshot); Shutoff mechanism retained in core

        content = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
        }
        root.addView(content)

        // Bottom navigation (2026-12-16): icon+label per level —
        // Home, Viewpoint, Forge, System, Settings, Options.
        // Compose bar, selected state visible, every destination real.
        val bottomNav = com.zachery.omnidevient.viewpoint.ComposeBottomNav(
            this,
            listOf(
                Triple("⌂", "Home", 0),
                Triple("◎", "Viewpoint", 7),
                Triple("⚒", "Forge", 3),
                Triple("⚙", "System", 5),
                Triple("☰", "Settings", 6),
                Triple("⋯", "Options", 9)
            )
        ) { target -> showLayer(target) }
        bottomNav.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
        ).apply { setMargins(0, dp(8), 0, 0) }
        bottomNavRef = bottomNav
        root.addView(bottomNav)
        setContentView(root)

        content.addView(conversationLayer())
        content.addView(dashboardLayer())
        content.addView(commandsLayer())
        content.addView(forgeLayer())
        content.addView(boardLayer())
        content.addView(systemLayer())
        content.addView(handsLayer())
        content.addView(viewpointLayer())
        content.addView(windowsLayer())
        content.addView(optionsLayer())
        content.addView(commandCenterLayer())
        content.addView(slidersLayer())
        content.addView(helpLayer())
        showLayer(0)
        refreshHeader()
        refreshBrainLine()
    }

    private fun showLayer(i: Int) {
        layer = i
        for (idx in 0 until content.childCount) {
            content.getChildAt(idx).visibility = if (idx == i) View.VISIBLE else View.GONE
        }
        // The two door buttons light by door, not by room: Talk is
        // lit on the conversation; Hands is lit everywhere else.
        // The lit door is an accent-filled glass pill; the quiet
        // door is plain glass (v2.8.0).
        bottomNavRef?.selectedLayer = i
        if (i == 1) renderDashboard()
        if (i == 0) renderConversation()
        if (i == 3) renderForge()
        if (i == 5) renderSystem()
        if (i == 6) renderHands()
        if (i == 4) {
            JobBoard.refresh(this)
            renderBoard()
        }
        // The uniform glass pass: whatever this room just built
        // wears the same glass (v2.8.0).
        Glass.glassify(content, palette)
    }

    /**
     * The quiet brain line (reworded v2.8.0, his feedback round:
     * clear info, less metadata). The face says only whether the
     * brain is on — which model, which engine, and how fast it
     * answered live in Hands, where they belong.
     */
    private fun refreshBrainLine() {
        if (!::brainLine.isInitialized) return
        val brain = com.zachery.omnidevient.brain.Brain
        brainLine.text = when {
            !brain.enabled(this) -> "Brain: off — turn it on in Hands"
            else -> "Brain: on — Omni thinks on this phone"
        }
    }

    /** The link, in plain words — shared by the header and the
     *  Connection page, so the face never shows the raw state name. */
    private fun linkSentence(): String = when (BeingState.link) {
        LinkState.LIVE -> "Connected to the hub"
        LinkState.REGISTERING -> "Connecting to the hub…"
        LinkState.UNPROVISIONED -> "Not connected — the link key isn't on this phone yet"
        LinkState.AUTH_FAILED -> "Not connected — the hub refused the link key"
        LinkState.LINK_DOWN -> "Not connected to the hub"
    }

    private fun refreshHeader() {
        if (!::stateLine.isInitialized) return
        // Workstream F: no heartbeat chatter on the face — the
        // header states the link, never the beats.
        stateLine.text = linkSentence()
    }

    // ---------- conversation layer ----------

    private fun conversationLayer(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        convoBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(convoBody)
        wrap.addView(scroll)
        // "For right now" — the contextual prospect strip (his
        // order, 2026-12-02 03:51): controls generated from this
        // moment's context, pre-filled with the system's best
        // values. The container morphs (LayoutTransition) as
        // prospects come and go; it regenerates on resume, on
        // state change, and after actions — never on a timer.
        val prospectHead = TextView(this).apply {
            text = "For right now"
            textSize = 15f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
            setPadding(0, dp(10), 0, dp(2))
        }
        wrap.addView(prospectHead)
        // The strip is height-bounded and scrolls internally
        // (v2.5.1 fix, proven by the v2.5.0 screenshot: unbounded
        // cards pushed the input row off the face — the front
        // door must always show its input).
        val prospectScroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 0.9f
            )
        }
        prospectBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutTransition = LayoutTransition()
        }
        prospectScroll.addView(prospectBody)
        wrap.addView(prospectScroll)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val input = EditText(this).apply {
            hint = "Talk to Omni — ask, or tell it what to do"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val send = Button(this).apply {
            text = "Send"
            tag = "glass-primary"
            minHeight = dp(56)
            setOnClickListener {
                val said = input.text.toString().trim()
                if (said.isNotEmpty()) {
                    input.text.clear()
                    appendConvo("You", said)
                    renderConversation()
                    convoStatus.text = "Omni is thinking…"
                    // The brain thinks off the main thread; the
                    // answer is appended once, when it is real.
                    Thread {
                        val report = try {
                            com.zachery.omnidevient.brain.Planner.execute(this@MainActivity, said).report
                        } catch (e: Exception) {
                            "Something went wrong while Omni was thinking. Try again — the details are kept on this phone."
                        }
                        ticker.post {
                            appendConvo("Omnidevient", report)
                            convoStatus.text = ""
                            renderConversation()
                            refreshBrainLine()
                            renderProspects()
                        }
                    }.start()
                }
            }
        }
        row.addView(input)
        row.addView(send)
        val speak = Button(this).apply {
            text = "Speak"
            minHeight = dp(56)
            setOnClickListener {
                convoStatus.text = "Listening…"
                com.zachery.omnidevient.voice.VoiceActions.listenOnce(this@MainActivity) { outcome ->
                    ticker.post {
                        if (outcome.heard.isNotEmpty()) appendConvo("You", outcome.heard)
                        appendConvo("Omnidevient", outcome.result)
                        convoStatus.text = ""
                        renderConversation()
                        refreshBrainLine()
                    }
                }
            }
        }
        row.addView(speak)
        wrap.addView(row)
        convoStatus = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(6), 0, 0)
        }
        wrap.addView(convoStatus)
        // Feedback while testing (his order 2026-11-29): an entry on
        // the face itself — the panel lives in Hands → System.
        val callBtn = Button(this).apply {
            text = "Call or video-chat with Omni"
            minHeight = dp(56)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, com.zachery.omnidevient.call.CallActivity::class.java))
            }
        }
        wrap.addView(callBtn)
        val feedbackBtn = Button(this).apply {
            text = "Give feedback on Omni"
            minHeight = dp(52)
            setOnClickListener { showLayer(5) }
        }
        wrap.addView(feedbackBtn)
        return wrap
    }

    private fun convoLines(): MutableList<Pair<String, String>> {
        val raw = getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_CONVO, "") ?: ""
        if (raw.isEmpty()) return mutableListOf()
        return raw.split("\n").filter { it.contains("|") }.map {
            val cut = it.indexOf('|')
            it.substring(0, cut) to it.substring(cut + 1)
        }.toMutableList()
    }

    private fun appendConvo(who: String, text: String) {
        val lines = convoLines()
        lines.add(who to text.replace("\n", " "))
        while (lines.size > 50) lines.removeAt(0)
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_CONVO, lines.joinToString("\n") { "${it.first}|${it.second}" })
            .apply()
    }

    private fun renderConversation() {
        if (!::convoBody.isInitialized) return
        convoBody.removeAllViews()
        val lines = convoLines()
        if (lines.isEmpty()) {
            convoBody.addView(bodyText("Talk to Omni. Ask a question, or say what you want done — " +
                "Omni understands, does it, and answers here. Everything else lives under Hands."))
        }
        for ((who, text) in lines) {
            convoBody.addView(convoBubble(who, text))
        }
    }

    /**
     * One conversation bubble, plain-word hierarchy (visual
     * bundle 2026-12-13): who-label overline, headline state in
     * ink (never an accent-coloured wall), and the full detail
     * behind a tap when the answer runs long (FaceText.split).
     */
    private fun convoBubble(who: String, text: String): View {
        val split = FaceText.split(text)
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassBg(palette.surface, 150)
            setPadding(dp(14), dp(10), dp(14), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        card.addView(TextView(this).apply {
            this.text = who.uppercase()
            textSize = OmniTokens.TYPE_OVERLINE
            letterSpacing = 0.08f
            setTextColor(palette.muted)
        })
        card.addView(TextView(this).apply {
            this.text = split.headline
            textSize = OmniTokens.TYPE_BODY
            setLineSpacing(0f, 1.25f)
            setTextColor(palette.text)
            setPadding(0, dp(2), 0, 0)
        })
        if (split.hasDetail) {
            val detail = TextView(this).apply {
                this.text = split.detail
                textSize = OmniTokens.TYPE_BODY_SM
                setLineSpacing(0f, 1.3f)
                setTextColor(palette.muted)
                setPadding(0, dp(6), 0, 0)
                visibility = View.GONE
            }
            val toggle = TextView(this).apply {
                this.text = "Show the rest"
                textSize = OmniTokens.TYPE_BODY_SM
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(palette.accent)
                minHeight = dp(OmniTokens.TOUCH_MIN_DP)
                gravity = android.view.Gravity.CENTER_VERTICAL
                setOnClickListener {
                    val open = detail.visibility == View.VISIBLE
                    detail.visibility = if (open) View.GONE else View.VISIBLE
                    this.text = if (open) "Show the rest" else "Show less"
                }
            }
            card.addView(toggle)
            card.addView(detail)
        }
        return card
    }

    // ---------- the prospect strip: contextual, pre-filled ----------

    /**
     * Generate this moment's prospects off the main thread (their
     * current values are read through the broker-backed organs)
     * and render them as cards. Called on resume, on state change,
     * and after actions — never on a timer (the no-repetition law).
     */
    private fun renderProspects() {
        if (!::prospectBody.isInitialized || prospectsGenerating) return
        prospectsGenerating = true
        Thread {
            val list = try { Prospects.generate(this@MainActivity) } catch (e: Exception) { emptyList() }
            ticker.post {
                prospectsGenerating = false
                if (!::prospectBody.isInitialized) return@post
                prospectBody.removeAllViews()
                for (p in list) prospectBody.addView(prospectCard(p))
            }
        }.start()
    }

    private fun prospectCard(p: Prospects.Prospect): View {
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = glassBg(palette.surface, 150)
            setPadding(dp(12), dp(10), dp(12), dp(10))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(4), 0, dp(4)) }
        }
        card.addView(TextView(this).apply {
            text = p.title
            textSize = 16f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        })
        card.addView(TextView(this).apply {
            text = p.hint
            textSize = 13f
            setTextColor(palette.muted)
        })
        val result = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.text)
            setPadding(0, dp(4), 0, 0)
        }
        val undo = Button(this).apply {
            text = "Undo"
            visibility = View.GONE
            setOnClickListener {
                result.text = "Putting it back…"
                Thread {
                    val r = try { p.undo(this@MainActivity) } catch (e: Exception) { "FAILED: ${e.message}" }
                    ticker.post { result.text = plainResult(r); visibility = View.GONE; renderProspects() }
                }.start()
            }
        }
        fun applied(r: String) {
            result.text = plainResult(r)
            if (r.startsWith("OK")) undo.visibility = View.VISIBLE
        }
        when (p.kind) {
            Prospects.Kind.SLIDER -> {
                val valueLine = TextView(this).apply {
                    textSize = 14f
                    setTextColor(palette.text)
                    text = "Now ${p.steps[p.currentIndex]}" +
                        (if (p.suggestedIndex != p.currentIndex) " — Omni suggests ${p.steps[p.suggestedIndex]}" else "")
                }
                card.addView(valueLine)
                val bar = SeekBar(this).apply {
                    max = p.steps.size - 1
                    progress = p.currentIndex
                    minHeight = dp(48)
                    setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                        override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                            if (fromUser) valueLine.text = "Set to ${p.steps[progress]}" +
                                (if (p.suggestedIndex != progress) " — Omni suggests ${p.steps[p.suggestedIndex]}" else "")
                        }
                        override fun onStartTrackingTouch(sb: SeekBar?) { }
                        override fun onStopTrackingTouch(sb: SeekBar?) {
                            val idx = sb?.progress ?: p.currentIndex
                            if (idx == p.currentIndex) { valueLine.text = "Now ${p.steps[idx]}"; return }
                            result.text = "Applying…"
                            Thread {
                                val r = try { p.apply(this@MainActivity, idx, false) } catch (e: Exception) { "FAILED: ${e.message}" }
                                ticker.post { applied(r) }
                            }.start()
                        }
                    })
                }
                card.addView(bar)
            }
            Prospects.Kind.SWITCH -> {
                val sw = Switch(this).apply {
                    text = "${if (p.currentOn) "On" else "Off"} now" +
                        (if (p.suggestedOn != p.currentOn) " — Omni suggests ${if (p.suggestedOn) "on" else "off"}" else "")
                    textSize = 14f
                    setTextColor(palette.text)
                    minHeight = dp(48)
                    isChecked = p.currentOn
                    setOnCheckedChangeListener { _, on ->
                        result.text = "Applying…"
                        Thread {
                            val r = try { p.apply(this@MainActivity, 0, on) } catch (e: Exception) { "FAILED: ${e.message}" }
                            ticker.post { applied(r) }
                        }.start()
                    }
                }
                card.addView(sw)
            }
            Prospects.Kind.ACTION -> {
                val b = Button(this).apply {
                    text = "Do it now"
                    minHeight = dp(52)
                    setOnClickListener {
                        result.text = "Working…"
                        Thread {
                            val r = try { p.apply(this@MainActivity, 0, false) } catch (e: Exception) { "FAILED: ${e.message}" }
                            ticker.post { applied(r) }
                        }.start()
                    }
                }
                card.addView(b)
            }
        }
        card.addView(result)
        card.addView(undo)
        Glass.glassify(card, palette)
        return card
    }

    /**
     * An organ's raw result ("OK: …" / "FAILED: …") in plain
     * words for the face (v2.8.0 reword): "Done — …" when it
     * worked, "Didn't work — …" when it didn't. The raw form
     * stays in the rooms built for it (developer options, console).
     */
    private fun plainResult(r: String): String = when {
        r.startsWith("OK: ") -> "Done — " + r.removePrefix("OK: ")
        r == "OK" -> "Done"
        r.startsWith("FAILED: ") -> "Didn't work — " + r.removePrefix("FAILED: ")
        r.startsWith("FAILED") -> "Didn't work — " + r.removePrefix("FAILED").trim(' ', ':', '—')
        else -> r
    }

    // ---------- hands: the one workbench (2026-12-02) ----------

    private fun handsLayer(): View {
        val scroll = ScrollView(this)
        handsBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(handsBody)
        return scroll
    }

    private fun renderHands() {
        if (!::handsBody.isInitialized) return
        handsBody.removeAllViews()
        handsBody.addView(bodyText("Everything Omni can do, in one place. Talk is where you ask — " +
            "this is where you do things by hand."))

        handsBody.addView(headText("Brain — the mind on this phone"))
        brainState = TextView(this).apply {
            textSize = 15f
            setTextColor(palette.text)
            setPadding(0, dp(4), 0, dp(4))
        }
        handsBody.addView(brainState)
        val brain = com.zachery.omnidevient.brain.Brain
        brainState.text = "Checking…"
        Thread {
            val h = brain.health(this@MainActivity)
            ticker.post { if (::brainState.isInitialized) brainState.text = h }
        }.start()
        val wake = Button(this).apply {
            text = "Wake / re-check the brain"
            minHeight = dp(52)
            setOnClickListener {
                brainState.text = "Checking…"
                Thread {
                    val h = brain.health(this@MainActivity)
                    ticker.post { if (::brainState.isInitialized) brainState.text = h; refreshBrainLine() }
                }.start()
            }
        }
        handsBody.addView(wake)
        val brainToggle = CheckBox(this).apply {
            text = "Brain on — when it's off, Omni only follows exact commands"
            isChecked = brain.enabled(this@MainActivity)
            setTextColor(palette.text)
            setOnCheckedChangeListener { _, on ->
                brain.setEnabled(this@MainActivity, on)
                refreshBrainLine()
            }
        }
        handsBody.addView(brainToggle)
        handsBody.addView(bodyText("Which model answers:"))
        val modelSpinner = Spinner(this)
        handsBody.addView(modelSpinner)
        Thread {
            val held = brain.models()
            ticker.post {
                if (held.isNotEmpty()) {
                    modelSpinner.adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, held)
                    val pick = brain.pickedModel(this@MainActivity)
                    val idx = held.indexOf(if (pick.isNotEmpty()) pick else brain.resolveModel(this@MainActivity))
                    if (idx >= 0) modelSpinner.setSelection(idx)
                }
            }
        }.start()
        val useModel = Button(this).apply {
            text = "Use this model"
            minHeight = dp(52)
            setOnClickListener {
                val m = modelSpinner.selectedItem?.toString().orEmpty()
                if (m.isNotEmpty()) {
                    brain.setPickedModel(this@MainActivity, m)
                    brainState.text = "Now using $m — from your next message."
                    refreshBrainLine()
                }
            }
        }
        handsBody.addView(useModel)

        // Brain runtime preference (v2.6.0): which on-device
        // runtime answers — the NPU lane (llama.cpp HTP), Ollama,
        // or auto (NPU first, Ollama fallback). Apply -> readback:
        // the line below states the pref AND the runtime a think
        // would actually use right now.
        handsBody.addView(bodyText("How answers are made on this phone:"))
        val runtimeState = bodyText("Checking…")
        fun refreshRuntime() {
            Thread {
                val pref = brain.runtimePref(this@MainActivity)
                val active = brain.activeRuntime(this@MainActivity)
                ticker.post {
                    val prefWord = when (pref) {
                        "llama" -> "the fast engine"
                        "ollama" -> "Ollama"
                        else -> "automatic"
                    }
                    runtimeState.text = "Your choice: $prefWord · answering now: ${brain.runtimeName(active)}" +
                        " · the fast engine is ${if (brain.llamaUp()) "awake" else "asleep"}"
                }
            }.start()
        }
        refreshRuntime()
        val runtimeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((label, pref) in listOf("Auto" to "auto", "Fast engine" to "llama", "Ollama" to "ollama")) {
            val b = Button(this).apply {
                text = label
                minHeight = dp(52)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    brain.setRuntimePref(this@MainActivity, pref)
                    if (pref != "ollama") brain.ensureLlamaServer(this@MainActivity)
                    refreshRuntime()
                    refreshBrainLine()
                }
            }
            runtimeRow.addView(b)
        }
        handsBody.addView(runtimeRow)
        handsBody.addView(runtimeState)

        handsBody.addView(headText("The workbench"))
        fun door(label: String, target: Int) {
            val b = Button(this).apply {
                text = label
                minHeight = dp(56)
                setOnClickListener { showLayer(target) }
            }
            handsBody.addView(b)
        }
        door("The Forge — shape the phone, its apps and its look", 3)
        door("System — apps, permissions and settings", 5)
        door("Jobs — background work Omni is carrying", 4)
        door("Settings — connection, display, tweaks and look", 1)
        door("Developer options — checks, scripts and commands", 2)
        val consoleBtn = Button(this).apply {
            text = "Open the developer console"
            minHeight = dp(56)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, com.zachery.omnidevient.console.ConsoleActivity::class.java))
            }
        }
        handsBody.addView(consoleBtn)
        val crownBtn = Button(this).apply {
            text = "Crown — Device Owner, lending and transfer-back"
            minHeight = dp(56)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, com.zachery.omnidevient.crown.CrownActivity::class.java))
            }
        }
        handsBody.addView(crownBtn)
        handsBody.addView(bodyText("Back to the conversation any time with “Talk to Omni” below. " +
            "Nothing in here runs by itself — every act is one you start."))
    }

    // ---------- dashboard layer (F2 pages) ----------

    private fun dashboardLayer(): View {
        val scroll = ScrollView(this)
        dashBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(dashBody)
        return scroll
    }

    private fun renderDashboard() {
        if (!::dashBody.isInitialized) return
        dashBody.removeAllViews()
        dashBody.addView(headText("Connection"))
        dashBody.addView(bodyText(linkSentence()))
        // F6: plain reason on the face; the detail is one tap down.
        val err = BeingState.plainError
        if (err != null) {
            dashBody.addView(bodyText("Needs attention: $err"))
            val detail = bodyText("")
            detail.visibility = View.GONE
            dashBody.addView(detail)
            val showDetail = Button(this).apply {
                text = "Show technical detail for this problem"
                setOnClickListener {
                    detail.text = "link=${BeingState.link.name} lastResult=${BeingState.lastBeatResult} " +
                        "node=${HubClient.NODE_ID} at 127.0.0.1:18443"
                    detail.visibility = View.VISIBLE
                }
            }
            dashBody.addView(showDetail)
        }
        val secretFile = File(getExternalFilesDir(null), "hub_secret")
        dashBody.addView(bodyText("Link key: ${if (secretFile.isFile) "saved on this phone" else "not saved yet"}"))

        dashBody.addView(headText("Battery and version"))
        val bm = getSystemService(BatteryManager::class.java)
        val pct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        dashBody.addView(bodyText("Battery: $pct%"))
        val vn = try { packageManager.getPackageInfo(packageName, 0).versionName } catch (e: Exception) { "?" }
        dashBody.addView(bodyText("Omni version $vn"))

        dashBody.addView(headText("What's fitted"))
        dashBody.addView(bodyText("What Omni may do: ${OrganState.authority}"))
        dashBody.addView(bodyText("Background shell: ${OrganState.broker}"))
        dashBody.addView(bodyText("Ways in: ${OrganState.door}"))
        dashBody.addView(bodyText("Voice: ${OrganState.voice}"))
        dashBody.addView(bodyText("How answers are built: ${OrganState.pipeline}"))
        dashBody.addView(bodyText("Hands on screens: ${OrganState.hands}"))
        dashBody.addView(bodyText("Gestures: ${OrganState.gestures}"))
        dashBody.addView(bodyText("Routines: ${OrganState.routines}"))
        dashBody.addView(bodyText("Editor: ${OrganState.editor}"))
        dashBody.addView(bodyText("Developer console: ${OrganState.console}"))
        dashBody.addView(bodyText("These settings pages: ${OrganState.dashboard}"))

        dashBody.addView(headText("Ways in — detail"))
        for (channel in com.zachery.omnidevient.door.DoorBoard.evaluate(this)) {
            dashBody.addView(bodyText("${channel.name}: ${channel.state.replace('_', ' ').lowercase()}"))
        }

        // F2 tweak pages: every writable row carries its own
        // apply/revert smart commands, wired to the registry.
        val pages = com.zachery.omnidevient.dashboard.TweakRegistry.ROWS.map { it.page }.distinct()
        for (page in pages) {
            dashBody.addView(headText("Tweaks — $page"))
            for (row in com.zachery.omnidevient.dashboard.TweakRegistry.ROWS.filter { it.page == page }) {
                // The face shows the plain name only (v2.8.0): the
                // setting's namespace, key and rung are metadata —
                // they live in the registry and the console.
                dashBody.addView(bodyText(row.label))
                val result = bodyText("")
                dashBody.addView(result)
                val rowBtns = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
                val apply = Button(this).apply {
                    text = "Apply: ${row.label}"
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        result.text = "Applying…"
                        Thread {
                            val r = com.zachery.omnidevient.dashboard.TweakRegistry.apply(row)
                            ticker.post { result.text = r }
                        }.start()
                    }
                }
                rowBtns.addView(apply)
                val revert = Button(this).apply {
                    text = "Undo: ${row.label}"
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    setOnClickListener {
                        result.text = "Reverting…"
                        Thread {
                            val r = com.zachery.omnidevient.dashboard.TweakRegistry.revert(row)
                            ticker.post { result.text = r }
                        }.start()
                    }
                }
                rowBtns.addView(revert)
                dashBody.addView(rowBtns)
            }
        }

        dashBody.addView(headText("Look — tap a theme to use it"))
        val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (p in Themes.ALL) {
            val b = Button(this).apply {
                text = p.name
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    Themes.set(this@MainActivity, p.name)
                    recreate()
                }
            }
            themeRow.addView(b)
        }
        dashBody.addView(themeRow)

        dashBody.addView(headText("Controls"))
        val restart = Button(this).apply {
            text = "Restart the connection"
            setOnClickListener {
                EngineService.stop(this@MainActivity)
                HubClient.retryAfterAuthFailure()
                EngineService.start(this@MainActivity)
            }
        }
        dashBody.addView(restart)
        val openEditor = Button(this).apply {
            text = "Open the editor"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, com.zachery.omnidevient.editor.EditorActivity::class.java))
            }
        }
        dashBody.addView(openEditor)
        val openPowers = Button(this).apply {
            text = "Open the Forge"
            setOnClickListener { showLayer(3) }
        }
        dashBody.addView(openPowers)
        val onboard = Button(this).apply {
            text = "See the first-run walk again"
            setOnClickListener {
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putBoolean(KEY_ONBOARDED, false).apply()
                startActivity(Intent(this@MainActivity, OnboardingActivity::class.java))
                finish()
            }
        }
        dashBody.addView(onboard)
        dashBody.addView(bodyText("The developer console stays hidden on purpose — five taps on the title at the top opens it."))
    }

    // ---------- commands layer (every command & script as an input) ----------

    private data class CmdEntry(val label: String, val state: String, val run: (Context) -> String)

    private fun commandsLayer(): View {
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        cmdBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(cmdBody)
        wrap.addView(scroll)
        cmdStatus = TextView(this).apply {
            textSize = 13f
            setTextColor(palette.muted)
            setPadding(0, dp(8), 0, 0)
            text = "Every command the being owns is an input here. Running one shows its result."
        }
        wrap.addView(cmdStatus)
        renderCommands()
        return wrap
    }

    private fun probeEntry(label: String, state: String, action: String) =
        CmdEntry(label, state) { ctx ->
            com.zachery.omnidevient.probe.ProbeDispatch.run(ctx, action)
            "$label — ran. The result is saved on this phone."
        }

    private fun renderCommands() {
        if (!::cmdBody.isInitialized) return
        cmdBody.removeAllViews()
        val pr = com.zachery.omnidevient.probe.ProbeReceiver
        val entries = listOf(
            probeEntry("Run authority probe (E3)", OrganState.authority, pr.ACTION_E3),
            probeEntry("Run broker probe (E2)", OrganState.broker, pr.ACTION_E2),
            probeEntry("Run broker self-start probe", OrganState.broker, pr.ACTION_E2S),
            probeEntry("Run door board probe", OrganState.door, pr.ACTION_DOOR),
            probeEntry("Fit door channels", OrganState.door, pr.ACTION_DOORFIT),
            probeEntry("Run voice gate self-test", OrganState.voice, pr.ACTION_VOICE),
            probeEntry("Run response pipeline probe", OrganState.pipeline, pr.ACTION_PIPE),
            probeEntry("Run fused-reading probe (H1/H2)", OrganState.hands, pr.ACTION_HANDS),
            probeEntry("Run gesture compiler probe (H4)", OrganState.gestures, pr.ACTION_GEST),
            probeEntry("Run routines proof (H5)", OrganState.routines, pr.ACTION_ROUTINES),
            probeEntry("Run editor + Termux build proof (F4)", OrganState.editor, pr.ACTION_EDITOR),
            probeEntry("Run dashboard tweak proof (F2)", OrganState.dashboard, pr.ACTION_DASH),
            probeEntry("Run console self-proof (F5)", OrganState.console, pr.ACTION_CONSOLE),
            probeEntry("Rebuild the powers registry", "the tattoo (evidence strip)", pr.ACTION_POWERS),
            probeEntry("Run the Forge proof (editor + toolkit forks)", "The Forge", pr.ACTION_FORGE),
            probeEntry("Run the chains proof (100 linked operations)", "Chain operations", pr.ACTION_CHAINS),
            probeEntry("Run the brain proof (on-device mind)", "The Brain (E1)", pr.ACTION_BRAIN),
            CmdEntry("Reconnect the background shell", OrganState.broker) {
                com.zachery.omnidevient.broker.BrokerClient.attach()
                "Background shell: ${if (com.zachery.omnidevient.broker.BrokerClient.isGranted()) "connected" else "not connected"}"
            },
            CmdEntry("Restart the connection", "the link") {
                EngineService.stop(it)
                HubClient.retryAfterAuthFailure()
                EngineService.start(it)
                "Connection restarted"
            },
            probeEntry("Run accessibility engine proof (A)", "Dream State A", pr.ACTION_A11Y),
            probeEntry("Run system manager proof (C)", "Dream State C", pr.ACTION_SYSTEM),
            probeEntry("Run fold-in proof (D)", "Dream State D", pr.ACTION_FOLD),
            probeEntry("Run crown status proof (E)", "Dream State E", pr.ACTION_CROWN),
            probeEntry("Run cross-app proof — hands on Settings (every-app A)", "Dream State A+", pr.ACTION_XAPP),
            probeEntry("Run resource manager proof", "Load & resources", pr.ACTION_RESOURCE),
            probeEntry("Run voice actions proof", "Voice actions", pr.ACTION_VOICEACT),
            probeEntry("Run call router proof", "Call & video", pr.ACTION_CALL),
            probeEntry("Run lane health proof", "Resilience", pr.ACTION_HEALTH),
            CmdEntry("Run the FULL check suite (every part, one run)", "Self-verification harness") { ctx ->
                com.zachery.omnidevient.probe.Suite.run(ctx)
                "Suite ran — every verdict is saved on this phone, read from each part's own evidence."
            },
            CmdEntry("Run script: start-broker.sh (restart the broker server)", "phone Termux home") { ctx ->
                com.zachery.omnidevient.editor.TermuxBridge.run(
                    ctx,
                    "/data/data/com.termux/files/usr/bin/sh",
                    arrayOf("/data/data/com.termux/files/home/start-broker.sh"),
                    "/data/data/com.termux/files/home",
                    "Omnidevient: restart broker server"
                )
            },
            CmdEntry("Open the editor", OrganState.editor) {
                startActivity(Intent(this, com.zachery.omnidevient.editor.EditorActivity::class.java))
                "Editor opened"
            },
            CmdEntry("Open the gesture surface", OrganState.gestures) {
                startActivity(Intent(this, com.zachery.omnidevient.door.GestureActivity::class.java))
                "Gesture surface opened"
            }
        )
        for (e in entries) {
            val b = Button(this).apply {
                text = e.label
                setOnClickListener {
                    cmdStatus.text = "Running: ${e.label}…"
                    Thread {
                        val r = try { e.run(this@MainActivity) } catch (ex: Exception) {
                            "failed: ${ex.javaClass.simpleName}: ${ex.message}"
                        }
                        ticker.post { cmdStatus.text = r }
                    }.start()
                }
            }
            cmdBody.addView(b)
            cmdBody.addView(bodyText(e.state))
        }
        cmdBody.addView(bodyText("Not an input, on purpose: the developer console (hidden gate — five taps on the title), " +
            "and the VM-side build.sh (it runs on the builder's machine, not on this phone)."))

        // ---------- the command catalogue (his order, 2026-11-30) ----------
        // Every catalogue command shows its details BEFORE it runs:
        // what it does, the authority rung it needs, and the
        // readback that verifies it. Running it executes for real
        // (broker shell / CLI-API / intent / Termux routes) and the
        // status line shows the readback, never a bare "done".
        cmdBody.addView(headText("Command catalogue — details, then execution"))
        for (c in com.zachery.omnidevient.commands.Catalog.COMMANDS) {
            cmdBody.addView(headText(c.name))
            cmdBody.addView(bodyText("${c.details}\nNeeds: ${c.rung}. Verified by: ${c.readback}."))
            val b = Button(this).apply {
                text = "Run: ${c.name}"
                minHeight = dp(52)
                setOnClickListener {
                    cmdStatus.text = "Running: ${c.name}…"
                    Thread {
                        val r = try { c.run(this@MainActivity) } catch (ex: Exception) {
                            "failed: ${ex.javaClass.simpleName}: ${ex.message}"
                        }
                        ticker.post { cmdStatus.text = "${c.name} — $r" }
                    }.start()
                }
            }
            cmdBody.addView(b)
        }
    }

    // ---------- system layer (Dream State C: the resource handover) ----------

    private fun systemLayer(): View {
        val scroll = ScrollView(this)
        sysBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(sysBody)
        return scroll
    }

    private fun renderSystem() {
        if (!::sysBody.isInitialized) return
        sysBody.removeAllViews()
        val sm = com.zachery.omnidevient.system.SystemManager
        val crown = com.zachery.omnidevient.system.Crown
        sysBody.addView(headText("System — the phone, managed from here"))
        val status = bodyText("Reading state…")
        sysBody.addView(status)
        Thread {
            val a11y = com.zachery.omnidevient.door.A11yEngine.isBound()
            val broker = com.zachery.omnidevient.broker.BrokerClient.isGranted()
            val isOwner = crown.isOwner(this)
            val isAdmin = crown.isAdminActive(this)
            val apps = sm.listApps(this, includeSystem = false).size
            ticker.post {
                status.text = "Omni can see and tap the screen: ${if (a11y) "yes" else "no"}\n" +
                    "Background shell: ${if (broker) "connected" else "not connected"}\n" +
                    "Apps Omni can see: $apps\n" +
                    "Phone-owner control: ${if (isOwner) "Omni holds it" else "another app holds it"} · Omni's admin: ${if (isAdmin) "on" else "off"}"
            }
        }.start()

        val result = bodyText("")
        sysBody.addView(result)
        fun act(label: String, work: () -> String) {
            val b = Button(this).apply {
                text = label
                minHeight = dp(52)
                setOnClickListener {
                    result.text = "Working: $label…"
                    Thread {
                        val r = try { work() } catch (e: Exception) { "failed: ${e.message}" }
                        ticker.post { result.text = r }
                    }.start()
                }
            }
            sysBody.addView(b)
        }

        // Inline-result act (leg-check glitch fix, 2026-12-29):
        // the shared `result` view sits at the TOP of this scroll;
        // writing "Working…"/the answer there expanded it and
        // shifted the whole page under his finger — the button
        // jumped away and the screen looked like it shut down.
        // Here the result lives directly under its button with
        // reserved height, so a tap changes text in place: no
        // layout shift, no scroll jump, no finish. Work runs on
        // a background thread; Throwable (not just Exception) is
        // caught so a class-load Error can never kill silently.
        fun actInline(label: String, work: () -> String) {
            val out = bodyText("Not checked yet this visit.")
            out.minHeight = dp(72)
            val b = Button(this).apply {
                text = label
                minHeight = dp(52)
                setOnClickListener {
                    if (!isEnabled) return@setOnClickListener
                    isEnabled = false
                    out.text = "Working: $label…"
                    Thread {
                        val r = try { work() } catch (t: Throwable) {
                            "failed: ${t.javaClass.simpleName}: ${t.message}"
                        }
                        ticker.post {
                            if (!isFinishing && !isDestroyed) {
                                out.text = r
                                isEnabled = true
                            }
                        }
                    }.start()
                }
            }
            sysBody.addView(b)
            sysBody.addView(out)
        }

        act("Make sure Omni's screen access is on") {
            val r = sm.ensureOwnAccessibility(this); "${if (r.ok) "OK" else "HELD"}: ${r.detail}"
        }
        act("Read the screen now") {
            val read = com.zachery.omnidevient.door.A11yEngine.readCurrent(this)
            val fg = read.optString("foregroundPkg")
            "On screen: ${if (fg.isNotEmpty()) fg else "no app in front"} — ${read.optInt("elementCount")} tappable things. " +
                "The full read is saved on this phone."
        }
        act("Open Omni's app settings") {
            val i = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
                .setData(android.net.Uri.parse("package:$packageName"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(i)
            "Omni's settings opened — if Android asks, use the ⋮ menu there to allow restricted settings."
        }
        act("Launch Ziggster Assist") {
            val r = sm.launchApp(this, "com.zachery.ziggyassist"); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
        }
        act("Who holds phone-owner control") {
            val s = crown.status(this)
            "Omni's admin: ${if (s.optBoolean("isAdminActive")) "on" else "off"} · " +
                "Phone owner: ${if (s.optBoolean("isDeviceOwner")) "Omni" else "another app"}. " +
                "The full system detail is in the developer console."
        }

        sysBody.addView(headText("Tap an element by its label"))
        val tapInput = EditText(this).apply {
            hint = "Element label, e.g. a button's text"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
        }
        sysBody.addView(tapInput)
        val tapBtn = Button(this).apply {
            text = "Tap it (verified by re-read)"
            minHeight = dp(52)
            setOnClickListener {
                val q = tapInput.text.toString().trim()
                if (q.isNotEmpty()) {
                    result.text = "Tapping '$q'…"
                    Thread {
                        val r = sm.uiClick(this@MainActivity, q)
                        ticker.post { result.text = "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
                    }.start()
                }
            }
        }
        sysBody.addView(tapBtn)

        sysBody.addView(headText("Fire an intent action"))
        val actionInput = AutoCompleteTextView(this).apply {
            hint = "Action, e.g. android.settings.SETTINGS"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, actionInput) { com.zachery.omnidevient.viewpoint.LivePicks.intentActions() }
        sysBody.addView(actionInput)
        val fireBtn = Button(this).apply {
            text = "Fire it (verified by resumed activity)"
            minHeight = dp(52)
            setOnClickListener {
                val a = actionInput.text.toString().trim()
                if (a.isNotEmpty()) {
                    result.text = "Firing $a…"
                    Thread {
                        val r = sm.fireAction(this@MainActivity, a)
                        ticker.post { result.text = "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
                    }.start()
                }
            }
        }
        sysBody.addView(fireBtn)
        sysBody.addView(bodyText("App and permission changes run from here and from the developer " +
            "console — each one is checked after it runs."))

        // ---------- lane health & learning (gap order, 2026-11-30) ----------
        sysBody.addView(headText("Connections — what is up, what is down, and why"))
        actInline("Check every leg now") {
            com.zachery.omnidevient.system.LaneHealth.statusText(this)
        }
        actInline("Recover what can be recovered (no tap of yours needed)") {
            com.zachery.omnidevient.system.LaneHealth.recover(this)
        }
        // ---------- trackball button mapping (his order 2026-12-29) ----------
        // Fellowes FDM-G60 (0680:0002). Live values, preview, apply,
        // readback. Additive mechanism named on the face: the mapped
        // action adds to the click, the click itself still lands.
        sysBody.addView(headText("Trackball buttons — Fellowes Micro Trac"))
        val tb = com.zachery.omnidevient.hands.TrackballMap
        val tbc = com.zachery.omnidevient.hands.TrackballCore
        val tbStatus = bodyText("Reading trackball state…")
        tbStatus.minHeight = dp(72)
        sysBody.addView(tbStatus)
        sysBody.addView(bodyText(
            "Tap a button row to cycle its action. Preview fires it once. " +
            "Apply makes it work everywhere. Honest limit: a mapped action " +
            "adds to the click — Android will not let Omni swallow the " +
            "click itself, so Default is best for the left button."))
        fun tbRefresh() {
            Thread {
                val s = try { tb.status(this) } catch (t: Throwable) {
                    "trackball status failed: ${t.message}"
                }
                ticker.post { if (!isFinishing && !isDestroyed) tbStatus.text = s }
            }.start()
        }
        for (code in tbc.BUTTONS) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }
            val cycleBtn = Button(this).apply {
                minHeight = dp(52)
                text = "${tbc.buttonName(code)}: ${tb.load(this@MainActivity).actionFor(code).label} (tap to change)"
                setOnClickListener {
                    val cur = tb.load(this@MainActivity)
                    val acts = com.zachery.omnidevient.hands.TrackballCore.Action.values()
                    val next = acts[(cur.actionFor(code).ordinal + 1) % acts.size]
                    val saved = tb.save(this@MainActivity, cur.with(code, next))
                    text = "${tbc.buttonName(code)}: ${saved.actionFor(code).label} (tap to change)"
                    tbStatus.text = "Saved and read back: ${saved.describe()}\n" +
                        "Tap Apply to make it live everywhere, Preview to try it once."
                }
            }
            val previewBtn = Button(this).apply {
                minHeight = dp(52)
                text = "Preview"
                setOnClickListener {
                    val a = tb.load(this@MainActivity).actionFor(code)
                    tbStatus.text = "Previewing ${a.label}…"
                    Thread {
                        val r = try { tb.preview(a) } catch (t: Throwable) {
                            "preview failed: ${t.message}"
                        }
                        ticker.post {
                            if (!isFinishing && !isDestroyed) tbStatus.text = r
                        }
                    }.start()
                }
            }
            row.addView(cycleBtn, LinearLayout.LayoutParams(0,
                LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(previewBtn)
            sysBody.addView(row)
        }
        actInline("Apply trackball mapping everywhere") { tb.apply(this) }
        actInline("Stop trackball mapping (plain Android buttons)") { tb.stop(this) }
        actInline("Read trackball state now") { tb.status(this) }
        tbRefresh()
        // ---------- learning memory v2 (design §3.5) ----------
        // Reviewable, confirmable, erasable — every control
        // applies and reads back; erases are two-step.
        sysBody.addView(headText("What Omni has learned"))
        val ls = com.zachery.omnidevient.core.LearnedStore
        val memSummary = bodyText("Reading the learned record…")
        sysBody.addView(memSummary)
        val memResult = bodyText("")
        val memList = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        var memFilter: String? = null
        fun renderMemory() {
            Thread {
                val counts = ls.countByType(this@MainActivity)
                val unconfirmed = ls.unconfirmedCorrections(this@MainActivity).size
                val rows = ls.recentEntries(this@MainActivity, memFilter, 12)
                ticker.post {
                    memSummary.text = "Saved on this phone only — Results of acts: ${counts["outcome"] ?: 0} · " +
                        "Saved flows: ${counts["flow"] ?: 0} · Approvals: ${counts["routine-approval"] ?: 0} · " +
                        "Corrections: ${counts["correction"] ?: 0} ($unconfirmed waiting for your OK)"
                    memList.removeAllViews()
                    if (rows.isEmpty()) memList.addView(bodyText("Nothing here yet."))
                    for (e in rows) {
                        val key = e.optString("key"); val atMs = e.optLong("atMs")
                        val typeWord = when (ls.typeOf(e)) {
                            "outcome" -> "Result"
                            "flow" -> "Flow"
                            "routine-approval" -> "Approval"
                            "correction" -> "Correction"
                            else -> "Note"
                        }
                        val waiting = ls.typeOf(e) == "correction" && !e.optBoolean("verified")
                        val shown = e.optString("detail").take(100).ifEmpty { key }
                        memList.addView(bodyText("$typeWord${if (waiting) " — waiting for your OK" else ""}: $shown"))
                        val rowBtns = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.HORIZONTAL }
                        if (ls.typeOf(e) == "correction" && !e.optBoolean("verified")) {
                            val confirmBtn = Button(this@MainActivity).apply {
                                text = "Confirm this correction"
                                minHeight = dp(48)
                                setOnClickListener {
                                    Thread {
                                        val okConfirm = ls.confirmCorrection(this@MainActivity, atMs)
                                        val hit = ls.correctionFor(this@MainActivity, ls.normalize(key), emptyList()) != null
                                        ticker.post {
                                            memResult.text = if (okConfirm && hit)
                                                "Confirmed — this now suppresses: $key (read back from the gate)."
                                            else "FAILED: the confirmation did not read back."
                                            renderMemory()
                                        }
                                    }.start()
                                }
                            }
                            rowBtns.addView(confirmBtn)
                        }
                        var armed = false
                        val eraseBtn = Button(this@MainActivity).apply {
                            text = "Erase this one"
                            minHeight = dp(48)
                            setOnClickListener {
                                if (!armed) {
                                    armed = true
                                    text = "Erase this one? Tap again"
                                } else {
                                    Thread {
                                        val before = ls.count(this@MainActivity)
                                        val removed = ls.eraseWhere(this@MainActivity, key, atMs)
                                        ticker.post {
                                            memResult.text = "Erased $removed entr${if (removed == 1) "y" else "ies"} — " +
                                                "memory count $before → ${ls.count(this@MainActivity)} (read back)."
                                            renderMemory()
                                        }
                                    }.start()
                                }
                            }
                        }
                        rowBtns.addView(eraseBtn)
                        memList.addView(rowBtns)
                    }
                    Glass.glassify(memList, palette)
                }
            }.start()
        }
        val filterRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((label, type) in listOf(
            "All" to null, "Corrections" to "correction", "Flows" to "flow",
            "Approvals" to "routine-approval", "Outcomes" to "outcome")) {
            val b = Button(this).apply {
                text = label
                minHeight = dp(48)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { memFilter = type; renderMemory() }
            }
            filterRow.addView(b)
        }
        sysBody.addView(filterRow)
        sysBody.addView(memList)
        sysBody.addView(memResult)
        renderMemory()
        sysBody.addView(bodyText("Teach a correction in your own words — it binds to the phrase you type, and it suppresses from the moment you add it:"))
        val corrInput = EditText(this).apply {
            hint = "e.g. never read my messages aloud"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
        }
        sysBody.addView(corrInput)
        val addCorr = Button(this).apply {
            text = "Add this correction"
            minHeight = dp(52)
            setOnClickListener {
                val words = corrInput.text.toString().trim()
                if (words.isEmpty()) {
                    memResult.text = "Type the correction first."
                } else {
                    Thread {
                        ls.recordCorrection(this@MainActivity, "phrase", words, words, "", words, "FORGE", verified = true)
                        val hit = ls.correctionFor(this@MainActivity, ls.normalize(words), emptyList()) != null
                        ticker.post {
                            memResult.text = if (hit) "Added and read back: the gate now matches \"$words\"."
                                else "FAILED: the correction did not read back."
                            corrInput.text.clear()
                            renderMemory()
                        }
                    }.start()
                }
            }
        }
        sysBody.addView(addCorr)
        fun twoStep(label: String, work: () -> String): Button {
            var armed = false
            return Button(this).apply {
                text = label
                minHeight = dp(52)
                setOnClickListener {
                    if (!armed) {
                        armed = true
                        text = "$label — tap again to confirm"
                    } else {
                        text = label
                        Thread {
                            val r = try { work() } catch (e: Exception) { "FAILED: ${e.message}" }
                            ticker.post { memResult.text = r; renderMemory() }
                        }.start()
                    }
                }
            }
        }
        val typeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for ((label, type) in listOf(
            "Erase outcomes" to "outcome", "Erase flows" to "flow",
            "Erase approvals" to "routine-approval", "Erase corrections" to "correction")) {
            val b = twoStep(label) {
                val removed = ls.eraseType(this@MainActivity, type)
                val after = ls.countByType(this@MainActivity)[type] ?: 0
                "Erased $removed — $type now at $after (read back)."
            }
            b.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            typeRow.addView(b)
        }
        sysBody.addView(typeRow)
        sysBody.addView(twoStep("Erase everything Omni has learned") {
            val removed = ls.eraseAllCount(this@MainActivity)
            if (removed >= 0) "Erased $removed entries. The learned record is empty (count read back: ${ls.count(this@MainActivity)}) — Omni starts learning again from your next verified action."
            else "FAILED: the learned file refused deletion"
        })
        act("Copy everything Omni has learned") {
            val text = ls.renderList(this, null, Int.MAX_VALUE)
            val cm = getSystemService(android.content.ClipboardManager::class.java)
            cm?.setPrimaryClip(android.content.ClipData.newPlainText("omnidevient-memory", text))
            "Copied ${text.length} characters of memory to the clipboard."
        }

        // ---------- voice actions (his order, 2026-11-30) ----------
        // Speak → intent → rung check → execute → readback →
        // spoken + shown confirmation. Ask-first actions park
        // here for his Confirm (conservative defaults; the Q3
        // weights themselves are his to set, untouched).
        sysBody.addView(headText("Voice actions — speak, and it acts with proof"))
        val vaStatus = bodyText(com.zachery.omnidevient.voice.VoiceActions.pendingAsk?.let { "Waiting for your word: $it" }
            ?: "Say a command from the catalogue — battery, storage, open settings, scroll, trim caches, force stop…")
        sysBody.addView(vaStatus)
        val vaListen = Button(this).apply {
            text = "Speak a command (one listening session)"
            minHeight = dp(52)
            setOnClickListener {
                vaStatus.text = "Listening… speak now"
                com.zachery.omnidevient.voice.VoiceActions.listenOnce(this@MainActivity) { o ->
                    ticker.post {
                        vaStatus.text = "Heard: \"${o.heard}\"\n${o.result}" +
                            (com.zachery.omnidevient.voice.VoiceActions.pendingAsk?.let { "\n\nWaiting for your word: $it" } ?: "")
                    }
                }
            }
        }
        sysBody.addView(vaListen)
        val vaConfirm = Button(this).apply {
            text = "Confirm the waiting voice action"
            minHeight = dp(52)
            setOnClickListener {
                vaStatus.text = "Running the confirmed action…"
                Thread {
                    val r = com.zachery.omnidevient.voice.VoiceActions.confirmPending(this@MainActivity)
                    ticker.post { vaStatus.text = r }
                }.start()
            }
        }
        sysBody.addView(vaConfirm)
        val vaCancel = Button(this).apply {
            text = "Cancel the waiting voice action"
            minHeight = dp(52)
            setOnClickListener { vaStatus.text = com.zachery.omnidevient.voice.VoiceActions.cancelPending(this@MainActivity) }
        }
        sysBody.addView(vaCancel)

        // ---------- load & resources (his order, 2026-11-30) ----------
        // Details before execution, on the face: each control's
        // text states what it does, the rung, and the risk; every
        // run reports its readback through the shared result line.
        sysBody.addView(headText("Load & resources — the manager"))
        sysBody.addView(bodyText("Read: battery, memory, how busy the phone is, and which app is in front. " +
            "Read-only — nothing changes."))
        act("Read the load now") {
            com.zachery.omnidevient.system.ResourceManager.readLoadText(this)
        }
        sysBody.addView(bodyText("Relief: clear app caches to free space. Apps rebuild their caches as " +
            "they run; nothing else is touched. The freed space is checked afterwards."))
        act("Trim caches (load relief)") {
            val r = com.zachery.omnidevient.system.ResourceManager.trimCaches(this)
            "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
        }
        val resPkg = AutoCompleteTextView(this).apply {
            hint = "Package name for the controls below, e.g. com.example.app"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, resPkg) { com.zachery.omnidevient.viewpoint.LivePicks.packageNames(it) }
        sysBody.addView(resPkg)
        sysBody.addView(bodyText("Force-stop ends that app right now — unsaved work in it is lost. " +
            "Disable makes the app disappear until you enable it again. Both are checked afterwards."))
        act("Force-stop that app") {
            val pkg = resPkg.text.toString().trim()
            if (pkg.isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.forceStopVerified(pkg); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Disable that app") {
            val pkg = resPkg.text.toString().trim()
            if (pkg.isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.setEnabledVerified(pkg, false); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Enable that app") {
            val pkg = resPkg.text.toString().trim()
            if (pkg.isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.setEnabledVerified(pkg, true); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }

        // ---------- hands on every app (his order, 2026-11-30) ----------
        // The engine's verified operation on ANY app's screen: the
        // tap-by-label control above already acts on the foreground
        // app; here are its companions — fill, scroll, and the
        // global actions — each verified by re-read and written to
        // the outbox by the engine. Node actions only: coordinate
        // dispatch on the real display stays behind his Q23 word.
        sysBody.addView(headText("Hands on every app — fill, scroll, navigate"))
        val fillInput = EditText(this).apply {
            hint = "Text to fill into the foreground app's focused input"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
        }
        sysBody.addView(fillInput)
        act("Fill it (verified by re-read)") {
            val t = fillInput.text.toString()
            if (t.isEmpty()) "nothing to fill — type the text first"
            else { val r = sm.uiSetText(this, t); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Scroll the foreground app forward (verified)") {
            val r = sm.uiScroll(this); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
        }
        act("Go back (global action, verified)") {
            val r = sm.uiGlobal(this, "back"); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
        }
        act("Go home (global action)") {
            val r = sm.uiGlobal(this, "home"); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
        }
        sysBody.addView(bodyText("How it works: open any app, come back here, and these controls act " +
            "on that app's screen — Omni finds the button, taps it, then looks again to be sure it worked."))

        // ---------- feedback while testing (his order, 2026-11-29) ----------
        // Every control is bound to FeedbackStore (the outbox-pattern
        // local list). Local only — nothing is sent anywhere; Copy
        // all puts the list on the clipboard for the Omni chat.
        val fb = com.zachery.omnidevient.feedback.FeedbackStore
        sysBody.addView(headText("Feedback while testing"))
        val fbCount = bodyText("Reading your feedback list…")
        sysBody.addView(fbCount)
        Thread {
            val n = try { fb.count(this) } catch (e: Exception) { -1 }
            ticker.post { fbCount.text = if (n >= 0) "Feedback saved so far: $n" else "Feedback list unreadable" }
        }.start()
        fun spinnerOf(items: List<String>): Spinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, items)
            setBackgroundColor(palette.surface)
        }
        sysBody.addView(bodyText("Part of Omni"))
        val fbPart = spinnerOf(fb.PARTS); sysBody.addView(fbPart)
        sysBody.addView(bodyText("Kind"))
        val fbKind = spinnerOf(fb.KINDS); sysBody.addView(fbKind)
        sysBody.addView(bodyText("Rating"))
        val fbRating = spinnerOf(fb.RATINGS); sysBody.addView(fbRating)
        val fbWords = EditText(this).apply {
            hint = "Your words (optional) — what happened, what you want"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
        }
        sysBody.addView(fbWords)
        val fbStatus = bodyText("")
        val fbAdd = Button(this).apply {
            text = "Add this feedback to my list"
            minHeight = dp(52)
            setOnClickListener {
                val part = fbPart.selectedItem?.toString() ?: fb.PARTS[0]
                val kind = fbKind.selectedItem?.toString() ?: fb.KINDS[0]
                val rating = fbRating.selectedItem?.toString() ?: fb.RATINGS[0]
                val words = fbWords.text.toString().trim()
                fbStatus.text = "Saving…"
                Thread {
                    val ok = fb.add(this@MainActivity, part, kind, rating, words)
                    val n = if (ok) fb.count(this@MainActivity) else -1
                    ticker.post {
                        if (ok) { fbWords.text.clear(); fbStatus.text = "Saved. Entries so far: $n" }
                        else fbStatus.text = "Could not save — the list file refused the write"
                    }
                }.start()
            }
        }
        sysBody.addView(fbAdd)
        val fbCopy = Button(this).apply {
            text = "Copy all my feedback (for the Omni chat)"
            minHeight = dp(52)
            setOnClickListener {
                fbStatus.text = "Reading the list…"
                Thread {
                    val text = fb.renderAll(this@MainActivity)
                    ticker.post {
                        val cm = getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        cm.setPrimaryClip(android.content.ClipData.newPlainText("Omnidevient feedback", text))
                        fbStatus.text = "Copied — paste it in the Omni chat, then say \"feedback done\""
                    }
                }.start()
            }
        }
        sysBody.addView(fbCopy)
        sysBody.addView(fbStatus)
    }

    // ---------- jobs board layer (Day 2 organ: the command center) ----------

    private fun boardLayer(): View {
        val scroll = ScrollView(this)
        boardBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(boardBody)
        return scroll
    }

    private fun renderBoard() {
        if (!::boardBody.isInitialized) return
        BoardView.render(this, boardBody, palette)
    }

    // ---------- forge layer (the personalization & toolkit editor) ----------
    //
    // v2.3.0 (Zachary's order, 2026-11-30): this layer WAS the
    // Powers tattoo — a read-only registry. It is now THE FORGE:
    // an interactive editor that forks the corpus's toolkits
    // (Majician, ShizuTools, Hail, App Manager, SystemUI Tuner,
    // TinyKit, aShell, LogFox — study map:
    // STUDY-TOOLKIT-FORK-2026-11-30.md). Face law holds: every
    // control is bound to a real function with apply → readback;
    // what Omni's rung cannot do is text with the reason.

    private fun forgeLayer(): View {
        val scroll = ScrollView(this)
        forgeBody = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(forgeBody)
        return scroll
    }

    private fun renderForge() {
        if (!::forgeBody.isInitialized) return
        forgeBody.removeAllViews()
        val forge = com.zachery.omnidevient.forge.Forge
        forgeBody.addView(headText("The Forge — personalization & toolkit editor"))
        forgeBody.addView(bodyText("Shape Omni and work the phone. Every row changes or runs something " +
            "real, and shows you the result — never a bare \"done\"."))

        val result = bodyText("")
        forgeBody.addView(result)
        fun act(label: String, work: () -> String) {
            val b = Button(this).apply {
                text = label
                minHeight = dp(52)
                setOnClickListener {
                    result.text = "Working: $label…"
                    Thread {
                        val r = try { work() } catch (e: Exception) { "failed: ${e.javaClass.simpleName}: ${e.message}" }
                        ticker.post { result.text = r }
                    }.start()
                }
            }
            forgeBody.addView(b)
        }

        // ---- personalization: Omni's own skin ----
        forgeBody.addView(headText("Omni's look — tap a theme to use it"))
        val themeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        for (p in Themes.ALL) {
            val b = Button(this).apply {
                text = p.name
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { Themes.set(this@MainActivity, p.name); recreate() }
            }
            themeRow.addView(b)
        }
        forgeBody.addView(themeRow)

        // ---- SENSE RADIAL config (apply -> readback) ----
        forgeBody.addView(headText("Sense button — REMOVED (floating widgets off)"))
        forgeBody.addView(bodyText("Removed 2026-12-23 at your order, with the MousePad overlay: " +
            "neither floating widget attaches or shows on boot, service connect, or update. " +
            "Size/see-through values below are retained dormant config only."))
        val senseCfg = com.zachery.omnidevient.sense.SenseStore.config(this)
        val senseSize = EditText(this).apply {
            hint = "Button size (40–96)"; setText(senseCfg.sizeDp.toString())
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        forgeBody.addView(senseSize)
        val senseOpacity = EditText(this).apply {
            hint = "See-through (0.3–1.0)"; setText(senseCfg.opacity.toString())
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        forgeBody.addView(senseOpacity)
        act("Apply Sense size + see-through") {
            val cur = com.zachery.omnidevient.sense.SenseStore.config(this)
            val size = senseSize.text.toString().toIntOrNull()?.coerceIn(40, 96) ?: cur.sizeDp
            val op = senseOpacity.text.toString().toFloatOrNull()?.coerceIn(0.3f, 1f) ?: cur.opacity
            val back = com.zachery.omnidevient.sense.SenseStore.setConfig(this, cur.copy(sizeDp = size, opacity = op))
            com.zachery.omnidevient.sense.SenseOverlay.detach()
            "Sense button REMOVED: size ${back.sizeDp}, see-through ${(back.opacity * 100).roundToInt()}% " +
                "saved as dormant config — not showing, attach disabled."
        }
        act("Sense button + MousePad: removed — confirm both off") {
            val cur = com.zachery.omnidevient.sense.SenseStore.config(this)
            val back = com.zachery.omnidevient.sense.SenseStore.setConfig(this, cur.copy(enabled = false))
            com.zachery.omnidevient.sense.SenseOverlay.detach()
            com.zachery.omnidevient.sense.MousePad.detach()
            "Both floating widgets removed: Sense enabled=${back.enabled} attached=${com.zachery.omnidevient.sense.SenseOverlay.attached}, " +
                "MousePad attached=${com.zachery.omnidevient.sense.MousePad.attached}."
        }
        act("Show or hide the shortcuts ring") {
            val cur = com.zachery.omnidevient.sense.SenseStore.config(this)
            val back = com.zachery.omnidevient.sense.SenseStore.setConfig(this,
                cur.copy(showMiddle = !cur.showMiddle))
            fun ringWord(on: Boolean) = if (on) "shown" else "hidden"
            "Sense rings — senses: ${ringWord(back.showInner)} · shortcuts: ${ringWord(back.showMiddle)} · more: ${ringWord(back.showOuter)}"
        }
        act("Erase what Sense has learned about what you use") {
            val ok = com.zachery.omnidevient.sense.SenseStore.eraseUsage(this)
            if (ok) "Erased — Sense now remembers ${com.zachery.omnidevient.sense.SenseStore.usage(this).size} shortcuts."
            else "Didn't work — the erase didn't save."
        }

        // ---- editable settings rows ----
        forgeBody.addView(headText("Editable settings — type a value, apply, read back"))
        forgeBody.addView(bodyText("Settings you can change by typing a value. Each one is checked " +
            "before it's written, and read back after."))
        val liveRows = mutableListOf<Triple<TextView, EditText, com.zachery.omnidevient.forge.Forge.EditRow>>()
        for (row in forge.EDIT_ROWS) {
            val label = bodyText("${row.label} — reading…")
            forgeBody.addView(label)
            val input = EditText(this).apply {
                hint = row.hint
                setTextColor(palette.text)
                setHintTextColor(palette.muted)
            }
            forgeBody.addView(input)
            liveRows.add(Triple(label, input, row))
            val b = Button(this).apply {
                text = "Apply: ${row.label}"
                minHeight = dp(52)
                setOnClickListener {
                    result.text = "Applying ${row.label}…"
                    Thread {
                        val r = try { forge.setRow(row, input.text.toString()) } catch (e: Exception) { "failed: ${e.message}" }
                        ticker.post { result.text = "${row.label} — $r" }
                    }.start()
                }
            }
            forgeBody.addView(b)
        }
        Thread {
            for ((label, input, row) in liveRows) {
                val v = try { forge.readRow(row) } catch (e: Exception) { "?" }
                ticker.post {
                    label.text = "${row.label} — now: $v"
                    if (input.text.isNullOrEmpty() && v != "null") input.setText(v)
                }
            }
        }.start()

        // ---- toggles & spoofs (Majician actions, SystemUI Tuner immersive) ----
        forgeBody.addView(headText("Display & system actions"))
        act("Night mode on") { forge.setNightMode("on") }
        act("Night mode off") { forge.setNightMode("off") }
        act("Night mode auto") { forge.setNightMode("auto") }
        act("Immersive: full (status + nav hidden)") { forge.setImmersive("full") }
        act("Immersive: status bar only") { forge.setImmersive("status") }
        act("Immersive: off") { forge.setImmersive("off") }
        act("Force all apps resizable (PiP-ready)") { forge.setForceResizable(true) }
        act("Stop forcing resizable") { forge.setForceResizable(false) }
        act("Force doze idle now") { forge.forceDozeIdle(true) }
        act("Unforce doze idle") { forge.forceDozeIdle(false) }
        val battInput = EditText(this).apply {
            hint = "Battery level to spoof, 0–100 (Majician's trick, validated here)"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        forgeBody.addView(battInput)
        act("Spoof the battery level") { forge.spoofBatteryLevel(battInput.text.toString()) }
        act("Spoof: plugged into AC") { forge.spoofBatteryPlugged(true) }
        act("Spoof: unplugged") { forge.spoofBatteryPlugged(false) }
        act("Reset the battery spoof (real battery again)") { forge.resetBatterySpoof() }
        val sizeInput = EditText(this).apply {
            hint = "Display size, e.g. 1080x2340"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        forgeBody.addView(sizeInput)
        act("Apply the display size") { forge.setWmSize(sizeInput.text.toString()) }
        act("Reset the display size") { forge.resetWmSize() }
        val densInput = EditText(this).apply {
            hint = "Display density, 120–640"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        forgeBody.addView(densInput)
        act("Apply the display density") { forge.setWmDensity(densInput.text.toString()) }
        act("Reset the display density") { forge.resetWmDensity() }

        // ---- per-app toolkit ----
        forgeBody.addView(headText("Per-app toolkit — one app, every action"))
        forgeBody.addView(bodyText("One app, every action: details, launch, stop, freeze, disable, " +
            "permissions. Each one is checked afterwards."))
        val pkgInput = AutoCompleteTextView(this).apply {
            hint = "Package name, e.g. com.example.app"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, pkgInput) { com.zachery.omnidevient.viewpoint.LivePicks.packageNames(it) }
        forgeBody.addView(pkgInput)
        fun pkg(): String = pkgInput.text.toString().trim()
        act("App detail (permissions, version, path)") {
            if (pkg().isEmpty()) "type a package name first" else forge.appDetailText(this, pkg())
        }
        act("Launch that app") {
            if (pkg().isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.SystemManager.launchApp(this, pkg()); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Force-stop that app") {
            if (pkg().isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.SystemManager.forceStop(pkg()); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Freeze that app (suspend — Hail's shell verb)") {
            if (pkg().isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.setSuspendedVerified(pkg(), true); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Unfreeze that app") {
            if (pkg().isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.setSuspendedVerified(pkg(), false); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Disable that app") {
            if (pkg().isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.setEnabledVerified(pkg(), false); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Enable that app") {
            if (pkg().isEmpty()) "type a package name first"
            else { val r = com.zachery.omnidevient.system.ResourceManager.setEnabledVerified(pkg(), true); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        val permInput = AutoCompleteTextView(this).apply {
            hint = "Runtime permission, e.g. android.permission.CAMERA"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, permInput) { com.zachery.omnidevient.viewpoint.LivePicks.permissionNames(it) }
        forgeBody.addView(permInput)
        act("Grant that permission to the app") {
            if (pkg().isEmpty() || permInput.text.isNullOrBlank()) "type a package name and a permission first"
            else { val r = com.zachery.omnidevient.system.SystemManager.setRuntimePermission(this, pkg(), permInput.text.toString().trim(), true); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        act("Revoke that permission from the app") {
            if (pkg().isEmpty() || permInput.text.isNullOrBlank()) "type a package name and a permission first"
            else { val r = com.zachery.omnidevient.system.SystemManager.setRuntimePermission(this, pkg(), permInput.text.toString().trim(), false); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
        }
        val opInput = AutoCompleteTextView(this).apply {
            hint = "AppOp name, e.g. WAKE_LOCK, CAMERA, RECORD_AUDIO"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, opInput) { listOf("SYSTEM_ALERT_WINDOW","WRITE_SETTINGS","REQUEST_INSTALL_PACKAGES","CAMERA","RECORD_AUDIO","WAKE_LOCK","POST_NOTIFICATION","GET_USAGE_STATS") }
        forgeBody.addView(opInput)
        for (mode in listOf("allow", "ignore", "deny")) {
            act("Set that appop to $mode (App Manager fork)") {
                if (pkg().isEmpty() || opInput.text.isNullOrBlank()) "type a package name and an appop first"
                else { val r = com.zachery.omnidevient.system.SystemManager.setAppOp(pkg(), opInput.text.toString().trim(), mode); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}" }
            }
        }
        val apkInput = AutoCompleteTextView(this).apply {
            hint = "APK path for a downgrade install (LookBack fork), e.g. /sdcard/Download/app.apk"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, apkInput) { com.zachery.omnidevient.viewpoint.LivePicks.apkPaths(it) }
        forgeBody.addView(apkInput)
        act("Install that APK with downgrade allowed") {
            if (pkg().isEmpty() || apkInput.text.isNullOrBlank()) "type the package name and the APK path first"
            else forge.downgradeInstall(this, pkg(), apkInput.text.toString().trim())
        }

        // ---- debloat ----
        forgeBody.addView(headText("Debloat — reversible first, destructive never silent"))
        forgeBody.addView(bodyText("Turning an app off for you is one tap, and reversible. Removing it " +
            "for you needs two taps — and Restore brings it back, because the phone keeps its own copy."))
        val listOut = bodyText("")
        act("List system apps (debloat candidates)") { forge.debloatList(this) }
        forgeBody.addView(listOut)
        act("Disable the package above for this user (reversible)") {
            if (pkg().isEmpty()) "type a package name first" else forge.debloatDisableUser(pkg())
        }
        act("Restore the package above (install-existing + enable)") {
            if (pkg().isEmpty()) "type a package name first" else forge.debloatRestore(pkg())
        }
        var armedUninstall: String? = null
        val uninstallBtn = Button(this).apply {
            text = "Uninstall the package above for this user (two-step)"
            minHeight = dp(52)
            setOnClickListener {
                val p = pkg()
                if (p.isEmpty()) { result.text = "type a package name first"; return@setOnClickListener }
                if (armedUninstall != p) {
                    armedUninstall = p
                    text = "Tap again to CONFIRM uninstall-for-user: $p"
                    result.text = "Armed. This removes $p for user 0 only; Restore (install-existing) brings it back. Tap the same button again to do it."
                } else {
                    armedUninstall = null
                    text = "Uninstall the package above for this user (two-step)"
                    result.text = "Uninstalling $p for user 0…"
                    Thread {
                        val r = try { forge.debloatUninstallUser(p) } catch (e: Exception) { "failed: ${e.message}" }
                        ticker.post { result.text = r }
                    }.start()
                }
            }
        }
        forgeBody.addView(uninstallBtn)

        // ---- shell & logs ----
        forgeBody.addView(headText("Quick shell & logs"))
        val shellInput = EditText(this).apply {
            hint = "Shell command — runs in Omni's background shell"
            setTextColor(palette.text); setHintTextColor(palette.muted)
        }
        forgeBody.addView(shellInput)
        act("Run it in the quick shell") { forge.quickShell(shellInput.text.toString()) }
        act("Read the last 30 log lines") { forge.logTail(30) }

        // ---- everyday utilities ----
        forgeBody.addView(headText("Everyday utilities"))
        forgeBody.addView(bodyText("Small everyday tools, built from Omni's own proven parts. " +
            "Keep-awake is the stay-awake row in the editable settings above."))
        forgeBody.addView(bodyText("Screen-off ready: ${if (forge.screenOffArmed(this)) "yes — Omni's admin is on" else "no — Omni's admin is off"}"))
        val offBtn = Button(this).apply {
            text = "Turn the screen off now"
            minHeight = dp(52)
            setOnClickListener { result.text = forge.screenOff(this@MainActivity) }
        }
        forgeBody.addView(offBtn)

        // ---- DevTools organ (v2.10.0): inspector / auditor / intent playground ----
        com.zachery.omnidevient.devtools.DevToolsView.render(this, forgeBody, palette)

        // ---- Omni's roles: declared, Zachary's tap enables (v2.10.0) ----
        forgeBody.addView(
            com.zachery.omnidevient.roles.RoleTogglesView.build(this, palette) {
                result.text = it
            }
        )

        // ---- held (text only — the reason IS the row) ----
        forgeBody.addView(headText("Held — what Omni can't do yet, and why"))
        for ((title, reason) in forge.HELD) {
            forgeBody.addView(bodyText("$title\n  $reason"))
        }

        // ---- chain operations: 100 linked routines, personalized here ----
        forgeBody.addView(headText("Chain operations — 100 linked routines"))
        forgeBody.addView(bodyText("Chains link two or more of Omni's abilities into one routine, and " +
            "every step is checked as it runs. Change a value and it's saved on this phone at once; " +
            "the switch turns a chain on or off. Chains marked (asks first) need your second tap to " +
            "run — nothing else can fire them. Chains Omni can't run are written out with the reason, " +
            "never shown as buttons."))
        run {
            val chains = com.zachery.omnidevient.chains.Chains
            val chainResult = bodyText("")
            forgeBody.addView(chainResult)
            val armedChains = mutableSetOf<String>()
            for ((famIdx, famName) in chains.FAMILIES.withIndex()) {
                val fam = famIdx + 1
                forgeBody.addView(headText("Family $fam — $famName"))
                for (def in chains.CATALOG.filter { it.family == fam }) {
                    if (def.held != null) {
                        forgeBody.addView(bodyText("${def.name}\n  Can't run: ${def.held}"))
                        continue
                    }
                    forgeBody.addView(bodyText("${def.name}${if (def.approval) " (asks first)" else ""}\n" +
                        "  ${chains.triggerLabel(this, def)}\n" +
                        "  Steps: ${def.steps.joinToString(" → ") { it.verb }}"))
                    val toggle = CheckBox(this).apply {
                        text = "Chain enabled"
                        isChecked = chains.isEnabled(this@MainActivity, def)
                        setTextColor(palette.text)
                        setOnCheckedChangeListener { _, on ->
                            chains.setEnabled(this@MainActivity, def.id, on)
                            chainResult.text = "'${def.name}' ${if (on) "switched ON" else "switched OFF"} (saved on this phone)"
                        }
                    }
                    forgeBody.addView(toggle)
                    val inputs = mutableListOf<Pair<com.zachery.omnidevient.chains.Chains.ParamDef, EditText>>()
                    for (pd in def.params) {
                        val input = EditText(this).apply {
                            hint = "${pd.label}${if (pd.hint.isNotEmpty()) " — ${pd.hint}" else ""}"
                            setText(chains.paramValue(this@MainActivity, def, pd.key))
                            setTextColor(palette.text); setHintTextColor(palette.muted)
                        }
                        forgeBody.addView(input)
                        inputs.add(pd to input)
                    }
                    val runBtn = Button(this).apply {
                        text = if (def.approval) "Run (ask-first — two taps): ${def.name}" else "Run: ${def.name}"
                        minHeight = dp(52)
                        setOnClickListener {
                            for ((pd, input) in inputs) {
                                chains.setParam(this@MainActivity, def.id, pd.key, input.text.toString().trim())
                            }
                            if (def.approval && def.id !in armedChains) {
                                armedChains.add(def.id)
                                text = "Tap again to CONFIRM: ${def.name}"
                                chainResult.text = "Armed. '${def.name}' contains an ask-first action — tap the same button again to run it, or leave it and nothing happens."
                                return@setOnClickListener
                            }
                            armedChains.remove(def.id)
                            text = if (def.approval) "Run (ask-first — two taps): ${def.name}" else "Run: ${def.name}"
                            chainResult.text = "Running '${def.name}'…"
                            Thread {
                                val r = try {
                                    chains.runChain(this@MainActivity, def.id, emptyMap(), "FORGE", approved = def.approval)
                                } catch (e: Exception) {
                                    null
                                }
                                ticker.post {
                                    chainResult.text = if (r == null) "'${def.name}' failed to start (exception)"
                                    else "${r.status} — ${r.summary}\n" + r.steps.joinToString("\n") { st -> "  ${if (st.ok) "✓" else "✗"} ${st.verb}: ${st.detail}" }
                                }
                            }.start()
                        }
                    }
                    forgeBody.addView(runBtn)
                }
            }
        }

        // ---- module manager (v2.10.0): signed modules, hands-first rows ----
        forgeBody.addView(headText("Modules — signed add-ons, one tap each"))
        forgeBody.addView(bodyText("Only modules signed by the house key (or a signer you added) can load. " +
            "Refused packages say why. Built-in organs are listed so this is the one map."))
        val moduleResult = bodyText("")
        forgeBody.addView(moduleResult)
        fun renderModuleRows() {
            // Rows are rebuilt on each render; stale row views are
            // tagged so a rescan replaces them instead of stacking.
            val stale = mutableListOf<View>()
            for (i in 0 until forgeBody.childCount) {
                val child = forgeBody.getChildAt(i)
                if (child.tag == "module-row") stale.add(child)
            }
            stale.forEach { forgeBody.removeView(it) }
            Thread {
                val rows = try { forge.moduleRows(this@MainActivity) } catch (e: Exception) { emptyList() }
                ticker.post {
                    var insertAt = forgeBody.indexOfChild(moduleResult) + 1
                    for (row in rows) {
                        val b = Button(this@MainActivity).apply {
                            tag = "module-row"
                            text = "${row.label}\n${row.tapLabel}"
                            minHeight = dp(row.minHeightDp)
                            setOnClickListener {
                                moduleResult.text = "Working: ${row.tapLabel}…"
                                Thread {
                                    val r = try {
                                        if (row.toggleable) forge.toggleModule(this@MainActivity, row.id)
                                        else row.label
                                    } catch (e: Exception) { "failed: ${e.javaClass.simpleName}: ${e.message}" }
                                    ticker.post {
                                        moduleResult.text = r
                                        renderModuleRows()
                                    }
                                }.start()
                            }
                        }
                        forgeBody.addView(b, insertAt++)
                    }
                }
            }.start()
        }
        act("Rescan module packages") { forge.rescanModules(this) }
        renderModuleRows()

        // ---- the powers list, kept as the evidence strip ----
        forgeBody.addView(headText("The powers list — what Omni can do, and how sure we are"))
        forgeBody.addView(bodyText("Every power Omni claims, with its honest state. If it isn't proven " +
            "on this phone, it says so."))
        act("Run the Forge check now") {
            com.zachery.omnidevient.probe.ProbeDispatch.run(this, com.zachery.omnidevient.probe.ProbeReceiver.ACTION_FORGE)
            "Forge check ran — the verdicts are saved on this phone."
        }
        for (p in Powers.POWERS) {
            val stateWord = when (p.state) {
                Powers.PROVEN -> "Proven on this phone"
                Powers.PARTIAL -> "Working, with limits"
                else -> "Not proven yet"
            }
            forgeBody.addView(bodyText("${p.name}\n  $stateWord — ${p.note}"))
        }
    }


    // ---------- viewpoint / windows / options (2026-12-16) ----------

    private fun viewpointLayer(): View =
        com.zachery.omnidevient.viewpoint.ViewpointView(this, palette) { dp(it) }.build()

    private fun helpLayer(): View =
        com.zachery.omnidevient.viewpoint.HelpWikiView(this, palette, { dp(it) }) { showLayer(it) }.build()

    private fun slidersLayer(): View =
        com.zachery.omnidevient.viewpoint.SlidersView(this, palette) { dp(it) }.build()

    private fun commandCenterLayer(): View =
        com.zachery.omnidevient.viewpoint.CommandCenterView(this, palette) { dp(it) }.build()

    private fun windowsLayer(): View =
        com.zachery.omnidevient.viewpoint.WindowGridView(this, palette) { dp(it) }.build()

    /** Options: every remaining level + every staged part, real
     *  destinations, honest grades, nothing silently deferred. */
    private fun optionsLayer(): View {
        val scroll = ScrollView(this)
        val col = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(4), dp(4), dp(4), dp(24))
        }
        scroll.addView(col)
        col.addView(headText("Options — every level, every part"))
        fun go(label: String, layer: Int) {
            col.addView(Button(this).apply {
                text = label; isAllCaps = false; minHeight = dp(60); textSize = 16f
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, dp(4), 0, dp(4)) }
                setOnClickListener { showLayer(layer) }
            })
        }
        go("? Help wiki + tutorials", 12)
        go("🎚 Editor — sliders live from the system", 11)
        go("⌘ Command Center — commands, chains, shell, inspect", 10)
        go("◎ Viewpoint — live dropdowns, monitor, readback", 7)
        go("▦ Windows — move and resize panels and input boxes", 8)
        go("▤ Dashboard — tweaks at a glance", 1)
        go("⌘ Commands — every command and script", 2)
        go("▦ Jobs board", 4)
        go("⚒ Forge — settings and per-app toolkit", 3)
        go("⚙ System — hands on apps and intents", 5)
        go("☰ Settings — brain, tools, settings (Hands)", 6)
        val reduceMotion = CheckBox(this).apply {
            text = "Reduce motion — turn off 3D folding/rolling transforms"
            isChecked = getSharedPreferences("omni_ui", Context.MODE_PRIVATE)
                .getBoolean("reduce_motion", false)
            setTextColor(palette.text); minHeight = dp(56)
            setOnCheckedChangeListener { _, on ->
                getSharedPreferences("omni_ui", Context.MODE_PRIVATE)
                    .edit().putBoolean("reduce_motion", on).apply()
            }
        }
        col.addView(reduceMotion)
        col.addView(headText("Staged parts — integrated here, graded honestly"))
        col.addView(bodyText(
            "Hands MCP transport + spend face: PARTIAL — 17-tool layer in APK, transport/spend face named missing.\n" +
            "Extra Settings face: PARTIAL — core proven, viewpoint Settings dropdown is its face now.\n" +
            "Slot-watch picks: PARTIAL — drift detection proven, flip-back flags default off, picks are Zachary's tap.\n" +
            "Words-to-commands: PARTIAL — compiler + adapters proven, full Omni wiring named missing.\n" +
            "Private DNS face: PARTIAL — in Viewpoint settings (private_dns_mode/specifier) with readback.\n" +
            "AppSense sense-all: PARTIAL — staged organ, device proof owed.\n" +
            "LockWatch: PARTIAL — host tests pass, wrong-code device proof owed.\n" +
            "Module signer / first module: DESIGN-ONLY — default-deny subsystem live, signer owed.\n" +
            "Census / launcher / keyboard unification: PARTIAL — census proven, unification wiring owed.\n" +
            "Parity audit 95 (EXACT 1 / PARTIAL 52 / DESIGN-ONLY 14 / MISSING 28): every row keeps its grade; " +
            "this build raises no grade without on-device proof."))
        return scroll
    }

    /** Live home lines: roles, keyboard, battery, storage, rust core. */
    private fun liveHomeLines(): List<String> {
        val rm = getSystemService(android.app.role.RoleManager::class.java)
        fun holder(role: String): String = try {
            when (role) {
                android.app.role.RoleManager.ROLE_HOME ->
                    packageManager.resolveActivity(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
                    )?.activityInfo?.packageName ?: "(none)"
                else -> android.provider.Settings.Secure.getString(contentResolver, "assistant") ?: "(none)"
            }
        } catch (e: Exception) { "(unreadable)" }
        val ime = android.provider.Settings.Secure.getString(
            contentResolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD) ?: "(unset)"
        val bm = getSystemService(BatteryManager::class.java)
        val batt = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        val freeGb = try {
            android.os.StatFs(android.os.Environment.getDataDirectory().path)
                .availableBytes / 1_000_000_000.0
        } catch (e: Exception) { -1.0 }
        val a11y = android.provider.Settings.Secure.getString(
            contentResolver,
            android.provider.Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: ""
        val a11yCount = a11y.split(":").count { it.isNotBlank() }
        return listOf(
            "HOME ${holder(android.app.role.RoleManager.ROLE_HOME)}",
            "ASSISTANT ${holder(android.app.role.RoleManager.ROLE_ASSISTANT)}",
            "Keyboard $ime",
            "Accessibility services enabled: $a11yCount",
            "Battery $batt% · storage free ${"%.1f".format(freeGb)} GB",
            "Rust core ${if (com.zachery.omnidevient.viewpoint.RustCore.loaded) "loaded" else "fallback (Kotlin)"} · Compose nav"
        )
    }

    // ---------- helpers ----------

    private fun headText(s: String): TextView = TextView(this).apply {
        text = s
        textSize = 18f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(palette.text)
        setPadding(0, dp(14), 0, dp(4))
    }

    private fun bodyText(s: String): TextView = TextView(this).apply {
        text = s
        textSize = 15f
        setTextColor(palette.text)
        setPadding(0, dp(2), 0, dp(2))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    /**
     * One glass sheet for bubbles and cards — the full One UI 9
     * treatment (v2.8.0) lives in Glass.kt: gradient fill, specular
     * sheen, bright rim, soft shadow over the aurora backdrop.
     * This wrapper keeps the bubble/card call sites short.
     */
    private fun glassBg(base: Int, alpha: Int): Drawable =
        Glass.panel(this, palette, Glass.RADIUS_CARD, alpha = alpha, base = base)
}
