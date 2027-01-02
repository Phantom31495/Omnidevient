import com.zachery.omnidevient.core.ExitReasonCore

fun check(cond: Boolean, msg: String) {
    if (!cond) throw AssertionError("FAIL: $msg")
    println("ok: $msg")
}

fun main() {
    // QPR2 dedicated codes
    var v = ExitReasonCore.classify(17, null)
    check(v.memoryLimiter && v.name == "REASON_MEMORY_LIMITER", "reason 17 = Memory Limiter")
    v = ExitReasonCore.classify(18, "fd leak")
    check(v.anomaly && v.name == "REASON_ANOMALY", "reason 18 = anomaly")

    // 17.0/QPR1 fallback: REASON_OTHER + description
    v = ExitReasonCore.classify(10, "MemoryLimiter:AnonSwap limit exceeded")
    check(v.memoryLimiter && v.name == "REASON_MEMORY_LIMITER", "OTHER+MemoryLimiter desc = Memory Limiter")
    v = ExitReasonCore.classify(10, "something else")
    check(!v.memoryLimiter && v.name == "REASON_OTHER", "OTHER plain stays OTHER")

    // Neighbours must not be misread as limiter/anomaly
    v = ExitReasonCore.classify(3, null)
    check(!v.memoryLimiter && v.name == "REASON_LOW_MEMORY", "low memory is not limiter")
    v = ExitReasonCore.classify(6, null)
    check(v.name == "REASON_ANR" && !v.anomaly, "ANR named")
    v = ExitReasonCore.classify(14, null)
    check(v.name == "REASON_FREEZER", "freezer named")
    v = ExitReasonCore.classify(99, null)
    check(v.name == "REASON_UNRECOGNIZED_99", "unknown future code preserved")

    // Record shape carries every field the report promises
    val json = ExitReasonCore.recordJson(
        1000L, 4242, 17, 0, 9, 100, 12345L, 23456L,
        "com.zachery.omnidevient", "limit \"hit\"\n", 2000L)
    check(json.contains("\"reasonName\":\"REASON_MEMORY_LIMITER\""), "json names limiter")
    check(json.contains("\"memoryLimiter\":true"), "json limiter flag")
    check(json.contains("\"subreason\":0") && json.contains("\"status\":9"), "json subreason/status")
    check(json.contains("\\\"hit\\\""), "json escapes quotes")
    check(!json.contains("\n"), "json single line")

    println("ExitReasonCoreTest: ALL PASS")
}
