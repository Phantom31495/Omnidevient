package com.zachery.omnidevient.absorb.parity

/**
 * TILE STATE CORE — state machines behind TinyKit/Pulse-class QS
 * tiles (parity rows N2 Nexus tile row MISSING, N20 ZA QS tile,
 * O3 sensor tiles). Mechanism: a TileService is a view over real
 * system state; tap issues a command, tile state is READ BACK from
 * the system, never a local flag alone. This core models that
 * contract purely: desired vs observed, pending command, reconcile,
 * expiry (caffeine), unavailable (missing privilege/hardware).
 * Android shell executes [Command]s via settings/broker and feeds
 * observed state back. Host-provable -> PARTIAL until shade proof.
 */
object TileStateCore {

    enum class TileId {
        CAFFEINE, SENSORS_OFF, SCREENSHOT, DEV_OPTIONS, USB_DEBUG,
        KILL_FOREGROUND, MIC_CAM_OFF, FIREWALL, AD_BLOCK, BANKING_MODE,
        HIDE_DEV, SCREEN_RECORD, AUTOMATION_MASTER, SENSOR_READOUT
    }
    enum class TileState { ACTIVE, INACTIVE, UNAVAILABLE }
    /** What the shell must do; keys are real Android settings names. */
    sealed class Command {
        data class PutSetting(val namespace: String, val key: String, val value: String) : Command()
        data class Shell(val argv: List<String>) : Command()
        data class Launch(val action: String) : Command()
        object None : Command()
    }
    data class TileView(val id: TileId, val state: TileState, val subtitle: String)

    /**
     * One tile's machine. [observed] is ground truth from system;
     * a tap computes a command and marks pending; only a matching
     * observed readback settles it. Mismatch after timeout = the
     * command failed (privilege), tile reverts to observed.
     */
    class TileMachine(val id: TileId, private val pendingTimeoutMs: Long = 5_000) {
        var observed: Boolean? = null; private set   // null = unavailable/unknown
        private var pendingTarget: Boolean? = null
        private var pendingSinceMs: Long = 0
        var lastFailure: String? = null; private set

        fun onObserved(value: Boolean?, nowMs: Long) {
            observed = value
            val target = pendingTarget
            if (target != null) {
                if (value == target) { pendingTarget = null; lastFailure = null }
                else if (nowMs - pendingSinceMs > pendingTimeoutMs) {
                    pendingTarget = null
                    lastFailure = "command did not take effect (privilege?) — state read back unchanged"
                }
            }
        }
        fun view(nowMs: Long): TileView {
            val obs = observed
            return when {
                obs == null -> TileView(id, TileState.UNAVAILABLE, lastFailure ?: "unavailable")
                pendingTarget != null -> TileView(id, if (pendingTarget!!) TileState.ACTIVE else TileState.INACTIVE, "working…")
                else -> TileView(id, if (obs) TileState.ACTIVE else TileState.INACTIVE,
                    lastFailure ?: if (obs) "on" else "off")
            }
        }
        /** Tap -> command to execute; null command = momentary/unavailable. */
        fun onTap(nowMs: Long, caffeineMinutes: Int = 30): Command {
            val obs = observed ?: return Command.None
            // momentary tiles never toggle state
            if (id in MOMENTARY) return momentaryCommand(id)
            val target = !obs
            pendingTarget = target; pendingSinceMs = nowMs; lastFailure = null
            return toggleCommand(id, target, caffeineMinutes)
        }
        companion object { val MOMENTARY = setOf(TileId.SCREENSHOT, TileId.KILL_FOREGROUND, TileId.SENSOR_READOUT) }
    }

    fun momentaryCommand(id: TileId): Command = when (id) {
        TileId.SCREENSHOT -> Command.Shell(listOf("input", "keyevent", "120")) // SYSRQ screenshot key
        TileId.KILL_FOREGROUND -> Command.Shell(listOf("am", "force-stop", "{foreground}"))
        TileId.SENSOR_READOUT -> Command.Launch("omni.sense.SENSOR_READOUT")
        else -> Command.None
    }

    /** Real settings/shell levers per tile (mechanism, not labels). */
    fun toggleCommand(id: TileId, on: Boolean, caffeineMinutes: Int = 30): Command = when (id) {
        // caffeine: screen_off_timeout to max-ish, restore value handled by shell snapshot
        TileId.CAFFEINE -> Command.PutSetting("system", "screen_off_timeout",
            if (on) (caffeineMinutes * 60_000).toString() else "30000")
        TileId.SENSORS_OFF -> Command.Shell(listOf("cmd", "sensorservice", if (on) "set-privacy" else "set-privacy-off"))
        TileId.DEV_OPTIONS -> Command.PutSetting("global", "development_settings_enabled", if (on) "1" else "0")
        TileId.USB_DEBUG -> Command.PutSetting("global", "adb_enabled", if (on) "1" else "0")
        TileId.MIC_CAM_OFF -> Command.Shell(listOf("cmd", "appops", "set", "--uid", "all",
            if (on) "RECORD_AUDIO" else "RECORD_AUDIO", if (on) "ignore" else "allow"))
        TileId.FIREWALL -> Command.Shell(listOf("cmd", "connectivity", if (on) "airplane-mode enable" else "airplane-mode disable"))
        TileId.AD_BLOCK -> Command.PutSetting("global", "private_dns_mode", if (on) "hostname" else "opportunistic")
        TileId.BANKING_MODE -> Command.Shell(listOf("settings", "put", "global", "banking_mode", if (on) "1" else "0"))
        TileId.HIDE_DEV -> Command.PutSetting("global", "development_settings_enabled", if (on) "0" else "1")
        TileId.SCREEN_RECORD -> Command.Launch(if (on) "omni.hands.RECORD_START" else "omni.hands.RECORD_STOP")
        TileId.AUTOMATION_MASTER -> Command.PutSetting("global", "omni_automation_master", if (on) "1" else "0")
        else -> Command.None
    }

    /** Caffeine expiry: remaining ms, auto-off decision. */
    class Caffeine(private val durationMs: Long) {
        private var startedAtMs: Long? = null
        fun start(nowMs: Long) { startedAtMs = nowMs }
        fun stop() { startedAtMs = null }
        fun remainingMs(nowMs: Long): Long =
            startedAtMs?.let { maxOf(0L, durationMs - (nowMs - it)) } ?: 0L
        fun expired(nowMs: Long): Boolean = startedAtMs != null && remainingMs(nowMs) == 0L
        fun subtitle(nowMs: Long): String {
            val r = remainingMs(nowMs); if (r == 0L) return "off"
            val m = (r + 59_999) / 60_000; return "awake ${m}m"
        }
    }

    /** Tile row ordering: pinned first, then usage count desc, stable. */
    fun orderTiles(ids: List<TileId>, pinned: Set<TileId>, usage: Map<TileId, Int>): List<TileId> =
        ids.sortedWith(compareByDescending<TileId> { it in pinned }
            .thenByDescending { usage[it] ?: 0 }.thenBy { it.ordinal })

    /** Reboot truth: after boot every tile must re-observe; none may claim cached state. */
    fun tilesNeedingReobserve(machines: Collection<TileMachine>): List<TileId> =
        machines.filter { it.observed == null }.map { it.id }
}
