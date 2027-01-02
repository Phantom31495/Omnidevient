import com.zachery.omnidevient.absorb.history.WidgetSpecCore.Spec
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.Binding
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.Source
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.TapAction
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.validate
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.revise
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.compile
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.readbackOk
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.encode
import com.zachery.omnidevient.absorb.history.WidgetSpecCore.decode

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name"); println("ok: $name")
}

fun main() {
    val spec = Spec("trip-dash", 1, "Trip", cols = 4, rows = 2,
        bindings = listOf(
            Binding(Source.CALENDAR, "next flight", "Flight"),
            Binding(Source.COUNTDOWN, "2026-12-25", "Days")),
        refreshMinutes = 60, tap = TapAction.OPEN_VIEWPOINT, tapTarget = "trip")
    val granted = setOf(Source.CALENDAR, Source.COUNTDOWN)
    check("valid spec", validate(spec, granted).ok)
    check("out-of-scope refused visibly",
        validate(spec, setOf(Source.CALENDAR)).problems.any { it.contains("out-of-scope") })
    check("refresh below floor refused",
        !validate(spec.copy(refreshMinutes = 5), granted).ok)
    check("refresh 0 on-open allowed", validate(spec.copy(refreshMinutes = 0), granted).ok)
    check("command tap target refused",
        !validate(spec.copy(tapTarget = "rm -rf /"), granted).ok)
    check("oversize refused", !validate(spec.copy(cols = 9), granted).ok)
    check("no bindings refused", !validate(spec.copy(bindings = emptyList()), granted).ok)

    val v2 = revise(spec) { it.copy(title = "Trip 2") }
    check("revise bumps version, id kept", v2.version == 2 && v2.id == spec.id)
    var idChangeRefused = false
    try { revise(spec) { it.copy(id = "other") } } catch (e: IllegalArgumentException) {
        idChangeRefused = true }
    check("id immutable", idChangeRefused)

    val cells = compile(spec)
    check("compile row-major", cells.size == 2 && cells[0].row == 0 && cells[1].col == 1)
    check("readback exact", readbackOk(mapOf("Flight" to "UA1"), mapOf("Flight" to "UA1")))
    check("readback mismatch caught",
        !readbackOk(mapOf("Flight" to "UA1"), mapOf("Flight" to "UA2")))

    val round = decode(encode(spec))
    check("codec roundtrip", round == spec)
    check("garbage decode null", decode("hello world") == null)
    println("WidgetSpecCoreTest: ALL PASS")
}
