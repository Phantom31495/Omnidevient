package com.zachery.omnidevient.crown

import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.Intent
import android.os.Binder
import android.os.IBinder
import android.os.Parcel
import android.util.Log
import com.zachery.omnidevient.core.EventOutbox
import org.json.JSONObject

/**
 * LendingService — the crown lending proxy (Q13). A bound service
 * any app may bind; binding grants nothing. Every transaction is
 * authorized fresh:
 *   1. caller identity from Binder.getCallingUid() — never from
 *      the payload (a client cannot claim to be another package);
 *   2. caller cert read live from the installed package;
 *   3. Lending.authorize() against the persisted allowlist
 *      (empty by default, re-read per call — revoke is instant);
 *   4. the op executes as Omni-the-owner, or not at all;
 *   5. allow AND deny both land in the ledger.
 *
 * Wire protocol (client library: client/LendingClient.kt):
 *   transact(op.code) with data = interface token,
 *   targetPkg:String?, flag:Int(0/1)
 *   reply = exception header, allowed:Int, detail:String,
 *   result:String
 */
class LendingService : Service() {

    companion object {
        const val TAG = "Omnidevient/Crown"
        const val ACTION = "com.zachery.omnidevient.crown.LENDING"
        const val DESCRIPTOR = "com.zachery.omnidevient.crown.ILendingProxy"
    }

    override fun onBind(intent: Intent?): IBinder = binder

    private val binder = object : Binder() {
        override fun onTransact(code: Int, data: Parcel, reply: Parcel?, flags: Int): Boolean {
            if (code == INTERFACE_TRANSACTION) {
                reply?.writeString(DESCRIPTOR)
                return true
            }
            val op = Lending.Op.byCode(code)
            // Identity BEFORE payload parsing: the UID is the truth.
            val uid = getCallingUid()
            val callerPkgs = try {
                packageManager.getPackagesForUid(uid)?.toList().orEmpty()
            } catch (e: Exception) {
                emptyList()
            }
            var targetPkg: String? = null
            var flag = false
            try {
                data.enforceInterface(DESCRIPTOR)
                targetPkg = data.readString()?.takeIf { it.isNotBlank() }
                flag = data.readInt() != 0
            } catch (e: Exception) {
                return answer(reply, false, "malformed request: ${e.javaClass.simpleName}", "", op, callerPkgs.firstOrNull(), targetPkg)
            }

            // A UID can host several packages (sharedUserId); the
            // call is authorized if ANY of them is allowlisted with
            // a matching live cert and the scope. Deny reason keeps
            // the first package's verdict for the ledger.
            val entries = LendingStore.entries(this@LendingService)
            var decision: Lending.Decision = Lending.Decision.Deny("caller package unresolved")
            var callerPkg: String? = callerPkgs.firstOrNull()
            for (pkg in callerPkgs) {
                val d = Lending.authorize(
                    entries, pkg, LendingStore.certSha256(this@LendingService, pkg), op, targetPkg
                )
                if (d is Lending.Decision.Allow) {
                    decision = d
                    callerPkg = pkg
                    break
                }
                if (pkg == callerPkgs.first()) decision = d
            }

            return when (decision) {
                is Lending.Decision.Deny ->
                    answer(reply, false, decision.reason, "", op, callerPkg, targetPkg)
                is Lending.Decision.Allow -> {
                    val (ok, detail, result) = execute(op!!, targetPkg, flag)
                    answer(reply, ok, detail, result, op, callerPkg, targetPkg)
                }
            }
        }
    }

    private fun answer(
        reply: Parcel?, allowed: Boolean, detail: String, result: String,
        op: Lending.Op?, callerPkg: String?, targetPkg: String?
    ): Boolean {
        LendingStore.appendLedger(
            this,
            Lending.ledgerLine(System.currentTimeMillis(), callerPkg ?: "?", op, targetPkg, allowed, detail)
        )
        Log.i(TAG, "lending ${op?.scope ?: "?"} caller=$callerPkg target=$targetPkg allowed=$allowed $detail")
        EventOutbox.record(this, "CROWN", JSONObject()
            .put("event", "lending")
            .put("op", op?.scope ?: "?")
            .put("caller", callerPkg ?: "?")
            .put("allowed", allowed))
        reply?.let {
            it.writeNoException()
            it.writeInt(if (allowed) 1 else 0)
            it.writeString(detail)
            it.writeString(result)
        }
        return true
    }

    /** Execute one authorized op as the owner. Returns
     *  (performed, detail, result). A platform refusal is reported
     *  as not-performed with the exception named — never success. */
    private fun execute(op: Lending.Op, targetPkg: String?, flag: Boolean): Triple<Boolean, String, String> {
        val dpm = getSystemService(DevicePolicyManager::class.java)
            ?: return Triple(false, "DevicePolicyManager unavailable", "")
        val admin = CrownTransferBack.ownAdmin(this)
        return try {
            when (op) {
                Lending.Op.QUERY_STATUS -> {
                    val owner = dpm.isDeviceOwnerApp(packageName)
                    val active = dpm.isAdminActive(admin)
                    Triple(true, "status answered", "deviceOwner=$owner adminActive=$active")
                }
                Lending.Op.SET_HIDDEN -> {
                    val t = targetPkg ?: return Triple(false, "target package required", "")
                    val r = dpm.setApplicationHidden(admin, t, flag)
                    Triple(r, "setApplicationHidden($t,$flag)=$r", r.toString())
                }
                Lending.Op.SET_SUSPENDED -> {
                    val t = targetPkg ?: return Triple(false, "target package required", "")
                    val failed = dpm.setPackagesSuspended(admin, arrayOf(t), flag)
                    val r = failed.isNullOrEmpty()
                    Triple(r, "setPackagesSuspended($t,$flag) failed=${failed?.joinToString() ?: ""}", r.toString())
                }
                Lending.Op.LOCK_NOW -> {
                    dpm.lockNow()
                    Triple(true, "lockNow issued", "locked")
                }
                Lending.Op.SET_CAMERA_DISABLED -> {
                    dpm.setCameraDisabled(admin, flag)
                    val now = dpm.getCameraDisabled(admin)
                    Triple(now == flag, "setCameraDisabled($flag) readback=$now", now.toString())
                }
                Lending.Op.SET_UNINSTALL_BLOCKED -> {
                    val t = targetPkg ?: return Triple(false, "target package required", "")
                    dpm.setUninstallBlocked(admin, t, flag)
                    val now = dpm.isUninstallBlocked(admin, t)
                    Triple(now == flag, "setUninstallBlocked($t,$flag) readback=$now", now.toString())
                }
            }
        } catch (e: Exception) {
            Triple(false, "platform refused: ${e.javaClass.simpleName}: ${e.message}", "")
        }
    }
}
