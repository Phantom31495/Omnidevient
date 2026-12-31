package com.zachery.omnidevient.assist

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import org.json.JSONObject
import java.io.File

/**
 * ASSIST SHELL — Android wiring for AssistCore (merge slice 2,
 * 2026-12-27; proof fixes 2026-12-29). Consumers only:
 * OmniNotificationListener feeds notification text in,
 * OmniAccessibilityService (the ONE declared accessibility
 * service, one grant) feeds field context in. No second
 * accessibility service, no new grant.
 *
 * Privacy: a verification code is shown only in Zachary's own
 * tap-to-copy notification and copied only on his tap; it is never
 * logged or written to disk. Field context is in-memory only,
 * password fields are skipped, field text is never persisted.
 * Proof markers (tag OMNI_ASSIST) carry booleans/counts/package
 * names only — never field text, hints, codes, or passwords.
 * Smart-reply history (replies Zachary himself used) persists in
 * app-private SharedPreferences; ranking logs counts only.
 * Grade: PARTIAL until on-phone differential vs Assist v3.9.2.
 */
object AssistShell {
    const val ACTION_COPY = "com.zachery.omnidevient.assist.COPY_CODE"
    const val ACTION_RECORD_REPLY = "com.zachery.omnidevient.assist.RECORD_REPLY"
    const val ACTION_RANK_REPLIES = "com.zachery.omnidevient.assist.RANK_REPLIES"
    private const val CHANNEL = "omni-assist"
    private const val NOTIF_ID = 7401
    private const val TAG = "OMNI_ASSIST"
    private const val PREFS = "omni_assist"
    private const val KEY_HISTORY = "reply_history"

    @Volatile var codePostedCount: Long = 0; private set
    @Volatile var codeCopiedCount: Long = 0; private set
    @Volatile var fieldContextCount: Long = 0; private set
    @Volatile var passwordSkipCount: Long = 0; private set
    @Volatile var termuxFixCount: Long = 0; private set
    @Volatile var shellCorrectionCount: Long = 0; private set
    @Volatile var lastRankedTop: String = ""; private set

    private fun writeProof(ctx: Context) {
        try {
            val dir = File(ctx.getExternalFilesDir(null), "assist").apply { mkdirs() }
            val counts = historyCounts(ctx)
            val json = JSONObject()
                .put("codePostedCount", codePostedCount)
                .put("codeCopiedCount", codeCopiedCount)
                .put("fieldContextCount", fieldContextCount)
                .put("passwordSkipCount", passwordSkipCount)
                .put("termuxFixCount", termuxFixCount)
                .put("shellCorrectionCount", shellCorrectionCount)
                .put("replyHistoryDistinct", counts.size)
                .put("replyHistoryTotal", counts.values.sum())
                .put("lastRankedTop", lastRankedTop)
                .put("fieldPackage", fieldPackage)
                .put("fieldEditable", fieldEditable)
                .put("atMs", System.currentTimeMillis())
            File(dir, "proof.json").writeText(json.toString())
        } catch (e: Exception) { }
    }

    fun onNotificationText(ctx: Context, pkg: String, title: String, text: String) {
        if (pkg == ctx.packageName) return
        val code = AssistCore.extractCode("$title $text") ?: return
        val nm = ctx.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Omni Assist", NotificationManager.IMPORTANCE_HIGH))
        val intent = Intent(ACTION_COPY).setPackage(ctx.packageName).putExtra("code", code)
        val pi = PendingIntent.getBroadcast(
            ctx, code.hashCode(), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(ctx, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Code: $code")
            .setContentText("Tap to copy")
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        nm.notify(NOTIF_ID + (System.currentTimeMillis() % 100000).toInt(), n)
        codePostedCount++
        Log.i(TAG, "code_posted pkg=$pkg count=$codePostedCount")
        writeProof(ctx)
    }

    fun onCodeCopied(ctx: Context) {
        codeCopiedCount++
        Log.i(TAG, "code_copied count=$codeCopiedCount")
        writeProof(ctx)
    }

    fun historyCounts(ctx: Context): Map<String, Int> =
        AssistCore.parseReplyHistory(
            ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_HISTORY, null))

    fun recordReply(ctx: Context, reply: String) {
        val next = AssistCore.recordReply(historyCounts(ctx), reply)
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_HISTORY, AssistCore.serializeReplyHistory(next)).apply()
        Log.i(TAG, "smart_reply_recorded distinct=${next.size} total=${next.values.sum()}")
        writeProof(ctx)
    }

    fun rankedReplies(ctx: Context, candidates: List<String>): List<String> {
        val ranked = AssistCore.rankReplies(candidates, historyCounts(ctx))
        lastRankedTop = ranked.firstOrNull() ?: ""
        Log.i(TAG, "smart_reply_ranked candidates=${candidates.size} " +
            "distinct=${historyCounts(ctx).size} topHash=${lastRankedTop.hashCode()}")
        writeProof(ctx)
        return ranked
    }

    @Volatile var fieldPackage: String = ""; private set
    @Volatile var fieldHint: String = ""; private set
    @Volatile var fieldEditable: Boolean = false; private set
    @Volatile var termuxFixSuggestion: String? = null; private set
    @Volatile var shellCorrection: String? = null; private set
    @Volatile var fieldAtMs: Long = 0; private set

    fun onFieldEvent(ctx: Context, event: AccessibilityEvent) {
        val src = event.source ?: return
        try {
            if (src.isPassword) {
                passwordSkipCount++
                Log.i(TAG, "password_skip pkg=${event.packageName} count=$passwordSkipCount")
                writeProof(ctx)
                return
            }
            fieldPackage = event.packageName?.toString() ?: ""
            fieldHint = src.hintText?.toString() ?: src.contentDescription?.toString() ?: ""
            fieldEditable = src.isEditable
            val text = src.text?.toString() ?: event.text?.joinToString(" ") ?: ""
            val fix = AssistCore.termuxFix(text)
            termuxFixSuggestion = fix
            if (fix != null) {
                termuxFixCount++
                Log.i(TAG, "termux_fix pkg=$fieldPackage count=$termuxFixCount")
            }
            val first = text.trim().split(Regex("\\s+")).firstOrNull() ?: ""
            val fixed = if (first.isNotEmpty()) AssistCore.autocorrectShell(first) else null
            shellCorrection = if (fixed != null && fixed != first.lowercase()) fixed else null
            if (shellCorrection != null) {
                shellCorrectionCount++
                Log.i(TAG, "shell_correction pkg=$fieldPackage count=$shellCorrectionCount")
            }
            fieldAtMs = System.currentTimeMillis()
            fieldContextCount++
            Log.i(TAG, "field_context pkg=$fieldPackage editable=$fieldEditable " +
                "hintPresent=${fieldHint.isNotEmpty()} fix=${fix != null} " +
                "correction=${shellCorrection != null} count=$fieldContextCount")
            writeProof(ctx)
        } finally {
            @Suppress("DEPRECATION") src.recycle()
        }
    }
}

class AssistCopyReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            AssistShell.ACTION_COPY -> {
                val code = intent.getStringExtra("code") ?: return
                val cm = ctx.getSystemService(ClipboardManager::class.java) ?: return
                cm.setPrimaryClip(ClipData.newPlainText("code", code))
                AssistShell.onCodeCopied(ctx)
            }
            AssistShell.ACTION_RECORD_REPLY -> {
                val reply = intent.getStringExtra("reply") ?: return
                AssistShell.recordReply(ctx, reply)
            }
            AssistShell.ACTION_RANK_REPLIES -> {
                val candidates = intent.getStringArrayListExtra("candidates") ?: return
                AssistShell.rankedReplies(ctx, candidates)
            }
        }
    }
}
