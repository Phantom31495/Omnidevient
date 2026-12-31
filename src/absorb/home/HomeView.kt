package com.zachery.omnidevient.absorb.home

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.GridLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.OmniTokens
import com.zachery.omnidevient.face.Palette
import com.zachery.omnidevient.face.Themes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * UNIFIED HOME VIEW — the one Home surface of the one app
 * (Nexus face + Omni doors, Zachary 2026-12-23). Built by
 * [build] and hosted by the existing `.roles.HomeActivity`
 * (coordinator integration: HomeActivity.onCreate becomes
 * setContentView(HomeView.build(...)) — see patch plan).
 * Grade: PARTIAL — compiles host-side against android.jar;
 * on-phone visual/HOME proof owed, HOME pick is Zachary's tap.
 *
 * Everything the removed floating widgets did now lives HERE,
 * in-activity: Sense rings = ring drawer (long-press anywhere
 * or the Ring button), quick toggles row, search + chips.
 * This file creates NO WindowManager overlay, ever. If it is
 * not on the Home screen, it is not floating over anything.
 *
 * House skin only: Themes palette + Glass drawables, hands-first
 * targets ≥ [HomeCore.TOUCH_MIN_DP]dp, large type.
 */
object HomeView {

    /** Callbacks the hosting activity supplies; view owns no state. */
    interface Host {
        /** Launch an app/door/clone. Return false if it didn't open. */
        fun launch(item: HomeCore.AppItem): Boolean
        /** Fire a ring segment id via SenseActions.fireById. */
        fun fireRing(segmentId: String)
        /** In-app toggle flipped (torch, omni-watch...). */
        fun toggleInApp(toggle: HomeCore.Toggle)
        /** Current catalog + folders + live toggle states. */
        fun catalog(): List<HomeCore.AppItem>
        fun folders(): List<HomeCore.Folder>
        fun liveToggles(): Map<String, Boolean>
        /** Middle-ring shortcut segments (SenseActions.middleRing). */
        fun middleRing(): List<HomeCore.RingDrawer.Segment>
    }

    fun build(context: Context, host: Host): View {
        val palette = Themes.current(context)
        fun dp(v: Int): Int = (v * context.resources.displayMetrics.density).toInt()

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = Glass.backdrop(palette)
            setPadding(dp(16), dp(28), dp(16), dp(12))
        }

        // ---- clock / date (Nexus status + Omni home face) ----
        val clock = TextView(context).apply {
            textSize = 44f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(palette.text)
        }
        val dateLine = TextView(context).apply {
            textSize = OmniTokens.TYPE_TITLE
            setTextColor(palette.muted)
            setPadding(0, 0, 0, dp(10))
        }
        fun tickClock() {
            val now = Date()
            clock.text = SimpleDateFormat("h:mm", Locale.US).format(now)
            dateLine.text = SimpleDateFormat("EEEE, MMMM d", Locale.US).format(now)
        }
        tickClock()
        root.addView(clock)
        root.addView(dateLine)

        // ---- quick toggles row ----
        val toggleRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fun renderToggles() {
            toggleRow.removeAllViews()
            for (t in HomeCore.withLiveStates(host.liveToggles())) {
                toggleRow.addView(Button(context).apply {
                    text = "${t.label}\n${t.stateWords}"
                    textSize = OmniTokens.TYPE_CAPTION
                    isAllCaps = false
                    minHeight = dp(HomeCore.TOUCH_MIN_DP)
                    minWidth = dp(HomeCore.TOUCH_MIN_DP)
                    background = Glass.control(context, palette, primary = t.on)
                    setTextColor(if (t.on) Glass.onAccent(palette.accent) else palette.text)
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                    contentDescription = "${t.label}, ${t.stateWords}" +
                        if (t.needsSettingsTap) ", opens Settings" else ""
                    setOnClickListener {
                        val action = t.settingsAction
                        if (action != null) {
                            // Declared-not-seized: Zachary's tap in
                            // the system panel completes the toggle.
                            try {
                                context.startActivity(Intent(action)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            } catch (e: Exception) {
                                try {
                                    context.startActivity(Intent(
                                        android.provider.Settings.ACTION_SETTINGS)
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                } catch (e2: Exception) { }
                            }
                        } else {
                            host.toggleInApp(HomeCore.toggleTapped(t))
                            renderToggles()
                        }
                    }
                })
            }
        }
        renderToggles()
        root.addView(HorizontalScrollView(context).apply { addView(toggleRow) })

        // ---- search + chips ----
        var chip = HomeCore.Chip.ALL
        var query = ""
        val gridHost = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val recentsHost = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        val chipRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }

        lateinit var renderGridRef: (String?) -> Unit
        fun appButton(item: HomeCore.AppItem): Button = Button(context).apply {
            val badge = HomeCore.badgeLabel(item.badge)
            text = if (badge != null) "${item.label}  ($badge)" else item.label
            textSize = OmniTokens.TYPE_BODY_SM
            isAllCaps = false
            minHeight = dp(HomeCore.TOUCH_MIN_DP + 16)
            background = Glass.control(context, palette,
                primary = item.kind == HomeCore.Kind.OMNI_DOOR)
            setTextColor(
                if (item.kind == HomeCore.Kind.OMNI_DOOR) Glass.onAccent(palette.accent)
                else palette.text)
            contentDescription = item.label +
                (if (badge != null) ", $badge unread" else "") +
                (if (item.kind == HomeCore.Kind.FOLDER) ", folder" else "")
            setOnClickListener {
                if (item.kind == HomeCore.Kind.FOLDER) {
                    query = ""
                    renderGridRef(item.id)
                } else if (!host.launch(item)) {
                    text = "${item.label} — didn't open"
                }
            }
        }

        fun renderGrid(folderId: String? = null) {
            gridHost.removeAllViews()
            val items = host.catalog()
            val shown: List<HomeCore.AppItem> = when {
                folderId != null -> {
                    val folder = host.folders().firstOrNull { it.id == folderId }
                    if (folder != null) HomeCore.folderItems(folder, items) else emptyList()
                }
                query.isNotBlank() || chip != HomeCore.Chip.ALL ->
                    HomeCore.search(items, query, chip)
                else -> HomeCore.gridOrder(items, host.folders())
            }
            if (shown.isEmpty()) {
                gridHost.addView(TextView(context).apply {
                    text = if (query.isBlank()) "No apps here yet."
                           else "No app matches \"$query\"."
                    textSize = OmniTokens.TYPE_BODY
                    setTextColor(palette.muted)
                    setPadding(dp(4), dp(12), dp(4), dp(12))
                })
                return
            }
            // Paged grid, first page inline; further pages stack
            // below in the same scroll (hands-first: no tiny pager
            // dots to hunt). Page breaks are labelled for a11y.
            val pages = HomeCore.pages(shown)
            pages.forEachIndexed { pageIdx, page ->
                if (pages.size > 1) {
                    gridHost.addView(TextView(context).apply {
                        text = "Page ${pageIdx + 1} of ${pages.size}"
                        textSize = OmniTokens.TYPE_CAPTION
                        setTextColor(palette.muted)
                        setPadding(dp(4), dp(8), 0, dp(2))
                    })
                }
                val grid = GridLayout(context).apply {
                    columnCount = HomeCore.DEFAULT_GRID.columns
                }
                for (item in page) {
                    grid.addView(appButton(item).apply {
                        layoutParams = GridLayout.LayoutParams(
                            GridLayout.spec(GridLayout.UNDEFINED, 1f),
                            GridLayout.spec(GridLayout.UNDEFINED, 1f)
                        ).apply {
                            width = 0
                            setMargins(dp(3), dp(3), dp(3), dp(3))
                        }
                    })
                }
                gridHost.addView(grid)
            }
        }

        renderGridRef = { folderId -> renderGrid(folderId) }

        fun renderChips() {
            chipRow.removeAllViews()
            for (c in HomeCore.visibleChips(host.catalog())) {
                chipRow.addView(Button(context).apply {
                    text = c.label
                    textSize = OmniTokens.TYPE_BODY_SM
                    isAllCaps = false
                    minHeight = dp(HomeCore.TOUCH_MIN_DP)
                    background = Glass.control(context, palette, primary = c == chip)
                    setTextColor(if (c == chip) Glass.onAccent(palette.accent) else palette.text)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                    setOnClickListener { chip = c; renderChips(); renderGrid() }
                })
            }
        }

        fun renderRecents() {
            recentsHost.removeAllViews()
            val recent = HomeCore.recents(host.catalog())
            if (recent.isEmpty()) return
            recentsHost.addView(TextView(context).apply {
                text = "Recent: "
                textSize = OmniTokens.TYPE_CAPTION
                setTextColor(palette.muted)
                gravity = Gravity.CENTER_VERTICAL
            })
            for (item in recent) {
                recentsHost.addView(Button(context).apply {
                    text = item.label
                    textSize = OmniTokens.TYPE_CAPTION
                    isAllCaps = false
                    minHeight = dp(HomeCore.TOUCH_MIN_DP)
                    background = Glass.control(context, palette)
                    setTextColor(palette.text)
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
                    setOnClickListener { host.launch(item) }
                })
            }
        }

        val search = EditText(context).apply {
            hint = "Find an app — type a few letters"
            textSize = OmniTokens.TYPE_BODY
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            background = Glass.field(context, palette)
            minHeight = dp(HomeCore.TOUCH_MIN_DP)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, dp(10), 0, dp(4)) }
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString() ?: ""
                    renderGrid()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) { }
            })
        }
        root.addView(search)
        root.addView(HorizontalScrollView(context).apply { addView(chipRow) })
        root.addView(HorizontalScrollView(context).apply { addView(recentsHost) })

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(gridHost)
        }
        root.addView(scroll)

        // ---- ring drawer + dock ----
        val ringDrawer = RingDrawerView(context, palette) { segId -> host.fireRing(segId) }
        ringDrawer.visibility = View.GONE
        root.addView(ringDrawer)

        val dockRow = LinearLayout(context).apply { orientation = LinearLayout.HORIZONTAL }
        fun renderDock() {
            dockRow.removeAllViews()
            dockRow.addView(Button(context).apply {
                text = "Ring"
                textSize = OmniTokens.TYPE_BODY
                isAllCaps = false
                minHeight = dp(HomeCore.TOUCH_MIN_DP + 8)
                background = Glass.control(context, palette, primary = true)
                setTextColor(Glass.onAccent(palette.accent))
                contentDescription = "Open the Sense ring drawer"
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                ).apply { setMargins(dp(2), dp(4), dp(2), dp(2)) }
                setOnClickListener {
                    ringDrawer.rings = HomeCore.RingDrawer.rings(host.middleRing())
                    ringDrawer.visibility =
                        if (ringDrawer.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    ringDrawer.invalidate()
                }
            })
            for (item in HomeCore.dock(host.catalog())) {
                dockRow.addView(appButton(item).apply {
                    layoutParams = LinearLayout.LayoutParams(
                        0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
                    ).apply { setMargins(dp(2), dp(4), dp(2), dp(2)) }
                })
            }
        }
        renderDock()
        root.addView(dockRow)

        // Long-press anywhere on Home opens the ring drawer —
        // the pill's tap, re-homed. No overlay involved.
        root.setOnLongClickListener {
            ringDrawer.rings = HomeCore.RingDrawer.rings(host.middleRing())
            ringDrawer.visibility = View.VISIBLE
            ringDrawer.invalidate()
            true
        }

        renderChips()
        renderRecents()
        renderGrid()
        return root
    }

    /**
     * In-activity ring drawer: three concentric rings of labelled
     * segments (Sense inner/middle/outer, minus Mouse). Drawn on
     * a plain View inside Home — NOT a WindowManager overlay,
     * NOT TYPE_ACCESSIBILITY_OVERLAY. Tap a segment to fire it;
     * tap the centre to close.
     */
    class RingDrawerView(
        context: Context,
        private val palette: Palette,
        private val onFire: (String) -> Unit
    ) : View(context) {

        var rings: List<List<HomeCore.RingDrawer.Segment>> =
            HomeCore.RingDrawer.rings(emptyList())

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
        private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.DEFAULT_BOLD
        }

        init {
            minimumHeight = (440 * context.resources.displayMetrics.density).toInt()
            contentDescription = "Sense ring drawer. Tap a labelled segment, tap centre to close."
        }

        private fun ringColor(ring: Int): Int = when (ring) {
            0 -> palette.senseInner
            1 -> palette.senseMiddle
            else -> palette.senseOuter
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val density = resources.displayMetrics.density
            val cx = width / 2.0
            val cy = height / 2.0
            labelPaint.textSize = OmniTokens.TYPE_CAPTION * density
            for (ringSegs in rings) {
                ringSegs.forEachIndexed { i, seg ->
                    val (sx, sy) = HomeCore.RingDrawer.segmentCentre(
                        seg.ring, i, ringSegs.size, cx / density, cy / density)
                    val px = (sx * density).toFloat()
                    val py = (sy * density).toFloat()
                    val r = HomeCore.TOUCH_MIN_DP / 2f * density
                    fill.color = ringColor(seg.ring)
                    fill.alpha = 220
                    canvas.drawCircle(px, py, r, fill)
                    labelPaint.color = Glass.onAccent(ringColor(seg.ring))
                    canvas.drawText(seg.label, px,
                        py + labelPaint.textSize / 3f, labelPaint)
                }
            }
            // Centre close target.
            fill.color = palette.accent
            fill.alpha = 255
            canvas.drawCircle(cx.toFloat(), cy.toFloat(),
                HomeCore.TOUCH_MIN_DP / 2f * density, fill)
            labelPaint.color = Glass.onAccent(palette.accent)
            canvas.drawText("Close", cx.toFloat(),
                cy.toFloat() + labelPaint.textSize / 3f, labelPaint)
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.action != MotionEvent.ACTION_UP) return true
            val density = resources.displayMetrics.density.toDouble()
            val cx = width / 2.0 / density
            val cy = height / 2.0 / density
            val x = event.x / density
            val y = event.y / density
            if (kotlin.math.hypot(x - cx, y - cy) <= HomeCore.TOUCH_MIN_DP / 2.0) {
                visibility = GONE
                return true
            }
            val seg = HomeCore.RingDrawer.segmentAt(x, y, cx, cy, rings)
            if (seg != null) {
                visibility = GONE
                onFire(seg.id)
            }
            return true
        }
    }
}
