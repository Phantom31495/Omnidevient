package com.zachery.omnidevient.absorb.removed

/**
 * REVANCED MANAGER mechanism core (app.universal.revanced.manager,
 * REMOVE 2026-12-23). Mechanism: patch bundles applied to a target APK —
 * select app + version, choose patches (defaults, exclusions, options),
 * patcher pipeline (decode -> patch bytecode/resources -> rebuild ->
 * sign with keystore -> install non-root or mount root), saved patch
 * selections per app, suggested version compatibility. Fresh house code,
 * mechanism only. Pure Kotlin, headless-tested. Patcher/signing shell
 * binds to these decisions; no patch content copied.
 */
object RevancedCore {

    data class PatchOption(val key: String, val title: String,
        val defaultValue: String, val choices: List<String> = emptyList())
    data class Patch(val id: String, val name: String, val description: String,
        val defaultOn: Boolean, val compatiblePkgs: Set<String>,
        val compatibleVersions: Set<String> = emptySet(),  // empty = any
        val options: List<PatchOption> = emptyList(),
        val requires: Set<String> = emptySet(),            // dependency patch ids
        val excludes: Set<String> = emptySet())            // mutually exclusive ids

    data class TargetApp(val pkg: String, val versionName: String,
                         val versionCode: Long, val isSystem: Boolean)

    fun patchCompatible(p: Patch, t: TargetApp): Boolean =
        t.pkg in p.compatiblePkgs &&
        (p.compatibleVersions.isEmpty() || t.versionName in p.compatibleVersions)

    /** Suggested version = highest compatible version among patches. */
    fun suggestedVersion(patches: List<Patch>, pkg: String): String? =
        patches.filter { pkg in it.compatiblePkgs }
            .flatMap { it.compatibleVersions }
            .maxWithOrNull { a, b -> compareVersions(a, b) }
    fun compareVersions(a: String, b: String): Int {
        val pa = a.split('.').map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        val pb = b.split('.').map { it.filter { c -> c.isDigit() }.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val d = (pa.getOrElse(i) { 0 }).compareTo(pb.getOrElse(i) { 0 })
            if (d != 0) return d
        }
        return 0
    }

    /** Selection resolution: defaults + user toggles, dependencies pulled
     *  in, exclusions enforced (later selection wins), incompatible dropped
     *  with reasons. Deterministic order = patch list order. */
    data class Resolved(val selected: List<Patch>, val dropped: Map<String, String>)
    fun resolveSelection(patches: List<Patch>, target: TargetApp,
                         userToggles: Map<String, Boolean>): Resolved {
        val byId = patches.associateBy { it.id }
        val wanted = linkedSetOf<String>()
        val dropped = mutableMapOf<String, String>()
        for (p in patches) {
            val on = userToggles[p.id] ?: p.defaultOn
            if (!on) continue
            if (!patchCompatible(p, target)) {
                dropped[p.id] = "incompatible with ${target.pkg} ${target.versionName}"; continue
            }
            wanted.add(p.id)
        }
        // dependencies (transitive)
        var changed = true
        while (changed) {
            changed = false
            for (id in wanted.toList()) for (dep in byId[id]?.requires ?: emptySet()) {
                val dp = byId[dep]
                if (dp == null) { dropped[id] = "missing dependency $dep"; wanted.remove(id); changed = true }
                else if (dep !in wanted && patchCompatible(dp, target)) { wanted.add(dep); changed = true }
                else if (dep !in wanted) { dropped[id] = "dependency $dep incompatible"
                    wanted.remove(id); changed = true }
            }
        }
        // exclusions: first in list order wins
        val finalIds = linkedSetOf<String>()
        for (p in patches) {
            if (p.id !in wanted) continue
            val conflict = finalIds.firstOrNull { fid ->
                fid in p.excludes || p.id in (byId[fid]?.excludes ?: emptySet()) }
            if (conflict != null) dropped[p.id] = "excluded by $conflict" else finalIds.add(p.id)
        }
        return Resolved(patches.filter { it.id in finalIds }, dropped)
    }

    /** Saved selection codec per package: pkg=patch1,patch2;... */
    fun encodeSelections(sel: Map<String, Set<String>>): String =
        sel.entries.sortedBy { it.key }.joinToString(";") { (pkg, ids) ->
            "$pkg=${ids.sorted().joinToString(",")}" }
    fun decodeSelections(s: String): Map<String, Set<String>> =
        s.split(';').mapNotNull { part ->
            val kv = part.split('=', limit = 2); if (kv.size != 2 || kv[0].isBlank()) null
            else kv[0] to kv[1].split(',').filter { it.isNotBlank() }.toSet()
        }.toMap()

    /** Option validation: value must be in choices when choices exist. */
    fun validOptionValue(opt: PatchOption, value: String): Boolean =
        opt.choices.isEmpty() || value in opt.choices

    // ---- Patcher pipeline ---------------------------------------------------------------------
    enum class Stage { SELECT_SOURCE, DECODE, APPLY_PATCHES, REBUILD, SIGN, INSTALL, DONE, FAILED }
    data class Pipeline(val stage: Stage, val appliedPatchIds: List<String> = emptyList(),
                        val error: String? = null)
    fun advance(p: Pipeline, success: Boolean, error: String? = null): Pipeline = when {
        !success -> p.copy(stage = Stage.FAILED, error = error ?: "stage ${p.stage} failed")
        p.stage == Stage.DONE || p.stage == Stage.FAILED -> p
        else -> p.copy(stage = Stage.entries[p.stage.ordinal + 1])
    }
    /** Install mode: root mount keeps original signature path; non-root
     *  needs re-sign + uninstall-conflict warning for system apps. */
    enum class InstallMode { NON_ROOT_RESIGN, ROOT_MOUNT }
    fun installMode(hasRoot: Boolean, target: TargetApp): InstallMode =
        if (hasRoot && target.isSystem) InstallMode.ROOT_MOUNT else InstallMode.NON_ROOT_RESIGN
    fun needsUninstallFirst(mode: InstallMode, signatureMatches: Boolean): Boolean =
        mode == InstallMode.NON_ROOT_RESIGN && !signatureMatches
    /** Output naming: <pkg>-revanced-<version>.apk */
    fun outputName(t: TargetApp): String = "${t.pkg}-revanced-${t.versionName}.apk"
    /** Keystore gate: signing requires keystore present; default keystore
     *  generated once, reused so updates install over prior patched build. */
    fun signingReady(keystoreExists: Boolean, alias: String): Boolean =
        keystoreExists && alias.isNotBlank()

    /** Patch bundle source: local file vs remote; version pinning. */
    data class PatchBundle(val id: String, val version: String, val remote: Boolean)
    fun bundleUpdateAvailable(current: PatchBundle, latestVersion: String): Boolean =
        current.remote && compareVersions(latestVersion, current.version) > 0
}
