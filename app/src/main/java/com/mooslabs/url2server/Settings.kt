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
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton

class SettingsActivity : androidx.appcompat.app.AppCompatActivity() {
    private var tab = 0
    private lateinit var container: FrameLayout
    private lateinit var tabs: SegmentedTabs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val top = topBar(
            title = "Settings",
            subtitle = "Servers and transfer health",
            leading = iconBtn(R.drawable.ic_back, "Back", tonal = true) { finish() }
        ).apply { setPadding(dp(16), dp(12), dp(16), dp(4)) }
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
            setPadding(0, 0, 0, dp(96))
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
                val pos = vh.bindingAdapterPosition; if (pos == RecyclerView.NO_POSITION) return; val s = adapter.items[pos]
                if (dir == ItemTouchHelper.RIGHT) {
                    startActivity(Intent(this@SettingsActivity, ServerEditActivity::class.java)
                        .putExtra("id", s.id))
                } else {
                    confirm("Are you sure?", "Delete server ${s.name}?") {
                        Store(this@SettingsActivity).deleteServer(s.id); show()
                    }
                }
                adapter.notifyDataSetChanged()
            }
            override fun onChildDraw(c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                                     dX: Float, dY: Float, state: Int, active: Boolean) {
                drawSwipe(c, vh.itemView, dX,
                    "Edit", R.drawable.ic_edit, swipePositive,
                    "Delete", R.drawable.ic_delete, swipeDestructive)
                super.onChildDraw(c, rv, vh, dX, dY, state, active)
            }
        })
        helper.attachToRecyclerView(list)
        frame.addView(list, FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        val fab = ExtendedFloatingActionButton(this).apply {
            text = "Add server"
            setIconResource(R.drawable.ic_add)
            backgroundTintList = android.content.res.ColorStateList.valueOf(
                role(com.google.android.material.R.attr.colorPrimary))
            setTextColor(role(com.google.android.material.R.attr.colorOnPrimary))
            iconTint = android.content.res.ColorStateList.valueOf(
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
            val path = text("", Type.bodySmall,
                com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
                maxLines = 1; ellipsize = TextUtils.TruncateAt.MIDDLE
            }
            val chips = hbox().apply { setPadding(0, dp(8), 0, 0) }
            init {
                val texts = vbox(name, path, chips).apply {
                    layoutParams = weight()
                    setPadding(dp(14), 0, 0, 0)
                }
                val row = hbox(
                    iconDisc(R.drawable.ic_server),
                    texts,
                    ImageView(this@SettingsActivity).apply {
                        setImageResource(R.drawable.ic_edit)
                        imageTintList = android.content.res.ColorStateList.valueOf(
                            role(com.google.android.material.R.attr.colorOnSurfaceVariant))
                        contentDescription = null
                        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
                        layoutParams = LinearLayout.LayoutParams(dp(20), dp(20))
                    }
                ).apply { setPadding(dp(16), dp(14), dp(16), dp(14)) }
                root.addView(row)
            }
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(card())
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: Holder, pos: Int) {
            val s = items[pos]
            h.name.text = s.name.ifEmpty { s.host }
            h.path.text = s.displayPath()
            h.chips.removeAllViews()
            h.chips.addView(chip(s.protocol.label,
                role(com.google.android.material.R.attr.colorSecondaryContainer),
                role(com.google.android.material.R.attr.colorOnSecondaryContainer)))
            s.supportsResume?.let { resume ->
                h.chips.addView(View(this@SettingsActivity).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(8), dp(1)) })
                h.chips.addView(if (resume) chip("Resume supported",
                    role(com.google.android.material.R.attr.colorPrimaryContainer),
                    role(com.google.android.material.R.attr.colorOnPrimaryContainer),
                    R.drawable.ic_check)
                else chip("No resume · fallback",
                    role(com.google.android.material.R.attr.colorSurfaceContainerHigh),
                    role(com.google.android.material.R.attr.colorOnSurfaceVariant),
                    R.drawable.ic_schedule))
            }
            h.root.setOnClickListener { onTap(s) }
            h.root.contentDescription = "Edit server ${h.name.text}, ${s.displayPath()}"
        }
    }

    private fun healthView(): View {
        val scroll = ScrollView(this).apply { clipToPadding = false }
        val col = vbox().apply { setPadding(dp(16), 0, dp(16), dp(24)) }
        val cardCol = vbox()
        var first = true
        fun row(icon: Int, name: String, reason: String, ok: Boolean, fix: () -> Unit) {
            if (!first) cardCol.addView(View(this).apply {
                setBackgroundColor(role(
                    com.google.android.material.R.attr.colorOutlineVariant))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, dp(1))
                    .apply { leftMargin = dp(72); rightMargin = dp(16) }
            })
            first = false
            val status: View = if (ok) chip("Ready",
                role(com.google.android.material.R.attr.colorPrimaryContainer),
                role(com.google.android.material.R.attr.colorOnPrimaryContainer),
                R.drawable.ic_check)
            else tonalBtn("Fix", R.drawable.ic_bolt) { fix() }.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(40))
            }
            val texts = vbox(
                text(name, Type.titleSmall),
                text(reason, Type.bodySmall,
                    com.google.android.material.R.attr.colorOnSurfaceVariant)
                    .apply { setPadding(0, dp(2), dp(12), 0) }
            ).apply { layoutParams = weight(); setPadding(dp(14), 0, 0, 0) }
            cardCol.addView(hbox(iconDisc(icon, discDp = 40, iconDp = 20,
                bgAttr = com.google.android.material.R.attr.colorSecondaryContainer,
                fgAttr = com.google.android.material.R.attr.colorOnSecondaryContainer),
                texts, status).apply {
                setPadding(dp(16), dp(12), dp(16), dp(12))
                minimumHeight = dp(64)
            })
        }
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        row(R.drawable.ic_bolt, "Notifications",
            "Live download/upload progress and failure alerts.", notifOk) {
            if (Build.VERSION.SDK_INT >= 33)
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        val pm = getSystemService(PowerManager::class.java)
        val battOk = pm.isIgnoringBatteryOptimizations(packageName)
        row(R.drawable.ic_schedule, "Battery unrestricted",
            "So Android does not kill long transfers in the background.", battOk) {
            materialDialog().setTitle("Battery unrestricted")
                .setMessage("Allow URL2Server to run in the background without battery restrictions.")
                .setPositiveButton("OK") { _, _ ->
                    runCatching {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:$packageName")))
                    }
                }.setNegativeButton("Cancel", null).show()
        }
        row(R.drawable.ic_wifi, "Internet",
            "Download from URLs and upload to your servers.", true) {}
        row(R.drawable.ic_download, "Foreground service",
            "Keeps transfers alive with a progress notification.", true) {}
        row(R.drawable.ic_play, "Start on boot",
            "Auto-resume transfers after the phone restarts.", true) {}
        row(R.drawable.ic_lock, "Wake lock",
            "Keeps the CPU awake while a transfer runs.", true) {}

        val healthCard = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            addView(cardCol)
        }
        col.addView(healthCard)

        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrDefault("?")
        val footer = card().apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(12) }
            addView(hbox(
                iconDisc(R.drawable.ic_rack, discDp = 40, iconDp = 20),
                vbox(
                    text("URL2Server $version", Type.titleSmall),
                    text("github.com/moos-labs/URL2Server", Type.bodySmall,
                        com.google.android.material.R.attr.colorPrimary)
                ).apply { layoutParams = weight(); setPadding(dp(14), 0, 0, 0) }
            ).apply { setPadding(dp(16), dp(14), dp(16), dp(14)) })
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/moos-labs/URL2Server")))
            }
            contentDescription = "URL2Server version $version, open GitHub repository"
        }
        col.addView(footer)
        scroll.addView(col)
        return scroll
    }
}
