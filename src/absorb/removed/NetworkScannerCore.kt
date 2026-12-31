package com.zachery.omnidevient.absorb.removed

/**
 * NETWORK SCANNER mechanism core (com.networkscanner.app, REMOVE
 * 2026-12-23). Mechanism: LAN discovery — derive subnet from own IP/
 * prefix, ping/ARP sweep with bounded concurrency, per-host port scan,
 * MAC vendor (OUI) lookup, hostname resolution, Wake-on-LAN magic
 * packet, favourites/history. Fresh house code, mechanism only.
 * Pure Kotlin, headless-tested. Sockets shell binds to these plans.
 */
object NetworkScannerCore {

    // ---- IPv4 / CIDR math -------------------------------------------------------------------
    fun parseIpv4(s: String): Long? {
        val parts = s.trim().split('.'); if (parts.size != 4) return null
        var v = 0L
        for (p in parts) {
            val n = p.toIntOrNull() ?: return null
            if (n !in 0..255 || (p.length > 1 && p.startsWith("0"))) return null
            v = (v shl 8) or n.toLong()
        }
        return v
    }
    fun formatIpv4(v: Long): String =
        (3 downTo 0).joinToString(".") { ((v shr (it * 8)) and 0xFF).toString() }
    fun netmask(prefix: Int): Long =
        if (prefix <= 0) 0L else (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
    data class Subnet(val network: Long, val prefix: Int) {
        val broadcast: Long get() = network or (netmask(prefix).inv() and 0xFFFFFFFFL)
        val hostCount: Long get() = when {
            prefix >= 32 -> 1; prefix == 31 -> 2
            else -> (1L shl (32 - prefix)) - 2
        }
        fun hosts(limit: Int = 4096): List<Long> = when {
            prefix >= 32 -> listOf(network)
            prefix == 31 -> listOf(network, network + 1)
            else -> (1..minOf(hostCount, limit.toLong())).map { network + it }
        }
        fun contains(ip: Long): Boolean = (ip and netmask(prefix)) == network
    }
    fun subnetOf(ip: String, prefix: Int): Subnet? {
        val v = parseIpv4(ip) ?: return null
        if (prefix !in 0..32) return null
        return Subnet(v and netmask(prefix), prefix)
    }
    fun parseCidr(s: String): Subnet? {
        val kv = s.trim().split('/'); if (kv.size != 2) return null
        return subnetOf(kv[0], kv[1].toIntOrNull() ?: return null)
    }

    // ---- Sweep planning -------------------------------------------------------------------------
    data class SweepPlan(val targets: List<Long>, val concurrency: Int,
                         val timeoutMs: Int, val batches: List<List<Long>>)
    /** Bounded concurrency batches; own IP first (instant self result),
     *  gateway second, rest ascending. */
    fun sweepPlan(subnet: Subnet, ownIp: Long?, gatewayIp: Long?,
                  concurrency: Int = 64, timeoutMs: Int = 600): SweepPlan {
        val hosts = subnet.hosts()
        val ordered = buildList {
            ownIp?.takeIf { it in hosts }?.let { add(it) }
            gatewayIp?.takeIf { it in hosts && it != ownIp }?.let { add(it) }
            addAll(hosts.filter { it != ownIp && it != gatewayIp })
        }
        return SweepPlan(ordered, concurrency, timeoutMs,
                         ordered.chunked(concurrency.coerceAtLeast(1)))
    }
    fun estimatedSweepMs(plan: SweepPlan): Long =
        plan.batches.size.toLong() * plan.timeoutMs

    // ---- Host records / merging ----------------------------------------------------------------------
    data class Host(val ip: Long, val mac: String? = null, val hostname: String? = null,
        val vendor: String? = null, val openPorts: List<Int> = emptyList(),
        val latencyMs: Int? = null, val favourite: Boolean = false,
        val firstSeenMs: Long = 0L, val lastSeenMs: Long = 0L) {
        val ipText get() = formatIpv4(ip)
        val alive get() = latencyMs != null
    }
    /** Merge ping result + ARP/MAC + hostname + ports into one record. */
    fun mergeHost(old: Host?, fresh: Host, nowMs: Long): Host = Host(
        ip = fresh.ip,
        mac = fresh.mac ?: old?.mac,
        hostname = fresh.hostname ?: old?.hostname,
        vendor = fresh.vendor ?: old?.vendor ?: vendorForMac(fresh.mac ?: old?.mac),
        openPorts = (fresh.openPorts + (old?.openPorts ?: emptyList())).distinct().sorted(),
        latencyMs = fresh.latencyMs,
        favourite = old?.favourite ?: fresh.favourite,
        firstSeenMs = old?.firstSeenMs?.takeIf { it > 0 } ?: nowMs,
        lastSeenMs = if (fresh.latencyMs != null) nowMs else (old?.lastSeenMs ?: 0L)
    )
    fun sortHosts(hosts: List<Host>): List<Host> =
        hosts.sortedWith(compareByDescending<Host> { it.favourite }
            .thenByDescending { it.alive }.thenBy { it.ip })

    // ---- MAC / OUI vendor --------------------------------------------------------------------------------
    fun normalizeMac(mac: String): String? {
        val hex = mac.replace(Regex("[^0-9A-Fa-f]"), "").uppercase()
        if (hex.length != 12) return null
        return hex.chunked(2).joinToString(":")
    }
    private val ouiTable = mapOf(
        "005056" to "VMware", "000C29" to "VMware", "001C42" to "Parallels",
        "080027" to "VirtualBox", "525400" to "QEMU/KVM", "B827EB" to "Raspberry Pi",
        "DCA632" to "Raspberry Pi", "E45F01" to "Raspberry Pi",
        "001B63" to "Apple", "3C0754" to "Apple", "F0D1A9" to "Apple",
        "001A11" to "Google", "F4F5D8" to "Google", "001E58" to "Samsung",
        "5C3C27" to "Samsung", "0023D6" to "Samsung", "001F3B" to "Intel",
        "3C970E" to "Intel", "001517" to "Intel", "0050F2" to "Microsoft",
        "7C1E52" to "Microsoft", "001DD8" to "Microsoft", "0024D7" to "Intel",
        "A0C589" to "Netgear", "001F33" to "Netgear", "001B2F" to "Netgear",
        "00259C" to "Cisco-Linksys", "001E2A" to "Cisco", "00000C" to "Cisco",
        "00184D" to "TP-Link", "50C7BF" to "TP-Link", "EC086B" to "TP-Link",
        "001D7E" to "Cisco-Linksys", "C03F0E" to "Netgear"
    )
    fun vendorForMac(mac: String?): String? {
        val norm = mac?.let { normalizeMac(it) } ?: return null
        // locally-administered bit: randomized MAC, vendor meaningless
        val firstOctet = norm.substring(0, 2).toInt(16)
        if (firstOctet and 0x02 != 0) return "Randomized (private) MAC"
        return ouiTable[norm.replace(":", "").substring(0, 6)]
    }

    // ---- Port scan ----------------------------------------------------------------------------------------------
    val commonPorts = listOf(21, 22, 23, 25, 53, 80, 110, 139, 143, 443, 445,
        554, 631, 993, 995, 1883, 3306, 3389, 5000, 5060, 5353, 8000, 8080,
        8443, 9000, 9100, 27017, 32400, 62078)
    fun portService(port: Int): String = when (port) {
        21 -> "FTP"; 22 -> "SSH"; 23 -> "Telnet"; 25 -> "SMTP"; 53 -> "DNS"
        80 -> "HTTP"; 110 -> "POP3"; 139 -> "NetBIOS"; 143 -> "IMAP"; 443 -> "HTTPS"
        445 -> "SMB"; 554 -> "RTSP"; 631 -> "IPP"; 993 -> "IMAPS"; 995 -> "POP3S"
        1883 -> "MQTT"; 3306 -> "MySQL"; 3389 -> "RDP"; 5000 -> "UPnP/HTTP"
        5060 -> "SIP"; 5353 -> "mDNS"; 8000, 8080 -> "HTTP-alt"; 8443 -> "HTTPS-alt"
        9000 -> "HTTP-alt"; 9100 -> "JetDirect"; 27017 -> "MongoDB"
        32400 -> "Plex"; 62078 -> "iOS lockdown"; else -> "unknown"
    }
    fun parsePortRange(s: String): List<Int> {
        val out = sortedSetOf<Int>()
        for (part in s.split(',')) {
            val p = part.trim(); if (p.isEmpty()) continue
            if ('-' in p) {
                val ab = p.split('-', limit = 2)
                val a = ab[0].trim().toIntOrNull(); val b = ab[1].trim().toIntOrNull()
                if (a != null && b != null) for (port in minOf(a, b)..maxOf(a, b))
                    if (port in 1..65535) out.add(port)
            } else p.toIntOrNull()?.takeIf { it in 1..65535 }?.let { out.add(it) }
        }
        return out.toList()
    }

    // ---- Wake-on-LAN ------------------------------------------------------------------------------------------------
    /** Magic packet: 6x 0xFF + MAC repeated 16x = 102 bytes. */
    fun magicPacket(mac: String): ByteArray? {
        val norm = normalizeMac(mac) ?: return null
        val macBytes = norm.split(':').map { it.toInt(16).toByte() }
        val out = ByteArray(102)
        for (i in 0 until 6) out[i] = 0xFF.toByte()
        for (r in 0 until 16) for (i in 0 until 6) out[6 + r * 6 + i] = macBytes[i]
        return out
    }
    fun wolBroadcast(subnet: Subnet): String = formatIpv4(subnet.broadcast)
}
