package com.zachery.omnidevient.devtools

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * DEVTOOLS — the in-app audit organ (v2.10.0, Zachary's order
 * 2026-12-15): the 2026-12-15 phone audit (aapt2 over SSH) as a
 * native Forge surface. Three tools over live PackageManager
 * reads — nothing cached, nothing claimed without the read:
 *
 *  (a) Package inspector: every installed package (QUERY_ALL_
 *      PACKAGES already declared), per-package version / size /
 *      targetSdk / permissions / installer / signing-cert
 *      fingerprint / dangerous flags / exported-component count.
 *  (b) Permission auditor: dangerous grants across apps, plus the
 *      accessibility / device-admin / overlay / notification-
 *      listener / install-packages holders — the grant decisions.
 *  (c) Intent playground: build + preview (resolve) + fire
 *      intents, guarded — another app's exported component needs
 *      a second tap; a non-exported one is refused with the reason.
 *
 * Pure logic lives in DevToolsCore (headless-tested). Read-only
 * except the playground's explicit fire. No consent surfaces are
 * touched: usage-stats sizes and grant changes stay his taps.
 */
object DevTools {

    const val SELF = "com.zachery.omnidevient"

    // ---------- (a) package inspector ----------

    data class PkgSummary(
        val pkg: String,
        val label: String,
        val versionName: String,
        val versionCode: Long,
        val targetSdk: Int,
        val system: Boolean,
        val enabled: Boolean,
        val sizeBytes: Long,
        val dangerousGranted: Int,
        val specialRequested: List<String>
    )

    data class PkgDetail(
        val summary: PkgSummary,
        val minSdk: Int,
        val uid: Int,
        val installer: String?,
        val firstInstall: Long,
        val lastUpdate: Long,
        val apkPath: String,
        val splitCount: Int,
        val debuggable: Boolean,
        val certFingerprints: List<String>,
        val permissions: List<Triple<String, Boolean, DevToolsCore.PermClass>>,
        val permSummary: DevToolsCore.PermSummary,
        val exportedActivities: Int, val totalActivities: Int,
        val exportedServices: Int, val totalServices: Int,
        val exportedReceivers: Int, val totalReceivers: Int,
        val exportedProviders: Int, val totalProviders: Int
    ) {
        val exportedTotal: Int get() =
            exportedActivities + exportedServices + exportedReceivers + exportedProviders
        val componentTotal: Int get() =
            totalActivities + totalServices + totalReceivers + totalProviders
        val flags: List<String> get() = DevToolsCore.riskFlags(
            summary.targetSdk, permSummary.dangerousGranted, exportedTotal,
            componentTotal, installer, summary.system, debuggable)
    }

    private fun apkSize(ai: ApplicationInfo): Long {
        var total = 0L
        try { ai.sourceDir?.let { total += File(it).length() } } catch (e: Exception) { }
        try {
            for (split in ai.splitSourceDirs ?: emptyArray()) total += File(split).length()
        } catch (e: Exception) { }
        return total
    }

    private fun summarize(context: Context, pi: PackageInfo): PkgSummary? {
        val ai = pi.applicationInfo ?: return null
        val pm = context.packageManager
        val requested = (pi.requestedPermissions ?: emptyArray()).toList()
        val granted = requested.filter {
            pm.checkPermission(it, pi.packageName) == PackageManager.PERMISSION_GRANTED
        }.toSet()
        val ps = DevToolsCore.summarizePermissions(requested, granted)
        return PkgSummary(
            pkg = pi.packageName,
            label = try { pm.getApplicationLabel(ai).toString() } catch (e: Exception) { pi.packageName },
            versionName = pi.versionName ?: "",
            versionCode = pi.longVersionCode,
            targetSdk = ai.targetSdkVersion,
            system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0,
            enabled = ai.enabled,
            sizeBytes = apkSize(ai),
            dangerousGranted = ps.dangerousGranted,
            specialRequested = ps.specialRequested
        )
    }

    /** Every installed package, live. Background-thread work (749 pkgs). */
    fun listPackages(context: Context): List<PkgSummary> {
        val pm = context.packageManager
        val all = try {
            @Suppress("DEPRECATION")
            pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
        } catch (e: Exception) { emptyList() }
        return all.mapNotNull { try { summarize(context, it) } catch (e: Exception) { null } }
            .sortedBy { it.label.lowercase() }
    }

    fun filterPackages(
        all: List<PkgSummary>, query: String, bucket: String
    ): List<PkgSummary> {
        val q = query.trim().lowercase()
        return all.filter { p ->
            val bucketOk = when (bucket) {
                "user" -> !p.system
                "system" -> p.system
                "dangerous" -> p.dangerousGranted > 0
                "special" -> p.specialRequested.isNotEmpty()
                "sideloaded" -> !p.system // installer checked on inspect; bucket = user apps
                else -> true
            }
            bucketOk && (q.isEmpty() || p.label.lowercase().contains(q) || p.pkg.lowercase().contains(q))
        }
    }

    private fun installerOf(context: Context, pkg: String): String? {
        val pm = context.packageManager
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                pm.getInstallSourceInfo(pkg).installingPackageName
            } else {
                @Suppress("DEPRECATION")
                pm.getInstallerPackageName(pkg)
            }
        } catch (e: Exception) { null }
    }

    private fun certFingerprints(context: Context, pkg: String): List<String> {
        val pm = context.packageManager
        return try {
            @Suppress("DEPRECATION")
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P)
                PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
            val info = pm.getPackageInfo(pkg, flags)
            val certs: List<ByteArray> =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.signingInfo?.apkContentsSigners?.map { it.toByteArray() } ?: emptyList()
                } else {
                    @Suppress("DEPRECATION")
                    info.signatures?.map { it.toByteArray() } ?: emptyList()
                }
            certs.map { DevToolsCore.sha256Hex(it) }.distinct()
        } catch (e: Exception) { emptyList() }
    }

    fun inspect(context: Context, pkg: String): PkgDetail? {
        val pm = context.packageManager
        val flags = PackageManager.GET_PERMISSIONS or PackageManager.GET_ACTIVITIES or
            PackageManager.GET_SERVICES or PackageManager.GET_RECEIVERS or
            PackageManager.GET_PROVIDERS
        val pi = try {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, flags)
        } catch (e: Exception) { return null }
        val ai = pi.applicationInfo ?: return null
        val summary = summarize(context, pi) ?: return null
        val requested = (pi.requestedPermissions ?: emptyArray()).toList().distinct()
        val perms = requested.map { perm ->
            Triple(perm,
                pm.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED,
                DevToolsCore.classify(perm))
        }.sortedWith(compareBy({ it.third.ordinal }, { it.first }))
        val granted = perms.filter { it.second }.map { it.first }.toSet()
        fun <T> countExported(items: Array<T>?, exported: (T) -> Boolean): Pair<Int, Int> {
            val list = items?.toList() ?: emptyList()
            return list.count { exported(it) } to list.size
        }
        val (ea, ta) = countExported(pi.activities) { it.exported }
        val (es, ts) = countExported(pi.services) { it.exported }
        val (er, tr) = countExported(pi.receivers) { it.exported }
        val (ep, tp) = countExported(pi.providers) { it.exported }
        return PkgDetail(
            summary = summary,
            minSdk = ai.minSdkVersion,
            uid = ai.uid,
            installer = installerOf(context, pkg),
            firstInstall = pi.firstInstallTime,
            lastUpdate = pi.lastUpdateTime,
            apkPath = ai.sourceDir ?: "",
            splitCount = ai.splitSourceDirs?.size ?: 0,
            debuggable = (ai.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0,
            certFingerprints = certFingerprints(context, pkg),
            permissions = perms,
            permSummary = DevToolsCore.summarizePermissions(requested, granted),
            exportedActivities = ea, totalActivities = ta,
            exportedServices = es, totalServices = ts,
            exportedReceivers = er, totalReceivers = tr,
            exportedProviders = ep, totalProviders = tp
        )
    }

    fun inspectText(context: Context, pkg: String): String {
        val d = inspect(context, pkg) ?: return "not found: $pkg (PackageManager has no such package)"
        val s = d.summary
        val sb = StringBuilder()
        sb.append("${s.label} — ${s.pkg}\n")
        sb.append("version ${s.versionName} (${s.versionCode}) · targetSdk ${s.targetSdk} · minSdk ${d.minSdk}\n")
        sb.append("size ${DevToolsCore.formatBytes(s.sizeBytes)} (base APK${if (d.splitCount > 0) " + ${d.splitCount} splits" else ""}; data/cache not counted)\n")
        sb.append("${if (s.system) "system app" else "user app"} · ${if (s.enabled) "enabled" else "DISABLED"} · uid ${d.uid}\n")
        sb.append("installer: ${d.installer ?: "none recorded (sideloaded or installer removed)"}\n")
        sb.append("exported components: ${d.exportedTotal} of ${d.componentTotal} " +
            "(activities ${d.exportedActivities}/${d.totalActivities}, services ${d.exportedServices}/${d.totalServices}, " +
            "receivers ${d.exportedReceivers}/${d.totalReceivers}, providers ${d.exportedProviders}/${d.totalProviders})\n")
        sb.append("permissions: ${d.permSummary.granted} granted of ${d.permSummary.requested} requested; " +
            "dangerous granted ${d.permSummary.dangerousGranted} of ${d.permSummary.dangerousRequested}\n")
        if (d.permSummary.dangerousGrantedNames.isNotEmpty())
            sb.append("dangerous granted: ${d.permSummary.dangerousGrantedNames.joinToString(", ")}\n")
        if (d.permSummary.specialRequested.isNotEmpty())
            sb.append("special-access requested: ${d.permSummary.specialRequested.joinToString(", ")}\n")
        if (d.certFingerprints.isEmpty()) sb.append("signing cert: unreadable\n")
        else for (fp in d.certFingerprints)
            sb.append("signing cert SHA-256: ${DevToolsCore.formatFingerprint(fp)}\n")
        if (d.flags.isNotEmpty()) sb.append("flags: ${d.flags.joinToString("; ")}\n")
        sb.append("apk: ${d.apkPath}")
        return sb.toString()
    }

    fun listText(context: Context, query: String, bucket: String, limit: Int = 60): String {
        val all = listPackages(context)
        val shown = filterPackages(all, query, bucket)
        val sb = StringBuilder(
            "${shown.size} of ${all.size} packages" +
                (if (bucket != "all") " in bucket '$bucket'" else "") +
                (if (query.isNotBlank()) " matching '$query'" else "") + "\n")
        for (p in shown.take(limit)) {
            sb.append("${p.label} — ${p.pkg} · v${p.versionName} · ${DevToolsCore.formatBytes(p.sizeBytes)}" +
                " · sdk${p.targetSdk}" +
                (if (p.dangerousGranted > 0) " · ${p.dangerousGranted} dangerous granted" else "") +
                (if (p.system) " · system" else "") +
                (if (!p.enabled) " · DISABLED" else "") + "\n")
        }
        if (shown.size > limit) sb.append("… and ${shown.size - limit} more (narrow the search)\n")
        return sb.toString().trim()
    }

    // ---------- (b) permission auditor + holders ----------

    data class Audit(
        val totalPackages: Int,
        val userPackages: Int,
        val withDangerousGranted: Int,
        val topDangerous: List<PkgSummary>,
        val specialHolders: Map<String, List<String>>,
        val accessibilityEnabled: List<String>,
        val deviceAdmins: List<String>,
        val overlayHolders: List<String>,
        val installHolders: List<String>,
        val notificationListeners: List<String>
    )

    private fun appOpHolders(context: Context, op: String, summaries: List<PkgSummary>): List<String> {
        val appOps = context.getSystemService(AppOpsManager::class.java) ?: return emptyList()
        val pm = context.packageManager
        val out = mutableListOf<String>()
        for (p in summaries) {
            try {
                val uid = pm.getApplicationInfo(p.pkg, 0).uid
                @Suppress("DEPRECATION")
                val mode = appOps.checkOpNoThrow(op, uid, p.pkg)
                if (mode == AppOpsManager.MODE_ALLOWED) out.add(p.pkg)
            } catch (e: Exception) { /* unreadable package: skipped, count stays honest */ }
        }
        return out.sorted()
    }

    fun audit(context: Context): Audit {
        val all = listPackages(context)
        val user = all.filter { !it.system }
        val special = mutableMapOf<String, MutableList<String>>()
        for (p in all) for (name in p.specialRequested)
            special.getOrPut(name) { mutableListOf() }.add(p.pkg)

        val a11ySetting = try {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        } catch (e: Exception) { null }
        val a11yFromSetting = DevToolsCore.parseEnabledComponents(a11ySetting)
        val a11yLive = try {
            val am = context.getSystemService(AccessibilityManager::class.java)
            am?.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                ?.map { "${it.resolveInfo.serviceInfo.packageName}/${it.resolveInfo.serviceInfo.name}" }
                ?: emptyList()
        } catch (e: Exception) { emptyList() }
        val accessibility = (a11yFromSetting + a11yLive).distinct().sorted()

        val admins = try {
            val dpm = context.getSystemService(DevicePolicyManager::class.java)
            dpm?.activeAdmins?.map { it.flattenToShortString() }?.sorted() ?: emptyList()
        } catch (e: Exception) { emptyList() }

        val listenersSetting = try {
            Settings.Secure.getString(context.contentResolver, "enabled_notification_listeners")
        } catch (e: Exception) { null }
        val listeners = DevToolsCore.parseEnabledComponents(listenersSetting).sorted()

        return Audit(
            totalPackages = all.size,
            userPackages = user.size,
            withDangerousGranted = all.count { it.dangerousGranted > 0 },
            topDangerous = all.filter { it.dangerousGranted > 0 }
                .sortedByDescending { it.dangerousGranted }.take(25),
            specialHolders = special.mapValues { it.value.sorted() },
            accessibilityEnabled = accessibility,
            deviceAdmins = admins,
            overlayHolders = appOpHolders(context, AppOpsManager.OPSTR_SYSTEM_ALERT_WINDOW, user),
            // No public OPSTR_ constant for this op; the string is the contract.
            installHolders = appOpHolders(context, "android:request_install_packages", user),
            notificationListeners = listeners
        )
    }

    fun auditText(context: Context): String {
        val a = audit(context)
        val sb = StringBuilder()
        sb.append("Permission audit — read live just now\n")
        sb.append("${a.totalPackages} packages (${a.userPackages} user apps); " +
            "${a.withDangerousGranted} hold at least one granted dangerous permission\n\n")
        sb.append("Most dangerous grants:\n")
        for (p in a.topDangerous)
            sb.append("  ${p.label} (${p.pkg}) — ${p.dangerousGranted} dangerous granted\n")
        sb.append("\nSpecial-access requested (declared, grant is a Settings decision):\n")
        for ((name, pkgs) in a.specialHolders.entries.sortedByDescending { it.value.size })
            sb.append("  $name — ${pkgs.size} apps\n")
        sb.append("\nHolders right now:\n")
        sb.append("accessibility services enabled (${a.accessibilityEnabled.size}):\n")
        for (c in a.accessibilityEnabled) sb.append("  $c\n")
        sb.append("device admins active (${a.deviceAdmins.size}):\n")
        for (c in a.deviceAdmins) sb.append("  $c\n")
        sb.append("overlay (draw over other apps) allowed (${a.overlayHolders.size}):\n")
        for (c in a.overlayHolders) sb.append("  $c\n")
        sb.append("install-packages allowed (${a.installHolders.size}):\n")
        for (c in a.installHolders) sb.append("  $c\n")
        sb.append("notification listeners enabled (${a.notificationListeners.size}):\n")
        for (c in a.notificationListeners) sb.append("  $c\n")
        return sb.toString().trim()
    }

    fun holdersText(context: Context): String {
        val a = audit(context)
        return buildString {
            append("Who holds the strong keys — read live just now\n")
            append("Accessibility (${a.accessibilityEnabled.size}): ${a.accessibilityEnabled.joinToString(", ").ifEmpty { "none" }}\n")
            append("Device admins (${a.deviceAdmins.size}): ${a.deviceAdmins.joinToString(", ").ifEmpty { "none" }}\n")
            append("Overlay (${a.overlayHolders.size}): ${a.overlayHolders.joinToString(", ").ifEmpty { "none" }}\n")
            append("Install packages (${a.installHolders.size}): ${a.installHolders.joinToString(", ").ifEmpty { "none" }}\n")
            append("Notification listeners (${a.notificationListeners.size}): ${a.notificationListeners.joinToString(", ").ifEmpty { "none" }}")
        }
    }

    // ---------- (c) intent playground ----------

    fun buildIntent(spec: DevToolsCore.IntentSpec): Intent {
        val intent = Intent()
        if (spec.action.isNotEmpty()) intent.action = spec.action
        if (spec.component.isNotEmpty()) {
            val pkg = spec.component.substringBefore("/")
            val cls = spec.component.substringAfter("/")
            intent.component = ComponentName(pkg, cls)
        }
        if (spec.data.isNotEmpty() && spec.type.isNotEmpty())
            intent.setDataAndType(Uri.parse(spec.data), spec.type)
        else if (spec.data.isNotEmpty()) intent.data = Uri.parse(spec.data)
        else if (spec.type.isNotEmpty()) intent.type = spec.type
        for (cat in spec.categories) intent.addCategory(cat)
        for ((k, v) in spec.extras) intent.putExtra(k, v)
        for ((k, v) in spec.intExtras) intent.putExtra(k, v)
        for ((k, v) in spec.longExtras) intent.putExtra(k, v)
        for ((k, v) in spec.boolExtras) intent.putExtra(k, v)
        return intent
    }

    /** Exported state of a component, whichever type it is; null = unreadable. */
    fun componentExported(context: Context, component: String): Boolean? {
        val pkg = component.substringBefore("/")
        val cls = component.substringAfter("/")
        val cn = ComponentName(pkg, cls)
        val pm = context.packageManager
        return try { pm.getActivityInfo(cn, 0).exported }
        catch (e: Exception) {
            try { pm.getReceiverInfo(cn, 0).exported }
            catch (e2: Exception) {
                try { pm.getServiceInfo(cn, 0).exported }
                catch (e3: Exception) {
                    try { pm.getProviderInfo(cn, 0).exported }
                    catch (e4: Exception) { null }
                }
            }
        }
    }

    fun resolvePreview(context: Context, spec: DevToolsCore.IntentSpec): String {
        val pm = context.packageManager
        val intent = buildIntent(spec)
        val sb = StringBuilder("Preview: ${spec.describe()}\n")
        if (spec.component.isNotEmpty()) {
            val exported = componentExported(context, spec.component)
            sb.append("component ${spec.component}: " +
                when (exported) {
                    true -> "exists, EXPORTED"
                    false -> "exists, not exported (fire will be refused)"
                    null -> "not found as activity/receiver/service/provider (fire will likely fail)"
                } + "\n")
        }
        try {
            @Suppress("DEPRECATION")
            val activities = pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            sb.append("activities that resolve (${activities.size}):\n")
            for (ri in activities.take(20))
                sb.append("  ${ri.activityInfo.packageName}/${ri.activityInfo.name}" +
                    (if (ri.activityInfo.exported) " [exported]" else " [not exported]") + "\n")
            if (activities.size > 20) sb.append("  … and ${activities.size - 20} more\n")
        } catch (e: Exception) {
            sb.append("activity resolve failed: ${e.message}\n")
        }
        if (spec.kind == "broadcast") {
            try {
                @Suppress("DEPRECATION")
                val receivers = pm.queryBroadcastReceivers(intent, PackageManager.MATCH_ALL)
                sb.append("broadcast receivers that resolve (${receivers.size}):\n")
                for (ri in receivers.take(20))
                    sb.append("  ${ri.activityInfo.packageName}/${ri.activityInfo.name}" +
                        (if (ri.activityInfo.exported) " [exported]" else " [not exported]") + "\n")
                if (receivers.size > 20) sb.append("  … and ${receivers.size - 20} more\n")
            } catch (e: Exception) {
                sb.append("receiver resolve failed: ${e.message}\n")
            }
        }
        val guard = DevToolsCore.guard(spec, SELF,
            if (spec.component.isEmpty()) null else componentExported(context, spec.component),
            confirmed = false)
        sb.append("guard: " + when (guard) {
            is DevToolsCore.Guard.Allow -> "may fire on one tap"
            is DevToolsCore.Guard.NeedsConfirm -> "needs a confirming second tap — ${guard.reason}"
            is DevToolsCore.Guard.Refuse -> "REFUSED — ${guard.reason}"
        })
        return sb.toString().trim()
    }

    /**
     * Fire, under the guard. Returns honest text: what was fired
     * and where it resolves — startActivity returning is not proof
     * the other app acted, and the text says so.
     */
    fun fire(context: Context, spec: DevToolsCore.IntentSpec, confirmed: Boolean): String {
        val exported = if (spec.component.isEmpty()) null
            else componentExported(context, spec.component)
        when (val guard = DevToolsCore.guard(spec, SELF, exported, confirmed)) {
            is DevToolsCore.Guard.Refuse -> return "REFUSED: ${guard.reason}"
            is DevToolsCore.Guard.NeedsConfirm -> return "CONFIRM: ${guard.reason}"
            is DevToolsCore.Guard.Allow -> { }
        }
        val intent = buildIntent(spec)
        return try {
            if (spec.kind == "broadcast") {
                context.sendBroadcast(intent)
                EventOutbox.record(context, "DEVTOOLS_FIRE",
                    JSONObject().put("kind", "broadcast").put("spec", spec.describe()))
                "broadcast sent: ${spec.describe()} (sent is not proof any receiver acted)"
            } else {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                EventOutbox.record(context, "DEVTOOLS_FIRE",
                    JSONObject().put("kind", "activity").put("spec", spec.describe()))
                "activity fired: ${spec.describe()} (the target screen opening is the readback)"
            }
        } catch (e: Exception) {
            "FAILED: ${e.javaClass.simpleName}: ${e.message}"
        }
    }

    /** Presets mirror the Sense intents library; tap fills the spec. */
    val PRESETS: List<Pair<String, String>> = listOf(
        "Android Settings" to "action=android.settings.SETTINGS",
        "Wi-Fi settings" to "action=android.settings.WIFI_SETTINGS",
        "Accessibility settings" to "action=android.settings.ACCESSIBILITY_SETTINGS",
        "Developer options" to "action=android.settings.APPLICATION_DEVELOPMENT_SETTINGS",
        "App info — Omnidevient" to
            "action=android.settings.APPLICATION_DETAILS_SETTINGS\ndata=package:com.zachery.omnidevient",
        "Dial (pre-filled, not called)" to "action=android.intent.action.DIAL\ndata=tel:5550100",
        "Web search" to "action=android.intent.action.WEB_SEARCH\nextra:query=weather Ohatchee Alabama",
        "Omni console (own component)" to
            "component=com.zachery.omnidevient/.console.ConsoleActivity"
    )

    // ---------- probe ----------

    /**
     * DEVTOOLS probe — honest on-device verdicts, read live:
     * package counts, a sample package (Omni itself) inspected,
     * audit tallies, holder reads, intent parse + resolve preview
     * (nothing fired), guard verdicts. Writes probe/devtools.json,
     * write-ahead per step, same law as Forge.runProbe.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun flush() {
            ProbeSink.write(context, "devtools", JSONObject()
                .put("organ", "DEVTOOLS").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail)); flush()
        }

        val all = try { listPackages(context) } catch (e: Exception) { emptyList() }
        step("packageCount", all.size > 50,
            "installed packages read live=${all.size} (user=${all.count { !it.system }}, system=${all.count { it.system }})")

        run {
            val d = inspect(context, SELF)
            step("sampleInspectSelf", d != null && d.certFingerprints.any { DevToolsCore.isSha256Hex(it) }
                && d.componentTotal > 0,
                if (d == null) "self-inspect returned null"
                else "self v${d.summary.versionName} (${d.summary.versionCode}) targetSdk=${d.summary.targetSdk} " +
                    "size=${DevToolsCore.formatBytes(d.summary.sizeBytes)} installer=${d.installer ?: "none"} " +
                    "exported=${d.exportedTotal}/${d.componentTotal} " +
                    "dangerousGranted=${d.permSummary.dangerousGranted}/${d.permSummary.dangerousRequested} " +
                    "cert=${d.certFingerprints.firstOrNull()?.let { DevToolsCore.shortFingerprint(it) } ?: "unreadable"}")
        }

        run {
            val a = try { audit(context) } catch (e: Exception) { null }
            step("permissionAudit", a != null && a.totalPackages == all.size,
                if (a == null) "audit threw"
                else "packages=${a.totalPackages} withDangerousGranted=${a.withDangerousGranted} " +
                    "top=${a.topDangerous.firstOrNull()?.let { "${it.pkg}:${it.dangerousGranted}" } ?: "none"} " +
                    "specialClasses=${a.specialHolders.size}")
            step("holdersRead", a != null,
                if (a == null) "holders unread (audit threw)"
                else "accessibility=${a.accessibilityEnabled.size} deviceAdmins=${a.deviceAdmins.size} " +
                    "overlay=${a.overlayHolders.size} install=${a.installHolders.size} " +
                    "listeners=${a.notificationListeners.size} (counts read live; zero is a valid verdict)")
        }

        run {
            val parsed = DevToolsCore.parseIntentSpec(
                "action=android.settings.SETTINGS\nextra:probe=devtools\nextra-int:n=3\nextra-bool:flag=true")
            val preview = parsed.spec?.let { resolvePreview(context, it) } ?: ""
            step("intentParseAndResolve", parsed.spec != null && preview.contains("activities that resolve"),
                "parse errors=${parsed.errors} preview head: ${preview.lineSequence().take(3).joinToString(" | ")}")
        }

        run {
            val other = DevToolsCore.parseIntentSpec("component=com.android.settings/.Settings").spec
            val unconfirmed = other?.let {
                DevToolsCore.guard(it, SELF, componentExported(context, it.component), confirmed = false)
            }
            val confirmed = other?.let {
                DevToolsCore.guard(it, SELF, componentExported(context, it.component), confirmed = true)
            }
            val own = DevToolsCore.parseIntentSpec("component=$SELF/.console.ConsoleActivity").spec
            val ownGuard = own?.let { DevToolsCore.guard(it, SELF, false, confirmed = false) }
            step("intentGuard",
                unconfirmed is DevToolsCore.Guard.NeedsConfirm &&
                    confirmed is DevToolsCore.Guard.Allow &&
                    ownGuard is DevToolsCore.Guard.Allow,
                "other-app exported unconfirmed=${unconfirmed?.javaClass?.simpleName} " +
                    "confirmed=${confirmed?.javaClass?.simpleName} own=${ownGuard?.javaClass?.simpleName} " +
                    "(nothing was fired by this probe)")
        }

        val out = JSONObject().put("organ", "DEVTOOLS").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "devtools", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "DEVTOOLS"))
        return json
    }
}
