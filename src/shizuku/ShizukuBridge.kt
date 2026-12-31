package com.zachery.omnidevient.shizuku

import android.content.Context
import android.content.pm.PackageManager
import android.os.Binder
import android.os.Bundle
import android.os.IBinder
import android.os.Parcel
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.util.Log
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * THE SHIZUKU BRIDGE ORGAN (v2.10.0) — Omni as a client of whichever
 * single Shizuku-family server Zachary runs (Shizuku+ primary;
 * Shevery staged; never both — tonight's decision, 2026-12-15).
 *
 * No vendored binary and no copied library code: this speaks the
 * Shizuku wire protocol directly over raw binder transactions, the
 * same house pattern as broker/BrokerClient. Protocol facts
 * (descriptor, transaction codes, Bundle keys) were read firsthand
 * from the library source filed in the documentation library;
 * study + citations: hidden_files/study-shizuku-modules-v210.md.
 *
 * Honesty law (BrokerLane's): when the manager is absent, the server
 * is down, attach times out (tonight's battery-optimization failure),
 * or authorization is missing, every entry point says so in plain
 * words and runs nothing. There is no silent fallback to another
 * lane and no fake success.
 *
 * Approval tiers (Omni Hands gate pattern, pure core in
 * ShizukuGate): READ and ACT commands run when attached+authorized;
 * GATED (destructive/spend) commands are held until a single-use
 * approval token — issued only through [approveGated], the
 * human-facing path — is presented and consumed.
 */
object ShizukuBridge {

    private const val TAG = "Omnidevient/ShizukuBridge"

    // Wire protocol (interface facts, see study note).
    private const val DESCRIPTOR = "moe.shizuku.server.IShizukuService"
    private const val APP_DESCRIPTOR = "moe.shizuku.server.IShizukuApplication"
    private const val CODE_GET_VERSION = 3          // AIDL getVersion = 2, +FIRST_CALL_TRANSACTION
    private const val CODE_GET_UID = 4              // AIDL getUid = 3
    private const val CODE_NEW_PROCESS = 8          // AIDL newProcess = 7
    private const val CODE_GET_SELINUX = 9          // AIDL getSELinuxContext = 8
    private const val CODE_REQUEST_PERMISSION = 15  // AIDL requestPermission = 14
    private const val CODE_CHECK_SELF_PERMISSION = 16 // AIDL checkSelfPermission = 15
    private const val CODE_SHOULD_SHOW_RATIONALE = 17 // AIDL shouldShowRequestPermissionRationale = 16
    private const val CODE_ATTACH_APPLICATION = 18  // AIDL attachApplication = 17
    private const val APP_CODE_BIND = 2             // IShizukuApplication.bindApplication = 1
    private const val APP_CODE_PERMISSION_RESULT = 3 // dispatchRequestPermissionResult = 2
    private const val API_VERSION = 13

    const val MANAGER_PACKAGE = "moe.shizuku.privileged.api"
    const val SHEVERY_PACKAGE = "com.hamondev.shevery"
    const val PERMISSION = "moe.shizuku.manager.permission.API_V23"

    @Volatile private var binder: IBinder? = null
    @Volatile private var binderReceivedAtMs: Long = 0
    @Volatile private var attachReplied: Boolean = false
    @Volatile private var permissionGranted: Boolean = false
    @Volatile private var shouldShowRationale: Boolean = false
    @Volatile private var serverUid: Int = -1
    @Volatile private var serverVersion: Int = -1
    @Volatile private var serverPatch: Int = -1
    @Volatile private var serverContext: String? = null
    @Volatile private var everDied: Boolean = false

    private val gate = ShizukuGate.ApprovalGate()
    private val permissionCallbacks = ConcurrentHashMap<Int, (Boolean) -> Unit>()

    private val deathRecipient = IBinder.DeathRecipient {
        Log.w(TAG, "shizuku server died — bridge down")
        binder = null
        attachReplied = false
        permissionGranted = false
        serverUid = -1
        everDied = true
        OrganState.shizuku = "Down — the Shizuku server died. Open Shizuku+ and tap Start to revive it; Omni's own broker lane is separate."
        OrganState.changed()
    }

    /**
     * Our IShizukuApplication callback binder: the server answers
     * attach here (bindApplication) and delivers permission results
     * here. Both are oneway; there is no reply parcel to fill.
     */
    private val applicationBinder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            return when (code) {
                APP_CODE_BIND -> {
                    data.enforceInterface(APP_DESCRIPTOR)
                    val bundle = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                    if (bundle != null) onBindApplication(bundle)
                    true
                }
                APP_CODE_PERMISSION_RESULT -> {
                    data.enforceInterface(APP_DESCRIPTOR)
                    val requestCode = data.readInt()
                    val bundle = if (data.readInt() != 0) Bundle.CREATOR.createFromParcel(data) else null
                    val allowed = bundle?.getBoolean("shizuku:request-permission-reply-allowed", false) ?: false
                    if (allowed) permissionGranted = true
                    Log.i(TAG, "permission result code=$requestCode allowed=$allowed")
                    permissionCallbacks.remove(requestCode)?.invoke(allowed)
                    publishState()
                    true
                }
                else -> super.onTransact(code, data, reply, flags)
            }
        }
    }

    private fun onBindApplication(bundle: Bundle) {
        serverUid = bundle.getInt("shizuku:attach-reply-uid", -1)
        serverVersion = bundle.getInt("shizuku:attach-reply-version", -1)
        serverPatch = bundle.getInt("shizuku:attach-reply-patch-version", -1)
        serverContext = bundle.getString("shizuku:attach-reply-secontext")
        permissionGranted = bundle.getBoolean("shizuku:attach-reply-permission-granted", false)
        shouldShowRationale =
            bundle.getBoolean("shizuku:attach-reply-should-show-request-permission-rationale", false)
        attachReplied = true
        Log.i(TAG, "attach replied: uid=$serverUid v$serverVersion.$serverPatch granted=$permissionGranted")
        publishState()
    }

    private fun publishState() {
        OrganState.shizuku = when {
            attachReplied && permissionGranted ->
                "On — attached to the Shizuku server (uid $serverUid) and authorized. Shell commands run through it with read/act tiers; destructive or spend-shaped commands stop for your single-use approval."
            attachReplied ->
                "Attached to the Shizuku server (uid $serverUid) but not authorized yet — tap Allow on its prompt and the bridge goes live."
            binder != null ->
                "The Shizuku server sent its binder but has not answered attach yet. If this sticks, battery optimization is strangling it — set Shizuku+ Battery to Unrestricted."
            else ->
                "Off — no Shizuku server is attached. Open Shizuku+ and tap Start; Omni's own broker lane is separate and unaffected."
        }
        OrganState.changed()
    }

    /** Called by ShizukuProvider when the server deposits its binder. */
    fun onServerBinder(newBinder: IBinder, packageName: String) {
        try { binder?.unlinkToDeath(deathRecipient, 0) } catch (e: Exception) { /* already dead */ }
        binder = newBinder
        binderReceivedAtMs = System.currentTimeMillis()
        attachReplied = false
        permissionGranted = false
        everDied = false
        try { newBinder.linkToDeath(deathRecipient, 0) } catch (e: Exception) {
            Log.w(TAG, "linkToDeath failed", e)
        }
        attach(packageName)
        publishState()
    }

    fun rawBinder(): IBinder? = binder

    fun isAlive(): Boolean {
        val b = binder ?: return false
        return try { b.pingBinder() } catch (e: Exception) { false }
    }

    fun isReady(): Boolean = isAlive() && attachReplied && permissionGranted

    /** Attach handshake; the verdict arrives async on [applicationBinder]. */
    @Synchronized
    fun attach(packageName: String): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            val args = Bundle().apply {
                putInt("shizuku:attach-api-version", API_VERSION)
                putString("shizuku:attach-package-name", packageName)
            }
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeStrongBinder(applicationBinder)
            data.writeInt(1)
            args.writeToParcel(data, 0)
            val ok = b.transact(CODE_ATTACH_APPLICATION, data, reply, 0)
            if (ok) reply.readException()
            Log.i(TAG, "attach transact ok=$ok (reply is async via bindApplication)")
            ok
        } catch (e: Exception) {
            Log.w(TAG, "attach transact failed", e)
            false
        } finally {
            data.recycle(); reply.recycle()
        }
    }

    private fun transactInt(code: Int): Int? {
        val b = binder ?: return null
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            if (!b.transact(code, data, reply, 0)) return null
            reply.readException()
            reply.readInt()
        } catch (e: Exception) {
            Log.w(TAG, "transact $code failed", e); null
        } finally { data.recycle(); reply.recycle() }
    }

    private fun transactBoolean(code: Int): Boolean? = transactInt(code)?.let { it != 0 }

    /** Live reads from the server; null when there is no server to ask. */
    fun liveUid(): Int? = transactInt(CODE_GET_UID)
    fun liveVersion(): Int? = transactInt(CODE_GET_VERSION)
    fun liveCheckSelfPermission(): Boolean? = transactBoolean(CODE_CHECK_SELF_PERMISSION)
    fun shouldShowRationale(): Boolean =
        transactBoolean(CODE_SHOULD_SHOW_RATIONALE) ?: shouldShowRationale

    fun selinuxContext(): String? {
        val b = binder ?: return null
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            if (!b.transact(CODE_GET_SELINUX, data, reply, 0)) return null
            reply.readException()
            reply.readString()
        } catch (e: Exception) { null } finally { data.recycle(); reply.recycle() }
    }

    /**
     * Permission request flow: asks the server to show its
     * authorization prompt; the result lands on the callback (and
     * only there — this never pretends a grant). Returns false when
     * there is no attached server to ask.
     */
    fun requestPermission(requestCode: Int = 2100, onResult: (Boolean) -> Unit = {}): Boolean {
        val b = binder ?: return false
        if (!attachReplied) return false
        permissionCallbacks[requestCode] = onResult
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(requestCode)
            val ok = b.transact(CODE_REQUEST_PERMISSION, data, reply, 0)
            if (ok) reply.readException() else permissionCallbacks.remove(requestCode)
            ok
        } catch (e: Exception) {
            permissionCallbacks.remove(requestCode)
            Log.w(TAG, "requestPermission failed", e)
            false
        } finally { data.recycle(); reply.recycle() }
    }

    // ---- command execution, tiered ----

    data class ExecResult(
        val ok: Boolean,
        val exitCode: Int,
        val stdout: String,
        val stderr: String,
        val tier: ShizukuGate.Tier,
        val detail: String
    )

    /**
     * The human-facing approval path: Zachary (through Omni's face)
     * approves one exact gated command; the returned token releases
     * that command once, within two minutes, and nothing else.
     */
    fun approveGated(command: String): String = gate.issue(command, System.currentTimeMillis())

    fun declineGated() = gate.decline()

    /**
     * Consume a single-use approval for an exact text that is gated
     * by scope rather than by its own content (module entry scripts).
     * Same one-shot, hash-bound, expiring law as [rish]'s gate.
     */
    fun consumeGatedApproval(token: String?, exactText: String): Boolean =
        gate.consume(token, exactText, System.currentTimeMillis())

    /**
     * Internal rish-equivalent channel: one shell line on the
     * server's identity (uid 2000 shell, or 0 if the server runs as
     * root), under the tier gate. Refusals are explicit and run
     * nothing.
     */
    fun rish(command: String, approvalToken: String? = null, timeoutMs: Long = 30_000): ExecResult {
        val verdict = ShizukuGate.classify(command)
        if (verdict.tier == ShizukuGate.Tier.GATED &&
            !gate.consume(approvalToken, command, System.currentTimeMillis())
        ) {
            return ExecResult(false, -1, "", "", verdict.tier,
                "HELD: ${verdict.reason}. Nothing ran. Approval is single-use and bound to this exact command.")
        }
        if (!isReady()) {
            val h = health(null)
            return ExecResult(false, -1, "", "", verdict.tier,
                "REFUSED: Shizuku bridge is not live (${h.health}). ${h.plain} ${h.remedy}".trim())
        }
        return execArgv(arrayOf("sh", "-c", command), verdict.tier, timeoutMs)
    }

    /** argv form of the same channel (no shell parsing of our own). */
    fun execArgv(argv: Array<String>, tier: ShizukuGate.Tier, timeoutMs: Long = 30_000): ExecResult {
        val b = binder ?: return ExecResult(false, -1, "", "", tier, "REFUSED: no Shizuku binder")
        val process = newRemoteProcess(b, argv)
            ?: return ExecResult(false, -1, "", "", tier,
                "FAILED: the server refused newProcess — attach/authorization state may have changed; nothing ran")
        return drainRemoteProcess(process, tier, timeoutMs)
    }

    private fun newRemoteProcess(b: IBinder, argv: Array<String>): IBinder? {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeStringArray(argv)
            data.writeInt(-1) // env: null array
            data.writeString(null) // dir: server default
            if (!b.transact(CODE_NEW_PROCESS, data, reply, 0)) return null
            reply.readException()
            reply.readStrongBinder()
        } catch (e: Exception) {
            Log.w(TAG, "newProcess failed", e); null
        } finally { data.recycle(); reply.recycle() }
    }

    // IRemoteProcess codes are sequential from 1 (no explicit AIDL numbers).
    private fun processStream(process: IBinder, code: Int): ParcelFileDescriptor? {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("moe.shizuku.server.IRemoteProcess")
            if (!process.transact(code, data, reply, 0)) return null
            reply.readException()
            if (reply.readInt() != 0) ParcelFileDescriptor.CREATOR.createFromParcel(reply) else null
        } catch (e: Exception) {
            Log.w(TAG, "process stream $code failed", e); null
        } finally { data.recycle(); reply.recycle() }
    }

    private fun processCall(process: IBinder, code: Int, write: (Parcel) -> Unit = {}): Int? {
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken("moe.shizuku.server.IRemoteProcess")
            write(data)
            if (!process.transact(code, data, reply, 0)) return null
            reply.readException()
            reply.readInt()
        } catch (e: Exception) { null } finally { data.recycle(); reply.recycle() }
    }

    private fun drainRemoteProcess(process: IBinder, tier: ShizukuGate.Tier, timeoutMs: Long): ExecResult {
        val stdoutFd = processStream(process, 1) // getOutputStream = process stdout
        val stderrFd = processStream(process, 3) // getErrorStream
        val cap = 256 * 1024
        fun reader(fd: ParcelFileDescriptor?): Pair<Thread, () -> String> {
            val sb = StringBuilder()
            val t = Thread {
                if (fd == null) return@Thread
                try {
                    FileInputStream(fd.fileDescriptor).use { input ->
                        val buf = ByteArray(8192)
                        while (true) {
                            val n = input.read(buf)
                            if (n < 0) break
                            synchronized(sb) {
                                if (sb.length < cap) sb.append(String(buf, 0, n, Charsets.UTF_8))
                            }
                        }
                    }
                } catch (e: Exception) { /* stream closed by destroy/exit */ }
            }
            t.isDaemon = true; t.start()
            return t to { synchronized(sb) { sb.toString() } }
        }
        val (outThread, outText) = reader(stdoutFd)
        val (errThread, errText) = reader(stderrFd)
        val seconds = (timeoutMs / 1000).coerceAtLeast(1)
        val finished = processCall(process, 8) { // waitForTimeout(long, String)
            it.writeLong(seconds); it.writeString(TimeUnit.SECONDS.name)
        }
        val timedOut = finished == null || finished == 0
        if (timedOut) processCall(process, 6) // destroy
        val exit = if (timedOut) -1 else (processCall(process, 5) ?: -1) // exitValue
        outThread.join(2_000); errThread.join(2_000)
        try { stdoutFd?.close() } catch (e: Exception) { /* already closed */ }
        try { stderrFd?.close() } catch (e: Exception) { /* already closed */ }
        return ExecResult(
            ok = !timedOut && exit == 0,
            exitCode = exit,
            stdout = outText(),
            stderr = errText(),
            tier = tier,
            detail = when {
                timedOut -> "timed out after ${seconds}s and was destroyed"
                exit == 0 -> "ran on the Shizuku server's identity (uid $serverUid)"
                else -> "exited $exit on the Shizuku server's identity (uid $serverUid)"
            }
        )
    }

    // ---- health ----

    fun managerInstalled(context: Context?): Boolean {
        if (context == null) return binder != null
        val pm = context.packageManager
        fun present(pkg: String): Boolean = try {
            pm.getPackageInfo(pkg, 0); true
        } catch (e: PackageManager.NameNotFoundException) { false }
        return present(MANAGER_PACKAGE) || present(SHEVERY_PACKAGE)
    }

    private fun batteryUnrestricted(context: Context?): Boolean? {
        if (context == null) return null
        val pm = context.getSystemService(PowerManager::class.java) ?: return null
        // The manager identity package is the one whose battery state
        // strangled attach tonight; Shevery is checked as the staged fork.
        val candidates = listOf(MANAGER_PACKAGE, SHEVERY_PACKAGE).filter {
            try { context.packageManager.getPackageInfo(it, 0); true }
            catch (e: PackageManager.NameNotFoundException) { false }
        }
        if (candidates.isEmpty()) return null
        return candidates.any { pm.isIgnoringBatteryOptimizations(it) }
    }

    fun health(context: Context?): ShizukuGate.HealthVerdict {
        val waited = if (binderReceivedAtMs > 0) System.currentTimeMillis() - binderReceivedAtMs else 0
        return ShizukuGate.health(
            ShizukuGate.Observation(
                managerInstalled = managerInstalled(context),
                binderReceived = binder != null || everDied,
                binderAlive = isAlive(),
                attachReplied = attachReplied,
                attachWaitedMs = waited,
                permissionGranted = permissionGranted,
                serverUid = serverUid,
                batteryUnrestricted = batteryUnrestricted(context)
            )
        )
    }

    // ---- the on-device proof ----

    /**
     * SHIZUKU probe: honest verdicts only. allOk means attached,
     * authorized, and a read-tier `id` through the bridge reporting
     * the server's uid. When attach is down (tonight's state) the
     * probe says exactly that, with the remedy — it never passes on
     * intention. The gated-refusal step proves the gate holds
     * without executing anything destructive.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun flush(allOk: Boolean) {
            ProbeSink.write(context, "shizuku", JSONObject()
                .put("organ", "SHIZUKU_BRIDGE").put("steps", steps).put("allOk", allOk).toString())
        }
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail)); flush(false)
        }

        val manager = managerInstalled(context)
        step("managerPresent", manager,
            if (manager) "Shizuku-family manager identity present ($MANAGER_PACKAGE or $SHEVERY_PACKAGE)"
            else "no Shizuku-family manager identity on this phone")

        val h = health(context)
        step("health", h.health == ShizukuGate.Health.READY, "${h.health}: ${h.plain} ${h.remedy}".trim())

        step("binderAlive", isAlive(),
            if (isAlive()) "server binder pings live" else "no live server binder (server not running, or deposit never arrived)")

        step("attachReplied", attachReplied,
            if (attachReplied) "attach answered: uid=$serverUid version=$serverVersion.$serverPatch context=$serverContext"
            else "attach has not been answered — see health step for the plain-words reason")

        val livePerm = if (isAlive()) liveCheckSelfPermission() else null
        step("authorized", permissionGranted && livePerm == true,
            "attach-reply granted=$permissionGranted, live checkSelfPermission=$livePerm")

        // Gate proof that executes nothing: a destructive line without
        // approval must be HELD by classification, whatever the lane state.
        val held = rish("rm -rf /data/local/tmp/omni-probe-should-never-run")
        step("gatedHeldWithoutApproval", !held.ok && held.detail.startsWith("HELD"),
            held.detail.take(200))

        var idOk = false
        if (isReady()) {
            val id = rish("id")
            idOk = id.ok && (id.stdout.contains("uid=2000") || id.stdout.contains("uid=0"))
            step("readTierId", idOk, "id via bridge: exit=${id.exitCode} ${id.stdout.trim().take(160)}")
            val uid = liveUid()
            step("liveUidMatches", uid == serverUid, "live getUid=$uid attach-reply uid=$serverUid")
        } else {
            step("readTierId", false,
                "not run: bridge is not live (${h.health}) — no command was executed and none is claimed")
        }

        val allOk = manager && h.health == ShizukuGate.Health.READY && idOk
        val json = JSONObject().put("organ", "SHIZUKU_BRIDGE").put("steps", steps)
            .put("allOk", allOk).toString()
        ProbeSink.write(context, "shizuku", json)
        publishState()
        return json
    }
}
