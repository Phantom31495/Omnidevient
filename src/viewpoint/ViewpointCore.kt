package com.zachery.omnidevient.viewpoint

/**
 * VIEWPOINT CORE (Zachary's order, 2026-12-16 22:23 CST): every
 * selectable thing in Omni gets a dropdown populated from live
 * phone data AND a viewpoint pane showing exactly what is
 * selected — name, package/path/key, current value/state,
 * permission rung, what applying will do, readback after apply,
 * and a monitor line. No blind background buttons:
 * stage -> preview -> apply -> readback, visible in-app.
 *
 * Pure logic only (headless-testable). Live collectors live in
 * LivePicks.kt; rendering in ViewpointView.kt.
 */
object ViewpointCore {

    data class PickItem(
        val id: String,          // package / path / settings key / component
        val label: String,       // human name shown in the dropdown
        val detail: String,      // what this thing is
        val current: String,     // current value/state read live
        val rung: String,        // permission rung needed to change it
        val applyHint: String    // exactly what applying will do
    ) {
        val dropdownLine: String get() = if (label == id) label else "$label — $id"
    }

    val CATEGORIES: List<String> = listOf(
        "Apps (live packages)",
        "Permissions (declared on phone)",
        "Settings keys (current values)",
        "Roles & holders",
        "Accessibility services",
        "Overlays & notification listeners",
        "Keyboards (IMEs)",
        "Installers (who installed what)",
        "Running processes",
        "Files (Download / media)",
        "AppOps"
    )

    /** Searchable picker filter: every token must match label/id/detail/current. */
    fun filter(items: List<PickItem>, query: String): List<PickItem> {
        val tokens = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return items
        return items.filter { item ->
            val hay = "${item.label} ${item.id} ${item.detail} ${item.current}".lowercase()
            tokens.all { it in hay }
        }
    }

    /** The viewpoint pane text for one selection. Never hides the id. */
    fun preview(category: String, item: PickItem?, stagedValue: String): String {
        if (item == null) return "Nothing selected yet.\nPick from the dropdown above — every entry is read live from this phone."
        val sb = StringBuilder()
        // Novice-first consequence preview (2026-12-16): plain
        // language first — this is what is going to happen —
        // technical detail indented one level deeper.
        sb.append("This is what you're looking at: ").append(item.label).append('\n')
        sb.append("  Right now the phone says: ").append(item.current.ifEmpty { "(empty / unset)" }).append('\n')
        sb.append("  If you apply: ").append(item.applyHint).append('\n')
        sb.append("  Nothing changes until you tap Apply. Undo: stage the old value and apply again.\n")
        sb.append("VIEWPOINT — ").append(category).append('\n')
        sb.append("Name: ").append(item.label).append('\n')
        sb.append("ID: ").append(item.id).append('\n')
        sb.append("What it is: ").append(item.detail).append('\n')
        sb.append("Current state/value: ").append(item.current.ifEmpty { "(empty / unset)" }).append('\n')
        sb.append("Permission rung to change: ").append(item.rung).append('\n')
        sb.append("Applying will: ").append(item.applyHint).append('\n')
        if (stagedValue.isNotEmpty()) {
            sb.append("STAGED (not applied yet): ").append(stagedValue).append('\n')
            sb.append("Preview: ").append(item.current.ifEmpty { "(unset)" })
                .append("  ->  ").append(stagedValue).append('\n')
        } else {
            sb.append("Nothing staged. Type a value (settings) or tap Apply for the named action.\n")
        }
        return sb.toString().trimEnd()
    }

    /** Readback verdict: applied value vs re-read value. Exact match only. */
    fun readbackVerdict(staged: String, reread: String): String = when {
        staged.isEmpty() -> "READBACK: nothing was staged, nothing applied."
        reread == staged -> "READBACK OK: phone now reports '$reread' — matches staged '$staged'."
        else -> "READBACK MISMATCH: staged '$staged' but phone reports '$reread'. Not claimed as done."
    }

    /** Monitor line: one visible line proving the pane is watching live state. */
    fun monitorLine(category: String, count: Int, selectedId: String?, clock: String, extra: String): String =
        "MONITOR $clock · $category · $count live entries" +
            (if (selectedId != null) " · watching $selectedId" else " · nothing selected") +
            (if (extra.isNotEmpty()) " · $extra" else "")

    /** Completeness guard: categories in == categories handled, dropped = 0. */
    fun coverage(handled: Collection<String>): String {
        val missing = CATEGORIES.filter { it !in handled }
        return "categories=${CATEGORIES.size} handled=${handled.size} missing=${missing.size}" +
            if (missing.isEmpty()) " dropped=0" else " MISSING: ${missing.joinToString(", ")}"
    }
}
