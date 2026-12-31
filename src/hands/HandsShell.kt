package com.zachery.omnidevient.hands

import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * OMNI HANDS SHELL — exec discipline absorbed from kr.scin.rishmcp
 * v0.5.0 (MIT, turin.my; mechanism record
 * ~/workspace/your_files/rishmcp-insides-2026-12-23.md, absorb
 * report rishmcp-re-absorb-2026-12-23.md). Their one job done
 * plainly: stdin closed, stdout/stderr drained on two threads (no
 * pipe deadlock), each stream capped 256 KB with a truncated flag
 * instead of an error, timeout default 60 s / max 600 s,
 * destroyForcibly on timeout, code -1 on timeout/backend-down
 * instead of silence. House differences kept: this organ is pure
 * process discipline — privilege (BrokerLane/ShizukuGate), approval
 * and redaction stay in HandsTools/HandsRelay; no unrestricted
 * shell is exposed by this file, and no default third-party relay
 * exists anywhere in Omni.
 *
 * Grade: PARTIAL — host-proven (tests/HandsShellTest.kt), on-phone
 * proof owed at idle foreground. Host proof never raises to EXACT.
 */
object HandsShell {

    const val CAP_BYTES = 256 * 1024
    const val DEFAULT_TIMEOUT_MS = 60_000L
    const val MAX_TIMEOUT_MS = 600_000L

    data class Result(
        val code: Int,
        val stdout: String,
        val stderr: String,
        val truncated: Boolean,
        val durationMs: Long
    ) {
        val ok: Boolean get() = code == 0
        /** Wire shape identical to the absorbed result frame. */
        fun toFrameJson(reqId: String): String =
            "{\"type\":\"result\",\"reqId\":\"$reqId\",\"code\":$code," +
            "\"truncated\":$truncated,\"durationMs\":$durationMs}"
    }

    /** Drain one stream to the cap; keep draining past it so the
     *  child never blocks on a full pipe (their discipline). */
    private class Drain(private val input: InputStream) : Thread("hands-shell-drain") {
        @Volatile var text: String = ""
        @Volatile var truncated: Boolean = false
        override fun run() {
            val buf = ByteArray(8192)
            val kept = java.io.ByteArrayOutputStream()
            try {
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    val room = CAP_BYTES - kept.size()
                    if (room > 0) kept.write(buf, 0, minOf(n, room))
                    if (n > room) truncated = true
                }
            } catch (e: Exception) {
                // Stream closed by destroyForcibly — keep what we have.
                truncated = truncated || kept.size() >= CAP_BYTES
            }
            text = String(kept.toByteArray(), Charsets.UTF_8)
        }
    }

    /**
     * Run [argv] with the absorbed discipline. Backend-down and
     * timeout both return code -1 with the reason on stderr —
     * never silence, never a hang past timeoutMs.
     */
    fun exec(argv: List<String>, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Result {
        val start = System.currentTimeMillis()
        val bounded = timeoutMs.coerceIn(1_000L, MAX_TIMEOUT_MS)
        val proc = try {
            ProcessBuilder(argv).start()
        } catch (e: Exception) {
            return Result(-1, "", "shell backend unavailable: ${e.message}",
                false, System.currentTimeMillis() - start)
        }
        runCatching { proc.outputStream.close() } // stdin closed
        val outDrain = Drain(proc.inputStream).apply { isDaemon = true; start() }
        val errDrain = Drain(proc.errorStream).apply { isDaemon = true; start() }
        val finished = try {
            proc.waitFor(bounded, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt(); false
        }
        val code: Int
        var note = ""
        if (!finished) {
            proc.destroyForcibly()
            runCatching { proc.waitFor(2, TimeUnit.SECONDS) }
            code = -1
            note = "timeout after ${bounded}ms; process killed"
        } else {
            code = proc.exitValue()
        }
        outDrain.join(2_000); errDrain.join(2_000)
        val stderr = if (note.isEmpty()) errDrain.text
            else (errDrain.text + if (errDrain.text.isEmpty()) note else "\n$note")
        return Result(code, outDrain.text, stderr,
            outDrain.truncated || errDrain.truncated,
            System.currentTimeMillis() - start)
    }

    /** `sh -c` form, same as the absorbed app's ShellUserService. */
    fun execShell(cmd: String, timeoutMs: Long = DEFAULT_TIMEOUT_MS): Result =
        exec(listOf("sh", "-c", cmd), timeoutMs)
}
