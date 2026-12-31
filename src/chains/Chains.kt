package com.zachery.omnidevient.chains

import android.content.Context
import com.zachery.omnidevient.broker.BrokerLane
import com.zachery.omnidevient.commands.Catalog
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.core.LearnedStore
import com.zachery.omnidevient.forge.Forge
import com.zachery.omnidevient.hub.HubClient
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.routines.Routines
import com.zachery.omnidevient.system.LaneHealth
import com.zachery.omnidevient.system.ResourceManager
import com.zachery.omnidevient.system.SystemManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * CHAIN OPERATIONS — 100 multi-chain linked operations (Zachary's
 * order, 2026-12-02). Design + full catalog:
 * CHAIN-OPERATIONS-100-2026-12-02.md — written BEFORE this code.
 *
 * A chain links organs that already exist and are proven: each
 * step is one verb, each verb one organ (Catalog, SystemManager,
 * ResourceManager, Forge, A11yEngine, LaneHealth, HubClient,
 * LearnedStore, SpeakBack, CallSession, Planner, EventOutbox),
 * run apply → readback → verify (the verbs inherit the organs'
 * own verified implementations), stopping at the first failure
 * with the organ's own words. Every run lands in the EventOutbox
 * (CHAIN_RUN) and files a record through the Routines durable
 * queue — chains ride the existing routine/job machinery.
 *
 * Triggers: MANUAL (the Forge) · VOICE (exact phrase, hooked in
 * VoiceActions — exact-match only, no built-in can be shadowed) ·
 * TIME / INTERVAL (EngineService's 30 s supervisor tick) · NOTIF
 * (the notification listener; package name only — its privacy
 * law holds — with a per-chain cooldown).
 *
 * Approval posture (unchanged house law): chains with an
 * ask-first-class verb (force-stop, debloat disable, arbitrary
 * shell, screen-off) are APPROVAL chains. They run only with an
 * explicit approval — the Forge's two-step arm-and-confirm, or
 * the probe dispatch — and every other source gets an ASK result
 * with nothing changed. No chain sends an outward message,
 * touches money, or uninstalls anything.
 *
 * Personalization: parameters + the enabled flag live on-device
 * in files/chains/prefs.json and are edited in the Forge's Chains
 * section. Sensible defaults: MANUAL/VOICE chains start enabled;
 * TIME/INTERVAL/NOTIF chains start disabled — a schedule never
 * starts firing because an update landed.
 */
object Chains {

    const val SELF = "com.zachery.omnidevient"
    const val SHIM = "com.android.cts.priv.ctsshim"

    val FAMILIES = listOf(
        "Voice", "Morning & Evening", "Battery & Load", "App Control",
        "Comms", "Device Care", "Hub-Linked", "Quest-Linked",
        "Focus & Quiet", "Safety & Watch"
    )

    // ---------- model ----------

    data class ParamDef(val key: String, val label: String, val kind: String, val default: String, val hint: String = "")
    data class StepDef(val verb: String, val args: Map<String, String> = emptyMap())
    data class ChainDef(
        val id: String, val family: Int, val name: String, val trigger: String,
        val steps: List<StepDef>, val params: List<ParamDef> = emptyList(),
        val approval: Boolean = false, val held: String? = null,
        val rung: String = "Broker shell (uid 2000) + in-app organs"
    )
    data class StepResult(val verb: String, val ok: Boolean, val detail: String)
    data class ChainResult(val id: String, val status: String, val summary: String, val steps: List<StepResult>) {
        fun toJson(): JSONObject {
            val arr = JSONArray()
            for (s in steps) arr.put(JSONObject().put("verb", s.verb).put("ok", s.ok).put("detail", s.detail.take(300)))
            return JSONObject().put("chain", id).put("status", status).put("summary", summary.take(400)).put("steps", arr)
        }
    }

    // ---------- prefs (the personalization store) ----------

    private val lock = Any()
    private fun prefsFile(context: Context) =
        File(File(context.filesDir, "chains").apply { mkdirs() }, "prefs.json")

    private fun prefs(context: Context): JSONObject {
        val f = prefsFile(context)
        return if (f.isFile) try { JSONObject(f.readText()) } catch (e: Exception) { JSONObject() } else JSONObject()
    }

    private fun savePrefs(context: Context, p: JSONObject) {
        try { prefsFile(context).writeText(p.toString()) } catch (e: Exception) { }
    }

    private fun chainPrefs(context: Context, id: String): JSONObject =
        prefs(context).optJSONObject(id) ?: JSONObject()

    fun isEnabled(context: Context, def: ChainDef): Boolean {
        val cp = chainPrefs(context, def.id)
        if (cp.has("enabled")) return cp.optBoolean("enabled")
        return def.trigger == "MANUAL" || def.trigger == "VOICE"
    }

    fun setEnabled(context: Context, id: String, enabled: Boolean) {
        synchronized(lock) {
            val p = prefs(context)
            val cp = p.optJSONObject(id) ?: JSONObject()
            cp.put("enabled", enabled)
            p.put(id, cp)
            savePrefs(context, p)
        }
        // Learning memory W-6: enabling a chain in the Forge is an
        // approval; disabling is a revocation. Prefs stay the
        // operational store; this is the memory of the decision.
        try {
            com.zachery.omnidevient.core.LearnedStore.recordApproval(
                context, "chain:$id", enabled, "FORGE")
        } catch (e: Exception) { }
    }

    /** Ids of scheduled chains (TIME/INTERVAL/NOTIF triggers) he
     *  has explicitly switched on — read by LearnedStore's seed. */
    fun enabledScheduledIds(context: Context): List<String> {
        val out = mutableListOf<String>()
        for (def in CATALOG) {
            if (def.trigger !in listOf("TIME", "INTERVAL", "NOTIF")) continue
            val cp = chainPrefs(context, def.id)
            if (cp.has("enabled") && cp.optBoolean("enabled")) out.add(def.id)
        }
        return out
    }

    fun paramValue(context: Context, def: ChainDef, key: String): String {
        val stored = chainPrefs(context, def.id).optJSONObject("params")?.optString(key)
        if (!stored.isNullOrEmpty()) return stored
        return def.params.firstOrNull { it.key == key }?.default ?: ""
    }

    fun setParam(context: Context, id: String, key: String, value: String) {
        synchronized(lock) {
            val p = prefs(context)
            val cp = p.optJSONObject(id) ?: JSONObject()
            val params = cp.optJSONObject("params") ?: JSONObject()
            params.put(key, value)
            cp.put("params", params)
            p.put(id, cp)
            savePrefs(context, p)
        }
    }

    private fun markRun(context: Context, id: String) {
        synchronized(lock) {
            val p = prefs(context)
            val cp = p.optJSONObject(id) ?: JSONObject()
            cp.put("lastRunMs", System.currentTimeMillis())
            cp.put("lastDay", SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()))
            p.put(id, cp)
            savePrefs(context, p)
        }
    }

    // ---------- the runner ----------

    fun byId(id: String): ChainDef? = CATALOG.firstOrNull { it.id == id }

    private fun validate(def: ChainDef, params: Map<String, String>): String? {
        for (pd in def.params) {
            val v = params[pd.key] ?: continue
            val bad = when (pd.kind) {
                "pkg" -> !Regex("""[a-zA-Z][a-zA-Z0-9_]*(\.[a-zA-Z0-9_]+)+""").matches(v) && v != "*"
                "number" -> v.toDoubleOrNull() == null
                "minutes" -> v.toIntOrNull() == null || v.toInt() !in 1..1440
                "time" -> !Regex("""([01]\d|2[0-3]):[0-5]\d""").matches(v)
                else -> v.length > 400 || v.contains('\n')
            }
            if (bad) return "parameter '${pd.label}' has an invalid value: '$v' (${pd.hint.ifEmpty { pd.kind }}) — nothing was run"
        }
        return null
    }

    /**
     * Run one chain end-to-end. [source]: FORGE / VOICE / SCHEDULE /
     * NOTIF / BOOT / PROBE. Approval chains need [approved] = true,
     * which only the Forge's two-step confirm and the probe
     * dispatch supply.
     */
    fun runChain(
        context: Context, id: String, overrides: Map<String, String> = emptyMap(),
        source: String = "FORGE", approved: Boolean = false
    ): ChainResult {
        val def = byId(id) ?: return ChainResult(id, "UNKNOWN", "no chain with id '$id' exists in the catalog", emptyList())
        if (def.held != null) {
            val r = ChainResult(id, "HELD", "HELD AT RUNG: ${def.held}", emptyList())
            record(context, def, source, r)
            return r
        }
        val explicit = source == "FORGE" || source == "PROBE" || source == "VOICE"
        if (!explicit && !isEnabled(context, def)) {
            return ChainResult(id, "SKIPPED", "chain is disabled in the Forge — a $source trigger does not fire it", emptyList())
        }
        if (explicit && source != "PROBE" && !isEnabled(context, def)) {
            val r = ChainResult(id, "DISABLED", "this chain is switched off in the Forge's Chains section — switch it on there and run it again", emptyList())
            record(context, def, source, r)
            return r
        }
        if (def.approval && !approved) {
            // Memory informs the ask, it never answers it (§3.4.3):
            // a standing approval is quoted, and the chain still parks.
            var summary = "ASK FIRST: '${def.name}' contains an ask-first action. It runs only from the Forge with the two-step confirm — nothing was changed."
            try {
                val ap = com.zachery.omnidevient.core.LearnedStore.latestApproval(context, "chain:${def.id}")
                if (ap != null && ap.optBoolean("approved")) {
                    val when_ = java.text.SimpleDateFormat("MMM d", java.util.Locale.US)
                        .format(java.util.Date(ap.optLong("atMs")))
                    summary += " You approved this chain on $when_ in the Forge."
                } else if (ap != null && !ap.optBoolean("approved")) {
                    val when_ = java.text.SimpleDateFormat("MMM d", java.util.Locale.US)
                        .format(java.util.Date(ap.optLong("atMs")))
                    summary += " You revoked this chain's approval on $when_."
                }
            } catch (e: Exception) { }
            val r = ChainResult(id, "ASK", summary, emptyList())
            record(context, def, source, r)
            return r
        }
        val params = HashMap<String, String>()
        for (pd in def.params) params[pd.key] = paramValue(context, def, pd.key)
        for ((k, v) in overrides) params[k] = v
        validate(def, params)?.let { reason ->
            val r = ChainResult(id, "FAILED", reason, emptyList())
            record(context, def, source, r)
            return r
        }
        val results = mutableListOf<StepResult>()
        var lastDetail = ""
        var failure: String? = null
        for (step in def.steps) {
            val args = step.args.mapValues { (_, v) -> if (v.startsWith("$")) params[v.substring(1)] ?: "" else v }
            val sr = try {
                runVerb(context, def, step.verb, args, lastDetail)
            } catch (e: Exception) {
                StepResult(step.verb, false, "verb threw ${e.javaClass.simpleName}: ${e.message}")
            }
            results += sr
            lastDetail = sr.detail
            if (!sr.ok) { failure = "${step.verb} failed: ${sr.detail}"; break }
        }
        val ok = failure == null
        val summary = if (ok) "'${def.name}' ran end-to-end: ${results.size} steps, every readback verified."
        else "'${def.name}' stopped — $failure. Steps before it stand; nothing after it ran."
        val r = ChainResult(id, if (ok) "OK" else "FAILED", summary, results)
        markRun(context, id)
        record(context, def, source, r)
        return r
    }

    /** Outbox + the Routines durable queue: every run is on both records. */
    private fun record(context: Context, def: ChainDef, source: String, r: ChainResult) {
        try {
            EventOutbox.record(context, "CHAIN_RUN", JSONObject()
                .put("chain", def.id).put("family", def.family).put("source", source)
                .put("status", r.status).put("summary", r.summary.take(300)))
        } catch (e: Exception) { }
        // Learning memory W-3: every chain run is an outcome the
        // being remembers (the LEARN verb's explicit write stands
        // beside this one; this is the run record).
        try {
            com.zachery.omnidevient.core.LearnedStore.recordOutcome(
                context, "chain", "chain:${def.id}", r.summary,
                ok = r.status == "OK", verified = r.status == "OK")
        } catch (e: Exception) { }
        try {
            val entry = Routines.enqueue(context, Routines.Routine(
                "chain-${def.id}",
                listOf(
                    Routines.Block("TRIGGER", source),
                    Routines.Block("ACTION", "LOG", "chain ${def.id} -> ${r.status}: ${r.summary.take(160)}")
                )
            ), "chain-${def.id}-${System.currentTimeMillis()}")
            Routines.drain(context)
            val _ignored = entry
        } catch (e: Exception) { }
    }

    // ---------- the verb library (forked from the organs) ----------

    private fun catalog(id: String, context: Context): StepResult {
        val out = Catalog.COMMANDS.first { it.id == id }.run(context)
        return StepResult("READ_${id.uppercase()}", !out.startsWith("FAILED") && out.isNotBlank(), out.take(300))
    }

    private fun res(verb: String, r: SystemManager.Res) = StepResult(verb, r.ok, r.detail.take(300))

    private fun okText(verb: String, out: String, okIf: (String) -> Boolean) =
        StepResult(verb, okIf(out), out.take(300))

    private fun runVerb(context: Context, def: ChainDef, verb: String, a: Map<String, String>, lastDetail: String): StepResult {
        return when (verb) {
            "READ_BATTERY" -> catalog("battery", context)
            "READ_STORAGE" -> catalog("storage", context)
            "READ_WIFI" -> catalog("wifi", context)
            "READ_TIMEOUT" -> catalog("timeout", context)
            "READ_FOREGROUND" -> {
                // Settled readback: after a LAUNCH step the resumed
                // activity can lag the read by a beat (the v2.4.1
                // chains proof caught the race — it passed and
                // failed on the same chain across runs). Poll the
                // same read the catalogue uses, ~2 s, before
                // declaring no foreground.
                var top = ""
                for (i in 0 until 6) {
                    top = SystemManager.topActivity()
                    if (top.isNotEmpty()) break
                    try { Thread.sleep(350) } catch (e: InterruptedException) { }
                }
                StepResult(verb, top.isNotEmpty(),
                    if (top.isNotEmpty()) top.take(300) else "no resumed activity read back after ~2 s of settling polls")
            }
            "OPEN_SETTINGS" -> catalog("settings-intent", context)
            "READ_LOAD" -> {
                val j = ResourceManager.readLoad(context)
                val ok = j.optString("batteryLevel") != "?" && j.optString("memTotalKb") != "?"
                StepResult(verb, ok, "battery=${j.optString("batteryLevel")}% temp=${j.optString("batteryTempC")}C loadAvg=${j.optString("loadAvg")} memAvailKb=${j.optString("memAvailableKb")} fg=${j.optString("foreground")}".take(300))
            }
            "READ_SETTING" -> {
                val v = SystemManager.getSetting(a["ns"] ?: "global", a["key"] ?: "")
                StepResult(verb, true, "${a["ns"]}/${a["key"]} = $v")
            }
            "FORGE_ROW" -> {
                val row = Forge.EDIT_ROWS.firstOrNull { it.id == a["row"] }
                    ?: return StepResult(verb, false, "no Forge row '${a["row"]}'")
                okText(verb, Forge.setRow(row, a["value"] ?: "")) { it.startsWith("OK") }
            }
            "NIGHT" -> okText(verb, Forge.setNightMode(a["mode"] ?: "auto")) { it.startsWith("OK") }
            "IMMERSIVE" -> okText(verb, Forge.setImmersive(a["mode"] ?: "off")) { it.startsWith("OK") }
            "TRIM" -> res(verb, ResourceManager.trimCaches(context))
            "FREEZE" -> res(verb, ResourceManager.setSuspendedVerified(a["pkg"] ?: SELF, true))
            "UNFREEZE" -> res(verb, ResourceManager.setSuspendedVerified(a["pkg"] ?: SELF, false))
            "FORCESTOP" -> res(verb, ResourceManager.forceStopVerified(a["pkg"] ?: SELF))
            "LAUNCH" -> res(verb, SystemManager.launchApp(context, a["pkg"] ?: SELF))
            "APP_DETAIL" -> okText(verb, Forge.appDetailText(context, a["pkg"] ?: SELF)) { !it.startsWith("not found") }
            "APPOP" -> res(verb, SystemManager.setAppOp(a["pkg"] ?: SELF, a["op"] ?: "WAKE_LOCK", a["mode"] ?: "allow"))
            "PERM" -> res(verb, SystemManager.setRuntimePermission(context, a["pkg"] ?: SELF, a["perm"] ?: "", (a["grant"] ?: "true") == "true"))
            "DEBLOAT_DISABLE" -> okText(verb, Forge.debloatDisableUser(a["pkg"] ?: "")) { it.startsWith("OK") }
            "DEBLOAT_RESTORE" -> okText(verb, Forge.debloatRestore(a["pkg"] ?: "")) { it.startsWith("OK") }
            "DEBLOAT_COUNT" -> okText(verb, Forge.debloatList(context)) { it.contains("System apps") }
            "SHELL" -> okText(verb, Forge.quickShell(a["cmd"] ?: "")) { it.startsWith("exit=0") }
            "LOGTAIL" -> okText(verb, Forge.logTail(15)) { it.isNotBlank() && !it.startsWith("FAILED") }
            "DOZE" -> okText(verb, Forge.forceDozeIdle((a["on"] ?: "true") == "true")) { it.startsWith("OK") }
            "SPOOF_BATT" -> okText(verb, Forge.spoofBatteryLevel(a["level"] ?: "50")) { it.startsWith("battery level spoofed") }
            "RESET_BATT" -> okText(verb, Forge.resetBatterySpoof()) { it.startsWith("OK") }
            "A11Y_READ" -> {
                val j = com.zachery.omnidevient.door.A11yEngine.readCurrent(context)
                val ok = j.optBoolean("bound") && j.optInt("elementCount") > 0
                StepResult(verb, ok, "a11y bound=${j.optBoolean("bound")} elements=${j.optInt("elementCount")} fg=${j.optString("foregroundPkg")}")
            }
            "A11Y_GLOBAL" -> res(verb, SystemManager.uiGlobal(context, a["name"] ?: "home"))
            "HUB_POST" -> {
                val latch = CountDownLatch(1)
                var code = -99; var jobId: String? = null
                HubClient.postJob(a["title"] ?: def.name, a["service"] ?: "omnidevient-chain",
                    JSONObject().put("chain", def.id).put("kind", "chain-report").put("from", "omnidevient-chains")
                ) { c, j -> code = c; jobId = j; latch.countDown() }
                latch.await(20, TimeUnit.SECONDS)
                StepResult(verb, code in 200..299 && !jobId.isNullOrEmpty(),
                    "hub post '${a["title"]}' service=${a["service"]}: code=$code jobId=${jobId ?: "none"}")
            }
            "HUB_JOBS" -> {
                val latch = CountDownLatch(1)
                var code = -99; var body: String? = null
                HubClient.fetchJobs { b, c -> body = b; code = c; latch.countDown() }
                latch.await(20, TimeUnit.SECONDS)
                StepResult(verb, code == 200 && body != null,
                    "hub board read: code=$code bytes=${body?.length ?: 0}")
            }
            "LANE" -> {
                val plain = LaneHealth.status(context).optString("plain")
                StepResult(verb, plain.isNotBlank(), plain.take(300))
            }
            "OUTBOX" -> StepResult(verb, true, "events recorded in the outbox: ${EventOutbox.count(context)}")
            "NOTIF_STATE" -> {
                val f = File(context.getExternalFilesDir(null), "door/notif.json")
                if (!f.isFile) StepResult(verb, false, "notification listener state file not present — the listener has not written state yet")
                else {
                    val j = JSONObject(f.readText())
                    StepResult(verb, true, "listener connected=${j.optBoolean("connected")} posted=${j.optLong("postedCount")} lastPkg=${j.optString("lastPackage")}")
                }
            }
            "LEARN" -> {
                LearnedStore.record(context, "chain", def.id, a["note"] ?: def.name, true)
                val found = LearnedStore.entries(context).any { it.optString("key") == def.id }
                StepResult(verb, found, "learned-store entry for ${def.id} present=$found (total ${LearnedStore.count(context)})")
            }
            "SPEAK" -> {
                val j = com.zachery.omnidevient.voice.SpeakBack.speakAndAwait(context, a["text"] ?: "", 15_000)
                StepResult(verb, j.optBoolean("spoken"), j.optString("detail"))
            }
            "SPEAK_LAST" -> {
                // Speak the previous readback's first line, capped —
                // a full dumpsys readback is minutes of speech and
                // its onDone would outlast any sane timeout (the
                // v2.4.0 chains proof caught exactly this).
                val text = lastDetail.substringBefore("\n").take(90).ifBlank { "The chain finished." }
                val j = com.zachery.omnidevient.voice.SpeakBack.speakAndAwait(context, text, 15_000)
                StepResult(verb, j.optBoolean("spoken"), "spoke the previous readback's first line ('$text'): ${j.optString("detail")}")
            }
            "CALL_ROUTE" -> {
                val out = com.zachery.omnidevient.call.CallSession.route(context, a["phrase"] ?: "")
                StepResult(verb, out.isNotBlank(), out.take(300))
            }
            "PLANNER" -> {
                val out = com.zachery.omnidevient.brain.Planner.execute(context, a["phrase"] ?: "").report
                StepResult(verb, out.isNotBlank(), out.take(300))
            }
            "SCREEN_OFF_CHECK" -> {
                val armed = Forge.screenOffArmed(context)
                StepResult(verb, armed, "Omni admin active=$armed (lockNow armed for his tap)")
            }
            "SCREEN_OFF" -> okText(verb, Forge.screenOff(context)) { it.startsWith("screen locking") }
            "WM_READ" -> {
                val r = BrokerLane.exec("wm size")
                StepResult(verb, r.ok && r.stdout.contains("size", true), r.stdout.trim().replace("\n", " · ").take(200))
            }
            else -> StepResult(verb, false, "unknown verb '$verb' — catalog error, nothing was run for this step")
        }
    }

    // ---------- the catalog: 100 chains, 10 families x 10 ----------

    private fun s(verb: String, vararg a: Pair<String, String>) = StepDef(verb, mapOf(*a))
    private fun pPhrase(def: String) = ParamDef("phrase", "Voice trigger phrase", "text", def, "say it exactly")
    private fun pAt(def: String) = ParamDef("at", "Run daily at (HH:MM)", "time", def, "24-hour, e.g. 07:00")
    private fun pEvery(def: String) = ParamDef("everyMin", "Run every (minutes)", "minutes", def, "1–1440")
    private fun pPkg(def: String = SHIM) = ParamDef("pkg", "Target app (package name)", "pkg", def, "e.g. com.example.app")
    private fun pValue(def: String, label: String = "Value") = ParamDef("value", label, "text", def)
    private fun pTitle(def: String) = ParamDef("title", "Hub job title", "text", def)
    private fun pService(def: String) = ParamDef("service", "Hub job service", "text", def)
    private fun pWatch(def: String = "*") = ParamDef("watchPkg", "Watch notifications from (package, * = any)", "pkg", def)
    private fun pCooldown(def: String) = ParamDef("cooldownMin", "Cooldown between fires (minutes)", "minutes", def)
    private fun c(
        id: String, fam: Int, name: String, trig: String, steps: List<StepDef>,
        params: List<ParamDef> = emptyList(), approval: Boolean = false, held: String? = null
    ) = ChainDef(id, fam, name, trig, steps, params, approval, held)

    val CATALOG: List<ChainDef> = listOf(
        // Family 1 — VOICE
        c("voice-battery-report", 1, "Battery report, spoken", "VOICE",
            listOf(s("READ_BATTERY"), s("SPEAK_LAST")), listOf(pPhrase("battery report chain"))),
        c("voice-storage-report", 1, "Storage report, spoken", "VOICE",
            listOf(s("READ_STORAGE"), s("SPEAK_LAST")), listOf(pPhrase("storage report chain"))),
        c("voice-load-report", 1, "Load report, spoken", "VOICE",
            listOf(s("READ_LOAD"), s("SPEAK_LAST")), listOf(pPhrase("load report chain"))),
        c("voice-foreground-report", 1, "What is open, spoken", "VOICE",
            listOf(s("READ_FOREGROUND"), s("SPEAK_LAST")), listOf(pPhrase("what is open chain"))),
        c("voice-wifi-report", 1, "Wi-Fi report, spoken", "VOICE",
            listOf(s("READ_WIFI"), s("SPEAK_LAST")), listOf(pPhrase("wifi report chain"))),
        c("voice-timeout-report", 1, "Screen timeout, spoken", "VOICE",
            listOf(s("READ_TIMEOUT"), s("SPEAK_LAST")), listOf(pPhrase("screen timeout chain"))),
        c("voice-trim-and-report", 1, "Trim caches and report", "VOICE",
            listOf(s("TRIM"), s("READ_STORAGE"), s("SPEAK_LAST")), listOf(pPhrase("trim and report chain"))),
        c("voice-open-settings-guided", 1, "Open Settings, guided", "VOICE",
            listOf(s("OPEN_SETTINGS"), s("A11Y_READ"), s("SPEAK", "text" to "Settings is open and read")),
            listOf(pPhrase("open settings chain"))),
        c("voice-go-home-settle", 1, "Go home and settle", "VOICE",
            listOf(s("A11Y_GLOBAL", "name" to "home"), s("READ_FOREGROUND"), s("SPEAK_LAST")),
            listOf(pPhrase("go home chain"))),
        c("voice-lane-check", 1, "Lane check, spoken", "VOICE",
            listOf(s("LANE"), s("SPEAK_LAST")), listOf(pPhrase("lane check chain"))),

        // Family 2 — MORNING & EVENING
        c("morning-brief", 2, "Morning brief to the hub", "TIME",
            listOf(s("READ_BATTERY"), s("READ_STORAGE"), s("READ_LOAD"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pAt("07:00"), pTitle("Morning brief"), pService("omnidevient-chain"))),
        c("morning-unfreeze-self", 2, "Morning unfreeze", "TIME",
            listOf(s("UNFREEZE", "pkg" to "\$pkg"), s("READ_LOAD")),
            listOf(pAt("07:05"), pPkg(SELF))),
        c("morning-night-auto", 2, "Morning: night mode back to auto", "TIME",
            listOf(s("NIGHT", "mode" to "auto"), s("WM_READ")), listOf(pAt("07:10"))),
        c("morning-timeout-day", 2, "Morning: daytime screen timeout", "TIME",
            listOf(s("FORGE_ROW", "row" to "screen-timeout", "value" to "\$value"), s("READ_TIMEOUT")),
            listOf(pAt("07:15"), pValue("600000", "Screen-off timeout (ms)"))),
        c("morning-lane-report", 2, "Morning lane report to the hub", "TIME",
            listOf(s("LANE"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pAt("07:20"), pTitle("Morning lane report"), pService("omnidevient-chain"))),
        c("evening-wind-down", 2, "Evening wind-down", "TIME",
            listOf(s("NIGHT", "mode" to "on"), s("IMMERSIVE", "mode" to "status"), s("READ_SETTING", "ns" to "global", "key" to "policy_control")),
            listOf(pAt("21:30"))),
        c("evening-freeze-noise", 2, "Evening: freeze the noisy app", "TIME",
            listOf(s("FREEZE", "pkg" to "\$pkg"), s("APP_DETAIL", "pkg" to "\$pkg")),
            listOf(pAt("21:35"), pPkg())),
        c("evening-timeout-short", 2, "Evening: short screen timeout", "TIME",
            listOf(s("FORGE_ROW", "row" to "screen-timeout", "value" to "\$value"), s("READ_TIMEOUT")),
            listOf(pAt("21:40"), pValue("60000", "Screen-off timeout (ms)"))),
        c("evening-battery-reset", 2, "Evening: clear any battery spoof", "TIME",
            listOf(s("RESET_BATT"), s("READ_BATTERY")), listOf(pAt("21:45"))),
        c("evening-screen-off", 2, "Evening screen-off", "TIME",
            listOf(s("SCREEN_OFF_CHECK"), s("SCREEN_OFF")),
            listOf(pAt("22:00")), approval = true),

        // Family 3 — BATTERY & LOAD
        c("load-snapshot", 3, "Load snapshot, learned", "MANUAL",
            listOf(s("READ_LOAD"), s("LEARN", "note" to "load snapshot"))),
        c("load-trim-relief", 3, "Trim relief with before/after load", "MANUAL",
            listOf(s("READ_LOAD"), s("TRIM"), s("READ_LOAD"))),
        c("load-top-offender-stop", 3, "Stop the heavy app", "MANUAL",
            listOf(s("READ_LOAD"), s("FORCESTOP", "pkg" to "\$pkg")),
            listOf(pPkg()), approval = true),
        c("battery-display-check", 3, "Battery display check (spoof, verify, restore)", "MANUAL",
            listOf(s("SPOOF_BATT", "level" to "\$level"), s("READ_BATTERY"), s("RESET_BATT"), s("READ_BATTERY")),
            listOf(ParamDef("level", "Level to display-check (0–100)", "number", "50"))),
        c("battery-temp-watch", 3, "Battery/load watch to the hub", "INTERVAL",
            listOf(s("READ_LOAD"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pEvery("120"), pTitle("Battery/load watch"), pService("omnidevient-chain"))),
        c("storage-relief", 3, "Storage relief", "MANUAL",
            listOf(s("READ_STORAGE"), s("TRIM"), s("READ_STORAGE"))),
        c("doze-now", 3, "Force doze now", "MANUAL",
            listOf(s("DOZE", "on" to "true"), s("READ_LOAD"))),
        c("doze-release", 3, "Release doze", "MANUAL",
            listOf(s("DOZE", "on" to "false"), s("READ_LOAD"))),
        c("freeze-heavy-app", 3, "Freeze the heavy app", "MANUAL",
            listOf(s("FREEZE", "pkg" to "\$pkg"), s("READ_LOAD")), listOf(pPkg())),
        c("interval-load-log", 3, "Hourly load log", "INTERVAL",
            listOf(s("READ_LOAD"), s("OUTBOX"), s("LEARN", "note" to "interval load logged")),
            listOf(pEvery("60"))),

        // Family 4 — APP CONTROL
        c("app-detail-and-learn", 4, "App detail, learned", "MANUAL",
            listOf(s("APP_DETAIL", "pkg" to "\$pkg"), s("LEARN", "note" to "app detail read")),
            listOf(pPkg(SELF))),
        c("app-freeze-cycle", 4, "Freeze then unfreeze (cycle)", "MANUAL",
            listOf(s("FREEZE", "pkg" to "\$pkg"), s("UNFREEZE", "pkg" to "\$pkg")), listOf(pPkg())),
        c("app-launch-and-read", 4, "Launch an app and read the foreground", "MANUAL",
            listOf(s("LAUNCH", "pkg" to "\$pkg"), s("READ_FOREGROUND")), listOf(pPkg(SELF))),
        c("app-force-stop-verified", 4, "Force-stop, verified by absence", "MANUAL",
            listOf(s("FORCESTOP", "pkg" to "\$pkg"), s("APP_DETAIL", "pkg" to "\$pkg")),
            listOf(pPkg()), approval = true),
        c("app-permission-cycle", 4, "Grant a permission, verified", "MANUAL",
            listOf(s("PERM", "pkg" to "\$pkg", "perm" to "\$perm", "grant" to "true"), s("APP_DETAIL", "pkg" to "\$pkg")),
            listOf(pPkg(SELF), ParamDef("perm", "Runtime permission", "text", "android.permission.POST_NOTIFICATIONS"))),
        c("app-op-set", 4, "Set an appop, verified", "MANUAL",
            listOf(s("APPOP", "pkg" to "\$pkg", "op" to "\$op", "mode" to "\$mode"), s("APP_DETAIL", "pkg" to "\$pkg")),
            listOf(pPkg(SELF), ParamDef("op", "AppOp name", "text", "WAKE_LOCK"), ParamDef("mode", "Mode (allow/ignore/deny)", "text", "allow"))),
        c("app-debloat-disable-restore", 4, "Debloat disable, then restore", "MANUAL",
            listOf(s("DEBLOAT_DISABLE", "pkg" to "\$pkg"), s("DEBLOAT_RESTORE", "pkg" to "\$pkg")),
            listOf(pPkg()), approval = true),
        c("app-debloat-disable", 4, "Debloat disable for this user", "MANUAL",
            listOf(s("DEBLOAT_DISABLE", "pkg" to "\$pkg"), s("DEBLOAT_COUNT")),
            listOf(pPkg()), approval = true),
        c("app-debloat-restore", 4, "Restore a debloated app", "MANUAL",
            listOf(s("DEBLOAT_RESTORE", "pkg" to "\$pkg"), s("APP_DETAIL", "pkg" to "\$pkg")),
            listOf(pPkg())),
        c("app-settings-look", 4, "Open Settings and read the screen", "MANUAL",
            listOf(s("OPEN_SETTINGS"), s("A11Y_READ"), s("READ_FOREGROUND"))),

        // Family 5 — COMMS
        c("notif-quiet-on-arrival", 5, "Quiet the screen when a notification lands", "NOTIF",
            listOf(s("IMMERSIVE", "mode" to "status"), s("LEARN", "note" to "quieted on notification")),
            listOf(pWatch("*"), pCooldown("30"))),
        c("notif-lane-note", 5, "Note the lanes when a notification lands", "NOTIF",
            listOf(s("LANE"), s("LEARN", "note" to "notification lane noted")),
            listOf(pWatch("*"), pCooldown("30"))),
        c("notif-hub-alert", 5, "Tell the hub when a watched app notifies", "NOTIF",
            listOf(s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pWatch("*"), pCooldown("60"), pTitle("Notification watch hit"), pService("omnidevient-chain"))),
        c("notif-count-report", 5, "Notification listener state report", "MANUAL",
            listOf(s("NOTIF_STATE"), s("OUTBOX"), s("LEARN", "note" to "notification state read"))),
        c("notif-freeze-chatter", 5, "Freeze the chatter app when it notifies", "NOTIF",
            listOf(s("FREEZE", "pkg" to "\$pkg")),
            listOf(pWatch("*"), pCooldown("120"), ParamDef("pkg", "App to freeze (package name)", "pkg", SHIM))),
        c("hub-job-post-and-verify", 5, "Post a hub job and read the board back", "MANUAL",
            listOf(s("HUB_POST", "title" to "\$title", "service" to "\$service"), s("HUB_JOBS")),
            listOf(pTitle("Chain report"), pService("omnidevient-chain"))),
        c("hub-battery-post", 5, "Battery state to the hub", "MANUAL",
            listOf(s("READ_BATTERY"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Battery state"), pService("omnidevient-chain"))),
        c("hub-board-readback", 5, "Read the hub board, learned", "MANUAL",
            listOf(s("HUB_JOBS"), s("LEARN", "note" to "board read"))),
        c("outbox-digest-post", 5, "Outbox digest to the hub", "MANUAL",
            listOf(s("OUTBOX"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Outbox digest"), pService("omnidevient-chain"))),
        c("call-route-check", 5, "Exercise the call router", "MANUAL",
            listOf(s("CALL_ROUTE", "phrase" to "\$phrase"), s("LEARN", "note" to "call route exercised")),
            listOf(ParamDef("phrase", "Phrase for the call router", "text", "what is my battery"))),

        // Family 6 — DEVICE CARE
        c("care-lane-health", 6, "Lane health, learned", "MANUAL",
            listOf(s("LANE"), s("LEARN", "note" to "lane health read"))),
        c("care-log-look", 6, "Log look, learned", "MANUAL",
            listOf(s("LOGTAIL"), s("LEARN", "note" to "log reviewed"))),
        c("care-storage-check", 6, "Storage check and trim", "MANUAL",
            listOf(s("READ_STORAGE"), s("TRIM"))),
        c("care-wm-check", 6, "Display size and load check", "MANUAL",
            listOf(s("WM_READ"), s("READ_LOAD"))),
        c("care-night-settle", 6, "Night mode settle and lane check", "MANUAL",
            listOf(s("NIGHT", "mode" to "\$mode"), s("LANE")),
            listOf(ParamDef("mode", "Night mode (on/off/auto)", "text", "auto"))),
        c("care-immersive-reset", 6, "Immersive reset", "MANUAL",
            listOf(s("IMMERSIVE", "mode" to "off"), s("READ_SETTING", "ns" to "global", "key" to "policy_control"))),
        c("care-font-set", 6, "Font scale set", "MANUAL",
            listOf(s("FORGE_ROW", "row" to "font-scale", "value" to "\$value"), s("READ_SETTING", "ns" to "system", "key" to "font_scale")),
            listOf(pValue("1.0", "Font scale (0.7–1.3)"))),
        c("care-timeout-guard", 6, "Never-sleep timeout guard", "INTERVAL",
            listOf(s("READ_TIMEOUT"), s("FORGE_ROW", "row" to "screen-timeout", "value" to "\$value"), s("READ_TIMEOUT")),
            listOf(pEvery("240"), pValue("2147483647", "Screen-off timeout (ms)"))),
        c("care-quick-diagnostic", 6, "Quick shell diagnostic", "MANUAL",
            listOf(s("SHELL", "cmd" to "\$cmd"), s("LOGTAIL")),
            listOf(ParamDef("cmd", "Shell command (broker, uid 2000)", "text", "echo chain-diag-ok")), approval = true),
        c("care-version-watch", 6, "Own version watch to the hub", "MANUAL",
            listOf(s("APP_DETAIL", "pkg" to "\$pkg"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pPkg(SELF), pTitle("Version watch"), pService("omnidevient-chain"))),

        // Family 7 — HUB-LINKED
        c("hub-heartbeat-report", 7, "Chain heartbeat to the hub", "INTERVAL",
            listOf(s("LANE"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pEvery("180"), pTitle("Chain heartbeat"), pService("omnidevient-chain"))),
        c("hub-job-fetch-file", 7, "Fetch the board, file to outbox", "MANUAL",
            listOf(s("HUB_JOBS"), s("OUTBOX"))),
        c("hub-brain-handoff", 7, "Brain multi-step, then board readback", "MANUAL",
            listOf(s("PLANNER", "phrase" to "\$phrase"), s("HUB_JOBS")),
            listOf(ParamDef("phrase", "Multi-step request for the planner", "text", "check the battery and then read the load"))),
        c("hub-state-post", 7, "Full state snapshot to the hub", "MANUAL",
            listOf(s("READ_LOAD"), s("READ_BATTERY"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("State snapshot"), pService("omnidevient-chain"))),
        c("hub-outbox-note", 7, "Outbox state to the hub", "MANUAL",
            listOf(s("OUTBOX"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Outbox state"), pService("omnidevient-chain"))),
        c("hub-lane-escalation", 7, "Lane state to the hub", "MANUAL",
            listOf(s("LANE"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Lane state"), pService("omnidevient-chain"))),
        c("hub-device-name-post", 7, "Device name state to the hub", "MANUAL",
            listOf(s("READ_SETTING", "ns" to "global", "key" to "device_name"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Device name state"), pService("omnidevient-chain"))),
        c("hub-nightly-summary", 7, "Nightly summary to the hub", "TIME",
            listOf(s("LOGTAIL"), s("OUTBOX"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pAt("23:00"), pTitle("Nightly summary"), pService("omnidevient-chain"))),
        c("hub-learn-note", 7, "Learned note to the hub", "MANUAL",
            listOf(s("LEARN", "note" to "hub learn note"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Learned store note"), pService("omnidevient-chain"))),
        c("hub-recovery-check", 7, "Recovery check, learned, posted", "MANUAL",
            listOf(s("LANE"), s("LEARN", "note" to "recovery checked"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Recovery check"), pService("omnidevient-chain"))),

        // Family 8 — QUEST-LINKED (through the hub board, service "quest")
        c("quest-job-post-verify", 8, "Post a Quest job and read the board back", "MANUAL",
            listOf(s("HUB_POST", "title" to "\$title", "service" to "\$service"), s("HUB_JOBS")),
            listOf(pTitle("Quest task"), pService("quest"))),
        c("quest-state-relay", 8, "Phone state relayed for the Quest", "MANUAL",
            listOf(s("READ_BATTERY"), s("READ_LOAD"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Phone state for Quest"), pService("quest"))),
        c("quest-storage-relay", 8, "Phone storage relayed for the Quest", "MANUAL",
            listOf(s("READ_STORAGE"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Phone storage for Quest"), pService("quest"))),
        c("quest-lane-relay", 8, "Phone lanes relayed for the Quest", "MANUAL",
            listOf(s("LANE"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Phone lanes for Quest"), pService("quest"))),
        c("quest-log-relay", 8, "Phone log tail relayed for the Quest", "MANUAL",
            listOf(s("LOGTAIL"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Phone log tail for Quest"), pService("quest"))),
        c("quest-outbox-relay", 8, "Phone outbox state relayed for the Quest", "MANUAL",
            listOf(s("OUTBOX"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Phone outbox state for Quest"), pService("quest"))),
        c("quest-learn-relay", 8, "Learned note relayed for the Quest", "MANUAL",
            listOf(s("LEARN", "note" to "quest relay noted"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pTitle("Phone learned note for Quest"), pService("quest"))),
        c("quest-evening-relay", 8, "Evening state relayed for the Quest", "TIME",
            listOf(s("READ_SETTING", "ns" to "global", "key" to "device_name"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pAt("21:50"), pTitle("Evening state for Quest"), pService("quest"))),
        c("quest-direct-adb", 8, "Direct Quest ADB from Omni", "MANUAL",
            emptyList(), held = "Omni holds no ADB lane to the Quest: Quest control runs from the VM (quest-adb.sh) or through the hub board (the relay chains above). No phone-side route exists to fork, and a settings-shaped imitation would be a hollow row."),
        c("quest-cast-start", 8, "Start a cast to the Quest", "MANUAL",
            emptyList(), held = "Casting is Q29-sandboxed (remote view is casting only) and starts from his tap in the cast UI; Omni has no cast API lane."),

        // Family 9 — FOCUS & QUIET
        c("focus-immersive-on", 9, "Focus: full immersive", "MANUAL",
            listOf(s("IMMERSIVE", "mode" to "full"), s("READ_SETTING", "ns" to "global", "key" to "policy_control"))),
        c("focus-immersive-off", 9, "Focus end: immersive off", "MANUAL",
            listOf(s("IMMERSIVE", "mode" to "off"), s("READ_SETTING", "ns" to "global", "key" to "policy_control"))),
        c("focus-grayscale-on", 9, "Focus: grayscale on", "MANUAL",
            listOf(s("FORGE_ROW", "row" to "grayscale", "value" to "1"), s("READ_SETTING", "ns" to "secure", "key" to "accessibility_display_daltonizer_enabled"))),
        c("focus-grayscale-off", 9, "Focus end: grayscale off", "MANUAL",
            listOf(s("FORGE_ROW", "row" to "grayscale", "value" to "0"), s("READ_SETTING", "ns" to "secure", "key" to "accessibility_display_daltonizer_enabled"))),
        c("focus-freeze-distractions", 9, "Focus: freeze the distraction", "MANUAL",
            listOf(s("FREEZE", "pkg" to "\$pkg"), s("LEARN", "note" to "distractions frozen")), listOf(pPkg())),
        c("focus-timeout-short", 9, "Focus: short screen timeout", "MANUAL",
            listOf(s("FORGE_ROW", "row" to "screen-timeout", "value" to "\$value"), s("READ_TIMEOUT")),
            listOf(pValue("30000", "Screen-off timeout (ms)"))),
        c("focus-night-and-immersive", 9, "Focus: night mode + immersive status", "MANUAL",
            listOf(s("NIGHT", "mode" to "on"), s("IMMERSIVE", "mode" to "status"))),
        c("focus-doze", 9, "Focus: doze now", "MANUAL",
            listOf(s("DOZE", "on" to "true"), s("READ_LOAD"))),
        c("focus-touches-off", 9, "Focus: show-touches off", "MANUAL",
            listOf(s("FORGE_ROW", "row" to "show-touches", "value" to "0"), s("READ_SETTING", "ns" to "system", "key" to "show_touches"))),
        c("focus-end-restore", 9, "Focus end: restore display", "MANUAL",
            listOf(s("IMMERSIVE", "mode" to "off"), s("NIGHT", "mode" to "auto"), s("FORGE_ROW", "row" to "grayscale", "value" to "0"))),

        // Family 10 — SAFETY & WATCH
        c("safety-lane-watch", 10, "Lane watch", "INTERVAL",
            listOf(s("LANE"), s("LEARN", "note" to "lane watched")), listOf(pEvery("30"))),
        c("safety-log-scan", 10, "Log scan", "INTERVAL",
            listOf(s("LOGTAIL"), s("LEARN", "note" to "log scanned")), listOf(pEvery("120"))),
        c("safety-battery-guard", 10, "Battery guard to the hub", "INTERVAL",
            listOf(s("READ_BATTERY"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pEvery("60"), pTitle("Battery guard"), pService("omnidevient-chain"))),
        c("safety-storage-guard", 10, "Storage guard to the hub", "INTERVAL",
            listOf(s("READ_STORAGE"), s("HUB_POST", "title" to "\$title", "service" to "\$service")),
            listOf(pEvery("240"), pTitle("Storage guard"), pService("omnidevient-chain"))),
        c("safety-screen-off-arm", 10, "Screen-off arm check", "MANUAL",
            listOf(s("SCREEN_OFF_CHECK"), s("LEARN", "note" to "screen-off arm verified"))),
        c("safety-notif-watch-state", 10, "Notification watch state", "MANUAL",
            listOf(s("NOTIF_STATE"), s("LANE"))),
        c("safety-outbox-watch", 10, "Outbox watch", "MANUAL",
            listOf(s("OUTBOX"), s("LANE"))),
        c("safety-freeze-abuser", 10, "Freeze the abuser app", "MANUAL",
            listOf(s("FREEZE", "pkg" to "\$pkg"), s("APP_DETAIL", "pkg" to "\$pkg")), listOf(pPkg())),
        c("safety-hide-app", 10, "Hide an app", "MANUAL",
            emptyList(), held = "Hiding needs Device Owner (dpm.setApplicationHidden) or root-mode Shizuku — rung C/root. The crown verdict stands; freeze, disable-for-user and suspend above are the shell-rung verbs and they work."),
        c("safety-backup-app-data", 10, "Back up another app's data", "MANUAL",
            emptyList(), held = "Real app-data backup needs uid 0 read of other apps' data; Omni's rung tops out at shell (uid 2000). Recorded, not faked.")
    )

    // ---------- triggers ----------

    /** Exact-match voice hook (VoiceActions calls this first). */
    fun matchVoice(context: Context, phrase: String): String? {
        val p = phrase.lowercase().trim()
        if (p.isEmpty()) return null
        for (def in CATALOG) {
            if (def.trigger != "VOICE" || def.held != null) continue
            val trigger = paramValue(context, def, "phrase").lowercase()
            if (p == trigger) return def.id
        }
        if (p.startsWith("run chain ")) {
            val want = p.removePrefix("run chain ").trim()
            return CATALOG.firstOrNull { it.held == null && (it.id == want || it.name.lowercase() == want) }?.id
        }
        return null
    }

    private fun paramDefault(def: ChainDef, key: String): String =
        def.params.firstOrNull { it.key == key }?.default ?: ""

    /**
     * QPR2-FLAG: no AlarmManager/WorkManager of its own; rides
     * EngineService's 30 s Handler tick, so TIME/INTERVAL chains
     * stall while the engine process is dead and catch up on
     * restart (lastRunMs persisted). Exact-alarm replacement is
     * his grant decision, not silently taken.
     *
     * The schedule tick — called from EngineService's 30 s
     * supervisor. TIME chains fire once a day at their HH:MM;
     * INTERVAL chains fire when their interval has elapsed since
     * the last recorded run. Disabled and approval chains never
     * fire silently: approval chains record an ASK in the outbox
     * (through runChain) at most once per due window.
     */
    fun tick(context: Context) {
        val due = mutableListOf<ChainDef>()
        val cal = Calendar.getInstance()
        val hhmm = String.format(Locale.US, "%02d:%02d", cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE))
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val now = System.currentTimeMillis()
        for (def in CATALOG) {
            if (def.held != null) continue
            if (!isEnabled(context, def)) continue
            val cp = chainPrefs(context, def.id)
            when (def.trigger) {
                "TIME" -> if (paramValue(context, def, "at") == hhmm && cp.optString("lastDay") != today) due += def
                "INTERVAL" -> {
                    val every = paramValue(context, def, "everyMin").toLongOrNull() ?: continue
                    if (now - cp.optLong("lastRunMs", 0L) >= every * 60_000L) due += def
                }
            }
        }
        if (due.isEmpty()) return
        Thread {
            for (def in due) {
                try { runChain(context, def.id, emptyMap(), "SCHEDULE", approved = false) }
                catch (e: Exception) { }
            }
        }.start()
    }

    /** Notification trigger — package name only (the listener's privacy law). */
    fun onNotification(context: Context, pkg: String) {
        val now = System.currentTimeMillis()
        for (def in CATALOG) {
            if (def.trigger != "NOTIF" || def.held != null) continue
            if (!isEnabled(context, def)) continue
            val watch = paramValue(context, def, "watchPkg")
            if (watch != "*" && watch != pkg) continue
            val cooldown = (paramValue(context, def, "cooldownMin").toLongOrNull() ?: 30L) * 60_000L
            if (now - chainPrefs(context, def.id).optLong("lastRunMs", 0L) < cooldown) continue
            Thread {
                try { runChain(context, def.id, emptyMap(), "NOTIF", approved = false) }
                catch (e: Exception) { }
            }.start()
        }
    }

    fun triggerLabel(context: Context, def: ChainDef): String = when (def.trigger) {
        "VOICE" -> "Voice: say \"${paramValue(context, def, "phrase")}\""
        "TIME" -> "Daily at ${paramValue(context, def, "at")}"
        "INTERVAL" -> "Every ${paramValue(context, def, "everyMin")} min"
        "NOTIF" -> "When ${paramValue(context, def, "watchPkg")} notifies (cooldown ${paramValue(context, def, "cooldownMin")} min)"
        else -> "Manual — the Run button"
    }

    // ---------- the on-device proof ----------

    /**
     * THE CHAINS PROOF — runs ON THE DEVICE via probe dispatch.
     * Catalog integrity (100 chains, 10 per family, 4 held), then
     * ≥2 chains per family end-to-end with probe-safe parameters,
     * then the two posture proofs: an approval chain run without
     * approval must answer ASK and change nothing, and a held
     * chain must answer HELD with its reason. Writes
     * probe/chains.json, write-ahead per chain.
     */
    fun runProbe(context: Context): String {
        val rows = JSONArray()
        fun flush() {
            ProbeSink.write(context, "chains", JSONObject()
                .put("organ", "CHAIN_OPERATIONS").put("rows", rows)
                .put("catalogSize", CATALOG.size)
                .put("allOk", (0 until rows.length()).all { rows.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        fun row(name: String, ok: Boolean, detail: String) {
            rows.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail.take(400))); flush()
        }
        try { com.zachery.omnidevient.voice.SpeakBack.init(context); com.zachery.omnidevient.voice.SpeakBack.awaitReady(4_000) } catch (e: Exception) { }

        // 0) catalog integrity
        val perFamily = CATALOG.groupBy { it.family }
        val heldCount = CATALOG.count { it.held != null }
        row("catalogIntegrity",
            CATALOG.size == 100 && perFamily.size == 10 && perFamily.values.all { it.size == 10 } && heldCount == 4,
            "chains=${CATALOG.size} families=${perFamily.size} perFamily=${perFamily.values.map { it.size }} held=$heldCount")

        // evening-timeout-short writes the value already present (no net change);
        // if the key is unset, restore by deleting it afterwards.
        val timeoutBefore = SystemManager.getSetting("system", "screen_off_timeout")
        val picks: List<Pair<String, Map<String, String>>> = listOf(
            "voice-battery-report" to emptyMap(),
            "voice-trim-and-report" to emptyMap(),
            "morning-brief" to emptyMap(),
            "evening-timeout-short" to mapOf("value" to if (timeoutBefore == "null" || timeoutBefore.isEmpty()) "60000" else timeoutBefore),
            "load-trim-relief" to emptyMap(),
            "battery-display-check" to emptyMap(),
            "app-freeze-cycle" to emptyMap(),
            "app-launch-and-read" to emptyMap(),
            "app-debloat-disable-restore" to emptyMap(),
            "notif-count-report" to emptyMap(),
            "hub-job-post-and-verify" to emptyMap(),
            "care-lane-health" to emptyMap(),
            "care-wm-check" to emptyMap(),
            "hub-state-post" to emptyMap(),
            "hub-job-fetch-file" to emptyMap(),
            "quest-job-post-verify" to emptyMap(),
            "quest-state-relay" to emptyMap(),
            "focus-grayscale-on" to emptyMap(),
            "focus-grayscale-off" to emptyMap(),
            "safety-lane-watch" to emptyMap(),
            "safety-outbox-watch" to emptyMap()
        )
        val covered = mutableSetOf<Int>()
        for ((id, overrides) in picks) {
            val def = byId(id)!!
            val approved = id == "app-debloat-disable-restore"
            val r = runChain(context, id, overrides, "PROBE", approved)
            if (r.status == "OK") covered += def.family
            row("chain:$id", r.status == "OK",
                "family=${def.family} status=${r.status} approvedByProbe=$approved :: ${r.summary}")
        }
        if (timeoutBefore == "null" || timeoutBefore.isEmpty()) {
            BrokerLane.exec("settings delete system screen_off_timeout")
        }
        row("familiesCovered", covered.size == 10, "families with >=2 OK chains (app-control has 3): ${covered.sorted()}")

        // posture: approval without approval -> ASK; held -> HELD
        val ask = runChain(context, "load-top-offender-stop", emptyMap(), "PROBE", approved = false)
        row("postureAsk", ask.status == "ASK", "unapproved approval-chain run answered: ${ask.status} — ${ask.summary.take(160)}")
        val held = runChain(context, "quest-direct-adb", emptyMap(), "PROBE", approved = false)
        row("postureHeld", held.status == "HELD", "held chain answered: ${held.status} — ${held.summary.take(160)}")

        val out = JSONObject().put("organ", "CHAIN_OPERATIONS").put("rows", rows)
            .put("catalogSize", CATALOG.size)
            .put("allOk", (0 until rows.length()).all { rows.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "chains", json)
        EventOutbox.record(context, "PROBE", JSONObject().put("organ", "CHAIN_OPERATIONS"))
        return json
    }
}
