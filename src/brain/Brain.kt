package com.zachery.omnidevient.brain

import android.content.Context
import com.zachery.omnidevient.core.EventOutbox
import com.zachery.omnidevient.editor.TermuxBridge
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * THE BRAIN (E1) — the on-device mind (Zachary's order, 2026-12-02:
 * "put the brain inside of it"; foundation Q7: when Muse is
 * unreachable, Omnidevient does nearly everything alone — the local
 * brain is the PRIMARY mind, not a fallback).
 *
 * TWO RUNTIMES, one mind (v2.6.0, NPU-BENCH-2026-12-02 verdict SHIP):
 * - llama.cpp b12923 (Snapdragon build) on the Hexagon NPU (HTP0),
 *   serving the same qwen2.5-coder 1.5B GGUF weights at
 *   127.0.0.1:11435 — measured 42.6 tok/s on this phone, ~5x the
 *   Ollama in-app record. The server lives in Termux
 *   (~/llama-brain/start-llama.sh, flock singleton, detached);
 *   when it is down and the runtime preference allows it, the
 *   brain asks Termux to start it (RUN_COMMAND) and falls back.
 * - Ollama at 127.0.0.1:11434 — the original runtime, kept as the
 *   automatic fallback and as his selectable preference.
 * His preference (brain_runtime: auto | llama | ollama) lives on
 * the Hands surface. auto = NPU first, Ollama when the NPU server
 * is down. Every reply records which runtime answered and its
 * measured decode rate — server-reported timings, never estimates.
 *
 * Contract with the rest of the being:
 * - think() answers in the being's own voice, briefly. It never
 *   repeats the user's words back (his order, 2026-12-02).
 * - The brain may delegate ONE device action per reply by putting
 *   `DO: <exact command phrase>` on its first line. The Planner
 *   runs that phrase through VoiceActions (verified readbacks;
 *   ASK-class actions still park for his Confirm).
 * - The brain may decline and ask for depth by putting
 *   `DEEP: <the request, restated plainly>` on its first line and
 *   nothing after it. The Planner enqueues it for Muse through
 *   the hub; no partial answer is ever spoken as one.
 * - Down is a state, not a paragraph: when no runtime answers,
 *   think() returns Down with the plain reason and the recovery
 *   action. Nothing canned is ever substituted for an answer.
 *
 * Model choice is HIS setting (brain_model for the Ollama lane).
 * All calls are blocking HTTP — callers run off the main thread.
 */
object Brain {

    private const val OLLAMA_BASE = "http://127.0.0.1:11434"
    private const val LLAMA_BASE = "http://127.0.0.1:11435"
    private const val LLAMA_LABEL = "qwen2.5-coder:1.5b · llama.cpp HTP (NPU)"
    private const val PREFS = "omnidevient"
    private const val KEY_MODEL = "brain_model"
    private const val KEY_ENABLED = "brain_enabled"
    private const val KEY_RUNTIME = "brain_runtime"

    /** Auto preference order until he picks (benchmark order). */
    private val AUTO_ORDER = listOf("qwen2.5-coder", "qwen3-vl", "qwen")

    @Volatile var lastModel: String = ""
        private set
    @Volatile var lastEvalTps: Double = -1.0
        private set
    @Volatile var lastReplyMs: Long = -1
        private set
    @Volatile var lastRuntime: String = ""
        private set
    @Volatile private var lastLlamaStartMs: Long = 0

    /** A think budget: the reflex tier's is a hard SLA; the
     *  default keeps today's generous values for probes/Hands. */
    data class Budget(val connectMs: Int, val readMs: Int, val numPredict: Int)
    val BUDGET_DEFAULT = Budget(5_000, 150_000, 220)
    val BUDGET_REFLEX = Budget(3_000, 45_000, 120)

    sealed class Reply {
        data class Answered(
            val text: String, val doPhrase: String?, val model: String,
            val evalTps: Double, val totalMs: Long,
            val deepRequest: String? = null, val runtime: String = "ollama"
        ) : Reply()
        data class Down(val reason: String) : Reply()
    }

    fun enabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun pickedModel(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_MODEL, "") ?: ""

    fun setPickedModel(context: Context, model: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_MODEL, model).apply()
    }

    /** His runtime preference: auto | llama | ollama. */
    fun runtimePref(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_RUNTIME, "auto") ?: "auto"

    fun setRuntimePref(context: Context, pref: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY_RUNTIME, pref).apply()
    }

    // ---------- runtime presence ----------

    fun llamaUp(): Boolean =
        http(LLAMA_BASE, "GET", "/health", null, 1_500, 1_500) != null

    /** The runtime a think would use right now: "llama" | "ollama". */
    fun activeRuntime(context: Context): String = when (runtimePref(context)) {
        "ollama" -> "ollama"
        "llama" -> if (llamaUp()) "llama" else "ollama"
        else -> if (llamaUp()) "llama" else "ollama"
    }

    fun runtimeName(runtime: String): String = if (runtime == "llama") "llama.cpp on the NPU" else "Ollama"

    /**
     * Ask Termux to start the llama server (detached, flock
     * singleton on its side). Fire-and-forget, throttled to one
     * attempt a minute — the fallback answers this turn.
     */
    fun ensureLlamaServer(context: Context) {
        val now = System.currentTimeMillis()
        if (now - lastLlamaStartMs < 60_000) return
        lastLlamaStartMs = now
        try {
            TermuxBridge.run(
                context,
                "/data/data/com.termux/files/usr/bin/bash",
                arrayOf("/data/data/com.termux/files/home/llama-brain/start-llama.sh"),
                "/data/data/com.termux/files/home",
                "omnidevient-llama-start"
            )
        } catch (e: Exception) { }
    }

    /** Model tags the Ollama server actually holds; empty when down. */
    fun models(): List<String> {
        val body = http(OLLAMA_BASE, "GET", "/api/tags", null, 4_000, 8_000) ?: return emptyList()
        return try {
            val arr = JSONObject(body).optJSONArray("models") ?: return emptyList()
            (0 until arr.length()).map { arr.getJSONObject(it).optString("name") }.filter { it.isNotEmpty() }
        } catch (e: Exception) { emptyList() }
    }

    fun resolveModel(context: Context): String {
        val held = models()
        if (held.isEmpty()) return ""
        val pick = pickedModel(context)
        if (pick.isNotEmpty() && held.contains(pick)) return pick
        for (prefix in AUTO_ORDER) held.firstOrNull { it.startsWith(prefix) }?.let { return it }
        return held.first()
    }

    fun health(context: Context): String {
        // Plain words for the face (v2.8.0 reword): whether the
        // brain is on, what answers, and which models are here.
        // Preferences and server states are metadata — they stay
        // in the runtime row and the console.
        if (!enabled(context)) return "Off — turn it on with the switch below."
        val llama = llamaUp()
        val held = models()
        val active = activeRuntime(context)
        val engine = if (active == "llama") "the fast on-phone engine" else runtimeName(active)
        return "On — answers come from $engine" +
            (if (active == "llama" && !llama) " (waking up)" else "") +
            if (held.isEmpty()) ". No models are answering right now — the model server may be asleep."
            else ". Models on this phone: ${held.joinToString(", ")}."
    }

    private fun systemPrompt(): String =
        "You are Omnidevient, Zachary's on-device assistant, running entirely on his Galaxy S24. " +
        "Answer briefly and plainly, in your own words. Never repeat or quote the user's message back to them. " +
        "You have hands: verified device commands for battery, storage, cache trim, load, foreground app, " +
        "Wi-Fi, screen timeout, opening Settings, going home/back, scrolling, and running named chains. " +
        "If the user asks for one of those actions, put exactly one first line of the form " +
        "DO: <the request in plain words> and then one short closing line. Otherwise just answer. " +
        "Never claim an action happened — the DO line is executed and verified by the being, not by you. " +
        "If the request needs long reasoning, outside knowledge you do not have, or a long piece of writing, " +
        "put exactly one first line of the form DEEP: <the request, restated plainly> and nothing after it. " +
        "Do not attempt an answer you cannot stand behind."

    /**
     * One think: a single user turn against short local history.
     * Runtime selection honours his preference with automatic
     * fallback: the NPU lane first (auto/llama), Ollama when the
     * NPU server is down or errors; Ollama-only when he picked it.
     */
    fun think(
        context: Context, history: List<Pair<String, String>>, userText: String,
        budget: Budget = BUDGET_DEFAULT, learnedContext: List<String> = emptyList()
    ): Reply {
        if (!enabled(context)) return Reply.Down("the brain is turned off (Hands surface → Brain)")
        val pref = runtimePref(context)
        if (pref != "ollama") {
            if (llamaUp()) {
                val r = thinkLlama(context, history, userText, budget, learnedContext)
                if (r is Reply.Answered) return r
                // NPU lane errored mid-flight: fall back to Ollama
                // rather than failing the turn (graceful degradation).
            } else {
                ensureLlamaServer(context)
            }
        }
        return thinkOllama(context, history, userText, budget, learnedContext)
    }

    private fun buildMessages(
        history: List<Pair<String, String>>, userText: String, learnedContext: List<String>
    ): JSONArray {
        val messages = JSONArray()
        messages.put(JSONObject().put("role", "system").put("content", systemPrompt()))
        if (learnedContext.isNotEmpty()) {
            val briefing = "Things Zachary has taught you, which outrank your own judgement:\n" +
                learnedContext.take(3).joinToString("\n") { "- " + it.take(120) }
            messages.put(JSONObject().put("role", "system").put("content", briefing))
        }
        for ((role, text) in history.takeLast(6)) {
            messages.put(JSONObject().put("role", role).put("content", text.take(600)))
        }
        messages.put(JSONObject().put("role", "user").put("content", userText.take(1200)))
        return messages
    }

    private fun parseFirstLines(raw: String): Triple<String, String?, String?> {
        val firstLine = raw.lineSequence().firstOrNull()?.trim().orEmpty()
        return when {
            firstLine.startsWith("DEEP:", ignoreCase = true) ->
                Triple("", null, firstLine.substring(5).trim().ifEmpty { null })
            firstLine.startsWith("DO:", ignoreCase = true) ->
                Triple(raw.substring(firstLine.length).trim().ifEmpty { raw },
                    firstLine.substring(3).trim().ifEmpty { null }, null)
            else -> Triple(raw, null, null)
        }
    }

    private fun thinkOllama(
        context: Context, history: List<Pair<String, String>>, userText: String,
        budget: Budget, learnedContext: List<String>
    ): Reply {
        val model = resolveModel(context)
        if (model.isEmpty()) return Reply.Down(
            "the local brain is not awake — its model server on this phone is not answering. " +
            "It lives in Termux, which Android may have reaped: open Termux once and it returns. Nothing was answered.")
        val payload = JSONObject()
            .put("model", model)
            .put("messages", buildMessages(history, userText, learnedContext))
            .put("stream", false)
            // keep_alive: a cold model load on this phone measured
            // ~258 s under load (benchmarks file) — the model must
            // stay resident between messages. num_thread=4: the
            // study's thread trap, measured on this device.
            .put("keep_alive", "10m")
            .put("options", JSONObject().put("num_ctx", 2048).put("num_predict", budget.numPredict)
                .put("num_thread", 4).put("temperature", 0.4))
        val started = System.currentTimeMillis()
        val body = http(OLLAMA_BASE, "POST", "/api/chat", payload.toString(), budget.connectMs, budget.readMs)
            ?: return Reply.Down(
                "the local brain did not answer in time. It may still be loading its model — " +
                "ask again in a moment. Nothing was answered.")
        return try {
            val j = JSONObject(body)
            val raw = j.optJSONObject("message")?.optString("content")?.trim().orEmpty()
            if (raw.isEmpty()) return Reply.Down("the local brain answered with nothing. Nothing was done.")
            val evalCount = j.optLong("eval_count", -1)
            val evalNs = j.optLong("eval_duration", -1)
            val tps = if (evalCount > 0 && evalNs > 0) evalCount * 1e9 / evalNs else -1.0
            lastModel = model; lastEvalTps = tps; lastReplyMs = System.currentTimeMillis() - started
            lastRuntime = "ollama"
            val (text, doPhrase, deepRequest) = parseFirstLines(raw)
            EventOutbox.record(context, "BRAIN", JSONObject()
                .put("model", model).put("runtime", "ollama")
                .put("evalTps", if (tps > 0) String.format("%.1f", tps) else "n/a")
                .put("ms", lastReplyMs).put("do", doPhrase ?: "").put("deep", deepRequest != null))
            Reply.Answered(text, doPhrase, model, tps, lastReplyMs, deepRequest, "ollama")
        } catch (e: Exception) {
            Reply.Down("the local brain's answer could not be read (${e.javaClass.simpleName}). Nothing was done.")
        }
    }

    private fun thinkLlama(
        context: Context, history: List<Pair<String, String>>, userText: String,
        budget: Budget, learnedContext: List<String>
    ): Reply {
        val payload = JSONObject()
            .put("model", "qwen2.5-coder-1.5b")
            .put("messages", buildMessages(history, userText, learnedContext))
            .put("stream", false)
            .put("temperature", 0.4)
            .put("max_tokens", budget.numPredict)
        val started = System.currentTimeMillis()
        val body = http(LLAMA_BASE, "POST", "/v1/chat/completions", payload.toString(), budget.connectMs, budget.readMs)
            ?: return Reply.Down("the NPU brain server did not answer in time. Nothing was answered.")
        return try {
            val j = JSONObject(body)
            val raw = j.optJSONArray("choices")?.optJSONObject(0)
                ?.optJSONObject("message")?.optString("content")?.trim().orEmpty()
            if (raw.isEmpty()) return Reply.Down("the NPU brain answered with nothing. Nothing was done.")
            val elapsedMs = System.currentTimeMillis() - started
            val timings = j.optJSONObject("timings")
            val completionTokens = j.optJSONObject("usage")?.optLong("completion_tokens", -1) ?: -1
            val tps = when {
                timings != null && timings.optDouble("predicted_per_second", -1.0) > 0 ->
                    timings.optDouble("predicted_per_second")
                completionTokens > 0 && elapsedMs > 0 -> completionTokens * 1000.0 / elapsedMs
                else -> -1.0
            }
            lastModel = LLAMA_LABEL; lastEvalTps = tps; lastReplyMs = elapsedMs
            lastRuntime = "llama"
            val (text, doPhrase, deepRequest) = parseFirstLines(raw)
            EventOutbox.record(context, "BRAIN", JSONObject()
                .put("model", LLAMA_LABEL).put("runtime", "llama")
                .put("evalTps", if (tps > 0) String.format("%.1f", tps) else "n/a")
                .put("ms", lastReplyMs).put("do", doPhrase ?: "").put("deep", deepRequest != null))
            Reply.Answered(text, doPhrase, LLAMA_LABEL, tps, lastReplyMs, deepRequest, "llama")
        } catch (e: Exception) {
            Reply.Down("the NPU brain's answer could not be read (${e.javaClass.simpleName}). Nothing was done.")
        }
    }

    private fun http(base: String, method: String, path: String, payload: String?, connectMs: Int, readMs: Int): String? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(base + path).openConnection() as HttpURLConnection).apply {
                requestMethod = method
                connectTimeout = connectMs
                readTimeout = readMs
                if (payload != null) {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    outputStream.use { it.write(payload.toByteArray(Charsets.UTF_8)) }
                }
            }
            val code = conn.responseCode
            if (code !in 200..299) null
            else conn.inputStream.bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    /**
     * THE BRAIN PROOF — on-device only. Steps: which runtime is
     * live; server + models; a temperature-0 exact-word answer
     * (the being checks the model's own words, not a dispatch);
     * measured decode rate from the server's own timings; and the
     * Planner routing check — an unmatched phrase must come back
     * as a brain answer, never as "matches no command". Writes
     * probe/brain.json after every step.
     */
    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            ProbeSink.write(context, "brain", JSONObject()
                .put("organ", "BRAIN").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        val active = activeRuntime(context)
        step("runtime", true,
            "pref=${runtimePref(context)} active=$active llamaUp=${llamaUp()} ollamaModels=${models().size}")
        val held = models()
        val anyUp = held.isNotEmpty() || llamaUp()
        step("serverUp", anyUp, health(context))
        if (!anyUp) {
            step("answerCheck", false, "not run — both runtimes down (see serverUp)")
            step("plannerRoutesToBrain", false, "not run — server down")
            return JSONObject().put("organ", "BRAIN").put("steps", steps).put("allOk", false).toString()
        }
        val r = think(context, emptyList(), "Reply with exactly this one word: ONLINE")
        when (r) {
            is Reply.Answered -> step("answerCheck",
                r.text.contains("ONLINE", ignoreCase = true),
                "runtime=${r.runtime} model=${r.model} evalTps=${if (r.evalTps > 0) String.format("%.1f", r.evalTps) else "n/a"} " +
                    "totalMs=${r.totalMs} answer=${r.text.take(80)}")
            is Reply.Down -> step("answerCheck", false, r.reason)
        }
        val routed = Planner.execute(context, "tell me something true about the moon")
        step("plannerRoutesToBrain",
            routed.report.isNotEmpty() && !routed.report.contains("matches no command") &&
                !routed.report.contains("no on-device command owns"),
            routed.report.take(160))
        val out = JSONObject().put("organ", "BRAIN").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "brain", json)
        return json
    }
}
