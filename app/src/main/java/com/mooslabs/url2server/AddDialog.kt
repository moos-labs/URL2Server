package com.mooslabs.url2server

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.widget.Toast

/** Add-file dialog. [allowAddServer]=false when invoked from share sheet. */
fun Activity.showAddDialog(prefillUrl: String = "", allowAddServer: Boolean = true,
                           onDone: (() -> Unit)? = null) {
    val store = Store(this)
    val servers = store.servers()
    val urlField = editText("URL").apply { setText(prefillUrl) }
    val names = servers.map { it.name.ifEmpty { it.host } }.toMutableList()
    if (allowAddServer) names.add("Add server…")
    if (names.isEmpty()) names.add("(no servers — add one in Settings)")
    val spinner = Spinner(this).apply {
        adapter = ArrayAdapter(this@showAddDialog, android.R.layout.simple_spinner_dropdown_item, names)
    }
    val layout = vbox(urlField, spinner).apply { setPadding(dp(20), dp(10), dp(20), 0) }
    val dlg = AlertDialog.Builder(this).setTitle("Add file").setView(layout)
        .setPositiveButton("Start", null)
        .setNeutralButton("After Active", null)
        .setNegativeButton("Cancel") { _, _ -> onDone?.invoke() }
        .setOnCancelListener { onDone?.invoke() }
        .create()
    dlg.setOnShowListener {
        dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            handleAdd(urlField.text.toString().trim(), spinner.selectedItemPosition,
                servers, allowAddServer, queued = false, dlg, onDone)
        }
        dlg.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
            handleAdd(urlField.text.toString().trim(), spinner.selectedItemPosition,
                servers, allowAddServer, queued = true, dlg, onDone)
        }
    }
    dlg.show()
}

private fun Activity.handleAdd(url: String, pos: Int, servers: List<Server>,
                               allowAddServer: Boolean, queued: Boolean,
                               dlg: AlertDialog, onDone: (() -> Unit)?) {
    if (allowAddServer && pos == servers.size) {
        dlg.dismiss()
        startActivity(Intent(this, ServerEditActivity::class.java))
        onDone?.invoke(); return
    }
    if (servers.isEmpty()) { Toast.makeText(this, "Add a server first", Toast.LENGTH_LONG).show(); return }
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

class ShareActivity : Activity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        val url = Regex("https?://\\S+").find(text)?.value ?: text.trim()
        showAddDialog(prefillUrl = url, allowAddServer = false) { finish() }
    }
}
