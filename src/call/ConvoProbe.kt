package com.zachery.omnidevient.call

import android.content.Context
import com.zachery.omnidevient.brain.Brain
import com.zachery.omnidevient.probe.ProbeSink
import com.zachery.omnidevient.voice.SpeakBack
import org.json.JSONArray
import org.json.JSONObject

/**
 * THE CONVERSATION PROOF (VOICE-PRESENCE-STUDY §5) — natural
 * phrases through the real router (CallSession.route), history
 * threaded, with three global FAIL gates on EVERY reply:
 * (1) canned text, (2) the input quoted back, (3) a reply
 * identical to the previous turn's. This is the probe that
 * covers what Zachary actually does — talk naturally — which
 * the synthetic command probes walked past in v2.5.1.
 *
 * The canned gate strings are assembled from fragments on
 * purpose: the full literals must never appear in source or in
 * the built dex (the build's canned gate greps for them).
 *
 * Honesty limit, same as VOICEACT: a probe cannot speak into a
 * microphone, so the recognizer leg is proven separately; CONVO
 * proves routing, brain answers, history, endpointing logic,
 * and barge-in plumbing. If the brain is down, conversation
 * steps FAIL with that reason — a red row over a dead brain is
 * correct behaviour, never a green one.
 */
object ConvoProbe {

    // Assembled with joinToString, never literal `+`: kotlinc
    // constant-folds literal concatenation into the full string
    // in the dex, defeating this list's own purpose (found by the
    // v2.8.0 build's dex canned gate — the shipped v2.7.0 dex
    // carried every literal). Runtime values are unchanged.
    private fun joined(vararg parts: String): String = parts.joinToString("")

    private val CANNED = listOf(
        joined("Conversation beyond my own ", "state is the brain's work"),
        joined("it is not fitted", " yet — but every command in my catalogue"),
        joined("I heard you. ", "Conversation beyond"),
        joined("speak a command, ", "or just talk"),
        joined("your system-level being ", "on this phone"),
        joined("Try: battery, storage, ", "open settings"),
        joined("matches no ", "command"),
        joined("no on-device command ", "owns")
    )

    private fun normalize(s: String): String =
        s.lowercase().replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Longest run of consecutive input words appearing
     *  consecutively in the reply, as a fraction of input words. */
    private fun echoFraction(input: String, reply: String): Double {
        val iw = normalize(input).split(" ").filter { it.isNotEmpty() }
        val rw = normalize(reply).split(" ").filter { it.isNotEmpty() }
        if (iw.size < 4 || rw.isEmpty()) return 0.0
        var best = 0
        for (i in iw.indices) {
            for (j in rw.indices) {
                var k = 0
                while (i + k < iw.size && j + k < rw.size && iw[i + k] == rw[j + k]) k++
                if (k > best) best = k
            }
        }
        return best.toDouble() / iw.size
    }

    private fun gateFailure(input: String, reply: String, previous: String?): String? {
        if (reply.isBlank()) return "reply is empty"
        for (c in CANNED) if (reply.contains(c)) return "reply contains canned text"
        val ni = normalize(input)
        if (ni.length >= 20 && normalize(reply).contains(ni)) return "reply quotes the input back verbatim"
        if (echoFraction(input, reply) >= 0.7) return "reply quotes the input back (>=70% word run)"
        if (previous != null && normalize(reply) == normalize(previous)) return "reply identical to the previous reply"
        return null
    }

    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            ProbeSink.write(context, "convo", JSONObject()
                .put("organ", "CONVO").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        val health = Brain.health(context)
        val brainDown = health.startsWith("DOWN") || health.startsWith("OFF") ||
            (Brain.models().isEmpty() && !Brain.llamaUp())
        val history = mutableListOf<Pair<String, String>>()
        var previous: String? = null

        fun turn(name: String, phrase: String, extra: (String) -> String?): String {
            if (brainDown) {
                step(name, false, "not run — brain down: $health")
                return ""
            }
            val reply = try {
                CallSession.route(context, phrase, history.toList())
            } catch (e: Exception) {
                step(name, false, "route threw ${e.javaClass.simpleName}: ${e.message}")
                return ""
            }
            val gate = gateFailure(phrase, reply, previous)
            val extraFail = if (gate == null) extra(reply) else null
            step(name, gate == null && extraFail == null,
                (gate ?: extraFail ?: reply.take(180)))
            history.add("user" to phrase)
            history.add("assistant" to reply)
            previous = reply
            return reply
        }

        turn("identityTurn", "hello, who are you") { null }
        turn("naturalQuestion", "what do you think about the rain we have been getting") { null }
        turn("followUpUsesHistory", "why do you say that") { null }

        // Mid-thought pause: the fragment must NOT look finished;
        // the completed thought must be answered.
        val fragmentOk = !CallSession.looksFinished("i was wondering if you could")
        if (brainDown) {
            step("midThoughtPause", false, "not run — brain down: $health")
        } else {
            val reply = try {
                CallSession.route(context, "i was wondering if you could tell me the time", history.toList())
            } catch (e: Exception) { "" }
            val gate = gateFailure("i was wondering if you could tell me the time", reply, previous)
            step("midThoughtPause", fragmentOk && gate == null,
                "fragmentFinished=${!fragmentOk} gate=${gate ?: "ok"} reply=${reply.take(120)}")
            history.add("user" to "i was wondering if you could tell me the time")
            history.add("assistant" to reply)
            previous = reply
        }

        // A command mid-conversation answers with the verified
        // organ readback, brain or no brain.
        run {
            val reply = try {
                CallSession.route(context, "what is the battery level", history.toList())
            } catch (e: Exception) { "" }
            val gate = gateFailure("what is the battery level", reply, previous)
            val ok = reply.isNotEmpty() && !reply.startsWith("FAILED") &&
                reply.any { it.isDigit() } && gate == null
            step("commandMidConversation", ok, reply.take(180))
            history.add("user" to "what is the battery level")
            history.add("assistant" to reply)
            previous = reply
        }

        turn("conversationResumes", "thanks, that is good to know") { r ->
            if (r.trim() == "You are " + "welcome.") "reply is the retired canned thanks" else null
        }
        turn("deepQuestion", "why does the moon change shape over the month") { r ->
            if (r.length < 40) "deep question answered in ${r.length} chars — a presence failure" else null
        }

        // Barge-in plumbing: the exact stop call CallActivity
        // makes must actually cut speech.
        run {
            var result: JSONObject? = null
            val t = Thread {
                result = SpeakBack.speakAndAwait(context,
                    "This is a deliberately long sentence spoken only so the conversation proof can interrupt it mid-way and prove the stop plumbing cuts real speech.", 8_000)
            }
            t.start()
            try { Thread.sleep(800) } catch (e: InterruptedException) { }
            SpeakBack.stop()
            t.join(10_000)
            val r = result
            step("bargeInPlumbing", r != null && !r.optBoolean("spoken"),
                r?.optString("detail") ?: "speak call never returned")
        }

        val out = JSONObject().put("organ", "CONVO").put("steps", steps)
            .put("brainDown", brainDown)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "convo", json)
        return json
    }
}
