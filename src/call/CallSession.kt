package com.zachery.omnidevient.call

import android.content.Context
import com.zachery.omnidevient.brain.Planner
import com.zachery.omnidevient.core.BeingState
import com.zachery.omnidevient.voice.VoiceActions

/**
 * The call's turn router (rewritten 2026-12-02, VOICE-PRESENCE-
 * STUDY §3.2): one finished phrase in, one spoken reply out.
 * Organs first — VoiceActions with fromPlanner=true executes
 * exact commands and reports "unknown" plainly; a call decides
 * what unknown means, and here it means THE BRAIN: the Planner
 * routes it (reflex tier on this phone, deep tier through the
 * hub when the ask is beyond local depth or the brain is down,
 * with the honest down line the Planner itself composes).
 *
 * There is NO canned conversation answer in this router — the
 * pre-written identity/status/greeting paragraph class that
 * answered every non-command utterance in v2.5.1 and earlier is
 * deleted, and the build greps for its strings as a gate. A deep
 * answer that landed since the last turn (BeingState.pendingDeep)
 * is returned first — a call is a conversation, and the answer
 * belongs in it ahead of new business.
 *
 * Endpointing (streaming-voice study): two-stage — a phrase is
 * finished when the recognizer delivers a final, OR early when a
 * partial already forms a complete catalogue command; the commit
 * check (looksFinished) refuses transcripts ending on a function
 * word or a command fragment, so a mid-thought pause does not
 * end the turn. Nothing about speech is stored.
 */
object CallSession {

    fun route(context: Context, phrase: String): String =
        route(context, phrase, emptyList())

    fun route(context: Context, phrase: String, history: List<Pair<String, String>>): String {
        // A deep answer that landed belongs to this conversation.
        BeingState.pendingDeep?.let {
            BeingState.pendingDeep = null
            return it
        }
        if (phrase.isBlank()) return "I didn't hear a phrase. Nothing was done."
        // Organs first, exactly as the face routes — verified
        // readbacks are the reply.
        val outcome = VoiceActions.executePhrase(context, phrase, fromPlanner = true)
        if (outcome.intent != "unknown") return outcome.result
        // Conversation: the Planner/Brain owns it — single-step
        // included (the Planner splits multi-step itself).
        return Planner.executeWithHistory(context, phrase, history).report
    }

    private val TRAILING_UNFINISHED = setOf(
        "and", "so", "but", "or", "if", "when", "because", "um", "uh",
        "the", "a", "an", "my", "i", "we", "you", "it", "that", "this",
        "could", "would", "should", "can", "do", "does", "did",
        "is", "are", "was", "were", "have", "has", "to", "for", "with",
        "wondering", "about"
    )

    /**
     * The commit check: does this partial transcript look
     * finished? A complete catalogue command finishes at once;
     * terminal punctuation finishes; a trailing function word or
     * fragment does NOT (the speaker is mid-thought); a phrase of
     * 3+ words with a clean ending finishes; a short non-command
     * fragment waits for the recognizer's own end.
     */
    fun looksFinished(phrase: String): Boolean {
        val p = phrase.lowercase().trim()
        if (p.isEmpty()) return false
        val commands = listOf(
            "battery", "storage", "trim", "relief", "open settings", "go home",
            "go back", "scroll", "screen timeout", "wifi", "wi-fi", "what app"
        )
        if (commands.any { p.contains(it) }) return true
        if (p.endsWith(".") || p.endsWith("?") || p.endsWith("!")) return true
        val words = p.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        if (words.last() in TRAILING_UNFINISHED) return false
        if (words.size >= 3) return true
        return false
    }
}
