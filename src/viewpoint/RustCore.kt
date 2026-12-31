package com.zachery.omnidevient.viewpoint

/**
 * JNI bridge to the Rust core (rust/omni-core, libomni_core.so).
 * Rust owns filter/readback/layout/monitor state machines;
 * Kotlin ViewpointCore is the fallback if the .so cannot load —
 * the surface never dies because a native lib did.
 */
object RustCore {
    @Volatile var loaded: Boolean = false
        private set

    init {
        loaded = try {
            System.loadLibrary("omni_core")
            true
        } catch (e: Throwable) {
            false
        }
    }

    private external fun nativeFilterMatch(haystack: String, query: String): Boolean
    private external fun nativeReadbackVerdict(staged: String, reread: String): String
    private external fun nativeLayoutMove(orderCsv: String, id: String, delta: Int): String
    private external fun nativeMonitorLine(
        category: String, count: Int, selected: String, clock: String, extra: String
    ): String

    fun filterMatch(haystack: String, query: String): Boolean =
        if (loaded) try { nativeFilterMatch(haystack, query) }
        catch (e: Throwable) { ViewpointCore.filter(
            listOf(ViewpointCore.PickItem("", haystack, "", "", "", "")), query).isNotEmpty() }
        else query.split(Regex("\\s+")).all { it.isEmpty() || haystack.lowercase().contains(it.lowercase()) }

    fun readbackVerdict(staged: String, reread: String): String =
        if (loaded) try { nativeReadbackVerdict(staged, reread) }
        catch (e: Throwable) { ViewpointCore.readbackVerdict(staged, reread) }
        else ViewpointCore.readbackVerdict(staged, reread)

    /** Returns "newOrder|MOVED id" or "order|EDGE ..." / "order|ERROR ...". */
    fun layoutMove(orderCsv: String, id: String, delta: Int): String =
        if (loaded) try { nativeLayoutMove(orderCsv, id, delta) }
        catch (e: Throwable) { kotlinLayoutMove(orderCsv, id, delta) }
        else kotlinLayoutMove(orderCsv, id, delta)

    private fun kotlinLayoutMove(orderCsv: String, id: String, delta: Int): String {
        val order = orderCsv.split(",").filter { it.isNotEmpty() }.toMutableList()
        val idx = order.indexOf(id)
        if (idx < 0) return "$orderCsv|ERROR unknown panel $id"
        val target = idx + delta
        if (target !in order.indices) return "$orderCsv|EDGE $id already at the edge — nothing moved."
        val tmp = order[idx]; order[idx] = order[target]; order[target] = tmp
        return order.joinToString(",") + "|MOVED $id"
    }

    fun monitorLine(category: String, count: Int, selected: String, clock: String, extra: String): String =
        if (loaded) try { nativeMonitorLine(category, count, selected, clock, extra) }
        catch (e: Throwable) { ViewpointCore.monitorLine(category, count, selected, clock, extra) }
        else ViewpointCore.monitorLine(category, count, selected, clock, extra)
}
