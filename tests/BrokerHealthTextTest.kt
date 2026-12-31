import com.zachery.omnidevient.system.BrokerHealthText

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    val attached = BrokerHealthText.describe(true, "never probed")
    check("attached says attached", attached.startsWith("attached"))
    check("attached never demands pairing", !attached.contains("needs a code typed"))
    check("attached carries live self-start state", attached.contains("never probed"))

    val attachedNoEndpoint = BrokerHealthText.describe(true, "NO_ENDPOINT")
    check("attached overrides stale NO_ENDPOINT verdict",
        attachedNoEndpoint.startsWith("attached") &&
            !attachedNoEndpoint.contains("first pairing"))

    val down = BrokerHealthText.describe(false, "NO_ENDPOINT")
    check("down names restart, not pairing",
        down.contains("restart the broker") && !down.contains("needs a code typed"))

    val notPaired = BrokerHealthText.describe(false, "NOT_PAIRED")
    check("NOT_PAIRED is the only pairing-code case",
        notPaired.contains("needs a code typed"))

    val blank = BrokerHealthText.describe(false, "")
    check("blank state reads as never probed", blank.contains("never probed"))

    println("BrokerHealthTextTest: all passed")
}
