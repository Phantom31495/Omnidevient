package com.zachery.omnidevient.door

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import com.zachery.omnidevient.core.EventOutbox
import org.json.JSONObject
import java.io.File

/**
 * D1 — the accessibility channel, full base level (v2.10.0).
 * The being's own eyes-and-hands service of last resort (the
 * ladder's third rung; fitted DECLARATIVE — config in
 * res/xml/omni_accessibility_config.xml, no flag mutation from
 * code). Its fitting act is enablement, done through the broker
 * lane / his Settings tap, never from inside the service: this
 * class never writes Settings, never calls disableSelf, and
 * never re-enables itself. Keep-alive here means honest
 * accounting across death — persisted counters, reconnect
 * detection, degraded marking on interrupt — not self-granting.
 *
 * The organ is split three ways around this host:
 *  - A11yAwareness reads (enabled-list, capabilities as the
 *    platform reports them, windows, foreground, persisted state)
 *  - A11yAction executes (global catalog, validated gesture
 *    dispatch behind the Q23 word, guarded screenshot)
 *  - A11yEngine acts on named elements, verified by re-read
 * Pure decisions (gesture caps, connection machine, health
 * verdict, Sense organ line) live in A11yCore, headless-tested.
 *
 * State is persisted to door/a11y.json on every lifecycle change
 * and periodically on window events, so the readiness board and
 * the A11YFULL probe report FACT with a freshness timestamp,
 * never declaration. The pre-v2.10 keys (channel, connected,
 * windowEvents, lastPackage, atMs) are kept verbatim — DoorBoard
 * reads `connected` and must not break.
 */
class OmniAccessibilityService : AccessibilityService() {

    @Volatile var windowEvents: Long = 0
        private set
    @Volatile var lastPackage: String = ""
        private set
    @Volatile var foregroundPackage: String = ""
        private set

    override fun onServiceConnected() {
        val now = System.currentTimeMillis()
        restorePersisted()
        machine.on(A11yCore.ConnEvent.CONNECTED, now)
        instance = this
        writeState()
        EventOutbox.record(this, "A11Y", JSONObject()
            .put("what", if (machine.isReconnect) "reconnected" else "connected")
            .put("connectCount", machine.connectCount)
            .put("disconnectCount", machine.disconnectCount))
        // SENSE RADIAL: the floating presence surface is hosted
        // from THIS service as TYPE_ACCESSIBILITY_OVERLAY —
        // already granted, no new permission. attach() is
        // idempotent, so a reconnect re-hosts a dead pill and
        // leaves a live one alone.
        // REMOVED 2026-12-23 (Zachary: "remove both floating
        // widgets"): Sense pill + MousePad overlay do NOT attach
        // on service connect/boot/update. attach() gates also
        // force persisted-off; detach here clears any stale window.
        try { com.zachery.omnidevient.sense.SenseOverlay.attach(this) } catch (e: Exception) { }
        try { com.zachery.omnidevient.sense.MousePad.attachIfEnabled(this) } catch (e: Exception) { }
        // LIGHTSPEED ABSORPTION (2026-12-23): raw-spine deflector/HUD host,
        // default OFF (pref lightspeed_enabled) — no floating widget returns
        // without Zachary's opt-in. Lightspeed stays installed till parity.
        try { com.zachery.omnidevient.sense.LightspeedOverlay.attachIfEnabled(this) } catch (e: Exception) { }
        // HANDS WATCH (2026-12-22): flash/watch overlay host —
        // same accessibility-overlay lane, non-touchable.
        try { com.zachery.omnidevient.hands.HandsWatch.host(this) } catch (e: Exception) { }
        pushSenseState()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        // APPSENSE (2026-12-15): every event feeds the sense-all-apps
        // structured log (privacy-sanitized in AppSenseCore, internal
        // storage only). ingest() never throws into this channel.
        com.zachery.omnidevient.appsense.AppSense.ingest(this, event)
        // ASSIST MERGE (2026-12-27): field-context consumer of this
        // ONE service — in-memory only, password fields skipped.
        if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED ||
            event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
            try { com.zachery.omnidevient.assist.AssistShell.onFieldEvent(this, event) }
            catch (e: Exception) { }
        }
        // Any real event proves the channel is flowing again —
        // this is what lifts DEGRADED back to CONNECTED.
        val wasDegraded = machine.state == A11yCore.ConnState.DEGRADED
        machine.on(A11yCore.ConnEvent.EVENT_RECEIVED, System.currentTimeMillis())
        if (wasDegraded) { writeState(); pushSenseState() }
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            windowEvents++
            lastPackage = event.packageName?.toString() ?: lastPackage
            if (windowEvents % 25 == 0L) writeState()
        }
        // Fold-in (Ziggster Assist's foreground awareness): a real
        // foreground change is an APP_EXIT/APP_ENTER pair in the
        // event outbox. Only window-STATE changes count — content
        // changes inside one app are not foreground changes.
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString()
            if (!pkg.isNullOrEmpty() && pkg != foregroundPackage) {
                val prev = foregroundPackage
                foregroundPackage = pkg
                if (!prev.isNullOrEmpty()) {
                    EventOutbox.record(this, "APP_EXIT", JSONObject().put("pkg", prev))
                }
                EventOutbox.record(this, "APP_ENTER", JSONObject().put("pkg", pkg))
                writeState()
                pushSenseState()
            }
        }
        // H4 inbound vocabulary: the D1 event stream compiles into
        // named inbound intents (clicks, scrolls, touch brackets,
        // window changes) — a ring buffer the face/probe can read.
        val named = when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_CLICKED -> "inboundTap"
            AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> "inboundLongTap"
            AccessibilityEvent.TYPE_VIEW_SELECTED -> "inboundSelect"
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> "inboundScroll"
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_START -> "touchStart"
            AccessibilityEvent.TYPE_TOUCH_INTERACTION_END -> "touchEnd"
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> "windowChanged"
            else -> null
        }
        if (named != null) {
            recordInbound(named, event.packageName?.toString() ?: "")
        }
        // SENSE RADIAL feeds: typing dims the pill; a foreground
        // change notes the call face; while HE is recording a
        // macro, real clicks and app switches become macro steps.
        try {
            val sense = com.zachery.omnidevient.sense.SenseActions
            if (event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED) {
                com.zachery.omnidevient.sense.SenseOverlay.noteTyping()
            }
            if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
                val pkg = event.packageName?.toString() ?: ""
                com.zachery.omnidevient.sense.SenseOverlay.noteForeground(pkg)
                if (sense.recording && pkg.isNotEmpty() && !pkg.startsWith("com.zachery.omnidevient")) {
                    sense.captureStep(org.json.JSONObject().put("type", "launch").put("pkg", pkg))
                }
            }
            if (sense.recording && event.eventType == AccessibilityEvent.TYPE_VIEW_CLICKED) {
                val label = event.text?.joinToString(" ")?.trim().orEmpty()
                    .ifEmpty { event.contentDescription?.toString()?.trim().orEmpty() }
                if (label.isNotEmpty()) {
                    sense.captureStep(org.json.JSONObject().put("type", "tapText").put("label", label.take(80)))
                }
            }
        } catch (e: Exception) { }
    }

    /**
     * The platform is interrupting feedback (another service took
     * the floor, a call arrived, ...). The binding survives; the
     * organ marks itself DEGRADED, persists that fact, and tells
     * the Sense pill — instead of the old empty override that let
     * every surface keep claiming "live".
     */
    override fun onInterrupt() {
        machine.on(A11yCore.ConnEvent.INTERRUPTED, System.currentTimeMillis())
        writeState()
        EventOutbox.record(this, "A11Y", JSONObject()
            .put("what", "interrupted").put("interruptCount", machine.interruptCount))
        pushSenseState()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        machine.on(A11yCore.ConnEvent.UNBOUND, System.currentTimeMillis())
        writeState()
        EventOutbox.record(this, "A11Y", JSONObject()
            .put("what", "unbound").put("disconnectCount", machine.disconnectCount))
        pushSenseState()
        // false: do not ask for onRebind — a fresh bind runs the
        // full onServiceConnected path (restore + Sense re-host).
        return false
    }

    override fun onDestroy() {
        try { com.zachery.omnidevient.sense.SenseOverlay.detach() } catch (e: Exception) { }
        try { com.zachery.omnidevient.sense.MousePad.detach() } catch (e: Exception) { }
        try { com.zachery.omnidevient.sense.LightspeedOverlay.detach() } catch (e: Exception) { }
        machine.on(A11yCore.ConnEvent.DESTROYED, System.currentTimeMillis())
        writeState()
        if (instance === this) instance = null
        super.onDestroy()
    }

    /** Push the live organ verdict to the Sense pill (derived, never hardcoded). */
    private fun pushSenseState() {
        try {
            val health = A11yCore.health(
                A11yAwareness.enabledInSettings(this),
                instance != null,
                machine.state
            )
            com.zachery.omnidevient.sense.SenseOverlay.noteA11yState(
                health,
                A11yCore.organLine(health, foregroundPackage, windowEvents)
            )
        } catch (e: Exception) { }
    }

    /**
     * Restore keep-alive counters from the persisted state so a
     * process death does not reset the organ's memory of itself.
     * Only fills counters the machine has not already advanced in
     * this process — a same-process reconnect never rewinds.
     */
    private fun restorePersisted() {
        if (machine.connectCount > 0) return
        try {
            val prev = A11yAwareness.persistedState(this) ?: return
            machine.restore(
                connects = prev.optLong("connectCount", 0),
                disconnects = prev.optLong("disconnectCount", 0),
                interrupts = prev.optLong("interruptCount", 0),
                lastConnected = prev.optLong("lastConnectedMs", 0),
                lastDisconnected = prev.optLong("lastDisconnectedMs", 0)
            )
            if (windowEvents == 0L) windowEvents = prev.optLong("windowEvents", 0)
            if (foregroundPackage.isEmpty()) {
                foregroundPackage = prev.optString("foregroundPackage", "")
            }
            if (lastPackage.isEmpty()) lastPackage = prev.optString("lastPackage", "")
        } catch (e: Exception) { }
    }

    private fun writeState() {
        try {
            val dir = File(getExternalFilesDir(null), "door").apply { mkdirs() }
            val json = JSONObject()
                // Pre-v2.10 keys, verbatim (DoorBoard contract).
                .put("channel", "D1")
                .put("connected", machine.isLive)
                .put("windowEvents", windowEvents)
                .put("lastPackage", lastPackage)
                .put("atMs", System.currentTimeMillis())
                // v2.10 keep-alive accounting.
                .put("connState", machine.state.name)
                .put("connectCount", machine.connectCount)
                .put("disconnectCount", machine.disconnectCount)
                .put("interruptCount", machine.interruptCount)
                .put("rejectedTransitions", machine.rejectedTransitions)
                .put("lastConnectedMs", machine.lastConnectedMs)
                .put("lastDisconnectedMs", machine.lastDisconnectedMs)
                .put("lastEventMs", machine.lastEventMs)
                .put("foregroundPackage", foregroundPackage)
            File(dir, "a11y.json").writeText(json.toString())
        } catch (e: Exception) {
            // state writing must never take the service down
        }
    }

    companion object {
        @Volatile var instance: OmniAccessibilityService? = null
            private set

        /**
         * The connection machine lives in the companion so it
         * survives service-instance replacement inside one
         * process; persisted counters carry it across processes.
         */
        val machine = A11yCore.ConnectionMachine()

        /** H4 inbound ring: (namedIntent, package, atMs), newest last, capped. */
        val inboundRing = java.util.Collections.synchronizedList(mutableListOf<Triple<String, String, Long>>())

        fun recordInbound(name: String, pkg: String) {
            synchronized(inboundRing) {
                inboundRing.add(Triple(name, pkg, System.currentTimeMillis()))
                while (inboundRing.size > 200) inboundRing.removeAt(0)
            }
        }

        fun inboundCounts(): Map<String, Int> {
            synchronized(inboundRing) {
                return inboundRing.groupingBy { it.first }.eachCount()
            }
        }
    }
}
