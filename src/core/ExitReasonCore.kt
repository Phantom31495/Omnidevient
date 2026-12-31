package com.zachery.omnidevient.core

/**
 * Pure exit-reason mapping (Android 17 QPR2, SDK 37.2).
 * No Android imports: host-testable.
 *
 * QPR2 adds REASON_MEMORY_LIMITER (17) and REASON_ANOMALY (18).
 * On Android 17.0/QPR1 a Memory Limiter kill arrived as
 * REASON_OTHER (10) with "MemoryLimiter:AnonSwap" in the
 * description — that fallback stays, so older builds still name
 * the kill correctly. Codes are ApplicationExitInfo constants;
 * 17/18 are numeric literals because the compile SDK (35) does
 * not declare them yet.
 */
object ExitReasonCore {

    const val REASON_MEMORY_LIMITER = 17
    const val REASON_ANOMALY = 18

    data class Verdict(
        val name: String,
        val memoryLimiter: Boolean,
        val anomaly: Boolean,
        val explanation: String
    )

    fun classify(reason: Int, description: String?): Verdict {
        val desc = description ?: ""
        if (reason == REASON_MEMORY_LIMITER ||
            (reason == 10 && desc.contains("MemoryLimiter"))
        ) {
            return Verdict(
                "REASON_MEMORY_LIMITER", memoryLimiter = true, anomaly = false,
                "Killed by the Android 17 Memory Limiter (app memory limit for this device's RAM)."
            )
        }
        if (reason == REASON_ANOMALY) {
            return Verdict(
                "REASON_ANOMALY", memoryLimiter = false, anomaly = true,
                "Killed by a system resource anomaly rule (e.g. file-descriptor, thread, or binder leak)."
            )
        }
        val name = when (reason) {
            0 -> "REASON_UNKNOWN"
            1 -> "REASON_EXIT_SELF"
            2 -> "REASON_SIGNALED"
            3 -> "REASON_LOW_MEMORY"
            4 -> "REASON_CRASH"
            5 -> "REASON_CRASH_NATIVE"
            6 -> "REASON_ANR"
            7 -> "REASON_INITIALIZATION_FAILURE"
            8 -> "REASON_PERMISSION_CHANGE"
            9 -> "REASON_EXCESSIVE_RESOURCE_USAGE"
            10 -> "REASON_OTHER"
            11 -> "REASON_USER_REQUESTED"
            12 -> "REASON_USER_STOPPED"
            13 -> "REASON_DEPENDENCY_DIED"
            14 -> "REASON_FREEZER"
            15 -> "REASON_PACKAGE_STATE_CHANGE"
            16 -> "REASON_PACKAGE_UPDATED"
            else -> "REASON_UNRECOGNIZED_$reason"
        }
        val explanation = when (reason) {
            3 -> "Killed for low memory (LMK), not the Memory Limiter."
            6 -> "Killed after an ANR."
            14 -> "Killed while frozen in the cached-app freezer."
            11, 12 -> "Stopped at the user's request."
            16 -> "Process ended because the package was updated."
            else -> "Platform exit reason $name."
        }
        return Verdict(name, memoryLimiter = false, anomaly = false, explanation)
    }

    /** One JSONL record; caller supplies already-escaped strings. */
    fun recordJson(
        timestampMs: Long, pid: Int, reason: Int, subreason: Int,
        status: Int, importance: Int, pssKb: Long, rssKb: Long,
        processName: String, description: String?, recordedAtMs: Long
    ): String {
        val v = classify(reason, description)
        fun esc(s: String) = s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r")
        return "{" +
            "\"exitTimestampMs\":$timestampMs,\"recordedAtMs\":$recordedAtMs," +
            "\"pid\":$pid,\"process\":\"${esc(processName)}\"," +
            "\"reason\":$reason,\"reasonName\":\"${v.name}\"," +
            "\"memoryLimiter\":${v.memoryLimiter},\"anomaly\":${v.anomaly}," +
            "\"subreason\":$subreason,\"status\":$status," +
            "\"importance\":$importance,\"pssKb\":$pssKb,\"rssKb\":$rssKb," +
            "\"description\":\"${esc(description ?: "")}\"," +
            "\"explanation\":\"${esc(v.explanation)}\"}"
    }
}
