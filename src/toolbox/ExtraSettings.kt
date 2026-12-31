package com.zachery.omnidevient.toolbox

import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.system.SystemManager
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.AnimScales
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.CpuGovernor
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.DozeAction
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.DozePreset
import com.zachery.omnidevient.toolbox.ExtraSettingsCore.DozeState

/**
 * EXTRA SETTINGS ORGAN — Android adapter (2026-12-15/16, Toolbox
 * insides slice 2, on the Private DNS core). Thin live shell over
 * ExtraSettingsCore: animation scales, Doze state/constants/test
 * actions, and CPU governor readouts through the house shell lane
 * (SystemManager settings get/put with settled readback + BrokerLane
 * dumpsys/sysfs, broker uid 2000 — the same rung Toolbox uses via
 * Shizuku). Governor write stays locked (uid 0) exactly as in
 * Toolbox on this phone; the chosen-vs-reported line is the parity
 * behavior, not a fake write.
 *
 * Apply law (stage → apply → readback, slice-1 discipline):
 * nothing is written until an apply() call carries a staged choice;
 * writes run in plan order and stop at the first failure; success
 * is claimed only when the read-back state verifies against the
 * choice, and a mismatch is reported chosen-vs-actual. All calls
 * block (shell) — callers run them off the UI thread. Not wired
 * into any face yet — bones before skin; the card renders
 * ExtraSettingsCore.summaryChips + these readbacks.
 */
object ExtraSettings {

    data class ApplyResult(val ok: Boolean, val line: String)

    // ---------- animation scales ----------

    fun readAnim(): AnimScales = ExtraSettingsCore.parseAnim(
        SystemManager.getSetting("global", ExtraSettingsCore.KEY_WINDOW_ANIM),
        SystemManager.getSetting("global", ExtraSettingsCore.KEY_TRANSITION_ANIM),
        SystemManager.getSetting("global", ExtraSettingsCore.KEY_ANIMATOR)
    )

    fun applyAnim(staged: AnimScales): ApplyResult {
        val plan = ExtraSettingsCore.planAnim(readAnim(), staged)
        plan.refusal?.let { return ApplyResult(false, it) }
        if (plan.alreadyThere) {
            val verdict = ExtraSettingsCore.verifyAnim(staged, readAnim())
            return ApplyResult(verdict.match, "Already there. ${verdict.line}")
        }
        for (write in plan.writes) {
            val res = SystemManager.setSetting("global", write.key, write.value)
            if (!res.ok) {
                val verdict = ExtraSettingsCore.verifyAnim(staged, readAnim())
                return ApplyResult(false, "Write failed (${res.detail}). ${verdict.line}")
            }
        }
        val verdict = ExtraSettingsCore.verifyAnim(staged, readAnim())
        return ApplyResult(verdict.match, verdict.line)
    }

    fun resetAnim(): ApplyResult = applyAnim(ExtraSettingsCore.ANIM_RESET)

    // ---------- doze ----------

    fun readDozeState(): DozeState = ExtraSettingsCore.parseDozeState(
        BrokerLane.exec("dumpsys deviceidle get deep").stdout,
        BrokerLane.exec("dumpsys deviceidle get light").stdout
    )

    fun readDozeConstantsRaw(): String =
        SystemManager.getSetting("global", ExtraSettingsCore.KEY_DOZE_CONSTANTS)

    fun applyDozePreset(preset: DozePreset): ApplyResult {
        val plan = ExtraSettingsCore.planDozeConstants(readDozeConstantsRaw(), preset)
        plan.refusal?.let { return ApplyResult(false, it) }
        if (plan.alreadyThere) {
            val verdict = ExtraSettingsCore.verifyDozeConstants(preset, readDozeConstantsRaw())
            return ApplyResult(verdict.match, "Already there. ${verdict.line}")
        }
        if (plan.deleteKey) {
            val r = BrokerLane.exec(
                "settings delete global ${ExtraSettingsCore.KEY_DOZE_CONSTANTS}")
            if (!r.ok) {
                val verdict = ExtraSettingsCore.verifyDozeConstants(
                    preset, readDozeConstantsRaw())
                return ApplyResult(false,
                    "Delete failed (exit=${r.exitCode} " +
                        "${(r.stderr + r.stdout).trim().take(200)}). ${verdict.line}")
            }
        }
        for (write in plan.writes) {
            val res = SystemManager.setSetting("global", write.key, write.value)
            if (!res.ok) {
                val verdict = ExtraSettingsCore.verifyDozeConstants(
                    preset, readDozeConstantsRaw())
                return ApplyResult(false, "Write failed (${res.detail}). ${verdict.line}")
            }
        }
        val verdict = ExtraSettingsCore.verifyDozeConstants(preset, readDozeConstantsRaw())
        return ApplyResult(verdict.match, verdict.line)
    }

    /**
     * Test-Doze-now actions (force deep / step / wake / simulate
     * motion). The result line always carries the deep/light state
     * read back after the command — the command's own exit code is
     * never presented as the state.
     */
    fun dozeAction(action: DozeAction): ApplyResult {
        val r = BrokerLane.exec(ExtraSettingsCore.dozeActionCommand(action))
        val state = readDozeState()
        val line = "${action.label}: ${if (r.ok) "sent" else "failed " +
            "(exit=${r.exitCode} ${(r.stderr + r.stdout).trim().take(200)})"}; " +
            "readback ${ExtraSettingsCore.describeDoze(state)} " +
            "(deep=${state.deep ?: "unreadable"}, light=${state.light ?: "unreadable"})"
        return ApplyResult(r.ok, line)
    }

    // ---------- governor (read + chosen-vs-reported; write locked) ----------

    /**
     * Per-CPU governor + freq band from sysfs through the shell
     * lane. CPUs without a cpufreq node are skipped, not invented.
     */
    fun readGovernors(): List<CpuGovernor> {
        val script = "for d in /sys/devices/system/cpu/cpu[0-9]*/cpufreq; do " +
            "[ -d \"\$d\" ] || continue; " +
            "echo \"\$d \$(cat \$d/scaling_governor 2>/dev/null) " +
            "\$(cat \$d/scaling_min_freq 2>/dev/null) " +
            "\$(cat \$d/scaling_max_freq 2>/dev/null)\"; done"
        val r = BrokerLane.exec(script)
        if (!r.ok) return emptyList()
        return r.stdout.lineSequence().mapNotNull { line ->
            val parts = line.trim().split(Regex("\\s+"))
            if (parts.size < 4) return@mapNotNull null
            val cpu = Regex("cpu(\\d+)").find(parts[0])?.groupValues?.get(1)
                ?.toIntOrNull() ?: return@mapNotNull null
            val min = parts[2].toLongOrNull() ?: return@mapNotNull null
            val max = parts[3].toLongOrNull() ?: return@mapNotNull null
            CpuGovernor(cpu, parts[1], min, max)
        }.toList()
    }

    /**
     * Stage a governor choice: returns the locked refusal (uid 0)
     * plus the chosen-vs-reported line. Zero writes, always — on
     * this phone Toolbox is locked here too, and Omni does not fake
     * a write it cannot make.
     */
    fun chooseGovernor(chosen: String): ApplyResult {
        val cpus = readGovernors()
        val plan = ExtraSettingsCore.planGovernor(chosen, cpus)
        if (plan.alreadyThere) {
            val verdict = ExtraSettingsCore.governorVerdict(chosen, cpus)
            return ApplyResult(true, "Already there. ${verdict.line}")
        }
        val verdict = ExtraSettingsCore.governorVerdict(chosen, cpus)
        return ApplyResult(false, "${plan.refusal} ${verdict.line}")
    }

    // ---------- card summary ----------

    /** Entry chips from live readback (DNS + animations + doze). */
    fun summaryChips(): List<String> = ExtraSettingsCore.summaryChips(
        PrivateDns.read(), readAnim(), readDozeState()
    )

    fun organLine(): String = summaryChips().joinToString(" · ")
}
