package com.zachery.omnidevient.absorb.removed

/**
 * SHIZUKU FAMILY dedup master (REMOVE 2026-12-23: stock
 * moe.shizuku.privileged.api, Shizuku Extra xyz.shizuku.extra.api,
 * Dhizuku stub com.rosan.dhizuku, Shevery com.hamondev.shevery;
 * KEEP Shizuku+ broker + ShizukuX). Dedup rule: ONE master mechanism —
 * privileged binder broker: server process at shell/root uid, binder
 * handed to clients via provider, per-client permission grant, user
 * services, shell exec — coded once here. Differing commands/capabilities
 * per variant coded individually in [Variant.diff]. Nothing repeated
 * twice. Mechanism only, no verbatim (Apache-2.0 upstream noted).
 * Pure Kotlin, headless-tested. Binder transport is shell.
 */
object ShizukuFamilyCore {

    enum class Uid { SHELL_2000, ROOT_0, APP }
    enum class BrokerState { DOWN, STARTING, UP, UNAUTHORIZED }

    data class Broker(val state: BrokerState, val uid: Uid?, val apiVersion: Int,
                      val pid: Int = -1)
    /** Broker usable only UP with privileged uid and API >= client need. */
    fun usable(b: Broker, minApi: Int = 11): Boolean =
        b.state == BrokerState.UP && b.uid != null && b.uid != Uid.APP && b.apiVersion >= minApi
    /** One broker only (house rule): second broker must not start. */
    fun mayStartBroker(existing: Broker?): Boolean =
        existing == null || existing.state == BrokerState.DOWN
    /** Dies on reboot: boot state always DOWN until started (his tap /
     *  wireless-debug start); root start survives via init script flag. */
    fun afterReboot(rootPersist: Boolean): BrokerState =
        if (rootPersist) BrokerState.STARTING else BrokerState.DOWN

    // ---- Client permission lifecycle -----------------------------------------------------
    enum class Grant { NOT_REQUESTED, PENDING, GRANTED, DENIED, REVOKED }
    data class Client(val pkg: String, val grant: Grant, val apiVersion: Int)
    fun requestGrant(c: Client, broker: Broker): Client =
        if (!usable(broker)) c else c.copy(grant = Grant.PENDING)
    fun resolveGrant(c: Client, approved: Boolean): Client =
        if (c.grant != Grant.PENDING) c
        else c.copy(grant = if (approved) Grant.GRANTED else Grant.DENIED)
    /** Broker death revokes effective access; grants re-validate on restart. */
    fun effectiveAccess(c: Client, broker: Broker): Boolean =
        usable(broker, c.apiVersion.coerceAtMost(13)) && c.grant == Grant.GRANTED

    // ---- Master command surface (shared by every variant) ----------------------------------
    enum class MasterCommand { PING, GET_UID, GET_API_VERSION, CHECK_PERMISSION,
        REQUEST_PERMISSION, BIND_USER_SERVICE, UNBIND_USER_SERVICE,
        EXEC_SHELL, GET_SYSTEM_SERVICE, ATTACH_APPLICATION }
    /** Shell exec request shaping: argv form preferred; string form quoted. */
    data class ExecRequest(val argv: List<String>, val cwd: String? = null,
                           val env: Map<String, String> = emptyMap())
    fun shellQuote(arg: String): String =
        if (arg.isEmpty()) "''"
        else if (arg.all { it.isLetterOrDigit() || it in "_@%+=:,./-" }) arg
        else "'" + arg.replace("'", "'\\''") + "'"
    fun execCommandLine(req: ExecRequest): String {
        val envPrefix = req.env.entries.joinToString(" ") { "${it.key}=${shellQuote(it.value)}" }
        val cmd = req.argv.joinToString(" ") { shellQuote(it) }
        return listOf(envPrefix, cmd).filter { it.isNotBlank() }.joinToString(" ")
    }
    data class ExecResult(val exitCode: Int, val stdout: String, val stderr: String) {
        val ok get() = exitCode == 0
    }
    /** rish-style: uid probe parse ("uid=2000(shell) gid=..."). */
    fun parseUid(idOutput: String): Uid? {
        val m = Regex("""uid=(\d+)""").find(idOutput) ?: return null
        return when (m.groupValues[1].toInt()) { 0 -> Uid.ROOT_0; 2000 -> Uid.SHELL_2000; else -> Uid.APP }
    }

    // ---- User services -----------------------------------------------------------------------
    data class UserService(val pkg: String, val className: String, val version: Int,
                           val daemon: Boolean, val processSuffix: String = "")
    fun userServiceKey(s: UserService): String =
        "${s.pkg}/${s.className}@${s.version}${if (s.processSuffix.isEmpty()) "" else ":${s.processSuffix}"}"
    /** Version bump replaces running service; same version reuses. */
    enum class BindVerdict { START_NEW, REUSE, REPLACE }
    fun bindVerdict(running: UserService?, wanted: UserService): BindVerdict = when {
        running == null -> BindVerdict.START_NEW
        running.pkg != wanted.pkg || running.className != wanted.className -> BindVerdict.START_NEW
        running.version != wanted.version -> BindVerdict.REPLACE
        else -> BindVerdict.REUSE
    }

    // ---- Differing commands per variant (the dedup delta) --------------------------------------
    enum class Variant(val pkg: String) {
        STOCK("moe.shizuku.privileged.api"),
        EXTRA("xyz.shizuku.extra.api"),
        DHIZUKU("com.rosan.dhizuku"),
        SHEVERY("com.hamondev.shevery"),
        PLUS_KEEPER("af.shizuku.plus.api"),
        X_KEEPER("shizuku.x")   // ShizukuX keeper; pkg per removal list keep note
    }
    data class VariantDiff(val variant: Variant, val extraCommands: List<String>,
                           val notes: String)
    val diffs: List<VariantDiff> = listOf(
        VariantDiff(Variant.STOCK, emptyList(),
            "Baseline broker: wireless-debug/ADB/root start, permission dialog, user services."),
        VariantDiff(Variant.EXTRA, listOf(
            "getRunningProcesses", "getInstalledPackagesAsUser", "forceStopPackage",
            "clearApplicationUserData", "grantRuntimePermission", "revokeRuntimePermission",
            "setApplicationEnabledSetting", "getCurrentUserId"),
            "Extra API surface over same binder: package/process management calls stock lacks."),
        VariantDiff(Variant.DHIZUKU, listOf(
            "delegateDeviceOwnerApis", "requestDeviceOwnerPermission",
            "isDeviceOwnerApp", "bindDhizukuService"),
            "Device-owner delegation stub: shares DO privileges to clients; stub cannot itself hold DO."),
        VariantDiff(Variant.SHEVERY, listOf(
            "sheveryStartBroker", "sheveryPermissionProxy", "sheveryUserServiceHost"),
            "Alternative broker implementation; second broker = conflict, removed per one-broker rule."),
        VariantDiff(Variant.PLUS_KEEPER, listOf(
            "plusAutoStart", "plusBatteryExempt", "plusBrokerWatchdog"),
            "KEEPER broker (Shizuku+): master target; auto-start + watchdog deltas stay."),
        VariantDiff(Variant.X_KEEPER, listOf("xExtendedApis"),
            "KEEPER client surface (ShizukuX): extended APIs over keeper broker.")
    )
    fun diffFor(v: Variant): VariantDiff = diffs.first { it.variant == v }
    /** Full command set for a variant = master + its delta, deduped. */
    fun commandsFor(v: Variant): List<String> =
        (MasterCommand.entries.map { it.name } + diffFor(v).extraCommands).distinct()
    /** Removal verdicts: variants whose delta is absorbed by keeper master. */
    fun absorbedByKeeper(v: Variant): Boolean = when (v) {
        Variant.STOCK, Variant.SHEVERY -> true        // broker duplicated by Shizuku+
        Variant.EXTRA, Variant.DHIZUKU -> true        // deltas coded above into master
        Variant.PLUS_KEEPER, Variant.X_KEEPER -> false // keepers stay
    }

    // ---- Dhizuku device-owner delegation detail ---------------------------------------------------
    /** DO-delegated calls allowed only while Omni holds Device Owner. */
    enum class DoCall { SET_USER_RESTRICTION, SET_APPLICATION_HIDDEN, INSTALL_PACKAGE,
        UNINSTALL_PACKAGE, SET_PERMISSION_GRANT_STATE, WIPE_DATA }
    fun doCallAllowed(call: DoCall, omniHoldsDeviceOwner: Boolean, clientGranted: Boolean): Boolean =
        omniHoldsDeviceOwner && clientGranted && call != DoCall.WIPE_DATA // wipe never delegated
}
