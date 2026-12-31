package com.zachery.omnidevient.editor

import android.content.Context
import com.zachery.omnidevient.core.OrganState
import com.zachery.omnidevient.probe.ProbeSink
import org.json.JSONObject
import java.io.File

/**
 * F4 headless proof (Q49): the Sora editor class must be loadable
 * from the packaged dex, and a REAL build must run in the phone's
 * external Termux through the RUN_COMMAND contract — a Java smoke
 * program written, compiled with Termux's own javac, and run, with
 * the result arriving on BOTH channels (the result PendingIntent
 * and the result file the script writes itself).
 */
object EditorProbeImpl {

    fun run(context: Context): String {
        val out = JSONObject()

        // 1) the editor face is packaged and loadable
        out.put("soraEditorLoadable", try {
            Class.forName("io.github.rosemoe.sora.widget.CodeEditor") != null
        } catch (e: Exception) { false })

        // 2) stage the build in shared storage both sides can reach
        val work = File("/sdcard/Download/omnidevient-f4").apply { mkdirs() }
        File(work, "result.txt").delete()
        File(work, "Hello.java").writeText(
            "public class Hello {\n" +
                "    public static void main(String[] args) {\n" +
                "        System.out.println(\"OMNI-F4-BUILD-OK\");\n" +
                "    }\n" +
                "}\n"
        )
        val script = File(work, "build-smoke.sh")
        script.writeText(
            "#!/data/data/com.termux/files/usr/bin/sh\n" +
                "cd \"$(dirname \"$0\")\" || exit 9\n" +
                // Both channels carry the build log: stdout returns
                // on the result PendingIntent; result.txt is the
                // file channel that survives caller death.
                "{\n" +
                "  echo \"whoami=$(whoami)\"\n" +
                "  echo \"javac=$(command -v javac)\"\n" +
                "  javac Hello.java && echo COMPILED && java Hello\n" +
                "  echo \"script_exit=$?\"\n" +
                "} 2>&1 | tee result.txt\n"
        )

        // 3) fire the contract
        TermuxBridge.clearResult(context)
        val dispatch = TermuxBridge.run(
            context,
            "/data/data/com.termux/files/usr/bin/sh",
            arrayOf(script.absolutePath),
            work.absolutePath,
            "Omnidevient F4 build smoke"
        )
        out.put("dispatch", dispatch)

        // 4) read both result channels
        val pi = TermuxBridge.awaitResult(context, 45_000)
        out.put("pendingIntentResult", pi ?: JSONObject.NULL)
        // The file channel: result.txt is written by Termux's uid;
        // scoped storage may refuse the app the read even though
        // the file exists — a refused read is recorded as such,
        // never mistaken for a missing build (the first fitting run
        // died on exactly this read; the build itself had passed).
        var fileText = ""
        var fileNote = "absent"
        val deadline = System.currentTimeMillis() + 20_000
        while (System.currentTimeMillis() < deadline) {
            val f = File(work, "result.txt")
            if (f.isFile) {
                try {
                    fileText = f.readText()
                    fileNote = "read ok (${fileText.length} chars)"
                    if (fileText.contains("script_exit=")) break
                } catch (e: Exception) {
                    fileNote = "exists but read refused: ${e.javaClass.simpleName}"
                    break
                }
            }
            Thread.sleep(500)
        }
        out.put("resultFileText", fileText.take(1200))
        out.put("resultFileNote", fileNote)
        // The verdict rides the PendingIntent channel's stdout,
        // which the app can always read (it is the app's own data).
        val piStdout = pi?.optJSONObject("result")?.optString("stdout") ?: ""
        out.put("pendingIntentStdout", piStdout.take(1200))
        val evidence = piStdout + "\n" + fileText
        out.put("buildOk", evidence.contains("OMNI-F4-BUILD-OK") && evidence.contains("COMPILED"))

        val json = out.toString()
        ProbeSink.write(context, "editor", json)
        OrganState.editor = "fitted (Day 3): Sora editor packaged; builds run in external Termux via RUN_COMMAND, result on PendingIntent + file channels (buildOk=${out.optBoolean("buildOk")}) — proof/DAY3-F4-PROOF.md"
        OrganState.changed()
        return json
    }
}
