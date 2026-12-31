package com.zachery.omnidevient.sense

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.text.Editable
import android.text.TextWatcher
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.Themes
import org.json.JSONObject

/**
 * SENSE RADIAL — the overlay host (Zachary's order, 2026-12-02).
 * Hosted from Omni's accessibility service as a
 * TYPE_ACCESSIBILITY_OVERLAY window — the service is already
 * granted and bound, so the Sense surface needs NO new grant.
 *
 * The base button: one floating pill, draggable anywhere, snaps
 * to the nearest screen edge, remembers its spot across restarts
 * (SenseStore config), small and quiet by default, state shown as
 * a glow, auto-dimmed while he is typing or in a call (the host
 * watches accessibility text-change events + the call activity),
 * and never a screen-driver: it only ever fires what HE releases
 * on. Outer-ring categories open a sheet (a plain panel window)
 * whose rows fire the real libraries — macros, scripts (with a
 * live-output console + stop), intents, the code library, system.
 */
object SenseOverlay {

    private var wm: WindowManager? = null
    private var view: SenseRadialView? = null
    private var params: WindowManager.LayoutParams? = null
    private var sheet: View? = null
    private var sheetParams: WindowManager.LayoutParams? = null
    private var service: AccessibilityService? = null
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var lastTypeMs: Long = 0
    @Volatile var attached: Boolean = false
        private set

    /**
     * Live accessibility-organ state, pushed by
     * OmniAccessibilityService on every lifecycle/foreground
     * change (v2.10.0). The pill reflects THIS — health dot +
     * contentDescription — never a hardcoded state string.
     * Null until the service first reports.
     */
    @Volatile var a11yHealth: com.zachery.omnidevient.door.A11yCore.OrganHealth? = null
        private set
    @Volatile var a11yLine: String = ""
        private set

    fun noteA11yState(
        health: com.zachery.omnidevient.door.A11yCore.OrganHealth,
        line: String
    ) {
        a11yHealth = health
        a11yLine = line
        main.post {
            view?.let {
                it.organHealth = health
                it.contentDescription = line
                it.invalidate()
            }
        }
    }

    private fun dp(c: Context, v: Int): Int = (v * c.resources.displayMetrics.density).toInt()

    /** Safe-bounds clamp (visual bundle 2026-12-13): every pill
     *  placement — restore, drag, snap — goes through
     *  SenseGeometry.clampPill, so the pill is always fully
     *  on-screen with its edge margin, clear of the status/nav
     *  bands where headings live. */
    private fun clamped(ctx: Context, x: Int, y: Int, size: Int): SenseGeometry.Pos {
        val dm = ctx.resources.displayMetrics
        return SenseGeometry.clampPill(x, y, size, dm.widthPixels, dm.heightPixels,
            dp(ctx, SenseGeometry.EDGE_MARGIN_DP),
            dp(ctx, SenseGeometry.TOP_INSET_DP),
            dp(ctx, SenseGeometry.BOTTOM_INSET_DP))
    }

    // REMOVED 2026-12-23 (Zachary: "remove both floating widgets"):
    // the Sense pill must NOT attach/show on boot, service connect,
    // update, deep link, or Forge toggle. Code retained dormant/
    // excisable below; this gate is the single attach choke point.
    // Persisted config is forced off so a stale enabled=true from
    // an older build cannot resurrect it.
    fun attach(svc: AccessibilityService) {
        detach()
        try {
            val cfg0 = SenseStore.config(svc)
            if (cfg0.enabled) SenseStore.setConfig(svc, cfg0.copy(enabled = false))
            EventOutbox.record(svc, "SENSE", JSONObject().put("what", "attach-removed")
                .put("detail", "floating Sense pill removed 2026-12-23; not attached"))
        } catch (e: Exception) { }
        return
        @Suppress("UNREACHABLE_CODE")
        if (attached) return
        val ctx: Context = svc
        val cfg = SenseStore.config(ctx)
        if (!cfg.enabled) { EventOutbox.record(ctx, "SENSE", JSONObject().put("what", "attach-skipped").put("detail", "disabled in the Forge")); return }
        service = svc
        wm = svc.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val size = dp(ctx, cfg.sizeDp)
        val v = SenseRadialView(ctx)
        view = v
        val dm = ctx.resources.displayMetrics
        // Persisted spot is clamped on restore: a spot saved by an
        // older build (or another screen size) can never resurrect
        // the pill half off-screen.
        val restored = clamped(ctx,
            if (cfg.posX >= 0) cfg.posX else dm.widthPixels - size,
            if (cfg.posY >= 0) cfg.posY else (dm.heightPixels * 0.55f).toInt(), size)
        val startX = restored.x
        val startY = restored.y
        params = WindowManager.LayoutParams(
            size, size,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }
        v.onOpenRequest = { prepareOpen(); v.open() }
        v.onCloseRequest = { restorePill() }
        v.onDragDelta = { dx, dy ->
            val p = params
            if (p != null) {
                val c = clamped(ctx, p.x + dx, p.y + dy, p.width)
                p.x = c.x; p.y = c.y
                try { wm?.updateViewLayout(v, p) } catch (e: Exception) { }
            }
        }
        v.onMoved = { snapAndSave() }
        v.onFire = { id -> onFire(id) }
        a11yHealth?.let { v.organHealth = it }
        if (a11yLine.isNotEmpty()) v.contentDescription = a11yLine
        try {
            wm?.addView(v, params)
            attached = true
            EventOutbox.record(ctx, "SENSE", JSONObject().put("what", "attached")
                .put("detail", "spot=(${params?.x},${params?.y}) size=${cfg.sizeDp}dp"))
        } catch (e: Exception) {
            EventOutbox.record(ctx, "SENSE", JSONObject().put("what", "attach-failed")
                .put("detail", e.message ?: e.javaClass.simpleName))
        }
    }

    fun detach() {
        try { view?.let { wm?.removeView(it) } } catch (e: Exception) { }
        closeSheet()
        view = null; params = null; wm = null; service = null; attached = false
    }

    fun reattach() {
        // REMOVED 2026-12-23: never re-host the pill.
        detach()
    }

    /** Typing / call auto-dim: the accessibility service reports
     *  text changes here; the pill dims for 4 s after the last one,
     *  and while Omni's call face is foreground. */
    fun noteTyping() { lastTypeMs = System.currentTimeMillis(); refreshDim() }
    fun noteForeground(pkg: String) {
        if (pkg == "com.zachery.omnidevient") refreshDim(inCall = true) else refreshDim()
    }

    private fun refreshDim(inCall: Boolean = false) {
        val v = view ?: return
        val typing = System.currentTimeMillis() - lastTypeMs < 4_000
        main.post { v.dimmed = typing || inCall; v.invalidate() }
        if (typing) main.postDelayed({ refreshDim() }, 4_200)
    }

    fun setGlow(g: SenseRadialView.Glow) {
        main.post { view?.glow = g; view?.invalidate() }
    }

    private fun snapAndSave() {
        val ctx = service ?: return
        val p = params ?: return
        val v = view ?: return
        val dm = ctx.resources.displayMetrics
        // Size from config, never v.width: right after the radial
        // window shrinks, v.width can still read the radial size,
        // which parked the pill half off-screen (the 71/100 shot).
        val size = dp(ctx, SenseStore.config(ctx).sizeDp)
        val target = SenseGeometry.snapPill(p.x, p.y, size,
            dm.widthPixels, dm.heightPixels,
            dp(ctx, SenseGeometry.EDGE_MARGIN_DP),
            dp(ctx, SenseGeometry.TOP_INSET_DP),
            dp(ctx, SenseGeometry.BOTTOM_INSET_DP))
        val edge = SenseGeometry.edgeOf(target.x, size, dm.widthPixels)
        // Glide to the edge (house motion: dur-fast, ease-out);
        // the saved spot is the target either way.
        val fromX = p.x; val fromY = p.y
        android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = com.zachery.omnidevient.face.OmniTokens.DUR_FAST_MS
            interpolator = android.view.animation.DecelerateInterpolator(1.6f)
            addUpdateListener {
                val f = it.animatedValue as Float
                p.x = (fromX + (target.x - fromX) * f).toInt()
                p.y = (fromY + (target.y - fromY) * f).toInt()
                try { wm?.updateViewLayout(v, p) } catch (e: Exception) { }
            }
            start()
        }
        SenseStore.saveSpot(ctx, target.x, target.y, edge)
    }

    // ---------------- rings ----------------

    private fun buildRings(ctx: Context): List<List<SenseRadialView.Segment>> {
        val cfg = SenseStore.config(ctx)
        val inner = SenseGeometry.INNER.map { SenseRadialView.Segment(it.id, it.label) }
        val middle = SenseActions.middleRing(ctx).map { SenseRadialView.Segment(it.id, it.label) }
        val outer = SenseGeometry.OUTER.map { SenseRadialView.Segment(it.id, it.label) }
        val rings = mutableListOf<List<SenseRadialView.Segment>>()
        if (cfg.showInner) rings.add(inner)
        if (cfg.showMiddle) rings.add(middle)
        if (cfg.showOuter) rings.add(outer)
        return rings
    }

    /** Called by the view right before it opens (host refreshes
     *  ring contents + grows the window to radial size). */
    fun prepareOpen() {
        val ctx = service ?: return
        val v = view ?: return
        val p = params ?: return
        v.rings = buildRings(ctx)
        val dm = ctx.resources.displayMetrics
        val radial = dp(ctx, 340)
        val pos = SenseGeometry.radialPos(p.x, p.y,
            dp(ctx, SenseStore.config(ctx).sizeDp), radial,
            dm.widthPixels, dm.heightPixels, dp(ctx, SenseGeometry.EDGE_MARGIN_DP))
        p.width = radial; p.height = radial
        p.x = pos.x; p.y = pos.y
        try { wm?.updateViewLayout(v, p) } catch (e: Exception) { }
    }

    fun restorePill() {
        val ctx = service ?: return
        val v = view ?: return
        val p = params ?: return
        val size = dp(ctx, SenseStore.config(ctx).sizeDp)
        val cx = p.x + p.width / 2; val cy = p.y + p.height / 2
        p.width = size; p.height = size
        val c = clamped(ctx, cx - size / 2, cy - size / 2, size)
        p.x = c.x; p.y = c.y
        try { wm?.updateViewLayout(v, p) } catch (e: Exception) { }
        snapAndSave()
    }

    private fun onFire(id: String) {
        val ctx = service ?: return
        // Pill already restored by the view's close animation
        // (onCloseRequest) before this fire lands.
        if (id == "cat:mouse") {
            val svc = service
            if (svc != null) MousePad.toggle(svc)
            return
        }
        if (id.startsWith("cat:")) { openCategory(ctx, id.removePrefix("cat:")); return }
        setGlow(SenseRadialView.Glow.WORKING)
        Thread {
            val r = try { SenseActions.fireById(ctx, id) }
            catch (e: Exception) { SenseActions.FireResult(false, id, "FAILED: ${e.message}") }
            setGlow(if (r.ok) SenseRadialView.Glow.IDLE else SenseRadialView.Glow.LISTENING)
            main.postDelayed({ setGlow(SenseRadialView.Glow.IDLE) }, 2_500)
        }.start()
    }

    // ---------------- category sheet ----------------

    fun closeSheet() {
        try { sheet?.let { wm?.removeView(it) } } catch (e: Exception) { }
        sheet = null
    }

    private fun openCategory(ctx: Context, cat: String) {
        closeSheet()
        // Liquid glass sheet (v2.8.0): a glass panel from the face
        // tokens, floating over a real backdrop blur — the window
        // itself blurs what is behind it (API 31+).
        val sheetPalette = Themes.current(ctx)
        val root = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.panel(ctx, sheetPalette, Glass.RADIUS_PANEL, alpha = 226)
            setPadding(dp(ctx, 18), dp(ctx, 16), dp(ctx, 18), dp(ctx, 16))
        }
        val title = TextView(ctx).apply {
            text = when (cat) {
                "macros" -> "Macros — tap to run (ask-first steps still ask)"
                "scripts" -> "Scripts — tap to run; output is live below"
                "intents" -> "Intents library — tap to fire for real"
                "code" -> "Code library — skills, commands, chains, snippets, builds"
                else -> "System — Sense and device"
            }
            textSize = 16f; setTextColor(sheetPalette.text)
        }
        root.addView(title)
        // Code-library controls (2026-12-13 skills wave): category
        // chips + live search over EVERY entry — the old sheet
        // silently showed only the first 60.
        var rebuildCode: () -> Unit = {}
        var codeQuery = ""
        var codeCat = "All"
        if (cat == "code") {
            val search = EditText(ctx).apply {
                hint = "Search skills, commands, chains…"
                textSize = 14f; setTextColor(sheetPalette.text)
                setHintTextColor(sheetPalette.muted)
                addTextChangedListener(object : TextWatcher {
                    override fun afterTextChanged(t: Editable?) {
                        codeQuery = t?.toString() ?: ""; rebuildCode()
                    }
                    override fun beforeTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                    override fun onTextChanged(t: CharSequence?, a: Int, b: Int, c: Int) {}
                })
            }
            root.addView(search)
            val chipRow = LinearLayout(ctx).apply { orientation = LinearLayout.HORIZONTAL }
            for (c in SenseCatalog.CATEGORIES) {
                chipRow.addView(Button(ctx).apply {
                    text = c; textSize = 12f
                    setOnClickListener { codeCat = c; rebuildCode() }
                })
            }
            root.addView(HorizontalScrollView(ctx).apply { addView(chipRow) })
        }
        val output = TextView(ctx).apply {
            textSize = 13f; setTextColor(sheetPalette.text); text = ""
        }
        val scroll = ScrollView(ctx).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        val list = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll)

        fun row(label: String, work: () -> String) {
            val b = Button(ctx).apply {
                text = label; textSize = 13f
                setOnClickListener {
                    output.text = "Working: $label…"
                    Thread {
                        val r = try { work() } catch (e: Exception) { "FAILED: ${e.message}" }
                        main.post { output.text = r.take(1500) }
                    }.start()
                }
            }
            list.addView(b)
        }

        when (cat) {
            "macros" -> {
                val ms = SenseStore.macros(ctx)
                if (ms.isEmpty()) list.addView(note(ctx, "No macros yet. Start a recording from the System category, use the phone, then save it here by name."))
                for (m in ms) row("Run macro: ${m.name} (${m.steps.length()} steps)") {
                    val r = SenseActions.runMacro(ctx, m.name, approved = false)
                    "${if (r.ok) "OK" else "STOPPED"}: ${r.detail}"
                }
                row(if (SenseActions.recording) "Stop recording & save as 'Radial macro'" else "Start recording a macro") {
                    if (SenseActions.recording) {
                        val r = SenseActions.stopRecording(ctx, "Radial macro")
                        "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                    } else { SenseActions.startRecording(); "Recording — taps and app switches are being captured as steps. Fire this row again to save." }
                }
            }
            "scripts" -> {
                val ss = SenseStore.scripts(ctx)
                if (ss.isEmpty()) list.addView(note(ctx, "No saved scripts yet — the code library's snippets run from the Code Library category, and scripts saved there land here."))
                for (s in ss) row("Run script: ${s.name}") {
                    val r = SenseActions.runScript(ctx, s.name)
                    "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                }
                row("Stop the running script") {
                    SenseActions.requestStop()
                    "Stop requested. A running shell/Termux step finishes its current command; nothing new starts."
                }
            }
            "intents" -> {
                for (e in SenseCatalog.INTENTS) row(e.name) {
                    val r = SenseActions.fireIntent(ctx, e, emptyMap())
                    "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                }
            }
            "code" -> {
                rebuildCode = {
                    list.removeAllViews()
                    val entries = SenseCatalog.searchCode(ctx, codeQuery)
                        .filter { codeCat == "All" || it.category == codeCat }
                    list.addView(note(ctx,
                        "${entries.size} entries" +
                        if (codeCat != "All") " in $codeCat" else " — pick a category or search"))
                    for (e in entries) {
                        val label = if (e.kind == "SKILL")
                            "${e.name} · ${e.category}\n${e.detail.lineSequence().first().take(90)}"
                        else "${e.name} · ${e.category}"
                        row(label) {
                            val (ok, out) = SenseCatalog.runCode(ctx, e, approved = false)
                            "${if (ok) "OK" else "STOPPED/FAILED"}: $out"
                        }
                    }
                }
                rebuildCode()
            }
            else -> { // system
                row("Sense: look at the screen now") {
                    val r = SenseActions.fireLook(ctx); "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"
                }
                row("Erase what Sense has learned about what you use") {
                    val ok = SenseStore.eraseUsage(ctx)
                    if (ok) "Erased — Sense now remembers ${SenseStore.usage(ctx).size} shortcuts." else "FAILED: erase did not write"
                }
                row("Hide the Sense button (bring it back in the Forge)") {
                    detach()
                    "Sense button hidden. Bring it back in the Forge."
                }
            }
        }
        root.addView(output)
        if (cat == "scripts") {
            // Live console: while a script runs, the sheet shows its
            // output lines as they land (SenseActions.liveOutput).
            val poller = object : Runnable {
                override fun run() {
                    if (sheet == null) return
                    if (SenseActions.scriptRunning) {
                        output.text = SenseActions.liveOutput.joinToString("\n").takeLast(1500)
                    }
                    main.postDelayed(this, 500)
                }
            }
            main.postDelayed(poller, 500)
        }
        val close = Button(ctx).apply {
            text = "Close"
            setOnClickListener { closeSheet() }
        }
        root.addView(close)

        Glass.glassify(root, sheetPalette)

        val dm = ctx.resources.displayMetrics
        sheetParams = WindowManager.LayoutParams(
            (dm.widthPixels * 0.92f).toInt(), (dm.heightPixels * 0.78f).toInt(),
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_BLUR_BEHIND,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
            if (android.os.Build.VERSION.SDK_INT >= 31) blurBehindRadius = dp(ctx, 28)
        }
        sheet = root
        try { wm?.addView(root, sheetParams) } catch (e: Exception) {
            EventOutbox.record(ctx, "SENSE", JSONObject().put("what", "sheet-failed").put("detail", e.message ?: ""))
        }
    }

    private fun note(ctx: Context, text: String): TextView = TextView(ctx).apply {
        this.text = text; textSize = 13f; setTextColor(Themes.current(ctx).muted)
        setPadding(4, dp(ctx, 8), 4, dp(ctx, 8))
    }
}
