package com.zachery.omnidevient.editor

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import io.github.rosemoe.sora.widget.CodeEditor
import java.io.File

/**
 * F4 — the editor face (Q30): a real code editor inside the being
 * (Sora CodeEditor), opening on a scratch Kotlin file in the being's
 * own files. Every button is a smart command: it names the exact
 * act it performs — save the file, or run the build in the phone's
 * Termux through the RUN_COMMAND contract and show the result.
 */
class EditorActivity : Activity() {

    private lateinit var editor: CodeEditor
    private lateinit var status: TextView
    private val main = Handler(Looper.getMainLooper())

    private fun scratchFile(): File =
        File(filesDir, "scratch").apply { mkdirs() }.resolve("Main.kt")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // F4's Termux leg needs the RUN_COMMAND runtime permission
        // (dangerous-level, defined by Termux). Ask for it here, on
        // the face that uses it; the broker of record is the grant
        // visible in Termux's own permission state.
        if (checkSelfPermission("com.termux.permission.RUN_COMMAND") !=
            android.content.pm.PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf("com.termux.permission.RUN_COMMAND"), 44)
        }
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        status = TextView(this).apply {
            textSize = 13f
            text = "Editor — ${scratchFile().absolutePath}"
            setPadding(16, 12, 16, 8)
        }
        root.addView(status)

        editor = CodeEditor(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f
            )
            val f = scratchFile()
            setText(
                if (f.isFile) f.readText()
                else "// Omnidevient scratch file — edit me, save me, build me.\nfun main() {\n    println(\"hello from inside the being\")\n}\n"
            )
        }
        root.addView(editor)

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val save = Button(this).apply {
            text = "Save scratch file"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                scratchFile().writeText(editor.text.toString())
                status.text = "Saved ${scratchFile().length()} bytes — readback: ${scratchFile().readText().length} chars"
            }
        }
        row.addView(save)
        val build = Button(this).apply {
            text = "Build smoke test in Termux"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                status.text = "Build dispatched to Termux…"
                Thread {
                    val json = EditorProbeImpl.run(this@EditorActivity)
                    main.post { status.text = "Termux build result: ${json.take(400)}" }
                }.start()
            }
        }
        row.addView(build)
        root.addView(row)
        setContentView(root)
    }

    override fun onDestroy() {
        try { editor.release() } catch (e: Exception) { }
        super.onDestroy()
    }
}
