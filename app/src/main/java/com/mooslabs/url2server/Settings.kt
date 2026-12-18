package com.mooslabs.url2server

import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.floatingactionbutton.FloatingActionButton

class SettingsActivity : androidx.appcompat.app.AppCompatActivity() {
    private var tab = 0
    private lateinit var container: FrameLayout
    private lateinit var tabs: SegmentedTabs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val top = subTopBar("Settings") { finish() }
        tabs = SegmentedTabs(this, listOf("Servers", "Health checks")) { pos ->
            tab = pos; show()
        }
        container = FrameLayout(this)
        setContentView(vbox(top, tabs,
            container.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }).apply { fitsSystemWindows = true })
        show()
    }
    override fun onResume() { super.onResume(); show() }

    private fun show() {
        if (!::container.isInitialized) return
        container.removeAllViews()
        container.addView(if (tab == 0) serversView() else healthView())
    }

    private fun serversView(): View {
        val frame = FrameLayout(this)
        val servers = Store(this).servers()
        if (servers.isEmpty()) {
            frame.addView(emptyState(R.drawable.ic_server, "No servers yet",
                "Add your router, NAS or any FTP, SMB, SFTP or WebDAV server " +
                "to start streaming files to it.",
                actionLabel = "Add server") {
                startActivity(Intent(this, ServerEditActivity::class.java))
            })
            return frame
        }
        val list = RecyclerView(this).apply {
            layoutManager = LinearLayoutManager(this@SettingsActivity)
            clipToPadding = false
            setPadding(0, 0, 0, dp(8))
        }
        val adapter = ServerAdapter(servers) { s ->
            startActivity(Intent(this, ServerEditActivity::class.java).putExtra("id", s.id))
        }
        list.adapter = adapter
        val helper = ItemTouchHelper(object : ItemTouchHelper.SimpleCallback(
            0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                t: RecyclerView.ViewHolder) = false
            override fun onSwiped(vh: RecyclerView.ViewHolder, dir: Int) {
                val s = adapter.items.getOrNull(vh.bindingAdapterPosition)
                if (s != null) {
                    if (dir == ItemTouchHelper.RIGHT) {
                        startActivity(Intent(this@SettingsActivity, ServerEditActivity::class.java)
                            .putExtra("id", s.id))
                    } else {
                        confirm("Are you sure?", "Delete server ${s.name}?") {
                            Store(this@SettingsActivity).deleteServer(s.id); show()
                        }
                    }
                }
                // Deferred: synchronous notifyDataSetChanged inside a
                // swipe callback crashes RecyclerView mid-animation.
                list.post { adapter.notifyDataSetChanged() }
            }
            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                     dX: Float, dY: Float, state: Int, active: Boolean) {
                drawSwipe(c, vh.itemView, dX,
                    "Edit", R.drawable.ic_edit, swipePrioritizeBg,
                    "Delete", R.drawable.ic_delete, swipeDeleteBg,
                    rightFg = swipePrioritizeFg)
                super.onChildDraw(c, rv, vh, dX, dY, state, active)
            }
        })
        helper.attachToRecyclerView(list)
        val hint = hbox(
            ImageView(this).apply {
                setImageResource(R.drawable.ic_swipe)
                imageTintList = android.content.res.ColorStateList.valueOf(
                    role(com.google.android.material.R.attr.colorOnSurfaceVariant))
                contentDescription = null
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                layoutParams = LinearLayout.LayoutParams(dp(18), dp(18))
                    .apply { rightMargin = dp(8) }
            },
            text("Swipe cards left or right to edit or delete", Type.bodySmall,
                com.google.android.material.R.attr.colorOnSurfaceVariant)
        ).apply {
            gravity = Gravity.CENTER
            setPadding(dp(16), dp(4), dp(88), dp(20))
        }
        frame.addView(vbox(
            list.apply { layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f) },
            hint), FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val fab = FloatingActionButton(this).apply {
            setImageResource(R.drawable.ic_add)
            shapeAppearanceModel = shapeAppearanceModel.toBuilder()
                .setAllCornerSizes(dpF(16f)).build()
            customSize = dp(60)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                role(com.google.android.material.R.attr.colorPrimary))
            imageTintList = android.content.res.ColorStateList.valueOf(
                role(com.google.android.material.R.attr.colorOnPrimary))
            contentDescription = "Add server"
            setOnClickListener {
                startActivity(Intent(this@SettingsActivity, ServerEditActivity::class.java)) }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END).apply {
                setMargins(dp(16), dp(16), dp(16), dp(16)) }
        }
        frame.addView(fab)
        return frame
    }

    inner class ServerAdapter(val items: List<Server>, val onTap: (Server) -> Unit) :
        RecyclerView.Adapter<ServerAdapter.Holder>() {
        inner class Holder(val root: com.google.android.material.card.MaterialCardView) : RecyclerView.ViewHolder(root) {
            val name = text("", Type.titleMedium).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
            }
            val protoChip = FrameLayout(this@SettingsActivity)
            val path = text("", Type.bodyMedium,
                com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
                setPadding(0, dp(6), 0, 0)
            }
            val host = text("", Type.bodySmall,
                com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.END
                setPadding(0, dp(2), 0, 0)
            }
            init {
                val col = vbox(
                    hbox(name.apply { layoutParams = weight() }, protoChip),
                    path, host
                ).apply { setPadding(dp(18), dp(16), dp(18), dp(16)) }
                root.addView(col)
            }
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(card())
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: Holder, pos: Int) {
            val s = items[pos]
            h.name.text = s.name.ifEmpty { s.host }
            h.protoChip.removeAllViews()
            h.protoChip.addView(chip(s.protocol.label,
                role(com.google.android.material.R.attr.colorPrimaryContainer),
                role(com.google.android.material.R.attr.colorPrimary)))
            h.path.text = Paths.normalizeDir(s.path)
            h.host.text = "${s.host}:${s.port}" + when (s.supportsResume) {
                true -> " · Resume supported"
                false -> " · No resume · fallback"
                null -> ""
            }
            h.root.setOnClickListener { onTap(s) }
            h.root.contentDescription = "Edit server ${h.name.text}, ${s.displayPath()}"
        }
    }

    private fun healthView(): View {
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val col = vbox().apply { setPadding(dp(16), 0, dp(16), dp(24)) }
        fun row(name: String, reason: String, ok: Boolean, fix: () -> Unit) {
            val status: View = if (ok) ImageView(this).apply {
                setImageResource(R.drawable.ic_check_circle)
                imageTintList = android.content.res.ColorStateList.valueOf(
                    role(com.google.android.material.R.attr.colorPrimary))
                contentDescription = "$name ready"
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
            } else btn("Fix") { fix() }.apply {
                minWidth = 0; setPadding(dp(20), 0, dp(20), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40))
            }
            val cardView = card().apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(12) }
                addView(vbox(
                    hbox(text(name, Type.titleMedium).apply {
                            layoutParams = weight(); setPadding(0, 0, dp(12), 0) },
                        status),
                    text(reason, Type.bodyMedium,
                        com.google.android.material.R.attr.colorOnSurfaceVariant)
                        .apply { setPadding(0, dp(8), dp(24), 0) }
                ).apply { setPadding(dp(18), dp(16), dp(18), dp(16)) })
            }
            col.addView(cardView)
        }
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        row("Notifications",
            "Required to show live transfer progress and completion alerts.",
            notifOk) {
            if (Build.VERSION.SDK_INT >= 33)
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        val pm = getSystemService(PowerManager::class.java)
        val battOk = pm.isIgnoringBatteryOptimizations(packageName)
        row("Battery unrestricted",
            "Prevents Android from pausing background streams when the screen is off.",
            battOk) {
            materialDialog().setTitle("Battery unrestricted")
                .setMessage("Allow URL2Server to run in the background without battery restrictions.")
                .setPositiveButton("OK") { _, _ ->
                    runCatching {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:$packageName")))
                    }
                }.setNegativeButton("Cancel", null).show()
        }
        row("Internet",
            "Download from URLs and upload to your servers.", true) {}
        row("Foreground service",
            "Keeps active URL-to-server streams running reliably.", true) {}
        row("Start on boot",
            "Auto-resume transfers after the phone restarts.", true) {}
        row("Wake lock",
            "Keeps the CPU awake while a transfer runs.", true) {}
        row("Storage",
            "Allows temporary buffering and local file access when needed.",
            true) {}

        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrDefault("?")
        col.addView(text("Version $version", Type.bodySmall,
            com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
            gravity = Gravity.CENTER; setPadding(0, dp(16), 0, dp(4))
        })
        col.addView(text("github.com/moos-labs/URL2Server", Type.bodyMedium,
            com.google.android.material.R.attr.colorPrimary).apply {
            gravity = Gravity.CENTER
            paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            isClickable = true; isFocusable = true
            contentDescription = "Open GitHub repository"
            setPadding(dp(16), dp(6), dp(16), dp(12))
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/moos-labs/URL2Server")))
            }
        })
        scroll.addView(col)
        return scroll
    }
}
