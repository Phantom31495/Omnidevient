package com.zachery.omnidevient.broker

import android.content.Context
import android.net.wifi.WifiManager
import android.os.Build
import android.util.Log
import com.zachery.omnidevient.probe.ProbeSink
import io.github.muntashirakon.adb.AbsAdbConnectionManager
import io.github.muntashirakon.adb.AdbPairingRequiredException
import io.github.muntashirakon.adb.android.AdbMdns
import java.io.File
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.cert.Certificate
import java.security.cert.CertificateFactory
import java.security.spec.PKCS8EncodedKeySpec
import java.util.Date
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The libadb-android connection manager for the being: its own RSA
 * keypair + self-signed certificate, generated on the phone and
 * persisted in the app's private files (adb/private.key, adb/cert.der).
 * The key never leaves the phone. (libadb-android 3.1.1, Apache-2.0
 * grant — the lane-e2 study's take; artifacts vendored under libs/
 * with provenance in the E2 proof file.)
 */
class OmniAdbManager private constructor(
    private val key: PrivateKey,
    private val cert: Certificate
) : AbsAdbConnectionManager() {

    init { setApi(Build.VERSION.SDK_INT) }

    override fun getPrivateKey(): PrivateKey = key
    override fun getCertificate(): Certificate = cert
    override fun getDeviceName(): String = "omnidevient"

    companion object {
        /** Load the persisted identity, or generate + persist a fresh one. Returns (manager, generatedFlag, fingerprint). */
        fun loadOrCreate(context: Context): Triple<OmniAdbManager, Boolean, String> {
            val dir = File(context.filesDir, "adb").apply { mkdirs() }
            val keyFile = File(dir, "private.key")
            val certFile = File(dir, "cert.der")
            if (keyFile.isFile && certFile.isFile) {
                val kf = KeyFactory.getInstance("RSA")
                val key = kf.generatePrivate(PKCS8EncodedKeySpec(keyFile.readBytes()))
                val cert = CertificateFactory.getInstance("X.509")
                    .generateCertificate(certFile.inputStream())
                return Triple(OmniAdbManager(key, cert), false, fingerprint(cert))
            }
            val kpg = KeyPairGenerator.getInstance("RSA")
            kpg.initialize(2048)
            val kp = kpg.generateKeyPair()
            val cert = generateSelfSigned(kp)
            keyFile.writeBytes(kp.private.encoded)
            certFile.writeBytes(cert.encoded)
            return Triple(OmniAdbManager(kp.private, cert), true, fingerprint(cert))
        }

        /**
         * Self-signed certificate, built directly as DER. Two library
         * routes were tried and rejected on evidence: BouncyCastle's
         * cert builders live in bcpkix (not vendored), and the
         * platform's android.sun.security.x509 factory throws
         * ClassNotFoundException for KeyIdentifier on this build
         * (device logcat, 2026-11-25 18:44). A v3 TBSCertificate is a
         * small, fixed structure — encoding it directly has no
         * dependency at all. 10-year validity (the libadb reference
         * app's 1-day expiry would silently kill the leg; deliberate
         * deviation, recorded).
         */
        private fun generateSelfSigned(kp: KeyPair): Certificate {
            val now = System.currentTimeMillis()
            val notBefore = Date(now - 60_000)
            val notAfter = Date(now + 10L * 365 * 24 * 3600 * 1000)
            val tbs = buildTbs(kp, notBefore, notAfter, (now and 0x7fffffff))
            val signer = java.security.Signature.getInstance("SHA512withRSA")
            signer.initSign(kp.private)
            signer.update(tbs)
            val signature = signer.sign()
            val certDer = derSeq(
                tbs,
                derSeq(derOid(OID_SHA512_WITH_RSA), derNull()),
                derBitString(signature)
            )
            return CertificateFactory.getInstance("X.509")
                .generateCertificate(certDer.inputStream())
        }

        private val OID_SHA512_WITH_RSA = intArrayOf(1, 2, 840, 113549, 1, 1, 13)
        private val OID_CN = intArrayOf(2, 5, 4, 3)

        private fun buildTbs(kp: KeyPair, notBefore: Date, notAfter: Date, serial: Long): ByteArray {
            val name = derSeq(derSet(derSeq(derOid(OID_CN), derUtf8("Omnidevient"))))
            val validity = derSeq(derUtc(notBefore), derUtc(notAfter))
            val ski = sha1(kp.public.encodedSubjectKeyBits())
            val extensions = derExplicit(3, derSeq(
                derSeq(
                    derOid(intArrayOf(2, 5, 29, 14)),
                    derOctetString(derOctetString(ski))
                )
            ))
            return derSeq(
                derExplicit(0, derInt(2)),
                derInt(serial),
                derSeq(derOid(OID_SHA512_WITH_RSA), derNull()),
                name,
                validity,
                name,
                kp.public.encoded,
                extensions
            )
        }

        /** The subjectPublicKey BIT STRING contents of an SPKI encoding (for the SKI hash). */
        private fun java.security.PublicKey.encodedSubjectKeyBits(): ByteArray {
            // SPKI ::= SEQUENCE { algId, BIT STRING } — walk the outer
            // SEQUENCE's two elements with a minimal DER reader.
            val der = encoded
            var pos = 0
            fun readLen(): Int {
                var len = der[pos++].toInt() and 0xff
                if (len and 0x80 != 0) {
                    val n = len and 0x7f
                    len = 0
                    repeat(n) { len = (len shl 8) or (der[pos++].toInt() and 0xff) }
                }
                return len
            }
            pos++ // SEQUENCE tag
            readLen()
            pos++ // algId SEQUENCE tag
            val algLen = readLen()
            pos += algLen
            pos++ // BIT STRING tag
            val bsLen = readLen()
            pos++ // unused-bits byte
            return der.copyOfRange(pos, pos + bsLen - 1)
        }

        private fun sha1(data: ByteArray): ByteArray =
            MessageDigest.getInstance("SHA-1").digest(data)

        // ---- minimal DER writer ----
        private fun derLen(len: Int): ByteArray = when {
            len < 0x80 -> byteArrayOf(len.toByte())
            len < 0x100 -> byteArrayOf(0x81.toByte(), len.toByte())
            len < 0x10000 -> byteArrayOf(0x82.toByte(), (len shr 8).toByte(), len.toByte())
            else -> byteArrayOf(0x83.toByte(), (len shr 16).toByte(), (len shr 8).toByte(), len.toByte())
        }

        private fun tlv(tag: Int, content: ByteArray): ByteArray =
            byteArrayOf(tag.toByte()) + derLen(content.size) + content

        private fun concat(vararg parts: ByteArray): ByteArray {
            var out = ByteArray(0)
            for (p in parts) out += p
            return out
        }

        private fun derSeq(vararg parts: ByteArray): ByteArray = tlv(0x30, concat(*parts))
        private fun derSet(vararg parts: ByteArray): ByteArray = tlv(0x31, concat(*parts))
        private fun derNull(): ByteArray = byteArrayOf(0x05, 0x00)
        private fun derUtf8(s: String): ByteArray = tlv(0x0c, s.toByteArray(Charsets.UTF_8))
        private fun derOctetString(b: ByteArray): ByteArray = tlv(0x04, b)
        private fun derBitString(b: ByteArray): ByteArray = tlv(0x03, byteArrayOf(0) + b)
        private fun derExplicit(n: Int, content: ByteArray): ByteArray = tlv(0xa0 + n, content)

        private fun derInt(value: Long): ByteArray {
            var v = value
            val bytes = mutableListOf<Byte>()
            if (v == 0L) bytes.add(0)
            while (v > 0) {
                bytes.add(0, (v and 0xff).toByte())
                v = v shr 8
            }
            var content = bytes.toByteArray()
            if (content[0].toInt() and 0x80 != 0) content = byteArrayOf(0) + content
            return tlv(0x02, content)
        }

        private fun derOid(arcs: IntArray): ByteArray {
            val out = mutableListOf<Byte>()
            out.add((arcs[0] * 40 + arcs[1]).toByte())
            for (i in 2 until arcs.size) {
                var v = arcs[i]
                val stack = mutableListOf<Byte>()
                stack.add((v and 0x7f).toByte())
                v = v shr 7
                while (v > 0) {
                    stack.add(0, ((v and 0x7f) or 0x80).toByte())
                    v = v shr 7
                }
                out.addAll(stack)
            }
            return tlv(0x06, out.toByteArray())
        }

        private fun derUtc(date: Date): ByteArray {
            val fmt = java.text.SimpleDateFormat("yyMMddHHmmss'Z'", java.util.Locale.US)
            fmt.timeZone = java.util.TimeZone.getTimeZone("UTC")
            return tlv(0x17, fmt.format(date).toByteArray(Charsets.US_ASCII))
        }

        private fun fingerprint(cert: Certificate): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(cert.encoded)
            return digest.joinToString("") { "%02x".format(it) }.substring(0, 32)
        }
    }
}

/**
 * E2's self-start leg (lane-e2 take): after a reboot, Omnidevient
 * reconnects to its OWN device's adbd over loopback (mDNS-discovered
 * TLS endpoint) and issues its own broker starter command — the
 * broker wakes itself, no PC, no other app.
 *
 * The one act this leg cannot do for itself is the FIRST pairing:
 * Android requires the pairing code from the phone's Wireless
 * Debugging screen — a platform consent moment, his tap, by design.
 * Until he pairs once, this leg's honest state is NOT_PAIRED, and
 * the broker starts through the standing shell route instead.
 */
object SelfStart {

    private const val TAG = "Omnidevient/SelfStart"

    @Volatile var lastState: String = "never probed"
        private set

    /**
     * Issue the broker starter through an established ADB connection.
     * Reachable only after pairing; recorded here so the leg is whole
     * the day the pairing lands.
     */
    fun issueStarter(manager: AbsAdbConnectionManager, apkPath: String): Boolean {
        if (!manager.isConnected) return false
        return try {
            val stream = manager.openStream(
                "shell:CLASSPATH=$apkPath nohup app_process /system/bin " +
                    "com.zachery.omnidevient.broker.BrokerServer >/dev/null 2>&1 &"
            )
            stream.close()
            true
        } catch (e: Exception) {
            Log.w(TAG, "starter issue failed", e)
            false
        }
    }

    /** Pair with a code he reads off the phone (his consent act). Kept for the face to call later. */
    fun pair(context: Context, port: Int, code: String): Boolean {
        return try {
            val (manager, _, _) = OmniAdbManager.loadOrCreate(context)
            manager.pair(port, code)
        } catch (e: Exception) {
            Log.w(TAG, "pairing failed", e)
            false
        }
    }

    /**
     * The self-start probe, run headless: ensure the identity exists,
     * discover the TLS connect endpoint by mDNS (bounded), and try to
     * connect. Writes probe/e2-selfstart.json with the TRUE state —
     * including NOT_PAIRED / NO_ENDPOINT when those are the facts.
     */
    fun runProbe(context: Context): String {
        val appCtx = context.applicationContext
        val (manager, generated, fingerprint) = OmniAdbManager.loadOrCreate(appCtx)

        var foundHost: String? = null
        var foundPort = -1
        val latch = CountDownLatch(1)
        val wifi = appCtx.getSystemService(WifiManager::class.java)
        val lock = wifi?.createMulticastLock("omnidevient-mdns")
        lock?.setReferenceCounted(false)
        val mdns = AdbMdns(appCtx, AdbMdns.SERVICE_TYPE_TLS_CONNECT) { host, port ->
            if (host != null && port > 0) {
                foundHost = host.hostAddress
                foundPort = port
                latch.countDown()
            }
        }
        var connectState = "NO_ENDPOINT"
        var connectDetail = "no _adb-tls-connect endpoint discovered in 8s (wireless debugging TLS is off; the standing 5555 adbd is a classic, non-TLS endpoint)"
        try {
            lock?.acquire()
            mdns.start()
            latch.await(8, TimeUnit.SECONDS)
            mdns.stop()
            if (foundPort > 0) {
                connectDetail = "endpoint discovered at $foundHost:$foundPort"
                try {
                    val ok = manager.connect(foundHost!!, foundPort)
                    connectState = if (ok) "CONNECTED" else "CONNECT_REFUSED"
                    if (ok) manager.disconnect()
                } catch (e: AdbPairingRequiredException) {
                    connectState = "NOT_PAIRED"
                    connectDetail += "; adbd does not know this key yet — first pairing (his code entry) is still owed"
                } catch (e: Exception) {
                    connectState = "CONNECT_ERROR"
                    connectDetail += "; ${e.javaClass.simpleName}: ${e.message}"
                }
            }
        } catch (e: Exception) {
            connectState = "PROBE_ERROR"
            connectDetail = "${e.javaClass.simpleName}: ${e.message}"
        } finally {
            try { mdns.stop() } catch (e: Exception) { }
            try { if (lock?.isHeld == true) lock.release() } catch (e: Exception) { }
        }
        lastState = connectState
        val json = "{" +
            "\"organ\":\"E2-selfstart\",\"engine\":\"libadb-android 3.1.1 (Apache-2.0)\"," +
            "\"keyGeneratedThisRun\":$generated,\"certFingerprint\":\"$fingerprint\"," +
            "\"endpointHost\":\"${foundHost ?: ""}\",\"endpointPort\":$foundPort," +
            "\"state\":\"$connectState\",\"detail\":\"${ProbeSink.esc(connectDetail)}\"" +
            "}"
        ProbeSink.write(appCtx, "e2-selfstart", json)
        Log.i(TAG, "self-start probe: $json")
        return json
    }
}
