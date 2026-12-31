package com.zachery.omnidevient.hands

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.os.BatteryManager
import android.os.Build
import android.util.Base64
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.door.A11yAction
import com.zachery.omnidevient.door.A11yEngine
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.shizuku.ShizukuGate
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * OMNI HANDS TOOLS — the Android adapter behind the 17-tool surface
 * (HandsCore holds the pure gates). Every call passes
 * HandsCore.decide before anything executes; spend-labeled acts are
 * held and execute only when a single-use operator approval token
 * for that exact tool+label is presented. Execution rides the
 * organs already proven on-device: A11yEngine/FusedReader (read +
 * node acts), HandsDisplay (own workplace), BrokerLane (shell),
 * ShizukuGate (shell classification).
 *
 * This is the in-app dispatch layer. The MCP transport (stdio/HTTP
 * server exposing these tools to an external agent) and the face UI
 * for issuing spend approvals are NOT in this build — named
 * blockers, not hidden. Until they land, the only callers are the
 * probe (HANDSTOOLS, read-tier self-check) and in-app code.
 */
object HandsTools {

    @Volatile private var session: HandsCore.Session? = null
    private val spendGate = HandsCore.SpendGate()
    private val ledger = HandsCore.AuditLedger()
    @Volatile private var lastSnapshotSignature: String? = null

    /** Operator path: grant a session at a scope. No tool can call this. */
    fun grantSession(scope: HandsCore.Scope): HandsCore.Session {
        val s = HandsCore.Session(scope)
        session = s
        ledger.record(System.currentTimeMillis(), "-", "session-granted", scope.name)
        return s
    }

    /** Operator path: revoke kills the session and clears pending approvals. */
    fun revoke() {
        session?.revoked = true
        session = null
        spendGate.decline()
        ledger.record(System.currentTimeMillis(), "-", "revoked", "session killed, approvals cleared")
    }

    /** Operator path (human-only): issue the single-use spend approval. */
    fun approveSpend(toolName: String, targetLabel: String): String =
        spendGate.issue(toolName, targetLabel, System.currentTimeMillis())

    fun declineSpend() = spendGate.decline()

    /** Single-use approval consume for the stack approval gate
     *  ([Mimic GPL-3.0] permission_required retry, 2026-12-22). */
    fun consumeApproval(token: String, toolName: String, targetLabel: String): Boolean =
        spendGate.consume(token, toolName, targetLabel, System.currentTimeMillis())

    /** Relay entry: dispatch under an authenticated client's scope
     *  without disturbing the operator session. */
    fun dispatchAs(context: Context, scope: HandsCore.Scope,
                   toolName: String, args: JSONObject): JSONObject {
        val prior = session
        session = HandsCore.Session(scope)
        try {
            return dispatch(context, toolName, args)
        } finally {
            session = prior
        }
    }

    private fun foregroundPkg(): String =
        A11yEngine.snapshot().groupingBy { it.pkg }.eachCount()
            .maxByOrNull { it.value }?.key ?: ""

    private fun result(tool: String, outcome: String, detail: String): JSONObject {
        ledger.record(System.currentTimeMillis(), tool, outcome, detail)
        return JSONObject().put("tool", tool).put("outcome", outcome).put("detail", detail)
    }

    /**
     * Dispatch one tool call. [args] keys per tool; spend-held acts
     * re-present with args.approvalToken after operator approval.
     */
    fun dispatch(context: Context, toolName: String, args: JSONObject = JSONObject()): JSONObject {
        val s = session
            ?: return result(toolName, "refused", "no session granted — operator must grant a scope first")
        val fg = if (HandsCore.tool(toolName)?.tier == HandsCore.Tier.READ) "" else foregroundPkg()

        // Resolve the act target label BEFORE the gate so spend
        // detection sees the real label, never the caller's claim.
        var targetLabel = ""
        if (toolName == "tap") {
            targetLabel = resolveTapLabel(args)
            if (targetLabel.isEmpty()) {
                return result(toolName, "refused", "tap target not found on current screen")
            }
        }
        val passwordField = toolName == "type_text" &&
            A11yEngine.snapshot().any { it.editable && it.focused && it.password }
        val decision = HandsCore.decide(
            s, toolName, targetLabel,
            foregroundPkg = if (toolName == "launch_app") args.optString("package") else fg,
            passwordField = passwordField,
            secret = args.optBoolean("secret", false)
        )
        when (decision.kind) {
            HandsCore.DecisionKind.REFUSE -> return result(toolName, "refused", decision.reason)
            HandsCore.DecisionKind.HOLD_SPEND -> {
                val token = args.optString("approvalToken").ifEmpty { null }
                if (!spendGate.consume(token, toolName, targetLabel, System.currentTimeMillis())) {
                    return result(toolName, "held-for-approval", decision.reason)
                }
                ledger.record(System.currentTimeMillis(), toolName, "spend-approved",
                    "single-use approval consumed for '$targetLabel'")
            }
            HandsCore.DecisionKind.ALLOW -> Unit
        }
        return try {
            execute(context, s, toolName, args, targetLabel)
        } catch (e: Exception) {
            result(toolName, "error", "${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun resolveTapLabel(args: JSONObject): String {
        val elements = A11yEngine.snapshot()
        val index = args.optInt("index", 0)
        if (index in 1..elements.size) return elements[index - 1].label()
        val label = args.optString("label")
        if (label.isEmpty()) return ""
        return elements.firstOrNull { it.label().equals(label, true) }?.label()
            ?: elements.firstOrNull { it.label().contains(label, true) }?.label() ?: ""
    }

    private fun execute(
        context: Context, s: HandsCore.Session,
        toolName: String, args: JSONObject, targetLabel: String
    ): JSONObject = when (toolName) {
        "phone_status" -> {
            val battery = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            val level = battery?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = battery?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val locked = (context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager)
                ?.isKeyguardLocked ?: false
            result(toolName, "ok", JSONObject()
                .put("device", "${Build.MANUFACTURER} ${Build.MODEL}")
                .put("android", Build.VERSION.RELEASE)
                .put("batteryPct", if (level >= 0 && scale > 0) level * 100 / scale else -1)
                .put("locked", locked)
                .put("foregroundPkg", foregroundPkg())
                .put("accessibilityBound", A11yEngine.isBound())
                .put("brokerFitted", BrokerLane.isFitted())
                .put("handsDisplay", HandsDisplay.stateJson(context))
                .put("scope", s.scope.name).put("paused", s.paused)
                .toString())
        }
        "screen_snapshot" -> {
            val elements = A11yEngine.snapshot()
            val labels = elements.map {
                "${it.label()} [${it.pkg}]${if (it.clickable) " (tap)" else ""}" +
                    if (it.editable) " (edit${if (it.password) ",password" else ""})" else ""
            }
            val (body, signature) = HandsCore.renderSnapshot(labels, lastSnapshotSignature)
            lastSnapshotSignature = signature
            result(toolName, "ok", body.ifEmpty { "(no elements — accessibility bound=${A11yEngine.isBound()})" })
        }
        "screenshot" -> {
            val shot = A11yAction.screenshot(0)
            val bmp = shot.bitmap
                ?: return result(toolName, "error", "screenshot failed: ${shot.detail}")
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, 70, out)
            result(toolName, "ok", JSONObject()
                .put("mime", "image/jpeg")
                .put("width", bmp.width).put("height", bmp.height)
                .put("base64", Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP))
                .toString())
        }
        "list_apps" -> {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val apps = context.packageManager.queryIntentActivities(intent, 0)
                .map { "${it.loadLabel(context.packageManager)} = ${it.activityInfo.packageName}" }
                .distinct().sorted()
            result(toolName, "ok", apps.joinToString("\n"))
        }
        "notifications" -> {
            // Privacy law of the D5 listener: package + count only,
            // content is never read — redaction is by construction.
            val f = File(context.getExternalFilesDir(null), "door/notif.json")
            val state = if (f.exists()) f.readText() else "{\"connected\":false}"
            result(toolName, "ok", "content redacted by design (listener records package/count only): $state")
        }
        "wait_for" -> {
            val needle = args.optString("text")
            val timeoutMs = args.optLong("timeoutMs", 5_000).coerceIn(0, 30_000)
            val deadline = System.currentTimeMillis() + timeoutMs
            var found = false
            var lastSignature = ""
            var stableReads = 0
            while (System.currentTimeMillis() < deadline) {
                val elements = A11yEngine.snapshot()
                if (needle.isNotEmpty() && elements.any { it.label().contains(needle, true) }) {
                    found = true; break
                }
                val sig = A11yEngine.signature(elements)
                if (sig == lastSignature) { if (++stableReads >= 2 && needle.isEmpty()) break }
                else { stableReads = 0; lastSignature = sig }
                Thread.sleep(300)
            }
            result(toolName, if (needle.isEmpty() || found) "ok" else "timeout",
                if (needle.isEmpty()) "screen settled" else "text '$needle' ${if (found) "appeared" else "did not appear"} within ${timeoutMs}ms")
        }
        "launch_app" -> {
            val pkg = args.optString("package")
            // [House affinity law] background sessions launch INTO the
            // hands display, never onto Zachary's main screen.
            if (args.optBoolean("_background", false)) {
                val r = HandsDisplay.launchApp(context, pkg)
                return result(toolName,
                    if (r.startsWith("DISPLAY_DEAD") || r.startsWith("NO_LAUNCHER")) "error" else "ok",
                    "background launch $pkg -> display ${args.optInt("_displayId", -1)}: $r")
            }
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                ?: return result(toolName, "refused", "no launchable activity for '$pkg'")
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launch)
            result(toolName, "ok", "launched $pkg")
        }
        "tap" -> {
            val r = A11yEngine.clickExactText(context, targetLabel)
            result(toolName, if (r.ok) "ok" else "error", r.detail)
        }
        "type_text" -> {
            val text = args.optString("text")
            val secret = args.optBoolean("secret", false)
            val r = A11yEngine.setText(context, text)
            // Secret path: the value never reaches logs or replies.
            result(toolName, if (r.ok) "ok" else "error",
                if (secret) "secret typed (${text.length} chars, redacted); verified=${r.verified}"
                else r.detail)
        }
        "swipe" -> {
            val direction = args.optString("direction", "down").lowercase()
            when (direction) {
                "down" -> {
                    val r = A11yEngine.scrollForward(context)
                    result(toolName, if (r.ok) "ok" else "error", r.detail)
                }
                else -> {
                    // Coordinate swipes ride the real-display gesture
                    // path, which stays gated behind Zachary's word
                    // (hands_real_word, Q23) inside Hands.dispatchRealDisplay.
                    val dm = context.resources.displayMetrics
                    val cx = dm.widthPixels / 2f; val cy = dm.heightPixels / 2f
                    val plan = when (direction) {
                        "up" -> GestureCompiler.swipe("swipeUp", cx, cy * 0.6f, cx, cy * 1.4f)
                        "left" -> GestureCompiler.swipe("swipeLeft", cx * 1.6f, cy, cx * 0.4f, cy)
                        "right" -> GestureCompiler.swipe("swipeRight", cx * 0.4f, cy, cx * 1.6f, cy)
                        else -> return result(toolName, "refused", "unknown direction '$direction'")
                    }
                    val r = Hands.dispatchRealDisplay(context, plan)
                    result(toolName, if (r.ok) "ok" else "refused", "${r.transport}: ${r.detail}")
                }
            }
        }
        "press_key" -> {
            val key = args.optString("key").lowercase()
            when (key) {
                "back", "home", "recents" -> {
                    val r = A11yEngine.global(context, key)
                    result(toolName, if (r.ok) "ok" else "error", r.detail)
                }
                "enter" -> {
                    val r = BrokerLane.exec("input keyevent 66")
                    result(toolName, if (r.ok) "ok" else "error",
                        "broker input keyevent 66 exit=${r.exitCode}")
                }
                else -> result(toolName, "refused", "unknown key '$key' (back/home/recents/enter)")
            }
        }
        "batch" -> {
            val labels = args.optJSONArray("labels") ?: JSONArray()
            if (labels.length() == 0 || labels.length() > 10) {
                return result(toolName, "refused", "batch needs 1..10 labels, got ${labels.length()}")
            }
            val steps = JSONArray()
            for (i in 0 until labels.length()) {
                // Each step re-enters the full gate: a spend label
                // mid-batch holds the batch before that tap lands.
                val step = dispatch(context, "tap", JSONObject().put("label", labels.optString(i)))
                steps.put(step)
                if (step.optString("outcome") != "ok") {
                    return result(toolName, step.optString("outcome"),
                        "stopped at step ${i + 1}/${labels.length()}: $steps")
                }
            }
            result(toolName, "ok", steps.toString())
        }
        "shell" -> {
            val command = args.optString("command")
            val verdict = ShizukuGate.classify(command)
            if (verdict.tier == ShizukuGate.Tier.GATED) {
                return result(toolName, "held-for-approval",
                    "shell gate: ${verdict.reason} — gated shell has no approval-token path in this build")
            }
            val r = BrokerLane.exec(command)
            result(toolName, if (r.ok) "ok" else "error",
                "tier=${verdict.tier} exit=${r.exitCode}\n${r.stdout.take(4000)}" +
                    if (r.stderr.isNotBlank()) "\nstderr: ${r.stderr.take(1000)}" else "")
        }
        "install_app" -> {
            val path = args.optString("path")
            val approvedDir = context.getExternalFilesDir(null)?.canonicalPath ?: ""
            val canonical = try { File(path).canonicalPath } catch (e: Exception) { "" }
            if (approvedDir.isEmpty() || !canonical.startsWith(approvedDir) || !canonical.endsWith(".apk")) {
                return result(toolName, "refused",
                    "approved source only: APK must live under the app files dir ($approvedDir)")
            }
            result(toolName, "held-for-approval",
                "install of ${File(canonical).name} held: pm install is gated and has no approval-token path in this build")
        }
        "set_setting" -> {
            val namespace = args.optString("namespace")
            val key = args.optString("key")
            val value = args.optString("value")
            val allowed = setOf(
                "system/screen_brightness", "system/screen_off_timeout",
                "global/zen_mode", "secure/night_display_activated"
            )
            if ("$namespace/$key" !in allowed) {
                return result(toolName, "refused",
                    "setting '$namespace/$key' not allowlisted (allowed: ${allowed.joinToString()})")
            }
            val r = BrokerLane.exec("settings put $namespace $key $value")
            result(toolName, if (r.ok) "ok" else "error",
                "settings put $namespace $key exit=${r.exitCode}")
        }
        "pause" -> {
            s.paused = args.optBoolean("paused", true)
            result(toolName, "ok", if (s.paused) "paused (estop): act/admin frozen, reads continue"
                else "resumed by admin session")
        }
        "audit_log" -> {
            val entries = ledger.read().map {
                JSONObject().put("atMs", it.atMs).put("tool", it.tool)
                    .put("outcome", it.outcome).put("detail", it.detail)
            }
            result(toolName, "ok", JSONArray(entries).toString())
        }
        else -> result(toolName, "refused", "unknown tool '$toolName'")
    }

    /**
     * On-device self-check probe (HANDSTOOLS): read-tier only, acts
     * on nothing. Grants a read session, exercises status/snapshot/
     * list, proves act+admin refuse under read scope, then revokes.
     */
    fun runProbe(context: Context): String {
        grantSession(HandsCore.Scope.PHONE_READ)
        val out = JSONObject()
            .put("organ", "HANDS_TOOLS")
            .put("toolCount", HandsCore.TOOLS.size)
            .put("phone_status", dispatch(context, "phone_status"))
            .put("screen_snapshot", dispatch(context, "screen_snapshot").optString("detail").take(2000))
            .put("actUnderReadScope", dispatch(context, "tap", JSONObject().put("label", "anything")))
            .put("adminUnderReadScope", dispatch(context, "shell", JSONObject().put("command", "id")))
        revoke()
        out.put("afterRevoke", dispatch(context, "phone_status"))
        val json = out.toString()
        ProbeSink.write(context, "hands-tools", json)
        return json
    }
}
