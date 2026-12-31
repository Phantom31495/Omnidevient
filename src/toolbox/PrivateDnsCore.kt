package com.zachery.omnidevient.toolbox

/**
 * PRIVATE DNS CORE — first Toolbox insides slice (2026-12-15,
 * Zachary's doctrine: Omni like ADB/Root Toolbox but better —
 * reverse-engineer the mechanism, synthesize fresh house code
 * behaving identically, parity-proven; design resemblance is a
 * miss). Mechanism read from the live rundown
 * (your_files/adb-root-toolbox-rundown-2026-12-15.md §1):
 * stage → explain → Apply → read the phone back and show what it
 * really holds; chosen-vs-actual mismatches surfaced, not hidden;
 * speed test = resolve once, then up to three short encrypted
 * (DNS-over-TLS) connections per service asking for example.com,
 * because ICMP ping is unavailable to apps and the encrypted
 * connection is the one Private DNS actually uses.
 *
 * Pure logic, no Android imports (the AppSenseCore pattern):
 * state parsing, the service catalog, hostname validation, the
 * ordered write plan, readback verification, speed-test ranking
 * math, and the DoT wire format are decided here and
 * headless-tested (tests/PrivateDnsCoreTest.kt). The adapter
 * (PrivateDns.kt) only reads/writes Settings.Global through the
 * house shell lane and opens the TLS sockets. No third-party
 * code copied; catalog hostnames are public service facts
 * (CleanBrowsing trio verified against cleanbrowsing.org
 * 2026-12-15; the rest read off the phone in the rundown).
 */
object PrivateDnsCore {

    const val KEY_MODE = "private_dns_mode"
    const val KEY_SPECIFIER = "private_dns_specifier"
    const val DOT_PORT = 853
    const val PROBE_QNAME = "example.com"
    const val PROBE_ATTEMPTS = 3

    // ---------- state: what the phone actually holds ----------

    enum class Mode { OFF, OPPORTUNISTIC, HOSTNAME, UNKNOWN }

    /**
     * [explicit] false = the setting is unset and Android's
     * default (Automatic/opportunistic) is in force — said
     * plainly rather than presented as a choice Zachary made.
     * [hostname] is the retained specifier even when mode is off
     * (Android keeps it; turning back on restores it).
     */
    data class State(
        val mode: Mode,
        val hostname: String?,
        val explicit: Boolean,
        val rawMode: String?
    )

    private fun clean(raw: String?): String? {
        val v = raw?.trim()?.lowercase()
        return if (v.isNullOrEmpty() || v == "null") null else v
    }

    fun parseState(modeRaw: String?, specifierRaw: String?): State {
        val modeText = clean(modeRaw)
        val host = clean(specifierRaw)?.trimEnd('.')
        val mode = when (modeText) {
            null -> Mode.OPPORTUNISTIC
            "off" -> Mode.OFF
            "opportunistic" -> Mode.OPPORTUNISTIC
            "hostname" -> Mode.HOSTNAME
            else -> Mode.UNKNOWN
        }
        return State(mode, host, explicit = modeText != null, rawMode = modeText)
    }

    fun describe(state: State): String = when (state.mode) {
        Mode.OFF -> "Off"
        Mode.OPPORTUNISTIC ->
            if (state.explicit) "Automatic" else "Automatic (Android default, unset)"
        Mode.HOSTNAME -> {
            val host = state.hostname
            val svc = host?.let { matchService(it) }
            when {
                host == null -> "Hostname mode with no host set (broken — DNS may fail)"
                svc != null -> "${svc.name} ($host)"
                else -> "Custom ($host)"
            }
        }
        Mode.UNKNOWN -> "Unknown mode '${state.rawMode}' (phone holds something unrecognized)"
    }

    // ---------- catalog: the 15 services from the rundown ----------

    data class Service(
        val name: String,
        val hostname: String,
        val filtering: Boolean,
        val note: String
    )

    val CATALOG: List<Service> = listOf(
        Service("Google Public DNS", "dns.google", false, "No filtering."),
        Service("Cloudflare", "one.one.one.one", false, "No filtering; the 2026-12-13 validated choice."),
        Service("Cloudflare Security", "security.cloudflare-dns.com", true, "Blocks malware/phishing domains."),
        Service("Cloudflare Family", "family.cloudflare-dns.com", true, "Blocks malware and adult content."),
        Service("Quad9", "dns.quad9.net", true, "Blocks known malicious domains."),
        Service("Quad9 (no filtering)", "dns10.quad9.net", false, "Quad9 without the blocklist."),
        Service("AdGuard DNS", "dns.adguard-dns.com", true, "Blocks ads and trackers in every app."),
        Service("AdGuard Family", "family.adguard-dns.com", true, "Ads/trackers plus adult content."),
        Service("AdGuard (no filtering)", "unfiltered.adguard-dns.com", false, "AdGuard without filtering."),
        Service("OpenDNS", "dns.opendns.com", true,
            "Answers on some networks only — check with the speed test before applying."),
        Service("CleanBrowsing Family", "family-filter-dns.cleanbrowsing.org", true,
            "Blocks adult content, proxies/VPNs; forces SafeSearch."),
        Service("CleanBrowsing Adult", "adult-filter-dns.cleanbrowsing.org", true,
            "Blocks adult content and malware."),
        Service("CleanBrowsing Security", "security-filter-dns.cleanbrowsing.org", true,
            "Blocks phishing/malware only."),
        Service("NextDNS", "dns.nextdns.io", true,
            "Filtering follows the NextDNS profile tied to the hostname."),
        Service("DNS.SB", "dot.sb", false, "No filtering.")
    )

    fun matchService(hostname: String): Service? =
        CATALOG.firstOrNull { it.hostname == hostname.trim().lowercase().trimEnd('.') }

    // ---------- hostname validation: refuse before any write ----------

    data class Validation(val ok: Boolean, val hostname: String?, val error: String)

    /**
     * A Private DNS specifier must be a bare hostname whose TLS
     * certificate can match: no scheme/port/path, no IP literal,
     * DNS label rules, at least one dot. Anything else is refused
     * with the reason — a bad specifier in hostname mode breaks
     * DNS phone-wide, so validation is the safety mechanism.
     */
    fun validateHostname(raw: String): Validation {
        fun bad(why: String) = Validation(false, null, why)
        val host = raw.trim().lowercase().trimEnd('.')
        if (host.isEmpty()) return bad("hostname is empty")
        if (host.contains("://")) return bad("give the bare hostname, not a URL (no https://)")
        if (host.contains(':')) return bad("no port — Private DNS always uses $DOT_PORT")
        if (host.contains('/')) return bad("no path — bare hostname only")
        if (host.any { it.isWhitespace() }) return bad("hostname cannot contain spaces")
        if (host.length > 253) return bad("hostname longer than 253 characters")
        if (host.all { it.isDigit() || it == '.' })
            return bad("an IP address cannot be a Private DNS host — the TLS certificate needs a name")
        val labels = host.split('.')
        if (labels.size < 2) return bad("hostname needs at least one dot, e.g. dns.google")
        for (label in labels) {
            if (label.isEmpty()) return bad("empty label (double dot) in hostname")
            if (label.length > 63) return bad("label '$label' longer than 63 characters")
            if (!label.all { it.isLetterOrDigit() || it == '-' })
                return bad("label '$label' has characters outside letters/digits/hyphen")
            if (label.startsWith('-') || label.endsWith('-'))
                return bad("label '$label' cannot start or end with a hyphen")
        }
        val tld = labels.last()
        if (tld.length < 2 || !tld.all { it.isLetter() })
            return bad("top-level domain '$tld' does not look like a real TLD")
        return Validation(true, host, "")
    }

    // ---------- write plan: stage → ordered writes → readback ----------

    sealed class Desired {
        object Off : Desired()
        object Automatic : Desired()
        data class Hostname(val hostname: String) : Desired()
    }

    data class SettingWrite(val key: String, val value: String)

    data class Plan(
        val writes: List<SettingWrite>,
        val alreadyThere: Boolean,
        val refusal: String?
    )

    fun describeDesired(desired: Desired): String = when (desired) {
        Desired.Off -> "Off"
        Desired.Automatic -> "Automatic"
        is Desired.Hostname -> {
            val host = desired.hostname.trim().lowercase().trimEnd('.')
            matchService(host)?.let { "${it.name} ($host)" } ?: "Custom ($host)"
        }
    }

    /**
     * Order is the mechanism: hostname mode writes the specifier
     * FIRST, then flips the mode — flipping first would point
     * Android at a stale or empty specifier and break DNS until
     * the second write lands. Off/Automatic write the mode only;
     * the specifier stays retained for the return trip.
     */
    fun plan(current: State, desired: Desired): Plan {
        return when (desired) {
            Desired.Off ->
                if (current.mode == Mode.OFF) Plan(emptyList(), true, null)
                else Plan(listOf(SettingWrite(KEY_MODE, "off")), false, null)
            Desired.Automatic ->
                if (current.mode == Mode.OPPORTUNISTIC) Plan(emptyList(), true, null)
                else Plan(listOf(SettingWrite(KEY_MODE, "opportunistic")), false, null)
            is Desired.Hostname -> {
                val v = validateHostname(desired.hostname)
                if (!v.ok) return Plan(emptyList(), false,
                    "REFUSED: ${v.error} — nothing was written")
                val host = v.hostname!!
                if (current.mode == Mode.HOSTNAME && current.hostname == host)
                    Plan(emptyList(), true, null)
                else Plan(
                    listOf(
                        SettingWrite(KEY_SPECIFIER, host),
                        SettingWrite(KEY_MODE, "hostname")
                    ), false, null)
            }
        }
    }

    data class Verdict(val match: Boolean, val line: String)

    /** Chosen-vs-actual, the Toolbox power-profile honesty line. */
    fun verify(desired: Desired, readback: State): Verdict {
        val match = when (desired) {
            Desired.Off -> readback.mode == Mode.OFF
            Desired.Automatic -> readback.mode == Mode.OPPORTUNISTIC
            is Desired.Hostname -> readback.mode == Mode.HOSTNAME &&
                readback.hostname == desired.hostname.trim().lowercase().trimEnd('.')
        }
        val line = if (match)
            "Private DNS is ${describe(readback)} — read back from the phone."
        else
            "You chose ${describeDesired(desired)}; the phone reports ${describe(readback)}."
        return Verdict(match, line)
    }

    // ---------- speed-test ranking: median of up to 3 attempts ----------

    /** One service's probe: attempt times in ms, null = failed. */
    data class ProbeSample(val hostname: String, val attemptsMs: List<Long?>)

    data class Ranked(
        val hostname: String,
        val medianMs: Long?,
        val successes: Int,
        val attempts: Int
    )

    /** Lower-middle median: deterministic, never invents a time. */
    fun median(values: List<Long>): Long? {
        if (values.isEmpty()) return null
        val sorted = values.sorted()
        return sorted[(sorted.size - 1) / 2]
    }

    /**
     * Reachable services first by median (ties: more successes,
     * then hostname for determinism); unreachable services stay
     * in the list last with no invented time — OpenDNS answering
     * on some networks only must read as exactly that.
     */
    fun rank(samples: List<ProbeSample>): List<Ranked> =
        samples.map { s ->
            val ok = s.attemptsMs.filterNotNull()
            Ranked(s.hostname, median(ok), ok.size, s.attemptsMs.size)
        }.sortedWith(
            compareBy<Ranked> { it.medianMs == null }
                .thenBy { it.medianMs ?: Long.MAX_VALUE }
                .thenByDescending { it.successes }
                .thenBy { it.hostname }
        )

    // ---------- DoT wire format (RFC 7858 framing, RFC 1035 query) ----------

    /**
     * Length-prefixed DNS query asking for [qname] A records —
     * the short encrypted connection the speed test times.
     * Fresh implementation from the wire format, no copied code.
     */
    fun buildDotQuery(id: Int, qname: String): ByteArray {
        val labels = qname.trim().trimEnd('.').split('.')
        val body = mutableListOf<Byte>()
        body.add(((id shr 8) and 0xFF).toByte()); body.add((id and 0xFF).toByte())
        body.add(0x01); body.add(0x00) // RD set, standard query
        body.add(0); body.add(1)       // QDCOUNT 1
        body.add(0); body.add(0)       // ANCOUNT
        body.add(0); body.add(0)       // NSCOUNT
        body.add(0); body.add(0)       // ARCOUNT
        for (label in labels) {
            body.add(label.length.toByte())
            for (c in label) body.add(c.code.toByte())
        }
        body.add(0)                    // root label
        body.add(0); body.add(1)       // QTYPE A
        body.add(0); body.add(1)       // QCLASS IN
        val out = ByteArray(2 + body.size)
        out[0] = ((body.size shr 8) and 0xFF).toByte()
        out[1] = (body.size and 0xFF).toByte()
        body.forEachIndexed { i, b -> out[2 + i] = b }
        return out
    }

    /**
     * A probe counts only if the answer is a real DNS response:
     * matching id, QR bit set, rcode 0. Truncation or garbage is
     * a failed attempt, never an exception into the organ.
     */
    fun dotResponseOk(message: ByteArray, expectedId: Int): Boolean {
        if (message.size < 12) return false
        val id = ((message[0].toInt() and 0xFF) shl 8) or (message[1].toInt() and 0xFF)
        if (id != (expectedId and 0xFFFF)) return false
        val flags = ((message[2].toInt() and 0xFF) shl 8) or (message[3].toInt() and 0xFF)
        val qr = flags and 0x8000 != 0
        val rcode = flags and 0x000F
        return qr && rcode == 0
    }
}
