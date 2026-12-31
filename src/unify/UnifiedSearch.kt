package com.zachery.omnidevient.unify

/**
 * UNIFIED SEARCH — slice U-L1 of launcher/keyboard unification
 * (2026-12-15, Zachary's order: pull all launchers/keyboards into
 * one corresponding whole; function-parity law).
 *
 * Mechanism absorbed from Nexus OS Home logic/Search.kt (house
 * code): score bands exact > title-prefix > word-prefix >
 * substring > keyword-prefix > keyword-substring > subsequence,
 * ties by shorter label then alphabetical — deterministic order.
 * Omni HOME law merged in: [excludePkg] (our own package) never
 * appears, as RoleLogic.filterApps already enforced.
 *
 * Pure logic, no Android imports: tests/UnifiedSearchTest.kt
 * proves parity headless before HomeActivity adopts it. Adoption
 * (wiring into roles/HomeActivity) is a separate gated slice —
 * this file landing changes no shipped behavior by itself.
 */
object UnifiedSearch {

    data class Entry(
        val label: String,
        val pkg: String,
        val keywords: List<String> = emptyList()
    )

    fun score(query: String, entry: Entry): Int {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return 0
        val title = entry.label.lowercase()
        return when {
            title == q -> 1000
            title.startsWith(q) -> 800 - (title.length - q.length)
            title.split(' ', '-', '_').any { it.startsWith(q) } -> 600
            title.contains(q) -> 400 - title.indexOf(q)
            entry.keywords.any { it.lowercase().startsWith(q) } -> 300
            entry.keywords.any { it.lowercase().contains(q) } -> 200
            isSubsequence(q, title) -> 100
            else -> 0
        }
    }

    fun rank(
        query: String,
        entries: List<Entry>,
        limit: Int = 12,
        excludePkg: String? = null
    ): List<Entry> {
        if (query.trim().isEmpty()) return emptyList()
        return entries
            .filter { it.pkg != excludePkg }
            .map { it to score(query, it) }
            .filter { it.second > 0 }
            .sortedWith(
                compareByDescending<Pair<Entry, Int>> { it.second }
                    .thenBy { it.first.label.length }
                    .thenBy { it.first.label.lowercase() }
            )
            .take(limit)
            .map { it.first }
    }

    /** Best single match; null when nothing scores. */
    fun best(query: String, entries: List<Entry>, excludePkg: String? = null): Entry? =
        rank(query, entries, limit = 1, excludePkg = excludePkg).firstOrNull()

    fun isSubsequence(needle: String, haystack: String): Boolean {
        var i = 0
        for (c in haystack) {
            if (i < needle.length && c == needle[i]) i++
        }
        return i == needle.length
    }
}
