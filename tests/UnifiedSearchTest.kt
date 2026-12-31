import com.zachery.omnidevient.unify.UnifiedSearch

/**
 * Parity test for slice U-L1: Nexus OS Home type-ahead ranking
 * (logic/Search.kt score bands) absorbed into Omni HOME search.
 * Expectations mirror nexus-os-home/test/TestMain.kt search checks —
 * same inputs, same verdicts. Function parity, not resemblance.
 */
private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    val apps = listOf(
        UnifiedSearch.Entry("Termux", "com.termux"),
        UnifiedSearch.Entry("Telegram", "org.telegram"),
        UnifiedSearch.Entry("Camera", "com.camera"),
        UnifiedSearch.Entry("Clock", "com.clock"),
        UnifiedSearch.Entry("Omnidevient", "com.zachery.omnidevient",
            keywords = listOf("omni", "assistant")),
        UnifiedSearch.Entry("Developer Options", "com.settings.dev")
    )

    check("empty query ranks nothing", UnifiedSearch.rank("", apps).isEmpty())
    check("prefix beats substring",
        UnifiedSearch.rank("te", apps).first().label in listOf("Termux", "Telegram"))
    check("exact title wins", UnifiedSearch.rank("camera", apps).first().label == "Camera")
    check("word-prefix matches",
        UnifiedSearch.rank("opt", apps).any { it.label.contains("Options") })
    check("keyword alias matches",
        UnifiedSearch.rank("omni", apps).any { it.label == "Omnidevient" })
    check("subsequence matches",
        UnifiedSearch.rank("tmx", apps).any { it.label == "Termux" })
    check("no match is empty", UnifiedSearch.rank("zzzzqq", apps).isEmpty())
    check("limit honored", UnifiedSearch.rank("c", apps, limit = 2).size <= 2)
    check("best returns top", UnifiedSearch.best("term", apps)?.label == "Termux")
    check("best null on no match", UnifiedSearch.best("qqzz", apps) == null)
    check("case insensitive", UnifiedSearch.rank("CAMERA", apps).first().label == "Camera")
    check("scores ordered prefix>substring",
        UnifiedSearch.score("cam", apps[2]) > UnifiedSearch.score("ame", apps[2]))
    // Omni HOME law carried over from RoleLogic.filterApps: our own
    // package never appears in the launcher list (doors open Omni).
    check("own package excluded",
        UnifiedSearch.rank("omni", apps, excludePkg = "com.zachery.omnidevient")
            .none { it.pkg == "com.zachery.omnidevient" })
    check("deterministic tie-break",
        UnifiedSearch.rank("te", apps).map { it.label } ==
            UnifiedSearch.rank("te", apps.reversed()).map { it.label })

    println("UnifiedSearchTest: all passed")
}
