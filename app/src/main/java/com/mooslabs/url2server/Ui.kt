package com.mooslabs.url2server

import android.app.Activity
import android.content.Context
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.textView(text: String, size: Float = 15f, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text; textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

/** Material 3 outlined text field; returns layout, edit via [fieldOf]. */
fun Context.textField(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): TextInputLayout {
    val edit = TextInputEditText(this).apply { this.inputType = inputType; textSize = 15f }
    return TextInputLayout(this, null,
        com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        this.hint = hint
        addView(edit)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6); bottomMargin = dp(6) }
    }
}
fun TextInputLayout.fieldText(): String = editText?.text?.toString().orEmpty()
fun TextInputLayout.setFieldText(v: String) { editText?.setText(v) }

fun Context.btn(text: String, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply { this.text = text; setOnClickListener { onClick() } }

fun Context.outlinedBtn(text: String, onClick: () -> Unit): MaterialButton =
    MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle)
        .apply { this.text = text; setOnClickListener { onClick() } }

fun Context.vbox(vararg views: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    views.forEach { addView(it) }
}
fun Context.hbox(vararg views: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    views.forEach { addView(it) }
}
fun View.weight(w: Float = 1f): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w)

fun fmtDate(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ts))

fun Activity.confirm(title: String, msg: String, onYes: () -> Unit) {
    MaterialAlertDialogBuilder(this).setTitle(title).setMessage(msg)
        .setPositiveButton("Yes") { _, _ -> onYes() }
        .setNegativeButton("No", null).show()
}
fun Activity.info(title: String, msg: String) {
    MaterialAlertDialogBuilder(this).setTitle(title).setMessage(msg)
        .setPositiveButton("OK", null).show()
}

/** Material progress bar with labels overlaid: left "% @ speed", right total. */
class LabeledBar(ctx: Context) : FrameLayout(ctx) {
    private val bar = LinearProgressIndicator(ctx).apply {
        max = 100; progress = 0; trackThickness = ctx.dp(20)
        trackCornerRadius = ctx.dp(6)
    }
    val left = ctx.textView("", 12f).apply { setPadding(ctx.dp(8), 0, 0, 0) }
    val right = ctx.textView("", 12f).apply {
        gravity = Gravity.END; setPadding(0, 0, ctx.dp(8), 0)
    }
    init {
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, ctx.dp(20)))
        addView(left, LayoutParams(LayoutParams.WRAP_CONTENT, ctx.dp(20),
            Gravity.START or Gravity.CENTER_VERTICAL))
        addView(right, LayoutParams(LayoutParams.WRAP_CONTENT, ctx.dp(20),
            Gravity.END or Gravity.CENTER_VERTICAL))
        layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ctx.dp(20)).apply {
            topMargin = ctx.dp(3); bottomMargin = ctx.dp(3)
        }
    }
    fun set(done: Long, total: Long, speedBps: Long, paused: Boolean, label: String) {
        bar.isIndeterminate = total <= 0 && done > 0 && !paused
        if (!bar.isIndeterminate)
            bar.progress = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
        left.text = if (paused) "$label paused"
            else "$label ${Fmt.pct(done, total)} @ ${Fmt.speed(speedBps)}"
        right.text = Fmt.size(done)
    }
}
