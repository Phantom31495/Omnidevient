package com.zachery.omnidevient.absorb.parity

import kotlin.math.abs

/**
 * HANDS GAP CORE — computing for Hands rows that were spec-only /
 * missing 2026-12-15 (A10 swipe, A11 press_key, A12 batch,
 * A14 install_app, A15 set_setting, A16 pause, B2 files,
 * B5 selector find, B7 pairing). Dispatch now exists in
 * src/hands/HandsTools.kt; this core supplies the pure decision
 * logic those tools need, host-testable. PARTIAL until S24 proof.
 */
object HandsGapCore {

    // ---- B5 selector find over a snapshot element list ----
    data class Element(val index: Int, val text: String, val desc: String,
                       val viewId: String, val className: String,
                       val left: Int, val top: Int, val right: Int, val bottom: Int,
                       val clickable: Boolean, val editable: Boolean)
    data class Selector(val text: String? = null, val desc: String? = null,
                        val viewId: String? = null, val className: String? = null,
                        val clickableOnly: Boolean = false, val editableOnly: Boolean = false,
                        val contains: Boolean = true)
    fun find(elements: List<Element>, sel: Selector): List<Element> = elements.filter { e ->
        fun match(field: String, want: String?) = want == null ||
            if (sel.contains) field.contains(want, ignoreCase = true) else field.equals(want, ignoreCase = true)
        match(e.text, sel.text) && match(e.desc, sel.desc) &&
            match(e.viewId, sel.viewId) && match(e.className, sel.className) &&
            (!sel.clickableOnly || e.clickable) && (!sel.editableOnly || e.editable)
    }
    /** Stale-number guard: element identity must still match at tap time. */
    fun sameElement(a: Element, b: Element): Boolean =
        a.text == b.text && a.desc == b.desc && a.viewId == b.viewId &&
            abs(a.left - b.left) <= 4 && abs(a.top - b.top) <= 4

    // ---- A10 swipe plan, AOSP gesture caps (<=20 strokes, <=60s) ----
    data class Stroke(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val durationMs: Long)
    sealed class SwipePlan {
        data class Ok(val strokes: List<Stroke>) : SwipePlan()
        data class Refused(val reason: String) : SwipePlan()
    }
    fun swipePlan(direction: String, screenW: Int, screenH: Int,
                  distanceFraction: Float = 0.5f, durationMs: Long = 300): SwipePlan {
        if (screenW <= 0 || screenH <= 0) return SwipePlan.Refused("screen size unknown")
        if (distanceFraction !in 0.05f..0.95f) return SwipePlan.Refused("distance fraction out of range")
        if (durationMs !in 50..5_000) return SwipePlan.Refused("duration out of range (50..5000ms)")
        val cx = screenW / 2f; val cy = screenH / 2f
        val dx = screenW * distanceFraction / 2f; val dy = screenH * distanceFraction / 2f
        val s = when (direction.lowercase()) {
            "down" -> Stroke(cx, cy - dy, cx, cy + dy, durationMs)   // content moves down
            "up" -> Stroke(cx, cy + dy, cx, cy - dy, durationMs)
            "left" -> Stroke(cx + dx, cy, cx - dx, cy, durationMs)
            "right" -> Stroke(cx - dx, cy, cx + dx, cy, durationMs)
            else -> return SwipePlan.Refused("unknown direction '$direction'")
        }
        return SwipePlan.Ok(listOf(s))
    }
    fun validateGesture(strokes: List<Stroke>): String? = when {
        strokes.isEmpty() -> "no strokes"
        strokes.size > 20 -> "AOSP cap: >20 strokes"
        strokes.sumOf { it.durationMs } > 60_000 -> "AOSP cap: >60s total"
        strokes.any { it.durationMs <= 0 } -> "non-positive stroke duration"
        else -> null
    }

    // ---- A11 press_key mapping ----
    enum class KeyRoute { GLOBAL_ACTION, KEY_EVENT, REFUSED }
    data class KeyPlan(val route: KeyRoute, val code: Int, val name: String)
    fun pressKeyPlan(key: String): KeyPlan = when (key.lowercase()) {
        // AccessibilityService GLOBAL_ACTION_* codes
        "back" -> KeyPlan(KeyRoute.GLOBAL_ACTION, 1, "back")
        "home" -> KeyPlan(KeyRoute.GLOBAL_ACTION, 2, "home")
        "recents" -> KeyPlan(KeyRoute.GLOBAL_ACTION, 3, "recents")
        "notifications" -> KeyPlan(KeyRoute.GLOBAL_ACTION, 4, "notifications")
        "quick_settings" -> KeyPlan(KeyRoute.GLOBAL_ACTION, 5, "quick_settings")
        "power_dialog" -> KeyPlan(KeyRoute.GLOBAL_ACTION, 6, "power_dialog")
        // KeyEvent codes
        "enter" -> KeyPlan(KeyRoute.KEY_EVENT, 66, "enter")
        "tab" -> KeyPlan(KeyRoute.KEY_EVENT, 61, "tab")
        "escape" -> KeyPlan(KeyRoute.KEY_EVENT, 111, "escape")
        "delete" -> KeyPlan(KeyRoute.KEY_EVENT, 67, "delete")
        else -> KeyPlan(KeyRoute.REFUSED, -1, key)
    }

    // ---- A12 batch: per-step verify, stop-on-first-failure, spend per step ----
    data class BatchStep(val label: String, val spendShaped: Boolean)
    data class BatchOutcome(val completed: List<String>, val stoppedAt: Int?,
                            val stopReason: String?)
    /** [runStep] returns true=verified ok. Spend step without approval stops batch. */
    fun runBatch(steps: List<BatchStep>, spendApproved: (BatchStep) -> Boolean,
                 runStep: (BatchStep) -> Boolean): BatchOutcome {
        require(steps.size in 1..10) { "batch needs 1..10 steps" }
        val done = mutableListOf<String>()
        steps.forEachIndexed { i, step ->
            if (step.spendShaped && !spendApproved(step))
                return BatchOutcome(done, i, "spend gate held at '${step.label}' — nothing after fired")
            if (!runStep(step))
                return BatchOutcome(done, i, "step '${step.label}' failed verification — stopped")
            done += step.label
        }
        return BatchOutcome(done, null, null)
    }

    // ---- A15 set_setting named-key catalog (reversible only) ----
    data class SettingKey(val namespace: String, val key: String, val type: String,
                          val allowedValues: Set<String>? = null)
    val SETTING_CATALOG = listOf(
        SettingKey("system", "screen_off_timeout", "int"),
        SettingKey("system", "screen_brightness_mode", "int", setOf("0", "1")),
        SettingKey("global", "private_dns_mode", "string", setOf("off", "opportunistic", "hostname")),
        SettingKey("global", "adb_enabled", "int", setOf("0", "1")),
        SettingKey("global", "development_settings_enabled", "int", setOf("0", "1")),
        SettingKey("secure", "accessibility_display_inversion_enabled", "int", setOf("0", "1")),
        SettingKey("system", "font_scale", "float"),
        SettingKey("global", "window_animation_scale", "float"),
    )
    fun validateSetting(namespace: String, key: String, value: String): String? {
        val entry = SETTING_CATALOG.firstOrNull { it.namespace == namespace && it.key == key }
            ?: return "unlisted setting $namespace/$key — refused"
        entry.allowedValues?.let { if (value !in it) return "value '$value' not allowed for $key (${it.joinToString()})" }
        val typeOk = when (entry.type) {
            "int" -> value.toLongOrNull() != null
            "float" -> value.toDoubleOrNull() != null
            else -> value.isNotBlank()
        }
        return if (typeOk) null else "value '$value' is not ${entry.type}"
    }

    // ---- A14 install_app gate ----
    data class InstallVerdict(val allowed: Boolean, val reason: String)
    fun installGate(certFingerprint: String, pinnedHouseFingerprint: String?,
                    sha256: String, expectedSha256: String?,
                    operatorApproved: Boolean): InstallVerdict = when {
        pinnedHouseFingerprint == null -> InstallVerdict(false, "no pinned house cert — refuse")
        !certFingerprint.equals(pinnedHouseFingerprint, ignoreCase = true) ->
            InstallVerdict(false, "signer is not the house key — refuse")
        expectedSha256 != null && !sha256.equals(expectedSha256, ignoreCase = true) ->
            InstallVerdict(false, "hash mismatch — tampered or wrong file")
        !operatorApproved -> InstallVerdict(false, "awaiting operator tap (his tap until track record)")
        else -> InstallVerdict(true, "house-signed, hash ok, approved")
    }

    // ---- A16 pause / estop ----
    enum class Tier { READ, ACT, ADMIN }
    class Estop {
        var paused: Boolean = false; private set
        fun pause() { paused = true }
        /** Operator-only resume: agent sessions cannot self-resume. */
        fun resume(byOperator: Boolean): Boolean {
            if (!byOperator) return false
            paused = false; return true
        }
        fun allows(tier: Tier): Boolean = !paused || tier == Tier.READ
    }

    // ---- B2 scoped file access ----
    fun fileAccessAllowed(path: String, approvedRoots: List<String>): Boolean {
        if (path.contains("..")) return false
        val forbidden = listOf("keystore", ".key", "credentials", "/data/system", "locksettings")
        if (forbidden.any { path.lowercase().contains(it) }) return false
        return approvedRoots.any { root -> path == root || path.startsWith(root.trimEnd('/') + "/") }
    }

    // ---- B7 pairing / client scopes ----
    enum class ClientScope { READ, ACT, ADMIN }
    data class PairedClient(val id: String, val scope: ClientScope, var revoked: Boolean = false)
    class PairingRegistry {
        private val clients = LinkedHashMap<String, PairedClient>()
        fun pair(id: String, scope: ClientScope, operatorApproved: Boolean): Boolean {
            if (!operatorApproved || id.isBlank()) return false
            clients[id] = PairedClient(id, scope); return true
        }
        fun revoke(id: String): Boolean = clients[id]?.let { it.revoked = true; true } ?: false
        fun mayCall(id: String, tier: Tier): Boolean {
            val c = clients[id] ?: return false
            if (c.revoked) return false
            return when (c.scope) {
                ClientScope.READ -> tier == Tier.READ
                ClientScope.ACT -> tier != Tier.ADMIN
                ClientScope.ADMIN -> true
            }
        }
    }

    // ---- A6 wait_for settle detection ----
    /** Settled = signature unchanged for [stablePolls] consecutive polls. */
    class SettleDetector(private val stablePolls: Int = 3) {
        private var last: String? = null; private var stable = 0
        fun poll(signature: String): Boolean {
            if (signature == last) stable++ else { last = signature; stable = 1 }
            return stable >= stablePolls
        }
        fun reset() { last = null; stable = 0 }
    }
}
