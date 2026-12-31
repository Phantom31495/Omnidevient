package com.zachery.omnidevient.appsense

import android.app.AppOpsManager
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.os.Process
import android.view.accessibility.AccessibilityEvent
import com.zachery.omnidevient.door.A11yEngine
import java.io.File
import java.util.concurrent.Executors

/**
 * APPSENSE — Android adapter for the sense-all-apps organ
 * (2026-12-15). Three feeds, one structured on-device log:
 *  1. the accessibility event stream (fed one call per event from
 *     OmniAccessibilityService.onAccessibilityEvent),
 *  2. window changes (TYPE_WINDOW_STATE_CHANGED within that stream,
 *     the foreground/dwell signal),
 *  3. UsageStats (queryUsageStats) — declared via
 *     PACKAGE_USAGE_STATS; the grant is Zachary's Settings tap
 *     (special app access), never self-granted. Without it the
 *     organ says so plainly and the other two feeds still run.
 *
 * Storage: internal filesDir/appsense/events.jsonl — privacy-local
 * by construction (not external storage, no network path exists in
 * this file). Sanitization (typed text never stored, password
 * redaction) happens in AppSenseCore before any write.
 *
 * Acting: mined proposals replay in one tap from the Sense pill
 * (SenseActions.middleRing appends them); destructive-class flows
 * are word-gated in AppSenseCore.replayPlan and refuse here too.
 */
object AppSense {

    private val io = Executors.newSingleThreadExecutor { r ->
        Thread(r, "omni-appsense").apply { isDaemon = true }
    }
    private val log = AppSenseCore.Log()
    @Volatile private var loaded = false
    @Volatile private var writesSinceTrim = 0

    private fun file(context: Context): File =
        File(File(context.filesDir, "appsense").apply { mkdirs() }, "events.jsonl")

    /** Load the persisted log once (process start / first feed). */
    @Synchronized
    private fun ensureLoaded(context: Context) {
        if (loaded) return
        loaded = true
        try {
            val f = file(context)
            if (f.exists()) f.readLines().takeLast(20_000)
                .mapNotNull { AppSenseCore.decode(it) }
                .forEach { log.add(it) }
        } catch (e: Exception) {
            // a torn log file must never take the organ down;
            // sensing restarts empty and says so via count()
        }
    }

    /**
     * Feed 1+2: one accessibility event. Called from the service's
     * onAccessibilityEvent; must stay cheap and never throw into it.
     */
    fun ingest(context: Context, event: AccessibilityEvent) {
        try {
            val pkg = event.packageName?.toString() ?: return
            if (!AppSenseCore.shouldSense(pkg)) return
            val action = when (event.eventType) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> AppSenseCore.Action.WINDOW
                AccessibilityEvent.TYPE_VIEW_CLICKED -> AppSenseCore.Action.CLICK
                AccessibilityEvent.TYPE_VIEW_LONG_CLICKED -> AppSenseCore.Action.LONG_CLICK
                AccessibilityEvent.TYPE_VIEW_SELECTED -> AppSenseCore.Action.SELECT
                AccessibilityEvent.TYPE_VIEW_SCROLLED -> AppSenseCore.Action.SCROLL
                AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> AppSenseCore.Action.TEXT
                else -> return
            }
            // Label: element text/content-description only. For TEXT
            // the core discards it; we do not even read event.text
            // there, so typed content never enters this process path.
            val label = if (action == AppSenseCore.Action.TEXT) ""
            else event.text?.joinToString(" ")?.trim().orEmpty()
                .ifEmpty { event.contentDescription?.toString()?.trim().orEmpty() }
            val contextName = event.className?.toString().orEmpty()
            val record = AppSenseCore.SenseEvent(
                pkg, action, label, contextName, System.currentTimeMillis())
            ensureLoaded(context)
            log.add(record)
            val stored = AppSenseCore.sanitize(record)
            io.execute {
                try {
                    val f = file(context)
                    f.appendText(AppSenseCore.encode(stored) + "\n")
                    if (++writesSinceTrim >= 1_000) {
                        writesSinceTrim = 0
                        val lines = f.readLines()
                        if (lines.size > 20_000)
                            f.writeText(lines.takeLast(20_000).joinToString("\n") + "\n")
                    }
                } catch (e: Exception) {
                    // disk failure loses log lines, never the service
                }
            }
        } catch (e: Exception) {
            // sensing must never break the accessibility channel
        }
    }

    /** Feed 3 verdict: is UsageStats access granted (his tap)? */
    fun usageAccessGranted(context: Context): Boolean = try {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        ops.checkOpNoThrow(
            AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(),
            context.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) {
        false
    }

    data class UsageLine(val pkg: String, val foregroundMs: Long, val lastUsedMs: Long)

    /**
     * UsageStats over [windowMs], longest-foreground first. Empty
     * list + usageAccessGranted()==false means the grant is still
     * his tap in Settings > Special app access > Usage access.
     */
    fun usageStats(context: Context, windowMs: Long = 24 * 60 * 60_000L): List<UsageLine> {
        if (!usageAccessGranted(context)) return emptyList()
        return try {
            val usm = context.getSystemService(Context.USAGE_STATS_SERVICE)
                as UsageStatsManager
            val now = System.currentTimeMillis()
            usm.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - windowMs, now)
                .filter { AppSenseCore.shouldSense(it.packageName) && it.totalTimeInForeground > 0 }
                .map { UsageLine(it.packageName, it.totalTimeInForeground, it.lastTimeUsed) }
                .sortedByDescending { it.foregroundMs }
        } catch (e: Exception) {
            emptyList()
        }
    }

    // ---------- query + mining surface (pill / face / probe) ----------

    fun count(context: Context): Int { ensureLoaded(context); return log.all().size }

    fun query(
        context: Context, pkg: String? = null,
        action: AppSenseCore.Action? = null, sinceMs: Long? = null, limit: Int = 200
    ): List<AppSenseCore.SenseEvent> {
        ensureLoaded(context)
        return log.query(pkg, action, sinceMs, limit)
    }

    fun dwellMs(context: Context): Map<String, Long> {
        ensureLoaded(context)
        return log.dwellMs(System.currentTimeMillis())
    }

    /** Ranked shortcut proposals mined from the whole log. */
    fun proposals(context: Context): List<AppSenseCore.Proposal> {
        ensureLoaded(context)
        return AppSenseCore.mine(log.all())
    }

    /** One-line organ verdict for the pill/face, derived not declared. */
    fun organLine(context: Context): String {
        val n = count(context)
        val p = proposals(context).size
        val usage = if (usageAccessGranted(context)) "usage-stats on"
            else "usage-stats awaiting his Settings tap"
        return "AppSense: $n events logged on-device, $p shortcut(s) learned, $usage"
    }

    // ---------- one-tap replay ----------

    data class ReplayResult(val ok: Boolean, val detail: String)

    /**
     * Replay a mined shortcut: launch intents + verified
     * A11yEngine.clickText taps, stop at the first failed step
     * (never plow on blind). Destructive flows refuse without
     * [wordGiven] — the gate is re-checked here, not trusted from
     * the caller.
     */
    fun replay(
        context: Context, proposal: AppSenseCore.Proposal, wordGiven: Boolean
    ): ReplayResult {
        val plan = AppSenseCore.replayPlan(proposal, wordGiven)
        if (!plan.allowed) return ReplayResult(false, plan.reason)
        val logLines = StringBuilder()
        for ((i, step) in plan.steps.withIndex()) {
            val (ok, detail) = when (step.kind) {
                AppSenseCore.StepKind.LAUNCH -> {
                    val intent = context.packageManager
                        .getLaunchIntentForPackage(step.pkg)
                        ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    if (intent == null) false to "no launch intent for ${step.pkg}"
                    else try {
                        context.startActivity(intent)
                        Thread.sleep(700)
                        true to "launched ${step.pkg}"
                    } catch (e: Exception) {
                        false to "launch ${step.pkg} failed: ${e.message}"
                    }
                }
                AppSenseCore.StepKind.TAP -> {
                    val r = A11yEngine.clickText(context, step.label)
                    r.ok to r.detail
                }
            }
            logLines.append("step ${i + 1} ${step.describe()}: " +
                "${if (ok) "ok" else "STOP"} — ${detail.take(140)}\n")
            if (!ok) return ReplayResult(false,
                "shortcut '${proposal.title}' stopped at step ${i + 1}\n$logLines".trim())
            Thread.sleep(350)
        }
        return ReplayResult(true,
            "shortcut '${proposal.title}' replayed end-to-end\n$logLines".trim())
    }
}
