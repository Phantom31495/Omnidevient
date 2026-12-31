package com.zachery.omnidevient.crown

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import java.io.File
import java.security.MessageDigest

/**
 * LendingStore — persistence + live identity reads for the lending
 * proxy. Allowlist and ledger live in files/crown/ beside the
 * transfer-back result, so the whole crown record is one folder.
 * The allowlist is re-read on EVERY request: revocation in the UI
 * is effective on the next Binder call, with no cache to flush.
 */
object LendingStore {

    private const val TAG = "Omnidevient/Crown"
    const val DIR = "crown"
    private const val ALLOWLIST_FILE = "lending-allowlist.txt"
    private const val LEDGER_FILE = "lending-ledger.txt"

    private fun dir(context: Context): File =
        File(context.applicationContext.filesDir, DIR).apply { mkdirs() }

    fun entries(context: Context): List<Lending.Entry> {
        val f = File(dir(context), ALLOWLIST_FILE)
        if (!f.exists()) return emptyList()
        return try {
            Lending.decodeAll(f.readText())
        } catch (e: Exception) {
            Log.w(TAG, "allowlist read FAILED: ${e.javaClass.simpleName}: ${e.message}")
            emptyList() // unreadable allowlist = empty = default-deny
        }
    }

    /** Add or replace a client. Caller (the Crown screen) captured
     *  the cert live; this only persists what Zachary approved. */
    fun put(context: Context, entry: Lending.Entry): Boolean {
        val next = entries(context).filter { it.pkg != entry.pkg } + entry
        return write(context, next)
    }

    fun revoke(context: Context, pkg: String): Boolean =
        write(context, entries(context).filter { it.pkg != pkg })

    private fun write(context: Context, entries: List<Lending.Entry>): Boolean {
        return try {
            File(dir(context), ALLOWLIST_FILE).writeText(Lending.encodeAll(entries))
            true
        } catch (e: Exception) {
            Log.w(TAG, "allowlist write FAILED: ${e.javaClass.simpleName}: ${e.message}")
            false
        }
    }

    fun appendLedger(context: Context, line: String) {
        try {
            File(dir(context), LEDGER_FILE).appendText(line + "\n")
        } catch (e: Exception) {
            Log.w(TAG, "ledger write FAILED: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    fun ledgerTail(context: Context, maxLines: Int = 40): List<String> {
        val f = File(dir(context), LEDGER_FILE)
        if (!f.exists()) return emptyList()
        return try {
            f.readLines().filter { it.isNotBlank() }.takeLast(maxLines)
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** SHA-256 (lowercase hex) of an installed package's first
     *  signing cert, read live. Null when unreadable/not installed. */
    fun certSha256(context: Context, pkg: String): String? {
        return try {
            val pm = context.packageManager
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = pm.getPackageInfo(pkg, flags)
            val certBytes: ByteArray? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners?.firstOrNull()?.toByteArray()
            } else {
                @Suppress("DEPRECATION")
                info.signatures?.firstOrNull()?.toByteArray()
            }
            certBytes?.let {
                MessageDigest.getInstance("SHA-256").digest(it)
                    .joinToString("") { b -> "%02x".format(b) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "cert read FAILED for $pkg: ${e.javaClass.simpleName}: ${e.message}")
            null
        }
    }

    fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: Exception) {
        false
    }
}
