package com.zachery.omnidevient.absorb.history

/**
 * HISTORY LEDGER CORE — insides-doctrine gates as computing, not prose.
 * Orders: 2026-11-19 parity/function-not-card; 2026-12-15 insides doctrine
 * gates 1-7 (backward-first, mechanism record, code review, parity checklist
 * before build, grades, bones-before-skin, claim=grade, no retirement
 * before on-phone parity); 2026-12-16 dropped=0; 2026-12-23 history census
 * reconcile orders vs built in one fell swoop.
 * Pure Kotlin, no Android imports. Host-provable -> PARTIAL until wired
 * into the face/registry and proven on S24. Fresh house code; no
 * third-party code copied.
 */
object HistoryLedgerCore {

    enum class Grade { EXACT, PARTIAL, DESIGN_ONLY, MISSING }
    enum class FileType { ORDER, DESIGN, CODE, PROOF, REPORT, GENERATED, FALSE_POSITIVE }

    data class CensusFile(
        val path: String, val date: String, val type: FileType,
        val mentions: Int, val orderIds: List<String> = emptyList()
    )

    data class Order(
        val id: String, val date: String, val text: String,
        val sourceFile: String, val grade: Grade,
        val evidenceFile: String, val blocker: String = ""
    )

    /** Census completeness: every scanned hit classified exactly once. */
    data class CensusVerdict(
        val total: Int, val classified: Int, val dropped: Int,
        val duplicates: List<String>, val unclassified: List<String>,
        val byType: Map<FileType, Int>
    ) {
        val droppedZero: Boolean get() = dropped == 0 && duplicates.isEmpty()
    }

    fun censusVerdict(files: List<CensusFile>): CensusVerdict {
        val seen = HashMap<String, Int>()
        files.forEach { seen[it.path] = (seen[it.path] ?: 0) + 1 }
        val dups = seen.filterValues { it > 1 }.keys.sorted()
        val unclassified = files.filter { it.path.isBlank() || it.date.isBlank() }
            .map { it.path.ifBlank { "(blank)" } }
        val byType = files.groupingBy { it.type }.eachCount()
        return CensusVerdict(
            total = files.size,
            classified = files.size - unclassified.size,
            dropped = unclassified.size,
            duplicates = dups,
            unclassified = unclassified,
            byType = byType
        )
    }

    /** Every order reconciled: evidence required unless MISSING with blocker. */
    fun reconcile(orders: List<Order>): List<String> {
        val problems = mutableListOf<String>()
        val ids = HashSet<String>()
        for (o in orders) {
            if (!ids.add(o.id)) problems += "duplicate order id ${o.id}"
            if (o.text.isBlank()) problems += "${o.id}: blank order text"
            if (o.sourceFile.isBlank()) problems += "${o.id}: no source file"
            when (o.grade) {
                Grade.EXACT, Grade.PARTIAL, Grade.DESIGN_ONLY ->
                    if (o.evidenceFile.isBlank())
                        problems += "${o.id}: ${o.grade} without evidence file"
                Grade.MISSING ->
                    if (o.blocker.isBlank())
                        problems += "${o.id}: MISSING without exact blocker"
            }
            if (o.grade != Grade.EXACT && o.blocker.isBlank() && o.grade != Grade.PARTIAL)
                problems += "${o.id}: non-EXACT without named divergence/blocker"
        }
        return problems
    }

    fun gradeCounts(orders: List<Order>): Map<Grade, Int> =
        Grade.values().associateWith { g -> orders.count { it.grade == g } }

    // ---- Gate 2: mechanism extraction record, before synthesis ----
    data class MechanismRecord(
        val sourceApp: String, val sourceVersion: String,
        val inputs: String, val state: String, val algorithm: String,
        val privilegeRung: String, val persistence: String,
        val failureModes: String, val readWhere: String,
        val licence: String, val behaviorContract: String
    )

    /** Returns missing fields; empty = record complete. Taxonomy != mechanism. */
    fun mechanismGaps(r: MechanismRecord): List<String> {
        val fields = listOf(
            "sourceApp" to r.sourceApp, "sourceVersion" to r.sourceVersion,
            "inputs" to r.inputs, "state" to r.state, "algorithm" to r.algorithm,
            "privilegeRung" to r.privilegeRung, "persistence" to r.persistence,
            "failureModes" to r.failureModes, "readWhere" to r.readWhere,
            "licence" to r.licence, "behaviorContract" to r.behaviorContract
        )
        val gaps = fields.filter { it.second.isBlank() }.map { it.first }.toMutableList()
        val vague = listOf("taxonomy", "borrow the look", "same as app", "tbd")
        if (vague.any { r.algorithm.lowercase().contains(it) })
            gaps += "algorithm:vague-not-computing"
        if (r.licence.lowercase().contains("gpl") &&
            !r.licence.lowercase().contains("mechanism"))
            gaps += "licence:gpl-must-state-mechanism-only"
        return gaps
    }

    // ---- Gate 4/5: parity checklist + grade ceiling ----
    data class ParityCheck(
        val name: String, val definedBeforeBuild: Boolean,
        val hostPassed: Boolean, val devicePassed: Boolean,
        val differential: Boolean = false
    )

    /**
     * Grade ceiling from proof: no device proof -> at most PARTIAL;
     * no host proof and no device proof -> DESIGN_ONLY if specified,
     * else MISSING. Checklist defined after build caps at PARTIAL.
     */
    fun gradeCeiling(checks: List<ParityCheck>, specified: Boolean): Grade {
        if (checks.isEmpty()) return if (specified) Grade.DESIGN_ONLY else Grade.MISSING
        val allDevice = checks.all { it.devicePassed }
        val allHost = checks.all { it.hostPassed || it.devicePassed }
        val definedFirst = checks.all { it.definedBeforeBuild }
        return when {
            allDevice && definedFirst -> Grade.EXACT
            allHost -> Grade.PARTIAL
            specified -> Grade.DESIGN_ONLY
            else -> Grade.MISSING
        }
    }

    /** Gate 5 retirement: source app retires only at EXACT on-phone parity. */
    fun mayRetire(grade: Grade, deviceProofFiled: Boolean): Boolean =
        grade == Grade.EXACT && deviceProofFiled

    // ---- Gate 7: claim words must carry grade ----
    private val claimWords = listOf("absorbed", "fully loaded", "shipped", "proven", "exact")

    /** Sentences using a claim word without a grade token are violations. */
    fun claimViolations(report: String): List<String> {
        val grades = listOf("EXACT", "PARTIAL", "DESIGN-ONLY", "DESIGN_ONLY", "MISSING")
        return report.split(Regex("(?<=[.!])\\s+|\\n"))
            .map { it.trim() }.filter { it.isNotEmpty() }
            .filter { s ->
                val low = s.lowercase()
                claimWords.any { low.contains(it) } && grades.none { s.contains(it) }
            }
    }

    /** Bones before skin: surface round never raises a grade. */
    fun afterSurfaceRound(before: Grade): Grade = before

    /** Verification-date expiry (AGENTS.md 2026-12-13): days by class. */
    enum class ClaimClass(val expiryDays: Int) {
        PHONE_STATE(7), SERVICE_ROUTE(2), ACCOUNT(30), STATIC_HISTORY(Int.MAX_VALUE)
    }

    fun isStale(cls: ClaimClass, ageDays: Int): Boolean = ageDays > cls.expiryDays
}
