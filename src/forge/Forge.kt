package com.zachery.omnidevient.forge

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import com.zachery.omnidevient.admin.OmniAdminReceiver
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.face.Themes
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.system.ResourceManager
import com.zachery.omnidevient.system.SystemManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * THE FORGE — the personalization & toolkit editor (Zachary's
 * order, 2026-11-30). It replaces the Powers tattoo's read-only
 * registry AS THE FACE LAYER: the tattoo listed powers with their
 * proof states; the Forge is where Zachary personally shapes the
 * being and works the phone — every row edits, applies, or runs
 * something real, shows the rung it needs, and reports the
 * readback, never a bare "done". Rows whose rung Omni does not
 * hold are text with the reason (face law), never buttons.
 *
 * Fork map (STUDY-TOOLKIT-FORK-2026-11-30.md — written before
 * this code): Majician's tweak catalog (CommandRepository.java)
 * becomes the personalization editor over TweakRegistry's proven
 * mechanisms + SystemManager's settled readback, now with CUSTOM
 * values and validation Majician lacks; ShizuTools/ADB Tools
 * (com.legendsayantan.adbtools) contributes the debloater,
 * downgrade installer, force-resizable (UniversalPiP's shell
 * half), and quick shell; Hail contributes freeze (= suspend at
 * shell rung; hide held at rung C/root, per its own lane);
 * App Manager contributes per-app ops + detail; SystemUI Tuner
 * the icon blacklist + immersive + QS-class settings rows;
 * TinyKit the private-DNS + grayscale rows and the debloat
 * safety posture; aShell the quick shell; LogFox the log read;
 * Geto the per-app profile idea (manual apply, below); the
 * Essentials class (screen-off via our own active admin,
 * keep-awake) is implemented natively — Essentials itself is not
 * in the corpus, and "80bee" was not identified in the corpus;
 * both facts are recorded in the study, not papered over.
 *
 * Execution law (unchanged house law): everything runs through
 * the broker lane (uid 2000), SystemManager, or the app's own
 * APIs, with apply → readback → verify. No destructive package
 * action fires without the editor's own two-step confirm — his
 * explicit word at the moment of use.
 */
object Forge {

    private fun sh(cmd: String): BrokerLane.ExecResult = BrokerLane.exec(cmd)

    private fun res(r: SystemManager.Res): String = "${if (r.ok) "OK" else "FAILED"}: ${r.detail}"

    // ---------- personalization: editable settings rows ----------

    data class EditRow(
        val id: String, val label: String, val namespace: String, val key: String,
        val hint: String, val kind: String // "text" | "number" | "decimal" | "bit"
    )

    /** Majician M1, forked as an editor: his catalog rows, our readback law, custom values. */
    val EDIT_ROWS: List<EditRow> = listOf(
        EditRow("device-name", "Device name", "global", "device_name", "a name, e.g. Ziggster", "text"),
        EditRow("bt-name", "Bluetooth name", "secure", "bluetooth_name", "a name", "text"),
        EditRow("hostname", "Network hostname", "global", "net_hostname", "a hostname", "text"),
        EditRow("font-scale", "Font scale", "system", "font_scale", "0.7 – 1.3", "decimal"),
        EditRow("window-anim", "Window animation scale", "global", "window_animation_scale", "0, 0.5, 1, 5…", "decimal"),
        EditRow("transition-anim", "Transition animation scale", "global", "transition_animation_scale", "0, 0.5, 1, 5…", "decimal"),
        EditRow("animator-scale", "Animator duration scale", "global", "animator_duration_scale", "0, 0.5, 1, 5…", "decimal"),
        EditRow("screen-timeout", "Screen-off timeout (milliseconds)", "system", "screen_off_timeout", "e.g. 60000, 600000, 2147483647", "number"),
        EditRow("stay-awake", "Stay awake while charging", "global", "stay_on_while_plugged_in", "0=off, 3=AC+USB, 15=all", "number"),
        EditRow("show-touches", "Show taps on screen", "system", "show_touches", "0 or 1", "bit"),
        EditRow("icon-blacklist", "Status-bar icons to hide", "secure", "icon_blacklist", "comma list, e.g. wifi,bluetooth — empty clears", "text"),
        EditRow("private-dns-mode", "Private DNS mode", "global", "private_dns_mode", "off, opportunistic, hostname", "text"),
        EditRow("private-dns-host", "Private DNS host", "global", "private_dns_specifier", "e.g. dns.google", "text"),
        EditRow("grayscale", "Grayscale display", "secure", "accessibility_display_daltonizer_enabled", "0 or 1", "bit")
    )

    fun readRow(row: EditRow): String = SystemManager.getSetting(row.namespace, row.key)

    /** Validate (the layer Majician lacks), apply, settled-readback — the registry law. */
    fun setRow(row: EditRow, raw: String): String {
        val v = raw.trim()
        val valid = when (row.kind) {
            "number" -> v.toLongOrNull() != null
            "decimal" -> v.toDoubleOrNull() != null
            "bit" -> v == "0" || v == "1"
            else -> v.length <= 96 && !v.contains('\n') && !v.contains(';')
        }
        if (!valid) return "REFUSED: '$v' is not a valid ${row.kind} value for ${row.label} (${row.hint}) — nothing was written"
        if (row.id == "grayscale" && v == "1") {
            // Daltonizer type 0 = grayscale; set it alongside the enable flag.
            SystemManager.setSetting("secure", "accessibility_display_daltonizer", "0")
        }
        return res(SystemManager.setSetting(row.namespace, row.key, v))
    }

    // ---------- Majician spoof & display actions ----------

    fun spoofBatteryLevel(level: String): String {
        val n = level.trim().toIntOrNull()
        if (n == null || n !in 0..100) return "REFUSED: battery level must be 0–100 (Majician never validated this; the Forge does)"
        val r = sh("dumpsys battery set level $n")
        if (!r.ok) return "FAILED: ${(r.stderr + r.stdout).trim().take(200)}"
        val back = Regex("""level:\s*(\d+)""").find(sh("dumpsys battery").stdout)?.groupValues?.get(1) ?: "?"
        return "battery level spoofed to $n; dumpsys readback level=$back (reset restores the real battery)"
    }

    fun spoofBatteryPlugged(ac: Boolean): String {
        val r = sh("dumpsys battery set plugged ${if (ac) "1" else "0"}")
        if (!r.ok) return "FAILED: ${(r.stderr + r.stdout).trim().take(200)}"
        val back = sh("dumpsys battery").stdout
        return "plugged spoof set (${if (ac) "AC" else "unplugged"}); readback: " +
            (Regex("""AC powered:\s*(\w+)""").find(back)?.groupValues?.get(1) ?: "?") + " AC powered"
    }

    fun resetBatterySpoof(): String {
        sh("dumpsys battery unplug")
        val r = sh("dumpsys battery reset")
        val back = sh("dumpsys battery").stdout
        val lvl = Regex("""level:\s*(\d+)""").find(back)?.groupValues?.get(1) ?: "?"
        return "${if (r.ok) "OK" else "FAILED"}: battery spoof reset; real readback level=$lvl"
    }

    fun setWmSize(value: String): String {
        val v = value.trim()
        if (!Regex("""\d{3,5}x\d{3,5}""").matches(v)) return "REFUSED: size must look like 1080x2340"
        val r = sh("wm size $v")
        if (!r.ok) return "FAILED: ${(r.stderr + r.stdout).trim().take(200)}"
        return "display size set; wm readback: ${sh("wm size").stdout.trim().replace("\n", " · ")}"
    }

    fun resetWmSize(): String {
        val r = sh("wm size reset")
        return "${if (r.ok) "OK" else "FAILED"}: size reset; wm readback: ${sh("wm size").stdout.trim().replace("\n", " · ")}"
    }

    fun setWmDensity(value: String): String {
        val n = value.trim().toIntOrNull()
        if (n == null || n !in 120..640) return "REFUSED: density must be 120–640"
        val r = sh("wm density $n")
        if (!r.ok) return "FAILED: ${(r.stderr + r.stdout).trim().take(200)}"
        return "density set; wm readback: ${sh("wm density").stdout.trim().replace("\n", " · ")}"
    }

    fun resetWmDensity(): String {
        val r = sh("wm density reset")
        return "${if (r.ok) "OK" else "FAILED"}: density reset; wm readback: ${sh("wm density").stdout.trim().replace("\n", " · ")}"
    }

    fun setNightMode(mode: String): String {
        val m = when (mode.lowercase()) { "on", "yes" -> "yes"; "off", "no" -> "no"; else -> "auto" }
        val r = sh("cmd uimode night $m")
        val back = sh("cmd uimode night").stdout.trim()
        return "${if (r.ok) "OK" else "FAILED"}: night mode → $m; readback: $back"
    }

    fun setImmersive(value: String): String {
        // SystemUI Tuner / Majician policy_control: "immersive.status=*",
        // "immersive.navigation=*", "immersive.full=*", empty = off.
        val v = when (value.lowercase()) {
            "full" -> "immersive.full=*"
            "status" -> "immersive.status=*"
            "nav" -> "immersive.navigation=*"
            "off", "" -> ""
            else -> return "REFUSED: choose full, status, nav, or off"
        }
        val r = if (v.isEmpty()) sh("settings delete global policy_control")
        else SystemManager.setSetting("global", "policy_control", v)
        return if (r is SystemManager.Res) res(r) else "${if ((r as BrokerLane.ExecResult).ok) "OK" else "FAILED"}: immersive cleared; readback policy_control=${SystemManager.getSetting("global", "policy_control")}"
    }

    fun forceDozeIdle(on: Boolean): String {
        val r = if (on) sh("dumpsys deviceidle force-idle") else sh("dumpsys deviceidle unforce")
        val back = sh("dumpsys deviceidle get deep").stdout.trim()
        return "${if (r.ok) "OK" else "FAILED"}: doze ${if (on) "forced idle" else "unforced"}; readback deep state=$back"
    }

    fun setForceResizable(on: Boolean): String =
        res(SystemManager.setSetting("global", "force_resizable_activities", if (on) "1" else "0"))

    // ---------- per-app toolkit (App Manager / Hail / ShizuTools forks) ----------

    fun appDetailText(context: Context, pkg: String): String {
        val d = SystemManager.appDetail(context, pkg)
        if (!d.optBoolean("found")) return "not found: $pkg (${d.optString("error")})"
        val perms = d.optJSONArray("permissions")
        val granted = (0 until (perms?.length() ?: 0)).count { perms!!.getJSONObject(it).optBoolean("granted") }
        return "$pkg — v${d.optString("versionName")} (${d.optLong("versionCode")})\n" +
            "permissions: $granted granted of ${perms?.length() ?: 0} requested (LibChecker-class detail, native)\n" +
            "apk: ${d.optString("apkPath")}"
    }

    fun debloatList(context: Context): String {
        val sys = SystemManager.listApps(context, includeSystem = true).filter { it.system }
        val sb = StringBuilder("System apps (debloat candidates — TinyKit's posture: act reversibly, restore is one tap): ${sys.size}\n")
        for (a in sys.take(80)) sb.append("${a.label} — ${a.pkg}${if (a.enabled) "" else " [disabled]"}\n")
        if (sys.size > 80) sb.append("… and ${sys.size - 80} more (narrow via the package field)\n")
        return sb.toString().trim()
    }

    fun debloatDisableUser(pkg: String): String {
        val r = sh("pm disable-user --user 0 $pkg")
        if (!r.ok) return "FAILED: ${(r.stderr + r.stdout).trim().take(220)}"
        val check = sh("pm list packages -d --user 0 $pkg").stdout
        val ok = check.contains(pkg)
        return "${if (ok) "OK" else "UNVERIFIED"}: $pkg disabled for user 0; pm list -d readback ${if (ok) "contains it" else "does NOT contain it"}"
    }

    fun debloatUninstallUser(pkg: String): String {
        val r = sh("pm uninstall --user 0 $pkg")
        if (!r.ok && !r.stdout.contains("Success")) return "FAILED: exit=${r.exitCode} ${(r.stderr + r.stdout).trim().take(220)}"
        val still = sh("pm list packages --user 0 $pkg").stdout.contains(pkg)
        return "${if (!still) "OK" else "UNVERIFIED"}: $pkg removed for user 0; pm list readback ${if (!still) "absent (restore brings it back)" else "STILL PRESENT"}"
    }

    fun debloatRestore(pkg: String): String {
        val r = sh("pm install-existing --user 0 $pkg")
        if (!r.ok && !r.stdout.contains("installed")) return "FAILED: exit=${r.exitCode} ${(r.stderr + r.stdout).trim().take(220)}"
        val en = sh("pm enable $pkg")
        val present = sh("pm list packages --user 0 $pkg").stdout.contains(pkg)
        return "${if (present) "OK" else "UNVERIFIED"}: $pkg restored for user 0 (enable exit=${en.exitCode}); pm list readback ${if (present) "present" else "absent"}"
    }

    fun downgradeInstall(context: Context, pkg: String, apkPath: String): String {
        // ShizuTools LookBack fork: install with downgrade allowed, version readback.
        val r = sh("cp $apkPath /data/local/tmp/forge-downgrade.apk")
        if (!r.ok) return "FAILED staging the APK: ${(r.stderr + r.stdout).trim().take(200)}"
        val inst = sh("pm install -r -d /data/local/tmp/forge-downgrade.apk")
        if (!inst.ok && !inst.stdout.contains("Success")) return "FAILED: exit=${inst.exitCode} ${(inst.stderr + inst.stdout).trim().take(240)}"
        val d = SystemManager.appDetail(context, pkg)
        return "installed with -d (downgrade allowed); readback $pkg v${d.optString("versionName")} (${d.optLong("versionCode")})"
    }

    // ---------- shell & logs (aShell / LogFox forks) ----------

    fun quickShell(command: String): String {
        val cmd = command.trim()
        if (cmd.isEmpty()) return "type a shell command first"
        if (cmd.length > 400) return "REFUSED: command too long for the quick shell — the console (five taps on the title) is the full surface"
        val r = sh(cmd)
        val out = (r.stdout + r.stderr).trim().take(900)
        return "exit=${r.exitCode}${if (out.isEmpty()) " (no output)" else "\n$out"}"
    }

    fun logTail(lines: Int = 30): String {
        val r = sh("logcat -d -t $lines")
        if (!r.ok) return "FAILED: ${(r.stderr + r.stdout).trim().take(200)}"
        return r.stdout.trim().take(1500).ifEmpty { "(log empty)" }
    }

    // ---------- Essentials class (native; no corpus code exists to fork) ----------

    /** Screen-off via Omni's OWN active admin (lockNow) — fires only from the face, on his tap. */
    fun screenOff(context: Context): String {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        val admin = ComponentName(context, OmniAdminReceiver::class.java)
        if (dpm?.isAdminActive(admin) != true) return "HELD: Omni's admin is not active, so lockNow is not ours to call"
        dpm.lockNow()
        return "screen locking now (lockNow fired through Omni's active admin)"
    }

    fun screenOffArmed(context: Context): Boolean {
        val dpm = context.getSystemService(DevicePolicyManager::class.java)
        return dpm?.isAdminActive(ComponentName(context, OmniAdminReceiver::class.java)) == true
    }

    // ---------- module manager (v2.10.0; Shevery mechanism, house signature law) ----------

    /**
     * One hands-first row per registered module: a full-width tap
     * target at least 56dp tall, label carrying the honest state.
     * Built-in organs are rows too (the registry is the one map) but
     * their tap explains instead of toggling. Refused packages are
     * text rows with the reason — face law, same as HELD below.
     */
    data class ModuleRow(
        val id: String,
        val label: String,
        val tapLabel: String,
        val minHeightDp: Int,
        val toggleable: Boolean
    )

    fun moduleRows(context: Context): List<ModuleRow> {
        com.zachery.omnidevient.modules.ModuleRuntime.scan(context)
        val rows = mutableListOf<ModuleRow>()
        for (r in com.zachery.omnidevient.modules.ModuleRuntime.registry.list()) {
            val stateWord = when (r.state) {
                com.zachery.omnidevient.modules.ModuleCore.State.ENABLED -> "ON"
                com.zachery.omnidevient.modules.ModuleCore.State.DISABLED -> "OFF"
                com.zachery.omnidevient.modules.ModuleCore.State.VERIFIED -> "OFF (verified, not loaded)"
                com.zachery.omnidevient.modules.ModuleCore.State.DISCOVERED -> "not verified"
                com.zachery.omnidevient.modules.ModuleCore.State.FAILED -> "FAILED — ${r.detail}"
            }
            rows.add(
                ModuleRow(
                    id = r.id,
                    label = "${r.manifest.name} — $stateWord" +
                        if (r.builtIn) " (built-in organ)" else " · v${r.manifest.version} · scope ${r.topScope}",
                    tapLabel = when {
                        r.builtIn -> "${r.manifest.name}: built-in, always on"
                        r.state == com.zachery.omnidevient.modules.ModuleCore.State.ENABLED ->
                            "Turn OFF: ${r.manifest.name}"
                        else -> "Turn ON: ${r.manifest.name}"
                    },
                    minHeightDp = 56,
                    toggleable = !r.builtIn
                )
            )
        }
        for (refusal in com.zachery.omnidevient.modules.ModuleRuntime.refusals) {
            rows.add(
                ModuleRow(
                    id = "refused:${refusal.sourcePath}",
                    label = "Refused package ${refusal.sourcePath.substringAfterLast('/')} — ${refusal.reason}",
                    tapLabel = "Refused — tap for the reason",
                    minHeightDp = 56,
                    toggleable = false
                )
            )
        }
        return rows
    }

    /** Toggle with readback; the returned text is the verdict, never a bare "done". */
    fun toggleModule(context: Context, id: String): String {
        val runtime = com.zachery.omnidevient.modules.ModuleRuntime
        val record = runtime.registry.get(id)
            ?: return "no module '$id' is registered — rescan from the Forge"
        return if (record.state == com.zachery.omnidevient.modules.ModuleCore.State.ENABLED) {
            runtime.disable(context, id)
        } else {
            runtime.enable(context, id)
        }
    }

    fun rescanModules(context: Context): String =
        com.zachery.omnidevient.modules.ModuleRuntime.scan(context)

    // ---------- held rows (text only on the face — the reason IS the row) ----------

    val HELD: List<Pair<String, String>> = listOf(
        "Hide an app (Hail's owner/root verb)" to
            "HELD AT RUNG C / ROOT: hiding needs Device Owner (dpm.setApplicationHidden) or Shizuku running as root — Omni holds neither today; the crown verdict stands as recorded. Freeze (suspend), disable, and disable-for-user above are the shell-rung verbs and they work.",
        "MixedAudio / SoundMaster per-app audio (ShizuTools)" to
            "HELD — NO SHELL MECHANISM: per-app audio focus/output routing lives behind the app's own audio-service hooks; no settings/appops equivalent exists at rung B. A settings-shaped imitation would be a hollow row, and the Forge ships no hollow rows (the parity plan's own rule).",
        "ThemePatcher (ShizuTools)" to
            "HELD — NO TARGET: it patches Oppo/OnePlus/Realme theme stores; none exists on this Samsung. Recorded in the parity plan with the same verdict.",
        "Carrier / city spoof pickers (Majician M2/M3)" to
            "NOT FORKED: the carrier picker writes telephony identity keys, and Majician's city apply was hollow (coordinates never used). The Forge does the real functions only.",
        "Demo mode (SystemUI Tuner)" to
            "NOT FORKED: demo mode falsifies the device's displayed state for retail shelves — the opposite of this app's readback-honesty law.",
        "App backup / restore (DataBackup)" to
            "HELD AT ROOT: real app-data backup needs uid 0 access to other apps' data. Omni's rung tops out at shell; recorded, not faked.",
        "\"80bee\"" to
            "NOT IDENTIFIED in the corpus (apkindex, decompiled trees, manifests, harvest lists all searched — see STUDY-TOOLKIT-FORK-2026-11-30.md §8). Nothing was built for a name we cannot ground; name its package and it folds in under the same map."
    )

    // ---------- the on-device proof ----------

    /**
     * THE FORGE PROOF — runs ON THE DEVICE via probe dispatch.
     * Every step mutates something reversible and reads it back:
     * theme cycle, a custom-value settings cycle (device name),
     * font scale, force-resizable, appop cycle on self, suspend
     * cycle on the sacrificial CTS shim, debloat list, quick
     * shell, log read, night-mode read, and the screen-off
     * PRECONDITION (admin active — lockNow itself is NOT fired
     * by the probe; it would lock his screen mid-proof, and the
     * step records that limit instead of claiming the act).
     * Writes probe/forge.json, write-ahead per step.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun flush() {
            ProbeSink.write(context, "forge", JSONObject()
                .put("organ", "FORGE_EDITOR").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail)); flush()
        }
        val self = "com.zachery.omnidevient"

        // 1) Personalization: theme cycle (editor state, prefs readback).
        run {
            val before = Themes.current(context).name
            Themes.set(context, "Paper")
            val mid = Themes.current(context).name
            Themes.set(context, before)
            val after = Themes.current(context).name
            step("themeCycle", mid == "Paper" && after == before,
                "theme $before -> set Paper -> readback $mid -> restored $after")
        }

        // 2) Custom-value editor cycle: device name (Majician M1 fork).
        run {
            val row = EDIT_ROWS.first { it.id == "device-name" }
            val before = readRow(row)
            val set = SystemManager.setSetting(row.namespace, row.key, "ForgeProbe")
            val mid = readRow(row)
            val back = SystemManager.setSetting(row.namespace, row.key, before)
            val after = readRow(row)
            step("customValueCycle", set.ok && mid == "ForgeProbe" && back.ok && after == before,
                "device_name '$before' -> ForgeProbe (readback '$mid') -> restored '$after'")
        }

        // 3) Font scale cycle (decimal validation path).
        run {
            val row = EDIT_ROWS.first { it.id == "font-scale" }
            val before = readRow(row)
            val set = setRow(row, "0.9")
            val mid = readRow(row)
            SystemManager.setSetting(row.namespace, row.key, before)
            val after = readRow(row)
            step("fontScaleCycle", set.startsWith("OK") && mid == "0.9" && after == before,
                "font_scale $before -> 0.9 (readback $mid) -> restored $after")
        }

        // 4) Validation refuses garbage (Majician's missing layer).
        run {
            val row = EDIT_ROWS.first { it.id == "font-scale" }
            val refused = setRow(row, "banana")
            step("validationRefuses", refused.startsWith("REFUSED"), refused.take(120))
        }

        // 5) Force-resizable cycle (UniversalPiP's shell half).
        run {
            val before = SystemManager.getSetting("global", "force_resizable_activities")
            val on = setForceResizable(true)
            val mid = SystemManager.getSetting("global", "force_resizable_activities")
            if (before == "null" || before.isEmpty()) sh("settings delete global force_resizable_activities")
            else SystemManager.setSetting("global", "force_resizable_activities", before)
            val after = SystemManager.getSetting("global", "force_resizable_activities")
            step("forceResizableCycle", on.startsWith("OK") && mid == "1" && after == before,
                "force_resizable $before -> 1 (readback $mid) -> restored $after")
        }

        // 6) AppOp cycle on self (App Manager fork), parse-readback both ways.
        run {
            fun mode(): String {
                val raw = sh("cmd appops get $self WAKE_LOCK").stdout
                return Regex("""WAKE_LOCK:\s*(\w+)""").find(raw)?.groupValues?.get(1)?.lowercase() ?: "default"
            }
            val before = mode()
            val target = if (before == "allow") "ignore" else "allow"
            val set = SystemManager.setAppOp(self, "WAKE_LOCK", target)
            val mid = mode()
            val restore = SystemManager.setAppOp(self, "WAKE_LOCK", before)
            val after = mode()
            step("appOpCycle", set.ok && mid == target && restore.ok && after == before,
                "WAKE_LOCK $before -> $target (readback $mid) -> restored $after")
        }

        // 7) Freeze cycle (Hail fork) on the sacrificial shim.
        run {
            val shim = "com.android.cts.priv.ctsshim"
            val f = ResourceManager.setSuspendedVerified(shim, true)
            val u = ResourceManager.setSuspendedVerified(shim, false)
            step("freezeCycle", f.ok && u.ok, "suspend: ${f.detail} | unsuspend: ${u.detail}")
        }

        // 8) Debloat list (ShizuTools/TinyKit fork) — the list IS the function.
        run {
            val sys = SystemManager.listApps(context, includeSystem = true).filter { it.system }
            step("debloatList", sys.size > 50, "system apps listed=${sys.size}")
        }

        // 9) Quick shell (aShell fork).
        run {
            val r = sh("echo forge-shell-ok")
            step("quickShell", r.ok && r.stdout.contains("forge-shell-ok"),
                "echo readback: ${r.stdout.trim().take(60)}")
        }

        // 10) Log read (LogFox fork, read-only).
        run {
            val r = sh("logcat -d -t 5")
            step("logRead", r.ok && r.stdout.isNotBlank(), "logcat tail lines read=${r.stdout.lines().size}")
        }

        // 11) Night mode read (Majician/SystemUI Tuner fork, read-only in probe).
        run {
            val back = sh("cmd uimode night").stdout.trim()
            step("nightModeRead", back.contains("Night mode"), "cmd uimode night readback: $back")
        }

        // 12) Screen-off precondition (Essentials class) — armed, NOT fired (stated limit).
        run {
            val armed = screenOffArmed(context)
            step("screenOffArmed", armed,
                "Omni admin active=$armed; lockNow is armed for his tap on the face — the probe does NOT fire it (it would lock his screen mid-proof); this step proves the precondition, not the act")
        }

        val out = JSONObject().put("organ", "FORGE_EDITOR").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "forge", json)
        com.zachery.omnidevient.core.EventOutbox.record(context, "PROBE", JSONObject().put("organ", "FORGE_EDITOR"))
        return json
    }
}
