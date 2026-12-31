package com.zachery.omnidevient.brain

import android.content.Context
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.core.LearnedStore
import com.zachery.omnidevient.core.LinkState
import com.zachery.omnidevient.hub.HubClient
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * THE SPLIT-BRAIN PROOF (SPLIT-BRAIN-MEMORY-DESIGN §4) —
 * on-device only, public surfaces only. Proves: (a) the reflex
 * tier answers with the hub link DOWN (forced via the
 * hub_base_override test seam — the being's own heart proves
 * the link state), (b) a deep ask round-trips through the hub
 * (this probe NEVER answers a job itself — if no worker honours
 * the §2.5.3 contract, the step fails naming exactly that),
 * (c) a learned correction changes behaviour on the second
 * occurrence, (d) memory erase works per-entry, per-type, and
 * all — the all-erase on a backup/restore sandbox, never on his
 * real memory unprotected.
 *
 * Fixtures use the reserved prefix probe:/probephrase so they
 * can never collide with a real memory or command.
 */
object SplitBrainProbe {

    fun runProbe(context: Context): String {
        val steps = JSONArray()
        fun step(name: String, ok: Boolean, detail: String) {
            steps.put(JSONObject().put("step", name).put("ok", ok).put("detail", detail))
            ProbeSink.write(context, "splitbrain", JSONObject()
                .put("organ", "SPLITBRAIN").put("steps", steps)
                .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
                .toString())
        }
        val prefs = context.getSharedPreferences("omnidevient", Context.MODE_PRIVATE)

        // ---------- (a) reflex with the hub link down ----------
        try {
            val base = Planner.execute(context, "tell me something true about the moon")
            step("reflexBaseline", base.minds == listOf("REFLEX") && base.report.isNotEmpty(),
                "minds=${base.minds} report=${base.report.take(120)}")

            prefs.edit().putString("hub_base_override", "http://127.0.0.1:9").apply()
            HubClient.stop(); HubClient.start(context)
            var down = false
            val deadline = System.currentTimeMillis() + 75_000
            while (System.currentTimeMillis() < deadline) {
                if (BeingState.link == LinkState.LINK_DOWN) { down = true; break }
                Thread.sleep(1_000)
            }
            step("linkDownForced", down, "link=${BeingState.link}")

            if (down) {
                val before = DeepQueue.pending(context).size
                val r = Planner.execute(context, "tell me something true about the moon")
                val after = DeepQueue.pending(context).size
                step("reflexAnswersOffline",
                    r.minds == listOf("REFLEX") && r.report.isNotEmpty() && after == before,
                    "minds=${r.minds} queueBefore=$before queueAfter=$after report=${r.report.take(120)}")
                val organ = Planner.execute(context, "what is the battery level")
                step("organAnswersOffline", organ.minds == listOf("ORGAN") && organ.report.isNotEmpty(),
                    "minds=${organ.minds} report=${organ.report.take(100)}")
            } else {
                step("reflexAnswersOffline", false, "not run — link never went down")
                step("organAnswersOffline", false, "not run — link never went down")
            }
            val t0 = System.currentTimeMillis()
            Brain.think(context, emptyList(), "Reply with exactly this one word: ONLINE", Brain.BUDGET_REFLEX)
            val wall = System.currentTimeMillis() - t0
            step("reflexBudgetHonoured", wall < 60_000, "reflex think wall=${wall}ms")
        } catch (e: Exception) {
            step("reflexBlock", false, "threw ${e.javaClass.simpleName}: ${e.message}")
        } finally {
            // Restoring the link is part of the proof.
            try {
                prefs.edit().remove("hub_base_override").apply()
                HubClient.stop(); HubClient.start(context)
                var live = false
                val deadline = System.currentTimeMillis() + 90_000
                while (System.currentTimeMillis() < deadline) {
                    if (BeingState.link == LinkState.LIVE) { live = true; break }
                    Thread.sleep(1_000)
                }
                step("linkRestored", live, "link=${BeingState.link}")
            } catch (e: Exception) {
                step("linkRestored", false, "restore threw ${e.javaClass.simpleName}: ${e.message}")
            }
        }

        // ---------- (b) deep round-trip ----------
        try {
            val c1 = Planner.classify("compare the two plans and tell me which I should choose, and why")
            val c2 = Planner.classify("what is the capital of France")
            step("deepClassify", c1 == Planner.Tier.DEEP && c2 == Planner.Tier.REFLEX,
                "compare→$c1 capital→$c2")

            val nonce = "sb" + (100000..999999).random().toString()
            val ask = Planner.execute(context, "ask claude: reply with the word $nonce")
            var entry = DeepQueue.pending(context).firstOrNull {
                it.optString("request").contains(nonce)
            }
            var sent = entry?.optString("state") == "SENT" && !entry?.optString("jobId").isNullOrEmpty()
            val postDeadline = System.currentTimeMillis() + 30_000
            while (!sent && System.currentTimeMillis() < postDeadline) {
                DeepQueue.pump(context)
                entry = DeepQueue.pending(context).firstOrNull { it.optString("request").contains(nonce) }
                sent = entry?.optString("state") == "SENT" && !entry?.optString("jobId").isNullOrEmpty()
                if (!sent) Thread.sleep(2_000)
            }
            step("deepEnqueueAndPost", sent && ask.minds == listOf("DEEP"),
                "minds=${ask.minds} state=${entry?.optString("state")} jobId=${entry?.optString("jobId")} link=${BeingState.link} report=${ask.report.take(140)}")

            val jobId = entry?.optString("jobId") ?: ""
            val localId = entry?.optString("localId") ?: ""
            var answered = false
            var deliveredOnce = false
            val ansDeadline = System.currentTimeMillis() + 300_000
            while (System.currentTimeMillis() < ansDeadline) {
                DeepQueue.pump(context)
                val e2 = DeepQueue.entry(context, localId)
                val surfaced = BeingState.pendingDeep
                if (e2?.optString("state") == "DELIVERED" || surfaced != null) {
                    answered = surfaced?.contains(nonce) == true ||
                        e2?.optString("answer")?.contains(nonce) == true
                    // Consume like the face does, then prove the
                    // pump does not re-surface it (say-it-once).
                    BeingState.pendingDeep = null
                    DeepQueue.pump(context)
                    deliveredOnce = BeingState.pendingDeep == null
                    break
                }
                Thread.sleep(10_000)
            }
            step("deepAnswerReturns", answered && deliveredOnce,
                if (answered) "answer with nonce surfaced once, labelled, entry DELIVERED"
                else "no worker answered job $jobId in 300 s — the §2.5.3 contract is not being worked")

            // Durability: a fresh fold from disk sees an unpumped ask.
            val id2 = DeepQueue.enqueue(context, "probe durability ask — no answer needed", "probe")
            val refolded = DeepQueue.pending(context).firstOrNull { it.optString("localId") == id2 }
            val durable = refolded != null && refolded.optString("state") == "QUEUED"
            DeepQueue.pump(context)
            step("deepQueueSurvivesRestart", durable,
                "unposted ask refolded from disk as QUEUED=$durable, then pumped")
        } catch (e: Exception) {
            step("deepBlock", false, "threw ${e.javaClass.simpleName}: ${e.message}")
        }

        // ---------- (c) a correction changes behaviour ----------
        try {
            // No organ substring, no DEEP marker: routes REFLEX
            // until the fixture correction lands. (The design's
            // example phrase contained "battery", which the organ
            // tier owns — corrected here, on the record.)
            val phrase = "probephrase moonlight jig"
            val first = Planner.execute(context, phrase)
            step("correctionBaseline", first.minds == listOf("REFLEX"),
                "minds=${first.minds}")
            LearnedStore.recordCorrection(context, "phrase", phrase, "brain", "",
                "probe correction fixture — do not answer this phrase", "PROBE", verified = true)
            val found = LearnedStore.correctionFor(context, LearnedStore.normalize(phrase), emptyList())
            step("correctionRecorded", found != null, "correctionFor hit=${found != null}")
            val brainEventsBefore = com.zachery.omnidevient.core.EventOutbox.tail(context, 400)
                .count { it.contains("\"BRAIN\"") }
            val second = Planner.execute(context, phrase)
            val brainEventsAfter = com.zachery.omnidevient.core.EventOutbox.tail(context, 400)
                .count { it.contains("\"BRAIN\"") }
            step("correctionSuppresses",
                second.minds == listOf("SUPPRESSED") && second.report.contains("you told me") &&
                    brainEventsAfter == brainEventsBefore,
                "minds=${second.minds} brainEvents $brainEventsBefore→$brainEventsAfter report=${second.report.take(140)}")
            val atMs = found?.optLong("atMs") ?: -1
            val removed = if (atMs > 0) LearnedStore.eraseWhere(context, LearnedStore.normalize(phrase), atMs) else 0
            val gone = LearnedStore.correctionFor(context, LearnedStore.normalize(phrase), emptyList()) == null
            step("correctionErasureRestores", removed == 1 && gone,
                "eraseWhere removed=$removed lookupAfter=$gone")
        } catch (e: Exception) {
            step("correctionBlock", false, "threw ${e.javaClass.simpleName}: ${e.message}")
        }

        // ---------- (d) erase: one, type, all (sandboxed) ----------
        try {
            LearnedStore.recordOutcome(context, "probe", "probe:erase-a", "fixture A", ok = true, verified = false)
            LearnedStore.recordOutcome(context, "probe", "probe:erase-b", "fixture B", ok = true, verified = false)
            val es = LearnedStore.entries(context)
            val a = es.lastOrNull { it.optString("key") == "probe:erase-a" }
            val countBefore = LearnedStore.count(context)
            val removed = if (a != null) LearnedStore.eraseWhere(context, "probe:erase-a", a.optLong("atMs")) else 0
            val after = LearnedStore.entries(context)
            step("eraseOneFixture",
                removed == 1 && after.none { it.optString("key") == "probe:erase-a" } &&
                    after.any { it.optString("key") == "probe:erase-b" } &&
                    LearnedStore.count(context) == countBefore - 1,
                "removed=$removed count $countBefore→${LearnedStore.count(context)}")
            LearnedStore.entries(context).filter { it.optString("key") == "probe:erase-b" }
                .forEach { LearnedStore.eraseWhere(context, "probe:erase-b", it.optLong("atMs")) }
            val typeGone = !LearnedStore.renderList(context, "outcome", 40).contains("probe:erase-b")
            step("eraseTypeFixture", typeGone, "fixture keys absent from the outcome list=$typeGone")
        } catch (e: Exception) {
            step("eraseFixtureBlock", false, "threw ${e.javaClass.simpleName}: ${e.message}")
        }

        try {
            val dir = File(context.getExternalFilesDir(null), "learned").apply { mkdirs() }
            val f = File(dir, "learned.jsonl")
            if (!f.isFile) LearnedStore.recordOutcome(context, "probe", "probe:seed", "seed line", ok = true, verified = false)
            val backup = File(dir, "learned.jsonl.probe-backup")
            val bytes = f.readBytes()
            backup.writeBytes(bytes)
            val preCount = LearnedStore.count(context)
            val sentinel = LearnedStore.entries(context).lastOrNull()?.optLong("atMs") ?: -1
            var typeOk = false
            var restored = false
            try {
                LearnedStore.eraseAll(context)
                val emptyOk = LearnedStore.count(context) == 0 && !f.isFile
                LearnedStore.recordOutcome(context, "probe", "probe:sandbox-outcome", "sandbox", ok = true, verified = false)
                LearnedStore.recordCorrection(context, "phrase", "probephrase sandbox", "brain", "",
                    "sandbox correction fixture", "PROBE", verified = true)
                val typeRemoved = LearnedStore.eraseType(context, "correction")
                typeOk = emptyOk && typeRemoved == 1 &&
                    LearnedStore.entries(context).any { it.optString("key") == "probe:sandbox-outcome" } &&
                    LearnedStore.entries(context).none { LearnedStore.typeOf(it) == "correction" }
            } finally {
                try {
                    if (f.isFile) f.delete()
                    backup.copyTo(f, overwrite = true)
                    backup.delete()
                } catch (e: Exception) { }
            }
            restored = LearnedStore.count(context) == preCount &&
                LearnedStore.entries(context).any { it.optLong("atMs") == sentinel }
            step("eraseAllSandboxed", typeOk && restored,
                "typeEraseInSandbox=$typeOk restored=$restored count=${LearnedStore.count(context)}/$preCount")
            val tailOk = LearnedStore.renderTail(context).isNotEmpty() && LearnedStore.count(context) == preCount
            step("eraseReadbackOnFace", tailOk, "count + tail agree with the restored state=$tailOk")
        } catch (e: Exception) {
            step("eraseAllBlock", false, "threw ${e.javaClass.simpleName}: ${e.message}")
        }

        val out = JSONObject().put("organ", "SPLITBRAIN").put("steps", steps)
            .put("allOk", (0 until steps.length()).all { steps.getJSONObject(it).optBoolean("ok") })
        val json = out.toString()
        ProbeSink.write(context, "splitbrain", json)
        return json
    }
}
