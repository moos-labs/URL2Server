package com.mooslabs.url2server

import android.content.Intent
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout

/**
 * Add-file dialog (Material 3). [allowAddServer]=false from share sheet.
 * [onAddServer] opens the add-server screen; caller reopens this dialog
 * with the new server preselected when it returns.
 */
fun AppCompatActivity.showAddDialog(
    prefillUrl: String = "",
    allowAddServer: Boolean = true,
    preselectServerId: Long = 0,
    onAddServer: ((String) -> Unit)? = null,
    onDone: (() -> Unit)? = null
) {
    val servers = Store(this).servers()
    val urlField = textField("URL", InputType.TYPE_TEXT_VARIATION_URI)
        .apply { setFieldText(prefillUrl) }

    val names = servers.map { it.name.ifEmpty { it.host } }.toMutableList()
    if (allowAddServer) names.add("Add server…")
    if (names.isEmpty()) names.add("(no servers)")

    val dropdown = AutoCompleteTextView(this).apply {
        setAdapter(ArrayAdapter(this@showAddDialog,
            android.R.layout.simple_dropdown_item_1line, names))
        inputType = InputType.TYPE_NULL
        keyListener = null
    }
    val serverField = TextInputLayout(this, null,
        com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        hint = "Server"
        endIconMode = TextInputLayout.END_ICON_DROPDOWN_MENU
        addView(dropdown)
    }
    var dlg: androidx.appcompat.app.AlertDialog? = null
    var selectedPos = servers.indexOfFirst { it.id == preselectServerId }
        .takeIf { it >= 0 } ?: 0
    dropdown.setText(names.getOrElse(selectedPos) { names.first() }, false)
    dropdown.setOnItemClickListener { _, _, pos, _ ->
        selectedPos = pos
        if (allowAddServer && pos == servers.size) {
            // Bug fix: this used to do nothing. Open add-server and let
            // the caller reopen us with the new server selected.
            dlg?.dismiss()
            onAddServer?.invoke(urlField.fieldText().trim())
        }
    }

    val layout = vbox(urlField, serverField)
        .apply { setPadding(dp(20), dp(8), dp(20), 0) }
    dlg = MaterialAlertDialogBuilder(this).setTitle("Add file").setView(layout)
        .setPositiveButton("Start", null)
        .setNeutralButton("After Active", null)
        .setNegativeButton("Cancel") { _, _ -> onDone?.invoke() }
        .setOnCancelListener { onDone?.invoke() }
        .create()
    dlg.setOnShowListener {
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE)
            .setOnClickListener {
                handleAdd(urlField.fieldText().trim(), selectedPos, servers,
                    queued = false, dlg, onDone)
            }
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL)
            .setOnClickListener {
                handleAdd(urlField.fieldText().trim(), selectedPos, servers,
                    queued = true, dlg, onDone)
            }
    }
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
