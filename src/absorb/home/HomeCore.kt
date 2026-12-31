package com.zachery.omnidevient.absorb.home

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/**
 * UNIFIED HOME CORE — Nexus OS Home + Omnidevient Home = ONE app
 * (Zachary, 2026-12-23). Pure logic, no Android imports: the
 * headless suite (tests/HomeCoreTest.kt) proves every decision
 * before the face obeys it on device. Grade: PARTIAL (host-proven
 * logic; on-phone HOME proof is Zachary's tap + coordinator
 * integration — see WIDGET-REMOVAL-PATCH-PLAN.md).
 *
 * One-app law encoded here:
 *  - There is exactly ONE HOME component in ONE package
 *    ([HOME_COMPONENT] in [PKG]). Nexus is a FACE of Omni, not a
 *    second APK, not a second launcher entry. The Nexus package
 *    ([NEXUS_PKG]) is absorbed: its apps/surfaces merge into the
 *    Omni catalog and its own launcher entry is hidden from the
 *    grid (it must never offer to launch the old second Home).
 *  - Declaring is code; holding HOME is Zachary's tap in
 *    Settings. Nothing here requests a role or writes a default
 *    (same law as roles/RoleLogic.kt).
 *  - NO floating widgets. The Sense pill and the MousePad overlay
 *    are REMOVED (cursor didn't move). Their useful organs live
 *    INSIDE this Home activity instead: the Sense rings become
 *    the in-activity ring drawer ([RingDrawer]), quick toggles
 *    and search chips are Home rows. [FloatingWidgetPolicy] is
 *    the single choke point every attach path must consult, and
 *    it always says no.
 *
 * Mechanisms absorbed (house code, fresh synthesis):
 *  - Nexus HomeActivity (925 lines): clock/status, search field,
 *    command grid, drawer, dock, prospects/widgets cards ->
 *    [grid]/[dock]/[search]/[Chip] model below.
 *  - Nexus logic/LauncherFusion.kt: dock/drawer/recent/ranked
 *    search/badges/clone routing -> [recents], [search] scoring,
 *    [AppItem.badge], [routeFor].
 *  - Omni roles/HomeActivity.kt (199 lines): clock, two doors,
 *    searchable app list -> doors are pinned [AppItem]s, list is
 *    the drawer grid.
 *  - Omni sense/SenseGeometry INNER/OUTER + SenseActions middle
 *    ring: ring drawer segments ([RingDrawer.defaultRings]),
 *    minus cat:mouse — the MousePad category dies with the pad.
 */
object HomeCore {

    const val PKG = "com.zachery.omnidevient"
    const val NEXUS_PKG = "com.nexusos.home"

    /** The one and only HOME component of the unified app. */
    const val HOME_COMPONENT = "$PKG/.roles.HomeActivity"

    /** Hands-first floor: no Home target smaller than this (dp). */
    const val TOUCH_MIN_DP = 56

    // ---------------- catalog ----------------

    enum class Kind { APP, OMNI_DOOR, CLONE, GAME, DEV, AGENT, SYSTEM, FOLDER }

    /**
     * One launchable thing on Home. [id] is stable across
     * restarts: "pkg/cls" for apps, "door:<name>" for Omni doors,
     * "folder:<name>" for folders.
     */
    data class AppItem(
        val id: String,
        val label: String,
        val pkg: String,
        val cls: String = "",
        val kind: Kind = Kind.APP,
        val pinned: Boolean = false,
        val usage: Int = 0,
        val lastUsedMs: Long = 0L,
        val badge: Int = 0,
        val workspace: String? = null,
        val folderId: String? = null
    ) {
        val component: String get() = if (cls.isEmpty()) pkg else "$pkg/$cls"
    }

    data class Folder(
        val id: String,
        val label: String,
        val itemIds: List<String> = emptyList()
    )

    /**
     * Merge the Nexus catalog and the Omni catalog into ONE.
     * Dedupe by component (Omni copy wins — it is the surviving
     * app), drop both Home entries themselves (Home never lists
     * Home), keep the richer usage/badge facts from either side.
     */
    fun mergeCatalogs(nexus: List<AppItem>, omni: List<AppItem>): List<AppItem> {
        val byComponent = LinkedHashMap<String, AppItem>()
        for (item in nexus + omni) {
            if (item.pkg == PKG && item.cls.endsWith("HomeActivity")) continue
            if (item.pkg == NEXUS_PKG && item.cls.endsWith("HomeActivity")) continue
            val prev = byComponent[item.component]
            byComponent[item.component] = if (prev == null) item else prev.copy(
                label = item.label.ifBlank { prev.label },
                pinned = prev.pinned || item.pinned,
                usage = maxOf(prev.usage, item.usage),
                lastUsedMs = maxOf(prev.lastUsedMs, item.lastUsedMs),
                badge = maxOf(prev.badge, item.badge),
                folderId = item.folderId ?: prev.folderId
            )
        }
        return byComponent.values.toList()
    }

    /** Clone/workspace routing (LauncherFusion.route, absorbed). */
    fun routeFor(item: AppItem): String =
        if (item.kind == Kind.CLONE && item.workspace != null)
            "workspace:${item.workspace}/${item.pkg}"
        else "main:${item.component}"

    /** Badge counts clamp at 99, zero/negative badges disappear. */
    fun badgeLabel(count: Int): String? = when {
        count <= 0 -> null
        count > 99 -> "99+"
        else -> count.toString()
    }

    // ---------------- grid / dock / drawer ----------------

    data class GridSpec(val columns: Int, val rowsPerPage: Int) {
        init {
            require(columns in 3..6) { "columns $columns outside 3..6" }
            require(rowsPerPage in 3..8) { "rowsPerPage $rowsPerPage outside 3..8" }
        }
        val pageSize: Int get() = columns * rowsPerPage
    }

    /** Default hands-first grid: 4 wide, big targets. */
    val DEFAULT_GRID = GridSpec(columns = 4, rowsPerPage = 5)

    /**
     * Order the home grid: pinned first (in pinned order), then
     * most-used, then alphabetical. Folder members do not appear
     * loose on the grid; the folder itself does.
     */
    fun gridOrder(items: List<AppItem>, folders: List<Folder>): List<AppItem> {
        val inFolder = folders.flatMap { it.itemIds }.toSet()
        val loose = items.filter { it.id !in inFolder && it.folderId == null }
        val folderItems = folders.map { f ->
            AppItem(id = f.id, label = f.label, pkg = PKG, kind = Kind.FOLDER,
                usage = f.itemIds.size)
        }
        return (loose + folderItems).sortedWith(
            compareByDescending<AppItem> { it.pinned }
                .thenByDescending { it.usage }
                .thenBy { it.label.lowercase() }
        )
    }

    /** Split an ordered grid into pages; never an empty last page. */
    fun pages(ordered: List<AppItem>, spec: GridSpec = DEFAULT_GRID): List<List<AppItem>> =
        if (ordered.isEmpty()) listOf(emptyList())
        else ordered.chunked(spec.pageSize)

    /** Cell (page,row,col) for a flat index — view + a11y order. */
    fun cellOf(index: Int, spec: GridSpec = DEFAULT_GRID): Triple<Int, Int, Int> {
        require(index >= 0) { "negative index" }
        val page = index / spec.pageSize
        val within = index % spec.pageSize
        return Triple(page, within / spec.columns, within % spec.columns)
    }

    /** Dock: pinned doors first, hard cap, Omni door always present. */
    fun dock(items: List<AppItem>, max: Int = 5): List<AppItem> {
        val pinned = items.filter { it.pinned }
            .sortedWith(compareByDescending<AppItem> { it.kind == Kind.OMNI_DOOR }
                .thenByDescending { it.usage }
                .thenBy { it.label.lowercase() })
        val omniDoor = pinned.firstOrNull { it.kind == Kind.OMNI_DOOR }
            ?: AppItem(id = "door:omni", label = "Omni", pkg = PKG,
                cls = ".face.MainActivity", kind = Kind.OMNI_DOOR, pinned = true)
        val rest = pinned.filter { it.id != omniDoor.id }
        return (listOf(omniDoor) + rest).take(max.coerceAtLeast(1))
    }

    /** Drawer: everything, alphabetical, optional workspace filter. */
    fun drawer(items: List<AppItem>, workspace: String? = null): List<AppItem> =
        items.filter { workspace == null || it.workspace == workspace }
            .sortedBy { it.label.lowercase() }

    // ---------------- folders ----------------

    /** Create a folder from two items (drag-onto-icon gesture). */
    fun makeFolder(a: AppItem, b: AppItem, existing: List<Folder>): Folder {
        require(a.id != b.id) { "folder needs two distinct items" }
        val base = "folder:" + listOf(a.id, b.id).sorted().joinToString("+")
        var id = base
        var n = 2
        while (existing.any { it.id == id }) id = "$base#${n++}"
        return Folder(id = id, label = "Folder", itemIds = listOf(a.id, b.id))
    }

    fun folderAdd(folder: Folder, itemId: String): Folder =
        if (itemId in folder.itemIds) folder
        else folder.copy(itemIds = folder.itemIds + itemId)

    /** Removing the last-but-one member dissolves the folder. */
    fun folderRemove(folder: Folder, itemId: String): Folder? {
        val left = folder.itemIds - itemId
        return if (left.size < 2) null else folder.copy(itemIds = left)
    }

    fun folderRename(folder: Folder, label: String): Folder =
        folder.copy(label = label.trim().ifBlank { folder.label }.take(24))

    /** Items of a folder in stored order; missing ids skipped, never invented. */
    fun folderItems(folder: Folder, items: List<AppItem>): List<AppItem> {
        val byId = items.associateBy { it.id }
        return folder.itemIds.mapNotNull { byId[it] }
    }

    // ---------------- recents ----------------

    /**
     * Recents row: most-recently-used first, deduped, Home and
     * never-used items excluded, capped. Ties break by usage
     * then label so the row is stable between renders.
     */
    fun recents(items: List<AppItem>, max: Int = 8): List<AppItem> =
        items.filter { it.lastUsedMs > 0 && it.kind != Kind.FOLDER }
            .distinctBy { it.component }
            .sortedWith(compareByDescending<AppItem> { it.lastUsedMs }
                .thenByDescending { it.usage }
                .thenBy { it.label.lowercase() })
            .take(max.coerceAtLeast(0))

    /** Record a launch: usage+1, lastUsed=now. Pure — caller persists. */
    fun recordLaunch(item: AppItem, nowMs: Long): AppItem =
        item.copy(usage = item.usage + 1, lastUsedMs = nowMs)

    // ---------------- search + chips ----------------

    /** Search filter chips shown above the drawer. */
    enum class Chip(val label: String) {
        ALL("All"), RECENT("Recent"), PINNED("Pinned"),
        GAMES("Games"), DEV("Dev"), AGENTS("Agents"), SYSTEM("System")
    }

    fun chipFilter(items: List<AppItem>, chip: Chip): List<AppItem> = when (chip) {
        Chip.ALL -> items
        Chip.RECENT -> recents(items, max = Int.MAX_VALUE)
        Chip.PINNED -> items.filter { it.pinned }
        Chip.GAMES -> items.filter { it.kind == Kind.GAME }
        Chip.DEV -> items.filter { it.kind == Kind.DEV }
        Chip.AGENTS -> items.filter { it.kind == Kind.AGENT || it.kind == Kind.OMNI_DOOR }
        Chip.SYSTEM -> items.filter { it.kind == Kind.SYSTEM }
    }

    /** Chips that would show something, ALL always first. */
    fun visibleChips(items: List<AppItem>): List<Chip> =
        Chip.values().filter { it == Chip.ALL || chipFilter(items, it).isNotEmpty() }

    /**
     * Ranked search (LauncherFusion.search + RoleLogic.filterApps
     * absorbed): exact label > prefix > word-prefix > substring >
     * package substring > subsequence. Usage breaks ties. Empty
     * query returns the chip-filtered drawer order.
     */
    fun search(items: List<AppItem>, query: String, chip: Chip = Chip.ALL): List<AppItem> {
        val pool = chipFilter(items, chip)
        val q = query.trim().lowercase()
        if (q.isEmpty()) return pool.sortedBy { it.label.lowercase() }
        fun score(item: AppItem): Int {
            val label = item.label.lowercase()
            return when {
                label == q -> 100
                label.startsWith(q) -> 80
                label.split(' ', '-', '_').any { it.startsWith(q) } -> 60
                label.contains(q) -> 40
                item.pkg.lowercase().contains(q) -> 20
                isSubsequence(q, label) -> 10
                else -> 0
            }
        }
        return pool.map { it to score(it) }
            .filter { it.second > 0 }
            .sortedWith(compareByDescending<Pair<AppItem, Int>> { it.second }
                .thenByDescending { it.first.usage }
                .thenBy { it.first.label.lowercase() })
            .map { it.first }
    }

    private fun isSubsequence(needle: String, hay: String): Boolean {
        var i = 0
        for (c in hay) if (i < needle.length && c == needle[i]) i++
        return i == needle.length
    }

    // ---------------- quick toggles ----------------

    /**
     * Quick-toggle model. A toggle NEVER writes a privileged
     * setting directly from Home: [action] is either an in-app
     * Omni switch the face applies itself, or a Settings panel /
     * screen intent Zachary's tap completes (same declared-not-
     * seized law as roles). State is read live by the face and
     * passed in; this core only decides words + next action.
     */
    data class Toggle(
        val id: String,
        val label: String,
        val on: Boolean,
        /** Settings action to open, or null for in-app toggles. */
        val settingsAction: String? = null
    ) {
        val stateWords: String get() = if (on) "On" else "Off"
        val needsSettingsTap: Boolean get() = settingsAction != null
    }

    val DEFAULT_TOGGLES: List<Toggle> = listOf(
        Toggle("wifi", "Wi-Fi", on = false,
            settingsAction = "android.settings.panel.action.WIFI"),
        Toggle("bluetooth", "Bluetooth", on = false,
            settingsAction = "android.settings.BLUETOOTH_SETTINGS"),
        Toggle("airplane", "Airplane", on = false,
            settingsAction = "android.settings.AIRPLANE_MODE_SETTINGS"),
        Toggle("dnd", "Do not disturb", on = false,
            settingsAction = "android.settings.ZEN_MODE_SETTINGS"),
        Toggle("torch", "Flashlight", on = false),
        Toggle("omni-watch", "Omni watch", on = false)
    )

    /** Flip an in-app toggle; a Settings toggle does not fake-flip. */
    fun toggleTapped(t: Toggle): Toggle =
        if (t.needsSettingsTap) t else t.copy(on = !t.on)

    /** Merge live-read states into the default toggle row. */
    fun withLiveStates(live: Map<String, Boolean>): List<Toggle> =
        DEFAULT_TOGGLES.map { t -> live[t.id]?.let { t.copy(on = it) } ?: t }

    // ---------------- ring drawer (Sense rings, in-Home) ----------------

    /**
     * The Sense radial, re-homed: rings render INSIDE the Home
     * activity as a drawer (long-press / ring button), never as
     * a floating overlay window. Segment ids keep the Sense
     * vocabulary so SenseActions.fireById stays the executor —
     * except cat:mouse, removed with the MousePad.
     */
    object RingDrawer {

        data class Segment(val id: String, val label: String, val ring: Int)

        /** Inner ring — the senses (SenseGeometry.INNER). */
        val INNER: List<Segment> = listOf(
            Segment("sense:look", "Look", 0),
            Segment("sense:listen", "Listen", 0),
            Segment("sense:note", "Note", 0),
            Segment("sense:ask", "Ask", 0)
        )

        /** Outer ring — categories (SenseGeometry.OUTER minus Mouse). */
        val OUTER: List<Segment> = listOf(
            Segment("cat:macros", "Macros", 2),
            Segment("cat:scripts", "Scripts", 2),
            Segment("cat:intents", "Intents", 2),
            Segment("cat:code", "Code", 2),
            Segment("cat:system", "System", 2)
            // cat:mouse REMOVED 2026-12-23 with the MousePad widget.
        )

        /**
         * Full ring set: inner + middle (learned shortcuts, ids
         * supplied by SenseActions.middleRing) + outer. Any
         * cat:mouse segment arriving from stale config is dropped
         * here — the drawer can never resurrect the pad.
         */
        fun rings(middle: List<Segment>): List<List<Segment>> = listOf(
            INNER,
            middle.filter { it.id != "cat:mouse" }.map { it.copy(ring = 1) },
            OUTER
        ).filter { it.isNotEmpty() }

        /**
         * Segment centre for drawing/hit-testing: ring radius in
         * dp from drawer centre, first segment at top, clockwise.
         * Radii keep every segment ≥ TOUCH_MIN_DP across at the
         * default drawer size.
         */
        fun segmentCentre(
            ring: Int, index: Int, countInRing: Int,
            centreX: Double, centreY: Double
        ): Pair<Double, Double> {
            require(countInRing > 0 && index in 0 until countInRing)
            val radius = when (ring) { 0 -> 64.0; 1 -> 124.0; else -> 184.0 }
            val angle = -Math.PI / 2 + 2 * Math.PI * index / countInRing
            return (centreX + radius * cos(angle)) to (centreY + radius * sin(angle))
        }

        /** Hit-test a tap: nearest segment centre within touch radius. */
        fun segmentAt(
            x: Double, y: Double, centreX: Double, centreY: Double,
            rings: List<List<Segment>>
        ): Segment? {
            var best: Segment? = null
            var bestDist = Double.MAX_VALUE
            for (ringSegs in rings) {
                ringSegs.forEachIndexed { i, seg ->
                    val (sx, sy) = segmentCentre(seg.ring, i, ringSegs.size, centreX, centreY)
                    val d = kotlin.math.hypot(x - sx, y - sy)
                    if (d < bestDist) { bestDist = d; best = seg }
                }
            }
            return if (bestDist <= TOUCH_MIN_DP / 2.0 + 8) best else null
        }

        /** Angle helper kept for the view's sweep animation. */
        fun angleDeg(x: Double, y: Double, centreX: Double, centreY: Double): Double {
            var deg = Math.toDegrees(atan2(y - centreY, x - centreX)) + 90.0
            if (deg < 0) deg += 360.0
            return deg
        }
    }

    // ---------------- floating-widget removal policy ----------------

    /**
     * THE removal choke point (Zachary 2026-12-23: Sense pill +
     * MousePad floating widgets REMOVED, cursor didn't move).
     * Every attach path — service connect, boot, update, deep
     * link, Forge toggle, ring category — must ask here first.
     * The answer is always no, for every trigger, forever, until
     * Zachary explicitly re-orders a floating widget. Persisted
     * enabled=true from an older build is forced off, never
     * honoured. See WIDGET-REMOVAL-PATCH-PLAN.md for the exact
     * file:line integration.
     */
    object FloatingWidgetPolicy {

        enum class Widget { SENSE_PILL, MOUSE_PAD }
        enum class Trigger {
            SERVICE_CONNECT, BOOT, UPDATE, DEEP_LINK, FORGE_TOGGLE,
            RING_CATEGORY, REATTACH, UNKNOWN
        }

        data class Decision(val attach: Boolean, val forcePersistedOff: Boolean, val reason: String)

        fun decide(widget: Widget, trigger: Trigger, persistedEnabled: Boolean): Decision =
            Decision(
                attach = false,
                forcePersistedOff = persistedEnabled,
                reason = "${widget.name} floating widget removed 2026-12-23; " +
                    "attach via ${trigger.name} denied" +
                    if (persistedEnabled) "; persisted enabled forced off" else ""
            )

        /** Deep links that used to summon widgets now land on Home. */
        fun deepLinkTarget(host: String?): String = when (host) {
            "pad", "watch", "home", "ring" -> "home"
            else -> "face"
        }
    }

    // ---------------- persistence codec ----------------

    /**
     * Line codec for Home state (folders, pins, usage, recents)
     * in the house JSON/JSONL-free spirit: one record per line,
     * tab-separated, labels escaped. The face owns the file;
     * this core owns the format, so it is headless-provable.
     * Format v1:
     *   pin\t<itemId>
     *   use\t<itemId>\t<usage>\t<lastUsedMs>
     *   folder\t<folderId>\t<label>\t<itemId,itemId,...>
     */
    object Codec {
        private fun esc(s: String): String =
            s.replace("\\", "\\\\").replace("\t", "\\t").replace("\n", "\\n")
        private fun unesc(s: String): String =
            s.replace("\\t", "\t").replace("\\n", "\n").replace("\\\\", "\\")

        fun encode(items: List<AppItem>, folders: List<Folder>): String {
            val out = StringBuilder()
            for (item in items) {
                if (item.pinned) out.append("pin\t").append(esc(item.id)).append('\n')
                if (item.usage > 0 || item.lastUsedMs > 0) {
                    out.append("use\t").append(esc(item.id)).append('\t')
                        .append(item.usage).append('\t').append(item.lastUsedMs).append('\n')
                }
            }
            for (f in folders) {
                out.append("folder\t").append(esc(f.id)).append('\t')
                    .append(esc(f.label)).append('\t')
                    .append(f.itemIds.joinToString(",") { esc(it) }).append('\n')
            }
            return out.toString()
        }

        data class Decoded(
            val pinnedIds: Set<String>,
            val usage: Map<String, Pair<Int, Long>>,
            val folders: List<Folder>
        )

        /** Tolerant decode: malformed lines skipped, never fatal. */
        fun decode(text: String): Decoded {
            val pins = mutableSetOf<String>()
            val usage = mutableMapOf<String, Pair<Int, Long>>()
            val folders = mutableListOf<Folder>()
            for (line in text.lineSequence()) {
                val parts = line.split('\t')
                when (parts.getOrNull(0)) {
                    "pin" -> parts.getOrNull(1)?.let { pins.add(unesc(it)) }
                    "use" -> {
                        val id = parts.getOrNull(1)?.let { unesc(it) } ?: continue
                        val u = parts.getOrNull(2)?.toIntOrNull() ?: continue
                        val t = parts.getOrNull(3)?.toLongOrNull() ?: continue
                        usage[id] = u to t
                    }
                    "folder" -> {
                        val id = parts.getOrNull(1)?.let { unesc(it) } ?: continue
                        val label = parts.getOrNull(2)?.let { unesc(it) } ?: "Folder"
                        val ids = parts.getOrNull(3)
                            ?.split(',')?.filter { it.isNotEmpty() }
                            ?.map { unesc(it) } ?: emptyList()
                        if (ids.size >= 2) folders.add(Folder(id, label, ids))
                    }
                }
            }
            return Decoded(pins, usage, folders)
        }

        /** Apply decoded state onto a fresh catalog read. */
        fun apply(items: List<AppItem>, decoded: Decoded): List<AppItem> =
            items.map { item ->
                val use = decoded.usage[item.id]
                item.copy(
                    pinned = item.pinned || item.id in decoded.pinnedIds,
                    usage = use?.first ?: item.usage,
                    lastUsedMs = use?.second ?: item.lastUsedMs
                )
            }
    }
}
