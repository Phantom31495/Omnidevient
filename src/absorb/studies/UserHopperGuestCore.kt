package com.zachery.omnidevient.absorb.studies
// UserHopper v2.0 guest-hop mechanism (licence unknown: mechanism only).
// Isolation pruning, NOT user-0 pruning. Fresh house code. PARTIAL.
object UserHopperGuestCore {
    data class AndroidUser(val id: Int, val name: String, val isGuest: Boolean, val running: Boolean = false)
    /** Parse `pm list users` output lines: UserInfo{0:Owner:13} running */
    fun parseUsers(output: String): List<AndroidUser> =
        Regex("UserInfo\\{(\\d+):([^:}]*):[^}]*\\}(\\s+running)?").findAll(output).map { m ->
            val name = m.groupValues[2]
            AndroidUser(m.groupValues[1].toInt(), name,
                name.contains("guest", true), m.groupValues[3].isNotBlank()) }.toList()
    fun parseCurrentUser(output: String): Int? = output.trim().toIntOrNull()
    fun parseUserPackages(output: String): List<String> =
        output.lines().map { it.trim().removePrefix("package:") }.filter { it.isNotBlank() }
    enum class GuestPhase { NONE, CREATED, SEEDED, ACTIVE, STOPPED, DESTROYED }
    data class GuestSession(val userId: Int = -1, val phase: GuestPhase = GuestPhase.NONE,
                            val seeded: Set<String> = emptySet())
    const val SHIZUKU_PKG = "moe.shizuku.privileged.api"
    const val SAMSUNG_LEGACY_PKG = "com.samsung.android.digitallegacy"
    /** Exact command plans from mechanism record. User 0 is never a target
     *  for stop/remove; destroy requires explicit confirm (data lost). */
    fun createGuestPlan(): List<String> = listOf("pm create-user --guest Guest")
    fun seedPlan(userId: Int, packages: List<String>, includeShizuku: Boolean = true): List<String> {
        if (userId <= 0) return listOf("refused:seed-target-must-be-guest")
        val pkgs = (packages + if (includeShizuku) listOf(SHIZUKU_PKG) else emptyList()).distinct()
            .filter { it.matches(Regex("[A-Za-z0-9_.]+")) }
        return pkgs.map { "pm install-existing --user $userId $it" }
    }
    fun switchPlan(userId: Int, samsung: Boolean): List<String> = buildList {
        if (samsung && userId != 0) add("pm disable-user --user $userId $SAMSUNG_LEGACY_PKG")
        add("am switch-user $userId")
        if (samsung && userId == 0) add("pm enable --user 0 $SAMSUNG_LEGACY_PKG")
    }
    fun exitGuestPlan(samsung: Boolean): List<String> = switchPlan(0, samsung)
    fun stopGuestPlan(userId: Int): List<String> =
        if (userId <= 0) listOf("refused:never-stop-user-0") else listOf("am stop-user -w -f $userId")
    fun destroyGuestPlan(userId: Int, confirmedDataLoss: Boolean): List<String> = when {
        userId <= 0 -> listOf("refused:never-remove-user-0")
        !confirmedDataLoss -> listOf("refused:confirm-data-loss")
        else -> listOf("am stop-user -w -f $userId", "pm remove-user $userId")
    }
    fun digitalLegacyPlan(userId: Int, disable: Boolean): String =
        if (disable) "pm disable-user --user $userId $SAMSUNG_LEGACY_PKG"
        else "pm enable --user $userId $SAMSUNG_LEGACY_PKG"
    fun samsungDetected(semPlatformInt: Int?): Boolean = semPlatformInt != null && semPlatformInt > 0
    /** Lifecycle transitions; invalid jumps refused by returning same state. */
    fun transition(s: GuestSession, event: String, userId: Int = s.userId,
                   seeded: Set<String> = s.seeded): GuestSession = when (event) {
        "created" -> if (s.phase == GuestPhase.NONE && userId > 0)
            GuestSession(userId, GuestPhase.CREATED) else s
        "seeded" -> if (s.phase == GuestPhase.CREATED || s.phase == GuestPhase.SEEDED)
            s.copy(phase = GuestPhase.SEEDED, seeded = s.seeded + seeded) else s
        "switched-in" -> if (s.phase == GuestPhase.SEEDED || s.phase == GuestPhase.CREATED ||
            s.phase == GuestPhase.STOPPED) s.copy(phase = GuestPhase.ACTIVE) else s
        "exited" -> if (s.phase == GuestPhase.ACTIVE) s.copy(phase = GuestPhase.SEEDED) else s
        "stopped" -> if (s.phase != GuestPhase.NONE && s.phase != GuestPhase.DESTROYED)
            s.copy(phase = GuestPhase.STOPPED) else s
        "destroyed" -> if (s.phase == GuestPhase.STOPPED || s.phase == GuestPhase.CREATED)
            GuestSession(-1, GuestPhase.DESTROYED) else s
        else -> s
    }
    /** Command log to PRIVATE storage (theirs leaked to Documents). */
    class CommandLog(private val cap: Int = 500) {
        private val lines = ArrayDeque<String>()
        fun log(ms: Long, cmd: String, code: Int) {
            lines.addLast("$ms code=$code $cmd"); while (lines.size > cap) lines.removeFirst() }
        fun text(): String = lines.joinToString("\n")
        fun path(): String = "private:guest-hop/command_log.txt"
    }
    /** Isolation-pruning accounting: guest frees nothing on user 0. */
    data class IsolationReport(val guestPackages: Int, val user0Packages: Int, val freedOnUser0Bytes: Long = 0)
    fun isolationReport(guestPkgs: List<String>, user0Pkgs: List<String>): IsolationReport =
        IsolationReport(guestPkgs.size, user0Pkgs.size, 0)
    /** Privilege: Shizuku shell rung only; dies with broker. */
    fun privilegeVerdict(shizukuGranted: Boolean, brokerAlive: Boolean): String = when {
        !brokerAlive -> "unavailable:broker-dead-start-is-user-tap"
        !shizukuGranted -> "unavailable:shizuku-not-granted"
        else -> "ready:uid2000-shell" }
    fun createDigitalLegacyPlan(): List<String> = listOf("pm create-user DigitalLegacy")
}
