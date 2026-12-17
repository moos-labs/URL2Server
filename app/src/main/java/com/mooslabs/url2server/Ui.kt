package com.mooslabs.url2server

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.CircularProgressIndicator
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.MaterialAutoCompleteTextView
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * URL2Server design system (Material 3, seed teal #36E2C8 / navy
 * #172A42 -> #09121F; full tokens in art/DESIGN.md).
 *
 * Rules every screen follows:
 *  - 16dp screen padding, 12dp card gaps, 20dp card radius, 24dp dialogs.
 *  - Tonal elevation only: cards sit on surfaceContainerLow with a
 *    hairline outlineVariant stroke, no drop shadows, no harsh borders.
 *  - Colors always come from theme roles (dynamic-color friendly);
 *    the only fixed hues are the two progress lanes (download teal,
 *    upload blue) and swipe/status semantics.
 *  - 48dp minimum touch targets, content descriptions on icon controls.
 */

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
fun Context.dpF(v: Float): Float = v * resources.displayMetrics.density

/** Resolve a Material color role (e.g. R.attr.colorPrimary) for this theme. */
fun Context.role(attr: Int): Int = MaterialColors.getColor(this, attr, Color.MAGENTA)

val Context.isNight: Boolean
    get() = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
        Configuration.UI_MODE_NIGHT_YES

// ---------------------------------------------------------------- text

/** M3 type scale shortcuts (expressive but dense network-tool feel). */
object Type {
    val headline = com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall
    val titleLarge = com.google.android.material.R.style.TextAppearance_Material3_TitleLarge
    val titleMedium = com.google.android.material.R.style.TextAppearance_Material3_TitleMedium
    val titleSmall = com.google.android.material.R.style.TextAppearance_Material3_TitleSmall
    val bodyLarge = com.google.android.material.R.style.TextAppearance_Material3_BodyLarge
    val bodyMedium = com.google.android.material.R.style.TextAppearance_Material3_BodyMedium
    val bodySmall = com.google.android.material.R.style.TextAppearance_Material3_BodySmall
    val labelLarge = com.google.android.material.R.style.TextAppearance_Material3_LabelLarge
    val labelMedium = com.google.android.material.R.style.TextAppearance_Material3_LabelMedium
    val labelSmall = com.google.android.material.R.style.TextAppearance_Material3_LabelSmall
}

fun Context.text(text: String, appearance: Int = Type.bodyMedium,
                 colorAttr: Int = com.google.android.material.R.attr.colorOnSurface): TextView =
    TextView(this).apply {
        this.text = text
        setTextAppearance(appearance)
        setTextColor(role(colorAttr))
        includeFontPadding = false
    }

fun Context.textView(text: String, size: Float = 15f, bold: Boolean = false): TextView =
    TextView(this).apply {
        this.text = text; textSize = size
        setTextColor(role(com.google.android.material.R.attr.colorOnSurface))
        if (bold) setTypeface(typeface, Typeface.BOLD)
    }

fun Context.sectionHeader(text: String): TextView =
    text(text.uppercase(Locale.US), Type.labelMedium,
        com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
        letterSpacing = 0.08f
        setPadding(dp(4), dp(18), dp(4), dp(8))
    }

// ---------------------------------------------------------------- layout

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
fun View.matchWrap(): LinearLayout.LayoutParams = LinearLayout.LayoutParams(
    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
fun Context.spacer(h: Int): View = View(this).apply {
    layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(h))
}

// ---------------------------------------------------------------- buttons

private fun MaterialButton.stylePill(iconRes: Int?, fg: Int) {
    cornerRadius = context.dp(999)
    minHeight = context.dp(48)
    isAllCaps = false
    insetTop = 0; insetBottom = 0
    if (iconRes != null) {
        icon = ContextCompat.getDrawable(context, iconRes)
        iconTint = ColorStateList.valueOf(fg)
        iconSize = context.dp(20)
        iconPadding = context.dp(8)
        iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
    }
}

/** Filled primary button. */
fun Context.btn(text: String, iconRes: Int? = null, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        stylePill(iconRes, role(com.google.android.material.R.attr.colorOnPrimary))
        setOnClickListener { onClick() }
    }

/** Filled-tonal secondary button (primaryContainer). */
fun Context.tonalBtn(text: String, iconRes: Int? = null, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        backgroundTintList = ColorStateList.valueOf(
            role(com.google.android.material.R.attr.colorPrimaryContainer))
        setTextColor(role(com.google.android.material.R.attr.colorOnPrimaryContainer))
        stylePill(iconRes, role(com.google.android.material.R.attr.colorOnPrimaryContainer))
        setOnClickListener { onClick() }
    }

fun Context.outlinedBtn(text: String, iconRes: Int? = null, onClick: () -> Unit): MaterialButton =
    MaterialButton(this, null,
        com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
        this.text = text
        stylePill(iconRes, role(com.google.android.material.R.attr.colorPrimary))
        setOnClickListener { onClick() }
    }

fun Context.textBtn(text: String, onClick: () -> Unit): MaterialButton =
    MaterialButton(this, null,
        com.google.android.material.R.attr.borderlessButtonStyle).apply {
        this.text = text
        stylePill(null, role(com.google.android.material.R.attr.colorPrimary))
        setOnClickListener { onClick() }
    }

/**
 * Round icon control, 48dp target. [filled] = primary disc (the "+"),
 * [tonal] = surfaceContainerHigh disc, else borderless ripple.
 */
fun Context.iconBtn(iconRes: Int, desc: String, filled: Boolean = false,
                    tonal: Boolean = false, onClick: () -> Unit): ImageButton {
    val fg = when {
        filled -> role(com.google.android.material.R.attr.colorOnPrimary)
        tonal -> role(com.google.android.material.R.attr.colorOnSurface)
        else -> role(com.google.android.material.R.attr.colorOnSurfaceVariant)
    }
    return ImageButton(this).apply {
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(fg)
        contentDescription = desc
        scaleType = ImageView.ScaleType.CENTER
        val ripple = android.util.TypedValue().also {
            theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, it, true)
        }
        if (filled || tonal) {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(role(if (filled)
                    com.google.android.material.R.attr.colorPrimary
                else com.google.android.material.R.attr.colorSurfaceContainerHigh))
            }
            foreground = ContextCompat.getDrawable(context, ripple.resourceId)
        } else setBackgroundResource(ripple.resourceId)
        layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        setOnClickListener { onClick() }
    }
}

/** Icon inside a tonal disc — card/row leading visual. */
fun Context.iconDisc(iconRes: Int, discDp: Int = 44, iconDp: Int = 22,
                     bgAttr: Int = com.google.android.material.R.attr.colorPrimaryContainer,
                     fgAttr: Int = com.google.android.material.R.attr.colorOnPrimaryContainer,
                     desc: String? = null): FrameLayout {
    val img = ImageView(this).apply {
        setImageResource(iconRes)
        imageTintList = ColorStateList.valueOf(role(fgAttr))
        contentDescription = desc
        importantForAccessibility = if (desc == null)
            View.IMPORTANT_FOR_ACCESSIBILITY_NO else View.IMPORTANT_FOR_ACCESSIBILITY_YES
    }
    return FrameLayout(this).apply {
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(role(bgAttr))
        }
        addView(img, FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(discDp), dp(discDp))
    }
}

// ---------------------------------------------------------------- top bar

/**
 * App top bar: optional leading control, title + optional subtitle,
 * optional trailing control. 16dp gutters, 64dp tall.
 */
fun Context.topBar(title: String, subtitle: String? = null,
                   leading: View? = null, trailing: View? = null): LinearLayout {
    val titles = vbox(
        text(title, Type.titleLarge).apply {
            setTypeface(typeface, Typeface.BOLD); maxLines = 1
        },
        if (subtitle != null) text(subtitle, Type.bodySmall,
            com.google.android.material.R.attr.colorOnSurfaceVariant)
            .apply { maxLines = 1 } else spacer(0)
    ).apply { layoutParams = weight(); setPadding(dp(4), 0, dp(4), 0) }
    return hbox().apply {
        minimumHeight = dp(64)
        setPadding(dp(4), dp(8), dp(4), dp(4))
        leading?.let { addView(it) }
        addView(titles)
        trailing?.let { addView(it) }
    }
}

// ---------------------------------------------------------------- segmented tabs

/**
 * Pill segmented control (replaces stock TabLayout): a
 * surfaceContainer track, the selected segment is a filled primary
 * pill. Labels can carry live counts via [setLabel].
 */
class SegmentedTabs(ctx: Context, labels: List<String>,
                    private val onSelect: (Int) -> Unit) : LinearLayout(ctx) {
    private val segments = mutableListOf<TextView>()
    var selected: Int = 0
        private set

    init {
        orientation = HORIZONTAL
        background = GradientDrawable().apply {
            cornerRadius = ctx.dpF(999f)
            setColor(ctx.role(com.google.android.material.R.attr.colorSurfaceContainer))
        }
        setPadding(ctx.dp(4), ctx.dp(4), ctx.dp(4), ctx.dp(4))
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(52)).apply {
            leftMargin = ctx.dp(16); rightMargin = ctx.dp(16)
            topMargin = ctx.dp(4); bottomMargin = ctx.dp(12)
        }
        labels.forEachIndexed { i, label ->
            val seg = ctx.text(label, Type.labelLarge).apply {
                gravity = Gravity.CENTER
                minHeight = ctx.dp(44)
                isClickable = true; isFocusable = true
                contentDescription = label
                layoutParams = LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                setOnClickListener { select(i, notify = true) }
            }
            segments.add(seg); addView(seg)
        }
        paint()
    }

    fun setLabel(i: Int, label: String) {
        segments.getOrNull(i)?.let { it.text = label; it.contentDescription = label }
    }

    fun select(i: Int, notify: Boolean = false) {
        if (i == selected && !notify) { paint(); return }
        selected = i; paint()
        if (notify) onSelect(i)
    }

    private fun paint() {
        segments.forEachIndexed { i, seg ->
            val on = i == selected
            seg.isSelected = on
            seg.background = if (on) GradientDrawable().apply {
                cornerRadius = context.dpF(999f)
                setColor(context.role(com.google.android.material.R.attr.colorPrimary))
            } else null
            seg.setTextColor(context.role(if (on)
                com.google.android.material.R.attr.colorOnPrimary
            else com.google.android.material.R.attr.colorOnSurfaceVariant))
            seg.setTypeface(seg.typeface, if (on) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}

// ---------------------------------------------------------------- cards & chips

/** Tonal card: 20dp radius, no shadow, hairline outlineVariant. */
fun Context.card(): MaterialCardView = MaterialCardView(this).apply {
    radius = dpF(20f)
    cardElevation = 0f
    strokeWidth = dp(1)
    strokeColor = role(com.google.android.material.R.attr.colorOutlineVariant)
    setCardBackgroundColor(role(
        com.google.android.material.R.attr.colorSurfaceContainerLow))
    layoutParams = RecyclerParams.card(context)
}

object RecyclerParams {
    fun card(ctx: Context): androidx.recyclerview.widget.RecyclerView.LayoutParams =
        androidx.recyclerview.widget.RecyclerView.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            leftMargin = ctx.dp(16); rightMargin = ctx.dp(16)
            bottomMargin = ctx.dp(12)
        }
}

/** Small tonal chip (8dp radius per tokens), optional leading icon. */
fun Context.chip(label: String, bg: Int, fg: Int, iconRes: Int? = null): TextView =
    text(label, Type.labelMedium).apply {
        setTextColor(fg)
        background = GradientDrawable().apply {
            cornerRadius = dpF(8f); setColor(bg)
        }
        setPadding(dp(10), dp(4), dp(10), dp(4))
        gravity = Gravity.CENTER
        maxLines = 1
        if (iconRes != null) {
            val d = ContextCompat.getDrawable(context, iconRes)?.mutate()
            d?.setTint(fg); d?.setBounds(0, 0, dp(14), dp(14))
            setCompoundDrawables(d, null, null, null)
            compoundDrawablePadding = dp(5)
        }
    }

/** Status chip with semantic tonal colors for a transfer state. */
fun Context.statusChip(state: TState, error: String = ""): TextView {
    fun r(attr: Int) = role(attr)
    val primaryC = r(com.google.android.material.R.attr.colorPrimaryContainer)
    val onPrimaryC = r(com.google.android.material.R.attr.colorOnPrimaryContainer)
    val (label, bg, fg, icon) = when (state) {
        TState.COMPLETED -> Quad("Completed", primaryC, onPrimaryC, R.drawable.ic_check)
        TState.CANCELLED -> Quad("Cancelled",
            r(com.google.android.material.R.attr.colorSurfaceContainerHigh),
            r(com.google.android.material.R.attr.colorOnSurfaceVariant), R.drawable.ic_close)
        TState.FAILED -> Quad("Failed",
            r(com.google.android.material.R.attr.colorErrorContainer),
            r(com.google.android.material.R.attr.colorOnErrorContainer), R.drawable.ic_error)
        TState.PAUSED -> Quad("Paused",
            if (isNight) Color.parseColor("#4A3205") else Color.parseColor("#FEF3C7"),
            if (isNight) Color.parseColor("#FDE68A") else Color.parseColor("#92400E"),
            R.drawable.ic_pause)
        TState.QUEUED -> Quad("Queued",
            r(com.google.android.material.R.attr.colorTertiaryContainer),
            r(com.google.android.material.R.attr.colorOnTertiaryContainer),
            R.drawable.ic_schedule)
        TState.RUNNING -> Quad(if (error.isNotEmpty()) "Retrying" else "Transferring",
            primaryC, onPrimaryC, R.drawable.ic_bolt)
    }
    return chip(label, bg, fg, icon)
}

private data class Quad(val a: String, val b: Int, val c: Int, val d: Int)

// ---------------------------------------------------------------- empty state

fun Context.emptyState(iconRes: Int, title: String, body: String,
                       actionLabel: String? = null,
                       onAction: (() -> Unit)? = null): LinearLayout =
    vbox(
        ImageView(this).apply {
            setImageResource(iconRes)
            imageTintList = ColorStateList.valueOf(
                role(com.google.android.material.R.attr.colorOnSurfaceVariant))
            alpha = 0.3f
            contentDescription = null
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(88), dp(88))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
        },
        text(title, Type.titleMedium).apply {
            gravity = Gravity.CENTER; setPadding(dp(24), dp(16), dp(24), dp(6))
        },
        text(body, Type.bodyMedium,
            com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
            gravity = Gravity.CENTER; setPadding(dp(40), 0, dp(40), dp(16))
        },
        if (actionLabel != null && onAction != null)
            tonalBtn(actionLabel, R.drawable.ic_add, onAction).apply {
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, dp(48))
                    .apply { gravity = Gravity.CENTER_HORIZONTAL }
            } else spacer(0)
    ).apply {
        gravity = Gravity.CENTER
        setPadding(dp(16), dp(32), dp(16), dp(32))
        layoutParams = FrameLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
    }

// ---------------------------------------------------------------- fields

/** M3 outlined field, 16dp corners, optional leading icon. */
fun Context.textField(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT,
                      iconRes: Int? = null): TextInputLayout {
    val edit = TextInputEditText(this).apply {
        this.inputType = inputType
        setTextAppearance(Type.bodyLarge)
    }
    return TextInputLayout(this, null,
        com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        this.hint = hint
        setBoxCornerRadii(dpF(16f), dpF(16f), dpF(16f), dpF(16f))
        if (iconRes != null) setStartIconDrawable(iconRes)
        addView(edit)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6); bottomMargin = dp(6) }
    }
}

/** M3 exposed-dropdown field; drive [MaterialAutoCompleteTextView] inside. */
fun Context.dropdownField(hint: String, iconRes: Int? = null):
        Pair<TextInputLayout, MaterialAutoCompleteTextView> {
    val auto = MaterialAutoCompleteTextView(this).apply {
        inputType = InputType.TYPE_NULL; keyListener = null
        setTextAppearance(Type.bodyLarge)
    }
    val layout = TextInputLayout(this, null,
        com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        this.hint = hint
        setBoxCornerRadii(dpF(16f), dpF(16f), dpF(16f), dpF(16f))
        endIconMode = TextInputLayout.END_ICON_DROPDOWN_MENU
        if (iconRes != null) setStartIconDrawable(iconRes)
        addView(auto)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            .apply { topMargin = dp(6); bottomMargin = dp(6) }
    }
    return layout to auto
}

fun TextInputLayout.fieldText(): String = editText?.text?.toString().orEmpty()
fun TextInputLayout.setFieldText(v: String) { editText?.setText(v) }

// ---------------------------------------------------------------- dialogs

/** Dialog builder; 24dp shape + tonal surface come from AppTheme's
 *  materialAlertDialogTheme overlay. */
fun Context.materialDialog(): MaterialAlertDialogBuilder =
    MaterialAlertDialogBuilder(this)

fun Activity.confirm(title: String, msg: String, onYes: () -> Unit) {
    materialDialog().setTitle(title).setMessage(msg)
        .setPositiveButton("Yes") { _, _ -> onYes() }
        .setNegativeButton("No", null).show()
}
fun Activity.info(title: String, msg: String) {
    materialDialog().setTitle(title).setMessage(msg)
        .setPositiveButton("OK", null).show()
}

/** Non-cancelable loading dialog with a proper M3 spinner + label. */
fun Activity.loadingDialog(label: String): androidx.appcompat.app.AlertDialog {
    val row = hbox(
        CircularProgressIndicator(this).apply {
            isIndeterminate = true
            indicatorSize = dp(36); trackThickness = dp(4)
            setIndicatorColor(role(com.google.android.material.R.attr.colorPrimary))
            layoutParams = LinearLayout.LayoutParams(dp(48), dp(48))
        },
        text(label, Type.bodyLarge).apply { setPadding(dp(16), 0, 0, 0) }
    ).apply { setPadding(dp(24), dp(20), dp(24), dp(20)) }
    return materialDialog().setView(row).setCancelable(false).create()
        .also { it.show() }
}

// ---------------------------------------------------------------- swipe

/**
 * Paint a swipe-action background behind a card: rounded tonal slab in
 * the action color with icon + label revealed at the swiped edge.
 * [rightLabel]/[rightIcon] show when swiping right (dX > 0), left pair
 * when swiping left. Colors: positive = teal, destructive = soft red.
 */
fun Context.drawSwipe(c: Canvas, v: View, dX: Float,
                      rightLabel: String, rightIcon: Int, rightColor: Int,
                      leftLabel: String, leftIcon: Int, leftColor: Int) {
    if (dX == 0f) return
    val radius = dpF(20f)
    val rect = RectF(v.left.toFloat(), v.top.toFloat(),
        v.right.toFloat(), v.bottom.toFloat())
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (dX > 0) rightColor else leftColor
    }
    c.save()
    val clip = android.graphics.Path().apply {
        addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW)
    }
    c.clipPath(clip)
    if (dX > 0) c.drawRect(rect.left, rect.top, rect.left + dX, rect.bottom, paint)
    else c.drawRect(rect.right + dX, rect.top, rect.right, rect.bottom, paint)
    val reveal = kotlin.math.abs(dX)
    val label0 = if (dX > 0) rightLabel else leftLabel
    val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = dpF(13f)
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    if (reveal > dp(64) + labelPaint.measureText(label0)) {
        val icon = ContextCompat.getDrawable(this,
            if (dX > 0) rightIcon else leftIcon)?.mutate()
        val cy = rect.centerY()
        val iconSize = dp(24)
        val edgeX = if (dX > 0) rect.left + dp(20) else rect.right - dp(20) - iconSize
        icon?.setTint(Color.WHITE)
        icon?.setBounds(edgeX.toInt(), (cy - iconSize / 2).toInt(),
            (edgeX + iconSize).toInt(), (cy + iconSize / 2).toInt())
        icon?.draw(c)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE; textSize = dpF(13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val label = if (dX > 0) rightLabel else leftLabel
        val tx = if (dX > 0) edgeX + iconSize + dp(8)
                 else edgeX - dp(8) - tp.measureText(label)
        c.drawText(label, tx, cy - (tp.descent() + tp.ascent()) / 2, tp)
    }
    c.restore()
}

val Context.swipePositive: Int get() = if (isNight) Color.parseColor("#008572")
    else Color.parseColor("#0B7A68")
val Context.swipeDestructive: Int get() = Color.parseColor("#D64545")
val Context.swipeNeutral: Int get() = if (isNight) Color.parseColor("#B45309")
    else Color.parseColor("#D97706")

// ---------------------------------------------------------------- progress

/**
 * One transfer lane: icon + "% @ speed" left, "done / total" right,
 * over an 8dp rounded-cap M3 bar. Download = teal, upload = blue.
 */
class LabeledBar(ctx: Context, private val upload: Boolean) : LinearLayout(ctx) {
    private val bar = LinearProgressIndicator(ctx).apply {
        max = 100; progress = 0
        trackThickness = ctx.dp(8)
        trackCornerRadius = ctx.dp(4)
        setIndicatorColor(ctx.role(if (upload)
            com.google.android.material.R.attr.colorTertiary
        else com.google.android.material.R.attr.colorPrimary))
        setTrackColor(ctx.role(
            com.google.android.material.R.attr.colorSurfaceContainerHighest))
    }
    private val left = ctx.text("", Type.labelMedium)
    private val right = ctx.text("", Type.labelMedium,
        com.google.android.material.R.attr.colorOnSurfaceVariant)
    private val laneIcon = ImageView(ctx).apply {
        setImageResource(if (upload) R.drawable.ic_upload else R.drawable.ic_download)
        imageTintList = ColorStateList.valueOf(ctx.role(if (upload)
            com.google.android.material.R.attr.colorTertiary
        else com.google.android.material.R.attr.colorPrimary))
        contentDescription = if (upload) "Upload" else "Download"
        layoutParams = LinearLayout.LayoutParams(ctx.dp(16), ctx.dp(16))
            .apply { rightMargin = ctx.dp(6) }
    }

    init {
        orientation = VERTICAL
        val labels = ctx.hbox(laneIcon, left.apply { layoutParams = weight() }, right)
        addView(labels)
        addView(bar, LayoutParams(LayoutParams.MATCH_PARENT, ctx.dp(8)).apply {
            topMargin = ctx.dp(4)
        })
        layoutParams = LinearLayout.LayoutParams(
            LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = ctx.dp(8)
        }
    }

    fun set(done: Long, total: Long, speedBps: Long, paused: Boolean, label: String) {
        val indeterminate = total <= 0 && done > 0 && !paused
        if (bar.isIndeterminate != indeterminate) bar.isIndeterminate = indeterminate
        if (!indeterminate) {
            val pct = if (total > 0) (done * 100 / total).toInt().coerceIn(0, 100) else 0
            bar.setProgressCompat(pct, true)
        }
        left.text = when {
            paused -> "$label paused"
            total > 0 && done >= total -> "$label ${Fmt.pct(done, total)}"
            total <= 0 -> "$label @ ${Fmt.speed(speedBps)}"
            else -> "$label ${Fmt.pct(done, total)} @ ${Fmt.speed(speedBps)}"
        }
        right.text = if (total > 0) "${Fmt.size(done)} / ${Fmt.size(total)}"
                     else Fmt.size(done)
        contentDescription = left.text
    }
}

fun fmtDate(ts: Long): String =
    SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(ts))
