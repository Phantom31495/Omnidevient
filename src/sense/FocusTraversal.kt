package com.zachery.omnidevient.sense

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Rect
import android.view.Gravity
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zachery.omnidevient.door.OmniAccessibilityService

/**
 * FOCUS TRAVERSAL — Universal Switch / TalkBack mechanism
 * (Zachary's order 2026-12-17 00:23 CST): cycle the live screen's
 * UI endpoints (accessibility tree nodes: viewIdResourceName,
 * bounds, clickable/focusable, text/contentDescription) in reading
 * order like Tab, jump directional nearest-neighbour like arrow
 * keys, highlight ring + id/label readout on the current endpoint,
 * activate = node click/long-click. Mechanism extracted from how
 * TalkBack accessibility-focus traversal and Switch Access
 * scanning work: ordered actionable-node list, focus highlight,
 * activate on the focused node — fresh house code, no copied code.
 */
object FocusTraversal {
    var status by mutableStateOf("traversal idle — tap NEXT")
        private set
    var current: FocusCore.Endpoint? by mutableStateOf(null)
        private set
    private var endpoints: List<FocusCore.Endpoint> = emptyList()
    private var nodes: List<AccessibilityNodeInfo> = emptyList()
    private var index = -1
    private var wm: WindowManager? = null
    private var ringView: ComposeHostView? = null
    private var ringParams: WindowManager.LayoutParams? = null

    private fun collect(root: AccessibilityNodeInfo,
                        out: MutableList<Pair<FocusCore.Endpoint,
                            AccessibilityNodeInfo>>) {
        val rect = Rect(); root.getBoundsInScreen(rect)
        val label = (root.contentDescription?.toString()
            ?: root.text?.toString() ?: "").trim()
        val actionable = root.isClickable || root.isLongClickable ||
            root.isFocusable || root.isEditable || root.isCheckable ||
            root.isScrollable
        if (root.isVisibleToUser && rect.width() > 8 && rect.height() > 8 &&
            (actionable || label.isNotEmpty()) &&
            root.packageName?.toString() != "com.zachery.omnidevient") {
            out.add(FocusCore.Endpoint(
                root.viewIdResourceName ?: "",
                label.ifEmpty { root.className?.toString()
                    ?.substringAfterLast('.') ?: "node" },
                rect.left, rect.top, rect.right, rect.bottom,
                root.isClickable, root.isLongClickable,
                root.isFocusable, root.isEditable) to root)
        }
        for (i in 0 until root.childCount) {
            root.getChild(i)?.let { collect(it, out) }
        }
    }

    /** Re-read the live tree; keep selection on same id+bounds. */
    fun refresh(): Boolean {
        val svc = OmniAccessibilityService.instance
        if (svc == null) { status = "traversal: accessibility not bound"; return false }
        val root = try { svc.rootInActiveWindow } catch (e: Exception) { null }
        if (root == null) { status = "traversal: no active window root"; return false }
        val found = mutableListOf<Pair<FocusCore.Endpoint, AccessibilityNodeInfo>>()
        collect(root, found)
        val ordered = FocusCore.readingOrder(found.map { it.first })
        val byKey = found.associateBy {
            "${it.first.id}|${it.first.left},${it.first.top}" }
        endpoints = ordered
        nodes = ordered.mapNotNull {
            byKey["${it.id}|${it.left},${it.top}"]?.second }
        if (endpoints.size != nodes.size) {
            // duplicate id+bounds collapsed: rebuild aligned pairs
            val pairs = found.sortedWith(compareBy(
                { ordered.indexOf(it.first) }))
            endpoints = pairs.map { it.first }; nodes = pairs.map { it.second }
        }
        val cur = current
        index = if (cur == null) -1 else endpoints.indexOfFirst {
            it.id == cur.id && it.left == cur.left && it.top == cur.top }
        return endpoints.isNotEmpty()
    }

    private fun show(ctx: Context) {
        val e = endpoints.getOrNull(index)
        current = e
        if (e == null) { status = "traversal: no endpoints"; hideRing(); return }
        nodes.getOrNull(index)?.performAction(
            AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS)
        status = "▸ ${index + 1}/${endpoints.size} ${e.readout} " +
            "@${e.left},${e.top}-${e.right},${e.bottom}" +
            (if (e.clickable) " click" else "") +
            (if (e.longClickable) " long" else "") +
            (if (e.editable) " edit" else "")
        showRing(ctx, e)
    }

    fun next(ctx: Context) {
        if (!refresh()) { status = "traversal: 0 endpoints on screen"; return }
        index = FocusCore.step(endpoints, index, +1); show(ctx)
    }

    fun prev(ctx: Context) {
        if (!refresh()) { status = "traversal: 0 endpoints on screen"; return }
        index = FocusCore.step(endpoints, index, -1); show(ctx)
    }

    fun move(ctx: Context, dir: FocusCore.Dir) {
        if (!refresh()) { status = "traversal: 0 endpoints on screen"; return }
        if (index !in endpoints.indices) index = 0
        val target = FocusCore.directional(endpoints, index, dir)
        if (target < 0) {
            status = "▸ ${dir.name.lowercase()}: no endpoint that way — " +
                (current?.readout ?: "")
            return
        }
        index = target; show(ctx)
    }

    fun activate(ctx: Context, long: Boolean = false) {
        if (!refresh() || index !in endpoints.indices) {
            status = "traversal: nothing selected — tap NEXT first"; return
        }
        val node = nodes.getOrNull(index)
        val e = endpoints[index]
        val action = if (long) AccessibilityNodeInfo.ACTION_LONG_CLICK
            else AccessibilityNodeInfo.ACTION_CLICK
        val ok = node?.performAction(action) == true
        if (ok) {
            status = "▸ ${if (long) "long-click" else "click"} ${e.readout} done"
        } else {
            // node refused: gesture at centre via MousePad cursor lane
            MousePad.cursorX = e.cx.toFloat(); MousePad.cursorY = e.cy.toFloat()
            if (long) MousePad.rightClick() else MousePad.leftClick()
            status = "▸ ${e.readout} node refused — gesture @${e.cx},${e.cy}"
        }
    }

    fun global(action: Int, name: String) {
        val svc = OmniAccessibilityService.instance
        val ok = svc?.performGlobalAction(action) == true
        status = "▸ $name ${if (ok) "done" else "refused"}"
        index = -1; current = null; hideRing()
    }

    private fun showRing(ctx: Context, e: FocusCore.Endpoint) {
        try {
            if (wm == null) wm = ctx.getSystemService(
                Context.WINDOW_SERVICE) as WindowManager
            if (ringView == null) {
                val v = ComposeHostView(ctx) {
                    val cur = current
                    Box(Modifier.fillMaxSize()
                        .border(4.dp, Color(0xFF00E676),
                            RoundedCornerShape(10.dp))
                        .background(Color(0xFF00E676).copy(alpha = 0.12f),
                            RoundedCornerShape(10.dp))
                        .padding(2.dp)) {
                        if (cur != null) Text(cur.readout,
                            color = Color.Black, fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.background(Color(0xFF00E676))
                                .padding(horizontal = 4.dp))
                    }
                }
                ringView = v
                ringParams = WindowManager.LayoutParams(
                    e.right - e.left, e.bottom - e.top,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
                    PixelFormat.TRANSLUCENT).apply {
                    gravity = Gravity.TOP or Gravity.START
                    x = e.left; y = e.top
                }
                wm?.addView(v, ringParams)
            } else {
                val p = ringParams ?: return
                p.width = e.right - e.left; p.height = e.bottom - e.top
                p.x = e.left; p.y = e.top
                wm?.updateViewLayout(ringView, p)
            }
        } catch (ex: Exception) {
            status = "$status (ring failed: ${ex.message})"
        }
    }

    fun hideRing() {
        try { ringView?.let { wm?.removeView(it) } } catch (e: Exception) { }
        ringView = null; ringParams = null
    }
}
