package com.zachery.omnidevient.core

import java.util.concurrent.CopyOnWriteArrayList

/** The hub heart's link state, in plain words the face can show. */
enum class LinkState { UNPROVISIONED, LINK_DOWN, REGISTERING, LIVE, AUTH_FAILED }

/**
 * The being's shared state — the one place the engine writes and the
 * face reads. Volatile fields + a tiny listener set; no framework
 * types, so the shape stays testable and the face stays honest:
 * whatever is shown on screen is exactly what stands here.
 */
object BeingState {
    @Volatile var link: LinkState = LinkState.LINK_DOWN
    @Volatile var heartbeats: Long = 0
    @Volatile var lastHeartbeatMs: Long = 0
    @Volatile var lastBeatResult: String = "no heartbeat yet"
    @Volatile var plainError: String? = null

    /**
     * A deep-tier answer waiting to surface in the conversation
     * (set only by DeepQueue's surfacer, after its DELIVERED line
     * is durable; cleared only by its consumer — the face or
     * CallSession — so it is spoken/shown exactly once).
     */
    @Volatile var pendingDeep: String? = null

    /**
     * A Sense radial result waiting to surface in the conversation
     * (set only by SenseActions.deliver; cleared only by the face,
     * so it is shown exactly once — same discipline as pendingDeep).
     */
    @Volatile var pendingSense: String? = null

    private val listeners = CopyOnWriteArrayList<() -> Unit>()

    fun addListener(l: () -> Unit) { listeners.add(l) }
    fun removeListener(l: () -> Unit) { listeners.remove(l) }

    fun changed() {
        for (l in listeners) {
            try { l() } catch (e: Exception) { /* a broken listener never breaks the heart */ }
        }
    }
}
