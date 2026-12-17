package com.mooslabs.url2server

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.Color
import android.graphics.Typeface
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

fun Context.textView(text: String, size: Float = 15f, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text; textSize = size
        if (bold) setTypeface(typeface, Typeface.BOLD)
        setTextColor(Color.parseColor("#212121"))
    }

fun Context.editText(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT): EditText =
    EditText(this).apply { this.hint = hint; this.inputType = inputType; textSize = 15f }

fun Context.btn(text: String, onClick: () -> Unit): Button =
    Button(this).apply { this.text = text; setOnClickListener { onClick() } }

fun Context.vbox(vararg views: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    views.forEach { addView(it) }
}
fun Context.hbox(vararg views: View): LinearLayout = LinearLayout(this).apply {
    orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
    views.forEach { addView(it) }
}
fun View.matchWrap(): ViewGroup.LayoutParams =
    LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
fun View.weight(w: Float = 1f): LinearLayout.LayoutParams =
    LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w)

fun fmtDate(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ts))

fun Activity.confirm(title: String, msg: String, onYes: () -> Unit) {
    AlertDialog.Builder(this).setTitle(title).setMessage(msg)
        .setPositiveButton("Yes") { _, _ -> onYes() }
        .setNegativeButton("No", null).show()
}
fun Activity.info(title: String, msg: String) {
    AlertDialog.Builder(this).setTitle(title).setMessage(msg)
        .setPositiveButton("OK", null).show()
}

/** Progress bar with text inside: left label, right label. */
class LabeledBar(ctx: Context) : FrameLayout(ctx) {
    private val bar = ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal).apply {
        max = 100; progress = 0
        progressDrawable = ctx.getDrawable(android.R.drawable.progress_horizontal)
    }
    val left = ctx.textView("", 12f).apply { setTextColor(Color.WHITE); setPadding(ctx.dp(6), 0, 0, 0) }
    val right = ctx.textView("", 12f).apply {
        setTextColor(Color.WHITE); gravity = Gravity.END; setPadding(0, 0, ctx.dp(6), 0)
    }
    init {
        setBackgroundColor(Color.parseColor("#BDBDBD"))
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, ctx.dp(20)))
        addView(left, LayoutParams(LayoutParams.WRAP_CONTENT, ctx.dp(20), Gravity.START or Gravity.CENTER_VERTICAL))
        addView(right, LayoutParams(LayoutParams.WRAP_CONTENT, ctx.dp(20), Gravity.END or Gravity.CENTER_VERTICAL))
        layoutParams = LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, ctx.dp(20)).apply {
            topMargin = ctx.dp(2); bottomMargin = ctx.dp(2)
        }
    }
    fun set(done: Long, total: Long, speedBps: Long, paused: Boolean, label: String) {
        bar.progress = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
        bar.isIndeterminate = total <= 0 && done > 0 && !paused
        left.text = if (paused) "$label paused"
            else "$label ${Fmt.pct(done, total)} @ ${Fmt.speed(speedBps)}"
        right.text = Fmt.size(done)
    }
}
