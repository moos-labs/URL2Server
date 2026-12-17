package com.mooslabs.url2server

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Bundle
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlin.concurrent.thread

class MainActivity : androidx.appcompat.app.AppCompatActivity() {
    private var tab = 0 // 0 Active, 1 History
    private lateinit var list: RecyclerView
    private lateinit var adapter: TransferAdapter
    private lateinit var tabs: com.google.android.material.tabs.TabLayout
    private var pendingUrl: String = ""
    private val addServerLauncher: androidx.activity.result.ActivityResultLauncher<Intent> =
        registerForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()) { r ->
        val newId = r.data?.getLongExtra("serverId", 0) ?: 0
        showAddDialog(prefillUrl = pendingUrl, preselectServerId = newId,
            onAddServer = { url -> pendingUrl = url
                addServerLauncher.launch(Intent(this, ServerEditActivity::class.java)) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifier.ensure(this)
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED)
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)

        val settingsBtn = outlinedBtn("⚙ Settings") {
            startActivity(Intent(this, SettingsActivity::class.java)) }
        val addBtn = btn("+ Add") {
            showAddDialog(onAddServer = { url -> pendingUrl = url
                addServerLauncher.launch(Intent(this, ServerEditActivity::class.java)) }) }
        val title = textView("URL2Server", 20f, bold = true).apply { gravity = Gravity.CENTER }
        val top = hbox(settingsBtn, title.apply { layoutParams = weight() }, addBtn)

        tabs = com.google.android.material.tabs.TabLayout(this).apply {
            addTab(newTab().setText("Active"))
            addTab(newTab().setText("History"))
            addOnTabSelectedListener(object :
                com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
                override fun onTabSelected(t: com.google.android.material.tabs.TabLayout.Tab) {
                    tab = t.position; refresh() }
                override fun onTabUnselected(t: com.google.android.material.tabs.TabLayout.Tab) {}
                override fun onTabReselected(t: com.google.android.material.tabs.TabLayout.Tab) {}
            })
        }

        list = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@MainActivity) }
        adapter = TransferAdapter()
        list.adapter = adapter
        attachSwipe()

        setContentView(vbox(top, tabs, list.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        }).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) })

        Engine.listener = { runOnUiThread { refresh() } }
        // Resume anything left running from a previous process.
        val all = Store(this).transfers()
        if (all.any { it.state == TState.RUNNING || it.state == TState.QUEUED })
            Engine.startService(this)
        refresh()
    }

    override fun onResume() { super.onResume(); Engine.listener = { runOnUiThread { refresh() } }; refresh() }

    private fun items(): List<Transfer> {
        val all = Store(this).transfers()
        return if (tab == 0) {
            val act = all.filter { it.state in listOf(TState.RUNNING, TState.PAUSED, TState.QUEUED) }
            val queued = act.filter { it.state == TState.QUEUED }.sortedBy { it.startedAt }
            queued.forEachIndexed { i, t -> t.queuePos = i + 1 }
            act.sortedWith(compareByDescending<Transfer> { it.prioritized }
                .thenBy { it.startedAt })
        } else all.filter { it.state in listOf(TState.COMPLETED, TState.CANCELLED, TState.FAILED) }
            .sortedByDescending { it.startedAt }
    }

    private fun refresh() { adapter.submit(items()) }

    private fun attachSwipe() {
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                target: RecyclerView.ViewHolder) = false
            override fun onSwiped(vh: RecyclerView.ViewHolder, dir: Int) {
                val pos = vh.bindingAdapterPosition; if (pos == RecyclerView.NO_POSITION) return; val t = adapter.items[pos]
                if (tab == 0) activeSwipe(t, dir) else historySwipe(t, dir)
                refresh()
            }
            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                     dX: Float, dY: Float, state: Int, active: Boolean) {
                val paint = Paint().apply {
                    color = if (dX > 0) Color.parseColor("#2E7D32") else Color.parseColor("#C62828")
                }
                val v = vh.itemView
                if (dX > 0) c.drawRect(v.left.toFloat(), v.top.toFloat(), v.left + dX, v.bottom.toFloat(), paint)
                else c.drawRect(v.right + dX, v.top.toFloat(), v.right.toFloat(), v.bottom.toFloat(), paint)
                super.onChildDraw(c, rv, vh, dX, dY, state, active)
            }
        })
        helper.attachToRecyclerView(list)
    }

    private fun activeSwipe(t: Transfer, dir: Int) {
        val store = Store(this)
        if (dir == ItemTouchHelper.RIGHT) {
            t.prioritized = !t.prioritized; store.saveTransfer(t)
            Toast.makeText(this, if (t.prioritized) "Prioritized" else "Unprioritized",
                Toast.LENGTH_SHORT).show()
        } else {
            if (t.state == TState.PAUSED) {
                confirm("Are you sure?", "Progress will be lost!") {
                    val cur = store.transfer(t.id) ?: return@confirm
                    val server = store.server(cur.serverId)
                    thread {
                        runCatching { java.io.File(filesDir, "dl-${cur.id}.part").delete() }
                        if (server != null && cur.remotePath.isNotEmpty()) runCatching {
                            val c = clientFor(server, applicationContext); c.delete(cur.remotePath); c.close()
                        }
                        cur.state = TState.CANCELLED; store.saveTransfer(cur)
                        runOnUiThread { refresh() }
                    }
                }
            } else {
                Engine.pause(t.id)
                if (!Engine.isRunning(t.id)) {
                    t.state = TState.PAUSED; store.saveTransfer(t)
                }
            }
        }
    }

    private fun historySwipe(t: Transfer, dir: Int) {
        if (dir == ItemTouchHelper.RIGHT) {
            val server = Store(this).server(t.serverId)
            val path = server?.let { "${it.displayPath().trimEnd('/')}/${t.filename}" } ?: t.remotePath
            MaterialAlertDialogBuilder(this).setTitle(t.filename).setMessage(path)
                .setPositiveButton("Copy path") { _, _ ->
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("path", path))
                    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Open file") { _, _ -> openFile(t) }
                .setNegativeButton("Close", null).show()
        } else {
            val check = com.google.android.material.checkbox.MaterialCheckBox(this).apply { text = "Delete file from server too." }
            MaterialAlertDialogBuilder(this).setTitle("Are you sure?").setView(check)
                .setPositiveButton("Yes") { _, _ ->
                    if (check.isChecked) deleteFromServer(t)
                    else { Store(this).deleteTransfer(t.id); refresh() }
                }
                .setNegativeButton("No", null).show()
        }
    }

    private fun deleteFromServer(t: Transfer) {
        val spinner = MaterialAlertDialogBuilder(this).setTitle("Deleting…")
            .setView(ProgressBar(this)).setCancelable(false).create()
        spinner.show()
        thread {
            val store = Store(this)
            val server = store.server(t.serverId)
            val result = runCatching {
                if (server == null) throw Exception("Server no longer exists")
                if (t.remotePath.isEmpty()) throw Exception("No remote path recorded"); val c = clientFor(server, applicationContext); c.delete(t.remotePath); c.close()
            }
            runOnUiThread {
                spinner.dismiss()
                if (result.isSuccess) {
                    store.deleteTransfer(t.id); refresh()
                    info("Deleted!", "")
                } else {
                    MaterialAlertDialogBuilder(this).setTitle("Deleting from server failed!")
                        .setMessage("Error: ${result.exceptionOrNull()?.message}")
                        .setPositiveButton("Retry") { _, _ -> deleteFromServer(t) }
                        .setNegativeButton("Delete history only") { _, _ ->
                            store.deleteTransfer(t.id); refresh()
                        }.show()
                }
            }
        }
    }

    fun openFile(t: Transfer) {
        val server = Store(this).server(t.serverId)
        if (server == null) { info("Open file", "Server no longer exists."); return }
        val url = when (server.protocol) {
            Protocol.FTP -> "ftp://${server.host}:${server.port}${t.remotePath}"
            Protocol.SMB -> "smb://${server.host}${t.remotePath}"
            Protocol.SFTP -> "sftp://${server.host}:${server.port}${t.remotePath}"
            Protocol.WEBDAV -> "${if (server.port == 443) "https" else "http"}://${server.host}:${server.port}${t.remotePath}"
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: Exception) {
            info("Open file", "No app on this device can open:\n$url\n\nUse Copy path instead.")
        }
    }

    inner class TransferAdapter : RecyclerView.Adapter<TransferAdapter.Holder>() {
        var items: List<Transfer> = emptyList()
        fun submit(newItems: List<Transfer>) { items = newItems; notifyDataSetChanged() }
        inner class Holder(val root: com.google.android.material.card.MaterialCardView) : RecyclerView.ViewHolder(root) {
            val name = textView("", 15f, bold = true).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            }
            val size = textView("", 13f)
            val dlBar = LabeledBar(this@MainActivity)
            val ulBar = LabeledBar(this@MainActivity)
            val date = textView("", 12f)
            val status = textView("", 13f, bold = true)
            val resumeBtn = btn("Resume") {}
            init {
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                }
                col.addView(hbox(name.apply { layoutParams = weight() }, size))
                col.addView(dlBar); col.addView(ulBar)
                col.addView(hbox(date.apply { layoutParams = weight() }, status, resumeBtn))
                root.addView(col)
                root.radius = dp(12).toFloat(); root.cardElevation = dp(2).toFloat()
                root.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(8); leftMargin = dp(4); rightMargin = dp(4) }
            }
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(com.google.android.material.card.MaterialCardView(this@MainActivity))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: Holder, pos: Int) {
            val t = items[pos]
            val pin = if (t.prioritized) "📌 " else ""
            val queue = if (t.state == TState.QUEUED) " (#${t.queuePos} in queue)" else ""
            h.name.text = pin + t.filename.ifEmpty { t.url } + queue
            h.size.text = Fmt.size(t.totalSize)
            val (dlBps, ulBps) = Engine.speeds[t.id] ?: (0L to 0L)
            val paused = t.state == TState.PAUSED
            h.dlBar.set(t.downloaded, t.totalSize, dlBps, paused, "↓")
            h.ulBar.set(t.uploaded, t.totalSize, ulBps, paused, "↑")
            h.date.text = fmtDate(t.startedAt)
            h.status.text = when (t.state) {
                TState.COMPLETED -> "Completed"
                TState.CANCELLED -> "Cancelled"
                TState.FAILED -> "Failed"
                TState.PAUSED -> "Paused"
                TState.QUEUED -> "Queued"
                TState.RUNNING -> if (t.error.isNotEmpty()) t.error else ""
            }
            h.resumeBtn.visibility = if (paused) View.VISIBLE else View.GONE
            h.resumeBtn.setOnClickListener {
                val store = Store(this@MainActivity)
                val cur = store.transfer(t.id) ?: return@setOnClickListener
                cur.state = TState.RUNNING; store.saveTransfer(cur)
                Engine.startService(this@MainActivity); Engine.start(this@MainActivity, cur)
                refresh()
            }
            h.root.setOnClickListener {
                if (tab == 1) openFile(t)
            }
        }
    }
}
