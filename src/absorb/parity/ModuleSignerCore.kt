package com.zachery.omnidevient.absorb.parity

import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.util.Base64

/**
 * MODULE SIGNER CORE — the missing producer half of the module
 * subsystem (parity row O8, DESIGN-ONLY 2026-12-15: verify/registry
 * existed, no signer tooling, zero modules ever loaded).
 * Mechanism: Magisk/Shevery-class module ZIP = module.prop manifest
 * + entry script (+ optional service.sh / payload), signed so the
 * loader can refuse tampered/unsigned packages. Canonical digest
 * format is byte-compatible with house ModuleCore.canonicalDigest
 * (sorted `name sha256hex` lines, signature entry excluded) so a
 * package signed here verifies there. Fresh house code; no
 * third-party code. Pure JVM: key custody stays with the caller
 * (house keystore on device / keytool on host) — this core never
 * stores a private key.
 */
object ModuleSignerCore {
    const val MANIFEST = "module.prop"
    const val SIGNER_CERT = "signer.cert"
    const val SIGNATURE = "module.sig"
    val KNOWN_SCOPES = setOf("read", "act", "gated")
    private val ID = Regex("""[a-z][a-z0-9_-]{1,63}""")

    data class ModuleSpec(
        val id: String, val name: String, val version: String, val versionCode: Long,
        val author: String, val description: String,
        val entry: String = "action.sh", val scopes: Set<String> = setOf("read"),
        val serviceEntry: String? = null, // service.sh-class boot autostart
    )

    fun validateSpec(spec: ModuleSpec): List<String> {
        val errs = mutableListOf<String>()
        if (!ID.matches(spec.id)) errs += "id '${spec.id}' invalid (lowercase, 2-64)"
        if (spec.versionCode < 0) errs += "versionCode negative"
        if (spec.scopes.isEmpty()) errs += "no scopes declared"
        val unknown = spec.scopes - KNOWN_SCOPES
        if (unknown.isNotEmpty()) errs += "unknown scopes: ${unknown.joinToString()}"
        for (p in listOfNotNull(spec.entry, spec.serviceEntry))
            if (!safeEntryPath(p)) errs += "entry path '$p' escapes package"
        if (spec.name.isBlank()) errs += "name blank"
        return errs
    }
    /** Zip-slip guard: relative, no .., no backslash, no drive/absolute. */
    fun safeEntryPath(path: String): Boolean =
        path.isNotBlank() && !path.startsWith("/") && !path.contains('\\') &&
            path.split('/').none { it == ".." || it.isEmpty() } && !path.contains(':')

    fun renderManifest(spec: ModuleSpec): String = buildString {
        appendLine("# Omni module — signed package; do not edit after signing")
        appendLine("id=${spec.id}"); appendLine("name=${spec.name}")
        appendLine("version=${spec.version}"); appendLine("versionCode=${spec.versionCode}")
        appendLine("author=${spec.author}"); appendLine("description=${spec.description}")
        appendLine("entry=${spec.entry}")
        spec.serviceEntry?.let { appendLine("service=$it") }
        appendLine("scopes=${spec.scopes.sorted().joinToString(",")}")
    }

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** Byte-compatible with ModuleCore.canonicalDigest. */
    fun canonicalDigest(entries: Map<String, ByteArray>): ByteArray =
        entries.keys.filter { it != SIGNATURE }.sorted()
            .joinToString("\n") { name -> "$name ${sha256Hex(entries.getValue(name))}" }
            .toByteArray(Charsets.UTF_8)

    sealed class SignResult {
        data class Ok(val entries: Map<String, ByteArray>, val signerFingerprint: String) : SignResult()
        data class Refused(val reasons: List<String>) : SignResult()
    }

    /**
     * Assemble + sign a package. [payload] = entry scripts and any
     * extra files (name -> bytes). Refuses: bad spec, payload
     * missing the entry/service script, reserved names in payload,
     * unsafe paths, empty scripts.
     */
    fun signPackage(
        spec: ModuleSpec, payload: Map<String, ByteArray>,
        signerCertDer: ByteArray, privateKey: PrivateKey,
    ): SignResult {
        val errs = validateSpec(spec).toMutableList()
        for (name in payload.keys) {
            if (!safeEntryPath(name)) errs += "payload path '$name' unsafe"
            if (name in setOf(MANIFEST, SIGNER_CERT, SIGNATURE)) errs += "payload may not supply reserved '$name'"
        }
        if (spec.entry !in payload) errs += "entry script '${spec.entry}' missing from payload"
        spec.serviceEntry?.let { if (it !in payload) errs += "service script '$it' missing from payload" }
        payload.forEach { (n, b) -> if (b.isEmpty()) errs += "payload '$n' is empty" }
        if (signerCertDer.isEmpty()) errs += "signer cert empty"
        if (errs.isNotEmpty()) return SignResult.Refused(errs)

        val entries = LinkedHashMap<String, ByteArray>()
        entries[MANIFEST] = renderManifest(spec).toByteArray(Charsets.UTF_8)
        entries.putAll(payload)
        entries[SIGNER_CERT] = signerCertDer
        val sig = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey); update(canonicalDigest(entries))
        }.sign()
        entries[SIGNATURE] = Base64.getEncoder().encode(sig)
        return SignResult.Ok(entries, sha256Hex(signerCertDer))
    }

    /** Independent verify (mirror of loader verdict, for signer self-check). */
    fun verifySigned(entries: Map<String, ByteArray>, publicKey: PublicKey): Boolean {
        val sigB64 = entries[SIGNATURE] ?: return false
        val sig = try { Base64.getDecoder().decode(String(sigB64, Charsets.UTF_8).trim()) }
                  catch (e: Exception) { return false }
        return try {
            Signature.getInstance("SHA256withRSA").apply {
                initVerify(publicKey); update(canonicalDigest(entries))
            }.verify(sig)
        } catch (e: Exception) { false }
    }

    // ---- extraction / execution plan (MODDIR semantics) ----
    data class ExtractPlan(val moduleDir: String, val files: List<String>, val env: Map<String, String>)
    /**
     * Where a verified package lands and the environment its entry
     * runs with. Refuses (null) on any unsafe entry name — extraction
     * must never write outside moduleDir.
     */
    fun extractPlan(baseDir: String, spec: ModuleSpec, entries: Map<String, ByteArray>): ExtractPlan? {
        if (entries.keys.any { !safeEntryPath(it) }) return null
        val dir = baseDir.trimEnd('/') + "/" + spec.id
        return ExtractPlan(
            moduleDir = dir,
            files = entries.keys.sorted().map { "$dir/$it" },
            env = mapOf(
                "MODDIR" to dir, "MODID" to spec.id,
                "MODVERSION" to spec.version, "MODVERSIONCODE" to spec.versionCode.toString(),
            ),
        )
    }

    enum class ServiceDecision { START, SKIP_DISABLED, SKIP_NO_SERVICE, SKIP_UNVERIFIED, SKIP_ALREADY_RUNNING }
    /** service.sh autostart decision on boot/attach. */
    fun serviceDecision(enabled: Boolean, verified: Boolean, hasService: Boolean, alreadyRunning: Boolean): ServiceDecision = when {
        !verified -> ServiceDecision.SKIP_UNVERIFIED
        !enabled -> ServiceDecision.SKIP_DISABLED
        !hasService -> ServiceDecision.SKIP_NO_SERVICE
        alreadyRunning -> ServiceDecision.SKIP_ALREADY_RUNNING
        else -> ServiceDecision.START
    }

    /** First house module spec: proves the pipeline end-to-end. */
    fun firstHouseModule(): Pair<ModuleSpec, Map<String, ByteArray>> {
        val spec = ModuleSpec(
            id = "house-hello", name = "House Hello", version = "1.0.0", versionCode = 1,
            author = "Omni house", description = "Pipeline proof module: prints identity + MODDIR",
            entry = "action.sh", scopes = setOf("read"), serviceEntry = "service.sh",
        )
        val payload = mapOf(
            "action.sh" to "#!/system/bin/sh\necho \"house-hello \$MODVERSION dir=\$MODDIR\"\n".toByteArray(),
            "service.sh" to "#!/system/bin/sh\necho \"house-hello service up\" >> \"\$MODDIR/service.log\"\n".toByteArray(),
        )
        return spec to payload
    }
}
