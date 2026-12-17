package com.mooslabs.url2server

import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.InputType
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputLayout
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ServerEditActivity : AppCompatActivity() {
    private var existing: Server? = null
    private lateinit var protocolField: AutoCompleteTextView
    private lateinit var nameField: TextInputLayout
    private lateinit var hostField: TextInputLayout
    private lateinit var portField: TextInputLayout
    private lateinit var userField: TextInputLayout
    private lateinit var passField: TextInputLayout
    private lateinit var pathField: TextInputLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = intent.getLongExtra("id", 0)
        existing = if (id > 0) Store(this).server(id) else null
        val s = existing ?: Server()

        protocolField = AutoCompleteTextView(this).apply {
            setAdapter(ArrayAdapter(this@ServerEditActivity,
                android.R.layout.simple_dropdown_item_1line,
                Protocol.values().map { it.label }))
            inputType = InputType.TYPE_NULL; keyListener = null
            setText(s.protocol.label, false)
            setOnItemClickListener { _, _, pos, _ ->
                val proto = Protocol.values()[pos]
                val cur = portField.fieldText().toIntOrNull()
                if (cur == null || Protocol.values().any { it.defaultPort == cur })
                    portField.setFieldText(proto.defaultPort.toString())
            }
        }
        val protocolLayout = TextInputLayout(this, null,
            com.google.android.material.R.attr.textInputOutlinedStyle).apply {
            hint = "Protocol"
            endIconMode = TextInputLayout.END_ICON_DROPDOWN_MENU
            addView(protocolField)
        }
        nameField = textField("Name (e.g. Home router)").apply { setFieldText(s.name) }
        hostField = textField("Server (host or IP)").apply { setFieldText(s.host) }
        portField = textField("Port", InputType.TYPE_CLASS_NUMBER)
            .apply { setFieldText(s.port.toString()) }
        userField = textField("Username").apply { setFieldText(s.username) }
        passField = textField("Password",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
            .apply { setFieldText(s.password) }
        pathField = textField("Path").apply { setFieldText(Paths.normalizeDir(s.path)) }

        val col = vbox(
            textView(if (existing == null) "Add server" else "Edit server", 22f, bold = true),
            protocolLayout, nameField,
            hbox(hostField.apply { layoutParams = weight() },
                outlinedBtn("Scan") { scan() }),
            portField, userField, passField,
            hbox(pathField.apply { layoutParams = weight() },
                outlinedBtn("Browse") { browse(Paths.normalizeDir(pathField.fieldText())) }),
            hbox(btn("Save") { save() }.apply { layoutParams = weight() },
                outlinedBtn("Cancel") { finish() }.apply { layoutParams = weight() })
        ).apply { setPadding(dp(16), dp(16), dp(16), dp(16)) }
        setContentView(ScrollView(this).apply { addView(col) })
    }

    private fun collect(): Server = Server(
        id = existing?.id ?: 0,
        name = nameField.fieldText().trim(),
        protocol = Protocol.values().firstOrNull { it.label == protocolField.text.toString() }
            ?: Protocol.FTP,
        host = hostField.fieldText().trim(),
        port = portField.fieldText().toIntOrNull() ?: 0,
        username = userField.fieldText().trim(),
        password = passField.fieldText(),
        path = Paths.normalizeDir(pathField.fieldText())
    )

    private fun save() {
        val s = collect()
        if (s.host.isEmpty() || s.port !in 1..65535) {
            info("Connection failed", "Error: enter a valid server and port."); return
        }
        if (s.name.isEmpty()) s.name = s.host
        pathField.setFieldText(s.path)
        val spinner = MaterialAlertDialogBuilder(this).setTitle("Testing connection…")
            .setView(ProgressBar(this).apply { setPadding(dp(24), dp(16), dp(24), dp(16)) })
            .setCancelable(false).create()
        spinner.show()
        thread {
            val client = clientFor(s, applicationContext)
            val result = runCatching { client.probe() }
            client.close()
            runOnUiThread {
                spinner.dismiss()
                if (result.isSuccess) {
                    s.supportsResume = result.getOrNull()
                    val savedId = Store(this).saveServer(s)
                    Toast.makeText(this, "Saved" +
                        if (s.supportsResume == true) " (resume supported)"
                        else " (no resume — fallback mode)", Toast.LENGTH_LONG).show()
                    setResult(RESULT_OK, Intent().putExtra("serverId", savedId))
                    finish()
                } else {
                    MaterialAlertDialogBuilder(this).setTitle("Connection failed")
                        .setMessage("Error: ${result.exceptionOrNull()?.message}")
                        .setPositiveButton("OK", null).show()
                }
            }
        }
    }

    /** Browse: tapping a folder navigates INTO it; only (Select) picks
     *  the current folder. Path always written with trailing '/'. */
    private fun browse(dir: String) {
        val s = collect()
        if (s.host.isEmpty()) { info("Browse", "Enter the server first."); return }
        val current = Paths.normalizeDir(dir)
        val spinner = MaterialAlertDialogBuilder(this).setTitle("Loading…")
            .setView(ProgressBar(this).apply { setPadding(dp(24), dp(16), dp(24), dp(16)) })
            .setCancelable(false).create()
        spinner.show()
        thread {
            val client = clientFor(s, applicationContext)
            val result = runCatching { client.listDirs(current) }
            client.close()
            runOnUiThread {
                spinner.dismiss()
                if (result.isFailure) {
                    info("Connection failed", "Error: ${result.exceptionOrNull()?.message}")
                    return@runOnUiThread
                }
                val dirs = result.getOrNull() ?: emptyList()
                val items = (if (current != "/") listOf("..") else emptyList()) +
                    dirs.map { "$it/" }
                MaterialAlertDialogBuilder(this).setTitle(current)
                    .setItems(items.toTypedArray()) { _, which ->
                        val picked = items[which]
                        browse(if (picked == "..") Paths.parentDir(current)
                               else Paths.joinDir(current, picked.trimEnd('/')))
                    }
                    .setPositiveButton("Select") { _, _ ->
                        pathField.setFieldText(current)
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
        val spinner = MaterialAlertDialogBuilder(this).setTitle("Scanning $base* …")
            .setView(ProgressBar(this).apply { setPadding(dp(24), dp(16), dp(24), dp(16)) })
            .setCancelable(false).create()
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
                if (found.isEmpty()) {
                    info("Scan", "No FTP/SMB/SFTP servers found on this network.")
                    return@runOnUiThread
                }
                val sorted = found.sortedWith(compareBy({ it.first }, { it.second }))
                val labels = sorted.map {
                    "${it.first}  (${when (it.second) {
                        21 -> "FTP"; 445 -> "SMB"; else -> "SFTP" }} :${it.second})"
                }.toTypedArray()
                MaterialAlertDialogBuilder(this).setTitle("Found servers")
                    .setItems(labels) { _, which ->
                        val (host, port) = sorted[which]
                        hostField.setFieldText(host)
                        portField.setFieldText(port.toString())
                        protocolField.setText(
                            when (port) { 21 -> "FTP"; 445 -> "SMB"; else -> "SFTP" }, false)
                    }
                    .setNegativeButton("Close", null).show()
            }
        }
    }
}
