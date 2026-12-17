package com.mooslabs.url2server

import android.app.Activity
import android.app.AlertDialog
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.*
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ServerEditActivity : Activity() {
    private var existing: Server? = null
    private lateinit var protocolSpinner: Spinner
    private lateinit var nameField: EditText
    private lateinit var hostField: EditText
    private lateinit var portField: EditText
    private lateinit var userField: EditText
    private lateinit var passField: EditText
    private lateinit var pathField: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0)
        existing = if (id > 0) Store(this).server(id) else null
        val s = existing ?: Server()

        protocolSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@ServerEditActivity,
                android.R.layout.simple_spinner_dropdown_item,
                Protocol.values().map { it.label })
            setSelection(s.protocol.ordinal)
            onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
                override fun onItemSelected(p: AdapterView<*>?, v: View?, pos: Int, i: Long) {
                    val proto = Protocol.values()[pos]
                    val cur = portField.text.toString().toIntOrNull()
                    if (cur == null || Protocol.values().any { it.defaultPort == cur })
                        portField.setText(proto.defaultPort.toString())
                }
                override fun onNothingSelected(p: AdapterView<*>?) {}
            }
        }
        nameField = editText("Name (e.g. Home router)").apply { setText(s.name) }
        hostField = editText("Server (host or IP)").apply { setText(s.host) }
        portField = editText("Port", InputType.TYPE_CLASS_NUMBER).apply { setText(s.port.toString()) }
        userField = editText("Username").apply { setText(s.username) }
        passField = editText("Password",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            .apply { setText(s.password) }
        pathField = editText("Path").apply { setText(s.path) }

        val scanBtn = btn("Scan") { scan() }
        val browseBtn = btn("Browse") { browse() }
        val saveBtn = btn("Save") { save() }
        val cancelBtn = btn("Cancel") { finish() }

        val col = vbox(
            textView(if (existing == null) "Add server" else "Edit server", 20f, bold = true),
            textView("Protocol"), protocolSpinner,
            nameField,
            hbox(hostField.apply { layoutParams = weight() }, scanBtn),
            portField, userField, passField,
            hbox(pathField.apply { layoutParams = weight() }, browseBtn),
            hbox(saveBtn.apply { layoutParams = weight() },
                cancelBtn.apply { layoutParams = weight() })
        ).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun collect(): Server = Server(
        id = existing?.id ?: 0,
        name = nameField.text.toString().trim(),
        protocol = Protocol.values()[protocolSpinner.selectedItemPosition],
        host = hostField.text.toString().trim(),
        port = portField.text.toString().toIntOrNull() ?: 0,
        username = userField.text.toString().trim(),
        password = passField.text.toString(),
        path = pathField.text.toString().trim().ifEmpty { "/" }
    )

    private fun save() {
        val s = collect()
        if (s.host.isEmpty() || s.port !in 1..65535) {
            info("Connection failed", "Error: enter a valid server and port."); return
        }
        if (s.name.isEmpty()) s.name = s.host
        val spinner = AlertDialog.Builder(this).setTitle("Testing connection…")
            .setView(ProgressBar(this)).setCancelable(false).create()
        spinner.show()
        thread {
            val client = clientFor(s)
            val result = runCatching { client.probe() }
            client.close()
            runOnUiThread {
                spinner.dismiss()
                if (result.isSuccess) {
                    s.supportsResume = result.getOrNull()
                    Store(this).saveServer(s)
                    Toast.makeText(this, "Saved" +
                        if (s.supportsResume == true) " (resume supported)"
                        else " (no resume — fallback mode)", Toast.LENGTH_LONG).show()
                    finish()
                } else {
                    AlertDialog.Builder(this).setTitle("Connection failed")
                        .setMessage("Error: ${result.exceptionOrNull()?.message}")
                        .setPositiveButton("OK", null).show()
                }
            }
        }
    }

    private fun browse() {
        val s = collect()
        if (s.host.isEmpty()) { info("Browse", "Enter the server first."); return }
        val spinner = AlertDialog.Builder(this).setTitle("Loading…")
            .setView(ProgressBar(this)).setCancelable(false).create()
        spinner.show()
        thread {
            val client = clientFor(s)
            val result = runCatching { client.listDirs(s.path) }
            client.close()
            runOnUiThread {
                spinner.dismiss()
                if (result.isFailure) {
                    info("Connection failed", "Error: ${result.exceptionOrNull()?.message}")
                    return@runOnUiThread
                }
                val dirs = result.getOrNull() ?: emptyList()
                val items = (listOf("..") + dirs).toTypedArray()
                AlertDialog.Builder(this).setTitle(s.path)
                    .setItems(items) { _, which ->
                        val picked = items[which]
                        pathField.setText(
                            if (picked == "..") s.path.trimEnd('/').substringBeforeLast('/', "/")
                                .ifEmpty { "/" }
                            else joinPath(s.path, picked))
                    }
                    .setNegativeButton("Close", null).show()
            }
        }
    }

    private fun scan() {
        val wm = applicationContext.getSystemService(WifiManager::class.java)
        @Suppress("DEPRECATION") val ipInt = wm?.connectionInfo?.ipAddress ?: 0
        if (ipInt == 0) { info("Scan", "Not connected to Wi-Fi."); return }
        val base = "${ipInt and 0xff}.${ipInt shr 8 and 0xff}.${ipInt shr 16 and 0xff}."
        val spinner = AlertDialog.Builder(this).setTitle("Scanning $base* …")
            .setView(ProgressBar(this)).setCancelable(false).create()
        spinner.show()
        thread {
            val found = mutableListOf<Pair<String, Int>>()
            val pool = Executors.newFixedThreadPool(64)
            val futures = (1..254).flatMap { i ->
                listOf(21, 445, 22).map { port ->
                    pool.submit {
                        runCatching {
                            Socket().use { it.connect(InetSocketAddress(base + i, port), 400) }
                            synchronized(found) { found.add(base + i to port) }
                        }
                    }
                }
            }
            futures.forEach { runCatching { it.get() } }
            pool.shutdown()
            runOnUiThread {
                spinner.dismiss()
                if (found.isEmpty()) { info("Scan", "No FTP/SMB/SFTP servers found on this network."); return@runOnUiThread }
                val labels = found.sortedBy { it.first }.map {
                    "${it.first}  (${when (it.second) { 21 -> "FTP"; 445 -> "SMB"; else -> "SFTP" }} :${it.second})"
                }.toTypedArray()
                AlertDialog.Builder(this).setTitle("Found servers")
                    .setItems(labels) { _, which ->
                        val (host, port) = found.sortedBy { it.first }[which]
                        hostField.setText(host); portField.setText(port.toString())
                        protocolSpinner.setSelection(
                            when (port) { 21 -> 0; 445 -> 1; else -> 2 })
                    }
                    .setNegativeButton("Close", null).show()
            }
        }
    }
}
