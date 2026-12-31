package com.zachery.omnidevient.broker

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.Log

/**
 * The provider-binder channel (lane-e2 mechanism, step 3): the broker
 * server — a separate process running as shell — deposits its binder
 * INTO this manager app through the app's own exported provider.
 * Deposits are accepted only from uid 0 (root) or 2000 (shell): the
 * only identities a broker server may hold. The deposited binder is
 * kept by BrokerClient; its death clears the lane honestly.
 */
class BrokerProvider : ContentProvider() {

    companion object {
        private const val TAG = "Omnidevient/BrokerProvider"
        const val AUTHORITY = "com.zachery.omnidevient.broker"
        const val METHOD_DEPOSIT = "depositBinder"
        const val METHOD_STATE = "brokerState"
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        val out = Bundle()
        when (method) {
            METHOD_DEPOSIT -> {
                val caller = Binder.getCallingUid()
                if (caller != 0 && caller != 2000) {
                    Log.w(TAG, "deposit refused from uid $caller")
                    out.putBoolean("accepted", false)
                    return out
                }
                val binder = extras?.getBinder("binder")
                val pid = extras?.getInt("pid", -1) ?: -1
                if (binder == null) {
                    out.putBoolean("accepted", false)
                    return out
                }
                BrokerClient.onServerBinder(binder, pid)
                Log.i(TAG, "broker binder deposited by uid $caller, server pid $pid")
                out.putBoolean("accepted", true)
            }
            METHOD_STATE -> {
                out.putBoolean("alive", BrokerClient.isAlive())
                out.putInt("serverPid", BrokerClient.serverPid)
            }
        }
        return out
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}
