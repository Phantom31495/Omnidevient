import com.zachery.omnidevient.sense.FocusCore

fun main() {
    var pass = 0; var fail = 0
    fun check(name: String, cond: Boolean) {
        if (cond) { pass++; println("PASS $name") }
        else { fail++; println("FAIL $name") }
    }
    fun e(id: String, l: Int, t: Int) = FocusCore.Endpoint(
        id, id, l, t, l + 100, t + 50, true, false, true, false)
    // grid: a b / c d, plus far e below
    val items = FocusCore.readingOrder(listOf(
        e("d", 300, 200), e("b", 300, 0), e("e", 0, 600),
        e("a", 0, 0), e("c", 0, 200)))
    check("reading order a b c d e",
        items.map { it.id } == listOf("a", "b", "c", "d", "e"))
    check("next wraps", FocusCore.step(items, 4, +1) == 0)
    check("prev wraps", FocusCore.step(items, 0, -1) == 4)
    check("next from none", FocusCore.step(items, -1, +1) == 0)
    check("prev from none", FocusCore.step(items, -1, -1) == 4)
    check("empty step", FocusCore.step(emptyList(), -1, +1) == -1)
    check("right a->b", items[FocusCore.directional(
        items, 0, FocusCore.Dir.RIGHT)].id == "b")
    check("down a->c", items[FocusCore.directional(
        items, 0, FocusCore.Dir.DOWN)].id == "c")
    check("left b->a", items[FocusCore.directional(
        items, 1, FocusCore.Dir.LEFT)].id == "a")
    check("up d->b", items[FocusCore.directional(
        items, 3, FocusCore.Dir.UP)].id == "b")
    check("up from top row none-or-side",
        FocusCore.directional(items, 0, FocusCore.Dir.UP) == -1)
    check("down c->e", items[FocusCore.directional(
        items, 2, FocusCore.Dir.DOWN)].id == "e")
    check("readout carries id", items[0].readout.contains("a"))
    println("FocusCoreTest: $pass pass, $fail fail")
    if (fail > 0) kotlin.system.exitProcess(1)
}
