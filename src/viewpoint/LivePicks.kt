package com.zachery.omnidevient.viewpoint

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.ActivityManager
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.view.inputmethod.InputMethodManager
import com.zachery.omnidevient.devtools.DevTools
import com.zachery.omnidevient.forge.Forge
import com.zachery.omnidevient.system.SystemManager
import java.io.File

/**
 * LIVE collectors for the viewpoint dropdowns (2026-12-16).
 * Every list is read from the phone at open/refresh time using
 * house mechanisms already proven in DevTools / Forge /
 * SystemManager / RoleBoard — fresh code, same doors.
 * Nothing here writes; writes go through Forge/SystemManager
 * with readback, from ViewpointView's stage->apply flow.
 */
object LivePicks {

    fun load(context: Context, category: String): List<ViewpointCore.PickItem> = try {
        when (category) {
            ViewpointCore.CATEGORIES[0] -> apps(context)
            ViewpointCore.CATEGORIES[1] -> permissions(context)
            ViewpointCore.CATEGORIES[2] -> settings(context)
            ViewpointCore.CATEGORIES[3] -> roles(context)
            ViewpointCore.CATEGORIES[4] -> accessibility(context)
            ViewpointCore.CATEGORIES[5] -> overlaysAndListeners(context)
            ViewpointCore.CATEGORIES[6] -> imes(context)
            ViewpointCore.CATEGORIES[7] -> installers(context)
            ViewpointCore.CATEGORIES[8] -> processes(context)
            ViewpointCore.CATEGORIES[9] -> files(context)
            ViewpointCore.CATEGORIES[10] -> appOps()
            else -> emptyList()
        }
    } catch (e: Exception) {
        listOf(ViewpointCore.PickItem(
            "ERROR", "Collector failed", e.message ?: e.javaClass.simpleName,
            "unreadable", "none", "nothing — fix the read first"))
    }

    private fun apps(context: Context): List<ViewpointCore.PickItem> =
        DevTools.listPackages(context).map { s ->
            ViewpointCore.PickItem(
                id = s.pkg, label = s.label,
                detail = "installed package" + if (s.system) " (system)" else " (user)",
                current = "version ${s.versionName} · enabled=${s.enabled}",
                rung = "shell (uid 2000) for stop/freeze; Device Owner for suspend",
                applyHint = "open its detail in Forge per-app toolkit / DevTools inspect; no silent change")
        }.sortedBy { it.label.lowercase() }

    private fun permissions(context: Context): List<ViewpointCore.PickItem> {
        val pm = context.packageManager
        val seen = LinkedHashMap<String, Int>()
        for (pi in pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            for (p in pi.requestedPermissions ?: emptyArray()) seen[p] = (seen[p] ?: 0) + 1
        }
        return seen.entries.sortedBy { it.key }.map { (perm, count) ->
            val info = try { pm.getPermissionInfo(perm, 0) } catch (e: Exception) { null }
            ViewpointCore.PickItem(
                id = perm, label = perm.substringAfterLast('.'),
                detail = "permission declared by $count installed packages" +
                    (info?.let { " · protection=${it.protectionLevel}" } ?: ""),
                current = "requested by $count packages",
                rung = "shell (uid 2000) pm grant/revoke for runtime permissions",
                applyHint = "grant/revoke per-app from Forge per-app toolkit with the app picked first")
        }
    }

    private fun settings(context: Context): List<ViewpointCore.PickItem> {
        val rows = Forge.EDIT_ROWS.map { row ->
            ViewpointCore.PickItem(
                id = "${row.namespace}/${row.key}", label = row.label,
                detail = "Forge editable setting · ${row.hint}",
                current = SystemManager.getSetting(row.namespace, row.key),
                rung = "shell (uid 2000) settings put, validated by Forge",
                applyHint = "write the staged value, then re-read the key and show readback here")
        }
        val extra = listOf(
            "secure" to Settings.Secure.DEFAULT_INPUT_METHOD,
            "secure" to "assistant",
            "secure" to "voice_interaction_service",
            "secure" to Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            "secure" to "enabled_notification_listeners",
            "global" to "private_dns_mode",
            "global" to "private_dns_specifier",
            "system" to Settings.System.SCREEN_OFF_TIMEOUT,
            "system" to Settings.System.FONT_SCALE
        ).map { (ns, key) ->
            val v = try {
                when (ns) {
                    "secure" -> Settings.Secure.getString(context.contentResolver, key)
                    "global" -> Settings.Global.getString(context.contentResolver, key)
                    else -> Settings.System.getString(context.contentResolver, key)
                }
            } catch (e: Exception) { null }
            ViewpointCore.PickItem(
                id = "$ns/$key", label = key,
                detail = "live Settings.$ns key (read-only in viewpoint; role keys are Zachary's tap)",
                current = v ?: "(unset)",
                rung = "read here; change only through its owning surface",
                applyHint = "monitor only — no write from this pane for role/IME/a11y keys")
        }
        return rows + extra
    }

    private fun roles(context: Context): List<ViewpointCore.PickItem> {
        val rm = context.getSystemService(RoleManager::class.java)
        val names = listOf(
            RoleManager.ROLE_HOME, RoleManager.ROLE_ASSISTANT, RoleManager.ROLE_BROWSER,
            RoleManager.ROLE_SMS, RoleManager.ROLE_DIALER, RoleManager.ROLE_CALL_SCREENING,
            RoleManager.ROLE_EMERGENCY
        )
        return names.map { role ->
            // Public API has no getRoleHolders; read holders the
            // house way (RoleBoard): resolveActivity + Settings.Secure.
            val holders: List<String> = when (role) {
                RoleManager.ROLE_HOME -> listOfNotNull(
                    context.packageManager.resolveActivity(
                        Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), 0
                    )?.activityInfo?.packageName)
                RoleManager.ROLE_ASSISTANT -> listOfNotNull(
                    Settings.Secure.getString(context.contentResolver, "assistant"))
                RoleManager.ROLE_BROWSER -> listOfNotNull(
                    context.packageManager.resolveActivity(
                        Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://example.com")), 0
                    )?.activityInfo?.packageName)
                RoleManager.ROLE_SMS -> listOfNotNull(
                    android.provider.Telephony.Sms.getDefaultSmsPackage(context))
                RoleManager.ROLE_DIALER -> listOfNotNull(
                    context.packageManager.resolveActivity(
                        Intent(Intent.ACTION_DIAL), 0)?.activityInfo?.packageName)
                else -> emptyList()
            }
            ViewpointCore.PickItem(
                id = role, label = role.substringAfterLast('.'),
                detail = "Android role — holder read live from RoleManager",
                current = if (holders.isEmpty()) "(no holder)" else holders.joinToString(", "),
                rung = "Zachary's tap (HOME/crown floor); shell flip only on his explicit order",
                applyHint = "monitor only here — changing a holder is a separate explicit order")
        }
    }

    private fun accessibility(context: Context): List<ViewpointCore.PickItem> {
        val am = context.getSystemService(AccessibilityManager::class.java)
        val enabled = am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            ?: emptyList()
        val enabledIds = enabled.map { it.id }.toSet()
        val installed = am?.installedAccessibilityServiceList ?: emptyList()
        return installed.map { info ->
            val id = info.id
            ViewpointCore.PickItem(
                id = id, label = info.resolveInfo.serviceInfo.packageName,
                detail = "accessibility service · capabilities=${info.capabilities}",
                current = if (id in enabledIds) "ENABLED" else "installed, not enabled",
                rung = "Zachary's tap in Settings, or shell settings put on his explicit order",
                applyHint = "monitor only here — enabling a11y is a consent surface")
        }.sortedBy { it.current }
    }

    private fun overlaysAndListeners(context: Context): List<ViewpointCore.PickItem> {
        val audit = DevTools.audit(context)
        val overlays = audit.overlayHolders.map { pkg ->
            ViewpointCore.PickItem(pkg, pkg, "holds SYSTEM_ALERT_WINDOW (draw over other apps)",
                "overlay allowed", "shell appops set on explicit order",
                "monitor here; revoke from Forge/AppOps with readback")
        }
        val listeners = audit.notificationListeners.map { comp ->
            ViewpointCore.PickItem(comp, comp.substringBefore('/'),
                "enabled notification listener component", "ENABLED",
                "Zachary's tap in Settings", "monitor only here")
        }
        return overlays + listeners
    }

    private fun imes(context: Context): List<ViewpointCore.PickItem> {
        val imm = context.getSystemService(InputMethodManager::class.java)
        val current = Settings.Secure.getString(
            context.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) ?: ""
        return (imm?.inputMethodList ?: emptyList()).map { imi ->
            ViewpointCore.PickItem(
                id = imi.id, label = imi.loadLabel(context.packageManager).toString(),
                detail = "input method (keyboard) · package ${imi.packageName}",
                current = if (imi.id == current) "CURRENT keyboard" else "installed, not current",
                rung = "Zachary's tap in keyboard picker",
                applyHint = "monitor only here — switching keyboard is his tap")
        }
    }

    private fun installers(context: Context): List<ViewpointCore.PickItem> {
        val pm = context.packageManager
        val counts = LinkedHashMap<String, Int>()
        for (s in DevTools.listPackages(context)) {
            val inst = try {
                pm.getInstallSourceInfo(s.pkg).installingPackageName
            } catch (e: Exception) { null } ?: "(none recorded)"
            counts[inst] = (counts[inst] ?: 0) + 1
        }
        return counts.entries.sortedByDescending { it.value }.map { (inst, n) ->
            ViewpointCore.PickItem(inst, inst,
                "installer of record for $n packages (silent-update authority lives here)",
                "$n installs", "monitor; quarantine terms per store",
                "monitor only — installer authority is never absorbed with crown authority")
        }
    }

    private fun processes(context: Context): List<ViewpointCore.PickItem> {
        val am = context.getSystemService(ActivityManager::class.java)
        return (am?.runningAppProcesses ?: emptyList()).map { p ->
            ViewpointCore.PickItem(
                id = p.processName, label = p.processName.substringAfterLast('.'),
                detail = "running process · pid ${p.pid} · importance ${p.importance}",
                current = "running, uid ${p.uid}",
                rung = "shell am force-stop on explicit order",
                applyHint = "monitor here; force-stop from Forge per-app toolkit")
        }.sortedBy { it.id }
    }

    private fun files(context: Context): List<ViewpointCore.PickItem> {
        val out = mutableListOf<ViewpointCore.PickItem>()
        val dirs = listOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS),
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        )
        for (dir in dirs) {
            val kids = try { dir?.listFiles() } catch (e: Exception) { null } ?: continue
            for (f in kids.sortedByDescending { it.lastModified() }.take(120)) {
                out.add(ViewpointCore.PickItem(
                    id = f.absolutePath, label = f.name,
                    detail = if (f.isDirectory) "folder in ${dir.name}" else "file in ${dir.name}",
                    current = "${f.length()} bytes",
                    rung = "app storage / SAF for other apps' files",
                    applyHint = "pick fills path inputs (e.g. APK install) — no delete from this pane"))
            }
        }
        if (out.isEmpty()) {
            // Scoped-storage fallback: MediaStore downloads, newest first.
            try {
                val uri = MediaStore.Downloads.EXTERNAL_CONTENT_URI
                context.contentResolver.query(
                    uri, arrayOf(MediaStore.Downloads.DISPLAY_NAME, MediaStore.Downloads.SIZE),
                    null, null, MediaStore.Downloads.DATE_MODIFIED + " DESC"
                )?.use { c ->
                    var n = 0
                    while (c.moveToNext() && n < 120) {
                        out.add(ViewpointCore.PickItem(
                            c.getString(0) ?: "?", c.getString(0) ?: "?",
                            "MediaStore download", "${c.getLong(1)} bytes",
                            "SAF/MediaStore", "pick fills path inputs"))
                        n++
                    }
                }
            } catch (e: Exception) { }
        }
        return out
    }

    private fun appOps(): List<ViewpointCore.PickItem> = listOf(
        "SYSTEM_ALERT_WINDOW", "WRITE_SETTINGS", "REQUEST_INSTALL_PACKAGES",
        "MANAGE_EXTERNAL_STORAGE", "SCHEDULE_EXACT_ALARM", "USE_FULL_SCREEN_INTENT",
        "ACCESS_NOTIFICATION_POLICY", "BIND_ACCESSIBILITY_SERVICE", "CAMERA",
        "RECORD_AUDIO", "READ_EXTERNAL_STORAGE", "WAKE_LOCK", "POST_NOTIFICATION",
        "GET_USAGE_STATS", "MANAGE_MEDIA", "PICTURE_IN_PICTURE"
    ).map { op ->
        ViewpointCore.PickItem(op, op, "AppOp — per-app mode read/set from Forge per-app toolkit",
            "pick an app in Forge to read its mode", "shell appops set on explicit order",
            "fills the Forge AppOp input; mode change shows readback there")
    }

    /** Package names for AutoComplete wiring of free-text package inputs. */
    fun packageNames(context: Context): List<String> =
        DevTools.listPackages(context).map { it.pkg }.sorted()

    fun permissionNames(context: Context): List<String> =
        permissions(context).map { it.id }

    fun apkPaths(context: Context): List<String> =
        files(context).map { it.id }.filter { it.endsWith(".apk", ignoreCase = true) }

    fun intentActions(): List<String> = listOf(
        Intent.ACTION_MAIN, Intent.ACTION_VIEW, Intent.ACTION_SEND, Intent.ACTION_DIAL,
        "android.settings.SETTINGS", "android.settings.APPLICATION_DETAILS_SETTINGS",
        "android.settings.ACCESSIBILITY_SETTINGS", "android.settings.INPUT_METHOD_SETTINGS",
        "android.settings.NOTIFICATION_LISTENER_SETTINGS", "android.settings.MANAGE_OVERLAY_PERMISSION",
        "android.settings.WIFI_SETTINGS", "android.settings.BLUETOOTH_SETTINGS",
        "android.settings.DISPLAY_SETTINGS", "android.settings.BATTERY_SAVER_SETTINGS"
    )
}
