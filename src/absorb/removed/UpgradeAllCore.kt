package com.zachery.omnidevient.absorb.removed

/**
 * UPGRADEALL mechanism core (net.xzos.upgradeall, REMOVE/STUDY
 * 2026-12-23; undecided in ledger, task orders mechanism coded).
 * Mechanism from class inventory of pulled APK (546 classes: Hub/
 * HubManager, App/Updater/VersionMap, AppEntity/HubEntity/ExtraApp,
 * Downloader/TaskSnap, ApkInstaller root/shizuku/system, BackupManager/
 * WebDavConfig, MatchString/SearchUtils): track apps against update
 * hubs (GitHub/F-Droid/custom rules), version compare, download,
 * install via chosen rung, backup/restore config. Fresh house code,
 * mechanism only. Pure Kotlin, headless-tested.
 */
object UpgradeAllCore {

    // ---- Hubs ---------------------------------------------------------------------------------
    enum class HubKind { GITHUB_RELEASES, FDROID_REPO, CUSTOM_RULE, PLAY_STORE }
    data class Hub(val id: String, val name: String, val kind: HubKind,
                   val baseUrl: String, val enabled: Boolean = true)
    /** Hub URL builders per kind (owner/repo, repo index, rule template). */
    fun hubQueryUrl(hub: Hub, appId: String): String = when (hub.kind) {
        HubKind.GITHUB_RELEASES -> "https://api.github.com/repos/$appId/releases/latest"
        HubKind.FDROID_REPO -> "${hub.baseUrl.trimEnd('/')}/api/v1/packages/$appId"
        HubKind.CUSTOM_RULE -> hub.baseUrl.replace("{app}", appId)
        HubKind.PLAY_STORE -> "https://play.google.com/store/apps/details?id=$appId"
    }

    // ---- Tracked apps + version map --------------------------------------------------------------
    data class TrackedApp(val pkg: String, val name: String,
        val installedVersion: String, val installedCode: Long,
        val hubId: String, val hubAppId: String,
        val latestVersion: String? = null, val latestCode: Long? = null,
        val downloadUrl: String? = null, val ignoredVersion: String? = null,
        val autoUpdate: Boolean = false)
    enum class UpdateState { UP_TO_DATE, UPDATE_AVAILABLE, IGNORED, UNKNOWN, NOT_INSTALLED }
    fun updateState(app: TrackedApp): UpdateState {
        val latest = app.latestVersion ?: return UpdateState.UNKNOWN
        if (app.installedVersion.isBlank()) return UpdateState.NOT_INSTALLED
        val newer = when {
            app.latestCode != null && app.installedCode > 0 -> app.latestCode > app.installedCode
            else -> RevancedCore.compareVersions(latest, app.installedVersion) > 0
        }
        return when {
            !newer -> UpdateState.UP_TO_DATE
            app.ignoredVersion == latest -> UpdateState.IGNORED
            else -> UpdateState.UPDATE_AVAILABLE
        }
    }
    fun updatesAvailable(apps: List<TrackedApp>): List<TrackedApp> =
        apps.filter { updateState(it) == UpdateState.UPDATE_AVAILABLE }
    /** Version-map merge: hub response updates latest fields, keeps user flags. */
    fun mergeHubResult(app: TrackedApp, latestVersion: String, latestCode: Long?,
                       downloadUrl: String?): TrackedApp =
        app.copy(latestVersion = latestVersion, latestCode = latestCode,
                 downloadUrl = downloadUrl)

    // ---- Rule matching (custom hubs: regex extract version + asset) ---------------------------------
    data class HubRule(val versionRegex: String, val assetRegex: String)
    fun extractVersion(rule: HubRule, body: String): String? =
        Regex(rule.versionRegex).find(body)?.groupValues?.getOrNull(1)
    fun extractAssetUrl(rule: HubRule, body: String): String? =
        Regex(rule.assetRegex).find(body)?.groupValues?.getOrNull(1)
    /** Asset pick: prefer arm64, then universal, skip sources/debug. */
    fun pickAsset(urls: List<String>, abi: String = "arm64-v8a"): String? {
        val apks = urls.filter { it.endsWith(".apk", ignoreCase = true) }
            .filter { !it.contains("source", true) && !it.contains("debug", true) }
        return apks.firstOrNull { it.contains(abi, true) || it.contains("arm64", true) }
            ?: apks.firstOrNull { it.contains("universal", true) }
            ?: apks.firstOrNull()
    }

    // ---- Downloader --------------------------------------------------------------------------------------
    enum class DownloadState { QUEUED, DOWNLOADING, PAUSED, DONE, FAILED, CANCELLED }
    data class DownloadTask(val id: String, val url: String, val fileName: String,
        val totalBytes: Long = -1L, val doneBytes: Long = 0L,
        val state: DownloadState = DownloadState.QUEUED, val error: String? = null) {
        val progressPct: Int get() =
            if (totalBytes <= 0) -1 else (doneBytes * 100 / totalBytes).toInt().coerceIn(0, 100)
    }
    fun downloadAdvance(t: DownloadTask, chunkBytes: Long): DownloadTask {
        if (t.state != DownloadState.DOWNLOADING) return t
        val done = t.doneBytes + chunkBytes
        return if (t.totalBytes > 0 && done >= t.totalBytes)
            t.copy(doneBytes = t.totalBytes, state = DownloadState.DONE)
        else t.copy(doneBytes = done)
    }
    fun downloadTransition(t: DownloadTask, to: DownloadState): DownloadTask {
        val legal = when (t.state) {
            DownloadState.QUEUED -> to in setOf(DownloadState.DOWNLOADING, DownloadState.CANCELLED)
            DownloadState.DOWNLOADING -> to in setOf(DownloadState.PAUSED, DownloadState.DONE,
                                                     DownloadState.FAILED, DownloadState.CANCELLED)
            DownloadState.PAUSED -> to in setOf(DownloadState.DOWNLOADING, DownloadState.CANCELLED)
            DownloadState.FAILED -> to in setOf(DownloadState.QUEUED, DownloadState.CANCELLED)
            DownloadState.DONE, DownloadState.CANCELLED -> false
        }
        return if (legal) t.copy(state = to) else t
    }
    /** Same-file dedup: identical URL already active -> reuse task. */
    fun dedupDownload(tasks: List<DownloadTask>, url: String): DownloadTask? =
        tasks.firstOrNull { it.url == url && it.state in
            setOf(DownloadState.QUEUED, DownloadState.DOWNLOADING, DownloadState.PAUSED) }

    // ---- Installer rung choice ------------------------------------------------------------------------------
    enum class InstallerRung { SYSTEM, SHIZUKU, ROOT, DEVICE_OWNER }
    /** Strongest available rung wins; DO (Omni crown) beats all. */
    fun chooseInstaller(hasDeviceOwner: Boolean, hasRoot: Boolean, hasShizuku: Boolean): InstallerRung = when {
        hasDeviceOwner -> InstallerRung.DEVICE_OWNER
        hasRoot -> InstallerRung.ROOT
        hasShizuku -> InstallerRung.SHIZUKU
        else -> InstallerRung.SYSTEM
    }
    fun installSilent(rung: InstallerRung): Boolean = rung != InstallerRung.SYSTEM
    /** Downgrade guard: versionCode regression blocked unless forced. */
    fun installAllowed(installedCode: Long, newCode: Long, forceDowngrade: Boolean): Boolean =
        forceDowngrade || newCode >= installedCode

    // ---- Backup / restore (local + WebDAV config) ----------------------------------------------------------------
    data class BackupManifest(val createdMs: Long, val appCount: Int, val hubCount: Int,
                              val formatVersion: Int = 1)
    fun encodeTracked(apps: List<TrackedApp>): String =
        apps.joinToString("\n") { a ->
            listOf(a.pkg, a.hubId, a.hubAppId, a.installedVersion,
                   a.ignoredVersion ?: "", if (a.autoUpdate) "1" else "0")
                .joinToString("|") { it.replace("|", "%7C") }
        }
    fun decodeTracked(s: String): List<TrackedApp> =
        s.lines().filter { it.isNotBlank() }.mapNotNull { line ->
            val f = line.split('|'); if (f.size < 6) return@mapNotNull null
            TrackedApp(pkg = f[0], name = f[0], installedVersion = f[3],
                installedCode = 0L, hubId = f[1], hubAppId = f[2],
                ignoredVersion = f[4].ifBlank { null }, autoUpdate = f[5] == "1")
        }
    data class WebDavConfig(val url: String, val username: String, val path: String)
    fun validWebDav(c: WebDavConfig): Boolean =
        (c.url.startsWith("https://") || c.url.startsWith("http://")) && c.username.isNotBlank()
    fun webDavFileUrl(c: WebDavConfig, fileName: String): String =
        "${c.url.trimEnd('/')}/${c.path.trim('/')}/$fileName".replace(Regex("(?<!:)//+"), "/")

    // ---- Check scheduling ----------------------------------------------------------------------------------------------
    fun checkDue(lastCheckMs: Long, nowMs: Long, intervalMs: Long, onlyOnWifi: Boolean,
                 onWifi: Boolean): Boolean =
        nowMs - lastCheckMs >= intervalMs && (!onlyOnWifi || onWifi)
}
