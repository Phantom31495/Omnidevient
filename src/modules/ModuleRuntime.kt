package com.zachery.omnidevient.modules

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.shizuku.ShizukuBridge
import com.zachery.omnidevient.shizuku.ShizukuGate
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.zip.ZipFile

/**
 * MODULE RUNTIME — the Android shell around ModuleCore (v2.10.0).
 *
 * Discovery: `*.zip` packages in the app's internal `modules/` dir
 * and its external-files `modules/` dir (where Zachary or the shell
 * harness can drop a signed package). Every package is verified by
 * ModuleCore against the allowlist before it registers; refusals are
 * kept and shown with their reason, never silently skipped.
 *
 * Allowlist: Omni's own signing certificate, read live from the
 * installed package (the house key), plus any fingerprints Zachary
 * adds in `files/modules/allowlist.txt` (one SHA-256 hex per line).
 * Nothing else loads. Enabled state persists in
 * `files/modules/enabled.txt` and is re-applied after each scan —
 * but only to modules that still verify.
 *
 * Entry execution: the module's entry script runs through the
 * Shizuku bridge when it is live, else Omni's own broker lane; the
 * lane used is named in the result (no silent substitution of
 * privilege). A module whose top scope is `gated`, or whose script
 * classifies GATED, needs Zachary's single-use approval per run.
 */
object ModuleRuntime {

    private const val TAG = "Omnidevient/Modules"
    private const val MAX_ENTRY_BYTES = 4 * 1024 * 1024
    private const val MAX_PACKAGE_BYTES = 32L * 1024 * 1024

    val registry = ModuleCore.Registry()

    data class Refusal(val sourcePath: String, val reason: String)

    @Volatile var refusals: List<Refusal> = emptyList()
        private set

    @Volatile private var scanned = false

    private fun modulesDirs(context: Context): List<File> = listOfNotNull(
        File(context.filesDir, "modules"),
        context.getExternalFilesDir(null)?.let { File(it, "modules") }
    )

    /** The house key: Omni's own signing cert fingerprint, read live. */
    fun houseFingerprint(context: Context): String? = try {
        val info = context.packageManager.getPackageInfo(
            context.packageName, PackageManager.GET_SIGNING_CERTIFICATES
        )
        val signers = info.signingInfo?.apkContentsSigners
        signers?.firstOrNull()?.let { ModuleCore.certFingerprint(it.toByteArray()) }
    } catch (e: Exception) {
        Log.w(TAG, "house cert read failed", e); null
    }

    fun allowlist(context: Context): Set<String> {
        val out = mutableSetOf<String>()
        houseFingerprint(context)?.let { out.add(it) }
        val extra = File(context.filesDir, "modules/allowlist.txt")
        if (extra.isFile) {
            extra.readLines().map { it.trim().lowercase() }
                .filter { it.matches(Regex("[0-9a-f]{64}")) }
                .forEach { out.add(it) }
        }
        return out
    }

    private fun readZip(file: File): Map<String, ByteArray>? {
        if (file.length() > MAX_PACKAGE_BYTES) return null
        return try {
            ZipFile(file).use { zip ->
                val entries = LinkedHashMap<String, ByteArray>()
                val enumeration = zip.entries()
                while (enumeration.hasMoreElements()) {
                    val entry = enumeration.nextElement()
                    if (entry.isDirectory) continue
                    if (entry.name.split('/').any { it == ".." }) return null
                    val bytes = zip.getInputStream(entry).use { it.readBytes() }
                    if (bytes.size > MAX_ENTRY_BYTES) return null
                    entries[entry.name] = bytes
                }
                entries
            }
        } catch (e: Exception) {
            Log.w(TAG, "zip read failed for ${file.name}", e); null
        }
    }

    private fun persistedEnabled(context: Context): Set<String> {
        val f = File(context.filesDir, "modules/enabled.txt")
        if (!f.isFile) return emptySet()
        return f.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toSet()
    }

    private fun persistEnabled(context: Context) {
        try {
            val dir = File(context.filesDir, "modules").apply { mkdirs() }
            val enabled = registry.list()
                .filter { !it.builtIn && it.state == ModuleCore.State.ENABLED }
                .map { it.id }
            File(dir, "enabled.txt").writeText(enabled.joinToString("\n"))
        } catch (e: Exception) {
            Log.w(TAG, "enabled-state persist failed", e)
        }
    }

    /**
     * Scan + verify + register. Safe to call repeatedly: same-signer
     * newer packages replace, everything else refuses with a reason.
     * Returns a plain-words summary for the face.
     */
    @Synchronized
    fun scan(context: Context): String {
        if (!scanned) {
            for (builtIn in ModuleCore.builtIns()) registry.register(builtIn)
            scanned = true
        }
        val allow = allowlist(context)
        val foundRefusals = mutableListOf<Refusal>()
        var packages = 0
        var registered = 0
        for (dir in modulesDirs(context)) {
            val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".zip", ignoreCase = true) }
                ?: continue
            for (file in files.sortedBy { it.name }) {
                packages++
                val entries = readZip(file)
                if (entries == null) {
                    foundRefusals.add(Refusal(file.absolutePath, "package unreadable or over the size cap"))
                    continue
                }
                when (val verdict = ModuleCore.verifyPackage(entries, allow)) {
                    is ModuleCore.VerifyResult.Refused ->
                        foundRefusals.add(Refusal(file.absolutePath, verdict.reason))
                    is ModuleCore.VerifyResult.Ok -> {
                        val record = ModuleCore.ModuleRecord(
                            manifest = verdict.manifest,
                            signerFingerprint = verdict.signerFingerprint,
                            sourcePath = file.absolutePath
                        )
                        when (val reg = registry.register(record)) {
                            is ModuleCore.RegisterResult.Registered -> registered++
                            is ModuleCore.RegisterResult.Refused ->
                                foundRefusals.add(Refusal(file.absolutePath, reg.reason))
                        }
                    }
                }
            }
        }
        refusals = foundRefusals
        // Re-apply persisted ON state — only to modules that verified.
        for (id in persistedEnabled(context)) {
            val record = registry.get(id)
            if (record != null && !record.builtIn &&
                record.state == ModuleCore.State.VERIFIED
            ) {
                registry.enable(id)
            }
        }
        val loaded = registry.list().count { !it.builtIn && it.state == ModuleCore.State.ENABLED }
        val total = registry.list().count { !it.builtIn }
        OrganState.modules =
            "On — $total signed module(s) registered, $loaded loaded, ${foundRefusals.size} package(s) refused. " +
                "Only modules signed by the house key (or a signer you added) can load."
        OrganState.changed()
        return "scanned $packages package(s): $registered registered, ${foundRefusals.size} refused; " +
            "$loaded of $total module(s) loaded"
    }

    fun enable(context: Context, id: String): String {
        val result = registry.enable(id)
        persistEnabled(context)
        val back = registry.get(id)?.state
        return "$result (readback state: $back)"
    }

    fun disable(context: Context, id: String): String {
        val result = registry.disable(id)
        persistEnabled(context)
        val back = registry.get(id)?.state
        return "$result (readback state: $back)"
    }

    /**
     * Run an enabled module's entry script once. Gated scope or a
     * GATED-classifying script needs [approvalToken] from
     * ShizukuBridge.approveGated over the exact script text.
     */
    fun runEntry(context: Context, id: String, approvalToken: String? = null): String {
        val record = registry.get(id) ?: return "no module '$id' is registered"
        if (record.builtIn) return "'${record.manifest.name}' is a built-in organ; it has no entry script"
        if (record.state != ModuleCore.State.ENABLED) {
            return "REFUSED: '${record.manifest.name}' is ${record.state}, not loaded — turn it ON first"
        }
        val entries = readZip(File(record.sourcePath))
            ?: return "FAILED: package ${record.sourcePath} no longer readable — nothing ran"
        // Re-verify at run time: a package swapped after scan must not run.
        when (val verdict = ModuleCore.verifyPackage(entries, allowlist(context))) {
            is ModuleCore.VerifyResult.Refused -> {
                registry.markFailed(id, verdict.reason)
                persistEnabled(context)
                return "REFUSED at run time: ${verdict.reason} — module marked FAILED, nothing ran"
            }
            is ModuleCore.VerifyResult.Ok -> Unit
        }
        val script = String(entries.getValue(record.manifest.entry), Charsets.UTF_8)
        val tier = ShizukuGate.classify(script).tier
        val needsGate = record.topScope == "gated" || tier == ShizukuGate.Tier.GATED
        if (ShizukuBridge.isReady()) {
            val token = if (needsGate) approvalToken else null
            if (needsGate && token == null) {
                return "HELD: '${record.manifest.name}' needs Zachary's single-use approval for this run " +
                    "(scope ${record.topScope}, script tier $tier). Nothing ran."
            }
            // The bridge gate binds approval to the exact text. A
            // GATED script consumes it inside rish(); a gated-scope
            // module whose script is not itself GATED consumes the
            // same one-shot token against the script text first.
            if (needsGate && tier != ShizukuGate.Tier.GATED &&
                !ShizukuBridge.consumeGatedApproval(token, script)
            ) {
                return "HELD: approval missing, expired, or bound to different text — nothing ran."
            }
            val r = ShizukuBridge.rish(script, if (tier == ShizukuGate.Tier.GATED) token else null)
            return "via Shizuku bridge: exit=${r.exitCode} ${r.detail}" +
                if (r.stdout.isNotBlank()) "\n${r.stdout.trim().take(600)}" else ""
        }
        if (needsGate) {
            return "HELD: '${record.manifest.name}' needs approval and the Shizuku bridge (the gate's lane) " +
                "is not live, so it cannot run through the broker lane either. Nothing ran."
        }
        val r = BrokerLane.exec(script)
        return "via Omni broker lane (Shizuku bridge not live): exit=${r.exitCode}" +
            if (r.stdout.isNotBlank()) "\n${r.stdout.trim().take(600)}" else "" +
            if (r.stderr.isNotBlank()) "\n${r.stderr.trim().take(300)}" else ""
    }

    // ---- the on-device proof ----

    /**
     * MODULES probe: scan verdicts, registry contents, refusal
     * reasons, and an in-memory lifecycle self-check that touches no
     * package on disk. Zero discovered packages is an honest pass of
     * the scan, stated as zero — not dressed up as modules existing.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
        }

        val summary = scan(context)
        step("scan", true, summary)

        val house = houseFingerprint(context)
        step("houseKeyAllowlisted", house != null && house in allowlist(context),
            if (house != null) "house signer ${house.take(16)}… is the default allowlist member"
            else "could not read Omni's own signing cert — allowlist may be empty and everything refuses")

        val records = registry.list()
        step("registry", records.any { it.builtIn },
            records.joinToString("; ") {
                "${it.id}[${it.state}${if (it.builtIn) ",built-in" else ""},scope=${it.topScope}]"
            })

        step("refusalsHonest", true,
            if (refusals.isEmpty()) "no packages refused"
            else refusals.joinToString("; ") { "${File(it.sourcePath).name}: ${it.reason}" })

        // Lifecycle self-check on a throwaway registry (no disk state).
        val testRegistry = ModuleCore.Registry()
        val fake = ModuleCore.ModuleRecord(
            manifest = ModuleCore.Manifest(
                "probe-selfcheck", "Probe self-check", "0", 1, "house", "", "action.sh", setOf("read")
            ),
            signerFingerprint = "f".repeat(64),
            sourcePath = "in-memory"
        )
        val registered = testRegistry.register(fake) is ModuleCore.RegisterResult.Registered
        val enabled = testRegistry.enable("probe-selfcheck").contains("ON")
        val disabled = testRegistry.disable("probe-selfcheck").contains("OFF")
        val unsigned = ModuleCore.verifyPackage(
            mapOf(
                ModuleCore.MANIFEST_NAME to
                    "id=probe-selfcheck\nversionCode=1\nentry=action.sh\nscopes=read\n".toByteArray(),
                "action.sh" to "echo hi\n".toByteArray()
            ),
            setOf("f".repeat(64))
        )
        val unsignedRefused = unsigned is ModuleCore.VerifyResult.Refused
        step("lifecycleSelfCheck", registered && enabled && disabled && unsignedRefused,
            "register=$registered enable=$enabled disable=$disabled unsignedRefused=$unsignedRefused")

        val noUnverifiedLoaded = records.none {
            !it.builtIn && it.state == ModuleCore.State.ENABLED &&
                it.signerFingerprint !in allowlist(context)
        }
        step("noUnverifiedLoaded", noUnverifiedLoaded,
            "every loaded module's signer is on the allowlist: $noUnverifiedLoaded")

        val allOk = (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") }
        val json = JSONObject().put("organ", "MODULES").put("steps", steps)
            .put("allOk", allOk).toString()
        ProbeSink.write(context, "modules", json)
        return json
    }
}
