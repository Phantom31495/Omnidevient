package com.zachery.omnidevient.crown

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.AutoCompleteTextView
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import com.zachery.omnidevient.face.Glass
import com.zachery.omnidevient.face.Palette
import com.zachery.omnidevient.face.Themes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * CrownActivity — the crown room (Hands → Crown). Three acts,
 * all Zachary's:
 *  1. See who holds the crown + transfer-back preflight (live).
 *  2. Transfer the crown back to Ziggster Assist — guarded
 *     exactly like ZA's original: consequences dialog → arm
 *     switch (default OFF) → final button. The single call site
 *     of CrownTransferBack.transfer in the whole app.
 *  3. Lending: allowlist (empty by default), add a client with
 *     its cert captured live, revoke in one tap, read the ledger,
 *     run the default-deny self-test.
 * Liquid-glass tokens only (Themes/Glass); no invented colours.
 */
class CrownActivity : Activity() {

    private lateinit var palette: Palette
    private lateinit var body: LinearLayout
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        palette = Themes.current(this)
        val scroll = ScrollView(this).apply { background = Glass.backdrop(palette) }
        body = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(40))
        }
        scroll.addView(body)
        setContentView(scroll)
        render()
    }

    override fun onResume() {
        super.onResume()
        if (::body.isInitialized) render()
    }

    private fun render() {
        body.removeAllViews()
        body.addView(head("The crown", 26f))
        body.addView(text(
            "Omnidevient holds Device Owner on this phone. From here you can " +
                "lend single powers to apps you choose, case by case, and — " +
                "only through the guarded steps below — hand the crown back " +
                "to Ziggster Assist. Nothing here runs by itself."
        ))

        // ---- transfer-back ----
        body.addView(head("Hand the crown back", 19f))
        val preflightView = text("Reading the live preflight…")
        body.addView(preflightView)
        val last = CrownTransferBack.readLastResult(this)
        if (last != null) {
            body.addView(text("Last transfer-back record:"))
            body.addView(mono(last))
        }
        val transferBtn = Button(this).apply {
            text = "Transfer Device Owner to Ziggster Assist…"
            tag = "glass-danger"
            minHeight = dp(56)
            isEnabled = false
            setOnClickListener { guardDialogOne() }
        }
        body.addView(transferBtn)
        Thread {
            val pre = CrownTransferBack.preflight(this)
            ui.post {
                preflightView.text = pre.render()
                transferBtn.isEnabled = pre.ready
                if (!pre.ready) {
                    transferBtn.text = "Transfer back — not ready (see preflight above)"
                }
            }
        }.start()

        // ---- lending ----
        body.addView(head("Lending — powers for chosen apps", 19f))
        body.addView(text(
            "An app on this list may ask Omni to use single Device Owner " +
                "powers for it: ask status, hide or suspend an app, lock the " +
                "screen, toggle the camera, block an uninstall. Wipe, password " +
                "changes, uninstall and the crown itself are never lent. " +
                "The list starts empty — empty means every ask is refused."
        ))
        val entries = LendingStore.entries(this)
        if (entries.isEmpty()) {
            body.addView(text("Allowlist: empty. Every lending ask is refused right now."))
        }
        for (entry in entries) {
            body.addView(text(
                "• ${entry.pkg}\n  powers: ${entry.scopes.sorted().joinToString(", ")}\n" +
                    "  cert ${entry.certSha256.take(16)}… · added ${stamp(entry.addedAtEpochMs)}"
            ))
            val revoke = Button(this).apply {
                text = "Revoke ${entry.pkg}"
                tag = "glass-danger"
                minHeight = dp(52)
                setOnClickListener {
                    LendingStore.revoke(this@CrownActivity, entry.pkg)
                    LendingStore.appendLedger(this@CrownActivity, Lending.ledgerLine(
                        System.currentTimeMillis(), "zachary-ui", null, entry.pkg, false, "revoked in Crown screen"))
                    render()
                }
            }
            body.addView(revoke)
        }

        body.addView(head("Add an app", 17f))
        val pkgField = AutoCompleteTextView(this).apply {
            hint = "Package name, e.g. com.example.app"
            setTextColor(palette.text)
            setHintTextColor(palette.muted)
            minHeight = dp(56)
        }
        com.zachery.omnidevient.viewpoint.attachLiveSuggestions(this, pkgField) { com.zachery.omnidevient.viewpoint.LivePicks.packageNames(it) }
        body.addView(pkgField)
        val scopeBoxes = Lending.Op.entries.map { op ->
            CheckBox(this).apply {
                text = "${op.label} (${op.scope})"
                isChecked = op == Lending.Op.QUERY_STATUS
                minHeight = dp(48)
            }.also { body.addView(it) }
        }
        val addResult = text("")
        val addBtn = Button(this).apply {
            text = "Add with cert captured live"
            tag = "glass-primary"
            minHeight = dp(56)
            setOnClickListener {
                val pkg = pkgField.text.toString().trim()
                val scopes = Lending.Op.entries
                    .filterIndexed { i, _ -> scopeBoxes[i].isChecked }
                    .map { it.scope }.toSet()
                when {
                    pkg.isBlank() -> addResult.text = "Type the package name first."
                    scopes.isEmpty() -> addResult.text = "Tick at least one power."
                    !LendingStore.isInstalled(this@CrownActivity, pkg) ->
                        addResult.text = "$pkg is not installed — nothing added."
                    else -> Thread {
                        val cert = LendingStore.certSha256(this@CrownActivity, pkg)
                        ui.post {
                            if (cert == null) {
                                addResult.text = "Could not read $pkg's signing cert — nothing added."
                            } else {
                                confirmAdd(pkg, cert, scopes)
                            }
                        }
                    }.start()
                }
            }
        }
        body.addView(addBtn)
        body.addView(addResult)

        // ---- self-test + ledger ----
        body.addView(head("Proof + ledger", 17f))
        val testResult = text("")
        val testBtn = Button(this).apply {
            text = "Run default-deny self-test"
            minHeight = dp(56)
            setOnClickListener { selfTest(testResult) }
        }
        body.addView(testBtn)
        body.addView(testResult)
        val ledger = LendingStore.ledgerTail(this, 25)
        body.addView(text(if (ledger.isEmpty()) "Ledger: no lending asks yet."
            else "Ledger (newest last):"))
        if (ledger.isNotEmpty()) body.addView(mono(ledger.joinToString("\n") { prettyLedger(it) }))

        Glass.glassify(body, palette)
    }

    private fun confirmAdd(pkg: String, cert: String, scopes: Set<String>) {
        AlertDialog.Builder(this)
            .setTitle("Lend powers to $pkg?")
            .setMessage(
                "Powers: ${scopes.sorted().joinToString(", ")}\n" +
                    "Signing cert (captured live): ${cert.take(32)}…\n\n" +
                    "If that app is ever re-signed with a different key, " +
                    "its asks stop matching and are refused. You can " +
                    "revoke this in one tap, effective on its next ask."
            )
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Add to allowlist") { _, _ ->
                val ok = LendingStore.put(this, Lending.Entry(pkg, cert, scopes, System.currentTimeMillis()))
                LendingStore.appendLedger(this, Lending.ledgerLine(
                    System.currentTimeMillis(), "zachary-ui", null, pkg, ok,
                    "allowlist add scopes=${scopes.sorted().joinToString(",")}"))
                render()
            }
            .show()
    }

    /** Bind our own lending service as an unlisted caller (Omni is
     *  never on its own allowlist) and ask for status: the correct
     *  answer is a refusal, and the refusal must hit the ledger. */
    private fun selfTest(out: TextView) {
        out.text = "Binding the lending service as an unlisted caller…"
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
                Thread {
                    val line = try {
                        val data = Parcel.obtain()
                        val reply = Parcel.obtain()
                        data.writeInterfaceToken(LendingService.DESCRIPTOR)
                        data.writeString(null)
                        data.writeInt(0)
                        service?.transact(Lending.Op.QUERY_STATUS.code, data, reply, 0)
                        reply.readException()
                        val allowed = reply.readInt() != 0
                        val detail = reply.readString() ?: ""
                        data.recycle(); reply.recycle()
                        if (!allowed) "Self-test PASS — unlisted caller refused: $detail"
                        else "Self-test FAIL — unlisted caller was allowed: $detail"
                    } catch (e: Exception) {
                        "Self-test error: ${e.javaClass.simpleName}: ${e.message}"
                    }
                    ui.post {
                        out.text = line
                        try { unbindService(this) } catch (e: Exception) { }
                        render()
                    }
                }.start()
            }
            override fun onServiceDisconnected(name: ComponentName?) { }
        }
        val ok = try {
            bindService(Intent(LendingService.ACTION).setPackage(packageName), conn, Context.BIND_AUTO_CREATE)
        } catch (e: Exception) {
            false
        }
        if (!ok) out.text = "Self-test could not bind the lending service."
    }

    // ---- guarded transfer-back (mirror of ZA's guard sequence) ----

    private fun guardDialogOne() {
        Thread {
            val pre = CrownTransferBack.preflight(this)
            ui.post {
                AlertDialog.Builder(this)
                    .setTitle("Hand the crown back?")
                    .setMessage(
                        "Device Owner moves from Omnidevient to Ziggster Assist " +
                            "(${CrownTransferBack.TARGET_PACKAGE}). Omni's admin " +
                            "deactivates; lending stops; policies persist per " +
                            "platform. The return trip back to Omni uses ZA's " +
                            "own guarded step.\n\n${pre.render()}"
                    )
                    .setNegativeButton("Cancel") { _, _ -> }
                    .setPositiveButton("Continue") { _, _ -> guardDialogTwo() }
                    .show()
            }
        }.start()
    }

    private fun guardDialogTwo() {
        val arm = Switch(this).apply {
            text = "I understand — Omnidevient gives up Device Owner"
            isChecked = false
            setPadding(dp(20), dp(16), dp(20), dp(16))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Arm the transfer")
            .setView(arm)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Transfer the crown now", null)
            .create()
        dialog.setOnShowListener {
            val go = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            go.isEnabled = false
            arm.setOnCheckedChangeListener { _, on -> go.isEnabled = on }
            go.setOnClickListener {
                dialog.dismiss()
                Thread {
                    val result = CrownTransferBack.transfer(this)
                    ui.post {
                        AlertDialog.Builder(this)
                            .setTitle(if (result.transferred) "Crown handed back" else "Crown not moved")
                            .setMessage(result.render())
                            .setPositiveButton("OK") { _, _ -> render() }
                            .show()
                    }
                }.start()
            }
        }
        dialog.show()
    }

    // ---- small view helpers (token-fed, MainActivity manner) ----

    private fun head(s: String, size: Float): TextView = TextView(this).apply {
        text = s
        textSize = size
        setTextColor(palette.text)
        setPadding(0, dp(22), 0, dp(6))
    }

    private fun text(s: String): TextView = TextView(this).apply {
        text = s
        textSize = 16f
        setTextColor(palette.text)
        setPadding(0, dp(4), 0, dp(8))
    }

    private fun mono(s: String): TextView = TextView(this).apply {
        text = s
        textSize = 12.5f
        typeface = android.graphics.Typeface.MONOSPACE
        setTextColor(palette.muted)
        setPadding(0, dp(4), 0, dp(8))
    }

    private fun stamp(epochMs: Long): String =
        SimpleDateFormat("MMM d, h:mm a", Locale.US).format(Date(epochMs))

    private fun prettyLedger(line: String): String {
        val p = line.split("\t")
        if (p.size < 6) return line
        val when_ = p[0].toLongOrNull()?.let { stamp(it) } ?: p[0]
        return "$when_ · ${p[1]} · ${p[2]} · ${p[3]} · ${p[4]} · ${p[5]}"
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
}
