package com.zachery.omnidevient.crown.client

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.IBinder
import android.os.Parcel

/**
 * LendingClient — copy-in client for Omni's crown lending proxy.
 * Drop this file into a client app (Nexus OS Home, Ziggster
 * Assist, …); it has no dependencies beyond the framework.
 *
 * Binding grants nothing: Omni authorizes every call against its
 * allowlist (empty by default). Zachary adds a client in Omni →
 * Hands → Crown, which pins this app's signing cert live. Until
 * then every call returns allowed=false with the reason — that is
 * the correct, expected answer, not an error to retry around.
 *
 * Ops (code = scope): 1 query, 2 hide, 3 suspend, 4 lock,
 * 5 camera, 6 uninstall-block. Wipe, password reset, uninstall,
 * and crown transfer are never lent, by design.
 */
class LendingClient(private val context: Context) {

    data class Reply(val allowed: Boolean, val detail: String, val result: String)

    private var binder: IBinder? = null
    private var onReady: ((Boolean) -> Unit)? = null

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            binder = service
            onReady?.invoke(service != null)
        }
        override fun onServiceDisconnected(name: ComponentName?) {
            binder = null
        }
    }

    fun bind(onReady: (Boolean) -> Unit) {
        this.onReady = onReady
        val intent = Intent(ACTION).setPackage(OMNI_PACKAGE)
        val ok = try {
            context.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            false
        }
        if (!ok) onReady(false)
    }

    fun unbind() {
        try { context.unbindService(connection) } catch (e: Exception) { }
        binder = null
    }

    /** One lent operation. Synchronous Binder call — background
     *  thread only. [flag] is the on/off for toggle ops. */
    fun call(opCode: Int, targetPkg: String? = null, flag: Boolean = false): Reply {
        val b = binder ?: return Reply(false, "not bound to Omni lending service", "")
        val data = Parcel.obtain()
        val reply = Parcel.obtain()
        return try {
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeString(targetPkg)
            data.writeInt(if (flag) 1 else 0)
            b.transact(opCode, data, reply, 0)
            reply.readException()
            Reply(reply.readInt() != 0, reply.readString() ?: "", reply.readString() ?: "")
        } catch (e: Exception) {
            Reply(false, "transact failed: ${e.javaClass.simpleName}: ${e.message}", "")
        } finally {
            data.recycle()
            reply.recycle()
        }
    }

    fun queryStatus(): Reply = call(1)
    fun setHidden(pkg: String, hidden: Boolean): Reply = call(2, pkg, hidden)
    fun setSuspended(pkg: String, suspended: Boolean): Reply = call(3, pkg, suspended)
    fun lockNow(): Reply = call(4)
    fun setCameraDisabled(disabled: Boolean): Reply = call(5, null, disabled)
    fun setUninstallBlocked(pkg: String, blocked: Boolean): Reply = call(6, pkg, blocked)

    companion object {
        const val OMNI_PACKAGE = "com.zachery.omnidevient"
        const val ACTION = "com.zachery.omnidevient.crown.LENDING"
        const val DESCRIPTOR = "com.zachery.omnidevient.crown.ILendingProxy"
    }
}
