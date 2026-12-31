package com.zachery.omnidevient.console

import android.app.Activity
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.widget.Button
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * F5 — the console face. Reached only through the hidden gate on
 * the main face (Q46). A command line, a Run button labeled with
 * what it does, and the output of every run, kept on screen.
 */
class ConsoleActivity : Activity() {

    private lateinit var output: TextView
    private lateinit var input: AutoCompleteTextView
    private val main = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val title = TextView(this).apply {
            text = "Omnidevient console — every command runs through the being's own lanes"
            textSize = 14f
            setPadding(16, 12, 16, 8)
        }
        root.addView(title)
        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }
        output = TextView(this).apply {
            textSize = 13f
            text = "Type 'help' and run it.\n"
            setPadding(16, 8, 16, 8)
        }
        scroll.addView(output)
        root.addView(scroll)
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        input = AutoCompleteTextView(this).apply {
            hint = "command"
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, input) { com.zachery.omnidevient.commands.Catalog.COMMANDS.map { c -> c.name } }
        row.addView(input)
        val run = Button(this).apply {
            text = "Run command"
            setOnClickListener {
                val line = input.text.toString().trim()
                if (line.isEmpty()) return@setOnClickListener
                input.text.clear()
                output.append("> $line\n")
                Thread {
                    val result = ConsoleEngine.execute(this@ConsoleActivity, line)
                    main.post { output.append(result + "\n") }
                }.start()
            }
        }
        row.addView(run)
        root.addView(row)
        setContentView(root)
    }
}
