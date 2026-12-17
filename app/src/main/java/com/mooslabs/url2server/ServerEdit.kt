package com.mooslabs.url2server

import android.content.Intent
import android.net.wifi.WifiManager
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.ImageView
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
            dropdownField("Protocol", R.drawable.ic_server_rack)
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
        nameField = textField("Home router",
            iconRes = R.drawable.ic_label).apply { setFieldText(s.name) }
        hostField = textField("192.168.1.1",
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
        pathField = textField("/usb1_1/Movies/", iconRes = R.drawable.ic_folder_outline)
            .apply { setFieldText(Paths.normalizeDir(s.path)) }

        // Scan/Browse tonal chips INSIDE the host/path fields, right side.
        fun fieldWithChip(field: TextInputLayout, label: String,
                          action: () -> Unit): android.widget.FrameLayout {
            field.editText?.setPadding(field.editText!!.paddingLeft,
                field.editText!!.paddingTop, dp(92), field.editText!!.paddingBottom)
            return android.widget.FrameLayout(this).apply {
                addView(field, android.widget.FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(chipBtn(label, action),
                    android.widget.FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(36),
                        Gravity.CENTER_VERTICAL or Gravity.END).apply {
                        rightMargin = dp(8) })
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }

        val top = subTopBar("Add / Edit Server") { finish() }

        // Form inside an outlined card; label above each outlined field.
        val formCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(vbox(
                fieldLabel("Protocol").apply { setPadding(dp(2), 0, dp(2), dp(6)) },
                protocolLayout,
                fieldLabel("Name"), nameField,
                fieldLabel("Server host"),
                fieldWithChip(hostField, "Scan") { scan() },
                fieldLabel("Port"), portField,
                fieldLabel("Username"), userField,
                fieldLabel("Password"), passField,
                fieldLabel("Path"),
                fieldWithChip(pathField, "Browse") {
                    browse(Paths.normalizeDir(pathField.fieldText())) }
            ).apply { setPadding(dp(18), dp(18), dp(18), dp(18)) })
        }
        val form = vbox(
            formCard,
            hbox(
                outlinedBtn("Cancel") { finish() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f) },
                btn("Save") { save() }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(52), 1f)
                        .apply { leftMargin = dp(12) } }
            ).apply { setPadding(0, dp(16), 0, 0) }
        ).apply { setPadding(dp(16), dp(8), dp(16), dp(24)) }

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
                val rows = vbox()
                if (items.isEmpty()) rows.addView(text(
                    "No subfolders here.", Type.bodyMedium,
                    com.google.android.material.R.attr.colorOnSurfaceVariant)
                    .apply { setPadding(dp(20), dp(16), dp(20), dp(16)) })
                items.forEach { item ->
                    val isUp = item == ".."
                    rows.addView(hbox(
                        ImageView(this).apply {
                            setImageResource(if (isUp) R.drawable.ic_folder_up
                                else R.drawable.ic_folder_outline)
                            imageTintList = android.content.res.ColorStateList
                                .valueOf(role(if (isUp)
                                    com.google.android.material.R.attr.colorOnSurfaceVariant
                                else com.google.android.material.R.attr.colorPrimary))
                            contentDescription = null
                            importantForAccessibility =
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            layoutParams = LinearLayout.LayoutParams(dp(26), dp(26))
                        },
                        text(if (isUp) ".." else item.trimEnd('/'), Type.bodyLarge)
                            .apply {
                                layoutParams = weight()
                                setPadding(dp(16), 0, dp(8), 0)
                                maxLines = 1
                                ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                            },
                        if (isUp) chip("Up",
                            role(com.google.android.material.R.attr.colorSurfaceContainerHigh),
                            role(com.google.android.material.R.attr.colorOnSurfaceVariant))
                        else ImageView(this).apply {
                            setImageResource(R.drawable.ic_chevron)
                            imageTintList = android.content.res.ColorStateList
                                .valueOf(role(
                                    com.google.android.material.R.attr.colorOnSurfaceVariant))
                            contentDescription = null
                            importantForAccessibility =
                                View.IMPORTANT_FOR_ACCESSIBILITY_NO
                            layoutParams = LinearLayout.LayoutParams(dp(22), dp(22))
                        }
                    ).apply {
                        minimumHeight = dp(56)
                        setPadding(dp(20), dp(6), dp(16), dp(6))
                        isClickable = true; isFocusable = true
                        contentDescription = if (isUp) "Go up one folder"
                            else "Open folder $item"
                        val ripple = android.util.TypedValue().also {
                            theme.resolveAttribute(
                                android.R.attr.selectableItemBackground, it, true) }
                        setBackgroundResource(ripple.resourceId)
                        setOnClickListener {
                            dlg?.dismiss()
                            browse(if (isUp) Paths.parentDir(current)
                                   else Paths.joinDir(current, item.trimEnd('/')))
                        }
                    })
                }
                fun divider() = View(this).apply {
                    setBackgroundColor(role(
                        com.google.android.material.R.attr.colorOutlineVariant))
                    layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                }
                val header = hbox(
                    iconSquare(R.drawable.ic_folder_outline, boxDp = 48, iconDp = 26),
                    vbox(
                        text("Current Path", Type.bodySmall,
                            com.google.android.material.R.attr.colorOnSurfaceVariant),
                        text(current, Type.titleMedium).apply {
                            maxLines = 1
                            ellipsize = android.text.TextUtils.TruncateAt.MIDDLE
                        }
                    ).apply { layoutParams = weight(); setPadding(dp(14), 0, 0, 0) }
                ).apply { setPadding(dp(20), dp(18), dp(20), dp(16)) }
                val scroll = ScrollView(this).apply {
                    addView(rows)
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, dp(300))
                }
                val buttons = hbox(
                    View(this).apply { layoutParams = weight() },
                    textBtn("Cancel") { dlg?.dismiss() }.apply {
                        minWidth = 0; setPadding(dp(16), 0, dp(16), 0) },
                    btn("Select") {
                        pathField.setFieldText(current); dlg?.dismiss()
                    }.apply {
                        minWidth = 0; setPadding(dp(24), 0, dp(24), 0)
                        layoutParams = LinearLayout.LayoutParams(
                            ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
                            .apply { leftMargin = dp(8) }
                    }
                ).apply { setPadding(dp(16), dp(12), dp(16), dp(16)) }
                dlg = materialDialog()
                    .setView(vbox(header, divider(), scroll, divider(), buttons))
                    .create()
                dlg.show()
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
