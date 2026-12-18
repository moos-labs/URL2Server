package com.mooslabs.url2server

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Canvas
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
    private lateinit var tabs: SegmentedTabs
    private lateinit var empty: LinearLayout
    private lateinit var body: FrameLayout
    private var pendingUrl: String = ""
    // True while a card swipe is in progress / revealed. Progress
    // refreshes must not rebind (notifyDataSetChanged resets the
    // ItemTouchHelper translation and the swipe vanishes).
    @Volatile private var swipeActive = false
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

        // Stitch top bar: gear left, rack + title, teal + right.
        val top = appTopBar(
            onSettings = { startActivity(Intent(this, SettingsActivity::class.java)) },
            onAdd = { showAddDialog(onAddServer = { url -> pendingUrl = url
                addServerLauncher.launch(Intent(this, ServerEditActivity::class.java)) }) })
        tabs = SegmentedTabs(this, listOf("Active", "History")) { pos ->
            tab = pos; refresh()
        }

        list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@MainActivity)
            clipToPadding = false
            setPadding(0, 0, 0, dp(16))
        }
        adapter = TransferAdapter()
        list.adapter = adapter
        attachSwipe()

        empty = makeEmpty()
        body = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            addView(list, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(empty)
        }

        setContentView(vbox(top, tabs, body).apply { fitsSystemWindows = true })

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

    private fun makeEmpty(): LinearLayout = if (tab == 0)
        emptyState(R.drawable.ic_rack, "No active transfers",
            "Add a file URL and it streams directly to your server — " +
            "nothing is stored on this phone.",
            actionLabel = "Add file") {
            showAddDialog(onAddServer = { url -> pendingUrl = url
                addServerLauncher.launch(Intent(this, ServerEditActivity::class.java)) })
        }
    else
        emptyState(R.drawable.ic_history, "Nothing here yet",
            "Completed, cancelled and failed transfers will appear here.")

    /** Swipe callbacks fire mid recover/clear animation; rebinding
     *  synchronously there (notifyDataSetChanged) crashes RecyclerView
     *  (inconsistency / layout-in-progress) on pause/pin and on
     *  swipe-and-return. Always defer swipe-end refreshes a frame. */
    private fun refreshDeferred() {
        if (!::list.isInitialized) return
        list.post { if (!swipeActive) refresh() }
    }

    private fun refresh() {
        if (!::adapter.isInitialized) return
        if (::list.isInitialized && list.isComputingLayout) {
            list.post { refresh() }; return
        }
        tabs.setLabel(0, "Active")
        tabs.setLabel(1, "History")
        val items = items()
        adapter.servers = Store(this).servers().associateBy { it.id }
        if (swipeActive) {
            // Update numbers in place only; a full rebind would kill
            // the open swipe. Full submit resumes on swipe end.
            adapter.updateBarsInPlace(items)
        } else adapter.submit(items)
        if (items.isEmpty()) {
            body.removeView(empty); empty = makeEmpty(); body.addView(empty)
        }
        empty.visibility = if (items.isEmpty()) View.VISIBLE else View.GONE
        list.visibility = if (items.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun attachSwipe() {
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                target: RecyclerView.ViewHolder) = false
            override fun onSelectedChanged(vh: RecyclerView.ViewHolder?, state: Int) {
                super.onSelectedChanged(vh, state)
                // IDLE fires before recover animation finishes; keep
                // swipeActive (in-place bar updates) until clearView.
                if (state != ItemTouchHelper.ACTION_STATE_IDLE)
                    swipeActive = true
            }
            override fun clearView(rv: RecyclerView, vh: RecyclerView.ViewHolder) {
                super.clearView(rv, vh)
                swipeActive = false
                refreshDeferred()
            }
            override fun onSwiped(vh: RecyclerView.ViewHolder, dir: Int) {
                // Identity by bound transfer id, not position: rows
                // can reorder (prioritize) under a stale position.
                val boundId = (vh as? TransferAdapter.Holder)?.boundId
                val t = adapter.items.firstOrNull { it.id == boundId }
                    ?: adapter.items.getOrNull(vh.bindingAdapterPosition)
                swipeActive = false
                if (t != null) {
                    if (tab == 0) activeSwipe(t, dir) else historySwipe(t, dir)
                }
                refreshDeferred()
            }
            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                     dX: Float, dY: Float, state: Int, active: Boolean) {
                val pos = vh.bindingAdapterPosition
                val t = adapter.items.getOrNull(pos)
                if (tab == 0) {
                    val paused = t?.state == TState.PAUSED
                    drawSwipe(c, vh.itemView, dX,
                        if (t?.prioritized == true) "Unprioritize" else "Prioritize",
                        R.drawable.ic_pin, swipePrioritizeBg,
                        if (paused) "Cancel" else "Pause",
                        if (paused) R.drawable.ic_close else R.drawable.ic_pause,
                        if (paused) swipeDeleteBg else swipePauseBg,
                        rightFg = swipePrioritizeFg,
                        leftFg = if (paused) android.graphics.Color.WHITE else swipePauseFg)
                } else {
                    drawSwipe(c, vh.itemView, dX,
                        "Copy Path", R.drawable.ic_copy, swipeCopyBg,
                        "Delete", R.drawable.ic_delete, swipeDeleteBg,
                        rightFg = swipeCopyFg)
                }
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
            materialDialog().setTitle(t.filename).setMessage(path)
                .setPositiveButton("Copy path") { _, _ ->
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("path", path))
                    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                }
                .setNeutralButton("Open file") { _, _ -> openFile(t) }
                .setNegativeButton("Close", null).show()
        } else {
            val check = com.google.android.material.checkbox.MaterialCheckBox(this).apply {
                text = "Delete file from server too."
                setPadding(dp(24), dp(8), dp(24), dp(8))
                minHeight = dp(48)
            }
            materialDialog().setTitle("Are you sure?").setView(check)
                .setPositiveButton("Yes") { _, _ ->
                    if (check.isChecked) deleteFromServer(t)
                    else { Store(this).deleteTransfer(t.id); refresh() }
                }
                .setNegativeButton("No", null).show()
        }
    }

    private fun deleteFromServer(t: Transfer) {
        val spinner = loadingDialog("Deleting…")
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
                    materialDialog().setTitle("Deleting from server failed!")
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
            materialDialog().setTitle("Open file")
                .setMessage("No app on this device can open:\n$url")
                .setPositiveButton("Copy path") { _, _ ->
                    getSystemService(ClipboardManager::class.java)
                        .setPrimaryClip(ClipData.newPlainText("path", url))
                    Toast.makeText(this, "Copied", Toast.LENGTH_SHORT).show()
                }
                .setNegativeButton("OK", null).show()
        }
    }

    inner class TransferAdapter : RecyclerView.Adapter<TransferAdapter.Holder>() {
        var items: List<Transfer> = emptyList()
        var servers: Map<Long, Server> = emptyMap()
        fun submit(newItems: List<Transfer>) { items = newItems; notifyDataSetChanged() }
        /** Progress tick while a swipe is open: refresh bar values on
         *  visible holders directly, no rebind, swipe stays put. */
        fun updateBarsInPlace(newItems: List<Transfer>) {
            val byId = newItems.associateBy { it.id }
            items = items.map { byId[it.id] ?: it }
            for (i in 0 until list.childCount) {
                val child = list.getChildAt(i) ?: continue
                if (!child.isAttachedToWindow) continue
                val h = list.getChildViewHolder(child)
                    as? Holder ?: continue
                val t = items.firstOrNull { it.id == h.boundId } ?: continue
                val (dlBps, ulBps) = Engine.speeds[t.id] ?: (0L to 0L)
                val paused = t.state == TState.PAUSED
                h.dlBar.set(t.downloaded, t.totalSize, dlBps, paused, "Download", t.state)
                h.ulBar.set(t.uploaded, t.totalSize, ulBps, paused, "Upload", t.state)
            }
        }
        inner class Holder(val root: com.google.android.material.card.MaterialCardView) : RecyclerView.ViewHolder(root) {
            var boundId: Long = -1L
            val pin = ImageView(this@MainActivity).apply {
                setImageResource(R.drawable.ic_pin)
                imageTintList = android.content.res.ColorStateList.valueOf(
                    role(com.google.android.material.R.attr.colorPrimary))
                contentDescription = "Prioritized"
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                    .apply { rightMargin = dp(6) }
            }
            val name = text("", Type.titleMedium).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            }
            val size = text("", Type.labelLarge,
                com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
                setPadding(dp(12), 0, 0, 0)
            }
            val dlBar = LabeledBar(this@MainActivity, upload = false)
            val ulBar = LabeledBar(this@MainActivity, upload = true)
            val date = text("", Type.bodySmall,
                com.google.android.material.R.attr.colorOnSurfaceVariant)
            val statusSlot = FrameLayout(this@MainActivity)
            val dest = text("", Type.bodySmall,
                com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
                setPadding(0, dp(8), 0, 0); visibility = View.GONE
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.MIDDLE
            }
            val errorText = text("", Type.bodySmall,
                com.google.android.material.R.attr.colorError).apply {
                setPadding(0, dp(6), 0, 0); visibility = View.GONE
            }
            val resumeBtn = btn("Resume") {}.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40))
                    .apply { leftMargin = dp(8) }
            }
            init {
                val col = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(18), dp(16), dp(18), dp(16))
                }
                col.addView(hbox(pin, name.apply { layoutParams = weight() }, size))
                col.addView(dlBar); col.addView(ulBar); col.addView(dest)
                col.addView(hbox(date.apply { layoutParams = weight() },
                    statusSlot, resumeBtn).apply {
                    setPadding(0, dp(12), 0, 0)
                })
                col.addView(errorText)
                root.addView(col)
            }
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(card())
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: Holder, pos: Int) {
            val t = items[pos]
            h.boundId = t.id
            h.pin.visibility = if (t.prioritized) View.VISIBLE else View.GONE
            h.name.text = t.filename.ifEmpty { t.url }
            h.name.contentDescription = h.name.text
            h.size.text = Fmt.size(t.totalSize)
            val (dlBps, ulBps) = Engine.speeds[t.id] ?: (0L to 0L)
            val paused = t.state == TState.PAUSED
            // Both thick bars on Active AND History (spec; Stitch history
            // thin-bar variant rejected — see art/DESIGN.md).
            val history = tab == 1
            h.dlBar.set(t.downloaded, t.totalSize, dlBps, paused, "Download", t.state)
            h.ulBar.set(t.uploaded, t.totalSize, ulBps, paused, "Upload", t.state)
            val server = servers[t.serverId]
            h.dest.visibility = if (history) View.VISIBLE else View.GONE
            h.dest.text = server?.let {
                "→ ${it.name.ifEmpty { it.host }} · ${it.displayPath()}"
            } ?: "→ ${t.remotePath}"
            h.date.text = fmtDate(t.startedAt)
            h.statusSlot.removeAllViews()
            h.statusSlot.addView(statusChip(t.state, t.error, t.queuePos))
            h.errorText.visibility =
                if (t.error.isNotEmpty() && t.state != TState.RUNNING)
                    View.VISIBLE else View.GONE
            h.errorText.text = if (t.error.startsWith("Error")) t.error
                else "Error: ${t.error}"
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
            h.root.contentDescription =
                "${h.name.text}, ${Fmt.size(t.totalSize)}, ${t.state.name.lowercase()}"
        }
    }
}
