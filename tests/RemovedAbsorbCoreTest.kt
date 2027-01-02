import com.zachery.omnidevient.absorb.removed.*

var passed = 0
fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    passed++; println("ok $name")
}
fun main() {
    // DevBay
    val apps = listOf(
        DevBayCore.AppEntry("com.a.mail", "Mail", "Comms", 50, 3000),
        DevBayCore.AppEntry("com.b.chat", "Chat", "Comms", 90, 2000),
        DevBayCore.AppEntry("com.c.game", "Game", "", 10, 1000),
        DevBayCore.AppEntry("com.d.secret", "Secret", "Comms", 5, 4000, vaulted = true),
        DevBayCore.AppEntry("com.e.hidden", "Hidden", "Tools", 5, 5000, hidden = true))
    val secs = DevBayCore.sectionize(apps, listOf("Comms"))
    check("devbay sections order+other last", secs.map { it.title } == listOf("Comms", "Other"))
    check("devbay vaulted/hidden off home", secs.flatMap { it.apps }.none { it.vaulted || it.hidden })
    check("devbay section sort by launches", secs[0].apps.first().label == "Chat")
    check("devbay fuzzy prefix wins", DevBayCore.search(apps, "mai").first().app.label == "Mail")
    check("devbay fuzzy subsequence", DevBayCore.fuzzyScore("cht", "Chat") > 0)
    check("devbay fuzzy nomatch", DevBayCore.fuzzyScore("xyz", "Chat") == -1)
    check("devbay chip", DevBayCore.chipCommand("wifi") == DevBayCore.ChipCommand.TOGGLE_WIFI)
    check("devbay gesture codec", DevBayCore.decodeGestures(DevBayCore.encodeGestures(
        mapOf(DevBayCore.GestureDirection.UP to DevBayCore.GestureAction.OPEN_SEARCH)))
        [DevBayCore.GestureDirection.UP] == DevBayCore.GestureAction.OPEN_SEARCH)
    check("devbay swipe classify", DevBayCore.classifySwipe(100f, 10f, 24f) ==
        DevBayCore.GestureDirection.RIGHT)
    check("devbay toggle cmd+parse", DevBayCore.toggleWriteCommand(DevBayCore.ToggleType.WIFI, true)
        == "svc wifi enable" && DevBayCore.parseToggleState(DevBayCore.ToggleType.WIFI, "1"))
    check("devbay folder dissolve", DevBayCore.folderDissolves(
        DevBayCore.folderRemove(DevBayCore.Folder("f", "F", listOf("a", "b")), "a")))
    check("devbay recents", DevBayCore.recents(apps, 2).map { it.label } == listOf("Hidden", "Secret")
        || DevBayCore.recents(apps, 2).first().label == "Secret")
    check("devbay clock", DevBayCore.clockText(13, 5, false) == "1:05 PM" &&
        DevBayCore.clockText(13, 5, true) == "13:05")
    check("devbay github new release", DevBayCore.hasNewRelease(
        DevBayCore.WatchedRepo("o", "r", "v1"), "v2"))
    check("devbay vault backoff", DevBayCore.vaultBackoffMs(2) == 0L &&
        DevBayCore.vaultBackoffMs(10) == 300_000L)
    val clips = DevBayCore.clipAdd(listOf(DevBayCore.ClipEntry("a", 1, pinned = true),
        DevBayCore.ClipEntry("b", 2)), "c", 3, cap = 2)
    check("devbay clipboard pinned survives", clips.any { it.text == "a" } && clips.size == 2)
    check("devbay icon pack parse", DevBayCore.parseAppFilter(
        """<item component="ComponentInfo{com.a.mail/com.a.Main}" drawable="mail_icon"/>""")
        ["com.a.mail"] == "mail_icon")
    check("devbay badge", DevBayCore.badgeText(120) == "99+")
    check("devbay actions no uninstall system",
        DevBayCore.AppAction.UNINSTALL !in DevBayCore.actionsFor(apps[0], isSystem = true))

    // Ringside
    val hoops = RingsideRingCore.hoops(60f, 80f, 12f)
    check("ring hoops 6/10/14", hoops.map { it.slots } == listOf(6, 10, 14))
    check("ring slot at", RingsideRingCore.slotAt(0f, 6, 0f) == 0 &&
        RingsideRingCore.slotAt(60f, 6, 0f) == 1)
    var drag = RingsideRingCore.dragStart(0, 0f, 0f, 0)
    drag = RingsideRingCore.dragMove(drag, 50f, 100)
    check("ring drag 1:1", drag.rotationDeg == 50f && drag.turnedDeg == 50f)
    check("ring release settle not launch",
        RingsideRingCore.releaseAfterDrag(drag) == RingsideRingCore.ReleaseVerdict.SETTLE)
    check("ring tap launches", RingsideRingCore.releaseAfterDrag(
        RingsideRingCore.dragStart(0, 0f, 0f, 0)) == RingsideRingCore.ReleaseVerdict.LAUNCH)
    check("ring fling travel v/4.62",
        kotlin.math.abs(RingsideRingCore.flingTravelDeg(462f) - 100f) < 0.01f)
    check("ring snap to thumb", RingsideRingCore.slotCenterDeg(
        RingsideRingCore.slotAt(90f, 6, RingsideRingCore.snapRotation(10f, 6, 90f)),
        6, RingsideRingCore.snapRotation(10f, 6, 90f)) == 90f)
    check("ring finger control cancel/launch",
        RingsideRingCore.fingerControlVerdict(10f, 60f) == RingsideRingCore.ReleaseVerdict.CANCEL &&
        RingsideRingCore.fingerControlVerdict(200f, 60f) == RingsideRingCore.ReleaseVerdict.LAUNCH)
    check("ring tick floor+ratelimit", RingsideRingCore.tickStrength(5000f) == 0.4f &&
        !RingsideRingCore.tickDue(1000, 1030) && RingsideRingCore.tickDue(1000, 1045))
    check("ring rotation codec", RingsideRingCore.decodeRotations(
        RingsideRingCore.encodeRotations(listOf(10f, 370f)), 3) == listOf(10f, 10f, 0f))
    check("ring label readable dark ground", RingsideRingCore.labelReadable(40, 40, 60))
    check("ring hoopAt hub", RingsideRingCore.hoopAt(10f, 60f, hoops) == -1)

    // PXS
    val work = PxsDesktopCore.Rect(0, 0, 1000, 800)
    var desk = PxsDesktopCore.Desktop(emptyList(), null, work)
    desk = PxsDesktopCore.open(desk, PxsDesktopCore.Window("a", "A", PxsDesktopCore.Rect(0, 0, 400, 300)))
    desk = PxsDesktopCore.open(desk, PxsDesktopCore.Window("b", "B", PxsDesktopCore.Rect(100, 100, 400, 300)))
    check("pxs focus top", desk.focusedId == "b" &&
        PxsDesktopCore.windowAt(desk, 150, 150)?.id == "b")
    desk = PxsDesktopCore.minimize(desk, "b")
    check("pxs minimize refocus", desk.focusedId == "a")
    desk = PxsDesktopCore.focus(desk, "b")
    check("pxs focus restores minimized", desk.windows.first { it.id == "b" }.state ==
        PxsDesktopCore.WinState.NORMAL)
    check("pxs snap zone+bounds", PxsDesktopCore.snapZone(5, 400, work) ==
        PxsDesktopCore.WinState.SNAPPED_LEFT &&
        PxsDesktopCore.snapBounds(PxsDesktopCore.WinState.SNAPPED_RIGHT, work).x == 500)
    check("pxs resize min", PxsDesktopCore.resize(PxsDesktopCore.Rect(0, 0, 400, 300),
        PxsDesktopCore.Edge.RIGHT, -1000, 0).w == 240)
    val (shown, hiddenIds) = PxsDesktopCore.showDesktop(desk)
    check("pxs show desktop roundtrip", hiddenIds == setOf("a", "b") &&
        PxsDesktopCore.unshowDesktop(shown, hiddenIds).windows.all {
            it.state == PxsDesktopCore.WinState.NORMAL })
    check("pxs overview grid", PxsDesktopCore.overviewLayout(4, work).size == 4)
    val dock = PxsDesktopCore.dockItems(desk, listOf("a", "pinned-x"))
    check("pxs dock pinned+running", dock.first().id == "a" &&
        dock.any { it.id == "pinned-x" && !it.running } &&
        PxsDesktopCore.dockClick(dock.first { it.id == "pinned-x" }) ==
            PxsDesktopCore.DockClick.LAUNCH)
    check("pxs dock overflow", PxsDesktopCore.dockOverflow(20, 1000, 80).second > 0)
    check("pxs dock autohide+magnify", !PxsDesktopCore.dockVisible(true, 100, 800) &&
        PxsDesktopCore.dockVisible(true, 798, 800) &&
        PxsDesktopCore.dockMagnify(0f) > 1.5f)
    val icons = listOf(PxsDesktopCore.DeskIcon("i1", "B", 0, 0),
                       PxsDesktopCore.DeskIcon("i2", "A", 0, 1))
    check("pxs icon free cell+sort", PxsDesktopCore.firstFreeCell(icons, 4, 4) == (0 to 2) &&
        PxsDesktopCore.sortIcons(icons, 4, 4).first().label == "A")

    // Ramblr
    var sess = RamblrCore.tap(RamblrCore.Session(), RamblrCore.Trigger.FLOATING_ICON, 1000)
    check("ramblr tap record", sess.phase == RamblrCore.Phase.RECORDING)
    sess = RamblrCore.tap(sess, RamblrCore.Trigger.FLOATING_ICON, 2000)
    sess = RamblrCore.onTranscript(sess, "hello world", cleanupEnabled = true)
    check("ramblr pipeline cleaning", sess.phase == RamblrCore.Phase.CLEANING)
    check("ramblr cleanup tidy", RamblrCore.cleanupLocal(
        "um hello hello world", RamblrCore.CleanupStyle.TIDY) == "Hello world.")
    check("ramblr cleanup bullets", RamblrCore.cleanupLocal(
        "first thing. second thing.", RamblrCore.CleanupStyle.BULLETS).startsWith("- First"))
    check("ramblr password blocked", RamblrCore.insertRoute(
        RamblrCore.Trigger.FLOATING_ICON, RamblrCore.FieldKind.PASSWORD, true) ==
        RamblrCore.InsertRoute.BLOCKED)
    check("ramblr ime route no a11y", RamblrCore.insertRoute(
        RamblrCore.Trigger.VOICE_IME, RamblrCore.FieldKind.NORMAL, true) ==
        RamblrCore.InsertRoute.INPUT_CONNECTION &&
        !RamblrCore.triggerNeedsAccessibility(RamblrCore.Trigger.VOICE_IME))
    check("ramblr insertion spacing", RamblrCore.insertionText("Hello", "world") == " world" &&
        RamblrCore.insertionText("Hello ", "world") == "world")
    val chain = RamblrCore.providerChain(listOf(
        RamblrCore.Provider("cloud", RamblrCore.ProviderKind.CLOUD, true),
        RamblrCore.Provider("local", RamblrCore.ProviderKind.ON_DEVICE, true)), offlineOnly = false)
    check("ramblr offline-first chain", chain.first().id == "local" &&
        RamblrCore.nextProvider(chain, "local")?.id == "cloud")
    check("ramblr backspace range", RamblrCore.backspaceRange(2, 5, 5) == (2 until 5) &&
        RamblrCore.backspaceRange(3, 3, 3) == (2 until 3))
    check("ramblr ring snap", RamblrCore.snapRingX(900, 1000, 80) == 920)

    // Kinetica
    val layout = KineticaCore.qwertyLayout()
    fun pt(ch: Char, t: Long): KineticaCore.Point {
        val k = layout.first { it.ch == ch }; return KineticaCore.Point(k.x, k.y, t) }
    val tapS = KineticaCore.tokenize(KineticaCore.Thumb.LEFT, listOf(pt('s', 0), pt('s', 50)), layout)
    check("kinetica tap token", tapS is KineticaCore.TapToken && tapS.ch == 's')
    val swipeOm = KineticaCore.tokenize(KineticaCore.Thumb.RIGHT,
        listOf(pt('o', 10), pt('m', 90)), layout)
    check("kinetica swipe contacts", swipeOm is KineticaCore.SwipeToken &&
        swipeOm.contacts.first() == 'o' && swipeOm.contacts.last() == 'm')
    val tapE = KineticaCore.tokenize(KineticaCore.Thumb.LEFT, listOf(pt('e', 100)), layout)
    val swipeThing = KineticaCore.tokenize(KineticaCore.Thumb.RIGHT,
        listOf(pt('t', 110), pt('h', 150), pt('i', 190), pt('n', 230), pt('g', 270)), layout)
    val tokens = listOf(swipeThing, tapE, swipeOm, tapS)
    check("kinetica merge order", KineticaCore.mergeTokens(tokens).map { it.startMs } ==
        listOf(0L, 10L, 100L, 110L))
    val decoded = KineticaCore.decode(tokens, listOf(
        KineticaCore.DictEntry("something", 50000), KineticaCore.DictEntry("sometime", 40000),
        KineticaCore.DictEntry("nothing", 30000)))
    check("kinetica decode something first", decoded.firstOrNull()?.first == "something")
    check("kinetica double letter tap", KineticaCore.decodeScore("hello", listOf(
        KineticaCore.tokenize(KineticaCore.Thumb.LEFT, listOf(pt('h', 0)), layout),
        KineticaCore.tokenize(KineticaCore.Thumb.LEFT, listOf(pt('e', 10)), layout),
        KineticaCore.tokenize(KineticaCore.Thumb.LEFT, listOf(pt('l', 20)), layout),
        KineticaCore.tokenize(KineticaCore.Thumb.LEFT, listOf(pt('o', 30)), layout))) != null)
    check("kinetica privacy gate", !KineticaCore.privacyGate(true, false).learning)
    check("kinetica learn blocked private",
        KineticaCore.learn(emptyMap(), "secret", 1, fieldPrivate = true).isEmpty())
    check("kinetica resample", KineticaCore.resample(
        listOf(pt('a', 0), pt('p', 100)), 24).size == 24)

    // GoodLock
    check("goodlock grid clamp", GoodLockCore.validHomeGrid(
        GoodLockCore.HomeGrid(20, 20, 300, false, 9)).cols == 9)
    val restored = GoodLockCore.restoreLayout(listOf(
        GoodLockCore.Placement("com.a", 0, 0, 0), GoodLockCore.Placement("com.b", 0, 0, 0),
        GoodLockCore.Placement("com.gone", 0, 1, 0)), setOf("com.a", "com.b"), 4, 5)
    check("goodlock restore drops+reflows", restored.size == 2 &&
        restored.map { it.col to it.row }.distinct().size == 2)
    check("goodlock layout codec", GoodLockCore.decodeLayout(
        GoodLockCore.encodeLayout(restored)) == restored)
    check("goodlock split snap", GoodLockCore.snapSplitRatio(0.51f) == 0.5f &&
        GoodLockCore.snapSplitRatio(0.95f) == 0.8f)
    check("goodlock clock lines", GoodLockCore.clockLines(
        GoodLockCore.ClockStyle.VERTICAL, 13, 5, false) == listOf("01", "05"))
    check("goodlock analog", GoodLockCore.analogAngles(3, 0, 0) == (90f to 0f))
    val nav = GoodLockCore.validNavConfig(GoodLockCore.NavConfig(
        listOf(GoodLockCore.NavButton.SEARCH), 100, false, false))
    check("goodlock nav valid", GoodLockCore.NavButton.HOME in nav.buttons &&
        GoodLockCore.NavButton.BACK in nav.buttons && nav.heightDp == 64)
    check("goodlock modules 4", GoodLockCore.modules.size == 4)

    // Shizuku family
    val broker = ShizukuFamilyCore.Broker(ShizukuFamilyCore.BrokerState.UP,
        ShizukuFamilyCore.Uid.SHELL_2000, 13, 1234)
    check("shizuku usable+one broker", ShizukuFamilyCore.usable(broker) &&
        !ShizukuFamilyCore.mayStartBroker(broker))
    var client = ShizukuFamilyCore.Client("com.x", ShizukuFamilyCore.Grant.NOT_REQUESTED, 13)
    client = ShizukuFamilyCore.resolveGrant(ShizukuFamilyCore.requestGrant(client, broker), true)
    check("shizuku grant flow", ShizukuFamilyCore.effectiveAccess(client, broker))
    check("shizuku quote", ShizukuFamilyCore.shellQuote("a b") == "'a b'" &&
        ShizukuFamilyCore.execCommandLine(ShizukuFamilyCore.ExecRequest(
            listOf("settings", "put", "global", "device_name", "My Phone")))
            .contains("'My Phone'"))
    check("shizuku parse uid", ShizukuFamilyCore.parseUid("uid=2000(shell) gid=2000") ==
        ShizukuFamilyCore.Uid.SHELL_2000)
    check("shizuku dedup diffs", ShizukuFamilyCore.commandsFor(ShizukuFamilyCore.Variant.EXTRA)
        .contains("forceStopPackage") &&
        ShizukuFamilyCore.commandsFor(ShizukuFamilyCore.Variant.STOCK)
            .none { it == "forceStopPackage" } &&
        ShizukuFamilyCore.absorbedByKeeper(ShizukuFamilyCore.Variant.SHEVERY) &&
        !ShizukuFamilyCore.absorbedByKeeper(ShizukuFamilyCore.Variant.PLUS_KEEPER))
    check("shizuku user service replace", ShizukuFamilyCore.bindVerdict(
        ShizukuFamilyCore.UserService("p", "C", 1, false),
        ShizukuFamilyCore.UserService("p", "C", 2, false)) ==
        ShizukuFamilyCore.BindVerdict.REPLACE)
    check("shizuku wipe never delegated", !ShizukuFamilyCore.doCallAllowed(
        ShizukuFamilyCore.DoCall.WIPE_DATA, true, true))

    // Keyboards
    check("kbd shift once", KeyboardsCore.applyShift(
        KeyboardsCore.ShiftState.SHIFT_ONCE, 'a') == ('A' to KeyboardsCore.ShiftState.OFF))
    check("kbd caps double tap", KeyboardsCore.shiftTap(
        KeyboardsCore.ShiftState.OFF, doubleTap = true) == KeyboardsCore.ShiftState.CAPS_LOCK)
    check("kbd hacker layout rows", KeyboardsCore.anySoftHacker.rows.size == 6 &&
        KeyboardsCore.layoutById("son-of-hacker")!!.rows.size == 5)
    check("kbd keytab has tab", KeyboardsCore.keyTab.rows.flatten()
        .any { it.kind == KeyboardsCore.KeyKind.TAB })
    check("kbd chord ctrl-c", KeyboardsCore.chordOutput(true, false, 'c') == "\u0003")
    check("kbd arrow escape", KeyboardsCore.arrowOutput(KeyboardsCore.KeyKind.ARROW_UP) == "\u001B[A")
    check("kbd suggestions", KeyboardsCore.suggestions("he",
        listOf("hello" to 10, "help" to 5, "world" to 99)) == listOf("hello", "help"))
    check("kbd delete word", KeyboardsCore.deleteWordBefore("hello world", 11) == ("hello " to 6))
    check("kbd deltas 6", KeyboardsCore.deltas.size == 6)

    // ReVanced
    val target = RevancedCore.TargetApp("com.video.app", "19.0", 190, isSystem = false)
    val patches = listOf(
        RevancedCore.Patch("ads", "Hide ads", "", true, setOf("com.video.app"), setOf("19.0", "18.0")),
        RevancedCore.Patch("sponsor", "SponsorBlock", "", true, setOf("com.video.app"),
            requires = setOf("ads")),
        RevancedCore.Patch("alt", "Alt ads", "", true, setOf("com.video.app"), excludes = setOf("ads")),
        RevancedCore.Patch("old", "Old", "", true, setOf("com.video.app"), setOf("17.0")))
    val resolved = RevancedCore.resolveSelection(patches, target, emptyMap())
    check("revanced resolve deps+excl+incompat",
        resolved.selected.map { it.id } == listOf("ads", "sponsor") &&
        "alt" in resolved.dropped && "old" in resolved.dropped)
    check("revanced suggested version", RevancedCore.suggestedVersion(patches, "com.video.app") == "19.0")
    check("revanced version compare", RevancedCore.compareVersions("19.10", "19.9") > 0)
    check("revanced pipeline", RevancedCore.advance(
        RevancedCore.Pipeline(RevancedCore.Stage.DECODE), true).stage ==
        RevancedCore.Stage.APPLY_PATCHES)
    check("revanced selections codec", RevancedCore.decodeSelections(
        RevancedCore.encodeSelections(mapOf("com.a" to setOf("x", "y"))))["com.a"] == setOf("x", "y"))

    // NetworkScanner
    val subnet = NetworkScannerCore.parseCidr("192.168.1.50/24")!!
    check("netscan subnet", NetworkScannerCore.formatIpv4(subnet.network) == "192.168.1.0" &&
        subnet.hostCount == 254L && subnet.contains(NetworkScannerCore.parseIpv4("192.168.1.9")!!))
    check("netscan bad ip", NetworkScannerCore.parseIpv4("999.1.1.1") == null &&
        NetworkScannerCore.parseIpv4("192.168.01.1") == null)
    val plan = NetworkScannerCore.sweepPlan(subnet,
        NetworkScannerCore.parseIpv4("192.168.1.50"), NetworkScannerCore.parseIpv4("192.168.1.1"))
    check("netscan sweep own+gateway first", plan.targets.take(2).map {
        NetworkScannerCore.formatIpv4(it) } == listOf("192.168.1.50", "192.168.1.1"))
    check("netscan vendor+randomized", NetworkScannerCore.vendorForMac("B8:27:EB:01:02:03") ==
        "Raspberry Pi" && NetworkScannerCore.vendorForMac("02:11:22:33:44:55")!!.contains("Randomized"))
    check("netscan ports parse", NetworkScannerCore.parsePortRange("80,443,8000-8002") ==
        listOf(80, 443, 8000, 8001, 8002))
    val magic = NetworkScannerCore.magicPacket("B8:27:EB:01:02:03")!!
    check("netscan wol packet", magic.size == 102 && magic[0] == 0xFF.toByte() &&
        magic[6] == 0xB8.toByte() && magic[101] == 0x03.toByte())

    // UpgradeAll
    val tracked = UpgradeAllCore.TrackedApp("com.a", "A", "1.0", 10, "gh", "o/a",
        latestVersion = "1.1", latestCode = 11)
    check("upgradeall update available",
        UpgradeAllCore.updateState(tracked) == UpgradeAllCore.UpdateState.UPDATE_AVAILABLE &&
        UpgradeAllCore.updateState(tracked.copy(ignoredVersion = "1.1")) ==
            UpgradeAllCore.UpdateState.IGNORED)
    check("upgradeall hub url", UpgradeAllCore.hubQueryUrl(
        UpgradeAllCore.Hub("gh", "GitHub", UpgradeAllCore.HubKind.GITHUB_RELEASES, ""), "o/a")
        .contains("repos/o/a"))
    check("upgradeall asset pick", UpgradeAllCore.pickAsset(listOf(
        "https://x/app-x86.apk", "https://x/app-arm64-v8a.apk", "https://x/app-source.apk"))
        ?.contains("arm64") == true)
    var dl = UpgradeAllCore.DownloadTask("1", "u", "f.apk", 1000, 0,
        UpgradeAllCore.DownloadState.DOWNLOADING)
    dl = UpgradeAllCore.downloadAdvance(dl, 1000)
    check("upgradeall download done", dl.state == UpgradeAllCore.DownloadState.DONE &&
        dl.progressPct == 100)
    check("upgradeall installer rung", UpgradeAllCore.chooseInstaller(true, false, false) ==
        UpgradeAllCore.InstallerRung.DEVICE_OWNER &&
        !UpgradeAllCore.installAllowed(11, 10, false))
    check("upgradeall backup codec", UpgradeAllCore.decodeTracked(
        UpgradeAllCore.encodeTracked(listOf(tracked))).first().pkg == "com.a")

    // Majician
    check("majician catalog", MajicianCore.catalog.size == 17 &&
        MajicianCore.search("battery").size == 2)
    check("majician identity quote+validate",
        MajicianCore.writeIdentity("device_name", "My Phone")!!.contains("'My Phone'") &&
        MajicianCore.writeIdentity("hostname", "bad host!") == null)
    check("majician battery clamp", MajicianCore.writeBatteryLevel(250).endsWith("100"))
    check("majician anim clamp", MajicianCore.writeAnimation("window_anim", 5f)!!.endsWith("2.00"))
    check("majician carrier validate", MajicianCore.writeCarrier("310", "260") != null &&
        MajicianCore.writeCarrier("31", "260") == null)
    check("majician mock location", MajicianCore.writeMockLocation(
        MajicianCore.locationPresets["London"]!!)!!.contains("51.5074") &&
        MajicianCore.writeMockLocation(MajicianCore.LatLon(999.0, 0.0)) == null)
    check("majician parse density", MajicianCore.parseDensity(
        "Physical density: 420\nOverride density: 360") == 360)

    // XClean
    val now = 100L * 24 * 3600 * 1000
    val files = listOf(
        XCleanCore.FileEntry("/storage/emulated/0/Download/a.tmp", 1000, now - 1000),
        XCleanCore.FileEntry("/storage/emulated/0/Download/b.apk", 5_000_000, now - 1000),
        XCleanCore.FileEntry("/storage/emulated/0/DCIM/Camera/keep.tmp", 1000, now - 1000),
        XCleanCore.FileEntry("/storage/emulated/0/emptyDir", 0, now - 1000, isDir = true, subfileCount = 0),
        XCleanCore.FileEntry("/storage/emulated/0/big.mp4", 900L * 1024 * 1024, now - 1000))
    val preview = XCleanCore.scan(XCleanCore.presetRules(), files, now)
    check("xclean scan claims+excludes", preview.items.map { it.file.name }.toSet() ==
        setOf("a.tmp", "b.apk", "emptyDir"))
    check("xclean preview bytes", preview.totalBytes == 5_001_000L)
    check("xclean auto gate first run", !XCleanCore.autoCleanAllowed(
        preview, XCleanCore.SafetyPolicy(), firstRun = true) &&
        XCleanCore.autoCleanAllowed(preview, XCleanCore.SafetyPolicy(), firstRun = false))
    check("xclean large files", XCleanCore.largeFiles(files).map { it.name } == listOf("big.mp4"))
    check("xclean categories", XCleanCore.categoryBytes(files)["videos"] == 900L * 1024 * 1024)
    check("xclean engine for path", XCleanCore.engineForPath(
        "/storage/emulated/0/Android/data/com.x/cache") == XCleanCore.Engine.SHIZUKU)
    check("xclean dup groups", XCleanCore.duplicateGroups(listOf(
        XCleanCore.FileEntry("/a/x.jpg", 100, 0), XCleanCore.FileEntry("/b/x.jpg", 100, 0),
        XCleanCore.FileEntry("/c/y.jpg", 100, 0))).size == 1)

    println("RemovedAbsorbCoreTest: $passed checks passed")
}
