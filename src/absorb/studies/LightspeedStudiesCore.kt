package com.zachery.omnidevient.absorb.studies
import kotlin.math.*
// Lightspeed v1.6.1 mechanism gaps beyond src/sense/LightspeedCore.kt
// (spine classifier/window set/basic deflector/cruise/cockpit/HUD/trackpad/
// macro clamp/watchdog already there; not duplicated). Fresh house code,
// source-available non-commercial class, excisable. PARTIAL host logic.
object LightspeedStudiesCore {
    // Touch spine depth: intercept decision, multi-touch routing on DOWN,
    // velocity samples, cancel clearing.
    enum class TouchTarget { WIDGET, CRUISE, DEFLECTOR, TRACKPAD, PASS_THROUGH }
    data class HitZone(val target: TouchTarget, val x: Float, val y: Float, val w: Float, val h: Float, val z: Int = 0)
    fun routeOnDown(x: Float, y: Float, zones: List<HitZone>): TouchTarget =
        zones.filter { x >= it.x && x < it.x + it.w && y >= it.y && y < it.y + it.h }
            .maxByOrNull { it.z }?.target ?: TouchTarget.PASS_THROUGH
    /** Intercept only vertical-dominant beyond slop; DOWN always seen first. */
    fun shouldIntercept(dx: Float, dy: Float, slopPx: Int): Boolean =
        hypot(dx, dy) > slopPx && abs(dy) > abs(dx)
    data class Sample(val x: Float, val y: Float, val ms: Long)
    class VelocityTracker(private val keep: Int = 8) {
        private val s = ArrayDeque<Sample>()
        fun add(x: Float, y: Float, ms: Long) { s.addLast(Sample(x, y, ms)); while (s.size > keep) s.removeFirst() }
        fun clear() = s.clear()
        fun velocity(): Pair<Float, Float> { // px/s, oldest->newest
            if (s.size < 2) return 0f to 0f
            val a = s.first(); val b = s.last(); val dt = max(1L, b.ms - a.ms)
            return (b.x - a.x) * 1000f / dt to (b.y - a.y) * 1000f / dt
        }
        fun isFling(minPxPerSec: Float = 800f): Boolean { val v = velocity(); return hypot(v.first, v.second) >= minPxPerSec }
    }
    enum class PointerPhase { DOWN, MOVE, UP, CANCEL, POINTER_DOWN, POINTER_UP }
    data class PointerState(val active: Map<Int, Sample> = emptyMap(), val primaryId: Int = -1, val target: TouchTarget = TouchTarget.PASS_THROUGH)
    fun pointerEvent(st: PointerState, phase: PointerPhase, id: Int, x: Float, y: Float, ms: Long, zones: List<HitZone> = emptyList()): PointerState = when (phase) {
        PointerPhase.DOWN -> PointerState(mapOf(id to Sample(x, y, ms)), id, routeOnDown(x, y, zones))
        PointerPhase.POINTER_DOWN -> st.copy(active = st.active + (id to Sample(x, y, ms))) // target locked at first DOWN
        PointerPhase.MOVE -> if (id in st.active) st.copy(active = st.active + (id to Sample(x, y, ms))) else st
        PointerPhase.POINTER_UP -> st.copy(active = st.active - id, primaryId = if (id == st.primaryId) (st.active.keys - id).firstOrNull() ?: -1 else st.primaryId)
        PointerPhase.UP, PointerPhase.CANCEL -> PointerState() // both clear all state
    }
    // Deflectors: configurable geometry + mapping table + glow intensity.
    data class DeflectorConfig(val widthPx: Int = 36, val heightPx: Int = 315, val centerYFrac: Float = 0.69f,
                               val mapping: Map<String, String> = emptyMap()) {
        fun clamped(screenH: Int) = copy(widthPx = widthPx.coerceIn(8, 120), heightPx = heightPx.coerceIn(80, screenH),
            centerYFrac = centerYFrac.coerceIn(0f, 1f))
        fun topPx(screenH: Int) = ((screenH * centerYFrac) - heightPx / 2f).toInt().coerceIn(0, max(0, screenH - heightPx))
        fun action(edge: String, verdict: String, fallback: String): String = mapping["$edge:$verdict"] ?: fallback
    }
    fun deflectorGlow(depthPx: Float, maxDepthPx: Float = 160f): Float = (depthPx / maxDepthPx).coerceIn(0f, 1f)
    // Category Cruise model: categories of items, hosted widgets, haptic tick on change.
    data class CruiseCategory(val name: String, val items: List<String>, val widgetId: String? = null)
    data class CruiseSession(val categories: List<CruiseCategory>, val cat: Int = -1, val item: Int = -1) {
        fun move(cat: Int, item: Int): Pair<CruiseSession, Boolean> { // second = selection changed (tick)
            if (categories.isEmpty()) return this to false
            val c = cat.coerceIn(0, categories.lastIndex)
            val i = if (categories[c].items.isEmpty()) -1 else item.coerceIn(0, categories[c].items.lastIndex)
            val next = copy(cat = c, item = i); return next to (next.cat != this.cat || next.item != this.item)
        }
        fun launchOnRelease(cancelled: Boolean): String? =
            if (cancelled || cat < 0 || item < 0) null else categories.getOrNull(cat)?.items?.getOrNull(item)
    }
    // Cockpit: rotation accumulation, snap-to-slot, focus reticle.
    fun cockpitRotation(prevDeg: Float, dxDeg: Float, slots: Int): Pair<Float, Int> {
        var deg = (prevDeg + dxDeg) % 360f; if (deg < 0) deg += 360f
        val slot = if (slots <= 0) 0 else (deg / 360f * slots).toInt().coerceIn(0, slots - 1)
        return deg to slot
    }
    fun snapDeg(deg: Float, slots: Int): Float = if (slots <= 0) deg else {
        val step = 360f / slots; (round(deg / step) * step) % 360f }
    // HUD strip / sidebars / top pill visibility state machine.
    enum class HudSurface { PILL, STRIP, SIDEBAR_LEFT, SIDEBAR_RIGHT, VISUAL, SENTINEL }
    data class HudLayout(val visible: Set<HudSurface>, val pillText: String = "", val cloak: Boolean = false) {
        fun toggle(s: HudSurface): HudLayout =
            if (s == HudSurface.SENTINEL) this // sentinel never toggled off
            else copy(visible = if (s in visible) visible - s else visible + s)
        fun cloaked(): HudLayout = copy(cloak = true, visible = setOf(HudSurface.SENTINEL))
        fun uncloaked(): HudLayout = copy(cloak = false, visible = setOf(HudSurface.PILL, HudSurface.SENTINEL))
    }
    // Trackpad depth: inertia decay, two-finger scroll, click kinds at cursor.
    data class CursorPhysics(val x: Float, val y: Float, val vx: Float = 0f, val vy: Float = 0f)
    fun inertiaStep(c: CursorPhysics, dtMs: Long, screenW: Int, screenH: Int, frictionPerSec: Float = 4.62f): CursorPhysics {
        val dt = dtMs / 1000f; val decay = exp(-frictionPerSec * dt)
        return CursorPhysics((c.x + c.vx * dt).coerceIn(0f, screenW - 1f), (c.y + c.vy * dt).coerceIn(0f, screenH - 1f),
            c.vx * decay, c.vy * decay)
    }
    fun scrollDelta(dyPx: Float, linesPerPx: Float = 0.05f): Float = dyPx * linesPerPx
    enum class CursorClick { TAP, LONG_PRESS, DOUBLE_TAP, RIGHT_CLICK }
    fun clickStroke(click: CursorClick, x: Float, y: Float): List<Triple<Float, Float, Long>> = when (click) {
        CursorClick.TAP -> listOf(Triple(x, y, 60L))
        CursorClick.LONG_PRESS -> listOf(Triple(x, y, 600L))
        CursorClick.DOUBLE_TAP -> listOf(Triple(x, y, 50L), Triple(x, y, 50L))
        CursorClick.RIGHT_CLICK -> listOf(Triple(x, y, 450L))
    }
    // Bot Macros: recorder, conditions, replay plan, callback/timeout verdicts,
    // hardware-key cancel. Durations clamped by LightspeedCore at host seam;
    // here sequence logic only.
    data class MacroStep(val kind: String, val x: Float = 0f, val y: Float = 0f, val durationMs: Long = 60,
                         val delayBeforeMs: Long = 0, val condition: String? = null)
    data class Macro(val name: String, val steps: List<MacroStep>, val repeat: Int = 1)
    class MacroRecorder {
        private val steps = mutableListOf<MacroStep>(); private var lastMs = 0L; var recording = false; private set
        fun start(ms: Long) { steps.clear(); lastMs = ms; recording = true }
        fun record(step: MacroStep, ms: Long) { if (!recording) return
            steps += step.copy(delayBeforeMs = if (steps.isEmpty()) 0 else max(0, ms - lastMs)); lastMs = ms }
        fun stop(name: String): Macro { recording = false; return Macro(name, steps.toList()) }
    }
    enum class MacroVerdict { COMPLETED, CANCELLED_BY_KEY, CONDITION_UNMET, DISPATCH_TIMEOUT, REJECTED }
    fun macroReplay(m: Macro, conditionsMet: Set<String>, cancelAtStep: Int = -1): Pair<List<MacroStep>, MacroVerdict> {
        val out = mutableListOf<MacroStep>()
        for (r in 0 until m.repeat.coerceIn(1, 100)) for ((i, s) in m.steps.withIndex()) {
            if (i == cancelAtStep) return out to MacroVerdict.CANCELLED_BY_KEY
            if (s.condition != null && s.condition !in conditionsMet) return out to MacroVerdict.CONDITION_UNMET
            out += s
        }
        return out to MacroVerdict.COMPLETED
    }
    fun dispatchVerdict(completed: Boolean, cancelled: Boolean, elapsedMs: Long, timeoutMs: Long): MacroVerdict = when {
        elapsedMs > timeoutMs -> MacroVerdict.DISPATCH_TIMEOUT
        cancelled -> MacroVerdict.CANCELLED_BY_KEY
        completed -> MacroVerdict.COMPLETED
        else -> MacroVerdict.REJECTED
    }
    // Global actions with fallback chain (a11y first, Shizuku second).
    enum class GlobalAction { BACK, HOME, RECENTS, SPLIT_SCREEN, LOCK, QUICK_SETTINGS }
    fun globalActionPlan(a: GlobalAction, a11yOk: Boolean, shizukuOk: Boolean): String = when {
        a11yOk -> "a11y:$a"; shizukuOk -> "shizuku:$a"; else -> "unavailable:$a" }
    // Space Pod / folder / stack widgets; DreamService + QS tile state.
    data class Pod(val id: String, val kind: String, val children: List<String> = emptyList(), val expanded: Boolean = false) {
        fun toggle() = copy(expanded = !expanded)
        fun visibleChildren(): List<String> = if (expanded || kind == "stack") children else children.take(1)
    }
    data class StationState(val dreaming: Boolean = false, val qsTileActive: Boolean = false, val flightMode: Boolean = false) {
        fun masterCutoff() = copy(qsTileActive = false, flightMode = false)
    }
    // Master Cloak / gravity / rotation / flight toggles as persisted plan.
    data class OverridePlan(val key: String, val value: String, val persistSecure: Boolean, val revertValue: String?)
    fun overridePlan(name: String, on: Boolean, prior: String?): OverridePlan = when (name) {
        "cloak" -> OverridePlan("omni_master_cloak", if (on) "1" else "0", true, prior)
        "gravity360" -> OverridePlan("omni_gravity_override", if (on) "360" else "0", true, prior)
        "edge_back_suppression" -> OverridePlan("omni_edge_back_suppression", if (on) "1" else "0", true, prior)
        "eye_care" -> OverridePlan("omni_eye_care", if (on) "1" else "0", true, prior)
        else -> OverridePlan("omni_$name", if (on) "1" else "0", false, prior)
    }
    fun revertPlan(p: OverridePlan): OverridePlan? = p.revertValue?.let { p.copy(value = it) }
    // Automation receiver + ASSIST/camera interception decisions (opt-in).
    fun automationDecision(action: String, optIn: Boolean, known: Set<String>): String =
        if (!optIn) "refused:not-opted-in" else if (action !in known) "refused:unknown" else "run:$action"
    fun interceptDecision(intent: String, enabled: Set<String>): String =
        if (intent in enabled) "intercept:$intent" else "pass:$intent"
    // lsinputd protocol: stdout event parse + staging plan (no daemon here).
    data class InputDaemonEvent(val key: String, val down: Boolean)
    fun parseDaemonLine(line: String): InputDaemonEvent? {
        val p = line.trim().split(Regex("\\s+")); if (p.size != 2) return null
        return when (p[1]) { "DOWN" -> InputDaemonEvent(p[0], true); "UP" -> InputDaemonEvent(p[0], false); else -> null }
    }
    fun daemonStagePlan(lifetimeSec: Long = 3600): List<String> = listOf(
        "stage:/data/local/tmp/lsinputd", "chmod:755", "run:lsinputd auto ${lifetimeSec.coerceIn(60, 86400)}",
        "on-stdin-close:exit", "on-shizuku-death:daemon-dies")
    fun daemonFailure(line: String): String? = listOf("open source failed", "uinput failed", "EVIOCGID failed", "stdin closed")
        .firstOrNull { line.contains(it, ignoreCase = true) }
    // Watchdogs depth: Perimeter shield, Shizuku revival, Black Box record.
    data class BlackBox(val atMs: Long, val cause: String, val windowsAttached: Int, val serviceAlive: Boolean, val lastAction: String)
    fun blackBoxLine(b: BlackBox): String =
        "${b.atMs}|${b.cause.replace('|', '/')}|win=${b.windowsAttached}|a11y=${b.serviceAlive}|last=${b.lastAction.replace('|', '/')}"
    fun parseBlackBox(line: String): BlackBox? { val p = line.split('|'); if (p.size != 5) return null
        return BlackBox(p[0].toLongOrNull() ?: return null, p[1],
            p[2].removePrefix("win=").toIntOrNull() ?: return null,
            p[3].removePrefix("a11y=").toBooleanStrictOrNull() ?: return null, p[4].removePrefix("last=")) }
    data class PerimeterState(val batteryExempt: Boolean, val a11yEnabled: Boolean, val shizukuAlive: Boolean)
    fun perimeterActions(s: PerimeterState): List<String> = buildList {
        if (!s.batteryExempt) add("request-battery-exemption")
        if (!s.a11yEnabled) add("prompt-a11y-enable") // user tap, never silent
        if (!s.shizukuAlive) add("shizuku-revival-attempt") }
    // Vista/Sonic deck gate: offline voice isolation only with model present.
    fun sonicDeckReady(modelPresent: Boolean, nativePresent: Boolean, recordAudioGranted: Boolean): String = when {
        !modelPresent -> "unavailable:model-missing"; !nativePresent -> "unavailable:dsp-missing"
        !recordAudioGranted -> "unavailable:mic-not-granted"; else -> "ready:offline" }
}
