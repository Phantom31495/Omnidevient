package com.zachery.omnidevient.modules

import java.io.ByteArrayInputStream
import java.security.MessageDigest
import java.security.PublicKey
import java.security.Signature
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.Base64

/**
 * MODULE CORE — the pure heart of the module subsystem (v2.10.0).
 * No Android imports: manifest parsing, signature verification,
 * allowlist authorization, and the lifecycle registry are all
 * headless-testable (tests/ModuleCoreTest.kt), same law as
 * crown/Lending.kt.
 *
 * Mechanism lesson (Shevery's ADB modules, studied 2026-12-15 —
 * mechanism only, no GPL code): a module is a ZIP carrying a
 * `module.prop` manifest and an entry script, run at shell rung.
 * House hardening on top: **signature-checked modules only**.
 * A module ZIP must carry `signer.cert` (X.509 DER) and
 * `module.sig` (base64 SHA256withRSA over the canonical digest of
 * every other entry). The cert fingerprint must be on the
 * allowlist — whose default member is Omni's own signing cert
 * (the house key), read live by the Android shell. Default-deny:
 * an unsigned, tampered, or unlisted-signer module never loads,
 * and the refusal says which check failed.
 *
 * No foreign code is loaded into Omni's process. Entry scripts run
 * through the shell lane (Shizuku bridge / broker) under the
 * module's declared scopes; a `gated` scope needs Zachary's
 * single-use approval per run, same gate as the bridge.
 */
object ModuleCore {

    const val MANIFEST_NAME = "module.prop"
    const val SIGNER_CERT_NAME = "signer.cert"
    const val SIGNATURE_NAME = "module.sig"

    /** Scopes a module may declare; they map onto the bridge tiers. */
    val KNOWN_SCOPES = setOf("read", "act", "gated")

    data class Manifest(
        val id: String,
        val name: String,
        val version: String,
        val versionCode: Long,
        val author: String,
        val description: String,
        val entry: String,
        val scopes: Set<String>
    )

    sealed class ParseResult {
        data class Ok(val manifest: Manifest) : ParseResult()
        data class Bad(val reason: String) : ParseResult()
    }

    private val ID_PATTERN = Regex("""[a-z][a-z0-9_-]{1,63}""")

    /** Parse `module.prop` (key=value lines, `#` comments). Strict: unknown scopes refuse. */
    fun parseManifest(text: String): ParseResult {
        val props = LinkedHashMap<String, String>()
        for (raw in text.lines()) {
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) continue
            val eq = line.indexOf('=')
            if (eq <= 0) return ParseResult.Bad("manifest line is not key=value: '${line.take(60)}'")
            props[line.substring(0, eq).trim().lowercase()] = line.substring(eq + 1).trim()
        }
        val id = props["id"]?.lowercase() ?: return ParseResult.Bad("manifest has no id")
        if (!ID_PATTERN.matches(id)) {
            return ParseResult.Bad("module id '$id' is invalid (lowercase letters, digits, - and _, 2-64 chars)")
        }
        val entry = props["entry"] ?: "action.sh"
        if (entry.startsWith("/") || entry.split('/').any { it == ".." } || entry.contains('\\')) {
            return ParseResult.Bad("entry path '$entry' escapes the module package — refused")
        }
        val scopes = (props["scopes"] ?: "read").split(',')
            .map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val unknown = scopes - KNOWN_SCOPES
        if (unknown.isNotEmpty()) return ParseResult.Bad("unknown module scope(s): ${unknown.joinToString()}")
        if (scopes.isEmpty()) return ParseResult.Bad("module declares no scopes")
        val versionCode = props["versioncode"]?.toLongOrNull()
            ?: return ParseResult.Bad("manifest versionCode is missing or not a number")
        if (versionCode < 0) return ParseResult.Bad("manifest versionCode is negative")
        return ParseResult.Ok(
            Manifest(
                id = id,
                name = props["name"]?.ifBlank { id } ?: id,
                version = props["version"] ?: "0",
                versionCode = versionCode,
                author = props["author"] ?: "",
                description = props["description"] ?: "",
                entry = entry,
                scopes = scopes
            )
        )
    }

    // ---- signature verification ----

    fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    fun certFingerprint(certDer: ByteArray): String = sha256Hex(certDer)

    /**
     * Canonical digest input: one `name sha256hex` line per entry
     * except the signature itself, sorted by name. Signing covers
     * the manifest, the entry script, the signer cert, and every
     * payload byte — tampering with any of them breaks verification.
     */
    fun canonicalDigest(entries: Map<String, ByteArray>): ByteArray {
        val lines = entries.keys
            .filter { it != SIGNATURE_NAME }
            .sorted()
            .joinToString("\n") { name -> "$name ${sha256Hex(entries.getValue(name))}" }
        return lines.toByteArray(Charsets.UTF_8)
    }

    sealed class VerifyResult {
        data class Ok(val manifest: Manifest, val signerFingerprint: String) : VerifyResult()
        data class Refused(val reason: String) : VerifyResult()
    }

    /**
     * Full package verdict. [allowlist] holds cert SHA-256
     * fingerprints (lowercase hex). Empty allowlist refuses
     * everything — the Android shell seeds it with the house key.
     */
    fun verifyPackage(entries: Map<String, ByteArray>, allowlist: Set<String>): VerifyResult {
        val manifestBytes = entries[MANIFEST_NAME]
            ?: return VerifyResult.Refused("no $MANIFEST_NAME in the package")
        val parsed = parseManifest(String(manifestBytes, Charsets.UTF_8))
        val manifest = when (parsed) {
            is ParseResult.Ok -> parsed.manifest
            is ParseResult.Bad -> return VerifyResult.Refused(parsed.reason)
        }
        if (entries[manifest.entry] == null) {
            return VerifyResult.Refused("entry '${manifest.entry}' named in the manifest is not in the package")
        }
        val certDer = entries[SIGNER_CERT_NAME]
            ?: return VerifyResult.Refused("unsigned module: no $SIGNER_CERT_NAME — signature-checked modules only")
        val sigB64 = entries[SIGNATURE_NAME]
            ?: return VerifyResult.Refused("unsigned module: no $SIGNATURE_NAME — signature-checked modules only")
        val fingerprint = certFingerprint(certDer)
        if (fingerprint !in allowlist.map { it.lowercase() }.toSet()) {
            return VerifyResult.Refused(
                "signer ${fingerprint.take(16)}… is not on the allowlist (house key or a signer Zachary added) — refused"
            )
        }
        val cert = try {
            CertificateFactory.getInstance("X.509")
                .generateCertificate(ByteArrayInputStream(certDer)) as X509Certificate
        } catch (e: Exception) {
            return VerifyResult.Refused("signer certificate does not parse: ${e.javaClass.simpleName}")
        }
        val signatureBytes = try {
            Base64.getMimeDecoder().decode(String(sigB64, Charsets.UTF_8).trim())
        } catch (e: Exception) {
            return VerifyResult.Refused("module signature is not valid base64")
        }
        val valid = try {
            verifySignature(cert.publicKey, canonicalDigest(entries), signatureBytes)
        } catch (e: Exception) {
            false
        }
        if (!valid) {
            return VerifyResult.Refused(
                "signature does not match the package contents — the module was changed after signing, or signed by another key"
            )
        }
        return VerifyResult.Ok(manifest, fingerprint)
    }

    fun verifySignature(publicKey: PublicKey, data: ByteArray, signatureBytes: ByteArray): Boolean {
        val sig = Signature.getInstance("SHA256withRSA")
        sig.initVerify(publicKey)
        sig.update(data)
        return sig.verify(signatureBytes)
    }

    // ---- lifecycle registry ----

    enum class State { DISCOVERED, VERIFIED, ENABLED, DISABLED, FAILED }

    data class ModuleRecord(
        val manifest: Manifest,
        val signerFingerprint: String,
        val sourcePath: String,
        val builtIn: Boolean = false,
        var state: State = State.VERIFIED,
        var detail: String = ""
    ) {
        val id: String get() = manifest.id
        /** Highest declared scope decides the tier its entry runs under. */
        val topScope: String
            get() = when {
                "gated" in manifest.scopes -> "gated"
                "act" in manifest.scopes -> "act"
                else -> "read"
            }
    }

    sealed class RegisterResult {
        data class Registered(val record: ModuleRecord, val replaced: Boolean) : RegisterResult()
        data class Refused(val reason: String) : RegisterResult()
    }

    /**
     * In-memory registry with the replacement law: a same-id module
     * replaces the incumbent only from the **same signer** at a
     * higher versionCode. A different signer can never silently
     * take over an id; a downgrade never replaces.
     */
    class Registry {
        private val byId = LinkedHashMap<String, ModuleRecord>()

        @Synchronized
        fun register(record: ModuleRecord): RegisterResult {
            val existing = byId[record.id]
            if (existing != null) {
                if (existing.builtIn && !record.builtIn) {
                    return RegisterResult.Refused("'${record.id}' is a built-in organ; a package cannot shadow it")
                }
                if (existing.signerFingerprint != record.signerFingerprint) {
                    return RegisterResult.Refused(
                        "'${record.id}' is already registered from signer ${existing.signerFingerprint.take(16)}…; " +
                            "a different signer cannot take over the id"
                    )
                }
                if (record.manifest.versionCode <= existing.manifest.versionCode) {
                    return RegisterResult.Refused(
                        "'${record.id}' v${existing.manifest.version} (${existing.manifest.versionCode}) is already " +
                            "registered; v${record.manifest.version} (${record.manifest.versionCode}) is not newer"
                    )
                }
                record.state = existing.state
                byId[record.id] = record
                return RegisterResult.Registered(record, replaced = true)
            }
            byId[record.id] = record
            return RegisterResult.Registered(record, replaced = false)
        }

        @Synchronized
        fun list(): List<ModuleRecord> = byId.values.sortedBy { it.id }

        @Synchronized
        fun get(id: String): ModuleRecord? = byId[id]

        /** Enable = load. Only a verified (or previously disabled) module loads. */
        @Synchronized
        fun enable(id: String): String {
            val r = byId[id] ?: return "no module '$id' is registered"
            if (r.builtIn) return "'${r.manifest.name}' is a built-in organ and is always on"
            return when (r.state) {
                State.VERIFIED, State.DISABLED -> {
                    r.state = State.ENABLED; r.detail = "loaded"
                    "'${r.manifest.name}' is ON (loaded, scopes ${r.manifest.scopes.sorted().joinToString()})"
                }
                State.ENABLED -> "'${r.manifest.name}' is already ON"
                State.DISCOVERED -> "REFUSED: '${r.manifest.name}' has not passed signature verification"
                State.FAILED -> "REFUSED: '${r.manifest.name}' failed verification (${r.detail}) — it cannot load"
            }
        }

        /** Disable = unload. Built-in organs cannot be switched off here. */
        @Synchronized
        fun disable(id: String): String {
            val r = byId[id] ?: return "no module '$id' is registered"
            if (r.builtIn) return "'${r.manifest.name}' is a built-in organ; it does not switch off from the module manager"
            return when (r.state) {
                State.ENABLED -> {
                    r.state = State.DISABLED; r.detail = "unloaded"
                    "'${r.manifest.name}' is OFF (unloaded)"
                }
                State.DISABLED, State.VERIFIED -> "'${r.manifest.name}' is already OFF"
                State.DISCOVERED, State.FAILED -> "'${r.manifest.name}' was never loaded (${r.state})"
            }
        }

        @Synchronized
        fun markFailed(id: String, reason: String) {
            byId[id]?.let { it.state = State.FAILED; it.detail = reason }
        }
    }

    /** Built-in organs shown in the manager so the registry is the one map. */
    fun builtIns(): List<ModuleRecord> = listOf(
        builtIn("broker", "Broker lane", "Omni's own shell-uid broker"),
        builtIn("crown", "Crown lending", "Device Owner lending proxy, empty allowlist by default"),
        builtIn("forge", "The Forge", "Personalization & toolkit editor"),
        builtIn("shizuku-bridge", "Shizuku bridge", "Client organ for the Shizuku-family server"),
        builtIn("modules", "Module manager", "This registry")
    )

    private fun builtIn(id: String, name: String, description: String): ModuleRecord =
        ModuleRecord(
            manifest = Manifest(id, name, "built-in", 0, "house", description, "", setOf("read")),
            signerFingerprint = "house",
            sourcePath = "built-in",
            builtIn = true,
            state = State.ENABLED,
            detail = "built-in organ"
        )
}
