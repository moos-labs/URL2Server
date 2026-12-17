package com.mooslabs.url2server

import android.content.Intent
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.TextInputLayout

/**
 * Add-file dialog (Material 3, 24dp shape). [allowAddServer]=false from
 * share sheet. [onAddServer] opens the add-server screen; caller
 * reopens this dialog with the new server preselected when it returns.
 * Buttons: Cancel (text) · After Active (tonal) · Start (filled).
 */
fun AppCompatActivity.showAddDialog(
    prefillUrl: String = "",
    allowAddServer: Boolean = true,
    preselectServerId: Long = 0,
    onAddServer: ((String) -> Unit)? = null,
    onDone: (() -> Unit)? = null
) {
    val servers = Store(this).servers()
    if (servers.isEmpty()) {
        // No fake "(no servers)" entry: route to add-server, or explain.
        var emptyDlg: androidx.appcompat.app.AlertDialog? = null
        val body = vbox(
            hbox(iconDisc(R.drawable.ic_server),
                vbox(text("Add a server first", Type.titleLarge),
                    text("Files stream to a server you own — add one to continue.",
                        Type.bodySmall,
                        com.google.android.material.R.attr.colorOnSurfaceVariant))
                    .apply { layoutParams = weight(); setPadding(dp(14), 0, 0, 0) }),
            hbox(View(this).apply { layoutParams = weight() },
                textBtn(if (allowAddServer) "Cancel" else "Close") {
                    emptyDlg?.dismiss(); onDone?.invoke() },
                if (allowAddServer) btn("Add server") {
                    emptyDlg?.dismiss(); onAddServer?.invoke(prefillUrl) }
                    .apply { layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
                        .apply { leftMargin = dp(8) } }
                else View(this))
                .apply { setPadding(0, dp(16), 0, 0) }
        ).apply { setPadding(dp(24), dp(24), dp(24), dp(20)) }
        emptyDlg = materialDialog().setView(body)
            .setOnCancelListener { onDone?.invoke() }.create()
        emptyDlg.show()
        return
    }
    val urlField = textField("File URL", InputType.TYPE_TEXT_VARIATION_URI,
        R.drawable.ic_link).apply { setFieldText(prefillUrl) }

    val names = servers.map { it.name.ifEmpty { it.host } }.toMutableList()
    if (allowAddServer) names.add("Add server…")
    if (names.isEmpty()) names.add("(no servers)")

    val (serverField, dropdown) = dropdownField("Server", R.drawable.ic_server)
    dropdown.setAdapter(ArrayAdapter(this,
        android.R.layout.simple_dropdown_item_1line, names))
    var dlg: androidx.appcompat.app.AlertDialog? = null
    var selectedPos = servers.indexOfFirst { it.id == preselectServerId }
        .takeIf { it >= 0 } ?: 0
    dropdown.setText(names.getOrElse(selectedPos) { names.first() }, false)
    dropdown.setOnItemClickListener { _, _, pos, _ ->
        selectedPos = pos
        if (allowAddServer && pos == servers.size) {
            dlg?.dismiss()
            onAddServer?.invoke(urlField.fieldText().trim())
        }
    }

    val header = hbox(
        iconDisc(R.drawable.ic_download),
        vbox(
            text("Add file", Type.titleLarge),
            text("Streams to your server, nothing stored here",
                Type.bodySmall,
                com.google.android.material.R.attr.colorOnSurfaceVariant)
        ).apply { layoutParams = weight(); setPadding(dp(14), 0, 0, 0) }
    ).apply { setPadding(0, 0, 0, dp(12)) }

    fun compact(b: com.google.android.material.button.MaterialButton) = b.apply {
        minWidth = 0; setPadding(dp(12), 0, dp(12), 0)
    }
    val buttons = hbox(
        compact(textBtn("Cancel") { dlg?.dismiss(); onDone?.invoke() }),
        View(this).apply { layoutParams = weight() },
        compact(tonalBtn("After Active") {
            dlg?.let { handleAdd(urlField.fieldText().trim(), selectedPos,
                servers, queued = true, it, onDone) } }),
        compact(btn("Start") {
            dlg?.let { handleAdd(urlField.fieldText().trim(), selectedPos,
                servers, queued = false, it, onDone) } })
            .apply { layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
                .apply { leftMargin = dp(8) } }
    ).apply {
        gravity = Gravity.CENTER_VERTICAL
        setPadding(0, dp(16), 0, 0)
    }

    val layout = vbox(header, urlField, serverField, buttons)
        .apply { setPadding(dp(24), dp(24), dp(24), dp(20)) }
    dlg = materialDialog().setView(layout)
        .setOnCancelListener { onDone?.invoke() }
        .create()
    dlg.show()
}

private fun AppCompatActivity.handleAdd(
    url: String, pos: Int, servers: List<Server>, queued: Boolean,
    dlg: androidx.appcompat.app.AlertDialog, onDone: (() -> Unit)?
) {
    if (servers.isEmpty() || pos !in servers.indices) {
        Toast.makeText(this, "Add a server first", Toast.LENGTH_LONG).show(); return
    }
    if (!url.startsWith("http://") && !url.startsWith("https://")) {
        Toast.makeText(this, "Enter a valid http(s) URL", Toast.LENGTH_LONG).show(); return
    }
    val store = Store(this)
    val t = Transfer(url = url, serverId = servers[pos].id,
        state = if (queued) TState.QUEUED else TState.RUNNING)
    t.id = store.saveTransfer(t)
    dlg.dismiss()
    if (queued) Engine.maybeStartQueued(this)
    else { Engine.startService(this); Engine.start(this, t) }
    Engine.notifyChanged()
    onDone?.invoke()
}

class ShareActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        val url = Regex("https?://\\S+").find(text)?.value ?: text.trim()
        showAddDialog(prefillUrl = url, allowAddServer = false) { finish() }
    }
}
