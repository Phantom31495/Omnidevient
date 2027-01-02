import com.zachery.omnidevient.absorb.home.HomeCore

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

private fun app(
    label: String, pkg: String, cls: String = ".Main",
    kind: HomeCore.Kind = HomeCore.Kind.APP,
    pinned: Boolean = false, usage: Int = 0, lastUsedMs: Long = 0L,
    badge: Int = 0, workspace: String? = null
) = HomeCore.AppItem(
    id = "$pkg/$cls", label = label, pkg = pkg, cls = cls, kind = kind,
    pinned = pinned, usage = usage, lastUsedMs = lastUsedMs,
    badge = badge, workspace = workspace
)

fun main() {
    // ---- one app law ----
    check("one home component in omni package",
        HomeCore.HOME_COMPONENT == "com.zachery.omnidevient/.roles.HomeActivity")
    check("nexus package named for absorption",
        HomeCore.NEXUS_PKG == "com.nexusos.home")
    check("touch floor hands-first", HomeCore.TOUCH_MIN_DP >= 56)

    // ---- merge: Nexus + Omni catalogs become one ----
    val nexus = listOf(
        app("Nexus Home", HomeCore.NEXUS_PKG, ".HomeActivity"),
        app("Camera", "com.sec.camera", usage = 3, badge = 2),
        app("Termux", "com.termux", usage = 9)
    )
    val omni = listOf(
        app("Omni Home", HomeCore.PKG, ".roles.HomeActivity"),
        app("Camera", "com.sec.camera", usage = 7),
        app("Omni", HomeCore.PKG, ".face.MainActivity",
            kind = HomeCore.Kind.OMNI_DOOR, pinned = true)
    )
    val merged = HomeCore.mergeCatalogs(nexus, omni)
    check("both home entries dropped from grid", merged.none {
        it.cls.endsWith("HomeActivity") })
    check("duplicate component merged once",
        merged.count { it.pkg == "com.sec.camera" } == 1)
    check("merge keeps richer usage+badge",
        merged.first { it.pkg == "com.sec.camera" }.let { it.usage == 7 && it.badge == 2 })
    check("merged size", merged.size == 3)

    // ---- grid / pages / cells ----
    val many = (1..45).map { app("App%02d".format(it), "com.x.a$it", usage = it) }
    val ordered = HomeCore.gridOrder(many, emptyList())
    check("grid most-used first", ordered.first().label == "App45")
    val pages = HomeCore.pages(ordered)
    check("45 apps page 20/20/5",
        pages.map { it.size } == listOf(20, 20, 5))
    check("empty grid one empty page",
        HomeCore.pages(emptyList()) == listOf(emptyList<HomeCore.AppItem>()))
    check("cellOf first", HomeCore.cellOf(0) == Triple(0, 0, 0))
    check("cellOf page2", HomeCore.cellOf(20) == Triple(1, 0, 0))
    check("cellOf row/col", HomeCore.cellOf(6) == Triple(0, 1, 2))
    check("pinned beats usage", HomeCore.gridOrder(
        listOf(app("Popular", "com.x.p", usage = 99),
               app("Pinned", "com.x.q", pinned = true)), emptyList()
    ).first().label == "Pinned")

    // ---- dock ----
    val dock = HomeCore.dock(listOf(app("A", "com.x.a", pinned = true)))
    check("dock always carries omni door", dock.first().kind == HomeCore.Kind.OMNI_DOOR)
    check("dock capped", HomeCore.dock(
        (1..9).map { app("P$it", "com.x.p$it", pinned = true) }).size == 5)

    // ---- folders ----
    val a = app("Alpha", "com.x.alpha"); val b = app("Beta", "com.x.beta")
    val c = app("Gamma", "com.x.gamma")
    var folder = HomeCore.makeFolder(a, b, emptyList())
    check("folder holds two", folder.itemIds == listOf(a.id, b.id))
    folder = HomeCore.folderAdd(folder, c.id)
    folder = HomeCore.folderAdd(folder, c.id)
    check("folder add dedupes", folder.itemIds.size == 3)
    check("folder members leave loose grid",
        HomeCore.gridOrder(listOf(a, b, c), listOf(folder))
            .none { it.id == a.id || it.id == b.id || it.id == c.id })
    check("folder itself on grid",
        HomeCore.gridOrder(listOf(a, b, c), listOf(folder))
            .any { it.kind == HomeCore.Kind.FOLDER })
    val shrunk = HomeCore.folderRemove(folder, c.id)!!
    check("folder remove keeps two", shrunk.itemIds.size == 2)
    check("folder dissolves below two", HomeCore.folderRemove(shrunk, a.id) == null)
    check("folder rename blank keeps old",
        HomeCore.folderRename(folder, "  ").label == folder.label)
    check("folder items skip missing ids",
        HomeCore.folderItems(folder.copy(itemIds = folder.itemIds + "gone"),
            listOf(a, b, c)).size == 3)

    // ---- recents ----
    val rec = HomeCore.recents(listOf(
        app("Old", "com.x.old", lastUsedMs = 100, usage = 50),
        app("New", "com.x.new", lastUsedMs = 900),
        app("Never", "com.x.never"),
        app("Mid", "com.x.mid", lastUsedMs = 500)
    ))
    check("recents MRU order, never-used excluded",
        rec.map { it.label } == listOf("New", "Mid", "Old"))
    check("recordLaunch bumps usage+time",
        HomeCore.recordLaunch(a, 1234).let { it.usage == a.usage + 1 && it.lastUsedMs == 1234L })

    // ---- search + chips ----
    val pool = listOf(
        app("Camera", "com.sec.camera", usage = 1),
        app("Camcorder", "com.x.camcorder", usage = 9),
        app("Photo Editor", "com.x.photo"),
        app("Game One", "com.x.game", kind = HomeCore.Kind.GAME),
        app("Termux", "com.termux", kind = HomeCore.Kind.DEV, pinned = true)
    )
    check("search exact first",
        HomeCore.search(pool, "camera").first().label == "Camera")
    check("search prefix before substring",
        HomeCore.search(pool, "cam").map { it.label } == listOf("Camcorder", "Camera"))
    check("search package substring",
        HomeCore.search(pool, "termux").single().label == "Termux")
    check("search subsequence", HomeCore.search(pool, "cmr").isNotEmpty())
    check("search no match empty", HomeCore.search(pool, "zzzz").isEmpty())
    check("chip games", HomeCore.search(pool, "", HomeCore.Chip.GAMES)
        .map { it.label } == listOf("Game One"))
    check("chip pinned", HomeCore.chipFilter(pool, HomeCore.Chip.PINNED)
        .map { it.label } == listOf("Termux"))
    check("visible chips hide empty kinds",
        HomeCore.Chip.SYSTEM !in HomeCore.visibleChips(pool) &&
        HomeCore.Chip.ALL in HomeCore.visibleChips(pool))

    // ---- toggles: settings toggles never fake-flip ----
    val wifi = HomeCore.DEFAULT_TOGGLES.first { it.id == "wifi" }
    check("wifi needs settings tap", wifi.needsSettingsTap)
    check("settings toggle does not fake-flip", HomeCore.toggleTapped(wifi) == wifi)
    val torch = HomeCore.DEFAULT_TOGGLES.first { it.id == "torch" }
    check("in-app toggle flips", HomeCore.toggleTapped(torch).on != torch.on)
    check("live states merge",
        HomeCore.withLiveStates(mapOf("wifi" to true))
            .first { it.id == "wifi" }.on)

    // ---- ring drawer: Sense rings in-Home, Mouse gone ----
    val rings = HomeCore.RingDrawer.rings(listOf(
        HomeCore.RingDrawer.Segment("cat:mouse", "Mouse", 1),
        HomeCore.RingDrawer.Segment("shortcut:x", "X", 1)
    ))
    check("three rings", rings.size == 3)
    check("inner senses intact", rings[0].map { it.id } ==
        listOf("sense:look", "sense:listen", "sense:note", "sense:ask"))
    check("cat:mouse dropped everywhere",
        rings.flatten().none { it.id == "cat:mouse" })
    check("outer has no mouse", HomeCore.RingDrawer.OUTER.none { it.id == "cat:mouse" })
    val (tx, ty) = HomeCore.RingDrawer.segmentCentre(0, 0, 4, 200.0, 200.0)
    check("first inner segment at top", tx == 200.0 && ty == 136.0)
    check("hit-test finds top segment",
        HomeCore.RingDrawer.segmentAt(tx, ty, 200.0, 200.0, rings)?.id == "sense:look")
    check("hit-test centre is close, not a segment",
        HomeCore.RingDrawer.segmentAt(200.0, 200.0, 200.0, 200.0, rings) == null)

    // ---- floating widget removal policy: always no ----
    for (w in HomeCore.FloatingWidgetPolicy.Widget.values()) {
        for (t in HomeCore.FloatingWidgetPolicy.Trigger.values()) {
            val d = HomeCore.FloatingWidgetPolicy.decide(w, t, persistedEnabled = true)
            check("no attach $w via $t", !d.attach && d.forcePersistedOff)
        }
    }
    check("pad deep link lands home",
        HomeCore.FloatingWidgetPolicy.deepLinkTarget("pad") == "home")
    check("watch deep link lands home",
        HomeCore.FloatingWidgetPolicy.deepLinkTarget("watch") == "home")
    check("unknown deep link lands face",
        HomeCore.FloatingWidgetPolicy.deepLinkTarget("bogus") == "face")

    // ---- codec round-trip ----
    val items = listOf(
        a.copy(pinned = true, usage = 4, lastUsedMs = 999),
        b, c.copy(usage = 1, lastUsedMs = 5)
    )
    val encoded = HomeCore.Codec.encode(items, listOf(folder.copy(label = "Tools\tTab")))
    val decoded = HomeCore.Codec.decode(encoded + "garbage line\nuse\tbad\n")
    check("codec pins", decoded.pinnedIds == setOf(a.id))
    check("codec usage", decoded.usage[a.id] == (4 to 999L))
    check("codec folder label escapes",
        decoded.folders.single().label == "Tools\tTab")
    check("codec folder members", decoded.folders.single().itemIds == folder.itemIds)
    val applied = HomeCore.Codec.apply(listOf(a, b, c), decoded)
    check("codec apply restores pin+usage",
        applied.first { it.id == a.id }.let { it.pinned && it.usage == 4 })

    // ---- badges + clone routing ----
    check("badge hidden at zero", HomeCore.badgeLabel(0) == null)
    check("badge clamps", HomeCore.badgeLabel(150) == "99+")
    check("clone routes to workspace",
        HomeCore.routeFor(app("Arti", "com.x.arti",
            kind = HomeCore.Kind.CLONE, workspace = "arti"))
            .startsWith("workspace:arti/"))
    check("normal routes main", HomeCore.routeFor(a).startsWith("main:"))

    println("ALL HOME CORE TESTS PASSED")
}
