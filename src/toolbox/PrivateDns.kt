package com.zachery.omnidevient.toolbox

import com.zachery.omnidevient.system.SystemManager
import com.zachery.omnidevient.toolbox.PrivateDnsCore.Desired
import com.zachery.omnidevient.toolbox.PrivateDnsCore.ProbeSample
import com.zachery.omnidevient.toolbox.PrivateDnsCore.Ranked
import com.zachery.omnidevient.toolbox.PrivateDnsCore.State
import java.io.DataInputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * PRIVATE DNS ORGAN — Android adapter (2026-12-15, first Toolbox
 * insides slice). Thin live shell over PrivateDnsCore: reads and
 * writes Settings.Global private_dns_mode/private_dns_specifier
 * through the house shell lane (SystemManager, broker uid 2000 —
 * the same route Forge's private-dns rows already use, with its
 * settled-readback poll), and runs the speed test the way the
 * mechanism demands: resolve each service name once via current
 * DNS, then up to three short DNS-over-TLS connections per
 * service asking for example.com, timed. ICMP ping is
 * unavailable to apps; this times the encrypted connection
 * Private DNS actually uses.
 *
 * Apply law (stage → apply → readback): nothing is written
 * until apply() is called with a Desired; writes run in plan
 * order and stop at the first failure; success is claimed only
 * when the read-back state verifies against the choice, and a
 * mismatch is reported chosen-vs-actual. All calls block (shell
 * + sockets) — callers run them off the UI thread.
 */
object PrivateDns {

    private const val CONNECT_TIMEOUT_MS = 3_000
    private const val READ_TIMEOUT_MS = 3_000

    /** What the phone holds right now, read fresh. */
    fun read(): State = PrivateDnsCore.parseState(
        SystemManager.getSetting("global", PrivateDnsCore.KEY_MODE),
        SystemManager.getSetting("global", PrivateDnsCore.KEY_SPECIFIER)
    )

    fun organLine(): String = "Private DNS: ${PrivateDnsCore.describe(read())}"

    data class ApplyResult(val ok: Boolean, val line: String)

    /**
     * Apply a staged choice and prove it by readback. A refusal
     * (invalid hostname) writes nothing. A mid-plan write
     * failure stops the plan and says which write failed; the
     * final line always comes from verify(), never from the
     * write's own claim.
     */
    fun apply(desired: Desired): ApplyResult {
        val plan = PrivateDnsCore.plan(read(), desired)
        plan.refusal?.let { return ApplyResult(false, it) }
        if (plan.alreadyThere) {
            val verdict = PrivateDnsCore.verify(desired, read())
            return ApplyResult(verdict.match, "Already there. ${verdict.line}")
        }
        for (write in plan.writes) {
            val res = SystemManager.setSetting("global", write.key, write.value)
            if (!res.ok) {
                val verdict = PrivateDnsCore.verify(desired, read())
                return ApplyResult(false,
                    "Write failed (${res.detail}). ${verdict.line}")
            }
        }
        val verdict = PrivateDnsCore.verify(desired, read())
        return ApplyResult(verdict.match, verdict.line)
    }

    /**
     * Speed test over the catalog (or a given hostname list):
     * resolve once, then up to PROBE_ATTEMPTS timed DoT queries
     * per service. A service that does not resolve or answer
     * keeps its failed attempts — ranking stays honest about
     * services that only answer on some networks.
     */
    fun speedTest(hostnames: List<String> = PrivateDnsCore.CATALOG.map { it.hostname }): List<Ranked> {
        val samples = hostnames.map { host ->
            val addresses = try {
                InetAddress.getAllByName(host).toList()
            } catch (e: Exception) {
                emptyList()
            }
            val attempts = (1..PrivateDnsCore.PROBE_ATTEMPTS).map { attempt ->
                if (addresses.isEmpty()) null
                else probeOnce(host, addresses[(attempt - 1) % addresses.size], attempt)
            }
            ProbeSample(host, attempts)
        }
        return PrivateDnsCore.rank(samples)
    }

    /**
     * One timed encrypted connection: TLS to port 853 with SNI
     * and hostname verification (the certificate must match the
     * service name, exactly as Android's Private DNS requires),
     * one example.com query, answer checked by the core.
     * Returns elapsed ms, or null on any failure.
     */
    private fun probeOnce(hostname: String, address: InetAddress, attempt: Int): Long? {
        val started = System.nanoTime()
        var socket: SSLSocket? = null
        return try {
            val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
            socket = factory.createSocket() as SSLSocket
            socket.soTimeout = READ_TIMEOUT_MS
            val params = socket.sslParameters
            params.serverNames = listOf(SNIHostName(hostname))
            params.endpointIdentificationAlgorithm = "HTTPS"
            socket.sslParameters = params
            socket.connect(InetSocketAddress(address, PrivateDnsCore.DOT_PORT), CONNECT_TIMEOUT_MS)
            socket.startHandshake()
            val id = (started / 1_000_000).toInt() and 0xFFFF xor (attempt shl 8)
            val out = socket.outputStream
            out.write(PrivateDnsCore.buildDotQuery(id, PrivateDnsCore.PROBE_QNAME))
            out.flush()
            val input = DataInputStream(socket.inputStream)
            val length = input.readUnsignedShort()
            if (length <= 0 || length > 65_535) return null
            val message = ByteArray(length)
            input.readFully(message)
            if (!PrivateDnsCore.dotResponseOk(message, id)) null
            else (System.nanoTime() - started) / 1_000_000
        } catch (e: Exception) {
            null
        } finally {
            try { socket?.close() } catch (e: Exception) { /* close is best-effort */ }
        }
    }
}
