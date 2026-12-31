package com.zachery.omnidevient.shizuku

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import android.util.Log
import moe.shizuku.api.BinderContainer

/**
 * The deposit door for the Shizuku bridge organ (v2.10.0).
 *
 * Whichever single Shizuku-family server Zachary runs (Shizuku+
 * primary tonight; Shevery the staged successor — never both) finds
 * this provider by its authority `<package>.shizuku` and calls
 * `sendBinder` with its server binder. The manifest guards the
 * provider with INTERACT_ACROSS_USERS_FULL (held by shell, not by
 * normal apps — the guard tonight's deep-dive found missing on
 * Ziggster Assist's provider); this code adds the house check on top,
 * same as BrokerProvider: deposits are accepted only from uid 0
 * (root) or 2000 (shell), the only identities a Shizuku server holds.
 *
 * `getBinder` lets Omni's own other processes fetch the deposited
 * binder; it answers only our own uid.
 */
class ShizukuProvider : ContentProvider() {

    companion object {
        private const val TAG = "Omnidevient/ShizukuProvider"
        const val METHOD_SEND_BINDER = "sendBinder"
        const val METHOD_GET_BINDER = "getBinder"
        const val EXTRA_BINDER = "moe.shizuku.privileged.api.intent.extra.BINDER"
    }

    override fun onCreate(): Boolean = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        val out = Bundle()
        when (method) {
            METHOD_SEND_BINDER -> {
                val caller = Binder.getCallingUid()
                if (caller != 0 && caller != 2000) {
                    Log.w(TAG, "binder deposit refused from uid $caller")
                    out.putBoolean("accepted", false)
                    return out
                }
                if (extras == null) {
                    out.putBoolean("accepted", false)
                    return out
                }
                extras.classLoader = BinderContainer::class.java.classLoader
                @Suppress("DEPRECATION")
                val container = extras.getParcelable<BinderContainer>(EXTRA_BINDER)
                val binder = container?.binder
                if (binder == null) {
                    Log.w(TAG, "sendBinder carried no binder")
                    out.putBoolean("accepted", false)
                    return out
                }
                ShizukuBridge.onServerBinder(binder, context?.packageName ?: "com.zachery.omnidevient")
                Log.i(TAG, "shizuku binder deposited by uid $caller")
                out.putBoolean("accepted", true)
            }
            METHOD_GET_BINDER -> {
                if (Binder.getCallingUid() != Process.myUid()) {
                    Log.w(TAG, "getBinder refused for foreign uid ${Binder.getCallingUid()}")
                    return null
                }
                val binder = ShizukuBridge.rawBinder()
                if (binder == null || !binder.pingBinder()) return null
                out.putParcelable(EXTRA_BINDER, BinderContainer(binder))
            }
            else -> return null
        }
        return out
    }

    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, s: String?, a: Array<out String>?): Int = 0
}
