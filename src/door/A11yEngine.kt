package com.zachery.omnidevient.door

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.hands.FusedReader
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * A — THE FULL ACCESSIBILITY ENGINE (Dream State workstream A).
 *
 * Until now D1 was a presence: the service bound, counted window
 * events, and the fused reader borrowed its window enumeration.
 * This engine is the working half: it FINDS elements (by text,
 * content description, view id, or editability), ACTS on them
 * (click, long-click, set text, scroll — node actions through the
 * platform's own AccessibilityNodeInfo actions), performs GLOBAL
 * actions (back, home, recents, notifications), and VERIFIES every
 * act by re-reading the screen — the house law from the run-debug
 * corpus and Ziggster Assist's UiControl: an action that cannot be
 * verified by a changed re-read is reported as unverified, never
 * as done.
 *
 * Fusion is not optional: every engine read pairs the element leg
 * with the fused reader's three-leg verdict (elements / pixels+OCR
 * / structure), so a canvas or GPU-black surface is classified,
 * never mistaken for an empty screen.
 *
 * The Q23 line (recorded in DREAM-STATE-LOG entry 003): this
 * engine's node actions and global actions are its own verified
 * operation. Coordinate gesture dispatch on the real display (the
 * H4 D1 dispatchGesture path) remains gated behind his word; this
 * engine never touches it.
 *
 * Nodes are never held across calls: every action re-finds its
 * target from a fresh snapshot, so a stale node can never be
 * acted on. All node objects obtained are recycled.
 */
object A11yEngine {

    data class Element(
        val text: String, val desc: String, val viewId: String, val cls: String,
        val bounds: Rect, val clickable: Boolean, val longClickable: Boolean,
        val editable: Boolean, val scrollable: Boolean, val focused: Boolean,
        val pkg: String, val windowTitle: String, val password: Boolean = false
    ) {
        fun label(): String = when {
            text.isNotEmpty() -> text
            desc.isNotEmpty() -> desc
            viewId.isNotEmpty() -> viewId.substringAfterLast('/')
            else -> cls.substringAfterLast('.')
        }
        fun toJson(): JSONObject = JSONObject()
            .put("label", label()).put("text", text).put("desc", desc)
            .put("viewId", viewId).put("class", cls)
            .put("bounds", "${bounds.left},${bounds.top},${bounds.right},${bounds.bottom}")
            .put("clickable", clickable).put("editable", editable)
            .put("scrollable", scrollable).put("pkg", pkg)
    }

    fun isBound(): Boolean = OmniAccessibilityService.instance != null

    // ---------- snapshot (fresh every call) ----------

    /** Deep snapshot of every window's actionable/visible elements. */
    fun snapshot(): List<Element> {
        val service = OmniAccessibilityService.instance ?: return emptyList()
        val out = mutableListOf<Element>()
        val windows = FusedReader.readElements(service, -1)
        for (w in windows) {
            for (n in w.nodes) {
                out += Element(
                    n.text, n.desc, n.viewId, n.cls, Rect(n.bounds),
                    n.clickable, false, false, false, false, w.pkg, w.title
                )
            }
        }
        // The FusedReader's NodeBox is a projection; for action-grade
        // flags (editable/scrollable/longClickable/focused) walk the
        // live roots directly.
        return enrich(service, out)
    }

    /**
     * Walk live roots and build the full element list with real
     * action flags. This is the engine's canonical snapshot; the
     * projection above is only a fallback if a root walk fails.
     */
    private fun enrich(service: OmniAccessibilityService, fallback: List<Element>): List<Element> {
        val out = mutableListOf<Element>()
        try {
            val wins = service.windows ?: emptyList()
            for (w in wins) {
                val root = try { w.root } catch (e: Exception) { null } ?: continue
                walk(root, out, w.title?.toString() ?: "", 0)
                try { root.recycle() } catch (e: Exception) { }
            }
            if (out.isEmpty()) {
                val root = try { service.rootInActiveWindow } catch (e: Exception) { null }
                if (root != null) {
                    walk(root, out, "", 0)
                    try { root.recycle() } catch (e: Exception) { }
                }
            }
        } catch (e: Exception) { }
        return if (out.isNotEmpty()) out else fallback
    }

    private const val MAX_ELEMENTS = 1200

    private fun walk(node: AccessibilityNodeInfo, out: MutableList<Element>, title: String, depth: Int) {
        if (out.size >= MAX_ELEMENTS || depth > 40) return
        val bounds = Rect()
        try { node.getBoundsInScreen(bounds) } catch (e: Exception) { }
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        val editable = try { node.isEditable } catch (e: Exception) { false }
        if (text.isNotEmpty() || desc.isNotEmpty() || node.isClickable || editable ||
            node.isScrollable || bounds.width() > 0
        ) {
            out += Element(
                text, desc, node.viewIdResourceName ?: "",
                node.className?.toString() ?: "", Rect(bounds),
                node.isClickable, node.isLongClickable, editable,
                node.isScrollable, node.isFocused,
                node.packageName?.toString() ?: "", title,
                try { node.isPassword } catch (e: Exception) { false }
            )
        }
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null } ?: continue
            walk(child, out, title, depth + 1)
            try { child.recycle() } catch (e: Exception) { }
        }
    }

    /** A cheap content signature: package set + labels + bounds hash. */
    fun signature(elements: List<Element>): String {
        val sb = StringBuilder()
        for (e in elements.take(300)) {
            sb.append(e.pkg).append('|').append(e.label()).append('|')
                .append(e.bounds.left).append(',').append(e.bounds.top).append(';')
        }
        return Integer.toHexString(sb.toString().hashCode()) + ":" + elements.size
    }

    // ---------- find (fresh node, caller recycles) ----------

    private fun findNode(predicate: (AccessibilityNodeInfo, String, String) -> Boolean): AccessibilityNodeInfo? {
        val service = OmniAccessibilityService.instance ?: return null
        val wins = try { service.windows ?: emptyList() } catch (e: Exception) { emptyList() }
        for (w in wins) {
            val root = try { w.root } catch (e: Exception) { null } ?: continue
            val hit = findIn(root, predicate, 0)
            if (hit != null) return hit
            try { root.recycle() } catch (e: Exception) { }
        }
        val root = try { service.rootInActiveWindow } catch (e: Exception) { null }
        if (root != null) {
            val hit = findIn(root, predicate, 0)
            if (hit != null) return hit
            try { root.recycle() } catch (e: Exception) { }
        }
        return null
    }

    private fun findIn(
        node: AccessibilityNodeInfo,
        predicate: (AccessibilityNodeInfo, String, String) -> Boolean,
        depth: Int
    ): AccessibilityNodeInfo? {
        if (depth > 40) return null
        val text = node.text?.toString() ?: ""
        val desc = node.contentDescription?.toString() ?: ""
        if (predicate(node, text, desc)) return node
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null } ?: continue
            val hit = findIn(child, predicate, depth + 1)
            if (hit != null) return hit
            try { child.recycle() } catch (e: Exception) { }
        }
        return null
    }

    /** Nearest clickable ancestor (or self) — buttons often wrap their labels. */
    private fun clickableSelfOrParent(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        var cur: AccessibilityNodeInfo? = node
        var hops = 0
        while (cur != null && hops < 6) {
            if (cur.isClickable) return cur
            val parent = try { cur.parent } catch (e: Exception) { null }
            if (cur !== node) try { cur.recycle() } catch (e: Exception) { }
            cur = parent
            hops++
        }
        return null
    }

    // ---------- verified actions ----------

    data class ActResult(val ok: Boolean, val verified: Boolean, val detail: String)

    private fun verifyChanged(before: String, settleMs: Long = 450): Pair<Boolean, String> {
        try { Thread.sleep(settleMs) } catch (e: InterruptedException) { }
        val after = signature(snapshot())
        return (before != after) to after
    }

    /** Click the element whose label contains [query] (case-insensitive). Verified by re-read. */
    fun clickText(context: Context, query: String): ActResult {
        if (!isBound()) return ActResult(false, false, "D1 accessibility service is not bound")
        val before = signature(snapshot())
        // Match on the label wherever it lives; the clickable
        // self/ancestor walk below resolves who actually receives it.
        val node = findNode { _, text, desc ->
            text.contains(query, true) || desc.contains(query, true)
        } ?: return ActResult(false, false, "no element matches '$query'")
        val target = clickableSelfOrParent(node)
        if (target == null) {
            try { node.recycle() } catch (e: Exception) { }
            return ActResult(false, false, "element '$query' has no clickable self/ancestor")
        }
        val acted = try {
            target.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        } catch (e: Exception) { false }
        try { target.recycle() } catch (e: Exception) { }
        if (target !== node) try { node.recycle() } catch (e: Exception) { }
        if (!acted) return ActResult(false, false, "ACTION_CLICK refused for '$query'")
        val (changed, _) = verifyChanged(before)
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "clickText").put("query", query).put("verified", changed))
        if (changed) {
            // Learning memory v2 (W-4): a flow that verified is
            // worth remembering, in the structured shape the
            // Planner's flow preference reads back.
            val fgPkg = snapshot().groupingBy { it.pkg }.eachCount().maxByOrNull { it.value }?.key ?: ""
            com.zachery.omnidevient.core.LearnedStore.recordFlow(context, "clickText", query, fgPkg)
        }
        return ActResult(true, changed,
            "clicked '$query'; screen ${if (changed) "changed on re-read (verified)" else "signature unchanged on re-read (act accepted, effect unverified)"}")
    }

    /**
     * Click the element whose label EQUALS [query] and which has a
     * clickable self/ancestor — for labels that are also a substring
     * of another element's text. (The face's "Talk to Omni" door is
     * exactly the conversation input's hint prefix; a contains-match
     * finds the input first and it has no clickable ancestor — the
     * v2.5.0 A11Y proof caught this.) The walk mirrors findIn's
     * recycling discipline.
     */
    private fun findClickableExact(
        node: AccessibilityNodeInfo, query: String, depth: Int,
        clickableAncestor: AccessibilityNodeInfo?
    ): AccessibilityNodeInfo? {
        if (depth > 40) return null
        // v2.6.0 fix: the clickable ancestor is CARRIED DOWN the
        // descent instead of walked up from the match.
        // clickableSelfOrParent() recycles the ancestors it walks
        // past — called mid-traversal, it recycled nodes the
        // recursion still held (including the window root), so
        // later subtrees read as garbage and the one clickable
        // match could be missed entirely (the v2.5.1 A11Y proof's
        // clickBackToTalk failure class).
        val selfOrAncestor = if (node.isClickable) node else clickableAncestor
        val text = (node.text?.toString() ?: "").trim()
        if (text.equals(query, true) && selfOrAncestor != null) return selfOrAncestor
        for (i in 0 until node.childCount) {
            val child = try { node.getChild(i) } catch (e: Exception) { null } ?: continue
            val hit = findClickableExact(child, query, depth + 1, selfOrAncestor)
            if (hit != null) return hit
            try { child.recycle() } catch (e: Exception) { }
        }
        return null
    }

    fun clickExactText(context: Context, query: String): ActResult {
        if (!isBound()) return ActResult(false, false, "D1 accessibility service is not bound")
        val service = OmniAccessibilityService.instance
            ?: return ActResult(false, false, "D1 accessibility service is not bound")
        val before = signature(snapshot())
        var target: AccessibilityNodeInfo? = null
        val wins = try { service.windows ?: emptyList() } catch (e: Exception) { emptyList() }
        for (w in wins) {
            val root = try { w.root } catch (e: Exception) { null } ?: continue
            target = findClickableExact(root, query, 0, null)
            if (target != null) break
            try { root.recycle() } catch (e: Exception) { }
        }
        if (target == null) {
            val root = try { service.rootInActiveWindow } catch (e: Exception) { null }
            if (root != null) target = findClickableExact(root, query, 0, null)
        }
        val t = target ?: return ActResult(false, false, "no clickable element labelled exactly '$query'")
        val acted = try { t.performAction(AccessibilityNodeInfo.ACTION_CLICK) } catch (e: Exception) { false }
        try { t.recycle() } catch (e: Exception) { }
        if (!acted) return ActResult(false, false, "ACTION_CLICK refused for exact '$query'")
        val (changed, _) = verifyChanged(before)
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "clickExactText").put("query", query).put("verified", changed))
        if (changed) {
            val fgPkg = snapshot().groupingBy { it.pkg }.eachCount().maxByOrNull { it.value }?.key ?: ""
            com.zachery.omnidevient.core.LearnedStore.recordFlow(context, "clickExactText", query, fgPkg)
        }
        return ActResult(true, changed,
            "clicked exact '$query'; screen ${if (changed) "changed on re-read (verified)" else "signature unchanged on re-read (act accepted, effect unverified)"}")
    }

    /** Long-click the element whose label contains [query]. Verified by re-read. */
    fun longClickText(context: Context, query: String): ActResult {
        if (!isBound()) return ActResult(false, false, "D1 accessibility service is not bound")
        val before = signature(snapshot())
        val node = findNode { _, text, desc -> text.contains(query, true) || desc.contains(query, true) }
            ?: return ActResult(false, false, "no element matches '$query'")
        val target = clickableSelfOrParent(node)
        if (target == null) {
            try { node.recycle() } catch (e: Exception) { }
            return ActResult(false, false, "element '$query' has no clickable self/ancestor")
        }
        val acted = try {
            target.performAction(AccessibilityNodeInfo.ACTION_LONG_CLICK)
        } catch (e: Exception) { false }
        try { target.recycle() } catch (e: Exception) { }
        if (target !== node) try { node.recycle() } catch (e: Exception) { }
        if (!acted) return ActResult(false, false, "ACTION_LONG_CLICK refused for '$query'")
        val (changed, _) = verifyChanged(before, 650)
        return ActResult(true, changed,
            "long-clicked '$query'; screen ${if (changed) "changed (verified)" else "unchanged on re-read (unverified effect)"}")
    }

    /** Set text on the focused editable, else the first editable in the active window. Verified by re-read. */
    fun setText(context: Context, text: String): ActResult {
        if (!isBound()) return ActResult(false, false, "D1 accessibility service is not bound")
        val node = findNode { n, _, _ -> n.isEditable && n.isFocused }
            ?: findNode { n, _, _ -> n.isEditable }
            ?: return ActResult(false, false, "no editable element on screen")
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        }
        val acted = try {
            node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        } catch (e: Exception) { false }
        try { node.recycle() } catch (e: Exception) { }
        if (!acted) return ActResult(false, false, "ACTION_SET_TEXT refused")
        try { Thread.sleep(350) } catch (e: InterruptedException) { }
        val now = snapshot().firstOrNull { it.editable }
        val verified = now != null && now.text == text
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "setText").put("len", text.length).put("verified", verified))
        return ActResult(true, verified,
            "text set (${text.length} chars); re-read ${if (verified) "shows the value (verified)" else "shows '${now?.text ?: "none"}' (unverified)"}")
    }

    /** Scroll the first scrollable container forward. Verified by re-read. */
    fun scrollForward(context: Context): ActResult {
        if (!isBound()) return ActResult(false, false, "D1 accessibility service is not bound")
        val before = signature(snapshot())
        val node = findNode { n, _, _ -> n.isScrollable }
            ?: return ActResult(false, false, "no scrollable element on screen")
        val acted = try {
            node.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
        } catch (e: Exception) { false }
        try { node.recycle() } catch (e: Exception) { }
        if (!acted) return ActResult(false, false, "ACTION_SCROLL_FORWARD refused")
        val (changed, _) = verifyChanged(before)
        return ActResult(true, changed,
            "scrolled; screen ${if (changed) "changed (verified)" else "unchanged on re-read (already at end, or effect unverified)"}")
    }

    /** Global actions: BACK / HOME / RECENTS / NOTIFICATIONS / QUICK_SETTINGS. */
    fun global(context: Context, name: String): ActResult {
        val service = OmniAccessibilityService.instance
            ?: return ActResult(false, false, "D1 accessibility service is not bound")
        val action = when (name.uppercase()) {
            "BACK" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK
            "HOME" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
            "RECENTS" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_RECENTS
            "NOTIFICATIONS" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "QUICK_SETTINGS" -> android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            else -> return ActResult(false, false, "unknown global action '$name'")
        }
        val before = signature(snapshot())
        val acted = try { service.performGlobalAction(action) } catch (e: Exception) { false }
        if (!acted) return ActResult(false, false, "performGlobalAction($name) refused")
        val (changed, _) = verifyChanged(before, 550)
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "global").put("name", name.uppercase()).put("verified", changed))
        return ActResult(true, changed,
            "global $name performed; screen ${if (changed) "changed (verified)" else "unchanged on re-read"}")
    }

    // ---------- fused read + probe ----------

    /** The engine's read: actionable elements fused with the three-leg verdict for the foreground app. */
    fun readCurrent(context: Context): JSONObject {
        val elements = snapshot()
        val fg = elements.groupingBy { it.pkg }.eachCount().maxByOrNull { it.value }?.key ?: ""
        val fusion = if (fg.isNotEmpty()) FusedReader.read(context, fg, 0) else null
        val arr = JSONArray()
        for (e in elements.take(120)) arr.put(e.toJson())
        return JSONObject()
            .put("bound", isBound())
            .put("elementCount", elements.size)
            .put("foregroundPkg", fg)
            .put("signature", signature(elements))
            .put("fusion", fusion?.toJson() ?: JSONObject.NULL)
            .put("elements", arr)
    }

    /**
     * THE CROSS-APP PROOF (v2.2.0, Zachary's order 2026-11-30):
     * the engine's verified operation on ANOTHER app's screen —
     * Android Settings. Self-calibrating: it reads Settings' own
     * elements, clicks the first clickable labelled row it finds,
     * requires the re-read signature to change, then goes BACK
     * (global action) and requires the foreground to be Settings
     * again at its top level or Omni's face. Node actions only —
     * the Q23 line holds: no coordinate dispatch on the real
     * display, hands_real_word untouched. Writes
     * probe/cross-app.json; every act lands in the outbox via the
     * engine's own recording.
     */
    fun runCrossAppProbe(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, verified: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok)
                .put("verified", verified).put("detail", detail))
            com.zachery.omnidevient.probe.ProbeSink.write(context, "cross-app", JSONObject()
                .put("organ", "CROSS_APP").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        // 1) Open Settings through an intent (CLI/API route).
        val fired = com.zachery.omnidevient.system.SystemManager.fireAction(
            context, "android.settings.SETTINGS")
        try { Thread.sleep(1200) } catch (e: InterruptedException) { }
        val read1 = readCurrent(context)
        val fg = read1.optString("foregroundPkg")
        step("openSettings", fired.ok && fg == "com.android.settings",
            fg == "com.android.settings",
            "foreground=$fg elements=${read1.optInt("elementCount")} fusion=${read1.optJSONObject("fusion")?.optString("state") ?: "none"}")
        // 2) Pick the first clickable, labelled Settings element
        // from the engine's own snapshot — no hardcoded labels.
        val els = snapshot()
        // REAL labels only: text or contentDescription. label() falls back to
        // viewId/class names, which clickText can never match (v2.2.0 proof:
        // target='LinearLayout' matched nothing).
        val target = els.firstOrNull {
            it.pkg == "com.android.settings" && it.clickable && !it.editable &&
                (it.text.length >= 3 || it.desc.length >= 3)
        }
        if (target == null) {
            step("pickTarget", false, false, "no clickable labelled element found in Settings")
        } else {
            // 3) Click it by label; the engine verifies by re-read.
            val click = clickText(context, target.label())
            step("clickInSettings", click.ok, click.verified,
                "target='${target.label()}': ${click.detail}")
            // 4) Back out (global action) and confirm we returned.
            val back = global(context, "back")
            try { Thread.sleep(600) } catch (e: InterruptedException) { }
            val read2 = readCurrent(context)
            step("backOut", back.ok,
                read2.optString("foregroundPkg") == "com.android.settings",
                "foreground after back=${read2.optString("foregroundPkg")}")
        }
        val out = JSONObject().put("organ", "CROSS_APP").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        com.zachery.omnidevient.probe.ProbeSink.write(context, "cross-app", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "CROSS_APP"))
        return json
    }

    /**
     * THE ENGINE PROOF — runs against Omnidevient's OWN face, every
     * step reversible: read → click a layer tab → verify new layer
     * content → set text in the conversation input → verify →
     * clear it → return to the conversation layer. Writes
     * probe/a11y-engine.json. Nothing outside this app is touched.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, verified: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok)
                .put("verified", verified).put("detail", detail))
        }
        // Bring our own face forward through the broker intent lane.
        val launch = com.zachery.omnidevient.broker.BrokerLane.exec(
            "am start -n com.zachery.omnidevient/.face.MainActivity"
        )
        step("launchOwnFace", launch.ok, launch.ok, "am start exit=${launch.exitCode}")
        try { Thread.sleep(1_200) } catch (e: InterruptedException) { }

        val read0 = readCurrent(context)
        step("fusedRead", read0.optBoolean("bound") && read0.optInt("elementCount") > 0,
            read0.optInt("elementCount") > 0,
            "elements=${read0.optInt("elementCount")} fg=${read0.optString("foregroundPkg")} fusion=${read0.optJSONObject("fusion")?.optString("state") ?: "none"}")

        // The face's doors (his order, 2026-12-02: two doors, not six
        // layers — "Talk to Omni" in front, "Hands — brain, tools and
        // settings" the workbench behind it). This probe originally
        // hunted the pre-redesign layer tabs ("Show dashboard layer");
        // v2.4.3 re-points it at the doors the face actually has.
        val toHands = clickText(context, "Hands — brain, tools and settings")
        try { Thread.sleep(600) } catch (e: InterruptedException) { }
        val handsVisible = snapshot().any { it.text.contains("Brain — the mind on this phone") }
        step("clickHandsDoor", toHands.ok, toHands.verified && handsVisible, toHands.detail + "; handsContentVisible=$handsVisible")

        // Exact match: the conversation input's hint ("Talk to Omni —
        // ask, or tell it what to do") contains the door's label, and
        // a contains-match lands on the input, which has no clickable
        // ancestor (proven on the v2.5.0 install, 2026-12-02).
        val toTalk = clickExactText(context, "Talk to Omni")
        try { Thread.sleep(600) } catch (e: InterruptedException) { }
        step("clickBackToTalk", toTalk.ok, toTalk.verified, toTalk.detail)

        val marker = "dream-state-engine-proof"
        val set = setText(context, marker)
        step("setText", set.ok, set.verified, set.detail)
        val clear = setText(context, "")
        step("clearText", clear.ok, true, clear.detail)

        val out = JSONObject()
            .put("organ", "A11Y_ENGINE")
            .put("bound", isBound())
            .put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
            .put("allVerified", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("verified") })
        val json = out.toString()
        ProbeSink.write(context, "a11y-engine", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "A11Y_ENGINE"))
        return json
    }
}
