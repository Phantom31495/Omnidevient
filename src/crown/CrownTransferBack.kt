package com.zachery.omnidevient.crown

import android.app.admin.DeviceAdminInfo
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.PersistableBundle
import android.util.Log
import com.zachery.omnidevient.admin.OmniAdminReceiver
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * CrownTransferBack — the return trip: hand Device Owner back to
 * Ziggster Assist via DevicePolicyManager.transferOwnership.
 *
 * Mirror of ZA's proven CrownTransfer (ziggy-assist tree), built
 * 2026-12-13 on Zachary's tap after the crown was verified live
 * with Omnidevient. ZA's device-admin XML already declares
 * <support-transfer-ownership/>, so ZA is a legal return target.
 *
 * Called ONLY from CrownActivity's guarded crown step (two
 * dialogs + an arm switch). Never called from any receiver,
 * service, boot path, console, voice command, automation rule,
 * or the lending proxy — the crown is never lent.
 *
 * Same discipline as ZA's original:
 *  - Preflight is read-only and reads the INSTALLED target live.
 *  - Refuses while the cert pin is blank or any line fails.
 *  - Success is judged only by post-call readback.
 *  - Every attempt/refusal persists to
 *    files/crown/transfer-back-result.txt.
 */
object CrownTransferBack {

    private const val TAG = "Omnidevient/Crown"
    private const val RESULT_FILE = "transfer-back-result.txt"

    const val TARGET_PACKAGE = "com.zachery.ziggyassist"
    val TARGET_ADMIN = ComponentName(
        TARGET_PACKAGE,
        "com.zachery.ziggyassist.admin.ZiggyAdminReceiver"
    )

    /**
     * ZA signing-certificate SHA-256, pinned from the INSTALLED ZA
     * APK pulled off Zachary's S24 and verified firsthand
     * 2026-12-13: installed base.apk sha256
     * a4f33af692c2b74571e1e3458eb5d9ffd05455a5162f4260f07a854315d4b50d
     * (byte-identical to the gated v3.10.1 build in CROWN-PREP),
     * apksigner cert digest below (CN=Zachery Lowman, OU=Ziggy).
     */
    const val EXPECTED_TARGET_CERT_SHA256 =
        "f46f155dcb3270906b6085c5fd6547633a02c6925e24d3b7081d741e236edc55"

    data class Preflight(val ready: Boolean, val lines: List<String>) {
        fun render(): String = lines.joinToString("\n")
    }

    data class Result(val transferred: Boolean, val lines: List<String>) {
        fun render(): String = lines.joinToString("\n")
    }

    fun ownAdmin(context: Context): ComponentName =
        ComponentName(context.applicationContext, OmniAdminReceiver::class.java)

    private fun timestamp(): String =
        SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US).format(Date())

    /** Read-only preflight, every line live. Background thread. */
    fun preflight(context: Context): Preflight {
        val appContext = context.applicationContext
        val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
        val pm = appContext.packageManager
        val lines = mutableListOf<String>()
        var ok = true
        fun line(pass: Boolean, text: String) {
            lines += (if (pass) "✓ " else "✗ ") + text
            if (!pass) ok = false
        }

        if (dpm == null) {
            return Preflight(false, listOf("✗ DevicePolicyManager unavailable"))
        }

        val weOwn = try { dpm.isDeviceOwnerApp(appContext.packageName) } catch (e: Exception) { false }
        line(weOwn, "Omnidevient is Device Owner: $weOwn")
        val ownActive = try { dpm.isAdminActive(ownAdmin(appContext)) } catch (e: Exception) { false }
        line(ownActive, "Omnidevient admin active: $ownActive")

        var targetInstalled = false
        var targetVersion = "?"
        try {
            val info = pm.getPackageInfo(TARGET_PACKAGE, 0)
            targetInstalled = true
            targetVersion = "${info.versionName} (${info.longVersionCode})"
        } catch (e: Exception) {
            targetInstalled = false
        }
        line(targetInstalled, "Target installed: $TARGET_PACKAGE" +
            if (targetInstalled) " v$targetVersion" else " — NOT INSTALLED")

        var supports = false
        var receiverResolved = false
        if (targetInstalled) {
            try {
                val intent = Intent(
                    android.app.admin.DeviceAdminReceiver.ACTION_DEVICE_ADMIN_ENABLED
                ).setComponent(TARGET_ADMIN)
                @Suppress("DEPRECATION")
                val resolveInfo = pm.queryBroadcastReceivers(
                    intent, PackageManager.GET_META_DATA
                ).firstOrNull {
                    it.activityInfo?.packageName == TARGET_PACKAGE &&
                        it.activityInfo?.name == TARGET_ADMIN.className
                }
                if (resolveInfo != null) {
                    receiverResolved = true
                    supports = DeviceAdminInfo(appContext, resolveInfo).supportsTransferOwnership()
                }
            } catch (e: Exception) {
                lines += "  (receiver read: ${e.javaClass.simpleName}: ${e.message})"
            }
        }
        line(receiverResolved, "Target admin receiver resolves: ${TARGET_ADMIN.flattenToShortString()}")
        line(
            supports,
            "Target supports ownership transfer (installed admin XML): $supports" +
                if (!supports) " — NOT READY: installed ZA lacks <support-transfer-ownership/>" else ""
        )

        val pinBlank = EXPECTED_TARGET_CERT_SHA256.isBlank() ||
            EXPECTED_TARGET_CERT_SHA256.contains("PLACEHOLDER")
        line(!pinBlank, "Target cert pin filled at build time: ${!pinBlank}")
        val actualCert = if (targetInstalled) LendingStore.certSha256(appContext, TARGET_PACKAGE) else null
        val certMatch = !pinBlank && actualCert != null &&
            actualCert.equals(EXPECTED_TARGET_CERT_SHA256.replace(":", "").lowercase(), ignoreCase = true)
        line(
            certMatch,
            "Target signing cert matches pin: $certMatch" +
                " (installed: ${actualCert?.take(16) ?: "unreadable"}…)"
        )

        lines += if (ok) "PREFLIGHT: READY" else "PREFLIGHT: NOT READY — transfer will refuse to run"
        return Preflight(ok, lines)
    }

    private fun readbackLines(context: Context): List<String> {
        val appContext = context.applicationContext
        val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
            ?: return listOf("readback: DevicePolicyManager unavailable")
        val ownActive = try { dpm.isAdminActive(ownAdmin(appContext)) } catch (e: Exception) { false }
        val targetOwner = try { dpm.isDeviceOwnerApp(TARGET_PACKAGE) } catch (e: Exception) { false }
        val weOwner = try { dpm.isDeviceOwnerApp(appContext.packageName) } catch (e: Exception) { false }
        return listOf(
            "Omnidevient admin active: $ownActive",
            "Omnidevient device owner: $weOwner",
            "Ziggster Assist device owner: $targetOwner"
        )
    }

    /**
     * The transfer + readback. Refuses (persisting the refusal)
     * when preflight is not READY. Background thread only. The
     * ONLY caller is CrownActivity's guarded crown step.
     */
    fun transfer(context: Context): Result {
        val appContext = context.applicationContext
        val pre = preflight(appContext)
        if (!pre.ready) {
            val lines = mutableListOf<String>()
            lines += "CROWN TRANSFER-BACK NOT ATTEMPTED — ${timestamp()}"
            lines += "Preflight was NOT READY; nothing was called and no state changed."
            lines += pre.lines
            lines += readbackLines(appContext)
            val result = Result(false, lines)
            persist(appContext, result.render())
            Log.w(TAG, result.render())
            return result
        }
        val dpm = appContext.getSystemService(DevicePolicyManager::class.java)
        val lines = mutableListOf<String>()
        var exceptionLine: String? = null
        try {
            val bundle = PersistableBundle().apply {
                putString("from", "com.zachery.omnidevient")
                putString("reason", "crown return to Ziggster Assist, on Zachary's word")
                putLong("at_epoch_ms", System.currentTimeMillis())
            }
            dpm.transferOwnership(ownAdmin(appContext), TARGET_ADMIN, bundle)
        } catch (e: Exception) {
            exceptionLine = "TRANSFER REFUSED — ${e.javaClass.simpleName}: ${e.message}"
            Log.e(TAG, exceptionLine)
        }
        val readback = readbackLines(appContext)
        val targetOwner = readback.any { it == "Ziggster Assist device owner: true" }
        val weOwner = readback.any { it == "Omnidevient device owner: true" }
        val transferred = exceptionLine == null && targetOwner && !weOwner
        lines += if (transferred) {
            "CROWN TRANSFERRED BACK ✓ ${timestamp()}"
        } else {
            "CROWN NOT TRANSFERRED — ${timestamp()}"
        }
        if (exceptionLine != null) lines += exceptionLine
        lines += "Preflight at attempt:"
        lines += pre.lines
        lines += readback
        val result = Result(transferred, lines)
        persist(appContext, result.render())
        Log.i(TAG, result.render())
        return result
    }

    private fun resultFile(context: Context): File =
        File(File(context.applicationContext.filesDir, LendingStore.DIR), RESULT_FILE)

    private fun persist(context: Context, text: String) {
        val target = resultFile(context)
        try {
            target.parentFile?.mkdirs()
            target.writeText(text + "\n")
        } catch (e: Exception) {
            Log.w(TAG, "transfer-back result write FAILED for $target: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    fun readLastResult(context: Context): String? {
        val target = resultFile(context)
        return try {
            if (target.exists()) target.readText() else null
        } catch (e: Exception) {
            Log.w(TAG, "transfer-back result read FAILED for $target: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }
}
