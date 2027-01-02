import com.zachery.omnidevient.absorb.history.HistoryLedgerCore
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.CensusFile
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.Order
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.Grade
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.FileType
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.MechanismRecord
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.ParityCheck
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.ClaimClass
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.censusVerdict
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.reconcile
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.gradeCounts
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.mechanismGaps
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.gradeCeiling
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.mayRetire
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.claimViolations
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.afterSurfaceRound
import com.zachery.omnidevient.absorb.history.HistoryLedgerCore.isStale

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name"); println("ok: $name")
}

fun main() {
    val files = listOf(
        CensusFile("~/a.md", "2026-12-15", FileType.ORDER, 3),
        CensusFile("~/b.kt", "2026-12-16", FileType.CODE, 1),
        CensusFile("~/c.md", "2026-12-16", FileType.GENERATED, 588))
    val v = censusVerdict(files)
    check("census dropped=0", v.droppedZero && v.total == 3 && v.classified == 3)
    check("census duplicate caught",
        !censusVerdict(files + files[0]).droppedZero)
    check("census blank dropped counted",
        censusVerdict(listOf(CensusFile("", "", FileType.REPORT, 1))).dropped == 1)

    val orders = listOf(
        Order("O1", "2026-11-19", "parity", "src.md", Grade.PARTIAL, "src/x.kt", "client half"),
        Order("O2", "2026-12-22", "widget", "q.md", Grade.DESIGN_ONLY, "q.md", "no code"),
        Order("O3", "2026-12-23", "clone", "d.md", Grade.MISSING, "", "consent tap"))
    check("reconcile clean", reconcile(orders).isEmpty())
    check("reconcile missing evidence caught",
        reconcile(listOf(orders[0].copy(evidenceFile = ""))).isNotEmpty())
    check("reconcile missing blocker caught",
        reconcile(listOf(orders[2].copy(blocker = ""))).isNotEmpty())
    check("grade counts", gradeCounts(orders)[Grade.PARTIAL] == 1)

    val rec = MechanismRecord("Toolbox", "7.22.1", "tap", "settings key",
        "write specifier then mode, readback", "shell uid 2000", "Settings.Global",
        "broker down fails loud", "rundown s1", "proprietary: mechanism only",
        "apply/readback/revert")
    check("mechanism record complete", mechanismGaps(rec).isEmpty())
    check("taxonomy is not mechanism",
        mechanismGaps(rec.copy(algorithm = "borrow the taxonomy")).isNotEmpty())
    check("gpl licence must state mechanism-only",
        mechanismGaps(rec.copy(licence = "GPL-3.0")).isNotEmpty())

    val host = listOf(ParityCheck("a", true, hostPassed = true, devicePassed = false))
    check("host caps PARTIAL", gradeCeiling(host, specified = true) == Grade.PARTIAL)
    check("device+defined-first EXACT",
        gradeCeiling(listOf(ParityCheck("a", true, true, true)), true) == Grade.EXACT)
    check("device but checklist late caps PARTIAL",
        gradeCeiling(listOf(ParityCheck("a", false, true, true)), true) == Grade.PARTIAL)
    check("no checks specified DESIGN_ONLY",
        gradeCeiling(emptyList(), specified = true) == Grade.DESIGN_ONLY)
    check("no checks unspecified MISSING",
        gradeCeiling(emptyList(), specified = false) == Grade.MISSING)
    check("retire only EXACT+proof",
        mayRetire(Grade.EXACT, true) && !mayRetire(Grade.PARTIAL, true) &&
        !mayRetire(Grade.EXACT, false))
    check("claim without grade caught",
        claimViolations("Hands absorbed. Sensor organ PARTIAL, host only.").size == 1)
    check("surface round never raises grade",
        afterSurfaceRound(Grade.DESIGN_ONLY) == Grade.DESIGN_ONLY)
    check("phone state stale after 7d",
        isStale(ClaimClass.PHONE_STATE, 8) && !isStale(ClaimClass.PHONE_STATE, 7))
    check("static history never stale", !isStale(ClaimClass.STATIC_HISTORY, 100000))
    println("HistoryLedgerCoreTest: ALL PASS")
}
