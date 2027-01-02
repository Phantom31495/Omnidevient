package com.zachery.omnidevient.hands

/** Host proof for HandsShell absorbed exec discipline. Plain main,
 *  same style as sibling tests. Run via kotlinc/java on host. */
fun main() {
    var pass = 0
    fun check(name: String, cond: Boolean, detail: String = "") {
        check(cond) { "FAIL $name $detail" }
        pass++; println("PASS $name")
    }
    val id = HandsShell.execShell("echo hello; echo oops >&2; exit 3")
    check("exit code", id.code == 3, "code=${id.code}")
    check("stdout drained", id.stdout.trim() == "hello", id.stdout)
    check("stderr drained", id.stderr.trim() == "oops", id.stderr)
    check("not truncated", !id.truncated)
    check("duration recorded", id.durationMs >= 0)

    // Dual-drain: >pipe-buffer on both streams must not deadlock.
    val big = HandsShell.execShell(
        "head -c 200000 /dev/zero | tr '\\0' a; head -c 200000 /dev/zero | tr '\\0' b >&2",
        30_000)
    check("dual drain no deadlock", big.code == 0 && big.stdout.length == 200_000
        && big.stderr.length == 200_000, "out=${big.stdout.length} err=${big.stderr.length}")

    // Cap: 300 KB stdout kept at 256 KB, truncated flag set, no error.
    val cap = HandsShell.execShell("head -c 300000 /dev/zero | tr '\\0' c", 30_000)
    check("cap 256KB", cap.stdout.length == HandsShell.CAP_BYTES,
        "len=${cap.stdout.length}")
    check("truncated flag", cap.truncated && cap.code == 0)

    // Timeout: code -1, process killed, returns near the bound.
    val t0 = System.currentTimeMillis()
    val slow = HandsShell.execShell("sleep 30", 1_000)
    val elapsed = System.currentTimeMillis() - t0
    check("timeout code -1", slow.code == -1, "code=${slow.code}")
    check("timeout note", slow.stderr.contains("timeout"), slow.stderr)
    check("timeout bounded", elapsed < 6_000, "elapsed=$elapsed")

    // Backend-down: missing binary is code -1, never silence.
    val down = HandsShell.exec(listOf("/nonexistent/binary-xyz"))
    check("backend-down code -1", down.code == -1 &&
        down.stderr.contains("unavailable"), down.stderr)

    // Stdin closed: cat sees EOF immediately.
    val stdin = HandsShell.execShell("cat; echo done", 5_000)
    check("stdin closed", stdin.code == 0 && stdin.stdout.contains("done"))

    println("ALL $pass PASS")
}
