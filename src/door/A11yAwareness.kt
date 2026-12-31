package com.zachery.omnidevient.door

import android.accessibilityservice.AccessibilityServiceInfo
import android.content.Context
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * A11Y AWARENESS — the reading half of the accessibility organ
 * (v2.10.0). Everything here OBSERVES: the Settings enabled-list
 * (his grant), the bound service's declared capabilities/flags/
 * event types as the platform reports them back, the live window
 * set, foreground package, inbound event counts, and the persisted
 * keep-alive state. Nothing here acts on the screen; acting is
 * A11yAction / A11yEngine. The split is the point: a reader can
 * never accidentally become a driver.
 *
 * Every value is read live at call time. Where the service is not
 * bound, the answer says so (bound=false, capabilities=null)
 * instead of dressing the XML declaration up as fact — the
 * granted-vs-declared gap the 2026-12-15 deep-dive flagged.
 */
object A11yAwareness {

    const val COMPONENT = "com.zachery.omnidevient/.door.OmniAccessibilityService"

    /** His grant, as Settings records it. Read-only; never written here. */
    fun enabledInSettings(context: Context): Boolean {
        val enabled = try {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: ""
        } catch (e: Exception) { "" }
        return enabled.split(':').any {
            it.equals(COMPONENT, true) ||
                it.equals("com.zachery.omnidevient/com.zachery.omnidevient.door.OmniAccessibilityService", true)
        }
    }

    fun isBound(): Boolean = OmniAccessibilityService.instance != null

    /**
     * Capabilities as the PLATFORM reports them for the bound
     * service (serviceInfo), not as the config XML declares them.
     * Null when unbound — unbound means unknown, not absent.
     */
    fun capabilities(): A11yCore.Capabilities? {
        val info = try {
            OmniAccessibilityService.instance?.serviceInfo
        } catch (e: Exception) { null } ?: return null
        val caps = info.capabilities
        val flags = info.flags
        return A11yCore.Capabilities(
            retrieveWindowContent =
                caps and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT != 0,
            performGestures =
                caps and AccessibilityServiceInfo.CAPABILITY_CAN_PERFORM_GESTURES != 0,
            takeScreenshot =
                caps and AccessibilityServiceInfo.CAPABILITY_CAN_TAKE_SCREENSHOT != 0,
            reportViewIds =
                flags and AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS != 0,
            retrieveInteractiveWindows =
                flags and AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS != 0,
            includeNotImportantViews =
                flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS != 0,
            isAccessibilityTool = try { info.isAccessibilityTool } catch (e: Exception) { false }
        )
    }

    /** Event types the platform will actually deliver, by name. */
    fun subscribedEventTypes(): List<String> {
        val info = try {
            OmniAccessibilityService.instance?.serviceInfo
        } catch (e: Exception) { null } ?: return emptyList()
        val known = listOf(
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED to "typeWindowStateChanged",
            AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED to "typeWindowContentChanged",
            AccessibilityEvent.TYPE_WINDOWS_CHANGED to "typeWindowsChanged",
            AccessibilityEvent.TYPE_VIEW_CLICKED to "typeViewClicked",
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED to "typeViewLongClicked",
            AccessibilityEvent.TYPE_VIEW_SELECTED to "typeViewSelected",
            AccessibilityEvent.TYPE_VIEW_SCROLLED to "typeViewScrolled",
            AccessibilityEvent.TYPE_VIEW_FOCUSED to "typeViewFocused",
            AccessibilityEvent.TYPE_VIEW_ACCESSIBILITY_FOCUSED to "typeViewAccessibilityFocused",
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED to "typeViewTextChanged",
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START to "typeTouchInteractionStart",
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END to "typeTouchInteractionEnd"
        )
        return known.filter { info.eventTypes and it.first != 0 }.map { it.second }
    }

    data class WindowSummary(
        val count: Int,
        val packages: List<String>,
        val activePackage: String,
        val rootReadable: Boolean
    )

    /**
     * The live window set, summarized without holding nodes: count,
     * the packages present, which package owns the active window,
     * and whether rootInActiveWindow yields a readable root.
     * Every node obtained is recycled before return.
     */
    fun windows(): WindowSummary {
        val service = OmniAccessibilityService.instance
            ?: return WindowSummary(0, emptyList(), "", false)
        val pkgs = linkedSetOf<String>()
        var count = 0
        var activePkg = ""
        try {
            val wins = service.windows ?: emptyList()
            count = wins.size
            for (w in wins) {
                val root = try { w.root } catch (e: Exception) { null } ?: continue
                val pkg = root.packageName?.toString() ?: ""
                if (pkg.isNotEmpty()) pkgs += pkg
                if (w.isActive && pkg.isNotEmpty()) activePkg = pkg
                try { root.recycle() } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
        var rootReadable = false
        try {
            val root = service.rootInActiveWindow
            if (root != null) {
                rootReadable = true
                if (activePkg.isEmpty()) {
                    activePkg = root.packageName?.toString() ?: ""
                }
                try { root.recycle() } catch (e: Exception) { }
            }
        } catch (e: Exception) { }
        return WindowSummary(count, pkgs.toList(), activePkg, rootReadable)
    }

    /** The persisted keep-alive state (door/a11y.json), or null. */
    fun persistedState(context: Context): JSONObject? = try {
        val f = File(File(context.getExternalFilesDir(null), "door"), "a11y.json")
        if (f.isFile) JSONObject(f.readText()) else null
    } catch (e: Exception) { null }

    /** Milliseconds since the state file was written; -1 if none. */
    fun stateAgeMs(context: Context): Long {
        val at = persistedState(context)?.optLong("atMs", 0L) ?: 0L
        return if (at <= 0L) -1L else System.currentTimeMillis() - at
    }

    /**
     * The organ's full self-report as JSON — the single read the
     * probe, the Sense pill and the face all consume, so no
     * surface invents its own version of the truth.
     */
    fun report(context: Context): JSONObject {
        val service = OmniAccessibilityService.instance
        val bound = service != null
        val enabled = enabledInSettings(context)
        val machine = OmniAccessibilityService.machine
        val health = A11yCore.health(enabled, bound, machine.state)
        val caps = capabilities()
        val win = windows()
        val fg = service?.foregroundPackage ?: ""
        val events = service?.windowEvents ?: 0L
        val capsJson = if (caps == null) JSONObject.NULL else JSONObject()
            .put("retrieveWindowContent", caps.retrieveWindowContent)
            .put("performGestures", caps.performGestures)
            .put("takeScreenshot", caps.takeScreenshot)
            .put("reportViewIds", caps.reportViewIds)
            .put("retrieveInteractiveWindows", caps.retrieveInteractiveWindows)
            .put("includeNotImportantViews", caps.includeNotImportantViews)
            .put("isAccessibilityTool", caps.isAccessibilityTool)
            .put("missing", JSONArray(caps.missing()))
        val inbound = JSONObject()
        for ((k, v) in OmniAccessibilityService.inboundCounts()) inbound.put(k, v)
        return JSONObject()
            .put("enabledInSettings", enabled)
            .put("bound", bound)
            .put("health", health.name)
            .put("organLine", A11yCore.organLine(health, fg, events))
            .put("connState", machine.state.name)
            .put("connectCount", machine.connectCount)
            .put("disconnectCount", machine.disconnectCount)
            .put("interruptCount", machine.interruptCount)
            .put("rejectedTransitions", machine.rejectedTransitions)
            .put("lastConnectedMs", machine.lastConnectedMs)
            .put("lastDisconnectedMs", machine.lastDisconnectedMs)
            .put("lastEventMs", machine.lastEventMs)
            .put("foregroundPackage", fg)
            .put("lastPackage", service?.lastPackage ?: "")
            .put("windowEvents", events)
            .put("capabilities", capsJson)
            .put("subscribedEventTypes", JSONArray(subscribedEventTypes()))
            .put("windows", JSONObject()
                .put("count", win.count)
                .put("packages", JSONArray(win.packages))
                .put("activePackage", win.activePackage)
                .put("rootReadable", win.rootReadable))
            .put("inboundCounts", inbound)
            .put("stateAgeMs", stateAgeMs(context))
            .put("sdkInt", android.os.Build.VERSION.SDK_INT)
    }
}
