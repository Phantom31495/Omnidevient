package com.zachery.omnidevient.absorb.history

/**
 * WIDGET SPEC CORE — Create My Widget queue (Zachary tap 2026-12-21,
 * filed 2026-12-22, DESIGN-ONLY, nothing built): prompt -> viewpoint
 * selection -> declarative widget spec (layout + data bindings), stored
 * inspectable/versioned, preview before apply, readback after, reads only
 * granted scopes, no unseen actions. This is the spec computing half:
 * parse/validate/version/scope-check/compile a declarative spec.
 * Proprietary exemplar (Google Create My Widget) mechanism reimplemented
 * from the filed behavior contract only; no third-party code.
 * Host -> PARTIAL until S24 proof (describe -> widget appears, values
 * read back vs source, out-of-scope refused visibly, spec re-renders).
 */
object WidgetSpecCore {

    enum class Source { GMAIL, CALENDAR, SEARCH, SYSTEM, CLOCK, COUNTDOWN, TEXT }
    enum class TapAction { NONE, OPEN_APP, OPEN_VIEWPOINT, REFRESH }

    data class Binding(val source: Source, val query: String, val label: String)
    data class Spec(
        val id: String, val version: Int, val title: String,
        val cols: Int, val rows: Int, val bindings: List<Binding>,
        val refreshMinutes: Int, val tap: TapAction, val tapTarget: String = ""
    )

    data class Verdict(val ok: Boolean, val problems: List<String>)

    /** Android widget update floor is 30 min for periodic updates. */
    const val MIN_REFRESH_MINUTES = 30

    fun validate(spec: Spec, grantedScopes: Set<Source>): Verdict {
        val p = mutableListOf<String>()
        if (spec.id.isBlank() || !spec.id.all { it.isLetterOrDigit() || it == '-' || it == '_' })
            p += "id must be [A-Za-z0-9_-]+"
        if (spec.version < 1) p += "version must be >= 1"
        if (spec.title.isBlank()) p += "title blank"
        if (spec.cols !in 1..5) p += "cols ${spec.cols} outside 1..5"
        if (spec.rows !in 1..5) p += "rows ${spec.rows} outside 1..5"
        if (spec.bindings.isEmpty()) p += "no data bindings"
        if (spec.bindings.size > spec.cols * spec.rows * 2)
            p += "bindings ${spec.bindings.size} exceed cell capacity ${spec.cols * spec.rows * 2}"
        for (b in spec.bindings) {
            if (b.source !in grantedScopes)
                p += "out-of-scope source ${b.source} refused (not granted)"
            if (b.label.isBlank()) p += "binding ${b.source} label blank"
            if (b.source != Source.CLOCK && b.query.isBlank())
                p += "binding ${b.source} query blank"
        }
        if (spec.refreshMinutes != 0 && spec.refreshMinutes < MIN_REFRESH_MINUTES)
            p += "refresh ${spec.refreshMinutes}m below platform floor ${MIN_REFRESH_MINUTES}m (0=on-open only)"
        if (spec.tap != TapAction.NONE && spec.tap != TapAction.REFRESH && spec.tapTarget.isBlank())
            p += "tap ${spec.tap} without visible target"
        // No unseen actions: tap target must be a package or viewpoint id, never a shell command.
        if (spec.tapTarget.contains(" ") || spec.tapTarget.contains(";") ||
            spec.tapTarget.contains("|") || spec.tapTarget.contains("$"))
            p += "tap target looks like a command; refused"
        return Verdict(p.isEmpty(), p)
    }

    /** Versioned registry edit: edit bumps version, id immutable. */
    fun revise(spec: Spec, edit: (Spec) -> Spec): Spec {
        val edited = edit(spec)
        require(edited.id == spec.id) { "widget id immutable across versions" }
        return edited.copy(version = spec.version + 1)
    }

    /** Compile to a render plan: one cell slot per binding, row-major. */
    data class Cell(val row: Int, val col: Int, val binding: Binding)

    fun compile(spec: Spec): List<Cell> =
        spec.bindings.mapIndexed { i, b ->
            val perRow = maxOf(1, spec.cols)
            Cell(row = i / perRow, col = i % perRow, binding = b)
        }

    /** Readback verdict: rendered values vs source values, exact per label. */
    fun readbackOk(expected: Map<String, String>, rendered: Map<String, String>): Boolean =
        expected.isNotEmpty() && expected.all { (k, v) -> rendered[k] == v }

    // ---- inspectable text codec (registry storage, human-editable) ----
    fun encode(spec: Spec): String = buildString {
        appendLine("widget ${spec.id} v${spec.version}")
        appendLine("title=${spec.title}")
        appendLine("size=${spec.cols}x${spec.rows}")
        appendLine("refresh=${spec.refreshMinutes}")
        appendLine("tap=${spec.tap.name}:${spec.tapTarget}")
        spec.bindings.forEach { appendLine("bind ${it.source.name} | ${it.label} | ${it.query}") }
    }.trimEnd()

    fun decode(text: String): Spec? {
        var id = ""; var version = 0; var title = ""; var cols = 0; var rows = 0
        var refresh = 0; var tap = TapAction.NONE; var tapTarget = ""
        val bindings = mutableListOf<Binding>()
        for (raw in text.lines()) {
            val line = raw.trim(); if (line.isEmpty()) continue
            when {
                line.startsWith("widget ") -> {
                    val parts = line.split(" ")
                    if (parts.size != 3 || !parts[2].startsWith("v")) return null
                    id = parts[1]; version = parts[2].drop(1).toIntOrNull() ?: return null
                }
                line.startsWith("title=") -> title = line.drop(6)
                line.startsWith("size=") -> {
                    val xy = line.drop(5).split("x"); if (xy.size != 2) return null
                    cols = xy[0].toIntOrNull() ?: return null
                    rows = xy[1].toIntOrNull() ?: return null
                }
                line.startsWith("refresh=") -> refresh = line.drop(8).toIntOrNull() ?: return null
                line.startsWith("tap=") -> {
                    val rest = line.drop(4); val i = rest.indexOf(':')
                    if (i < 0) return null
                    tap = try { TapAction.valueOf(rest.substring(0, i)) } catch (e: Exception) { return null }
                    tapTarget = rest.substring(i + 1)
                }
                line.startsWith("bind ") -> {
                    val parts = line.drop(5).split("|").map { it.trim() }
                    if (parts.size != 3) return null
                    val src = try { Source.valueOf(parts[0]) } catch (e: Exception) { return null }
                    bindings += Binding(src, query = parts[2], label = parts[1])
                }
                else -> return null
            }
        }
        if (id.isBlank()) return null
        return Spec(id, version, title, cols, rows, bindings, refresh, tap, tapTarget)
    }
}
