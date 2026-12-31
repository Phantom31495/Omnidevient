package com.zachery.omnidevient.core

import java.util.concurrent.CopyOnWriteArrayList

/**
 * Day 2 organ state — the one place each organ writes its true state
 * and the face reads it. Every summary is set only from a real device
 * observation (a probe run, a readback, a service state), never from
 * intention. Mirrors BeingState's shape; kept separate so the Day 1
 * heart state stays exactly as proven.
 */
object OrganState {
    // v2.8.0 reword (Zachary's feedback round): the defaults are
    // written in plain words — what the part does and whether it
    // is on. Proof files, build codes and rung letters are
    // metadata; they live in the proof ledger, not on the face.
    // Probes still overwrite these with live device evidence.
    @Volatile var authority: String = "On — Omni can act with checks, and every act is read back. The highest level (phone owner) waits for the crown."
    @Volatile var broker: String = "On — Omni's background shell is live. It can restart itself after the first pairing, which is yours to approve."
    @Volatile var door: String = "Voice, touch, notices and gestures can reach Omni; some ways in are still being fitted."
    @Volatile var voice: String = "On — the microphone is held steady, no strobing."
    @Volatile var pipeline: String = "On — answers are put together and checked before they are spoken. How boldly Omni acts on its own waits for your word."
    @Volatile var hands: String = "On — Omni can work on its own private screen, and read screens by sight and text together."
    @Volatile var gestures: String = "On for Omni's own screen. Gestures on your real screen wait for your word."
    @Volatile var routines: String = "On — routines queue safely, retry, and ask before anything once-only."
    @Volatile var editor: String = "On — the code editor is fitted; builds run in Termux."
    @Volatile var console: String = "On — behind the hidden gate (five taps on the title)."
    @Volatile var dashboard: String = "On — these pages; every setting here applies, reads back, and can be undone."
    @Volatile var shizuku: String = "Off — no Shizuku server is attached yet. Open Shizuku+ and tap Start; Omni's own broker lane is separate and unaffected."
    @Volatile var modules: String = "On — the module manager is fitted. Only modules signed by the house key (or a signer you added) can load; none are loaded until you turn one on in the Forge."

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    fun changed() {
        BeingState.changed()
        for (l in listeners) {
            try { l() } catch (e: Exception) { /* a broken listener never breaks an organ */ }
        }
    }
}
