import com.zachery.omnidevient.toolbox.PrivateDnsCore
import com.zachery.omnidevient.toolbox.PrivateDnsCore.Desired
import com.zachery.omnidevient.toolbox.PrivateDnsCore.Mode
import com.zachery.omnidevient.toolbox.PrivateDnsCore.ProbeSample

private fun check(name: String, cond: Boolean) {
    if (!cond) throw AssertionError("FAIL: $name")
    println("ok: $name")
}

fun main() {
    // ---- state parsing: what the phone actually holds ----
    val off = PrivateDnsCore.parseState("off", "dns.google")
    check("mode off parses, specifier retained", off.mode == Mode.OFF && off.hostname == "dns.google")
    check("unset mode is Android default automatic, marked not explicit",
        PrivateDnsCore.parseState(null, null).let { it.mode == Mode.OPPORTUNISTIC && !it.explicit })
    check("settings 'null' text is unset, not a mode",
        PrivateDnsCore.parseState("null", "null").mode == Mode.OPPORTUNISTIC)
    val host = PrivateDnsCore.parseState("hostname", "One.One.One.One")
    check("hostname mode normalizes case", host.mode == Mode.HOSTNAME && host.hostname == "one.one.one.one")
    check("unknown mode kept honest, never guessed",
        PrivateDnsCore.parseState("weird", null).mode == Mode.UNKNOWN)
    check("describe off", PrivateDnsCore.describe(off) == "Off")
    check("describe catalog host by service name",
        PrivateDnsCore.describe(host) == "Cloudflare (one.one.one.one)")
    check("describe custom host as custom",
        PrivateDnsCore.describe(PrivateDnsCore.parseState("hostname", "dns.example.org"))
            == "Custom (dns.example.org)")

    // ---- catalog: the 15 services from the 2026-12-15 rundown ----
    check("catalog holds 15 services", PrivateDnsCore.CATALOG.size == 15)
    check("catalog hostnames unique and all valid",
        PrivateDnsCore.CATALOG.map { it.hostname }.distinct().size == 15 &&
            PrivateDnsCore.CATALOG.all { PrivateDnsCore.validateHostname(it.hostname).ok })
    check("filtering services flagged, plain ones not",
        PrivateDnsCore.matchService("dns.adguard-dns.com")!!.filtering &&
            !PrivateDnsCore.matchService("dns.google")!!.filtering)
    check("OpenDNS carries its some-networks warning",
        PrivateDnsCore.matchService("dns.opendns.com")!!.note.contains("some networks"))

    // ---- hostname validation: refuse before any write ----
    check("valid hostname normalized",
        PrivateDnsCore.validateHostname("  DNS.Google. ").hostname == "dns.google")
    check("scheme refused", !PrivateDnsCore.validateHostname("https://dns.google").ok)
    check("port refused", !PrivateDnsCore.validateHostname("dns.google:853").ok)
    check("path refused", !PrivateDnsCore.validateHostname("dns.google/query").ok)
    check("underscore refused", !PrivateDnsCore.validateHostname("dns_google.com").ok)
    check("IP literal refused (cert cannot match)",
        !PrivateDnsCore.validateHostname("8.8.8.8").ok)
    check("single label refused", !PrivateDnsCore.validateHostname("localhost").ok)
    check("leading hyphen label refused", !PrivateDnsCore.validateHostname("-dns.google").ok)
    check("empty refused with reason",
        PrivateDnsCore.validateHostname("").let { !it.ok && it.error.isNotEmpty() })
    check("shell metacharacters refused",
        !PrivateDnsCore.validateHostname("dns.google;reboot").ok)

    // ---- write plan: stage, order, no-op, refusal ----
    val toHost = PrivateDnsCore.plan(off, Desired.Hostname("dns.quad9.net"))
    check("hostname plan writes specifier before mode",
        toHost.writes.map { it.key } == listOf("private_dns_specifier", "private_dns_mode") &&
            toHost.writes[1].value == "hostname")
    val toOff = PrivateDnsCore.plan(host, Desired.Off)
    check("off plan writes mode only, specifier left for return",
        toOff.writes.size == 1 && toOff.writes[0].value == "off")
    check("already-there is a no-op plan, said plainly",
        PrivateDnsCore.plan(host, Desired.Hostname("one.one.one.one"))
            .let { it.writes.isEmpty() && it.alreadyThere })
    check("invalid desired host refused, zero writes",
        PrivateDnsCore.plan(off, Desired.Hostname("not a host"))
            .let { it.writes.isEmpty() && it.refusal != null })
    check("automatic plan from off",
        PrivateDnsCore.plan(off, Desired.Automatic).writes.single().value == "opportunistic")

    // ---- readback verification: chosen vs actual, never bare done ----
    check("readback match verified",
        PrivateDnsCore.verify(Desired.Hostname("dns.quad9.net"),
            PrivateDnsCore.parseState("hostname", "dns.quad9.net")).match)
    val mismatch = PrivateDnsCore.verify(Desired.Hostname("dns.quad9.net"), off)
    check("readback mismatch surfaced chosen-vs-actual",
        !mismatch.match && mismatch.line.contains("Quad9") && mismatch.line.contains("Off"))
    check("off verified against off readback",
        PrivateDnsCore.verify(Desired.Off, off).match)

    // ---- speed-test ranking math: median of up to 3, failures honest ----
    val ranked = PrivateDnsCore.rank(listOf(
        ProbeSample("dns.google", listOf(90L, 30L, 60L)),
        ProbeSample("one.one.one.one", listOf(20L, null, 40L)),
        ProbeSample("dns.opendns.com", listOf(null, null, null)),
        ProbeSample("dns.quad9.net", listOf(50L, 50L, 50L))
    ))
    check("ranked by median, fastest first",
        ranked.map { it.hostname } == listOf(
            "one.one.one.one", "dns.quad9.net", "dns.google", "dns.opendns.com"))
    check("median of successes only", ranked[0].medianMs == 20L && ranked[0].successes == 2)
    check("unreachable kept last with no invented time",
        ranked.last().medianMs == null && ranked.last().successes == 0)
    check("even-count median is lower-middle, deterministic",
        PrivateDnsCore.median(listOf(10L, 20L)) == 10L)

    // ---- DoT wire format: the encrypted connection actually used ----
    val q = PrivateDnsCore.buildDotQuery(0x1234, "example.com")
    check("dot query length-prefixed and well-formed",
        q.size == 2 + 12 + 13 + 4 &&
            ((q[0].toInt() and 0xFF) shl 8 or (q[1].toInt() and 0xFF)) == q.size - 2 &&
            q[2].toInt() == 0x12 && q[3].toInt() == 0x34)
    val resp = q.copyOf()
    resp[4] = 0x81.toByte(); resp[5] = 0x80.toByte() // QR+RD, RA, rcode 0
    check("dot response accepted on id+QR+rcode0",
        PrivateDnsCore.dotResponseOk(resp.copyOfRange(2, resp.size), 0x1234))
    check("dot response wrong id refused",
        !PrivateDnsCore.dotResponseOk(resp.copyOfRange(2, resp.size), 0x9999))
    check("truncated response refused, never throws",
        !PrivateDnsCore.dotResponseOk(byteArrayOf(0x12), 0x1234))

    println("PrivateDnsCoreTest: ALL PASS")
}
