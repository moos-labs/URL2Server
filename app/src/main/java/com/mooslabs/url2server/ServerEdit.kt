package com.mooslabs.url2server

import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputLayout
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors
import kotlin.concurrent.thread

class ServerEditActivity : AppCompatActivity() {
    private var existing: Server? = null
    private lateinit var protocolField: MaterialAutoCompleteTextView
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

        val (protocolLayout, protoAuto) =
            dropdownField("Protocol", R.drawable.ic_server)
        protocolField = protoAuto.apply {
            setAdapter(ArrayAdapter(this@ServerEditActivity,
                android.R.layout.simple_dropdown_item_1line,
                Protocol.values().map { it.label }))
            setText(s.protocol.label, false)
            setOnItemClickListener { _, _, pos, _ ->
                val proto = Protocol.values()[pos]
                val cur = portField.fieldText().toIntOrNull()
                if (cur == null || Protocol.values().any { it.defaultPort == cur })
                    portField.setFieldText(proto.defaultPort.toString())
            }
        }
        nameField = textField("Name (e.g. Home router)",
            iconRes = R.drawable.ic_label).apply { setFieldText(s.name) }
        hostField = textField("Server (host or IP)",
            iconRes = R.drawable.ic_wifi).apply { setFieldText(s.host) }
        portField = textField("Port", InputType.TYPE_CLASS_NUMBER,
            R.drawable.ic_numbers).apply { setFieldText(s.port.toString()) }
        userField = textField("Username", iconRes = R.drawable.ic_person)
            .apply { setFieldText(s.username) }
        passField = textField("Password",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD,
            R.drawable.ic_lock).apply {
            setFieldText(s.password)
            endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        }
        pathField = textField("Path", iconRes = R.drawable.ic_folder)
            .apply { setFieldText(Paths.normalizeDir(s.path)) }

        fun sideBtn(label: String, icon: Int, action: () -> Unit) =
            tonalBtn(label, icon, action).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(56))
                    .apply { leftMargin = dp(10); topMargin = dp(6) }
            }

        val top = topBar(
            title = if (existing == null) "Add server" else "Edit server",
            subtitle = "FTP · SMB · SFTP · WebDAV",
            leading = iconBtn(R.drawable.ic_back, "Back", tonal = true) { finish() }
        ).apply { setPadding(dp(16), dp(12), dp(16), dp(4)) }

        val form = vbox(
            sectionHeader("Connection"),
            protocolLayout, nameField,
            hbox(hostField.apply { layoutParams = weight() },
                sideBtn("Scan", R.drawable.ic_search) { scan() }),
            portField,
            sectionHeader("Credentials"),
            userField, passField,
            sectionHeader("Destination"),
            hbox(pathField.apply { layoutParams = weight() },
                sideBtn("Browse", R.drawable.ic_folder) {
                    browse(Paths.normalizeDir(pathField.fieldText())) }),
            spacer(20),
            btn("Save server", R.drawable.ic_check) { save() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
            },
            outlinedBtn("Cancel") { finish() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
                    .apply { topMargin = dp(10) }
            }
        ).apply { setPadding(dp(16), 0, dp(16), dp(24)) }

        setContentView(vbox(top,
            ScrollView(this).apply {
                clipToPadding = false
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
                addView(form)
            }).apply { fitsSystemWindows = true })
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
        val spinner = loadingDialog("Testing connection…")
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
                    materialDialog().setTitle("Connection failed")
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
        val spinner = loadingDialog("Loading folders…")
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
                var dlg: androidx.appcompat.app.AlertDialog? = null
                val rows = vbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
                if (items.isEmpty()) rows.addView(text(
                    "No subfolders here.", Type.bodyMedium,
                    com.google.android.material.R.attr.colorOnSurfaceVariant)
                    .apply { setPadding(dp(12), dp(16), dp(12), dp(16)) })
                items.forEach { item ->
                    rows.addView(hbox(
                        iconDisc(R.drawable.ic_folder, discDp = 40, iconDp = 20,
                            bgAttr = com.google.android.material.R.attr.colorSecondaryContainer,
                            fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer),
                        text(item, Type.bodyLarge).apply {
                            layoutParams = weight(); setPadding(dp(14), 0, 0, 0)
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                        }
                    ).apply {
                        minimumHeight = dp(56)
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                        isClickable = true; isFocusable = true
                        contentDescription = "Open folder $item"
                        val ripple = android.util.TypedValue().also {
                            theme.resolveAttribute(
                                android.R.attr.selectableItemBackground, it, true) }
                        setBackgroundResource(ripple.resourceId)
                        setOnClickListener {
                            dlg?.dismiss()
                            browse(if (item == "..") Paths.parentDir(current)
                                   else Paths.joinDir(current, item.trimEnd('/')))
                        }
                    })
                }
                val scroll = ScrollView(this).apply {
                    addView(rows)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(360))
                }
                dlg = materialDialog()
                    .setTitle(current)
                    .setView(scroll)
                    .setPositiveButton("Select this folder") { _, _ ->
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
        val spinner = loadingDialog("Scanning $base* …")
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
                var dlg: androidx.appcompat.app.AlertDialog? = null
                val rows = vbox().apply { setPadding(dp(12), dp(4), dp(12), dp(4)) }
                sorted.forEach { (host, port) ->
                    val proto = when (port) { 21 -> "FTP"; 445 -> "SMB"; else -> "SFTP" }
                    rows.addView(hbox(
                        iconDisc(R.drawable.ic_server, discDp = 40, iconDp = 20),
                        vbox(
                            text(host, Type.titleSmall),
                            text("$proto · port $port", Type.bodySmall,
                                com.google.android.material.R.attr.colorOnSurfaceVariant)
                        ).apply { layoutParams = weight(); setPadding(dp(14), 0, 0, 0) },
                        chip(proto,
                            role(com.google.android.material.R.attr.colorSecondaryContainer),
                            role(com.google.android.material.R.attr.colorOnSecondaryContainer))
                    ).apply {
                        minimumHeight = dp(60)
                        setPadding(dp(8), dp(6), dp(8), dp(6))
                        isClickable = true; isFocusable = true
                        contentDescription = "Use $host, $proto port $port"
                        val ripple = android.util.TypedValue().also {
                            theme.resolveAttribute(
                                android.R.attr.selectableItemBackground, it, true) }
                        setBackgroundResource(ripple.resourceId)
                        setOnClickListener {
                            dlg?.dismiss()
                            hostField.setFieldText(host)
                            portField.setFieldText(port.toString())
                            protocolField.setText(proto, false)
                        }
                    })
                }
                val scroll = ScrollView(this).apply {
                    addView(rows)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(360))
                }
                dlg = materialDialog().setTitle("Found servers")
                    .setView(scroll)
                    .setNegativeButton("Close", null).show()
            }
        }
    }
}
