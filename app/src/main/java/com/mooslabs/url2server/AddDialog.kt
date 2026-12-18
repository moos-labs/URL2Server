package com.mooslabs.url2server

import android.app.Dialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.LinearLayout
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.textfield.TextInputLayout

/**
 * Add-file dialog (Stitch, 24dp shape): labels above outlined 14dp
 * fields, paste icon in the URL field, "Destination server" label with
 * "+ Add server" teal text at the right, dropdown field, buttons
 * Cancel (text) · After Active (tonal pill) · Start (filled teal pill).
 * From the share sheet ([allowAddServer]=false) it is a bottom sheet
 * with a drag handle and no Add server. [onAddServer] opens the
 * add-server screen; caller reopens this dialog with the new server
 * preselected when it returns.
 */
fun AppCompatActivity.showAddDialog(
    prefillUrl: String = "",
    allowAddServer: Boolean = true,
    preselectServerId: Long = 0,
    onAddServer: ((String) -> Unit)? = null,
    onDone: (() -> Unit)? = null
) {
    val servers = Store(this).servers()
    if (servers.isEmpty()) {
        // No fake "(no servers)" entry: route to add-server, or explain.
        var emptyDlg: Dialog? = null
        val body = vbox(
            text("Add a server first", Type.headline),
            text("Files stream to a server you own — add one to continue.",
                Type.bodyMedium,
                com.google.android.material.R.attr.colorOnSurfaceVariant)
                .apply { setPadding(0, dp(8), 0, 0) },
            hbox(View(this).apply { layoutParams = weight() },
                textBtn(if (allowAddServer) "Cancel" else "Close") {
                    emptyDlg?.dismiss(); onDone?.invoke() },
                if (allowAddServer) btn("Add server") {
                    emptyDlg?.dismiss(); onAddServer?.invoke(prefillUrl) }
                    .apply { layoutParams = LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
                        .apply { leftMargin = dp(8) } }
                else View(this))
                .apply { setPadding(0, dp(16), 0, 0) }
        ).apply { setPadding(dp(24), dp(24), dp(24), dp(20)) }
        emptyDlg = materialDialog().setView(body)
            .setOnCancelListener { onDone?.invoke() }.create()
        emptyDlg.show()
        return
    }
    val urlField = textField("https://…", InputType.TYPE_TEXT_VARIATION_URI)
        .apply {
            setFieldText(prefillUrl)
            endIconMode = TextInputLayout.END_ICON_CUSTOM
            setEndIconDrawable(R.drawable.ic_paste)
            endIconContentDescription = "Paste from clipboard"
            setEndIconOnClickListener {
                val clip = getSystemService(ClipboardManager::class.java)
                    ?.primaryClip
                val pasted = clip?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)?.coerceToText(this@showAddDialog)?.toString()
                if (!pasted.isNullOrBlank()) setFieldText(pasted.trim())
                else Toast.makeText(this@showAddDialog,
                    "Clipboard is empty", Toast.LENGTH_SHORT).show()
            }
        }

    val names = servers.map {
        "${it.name.ifEmpty { it.host }} — ${Paths.normalizeDir(it.path)}"
    }
    val (serverField, dropdown) = dropdownField("Destination server")
    dropdown.setAdapter(ArrayAdapter(this,
        android.R.layout.simple_dropdown_item_1line, names))
    var dlg: Dialog? = null
    var selectedPos = servers.indexOfFirst { it.id == preselectServerId }
        .takeIf { it >= 0 } ?: 0
    dropdown.setText(names.getOrElse(selectedPos) { names.first() }, false)
    dropdown.setOnItemClickListener { _, _, pos, _ -> selectedPos = pos }

    // Stitch narrow-safe layout (2026-12-18): stacked full-width
    // Start / After Active, Cancel centered below. The old one-row
    // Cancel+After Active+Start overflowed and clipped Start.
    fun fullWidth(b: com.google.android.material.button.MaterialButton) = b.apply {
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, dp(52))
    }
    val buttons = vbox(
        fullWidth(btn("Start") {
            dlg?.let { handleAdd(urlField.fieldText().trim(), selectedPos,
                servers, queued = false, it, onDone) } }),
        fullWidth(tonalBtn("After Active") {
            dlg?.let { handleAdd(urlField.fieldText().trim(), selectedPos,
                servers, queued = true, it, onDone) } })
            .apply { (layoutParams as LinearLayout.LayoutParams).topMargin = dp(10) },
        textBtn("Cancel") { dlg?.dismiss(); onDone?.invoke() }.apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, dp(48)).apply {
                gravity = Gravity.CENTER_HORIZONTAL; topMargin = dp(4) }
        }
    ).apply { setPadding(0, dp(20), 0, 0) }

    val destLabelRow = hbox(
        fieldLabel("Destination server").apply {
            layoutParams = weight(); setPadding(dp(2), dp(14), dp(2), dp(6)) },
        if (allowAddServer) text("+ Add server", Type.labelLarge,
            com.google.android.material.R.attr.colorPrimary).apply {
            setPadding(dp(12), dp(14), dp(2), dp(6))
            isClickable = true; isFocusable = true
            contentDescription = "Add server"
            val ripple = android.util.TypedValue().also {
                theme.resolveAttribute(
                    android.R.attr.selectableItemBackgroundBorderless, it, true) }
            setBackgroundResource(ripple.resourceId)
            setOnClickListener {
                dlg?.dismiss(); onAddServer?.invoke(urlField.fieldText().trim())
            }
        } else View(this)
    )

    val content = vbox(
        text(if (allowAddServer) "Add file" else "Send to server", Type.headline),
        fieldLabel("File URL"), urlField,
        destLabelRow, serverField, buttons
    )

    if (allowAddServer) {
        content.setPadding(dp(24), dp(24), dp(24), dp(20))
        dlg = materialDialog().setView(content)
            .setOnCancelListener { onDone?.invoke() }.create()
        dlg.show()
    } else {
        // Share intent: bottom sheet with drag handle, no Add server.
        val handle = View(this).apply {
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dpF(2f)
                setColor(role(com.google.android.material.R.attr.colorOutline))
            }
            layoutParams = LinearLayout.LayoutParams(dp(36), dp(4)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(10); bottomMargin = dp(14)
            }
        }
        // Scrollable so selector + buttons stay reachable with the
        // keyboard up / large system text (Ins review 2026-12-18).
        val scroll = android.widget.ScrollView(this).apply { addView(content) }
        val sheet = vbox(handle, scroll).apply {
            setPadding(dp(20), 0, dp(20), dp(20))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadii = floatArrayOf(dpF(24f), dpF(24f), dpF(24f), dpF(24f),
                    0f, 0f, 0f, 0f)
                setColor(role(
                    com.google.android.material.R.attr.colorSurfaceContainerLow))
            }
        }
        dlg = BottomSheetDialog(this).apply {
            setContentView(sheet)
            setOnCancelListener { onDone?.invoke() }
        }
        dlg.show()
        // Bug fix (device test 2026-12-18): sheet opened collapsed,
        // showing only the URL field; selector + buttons were below
        // the fold. Always open fully expanded, never collapsed.
        val sheetView = dlg.findViewById<View>(
            com.google.android.material.R.id.design_bottom_sheet)
        sheetView?.let {
            com.google.android.material.bottomsheet.BottomSheetBehavior
                .from(it).apply {
                    isFitToContents = true
                    skipCollapsed = true
                    state = com.google.android.material.bottomsheet
                        .BottomSheetBehavior.STATE_EXPANDED
                }
        }
    }
}

private fun AppCompatActivity.handleAdd(
    url: String, pos: Int, servers: List<Server>, queued: Boolean,
    dlg: Dialog, onDone: (() -> Unit)?
) {
    if (servers.isEmpty() || pos !in servers.indices) {
        Toast.makeText(this, "Add a server first", Toast.LENGTH_LONG).show(); return
    }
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

class ShareActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        val text = intent?.getStringExtra(Intent.EXTRA_TEXT) ?: ""
        val url = Regex("https?://\\S+").find(text)?.value ?: text.trim()
        showAddDialog(prefillUrl = url, allowAddServer = false) { finish() }
    }
}
