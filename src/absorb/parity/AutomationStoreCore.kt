package com.zachery.omnidevient.absorb.parity

/**
 * AUTOMATION + STORE CORE — rows C4.5 user recipes, C4.6 quotas/
 * watchdog, C4.1 trigger registry codec, B1 script-runner quotas,
 * C2.1 federation rules, C2.6 installer migration, C2.7 quarantine,
 * C2.5 rollback retention. Mechanism: Argus-class trigger->queue->
 * approval->action with capability-scoped recipes; store federation
 * as checkable data. Pure decisions; shell executes.
 */
object AutomationStoreCore {

    // ---- C4.1/C4.5 trigger + recipe registry (persistable codec) ----
    enum class TriggerType { TIME, NOTIFICATION, APP_OPEN, SENSOR, LOCATION, CALL, NFC, MANUAL, VOICE }
    data class Recipe(val id: String, val trigger: TriggerType, val triggerArg: String,
                      val actions: List<String>, val requiresApproval: Boolean,
                      val enabled: Boolean = true)
    /** Actions must be Hands-tool names — a recipe can do nothing an agent session couldn't. */
    val KNOWN_ACTIONS = setOf("phone_status","screen_snapshot","screenshot","list_apps",
        "notifications","wait_for","launch_app","tap","type_text","swipe","press_key",
        "batch","shell","install_app","set_setting","pause","audit_log","speak","find")
    fun validateRecipe(r: Recipe): List<String> {
        val errs = mutableListOf<String>()
        if (r.id.isBlank()) errs += "recipe id blank"
        if (r.actions.isEmpty()) errs += "recipe has no actions"
        val unknown = r.actions.filter { it !in KNOWN_ACTIONS }
        if (unknown.isNotEmpty()) errs += "unknown actions: ${unknown.joinToString()}"
        if (r.trigger == TriggerType.TIME && !Regex("""\d{2}:\d{2}""").matches(r.triggerArg))
            errs += "time trigger needs HH:MM"
        // spend/admin-class actions always approval-gated
        if (!r.requiresApproval && r.actions.any { it in setOf("shell","install_app","set_setting") })
            errs += "admin actions require approval gate"
        return errs
    }
    fun encodeRecipes(recipes: List<Recipe>): String = recipes.joinToString("\n") { r ->
        listOf(r.id, r.trigger.name, r.triggerArg, r.actions.joinToString(","),
            r.requiresApproval.toString(), r.enabled.toString()).joinToString("\t")
    }
    fun decodeRecipes(data: String): List<Recipe> = data.lines().filter { it.isNotBlank() }.mapNotNull { line ->
        val p = line.split("\t"); if (p.size < 6) return@mapNotNull null
        val trigger = try { TriggerType.valueOf(p[1]) } catch (e: Exception) { return@mapNotNull null }
        Recipe(p[0], trigger, p[2], p[3].split(",").filter { it.isNotBlank() },
            p[4].toBoolean(), p[5].toBoolean())
    }

    // ---- C4.6 / B1 quotas + watchdog ----
    data class Quota(val maxWallMs: Long = 60_000, val maxToolCalls: Int = 50,
                     val maxCpuMs: Long = 30_000)
    enum class RunVerdict { CONTINUE, KILL_WALL, KILL_TOOL_CALLS, KILL_CPU }
    class Watchdog(private val quota: Quota, private val startedAtMs: Long) {
        private var toolCalls = 0
        fun onToolCall(nowMs: Long, cpuMs: Long): RunVerdict {
            toolCalls++
            return check(nowMs, cpuMs)
        }
        fun check(nowMs: Long, cpuMs: Long): RunVerdict = when {
            nowMs - startedAtMs > quota.maxWallMs -> RunVerdict.KILL_WALL
            toolCalls > quota.maxToolCalls -> RunVerdict.KILL_TOOL_CALLS
            cpuMs > quota.maxCpuMs -> RunVerdict.KILL_CPU
            else -> RunVerdict.CONTINUE
        }
        fun calls() = toolCalls
    }
    /** Exactly-once expiring approval (C4.3 core). */
    class ApprovalGate(private val ttlMs: Long = 5 * 60_000) {
        private var pendingId: String? = null; private var expiresAtMs = 0L
        fun request(id: String, nowMs: Long) { pendingId = id; expiresAtMs = nowMs + ttlMs }
        fun approve(id: String, nowMs: Long, byOperator: Boolean): Boolean {
            if (!byOperator || pendingId != id || nowMs > expiresAtMs) return false
            pendingId = null; return true // consumed exactly once
        }
        fun expired(nowMs: Long): Boolean = pendingId != null && nowMs > expiresAtMs
        fun shelveIfExpired(nowMs: Long): String? =
            if (expired(nowMs)) pendingId.also { pendingId = null } else null
    }

    // ---- C2.1 federation rules as data ----
    enum class Channel { PLAY, OBTAINIUM, HOUSE_CATALOG, PUNKSTORE_QUARANTINE, SIDELOAD }
    data class AppOwnership(val pkg: String, val installer: String?, val channel: Channel)
    /** Expected channel by class: house-signed -> house, FOSS tracked -> Obtainium, else Play. */
    fun expectedChannel(pkg: String, houseSigned: Boolean, fossTracked: Boolean): Channel = when {
        houseSigned -> Channel.HOUSE_CATALOG
        fossTracked -> Channel.OBTAINIUM
        else -> Channel.PLAY
    }
    fun channelOfInstaller(installer: String?): Channel = when (installer) {
        "com.android.vending" -> Channel.PLAY
        "dev.imranr.obtainium" -> Channel.OBTAINIUM
        "com.zachery.omnidevient" -> Channel.HOUSE_CATALOG
        null, "" -> Channel.SIDELOAD
        else -> if (installer.contains("punk", ignoreCase = true)) Channel.PUNKSTORE_QUARANTINE else Channel.SIDELOAD
    }
    data class FederationFinding(val pkg: String, val actual: Channel, val expected: Channel)
    fun federationAudit(apps: List<AppOwnership>, houseSigned: Set<String>,
                        fossTracked: Set<String>): List<FederationFinding> =
        apps.mapNotNull { app ->
            val expected = expectedChannel(app.pkg, app.pkg in houseSigned, app.pkg in fossTracked)
            if (app.channel != expected) FederationFinding(app.pkg, app.channel, expected) else null
        }

    // ---- C2.6 migration ledger ----
    enum class MigrationState { PENDING, MIGRATED, KEPT_QUARANTINED, REMOVED }
    data class MigrationEntry(val pkg: String, val from: Channel, val target: Channel,
                              var state: MigrationState = MigrationState.PENDING)
    fun migrationProgress(entries: List<MigrationEntry>): Pair<Int, Int> =
        entries.count { it.state != MigrationState.PENDING } to entries.size
    /** Orphan check: migrated app whose live installer != target. */
    fun migrationOrphans(entries: List<MigrationEntry>, liveInstallers: Map<String, String?>): List<String> =
        entries.filter { it.state == MigrationState.MIGRATED &&
            channelOfInstaller(liveInstallers[it.pkg]) != it.target }.map { it.pkg }

    // ---- C2.7 quarantine enforcement ----
    data class GrantState(val pkg: String, val accessibility: Boolean, val deviceAdmin: Boolean,
                          val googleSignedIn: Boolean)
    fun quarantineViolations(apps: List<AppOwnership>, grants: Map<String, GrantState>): List<String> =
        apps.filter { it.channel == Channel.PUNKSTORE_QUARANTINE }.flatMap { app ->
            val g = grants[app.pkg] ?: return@flatMap emptyList()
            buildList {
                if (g.accessibility) add("${app.pkg}: accessibility grant to quarantined install")
                if (g.deviceAdmin) add("${app.pkg}: device-admin grant to quarantined install")
                if (g.googleSignedIn) add("${app.pkg}: Google sign-in inside quarantine")
            }
        }

    // ---- C2.4/C2.5 silent update + rollback retention ----
    fun silentUpdateAllowed(channel: Channel, certMatchesPinned: Boolean,
                            ledgerWritable: Boolean, trackRecordApproved: Boolean): Boolean =
        channel == Channel.HOUSE_CATALOG && certMatchesPinned && ledgerWritable && trackRecordApproved
    data class RetainedApk(val pkg: String, val versionCode: Long, val sizeBytes: Long, val retainedAtMs: Long)
    /** Keep newest previous APK per package within budget; evict oldest first. */
    fun retentionPlan(retained: List<RetainedApk>, budgetBytes: Long): Pair<List<RetainedApk>, List<RetainedApk>> {
        val newestPerPkg = retained.groupBy { it.pkg }
            .map { (_, list) -> list.maxByOrNull { it.versionCode }!! }
        val sorted = newestPerPkg.sortedByDescending { it.retainedAtMs }
        val keep = mutableListOf<RetainedApk>(); var used = 0L
        for (apk in sorted) {
            if (used + apk.sizeBytes <= budgetBytes) { keep += apk; used += apk.sizeBytes }
        }
        return keep to (retained - keep.toSet())
    }

    // ---- C2.2 release tracking decision ----
    data class Release(val versionCode: Long, val assetName: String, val sha256: String?)
    fun updateOffer(installedVersionCode: Long, latest: Release?): Release? =
        latest?.takeIf { it.versionCode > installedVersionCode && it.assetName.endsWith(".apk") }
}
