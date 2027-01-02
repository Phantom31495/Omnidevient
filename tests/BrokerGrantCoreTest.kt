import com.zachery.omnidevient.absorb.history.BrokerGrantCore.Grant
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.AttachDecision
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.attachDecision
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.applyPrompt
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.revoke
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.mayExec
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.encode
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.decode
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.validateArgv
import com.zachery.omnidevient.absorb.history.BrokerGrantCore.mayDepositBinder

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name"); println("ok: $name")
}

fun main() {
    val mgr = "com.zachery.omnidevient"
    var store = emptyMap<String, Grant>()
    check("manager allowed", attachDecision(store, mgr, 10632, "aa", true, mgr) == AttachDecision.ALLOW)
    check("unknown client prompts",
        attachDecision(store, "com.house.two", 10123, "bb", true, mgr) == AttachDecision.PROMPT)
    check("unverified refused",
        attachDecision(store, "com.house.two", 10123, "bb", false, mgr) == AttachDecision.REFUSE)
    store = applyPrompt(store, "com.house.two", 10123, "bb", approved = true, nowMs = 1000)
    check("granted client may exec", mayExec(store, "com.house.two", 10123, "bb", mgr))
    check("cert change re-prompts",
        attachDecision(store, "com.house.two", 10123, "cc", true, mgr) == AttachDecision.PROMPT)
    check("uid change re-prompts",
        attachDecision(store, "com.house.two", 10456, "bb", true, mgr) == AttachDecision.PROMPT)
    store = revoke(store, "com.house.two")
    check("revoke immediate", !mayExec(store, "com.house.two", 10123, "bb", mgr))
    val denied = applyPrompt(store, "com.house.three", 10124, "dd", approved = false, nowMs = 2000)
    check("denied refused",
        attachDecision(denied, "com.house.three", 10124, "dd", true, mgr) == AttachDecision.REFUSE)

    val enc = encode(denied)
    val dec = decode(enc)
    check("codec roundtrip", dec.store == denied && dec.droppedLines == 0)
    check("corrupt line dropped not granted",
        decode(enc + "\ngarbage-line").droppedLines == 1)
    check("empty store codec", decode(encode(emptyMap())).store.isEmpty())

    check("argv ok", validateArgv(listOf("id")).ok)
    check("argv with shell metachars is data not shell",
        validateArgv(listOf("echo", "a; rm -rf /")).ok)
    check("empty argv refused", !validateArgv(emptyList()).ok)
    check("relative program refused", !validateArgv(listOf("./evil")).ok)
    check("binder deposit shell/root only",
        mayDepositBinder(2000) && mayDepositBinder(0) && !mayDepositBinder(10632))
    println("BrokerGrantCoreTest: ALL PASS")
}
