package com.mooslabs.url2server

import com.google.android.material.dialog.MaterialAlertDialogBuilder
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.PowerManager
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class SettingsActivity : androidx.appcompat.app.AppCompatActivity() {
    private var tab = 0
    private lateinit var container: FrameLayout
    private lateinit var tabs: com.google.android.material.tabs.TabLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tabs = com.google.android.material.tabs.TabLayout(this).apply {
            addTab(newTab().setText("Servers"))
            addTab(newTab().setText("Health checks"))
            addOnTabSelectedListener(object :
                com.google.android.material.tabs.TabLayout.OnTabSelectedListener {
                override fun onTabSelected(t: com.google.android.material.tabs.TabLayout.Tab) {
                    tab = t.position; show() }
                override fun onTabUnselected(t: com.google.android.material.tabs.TabLayout.Tab) {}
                override fun onTabReselected(t: com.google.android.material.tabs.TabLayout.Tab) {}
            })
        }
        container = FrameLayout(this)
        setContentView(vbox(tabs,
            container.apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }).apply { setPadding(dp(8), dp(8), dp(8), dp(8)) })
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
        val list = RecyclerView(this).apply { layoutManager = LinearLayoutManager(this@SettingsActivity) }
        val adapter = ServerAdapter(Store(this).servers()) { s ->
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
        frame.addView(list)
        val fab = com.google.android.material.floatingactionbutton.FloatingActionButton(this).apply {
            setImageResource(android.R.drawable.ic_input_add)
            contentDescription = "Add server"
            setOnClickListener { startActivity(Intent(this@SettingsActivity, ServerEditActivity::class.java)) }
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END).apply { setMargins(0, 0, dp(16), dp(16)) }
        }
        frame.addView(fab)
        return frame
    }

    inner class ServerAdapter(val items: List<Server>, val onTap: (Server) -> Unit) :
        RecyclerView.Adapter<ServerAdapter.Holder>() {
        inner class Holder(val root: com.google.android.material.card.MaterialCardView) : RecyclerView.ViewHolder(root) {
            val name = textView("", 16f, bold = true)
            val path = textView("", 13f)
            init {
                val col = LinearLayout(this@SettingsActivity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(12), dp(10), dp(12), dp(10))
                    addView(name); addView(path)
                }
                root.addView(col)
                root.radius = dp(12).toFloat(); root.cardElevation = dp(2).toFloat()
                root.layoutParams = RecyclerView.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    .apply { bottomMargin = dp(8); leftMargin = dp(4); rightMargin = dp(4) }
            }
        }
        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(com.google.android.material.card.MaterialCardView(this@SettingsActivity))
        override fun getItemCount() = items.size
        override fun onBindViewHolder(h: Holder, pos: Int) {
            val s = items[pos]
            h.name.text = s.name.ifEmpty { s.host }
            h.path.text = s.displayPath() +
                (s.supportsResume?.let { if (it) "  • resume ✓" else "  • no resume (fallback)" } ?: "")
            h.root.setOnClickListener { onTap(s) }
        }
    }

    private fun healthView(): View {
        val scroll = ScrollView(this)
        val col = vbox().apply { setPadding(dp(8), dp(8), dp(8), dp(8)) }
        fun row(name: String, reason: String, ok: Boolean, fix: () -> Unit) {
            val status: View = if (ok) textView("✓", 18f, bold = true).apply {
                setTextColor(Color.parseColor("#2E7D32"))
            } else btn("Fix") { fix() }
            col.addView(hbox(textView(name, 15f, bold = true).apply { layoutParams = weight() }, status))
            col.addView(textView(reason, 13f).apply { setPadding(0, 0, 0, dp(12)) })
        }
        val notifOk = Build.VERSION.SDK_INT < 33 ||
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
                PackageManager.PERMISSION_GRANTED
        row("Notifications", "Live download/upload progress and failure alerts.", notifOk) {
            if (Build.VERSION.SDK_INT >= 33)
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 2)
        }
        val pm = getSystemService(PowerManager::class.java)
        val battOk = pm.isIgnoringBatteryOptimizations(packageName)
        row("Battery unrestricted", "So Android does not kill long transfers in the background.", battOk) {
            MaterialAlertDialogBuilder(this).setTitle("Battery unrestricted")
                .setMessage("Allow URL2Server to run in the background without battery restrictions.")
                .setPositiveButton("OK") { _, _ ->
                    runCatching {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                            Uri.parse("package:$packageName")))
                    }
                }.setNegativeButton("Cancel", null).show()
        }
        row("Internet", "Download from URLs and upload to your servers.", true) {}
        row("Foreground service", "Keeps transfers alive with a progress notification.", true) {}
        row("Start on boot", "Auto-resume transfers after the phone restarts.", true) {}
        row("Wake lock", "Keeps the CPU awake while a transfer runs.", true) {}
        val version = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrDefault("?")
        col.addView(textView("Version $version", 14f, bold = true).apply { setPadding(0, dp(16), 0, dp(4)) })
        col.addView(textView("https://github.com/moos-labs/URL2Server", 14f).apply {
            setTextColor(Color.parseColor("#1565C0"))
            setOnClickListener {
                startActivity(Intent(Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/moos-labs/URL2Server")))
            }
        })
        scroll.addView(col)
        return scroll
    }
}
