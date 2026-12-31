package com.zachery.omnidevient.broker

import android.os.IBinder
import android.os.Parcel
import android.util.Log
import com.zachery.omnidevient.core.OrganState

/**
 * The client half of E2, inside the manager app. Holds the binder the
 * server deposited through BrokerProvider, attaches with package
 * verification, and runs commands on the server's identity (shell).
 * Every state read here is a live binder transaction — if the server
 * dies, the death recipient clears the binder and the lane reports
 * down, never stale.
 */
object BrokerClient {

    private const val TAG = "Omnidevient/BrokerClient"

    @Volatile private var binder: IBinder? = null
    @Volatile var serverPid: Int = -1
        private set
    @Volatile private var attached: Boolean = false
    @Volatile private var granted: Boolean = false
    @Volatile private var serverUid: Int = -1

    private val deathRecipient = IBinder.DeathRecipient {
        Log.w(TAG, "broker server died (pid $serverPid) — lane down")
        binder = null
        serverPid = -1
        attached = false
        granted = false
        OrganState.broker = "server died — lane down until the broker is started again"
        OrganState.changed()
    }

    fun onServerBinder(newBinder: IBinder, pid: Int) {
        try { binder?.unlinkToDeath(deathRecipient, 0) } catch (e: Exception) { }
        binder = newBinder
        serverPid = pid
        attached = false
        granted = false
        try { newBinder.linkToDeath(deathRecipient, 0) } catch (e: Exception) {
            Log.w(TAG, "linkToDeath failed", e)
        }
        attach()
    }

    fun isAlive(): Boolean {
        val b = binder ?: return false
        return try { b.pingBinder() } catch (e: Exception) { false }
    }

    fun isGranted(): Boolean = isAlive() && attached && granted

    /** Attach: the server verifies this package belongs to our UID before granting. */
    @Synchronized
    fun attach(): Boolean {
        val b = binder ?: return false
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            data.writeString(BrokerContract.MANAGER_PACKAGE)
            data.writeInt(BrokerContract.API_VERSION)
            val ok = b.transact(BrokerContract.CODE_ATTACH, data, reply, 0)
            if (!ok) return false
            granted = reply.readInt() == 1
            serverUid = reply.readInt()
            reply.readString() // server version string
            attached = true
            Log.i(TAG, "attach: granted=$granted serverUid=$serverUid")
            OrganState.broker =
                if (granted) "own broker live — server pid $serverPid, uid $serverUid (shell)"
                else "broker server present but attach NOT granted"
            OrganState.changed()
            granted
        } catch (e: Exception) {
            Log.w(TAG, "attach failed", e)
            false
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    /** The server's own uid, read live from the server (the differential's key fact). */
    fun serverUid(): Int {
        val b = binder ?: return -1
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            if (b.transact(BrokerContract.CODE_GET_UID, data, reply, 0)) reply.readInt() else -1
        } catch (e: Exception) {
            -1
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    data class ExecResult(val ok: Boolean, val exitCode: Int, val stdout: String, val stderr: String)

    /**
     * The E2 self-test, run headless from the shell probe: attach (if
     * needed), read the server's uid live, and execute two commands on
     * the server's identity. The shell harness runs the SAME commands
     * through Shizuku+ rish and compares — that comparison is the
     * differential proof. Writes probe/e2.json.
     */
    fun runProbe(context: android.content.Context): String {
        val alive = isAlive()
        val attachedNow = if (alive && !isGranted()) attach() else isGranted()
        val uid = if (alive) serverUid() else -1
        val idResult = if (attachedNow) exec("id") else ExecResult(false, -1, "", "not granted")
        val settingsResult = if (attachedNow) {
            exec("settings get secure enabled_accessibility_services")
        } else {
            ExecResult(false, -1, "", "not granted")
        }
        val json = "{" +
            "\"organ\":\"E2\"," +
            "\"binderPresent\":${binder != null},\"alive\":$alive,\"serverPid\":$serverPid," +
            "\"attachedGranted\":$attachedNow,\"serverUid\":$uid," +
            "\"idExec\":{\"ok\":${idResult.ok},\"exit\":${idResult.exitCode}," +
            "\"stdout\":\"${com.zachery.omnidevient.probe.ProbeSink.esc(idResult.stdout.trim())}\"," +
            "\"stderr\":\"${com.zachery.omnidevient.probe.ProbeSink.esc(idResult.stderr.trim())}\"}," +
            "\"settingsExec\":{\"ok\":${settingsResult.ok},\"exit\":${settingsResult.exitCode}," +
            "\"stdout\":\"${com.zachery.omnidevient.probe.ProbeSink.esc(settingsResult.stdout.trim())}\"}" +
            "}"
        com.zachery.omnidevient.probe.ProbeSink.write(context, "e2", json)
        if (attachedNow) {
            OrganState.broker = "own broker live — server pid $serverPid, uid $uid (shell); differential commands executed"
            OrganState.changed()
        }
        Log.i(TAG, "E2 probe: $json")
        return json
    }

    // ---- Day 3 (H1): shell-owned hands display ops ----

    /** Create the shell display. Returns (displayId, message). */
    fun displayCreate(w: Int, h: Int, dpi: Int): Pair<Int, String> {
        val b = binder ?: return Pair(-1, "no broker binder")
        if (!isGranted() && !attach()) return Pair(-1, "not attached/granted")
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            data.writeInt(w); data.writeInt(h); data.writeInt(dpi)
            if (!b.transact(BrokerContract.CODE_DISPLAY_CREATE, data, reply, 0)) {
                Pair(-1, "transact failed")
            } else {
                Pair(reply.readInt(), reply.readString() ?: "")
            }
        } catch (e: Exception) {
            Pair(-1, "display create error: ${e.javaClass.simpleName}")
        } finally { data.recycle(); reply.recycle() }
    }

    /** Live frame statistics JSON from the server's pump. */
    fun displayStats(): String {
        val b = binder ?: return "{\"error\":\"no broker binder\"}"
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            if (!b.transact(BrokerContract.CODE_DISPLAY_STATS, data, reply, 0)) {
                "{\"error\":\"transact failed\"}"
            } else {
                reply.readString() ?: "{\"error\":\"empty reply\"}"
            }
        } catch (e: Exception) {
            "{\"error\":\"${e.javaClass.simpleName}\"}"
        } finally { data.recycle(); reply.recycle() }
    }

    /** Ask the server to write its latest frame as a PNG. */
    fun displaySnapshot(path: String): Pair<Int, String> {
        val b = binder ?: return Pair(-1, "no broker binder")
        if (!isGranted() && !attach()) return Pair(-1, "not attached/granted")
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            data.writeString(path)
            if (!b.transact(BrokerContract.CODE_DISPLAY_SNAPSHOT, data, reply, 0)) {
                Pair(-1, "transact failed")
            } else {
                Pair(reply.readInt(), reply.readString() ?: "")
            }
        } catch (e: Exception) {
            Pair(-1, "snapshot error: ${e.javaClass.simpleName}")
        } finally { data.recycle(); reply.recycle() }
    }

    fun displayRelease() {
        val b = binder ?: return
        val data = Parcel.obtain(); val reply = Parcel.obtain()
        try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            b.transact(BrokerContract.CODE_DISPLAY_RELEASE, data, reply, 0)
        } catch (e: Exception) { } finally { data.recycle(); reply.recycle() }
    }

    fun exec(command: String): ExecResult {
        val b = binder ?: return ExecResult(false, -1, "", "no broker binder")
        if (!isGranted() && !attach()) {
            return ExecResult(false, BrokerContract.DENIED_EXIT, "", "not attached/granted")
        }
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(BrokerContract.DESCRIPTOR)
            data.writeString(command)
            if (!b.transact(BrokerContract.CODE_EXEC, data, reply, 0)) {
                return ExecResult(false, -1, "", "transact failed")
            }
            val exit = reply.readInt()
            val out = reply.readString() ?: ""
            val err = reply.readString() ?: ""
            ExecResult(exit == 0, exit, out, err)
        } catch (e: Exception) {
            ExecResult(false, -1, "", "exec transact error: ${e.javaClass.simpleName}")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }
}
