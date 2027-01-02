package com.zachery.omnidevient.absorb.parity

import kotlin.math.abs
private var passed = 0; private var failed = 0
private fun check(name: String, cond: Boolean) {
    if (cond) { passed++; println("PASS $name") } else { failed++; println("FAIL $name") }
}
private fun near(a: Double, b: Double, tol: Double) = abs(a - b) <= tol

fun main() {
    // Sensor: sea level, Denver-ish, inverse roundtrip
    check("alt sea level", near(SensorOrganCore.altitudeMeters(1013.25), 0.0, 0.01))
    check("alt 843hPa ~1525m", near(SensorOrganCore.altitudeMeters(843.0), 1525.0, 25.0))
    check("pressure inverse", near(SensorOrganCore.pressureHpaAt(SensorOrganCore.altitudeMeters(900.0)), 900.0, 0.01))
    check("delta altitude up", SensorOrganCore.deltaAltitudeMeters(1013.25, 1000.0) > 100)
    // Compass: flat device, accel up +z, mag pointing north = -y? device y toward top(north) => field along +y, down -z
    val flat = SensorOrganCore.Vec3(0.0, 0.0, 9.81)
    val north = SensorOrganCore.compassAzimuthDeg(flat, SensorOrganCore.Vec3(0.0, 20.0, -40.0))
    check("compass north", north != null && near(north, 0.0, 1.0))
    val east = SensorOrganCore.compassAzimuthDeg(flat, SensorOrganCore.Vec3(-20.0, 0.0, -40.0))
    check("compass east", east != null && near(east, 90.0, 1.0))
    check("compass freefall null", SensorOrganCore.compassAzimuthDeg(SensorOrganCore.Vec3(0.0,0.0,0.0), SensorOrganCore.Vec3(0.0,20.0,-40.0)) == null)
    check("cardinal NE", SensorOrganCore.cardinal(45.0) == "NE")
    check("true heading wrap", near(SensorOrganCore.trueHeadingDeg(355.0, 10.0), 5.0, 0.001))
    check("circular mean", SensorOrganCore.circularMeanDeg(listOf(359.0, 1.0))?.let { near(it, 0.0, 0.01) } == true)
    // Clinometer flat + tilted
    check("level flat", SensorOrganCore.isLevel(flat))
    val tilt = SensorOrganCore.clinometer(SensorOrganCore.Vec3(0.0, -6.936, 6.936))
    check("pitch 45", near(tilt.pitchDeg, 45.0, 0.5) && near(tilt.slopePercent, 100.0, 2.0))
    // GNSS: ~111km per degree lat
    val a = SensorOrganCore.Fix(33.0, -86.0, 200.0, 5f, 0f, 0f, 1000)
    val b = SensorOrganCore.Fix(34.0, -86.0, 200.0, 5f, 0f, 0f, 61_000)
    check("haversine 1deg", near(SensorOrganCore.haversineMeters(a, b), 111_195.0, 500.0))
    check("bearing north", near(SensorOrganCore.initialBearingDeg(a, b), 0.0, 0.5))
    check("fix precise", SensorOrganCore.fixQuality(a, 2000) == SensorOrganCore.FixQuality.PRECISE)
    check("fix stale", SensorOrganCore.fixQuality(a, 999_000) == SensorOrganCore.FixQuality.STALE)
    check("teleport rejected", !SensorOrganCore.plausibleMove(a, b.copy(atMs = 2000)))
    check("move plausible", SensorOrganCore.plausibleMove(a, b.copy(atMs = 3_601_000)))
    // Sound
    check("dbfs full", near(SensorOrganCore.dbFs(1.0), 0.0, 0.001))
    check("dbfs half", near(SensorOrganCore.dbFs(0.5), -6.02, 0.01))
    check("rms", near(SensorOrganCore.rmsOf(doubleArrayOf(1.0, -1.0)), 1.0, 0.001))
    check("loudness", SensorOrganCore.loudnessLabel(65.0) == "conversation")
    val lp = SensorOrganCore.LowPass(0.5); lp.add(0.0)
    check("lowpass", near(lp.add(10.0), 5.0, 0.001))
    check("sample gate off", SensorOrganCore.sampleRate(false, false, false) == SensorOrganCore.SampleRate.OFF)

    // Tiles: readback settles, failure reverts, momentary, unavailable
    val m = TileStateCore.TileMachine(TileStateCore.TileId.CAFFEINE)
    check("tile unavailable tap none", m.onTap(0) is TileStateCore.Command.None)
    m.onObserved(false, 0)
    val cmd = m.onTap(1000)
    check("caffeine cmd", cmd is TileStateCore.Command.PutSetting && cmd.key == "screen_off_timeout")
    check("tile pending active", m.view(1000).state == TileStateCore.TileState.ACTIVE)
    m.onObserved(true, 2000)
    check("tile settled", m.view(2000).state == TileStateCore.TileState.ACTIVE && m.lastFailure == null)
    val m2 = TileStateCore.TileMachine(TileStateCore.TileId.USB_DEBUG)
    m2.onObserved(false, 0); m2.onTap(0); m2.onObserved(false, 10_000)
    check("tile failure recorded", m2.lastFailure != null && m2.view(10_000).state == TileStateCore.TileState.INACTIVE)
    val shot = TileStateCore.TileMachine(TileStateCore.TileId.SCREENSHOT)
    shot.onObserved(false, 0)
    check("screenshot momentary", shot.onTap(0) is TileStateCore.Command.Shell)
    val caf = TileStateCore.Caffeine(30 * 60_000); caf.start(0)
    check("caffeine remaining", caf.remainingMs(10 * 60_000) == 20 * 60_000L && !caf.expired(10 * 60_000))
    check("caffeine expired", caf.expired(31 * 60_000))
    check("tile order pinned", TileStateCore.orderTiles(
        listOf(TileStateCore.TileId.CAFFEINE, TileStateCore.TileId.USB_DEBUG),
        setOf(TileStateCore.TileId.USB_DEBUG), mapOf(TileStateCore.TileId.CAFFEINE to 99)
    ).first() == TileStateCore.TileId.USB_DEBUG)

    // Radial ring
    val segs = RadialRingCore.layout(4, 40.0, 100.0, gapDeg = 0.0)
    check("ring hit top", RadialRingCore.hit(segs, 0.0, 0.0, 0.0, -70.0) == 0)
    check("ring hit right", RadialRingCore.hit(segs, 0.0, 0.0, 70.0, 0.0) == 1)
    check("ring hub deadzone", RadialRingCore.hit(segs, 0.0, 0.0, 0.0, -10.0) == -1)
    check("ring outside", RadialRingCore.hit(segs, 0.0, 0.0, 0.0, -200.0) == -1)
    check("flick select", RadialRingCore.flickSelect(segs, 0.0, 0.0, 5.0, -30.0, 20.0) == 0)
    check("flick too short", RadialRingCore.flickSelect(segs, 0.0, 0.0, 0.0, -5.0, 20.0) == -1)
    val hoops = RadialRingCore.hoops(listOf(4, 8), 30.0, 40.0, 0.0)
    check("hoop hit outer", RadialRingCore.hitHoops(hoops, 0.0, 0.0, 0.0, -90.0) == (1 to 0))
    check("contrast bw", RadialRingCore.contrastRatio(0xFFFFFF, 0x000000) > 20.0)
    check("legible", RadialRingCore.legible(0xFFFFFF, 0x000000) && !RadialRingCore.legible(0x777777, 0x888888))

    // Widget host
    val w = WidgetHostCore.WidgetBinding(1, "pkg", "Cls")
    check("widget illegal jump", !WidgetHostCore.transition(w, WidgetHostCore.BindState.LIVE))
    check("widget bind flow", WidgetHostCore.transition(w, WidgetHostCore.BindState.BIND_REQUESTED) &&
        WidgetHostCore.transition(w, WidgetHostCore.BindState.BOUND) &&
        WidgetHostCore.transition(w, WidgetHostCore.BindState.LIVE))
    check("widget update due floor", !WidgetHostCore.updateDue(w.copy(updatePeriodMs = 60_000, lastUpdateMs = 0), 10 * 60_000) &&
        WidgetHostCore.updateDue(w.copy(lastUpdateMs = 0), 31 * 60_000))
    val grid = WidgetHostCore.Grid(4, 4)
    val placed = listOf(WidgetHostCore.WidgetBinding(2, "p", "c", cellX = 0, cellY = 0, spanX = 2, spanY = 2))
    check("first free cell", WidgetHostCore.firstFreeCell(grid, 2, 2, placed) == (2 to 0))
    check("overlap", WidgetHostCore.overlaps(placed[0], placed[0].copy(widgetId = 9, cellX = 1)))
    val spec = WidgetHostCore.parseDescription("big battery and storage widget every 15 min")
    check("widget spec parse", WidgetHostCore.DataSource.BATTERY in spec.sources &&
        WidgetHostCore.DataSource.STORAGE in spec.sources && spec.refreshMinutes == 15 && spec.spanX == 4)
    check("widget spec unknown honest", WidgetHostCore.parseDescription("purple elephants")
        .sources == listOf(WidgetHostCore.DataSource.CUSTOM_TEXT))

    println("ParitySensorTileTest: $passed passed, $failed failed")
    if (failed > 0) kotlin.system.exitProcess(1)
}
