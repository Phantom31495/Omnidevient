import com.zachery.omnidevient.viewpoint.ViewpointCore

fun main() {
    var pass = 0; var fail = 0
    fun check(name: String, cond: Boolean) {
        if (cond) { pass++; println("PASS $name") } else { fail++; println("FAIL $name") }
    }
    val items = listOf(
        ViewpointCore.PickItem("com.example.camera", "Camera", "installed package", "version 1 · enabled=true", "shell", "inspect"),
        ViewpointCore.PickItem("global/private_dns_mode", "Private DNS mode", "Forge editable setting", "off", "shell settings put", "write staged, read back"),
        ViewpointCore.PickItem("android.permission.CAMERA", "CAMERA", "permission", "requested by 40 packages", "shell pm grant", "grant per-app")
    )
    check("filter empty returns all", ViewpointCore.filter(items, "").size == 3)
    check("filter token matches id", ViewpointCore.filter(items, "private_dns").size == 1)
    check("filter multi-token AND", ViewpointCore.filter(items, "camera permission").size == 1)
    check("filter no match empty", ViewpointCore.filter(items, "zzz").isEmpty())
    check("dropdown line carries id", items[0].dropdownLine.contains("com.example.camera"))
    val prev = ViewpointCore.preview("Settings keys (current values)", items[1], "hostname")
    check("preview shows current", prev.contains("Current state/value: off"))
    check("preview shows staged", prev.contains("STAGED (not applied yet): hostname"))
    check("preview shows preview arrow", prev.contains("off  ->  hostname"))
    check("preview null selection honest", ViewpointCore.preview("Apps", null, "").contains("Nothing selected"))
    check("readback ok exact", ViewpointCore.readbackVerdict("hostname", "hostname").startsWith("READBACK OK"))
    check("readback mismatch named", ViewpointCore.readbackVerdict("hostname", "off").startsWith("READBACK MISMATCH"))
    check("readback empty staged", ViewpointCore.readbackVerdict("", "off").contains("nothing applied"))
    check("monitor line count+watch", ViewpointCore.monitorLine("Apps", 750, "com.x", "22:30:00", "battery 90%")
        .contains("750 live entries"))
    check("coverage dropped=0", ViewpointCore.coverage(ViewpointCore.CATEGORIES).contains("dropped=0"))
    check("coverage missing named", ViewpointCore.coverage(listOf(ViewpointCore.CATEGORIES[0])).contains("MISSING"))
    check("categories count 11", ViewpointCore.CATEGORIES.size == 11)
    println("ViewpointCoreTest: $pass pass, $fail fail")
    if (fail > 0) kotlin.system.exitProcess(1)
}
