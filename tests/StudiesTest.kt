package com.zachery.omnidevient.absorb.studies
var passed = 0
fun check(name: String, cond: Boolean) { if (!cond) throw AssertionError("FAIL: $name"); passed++; println("ok $name") }
fun main() {
    // Lightspeed gaps
    check("route widget z", LightspeedStudiesCore.routeOnDown(10f,10f,listOf(
        LightspeedStudiesCore.HitZone(LightspeedStudiesCore.TouchTarget.CRUISE,0f,0f,100f,100f,0),
        LightspeedStudiesCore.HitZone(LightspeedStudiesCore.TouchTarget.WIDGET,0f,0f,50f,50f,5))) == LightspeedStudiesCore.TouchTarget.WIDGET)
    check("route passthrough", LightspeedStudiesCore.routeOnDown(500f,500f,emptyList()) == LightspeedStudiesCore.TouchTarget.PASS_THROUGH)
    check("intercept vertical", LightspeedStudiesCore.shouldIntercept(2f,40f,24) && !LightspeedStudiesCore.shouldIntercept(40f,2f,24) && !LightspeedStudiesCore.shouldIntercept(1f,2f,24))
    val vt = LightspeedStudiesCore.VelocityTracker(); vt.add(0f,0f,0); vt.add(100f,0f,100)
    check("velocity", vt.velocity().first == 1000f && vt.isFling()); vt.clear(); check("vt clear", vt.velocity().first == 0f)
    var ps = LightspeedStudiesCore.pointerEvent(LightspeedStudiesCore.PointerState(), LightspeedStudiesCore.PointerPhase.DOWN, 0, 10f, 10f, 0,
        listOf(LightspeedStudiesCore.HitZone(LightspeedStudiesCore.TouchTarget.TRACKPAD,0f,0f,100f,100f)))
    ps = LightspeedStudiesCore.pointerEvent(ps, LightspeedStudiesCore.PointerPhase.POINTER_DOWN, 1, 20f, 20f, 10)
    check("multitouch target locked", ps.target == LightspeedStudiesCore.TouchTarget.TRACKPAD && ps.active.size == 2)
    ps = LightspeedStudiesCore.pointerEvent(ps, LightspeedStudiesCore.PointerPhase.CANCEL, 0, 0f, 0f, 20)
    check("cancel clears", ps.active.isEmpty() && ps.primaryId == -1)
    val dc = LightspeedStudiesCore.DeflectorConfig(200, 9999, 2f, mapOf("LEFT:SWIPE_RIGHT" to "HOME")).clamped(2340)
    check("deflector clamp", dc.widthPx == 120 && dc.heightPx == 2340 && dc.centerYFrac == 1f)
    check("deflector mapping", dc.action("LEFT","SWIPE_RIGHT","BACK") == "HOME" && dc.action("RIGHT","TAP","CRUISE") == "CRUISE")
    check("glow", LightspeedStudiesCore.deflectorGlow(80f) == 0.5f && LightspeedStudiesCore.deflectorGlow(999f) == 1f)
    val cruise = LightspeedStudiesCore.CruiseSession(listOf(LightspeedStudiesCore.CruiseCategory("Apps", listOf("a","b")), LightspeedStudiesCore.CruiseCategory("Tools", listOf("c"), "w1")))
    val (cs, tick) = cruise.move(1, 5); check("cruise move tick clamp", tick && cs.item == 0 && cs.launchOnRelease(false) == "c")
    check("cruise cancel", cs.launchOnRelease(true) == null)
    check("cockpit rotation", LightspeedStudiesCore.cockpitRotation(350f, 20f, 12).first == 10f)
    check("snap deg", LightspeedStudiesCore.snapDeg(44f, 8) == 45f)
    var hud = LightspeedStudiesCore.HudLayout(setOf(LightspeedStudiesCore.HudSurface.PILL, LightspeedStudiesCore.HudSurface.SENTINEL))
    hud = hud.toggle(LightspeedStudiesCore.HudSurface.SENTINEL); check("sentinel stays", LightspeedStudiesCore.HudSurface.SENTINEL in hud.visible)
    check("cloak", hud.cloaked().visible == setOf(LightspeedStudiesCore.HudSurface.SENTINEL) && hud.cloaked().uncloaked().visible.contains(LightspeedStudiesCore.HudSurface.PILL))
    val cur = LightspeedStudiesCore.inertiaStep(LightspeedStudiesCore.CursorPhysics(100f,100f,1000f,0f), 100, 1080, 2340)
    check("inertia", cur.x == 200f && cur.vx < 1000f)
    check("scroll+clicks", LightspeedStudiesCore.scrollDelta(100f) == 5f && LightspeedStudiesCore.clickStroke(LightspeedStudiesCore.CursorClick.DOUBLE_TAP,1f,2f).size == 2)
    val rec = LightspeedStudiesCore.MacroRecorder(); rec.start(0); rec.record(LightspeedStudiesCore.MacroStep("tap",1f,1f), 0); rec.record(LightspeedStudiesCore.MacroStep("swipe",2f,2f), 500)
    val macro = rec.stop("m"); check("macro record delays", macro.steps[1].delayBeforeMs == 500L)
    check("macro replay", LightspeedStudiesCore.macroReplay(macro, emptySet()).second == LightspeedStudiesCore.MacroVerdict.COMPLETED)
    check("macro key cancel", LightspeedStudiesCore.macroReplay(macro, emptySet(), cancelAtStep = 1).second == LightspeedStudiesCore.MacroVerdict.CANCELLED_BY_KEY)
    val condMacro = LightspeedStudiesCore.Macro("c", listOf(LightspeedStudiesCore.MacroStep("tap", condition = "screen-on")))
    check("macro condition", LightspeedStudiesCore.macroReplay(condMacro, emptySet()).second == LightspeedStudiesCore.MacroVerdict.CONDITION_UNMET &&
        LightspeedStudiesCore.macroReplay(condMacro, setOf("screen-on")).second == LightspeedStudiesCore.MacroVerdict.COMPLETED)
    check("dispatch verdicts", LightspeedStudiesCore.dispatchVerdict(false,false,9999,1000) == LightspeedStudiesCore.MacroVerdict.DISPATCH_TIMEOUT &&
        LightspeedStudiesCore.dispatchVerdict(true,false,10,1000) == LightspeedStudiesCore.MacroVerdict.COMPLETED)
    check("global fallback", LightspeedStudiesCore.globalActionPlan(LightspeedStudiesCore.GlobalAction.SPLIT_SCREEN,false,true) == "shizuku:SPLIT_SCREEN" &&
        LightspeedStudiesCore.globalActionPlan(LightspeedStudiesCore.GlobalAction.BACK,false,false).startsWith("unavailable"))
    check("pod", LightspeedStudiesCore.Pod("p","folder",listOf("a","b")).visibleChildren() == listOf("a") &&
        LightspeedStudiesCore.Pod("p","folder",listOf("a","b"),true).visibleChildren().size == 2)
    check("station cutoff", LightspeedStudiesCore.StationState(qsTileActive=true, flightMode=true).masterCutoff().flightMode == false)
    val ov = LightspeedStudiesCore.overridePlan("cloak", true, "0"); check("override+revert", ov.persistSecure && LightspeedStudiesCore.revertPlan(ov)?.value == "0")
    check("automation optin", LightspeedStudiesCore.automationDecision("STEALTH_CLOAK",false,setOf("STEALTH_CLOAK")).startsWith("refused") &&
        LightspeedStudiesCore.automationDecision("STEALTH_CLOAK",true,setOf("STEALTH_CLOAK")) == "run:STEALTH_CLOAK")
    check("intercept", LightspeedStudiesCore.interceptDecision("ASSIST", setOf("ASSIST")) == "intercept:ASSIST" &&
        LightspeedStudiesCore.interceptDecision("CAMERA", setOf("ASSIST")) == "pass:CAMERA")
    check("daemon parse", LightspeedStudiesCore.parseDaemonLine("P DOWN")?.down == true && LightspeedStudiesCore.parseDaemonLine("junk") == null)
    check("daemon plan+failure", LightspeedStudiesCore.daemonStagePlan().any { it.contains("lsinputd auto 3600") } &&
        LightspeedStudiesCore.daemonFailure("open uinput failed") != null)
    val bb = LightspeedStudiesCore.BlackBox(123, "crash|x", 3, false, "tap")
    check("blackbox roundtrip", LightspeedStudiesCore.parseBlackBox(LightspeedStudiesCore.blackBoxLine(bb))?.windowsAttached == 3)
    check("perimeter", LightspeedStudiesCore.perimeterActions(LightspeedStudiesCore.PerimeterState(false,false,false)).size == 3 &&
        LightspeedStudiesCore.perimeterActions(LightspeedStudiesCore.PerimeterState(true,true,true)).isEmpty())
    check("sonic gate", LightspeedStudiesCore.sonicDeckReady(false,true,true).contains("model") && LightspeedStudiesCore.sonicDeckReady(true,true,true) == "ready:offline")
    // Ringside
    val prof = RingsideStudiesCore.CircleProfile("main", listOf(RingsideStudiesCore.RingSpec(120f, 8), RingsideStudiesCore.RingSpec(200f, 12)))
    check("ring profile", prof.valid() && prof.totalSlots() == 20)
    val store = RingsideStudiesCore.ProfileStore(); store.put(prof)
    check("fold memory", store.get("inner", prof.copy(name="x")).name == "main" && store.get("outer", prof.copy(name="x")).name == "x")
    check("slot angle", RingsideStudiesCore.slotAngleDeg(RingsideStudiesCore.RingSpec(100f,5), 4, RingsideStudiesCore.SlotDistribution.EVEN) == 180f)
    check("drag+fling+settle", RingsideStudiesCore.dragTurn(RingsideStudiesCore.RingMotion(10f), 5f).rotationDeg == 15f &&
        RingsideStudiesCore.flingStep(RingsideStudiesCore.RingMotion(0f,100f),1000).velocityDegPerSec < 2f &&
        RingsideStudiesCore.settle(RingsideStudiesCore.RingMotion(44f,9f), 5, true).velocityDegPerSec == 0f)
    check("ticks", RingsideStudiesCore.ticksCrossed(0f, 100f, 5) == 2)
    var fc = RingsideStudiesCore.FingerControl(); fc = RingsideStudiesCore.fingerEvent(fc,"hold",3).first; fc = RingsideStudiesCore.fingerEvent(fc,"slide",4).first
    check("finger launch", RingsideStudiesCore.fingerEvent(fc,"release").second == 4 && RingsideStudiesCore.fingerEvent(fc,"release",onRing=false).second == null)
    check("hub+home", RingsideStudiesCore.hubToggle(true,200)==false && RingsideStudiesCore.hubToggle(true,900)==true && RingsideStudiesCore.launcherActive(false).startsWith("inert"))
    // Butler
    check("route gateways", ButlerGatewayCore.route("/sdcard/x")?.gateway == ButlerGatewayCore.GatewayKind.LOCAL &&
        ButlerGatewayCore.route("content://a/b")?.gateway == ButlerGatewayCore.GatewayKind.SAF &&
        ButlerGatewayCore.route("sftp://h/x")?.gateway == ButlerGatewayCore.GatewayKind.SFTP &&
        ButlerGatewayCore.route("smb://h/x")?.gateway == ButlerGatewayCore.GatewayKind.SMB &&
        ButlerGatewayCore.route("https://h/x")?.gateway == ButlerGatewayCore.GatewayKind.WEBDAV &&
        ButlerGatewayCore.route("/a.zip!/inner.txt")?.gateway == ButlerGatewayCore.GatewayKind.ARCHIVE && ButlerGatewayCore.route("relative") == null)
    check("apath ops", ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/a/b/c.txt").parent()?.raw == "/a/b" &&
        ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/a").child("b").raw == "/a/b" &&
        ButlerGatewayCore.archiveInner(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.ARCHIVE,"/a.zip!/x/y")) == ("/a.zip" to "x/y"))
    val locked = ButlerGatewayCore.AccessState(true,false,true,false,false,false)
    check("ladder locked", ButlerGatewayCore.chooseRung("/storage/emulated/0/Android/data/x", locked) == ButlerGatewayCore.Rung.SHIZUKU &&
        ButlerGatewayCore.chooseRung("/sdcard/Download", locked) == ButlerGatewayCore.Rung.NORMAL &&
        ButlerGatewayCore.accessFix("/data/x", ButlerGatewayCore.AccessState(true,false,false,false,false,false)).contains("saf"))
    val prog = ButlerGatewayCore.OpProgress(500,1000,0,1000); check("op progress", prog.fraction()==0.5f && prog.bytesPerSec()==500L && prog.etaMs()==1000L)
    check("speed buckets", ButlerGatewayCore.speedBuckets(listOf(0L to 0L, 1000L to 1000L, 2000L to 3000L)).isNotEmpty())
    check("op report", ButlerGatewayCore.OperationReport("copy",3,1,99,listOf("denied")).summary().contains("denied"))
    val trash = ButlerGatewayCore.TrashBin("internal"); val te = trash.trash(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/a/b"), 10, 0)
    check("trash restore", trash.totalBytes()==10L && trash.restore(te)?.raw=="/a/b" && trash.restore(te)==null)
    trash.trash(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/a/c"), 5, 0)
    check("trash purge", trash.purgeOlderThan(10_000, 1000).size == 1)
    check("huge paging", ButlerGatewayCore.pageCount(1000,256)==4L && ButlerGatewayCore.pageFor(1000,256,3)?.endByte==1000L && ButlerGatewayCore.pageFor(1000,256,4)==null &&
        ButlerGatewayCore.pageForOffset(600,256)==2)
    val rx = ButlerGatewayCore.compileSearch("err.*", true).getOrThrow()
    check("regex search", ButlerGatewayCore.searchContent(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/log"), listOf("ok","error here"), rx).size==1 &&
        ButlerGatewayCore.compileSearch("[", true).isFailure)
    check("app ops", ButlerGatewayCore.appOpPlan(ButlerGatewayCore.AppOp.UNINSTALL,"com.x",true,false).contains("user-0") &&
        ButlerGatewayCore.appOpPlan(ButlerGatewayCore.AppOp.UNINSTALL,"com.x",false,false).startsWith("refused"))
    check("install inspector", ButlerGatewayCore.installInspector("a.apks", listOf("base.apk","split.apk")).splits==2 &&
        ButlerGatewayCore.installInspector("a.apks", emptyList()).verdict.startsWith("refused") &&
        ButlerGatewayCore.installInspector("a.zip", emptyList()).verdict.startsWith("refused"))
    check("doc roots", ButlerGatewayCore.docRoots(listOf(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/sdcard")), emptyList()).size==1)
    val ws = ButlerGatewayCore.Workspace(3); val t1 = ws.open(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/a"))
    check("workspace tabs", ws.active()?.id==t1.id && ws.paneLayout(900)==3 && ws.paneLayout(400)==1)
    var tab = t1.navigate(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/b")); tab = tab.back()
    check("tab history", tab.path.raw=="/a" && tab.forward().path.raw=="/b")
    check("template guard", ButlerGatewayCore.templatePlan(ButlerGatewayCore.Template("t",listOf("x/","../evil")), ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/d")).size==1)
    val hist = ButlerGatewayCore.History(2); hist.visit(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/1")); hist.visit(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/2")); hist.visit(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/3"))
    check("history cap", hist.recent(5).size==2 && hist.recent(1)[0].raw=="/3")
    check("viewer", ButlerGatewayCore.viewerKind(ButlerGatewayCore.APath(ButlerGatewayCore.GatewayKind.LOCAL,"/a.zip"))=="archive-browser")
    // SetEdit
    check("parse key", SetEditLedgerCore.parseKey("secure/adb_enabled")?.table==SetEditLedgerCore.Table.SECURE && SetEditLedgerCore.parseKey("bogus/x")==null)
    check("infer type", SetEditLedgerCore.inferType("1")==SetEditLedgerCore.ValueType.BOOL_01 && SetEditLedgerCore.inferType("true")==SetEditLedgerCore.ValueType.BOOL_TRUEFALSE &&
        SetEditLedgerCore.inferType("42")==SetEditLedgerCore.ValueType.INT && SetEditLedgerCore.inferType("1.5")==SetEditLedgerCore.ValueType.FLOAT)
    check("guards", SetEditLedgerCore.validate(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SYSTEM,"font_scale"),"3.0")!=null &&
        SetEditLedgerCore.validate(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SYSTEM,"font_scale"),"1.0")==null &&
        SetEditLedgerCore.validate(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"display_density_forced"),"50")!=null &&
        SetEditLedgerCore.validate(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"window_animation_scale"),"x")!=null)
    check("sensitivity", SetEditLedgerCore.sensitivity(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SECURE,"enabled_accessibility_services")).contains("accessibility") &&
        SetEditLedgerCore.sensitivity(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"adb_enabled")).contains("dev"))
    check("write route", SetEditLedgerCore.writeRoute(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SECURE,"x"),true,false,true,false)=="shizuku-shell" &&
        SetEditLedgerCore.writeRoute(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SECURE,"x"),true,false,false,false).startsWith("refused") &&
        SetEditLedgerCore.writeRoute(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SYSTEM,"x"),true,false,false,false)=="write-settings")
    val led = SetEditLedgerCore.Ledger()
    check("ledger record", led.record(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"window_animation_scale"),"1","0")==null &&
        led.record(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SYSTEM,"font_scale"),"1","9")!=null)
    led.record(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SECURE,"new_key"), null, "1")
    check("restore added deletes", led.restoreOne(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.SECURE,"new_key"))!!.startsWith("settings delete"))
    check("restore stock", led.restoreOne(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"window_animation_scale"))=="settings put global window_animation_scale 1")
    val fav = SetEditLedgerCore.Favorites(); fav.toggle(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"adb_enabled"))
    led.record(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"window_animation_scale"),"1","0")
    val snap = SetEditLedgerCore.parseSnapshot(SetEditLedgerCore.snapshotJson(led, fav))!!
    check("snapshot roundtrip", snap.entries.size==1 && snap.favorites.size==1 && SetEditLedgerCore.importPlan(snap).first.size==1)
    check("import gate", SetEditLedgerCore.importGate(false,false).startsWith("refused") && SetEditLedgerCore.importGate(false,true)=="allowed")
    check("preset plan", SetEditLedgerCore.presetPlan(SetEditLedgerCore.SUGGESTED_PRESETS[0], emptyMap()).first.size==3)
    check("boot batch", SetEditLedgerCore.bootBatchPlan(led,true,false).size==1 && SetEditLedgerCore.bootBatchPlan(led,true,true).isEmpty() &&
        SetEditLedgerCore.bootBatchPlan(led,false,false).isEmpty())
    val guard = SetEditLedgerCore.SafeBootGuard()
    check("safe boot guard", !guard.onBoot(0) && !guard.onBoot(60_000) && guard.onBoot(120_000))
    val led2 = SetEditLedgerCore.Ledger(); led2.record(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"x"),"1","2")
    check("pref reset restores", SetEditLedgerCore.preferenceResetPlan(led2).size==2)
    check("search keys", SetEditLedgerCore.searchKeys(listOf(SetEditLedgerCore.SettingKey(SetEditLedgerCore.Table.GLOBAL,"adb_enabled")), "adb").size==1)
    check("shell quote", SetEditLedgerCore.shellQuote("a b")=="'a b'" && SetEditLedgerCore.shellQuote("plain")== "plain")
    // UserHopper
    val users = UserHopperGuestCore.parseUsers("Users:\n UserInfo{0:Owner:13} running\n UserInfo{10:Guest:12} running")
    check("parse users", users.size==2 && users[1].isGuest && users[0].running)
    check("parse current+pkgs", UserHopperGuestCore.parseCurrentUser("0")==0 && UserHopperGuestCore.parseUserPackages("package:com.a\npackage:com.b").size==2)
    check("seed plan", UserHopperGuestCore.seedPlan(10, listOf("com.a")).any { it.contains(UserHopperGuestCore.SHIZUKU_PKG) } &&
        UserHopperGuestCore.seedPlan(0, listOf("com.a"))[0].startsWith("refused"))
    check("switch samsung", UserHopperGuestCore.switchPlan(10,true)[0].contains("disable-user") &&
        UserHopperGuestCore.exitGuestPlan(true).any { it.contains("pm enable") })
    check("destroy guards", UserHopperGuestCore.destroyGuestPlan(0,true)[0].startsWith("refused") &&
        UserHopperGuestCore.destroyGuestPlan(10,false)[0].startsWith("refused") &&
        UserHopperGuestCore.destroyGuestPlan(10,true).last()=="pm remove-user 10" &&
        UserHopperGuestCore.stopGuestPlan(0)[0].startsWith("refused"))
    var gs = UserHopperGuestCore.GuestSession(); gs = UserHopperGuestCore.transition(gs,"created",10); gs = UserHopperGuestCore.transition(gs,"seeded",seeded=setOf("com.a"))
    gs = UserHopperGuestCore.transition(gs,"switched-in"); check("guest lifecycle", gs.phase==UserHopperGuestCore.GuestPhase.ACTIVE && gs.seeded.contains("com.a"))
    gs = UserHopperGuestCore.transition(gs,"exited"); gs = UserHopperGuestCore.transition(gs,"stopped"); gs = UserHopperGuestCore.transition(gs,"destroyed")
    check("guest destroyed", gs.phase==UserHopperGuestCore.GuestPhase.DESTROYED && gs.userId==-1)
    check("invalid transition", UserHopperGuestCore.transition(UserHopperGuestCore.GuestSession(),"switched-in").phase==UserHopperGuestCore.GuestPhase.NONE)
    val log = UserHopperGuestCore.CommandLog(); log.log(1,"pm list users",0)
    check("private log", log.path().startsWith("private:") && log.text().contains("pm list"))
    check("isolation accounting", UserHopperGuestCore.isolationReport(listOf("a"), listOf("a","b")).freedOnUser0Bytes==0L)
    check("privilege verdict", UserHopperGuestCore.privilegeVerdict(true,false).contains("broker") && UserHopperGuestCore.privilegeVerdict(true,true).contains("uid2000"))
    // RishMCP gaps
    check("timeout clamp+wait", RishMcpStudiesCore.clampTimeout(5)==1000L && RishMcpStudiesCore.clampTimeout(9_999_999)==600_000L && RishMcpStudiesCore.waitMs(60_000)==62_000L)
    val frame = RishMcpStudiesCore.execFrame("r1","echo \"hi\"\nbye", 60_000)
    val parsed = RishMcpStudiesCore.parseExecFrame(frame)!!
    check("exec frame roundtrip", parsed.cmd=="echo \"hi\"\nbye" && parsed.timeoutMs==60_000L)
    check("drop non-exec", RishMcpStudiesCore.parseExecFrame("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}")==null)
    val rf = RishMcpStudiesCore.ResultFrame("r1",0,"uid=2000\n","",false,12)
    check("result roundtrip", RishMcpStudiesCore.parseResultFrame(RishMcpStudiesCore.resultFrame(rf))==rf)
    check("failure code -1", RishMcpStudiesCore.failureResult("r","backend down").code==-1)
    val ident = RishMcpStudiesCore.parseIdentityQuery("?deviceId=d1&name=S24&sdk=37&kind=phone&ver=0.5.0&vc=5&token=secret")!!
    check("identity", ident.deviceId=="d1" && !RishMcpStudiesCore.identityQuery(ident).contains("token") && RishMcpStudiesCore.staleAgent(ident,6))
    val pend = RishMcpStudiesCore.PendingRegistry(); pend.register("a",0,60_000); pend.register("b",0,1000)
    check("pending expiry", pend.expired(5000)==listOf("b") && pend.complete("a") && pend.count()==0)
    pend.register("c",0,60_000); check("fail all on reconnect", pend.failAll("replaced")[0].code==-1 && pend.count()==0)
    check("status line", RishMcpStudiesCore.statusLine(RishMcpStudiesCore.DeviceStatus(ident,true,1,7,1000),3000).contains("uptimeMs=2000"))
    check("mcp decision", RishMcpStudiesCore.mcpDecision("tools/list",null).contains("local") &&
        RishMcpStudiesCore.mcpDecision("tools/call","run_shell")=="translate:exec-frame")
    check("constant time", RishMcpStudiesCore.constantTimeEquals("abc","abc") && !RishMcpStudiesCore.constantTimeEquals("abc","abd") && !RishMcpStudiesCore.constantTimeEquals("a","ab"))
    check("provision guards", RishMcpStudiesCore.provisionVerdict("wss://mcp.turin.my/agent","t",null,null).contains("maintainer") &&
        RishMcpStudiesCore.provisionVerdict("wss://house.example/agent","",null,null).startsWith("idle") &&
        RishMcpStudiesCore.provisionVerdict("wss://house.example/agent","new","old","wrong").startsWith("refused") &&
        RishMcpStudiesCore.provisionVerdict("ws://evil.example/agent","t",null,null).startsWith("refused") &&
        RishMcpStudiesCore.provisionVerdict("wss://house.example/agent","t",null,null)=="allowed")
    check("auth header only", RishMcpStudiesCore.authVerdict("tok",null,"tok")=="allowed:header" &&
        RishMcpStudiesCore.authVerdict(null,"tok","tok").contains("query"))
    val lanes = RishMcpStudiesCore.SessionLanes()
    check("session lanes", lanes.submit("s1","r1")=="run:r1" && lanes.submit("s1","r2")=="queued:r2" &&
        lanes.submit("s2","r3")=="run:r3" && lanes.finish("s1")=="run:r2")
    check("boot+heartbeat", RishMcpStudiesCore.bootDecision(true).contains("restart") && RishMcpStudiesCore.bootDecision(false)=="stay-off" &&
        RishMcpStudiesCore.heartbeatMs("watch")==90_000L && RishMcpStudiesCore.heartbeatMs("phone")==30_000L)
    // Majician gaps
    check("catalog 22", MajicianForgeGapsCore.CATALOG.size==22 && MajicianForgeGapsCore.catalogCounts().values.sum()==22 &&
        MajicianForgeGapsCore.catalogCounts()[MajicianForgeGapsCore.Category.DISPLAY]==5 && MajicianForgeGapsCore.catalogCounts()[MajicianForgeGapsCore.Category.SYSTEM]==5)
    check("validators", MajicianForgeGapsCore.validateValue("battery-0-100","101")!=null && MajicianForgeGapsCore.validateValue("battery-0-100","50")==null &&
        MajicianForgeGapsCore.validateValue("resolution-WxH","1080x2340")==null && MajicianForgeGapsCore.validateValue("resolution-WxH","big")!=null &&
        MajicianForgeGapsCore.validateValue("scale-0-2","2.5")!=null)
    check("render injection guard", MajicianForgeGapsCore.render(MajicianForgeGapsCore.CATALOG[0], "Pixel 9; rm -rf /")!!.contains("'") &&
        MajicianForgeGapsCore.applyPlan("battery_level","999")==null && MajicianForgeGapsCore.applyPlan("battery_level","50")?.revert=="dumpsys battery reset")
    check("spoof audit", MajicianForgeGapsCore.spoofAudit(mapOf("device_name" to "Pixel","x" to "1"), mapOf("device_name" to "S24","x" to "1"))==listOf("device_name"))
    check("carrier plan", MajicianForgeGapsCore.carrierPlan(MajicianForgeGapsCore.Carrier("T","310","260"), true).size==5 &&
        MajicianForgeGapsCore.carrierPlan(MajicianForgeGapsCore.Carrier("T","310","260"), false)[0].startsWith("refused") &&
        MajicianForgeGapsCore.customCarrier("T","31","260")==null && MajicianForgeGapsCore.customCarrier("T","310","260")!=null)
    check("city hollow refused", MajicianForgeGapsCore.cityPlan(MajicianForgeGapsCore.City("Tokyo",35.68,139.69), false)[0].contains("hollow") &&
        MajicianForgeGapsCore.cityPlan(MajicianForgeGapsCore.City("Tokyo",35.68,139.69), true).any { it.contains("inject") } &&
        MajicianForgeGapsCore.cityPlan(MajicianForgeGapsCore.City("Nowhere",999.0,0.0), true)[0].startsWith("refused"))
    check("shizuku tristate", MajicianForgeGapsCore.ShizukuStatus(true,true,true).ready() &&
        MajicianForgeGapsCore.ShizukuStatus(true,false,false).fix().contains("start"))
    check("exec plan+update dead", MajicianForgeGapsCore.execPlan("x").any { it.contains("concurrent") } &&
        MajicianForgeGapsCore.updateCheckVerdict(false).startsWith("dead"))
    // XClean
    check("builtins 3", XCleanRuleCore.BUILT_IN_RULES.size==3)
    val files = listOf(
        XCleanRuleCore.FileEntry("/storage/emulated/0/DCIM/.thumbnails/a.jpg", 100, 0),
        XCleanRuleCore.FileEntry("/storage/emulated/0/Download/b.tmp", 200, 0),
        XCleanRuleCore.FileEntry("/storage/emulated/0/Download/c.apk", 300, 0),
        XCleanRuleCore.FileEntry("/storage/emulated/0/Download/keep.txt", 400, 0),
        XCleanRuleCore.FileEntry("/data/private/omni/cache/d.tmp", 500, 0))
    val prev = XCleanRuleCore.preview(XCleanRuleCore.BUILT_IN_RULES, files, 10_000, "/data/private/omni")
    check("preview matches", prev.items.size==3 && prev.totalBytes()==600L)
    check("clean gate", XCleanRuleCore.cleanGate(prev,10_000,false).startsWith("refused") &&
        XCleanRuleCore.cleanGate(prev,10_000,true).startsWith("allowed") &&
        XCleanRuleCore.cleanGate(prev,10_000_000,true).contains("stale"))
    val badRule = XCleanRuleCore.CleanRule("bad","bad",listOf("/"))
    check("rule safety", XCleanRuleCore.ruleSafety(badRule)!=null && XCleanRuleCore.preview(listOf(badRule), files, 0).refusedRules.size==1)
    val excl = XCleanRuleCore.CleanRule("e","e",listOf("/storage/emulated/0/Download"),
        XCleanRuleCore.Conditions(extensions=setOf("tmp")), excludedPaths=listOf("/storage/emulated/0/Download/b.tmp"))
    check("excluded paths", XCleanRuleCore.preview(listOf(excl), files, 0).items.isEmpty())
    val cond = XCleanRuleCore.CleanRule("c","c",listOf("/storage/emulated/0/Download"),
        XCleanRuleCore.Conditions(minSizeBytes=250, nameRegex="c\\..*"))
    check("conditions", XCleanRuleCore.preview(listOf(cond), files, 0).items.size==1)
    check("engine verdicts", XCleanRuleCore.engineVerdict(XCleanRuleCore.Engine.ROOT, XCleanRuleCore.EngineState(true,true,false)).contains("no-root") &&
        XCleanRuleCore.engineVerdict(XCleanRuleCore.Engine.SHIZUKU, XCleanRuleCore.EngineState(true,true,false)).startsWith("ready"))
    val rootPrev = XCleanRuleCore.preview(listOf(XCleanRuleCore.CleanRule("r","r",listOf("/storage/emulated/0/Download"),
        XCleanRuleCore.Conditions(extensions=setOf("apk")), engine=XCleanRuleCore.Engine.ROOT)), files, 0)
    check("delete plan engine refuse", XCleanRuleCore.deletePlan(rootPrev, XCleanRuleCore.EngineState(true,true,false)).second.size==1)
    check("large files", XCleanRuleCore.largeFiles(files, 300).size==3 && XCleanRuleCore.largeFiles(files,300)[0].size==500L)
    val histX = XCleanRuleCore.CleanHistory(); histX.add(XCleanRuleCore.CleanLog(0,"builtin-apk-installers",1,300,XCleanRuleCore.Engine.NORMAL))
    check("clean history", histX.totalFreed()==300L)
    val auto = XCleanRuleCore.AutoClean(true, 24, setOf("builtin-thumbnails"))
    check("auto clean gate", XCleanRuleCore.autoCleanDecision(auto, XCleanRuleCore.BUILT_IN_RULES[0], 0, 100_000_000).startsWith("run") &&
        XCleanRuleCore.autoCleanDecision(auto, XCleanRuleCore.BUILT_IN_RULES[1], 0, 100_000_000).contains("unreviewed") &&
        XCleanRuleCore.autoCleanDecision(auto.copy(enabled=false), XCleanRuleCore.BUILT_IN_RULES[0], 0, 0)=="off")
    check("scan profile", XCleanRuleCore.profileRules(XCleanRuleCore.ScanProfile("p", listOf("builtin-thumbnails")), XCleanRuleCore.BUILT_IN_RULES).size==1)
    println("ALL PASS $passed checks")
}
