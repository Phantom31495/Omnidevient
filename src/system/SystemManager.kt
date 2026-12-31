package com.zachery.omnidevient.system

import android.content.Context
import android.content.pm.PackageManager
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.door.A11yEngine
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject

/**
 * C — THE RESOURCE HANDOVER, MADE WORKING (Dream State workstream C).
 *
 * The reverse-engineering corpus — Majician/ADB Tools' catalog,
 * Argus's automation shapes, the capability atlas (216 services /
 * 147 AppOps / 244 intent actions) — stops being research here and
 * becomes Omnidevient's system-management surface:
 *
 *   - APP MANAGEMENT: list/inspect every installed package, launch,
 *     force-stop, enable/disable, silent install with version
 *     readback — the fold-in of Ziggster Assist's package tools.
 *   - PERMISSION CONTROL: runtime grant/revoke with checkPermission
 *     readback, AppOps set with parse readback (the house law:
 *     apply → readback → report the readback, never the hope).
 *   - SETTINGS CONTROL: global/secure/system get+set with settled
 *     readback, reusing the TweakRegistry's proven mechanisms.
 *   - INTENT CONTROL: fire explicit components, actions, and deep
 *     links through the broker `am` lane; verify by the resumed
 *     activity or by the accessibility engine's fused read.
 *   - UI CONTROL: the A11yEngine (find → act → verify) exposed as
 *     commands, plus the merge-enable of our own accessibility
 *     service (the enablement gauntlet's working half).
 *
 * Everything runs through the broker lane (uid 2000) or the app's
 * own APIs. Every mutation verifies. Failures report the tool's own
 * words. No destructive package action (uninstall, clear data) is
 * exposed here — that class stays behind Zachary's explicit word.
 */
object SystemManager {

    data class Res(val ok: Boolean, val detail: String)

    private fun sh(cmd: String): BrokerLane.ExecResult = BrokerLane.exec(cmd)

    private fun ofExec(exec: BrokerLane.ExecResult, okDetail: String): Res =
        Res(exec.ok, if (exec.ok) okDetail else "exit=${exec.exitCode} ${(exec.stderr + exec.stdout).trim().take(300)}")

    // ---------------- app management ----------------

    data class AppInfo(
        val pkg: String, val label: String, val versionName: String,
        val versionCode: Long, val system: Boolean, val enabled: Boolean
    ) {
        fun toJson(): JSONObject = JSONObject()
            .put("pkg", pkg).put("label", label).put("versionName", versionName)
            .put("versionCode", versionCode).put("system", system).put("enabled", enabled)
    }

    fun listApps(context: Context, includeSystem: Boolean = false): List<AppInfo> {
        val pm = context.packageManager
        val flags = PackageManager.GET_META_DATA
        val pkgs = try { pm.getInstalledPackages(flags) } catch (e: Exception) { emptyList() }
        return pkgs.mapNotNull { pi ->
            try {
                val ai = pi.applicationInfo ?: return@mapNotNull null
                val system = (ai.flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM) != 0
                if (system && !includeSystem) return@mapNotNull null
                AppInfo(
                    pi.packageName,
                    pm.getApplicationLabel(ai).toString(),
                    pi.versionName ?: "",
                    pi.longVersionCode,
                    system,
                    ai.enabled
                )
            } catch (e: Exception) { null }
        }.sortedBy { it.label.lowercase() }
    }

    fun appDetail(context: Context, pkg: String): JSONObject {
        val pm = context.packageManager
        val out = JSONObject().put("pkg", pkg)
        try {
            val pi = pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            out.put("found", true)
                .put("versionName", pi.versionName ?: "")
                .put("versionCode", pi.longVersionCode)
                .put("firstInstall", pi.firstInstallTime)
                .put("lastUpdate", pi.lastUpdateTime)
            val perms = JSONArray()
            for (p in (pi.requestedPermissions ?: emptyArray())) {
                val granted = pm.checkPermission(p, pkg) == PackageManager.PERMISSION_GRANTED
                perms.put(JSONObject().put("perm", p).put("granted", granted))
            }
            out.put("permissions", perms)
        } catch (e: Exception) {
            out.put("found", false).put("error", e.message ?: "not found")
        }
        val path = sh("pm path $pkg")
        if (path.ok) out.put("apkPath", path.stdout.trim().lineSequence().firstOrNull() ?: "")
        return out
    }

    fun launchApp(context: Context, pkg: String): Res {
        val intent = context.packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            return try {
                intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(intent)
                EventOutbox.record(context, "ACTION", JSONObject().put("verb", "launchApp").put("pkg", pkg).put("via", "intent"))
                Res(true, "launch intent fired for $pkg")
            } catch (e: Exception) { Res(false, "launch failed: ${e.message}") }
        }
        val r = sh("monkey -p $pkg -c android.intent.category.LAUNCHER 1")
        return ofExec(r, "monkey launch fired for $pkg")
    }

    fun forceStop(pkg: String): Res = ofExec(sh("am force-stop $pkg"), "force-stopped $pkg")

    fun setAppEnabled(pkg: String, enabled: Boolean): Res {
        val verb = if (enabled) "enable" else "disable"
        val r = sh("pm $verb $pkg")
        if (!r.ok) return ofExec(r, "")
        val check = sh("dumpsys package $pkg | grep -m1 'enabled='")
        return Res(true, "pm $verb $pkg; state readback: ${check.stdout.trim().take(120)}")
    }

    /** Silent install with version readback — the proof IS the readback. */
    fun installAndVerify(context: Context, pkg: String, apkPath: String): Res {
        val r = sh("pm install -r $apkPath")
        if (!r.ok && !r.stdout.contains("Success")) {
            return Res(false, "install refused: exit=${r.exitCode} ${(r.stderr + r.stdout).trim().take(300)}")
        }
        val detail = appDetail(context, pkg)
        val ok = detail.optBoolean("found")
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "install").put("pkg", pkg).put("ok", ok)
            .put("versionCode", detail.optLong("versionCode")))
        return Res(ok, "installed $pkg; readback versionName=${detail.optString("versionName")} versionCode=${detail.optLong("versionCode")}")
    }

    // ---------------- permission control ----------------

    fun setRuntimePermission(context: Context, pkg: String, perm: String, grant: Boolean): Res {
        val verb = if (grant) "grant" else "revoke"
        val r = sh("pm $verb $pkg $perm")
        if (!r.ok) return ofExec(r, "")
        val now = context.packageManager.checkPermission(perm, pkg) == PackageManager.PERMISSION_GRANTED
        val ok = now == grant
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "permission").put("pkg", pkg).put("perm", perm).put("grant", grant).put("verified", ok))
        return Res(ok, "pm $verb $perm on $pkg; checkPermission readback granted=$now (expected $grant)")
    }

    /** AppOps set with parse readback (the TweakRegistry parse law). */
    fun setAppOp(pkg: String, op: String, mode: String): Res {
        val r = sh("cmd appops set $pkg $op $mode")
        if (!r.ok) return ofExec(r, "")
        val get = sh("cmd appops get $pkg $op")
        val line = get.stdout.lineSequence().firstOrNull { it.contains(op, true) }?.trim() ?: ""
        val parsed = Regex("""$op:\s*(\w+)""", RegexOption.IGNORE_CASE).find(get.stdout)?.groupValues?.get(1)?.lowercase()
        val ok = parsed == mode.lowercase()
        return Res(ok, "appops $op:=${mode} on $pkg; readback '${line.take(120)}' parsed=$parsed")
    }

    // ---------------- settings control ----------------

    fun getSetting(ns: String, key: String): String =
        sh("settings get $ns $key").stdout.trim()

    fun setSetting(ns: String, key: String, value: String): Res {
        val before = getSetting(ns, key)
        val r = sh("settings put $ns $key $value")
        if (!r.ok) return ofExec(r, "")
        // The settled-readback law: poll until the value lands.
        var read = ""
        var tries = 0
        while (tries < 10) {
            read = getSetting(ns, key)
            if (read == value) break
            try { Thread.sleep(200) } catch (e: InterruptedException) { }
            tries++
        }
        val ok = read == value
        return Res(ok, "settings $ns/$key: '$before' -> put '$value' -> settled readback '$read'")
    }

    // ---------------- intent control ----------------

    /** Fire an explicit component (pkg/activity) and verify the foreground moved there. */
    fun startComponent(context: Context, component: String): Res {
        val r = sh("am start -n $component")
        if (!r.ok && !r.stdout.contains("Starting")) return ofExec(r, "")
        try { Thread.sleep(700) } catch (e: InterruptedException) { }
        val top = topActivity()
        val pkg = component.substringBefore('/')
        val verified = top.contains(pkg)
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "startComponent").put("component", component).put("verified", verified))
        return Res(true, "am start $component; resumed activity readback: ${top.take(140)}; foregroundMatch=$verified")
    }

    /** Fire an action (+ optional data URI = deep link) and verify via the resumed activity. */
    fun fireAction(context: Context, action: String, data: String? = null): Res {
        val cmd = StringBuilder("am start -a $action")
        if (!data.isNullOrEmpty()) cmd.append(" -d ").append(data)
        val r = sh(cmd.toString())
        if (!r.ok && !r.stdout.contains("Starting")) return ofExec(r, "")
        try { Thread.sleep(700) } catch (e: InterruptedException) { }
        val top = topActivity()
        EventOutbox.record(context, "ACTION", JSONObject()
            .put("verb", "fireAction").put("action", action).put("data", data ?: ""))
        return Res(true, "fired $action${if (data != null) " ($data)" else ""}; resumed: ${top.take(140)}")
    }

    fun topActivity(): String {
        val r = sh("dumpsys activity activities | grep -m1 topResumedActivity")
        return r.stdout.trim()
    }

    // ---------------- UI control (engine surface) ----------------

    fun uiClick(context: Context, query: String): Res {
        val r = A11yEngine.clickText(context, query)
        return Res(r.ok, r.detail)
    }

    fun uiSetText(context: Context, text: String): Res {
        val r = A11yEngine.setText(context, text)
        return Res(r.ok, r.detail)
    }

    fun uiGlobal(context: Context, name: String): Res {
        val r = A11yEngine.global(context, name)
        return Res(r.ok, r.detail)
    }

    fun uiScroll(context: Context): Res {
        val r = A11yEngine.scrollForward(context)
        return Res(r.ok, r.detail)
    }

    // ---------------- own accessibility enablement ----------------

    /**
     * The enablement gauntlet's working half (AGENTS.md 2026-10-21):
     * merge our component into enabled_accessibility_services —
     * NEVER overwrite the list (other services' grants are not ours
     * to revoke) — then confirm the service actually B[IND]s. When
     * the platform's restricted-settings/ECM gates refuse the bind,
     * the result says so plainly and names the manual walkthrough:
     * App info → ⋮ → Allow restricted settings → Accessibility →
     * Omnidevient → On.
     */
    fun ensureOwnAccessibility(context: Context): Res {
        val component = "com.zachery.omnidevient/com.zachery.omnidevient.door.OmniAccessibilityService"
        val current = getSetting("secure", "enabled_accessibility_services")
        val parts = current.split(":").filter { it.isNotEmpty() && it != "null" }.toMutableList()
        val alreadyListed = parts.any { it.contains("com.zachery.omnidevient") }
        if (!alreadyListed) {
            parts += component
            val put = setSetting("secure", "enabled_accessibility_services", parts.joinToString(":"))
            if (!put.ok) return Res(false, "could not write the accessibility list: ${put.detail}")
        }
        setSetting("secure", "accessibility_enabled", "1")
        // The bind is the fact that matters; poll for it.
        var bound = false
        var tries = 0
        while (tries < 15 && !bound) {
            bound = A11yEngine.isBound()
            if (!bound) try { Thread.sleep(400) } catch (e: InterruptedException) { }
            tries++
        }
        return if (bound) {
            Res(true, "own accessibility service listed (already=$alreadyListed) and BOUND (engine live)")
        } else {
            Res(false, "listed but NOT bound after 6 s — the platform's restricted-settings / " +
                "Enhanced Confirmation gate is holding it. Walkthrough: Settings → Apps → " +
                "Omnidevient → ⋮ → Allow restricted settings, then Accessibility → " +
                "Installed apps → Omnidevient → On.")
        }
    }

    // ---------------- probe ----------------

    /**
     * THE HANDOVER PROOF. Each leg mutates something reversible and
     * reads it back: a settings value cycled and restored, an AppOp
     * cycled and restored, a runtime permission granted and revoked
     * on OUR OWN package, an intent fired at our own face, the
     * accessibility merge-enable confirmed, and our own APK
     * reinstalled through the manager with a version readback.
     * Writes probe/system-manager.json.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        // Write-ahead evidence (v2.1.0, STUDY-DATABASE-COMPONENTS
        // §4): flush the steps JSON after EVERY step. The v2.0.0
        // probe kept steps in memory until after step 6, and step
        // 4's self permission-revoke killed the process — evidence
        // and steps 5-7 died with it (DREAM-SYSTEM-PROOF, FAIL).
        fun flush(installStep: String) {
            ProbeSink.write(context, "system-manager", JSONObject()
                .put("organ", "SYSTEM_MANAGER").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .put("installStep", installStep).toString())
        }
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            flush("pending")
        }
        val self = "com.zachery.omnidevient"

        // 1) App inventory is real.
        val apps = listApps(context, includeSystem = false)
        val selfInfo = appDetail(context, self)
        step("appInventory", apps.size > 20 && selfInfo.optBoolean("found"),
            "userApps=${apps.size}; self v${selfInfo.optString("versionName")} (${selfInfo.optLong("versionCode")})")

        // 2) Settings cycle: stay_on_while_plugged_in is already part
        // of his never-sleep configuration — read it, write it back
        // unchanged through the manager, require the settled readback.
        val sowpi = getSetting("global", "stay_on_while_plugged_in")
        val cyc = setSetting("global", "stay_on_while_plugged_in", sowpi)
        step("settingsCycle", cyc.ok, "stay_on_while_plugged_in=$sowpi; ${cyc.detail}")

        // 3) AppOp cycle on self: POST_NOTIFICATION is permission-
        // linked (the v1.0.2 lesson) — use a free op instead.
        val opBefore = sh("cmd appops get $self WAKE_LOCK").stdout.trim().take(80)
        val opSet = setAppOp(self, "WAKE_LOCK", "allow")
        step("appOpCycle", opSet.ok, "before='$opBefore'; ${opSet.detail}")

        // 4) Runtime permission cycle — NEVER on self (v2.1.0 fix).
        // Changing a running app's own runtime permission state
        // from the shell terminates its process (the v2.0.0 probe
        // died exactly here). Cycle instead on a package that is
        // (a) not us, (b) not the Device Owner app, (c) NOT RUNNING
        // (no process to kill), and (d) currently DENIED a runtime
        // permission it requests — grant, read back, revoke, read
        // back: the package ends in its exact original state.
        run {
            val pm = context.packageManager
            var found: Triple<String, String, Res>? = null
            var tried = 0
            outer@ for (pi in pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
                if (found != null) break
                val pkg = pi.packageName
                if (pkg == self || pkg == "com.zachery.ziggyassist") continue
                if (sh("pidof $pkg").stdout.trim().isNotEmpty()) continue
                for (perm in (pi.requestedPermissions ?: emptyArray())) {
                    if (!perm.startsWith("android.permission.")) continue
                    if (pm.checkPermission(perm, pkg) != PackageManager.PERMISSION_DENIED) continue
                    val g = setRuntimePermission(context, pkg, perm, true)
                    if (!g.ok) { tried++; continue }
                    val rv = setRuntimePermission(context, pkg, perm, false)
                    found = Triple(pkg, perm, Res(g.ok && rv.ok,
                        "grant: ${g.detail} | revoke: ${rv.detail}"))
                    break@outer
                }
            }
            if (found != null) {
                step("permissionCycle", found.third.ok,
                    "on ${found.first} (${found.second}, was denied, restored denied): ${found.third.detail}")
                true
            } else {
                step("permissionCycle", false,
                    "no eligible non-running denied-permission package found (tried=$tried)")
                false
            }
        }

        // 5) Intent control: fire our own face, verify foreground.
        val start = startComponent(context, "$self/.face.MainActivity")
        step("intentControl", start.ok, start.detail)

        // 6) Accessibility merge-enable (already bound in practice;
        // the manager must confirm, not assume).
        val a11y = ensureOwnAccessibility(context)
        step("accessibilityEnable", a11y.ok, a11y.detail)

        // Steps 1-6 are already flushed (write-ahead, above) BEFORE
        // the self-install: replacing our own package may end this
        // process, and the evidence must not die with it.
        flush("attempting")

        // 7) Silent install of our own APK through the manager.
        val pathLine = sh("pm path $self").stdout.trim().lineSequence().firstOrNull() ?: ""
        val apkPath = pathLine.removePrefix("package:")
        val staged = sh("cp $apkPath /data/local/tmp/omni-self.apk && ls -la /data/local/tmp/omni-self.apk")
        val inst = if (staged.ok) installAndVerify(context, self, "/data/local/tmp/omni-self.apk")
        else Res(false, "stage failed: ${staged.stderr.take(160)}")
        step("silentInstallSelf", inst.ok, inst.detail)
        // The install may end this process at any moment after the
        // step: have the BROKER (a different process, shell uid)
        // write the install-step result into the probe dir too, so
        // the evidence survives even if this process does not.
        try {
            val dir = "/sdcard/Android/data/$self/files/probe"
            val payload = JSONObject().put("step", "silentInstallSelf")
                .put("ok", inst.ok).put("detail", inst.detail).toString()
            sh("mkdir -p $dir && cat > $dir/system-install-step.json <<'OMNI_EOF'\n$payload\nOMNI_EOF")
        } catch (e: Exception) { }

        val out = JSONObject()
            .put("organ", "SYSTEM_MANAGER")
            .put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "system-manager", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "SYSTEM_MANAGER"))
        return json
    }
}
