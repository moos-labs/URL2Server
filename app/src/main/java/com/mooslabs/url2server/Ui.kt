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
 * Stitch design (project 1816689103524376389, art/stitch/): deep navy
 * #09121F, teal #36E2C8, cards surfaceContainerLow (#131C29 dark),
 * underline tabs, thick pill progress bars with in-bar text.
 * Rules every screen follows:
 *  - 16-20dp padding, 12dp card gaps, 20dp card radius, 24dp dialogs.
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

/** Tonal secondary button (surfaceContainerHigh, e.g. "After Active"). */
fun Context.tonalBtn(text: String, iconRes: Int? = null, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        backgroundTintList = ColorStateList.valueOf(
            role(com.google.android.material.R.attr.colorSurfaceContainerHigh))
        setTextColor(role(com.google.android.material.R.attr.colorOnSurface))
        stylePill(iconRes, role(com.google.android.material.R.attr.colorOnSurface))
        setOnClickListener { onClick() }
    }

/** Small tonal chip-button with teal label (Scan / Browse inside fields). */
fun Context.chipBtn(text: String, onClick: () -> Unit): MaterialButton =
    MaterialButton(this).apply {
        this.text = text
        backgroundTintList = ColorStateList.valueOf(
            role(com.google.android.material.R.attr.colorSurfaceContainerHigh))
        setTextColor(role(com.google.android.material.R.attr.colorPrimary))
        cornerRadius = dp(10)
        minHeight = dp(36); minWidth = 0
        insetTop = 0; insetBottom = 0
        isAllCaps = false
        setPadding(dp(14), 0, dp(14), 0)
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
                    tonal: Boolean = false, tintAttr: Int? = null,
                    onClick: () -> Unit): ImageButton {
    val fg = when {
        tintAttr != null -> role(tintAttr)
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

/** Icon inside a rounded-square tonal container (rack chip, folder header). */
fun Context.iconSquare(iconRes: Int, boxDp: Int = 44, iconDp: Int = 24,
                       bgAttr: Int = com.google.android.material.R.attr.colorPrimaryContainer,
                       fgAttr: Int = com.google.android.material.R.attr.colorPrimary,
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
            cornerRadius = dpF(12f); setColor(role(bgAttr))
        }
        addView(img, FrameLayout.LayoutParams(dp(iconDp), dp(iconDp), Gravity.CENTER))
        layoutParams = LinearLayout.LayoutParams(dp(boxDp), dp(boxDp))
    }
}

// ---------------------------------------------------------------- top bar

/**
 * Main top bar (Stitch): settings gear left, rack icon + title, teal + right.
 */
fun Context.appTopBar(onSettings: () -> Unit, onAdd: () -> Unit): LinearLayout =
    hbox(
        iconBtn(R.drawable.ic_gear, "Settings",
            tintAttr = com.google.android.material.R.attr.colorOnSurface) { onSettings() },
        ImageView(this).apply {
            setImageResource(R.drawable.ic_server_rack)
            imageTintList = ColorStateList.valueOf(
                role(com.google.android.material.R.attr.colorPrimary))
            contentDescription = null
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                .apply { leftMargin = dp(10); rightMargin = dp(8) }
        },
        text("URL2Server", Type.titleLarge).apply {
            setTypeface(typeface, Typeface.BOLD); maxLines = 1
            layoutParams = weight()
        },
        iconBtn(R.drawable.ic_add, "Add file",
            tintAttr = com.google.android.material.R.attr.colorPrimary) { onAdd() }
    ).apply {
        minimumHeight = dp(64)
        setPadding(dp(8), dp(8), dp(8), dp(2))
    }

/** Sub-screen top bar: back left, title, rack chip top-right. */
fun Context.subTopBar(title: String, onBack: () -> Unit): LinearLayout =
    hbox(
        iconBtn(R.drawable.ic_back, "Back",
            tintAttr = com.google.android.material.R.attr.colorOnSurface) { onBack() },
        text(title, Type.titleLarge).apply {
            setTypeface(typeface, Typeface.BOLD); maxLines = 1
            layoutParams = weight(); setPadding(dp(6), 0, dp(6), 0)
        },
        iconSquare(R.drawable.ic_server_rack, boxDp = 44, iconDp = 24)
    ).apply {
        minimumHeight = dp(64)
        setPadding(dp(8), dp(8), dp(16), dp(2))
    }

// ---------------------------------------------------------------- underline tabs

/**
 * Underline tabs (Stitch): plain labels, teal bold + 3dp rounded teal
 * indicator under the selected label. No bottom nav anywhere.
 */
class SegmentedTabs(ctx: Context, labels: List<String>,
                    private val onSelect: (Int) -> Unit) : LinearLayout(ctx) {
    private val segments = mutableListOf<TextView>()
    private val indicators = mutableListOf<View>()
    var selected: Int = 0
        private set

    init {
        orientation = HORIZONTAL
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ctx.dp(52)).apply {
            leftMargin = ctx.dp(16); rightMargin = ctx.dp(16)
            bottomMargin = ctx.dp(10)
        }
        labels.forEachIndexed { i, label ->
            val seg = ctx.text(label, Type.labelLarge).apply {
                gravity = Gravity.CENTER
                textSize = 15f
                isClickable = true; isFocusable = true
                contentDescription = label
            }
            val ind = View(ctx).apply {
                background = GradientDrawable().apply {
                    cornerRadius = ctx.dpF(2f)
                    setColor(ctx.role(com.google.android.material.R.attr.colorPrimary))
                }
                layoutParams = LinearLayout.LayoutParams(ctx.dp(72), ctx.dp(3))
                    .apply { gravity = Gravity.CENTER_HORIZONTAL }
            }
            val col = LinearLayout(ctx).apply {
                orientation = VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL or Gravity.BOTTOM
                layoutParams = LinearLayout.LayoutParams(0,
                    ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                addView(seg, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
                addView(ind)
                setOnClickListener { select(i, notify = true) }
            }
            seg.setOnClickListener { select(i, notify = true) }
            segments.add(seg); indicators.add(ind); addView(col)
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
            indicators[i].visibility = if (on) View.VISIBLE else View.INVISIBLE
            seg.setTextColor(context.role(if (on)
                com.google.android.material.R.attr.colorPrimary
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

/** Small tonal pill chip, optional leading icon. */
fun Context.chip(label: String, bg: Int, fg: Int, iconRes: Int? = null): TextView =
    text(label, Type.labelMedium).apply {
        setTextColor(fg)
        background = GradientDrawable().apply {
            cornerRadius = dpF(999f); setColor(bg)
        }
        setPadding(dp(12), dp(5), dp(12), dp(5))
        gravity = Gravity.CENTER
        maxLines = 1
        if (iconRes != null) {
            val d = ContextCompat.getDrawable(context, iconRes)?.mutate()
            d?.setTint(fg); d?.setBounds(0, 0, dp(14), dp(14))
            setCompoundDrawables(d, null, null, null)
            compoundDrawablePadding = dp(5)
        }
    }

/** Status chip (Stitch): Downloading/Completed teal-container, Paused
 *  amber, Queued/Cancelled grey, Failed red. Text only, pill. */
fun Context.statusChip(state: TState, error: String = "", queuePos: Int = 0): TextView {
    fun r(attr: Int) = role(attr)
    val primaryC = r(com.google.android.material.R.attr.colorPrimaryContainer)
    val onPrimaryC = r(com.google.android.material.R.attr.colorOnPrimaryContainer)
    val greyBg = r(com.google.android.material.R.attr.colorSurfaceContainerHigh)
    val greyFg = r(com.google.android.material.R.attr.colorOnSurfaceVariant)
    val (label, bg, fg) = when (state) {
        TState.COMPLETED -> Triple("Completed", primaryC, onPrimaryC)
        TState.CANCELLED -> Triple("Cancelled", greyBg, greyFg)
        TState.FAILED -> Triple("Failed",
            r(com.google.android.material.R.attr.colorErrorContainer),
            r(com.google.android.material.R.attr.colorOnErrorContainer))
        TState.PAUSED -> Triple("Paused",
            if (isNight) Color.parseColor("#4A3205") else Color.parseColor("#FEF3C7"),
            if (isNight) Color.parseColor("#FFB95F") else Color.parseColor("#92400E"))
        TState.QUEUED -> Triple(
            if (queuePos > 0) "Queued #$queuePos" else "Queued", greyBg, greyFg)
        TState.RUNNING -> Triple(
            if (error.isNotEmpty()) "Retrying" else "Downloading", primaryC, onPrimaryC)
    }
    return chip(label, bg, fg)
}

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

/** Label above a field (Stitch form style). */
fun Context.fieldLabel(label: String): TextView =
    text(label, Type.labelLarge,
        com.google.android.material.R.attr.colorOnSurfaceVariant).apply {
        setPadding(dp(2), dp(14), dp(2), dp(6))
    }

/** M3 outlined field, 14dp corners, placeholder inside, optional leading
 *  icon. The visible label goes above via [fieldLabel]. */
fun Context.textField(hint: String, inputType: Int = InputType.TYPE_CLASS_TEXT,
                      iconRes: Int? = null): TextInputLayout {
    val edit = TextInputEditText(this).apply {
        this.inputType = inputType
        this.hint = hint
        setTextAppearance(Type.bodyLarge)
    }
    return TextInputLayout(this, null,
        com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        isHintEnabled = false
        setBoxCornerRadii(dpF(14f), dpF(14f), dpF(14f), dpF(14f))
        boxBackgroundColor = role(com.google.android.material.R.attr.colorSurface)
        if (iconRes != null) setStartIconDrawable(iconRes)
        addView(edit)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
    }
}

/** M3 exposed-dropdown field; drive [MaterialAutoCompleteTextView] inside. */
fun Context.dropdownField(hint: String, iconRes: Int? = null):
        Pair<TextInputLayout, MaterialAutoCompleteTextView> {
    val auto = MaterialAutoCompleteTextView(this).apply {
        inputType = InputType.TYPE_NULL; keyListener = null
        this.hint = hint
        setTextAppearance(Type.bodyLarge)
    }
    val layout = TextInputLayout(this, null,
        com.google.android.material.R.attr.textInputOutlinedStyle).apply {
        isHintEnabled = false
        setBoxCornerRadii(dpF(14f), dpF(14f), dpF(14f), dpF(14f))
        boxBackgroundColor = role(com.google.android.material.R.attr.colorSurface)
        endIconMode = TextInputLayout.END_ICON_DROPDOWN_MENU
        if (iconRes != null) setStartIconDrawable(iconRes)
        addView(auto)
        layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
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
 * Paint a swipe-action background behind a card (Stitch): rounded slab
 * matching the card radius, icon above label centered in the revealed
 * area. [rightLabel] shows when swiping right (dX > 0), left pair when
 * swiping left; each side carries its own bg + fg colors.
 */
fun Context.drawSwipe(c: Canvas, v: View, dX: Float,
                      rightLabel: String, rightIcon: Int, rightColor: Int,
                      leftLabel: String, leftIcon: Int, leftColor: Int,
                      rightFg: Int = Color.WHITE, leftFg: Int = Color.WHITE) {
    if (dX == 0f) return
    val radius = dpF(20f)
    val rect = RectF(v.left.toFloat(), v.top.toFloat(),
        v.right.toFloat(), v.bottom.toFloat())
    val fg = if (dX > 0) rightFg else leftFg
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = if (dX > 0) rightColor else leftColor
    }
    c.save()
    val clip = android.graphics.Path().apply {
        addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW)
    }
    c.clipPath(clip)
    // Full rounded-rect slab BEHIND the card: the sliding card covers
    // the rest, so exposed corners follow the card radius and the
    // slab shows through the card's rounded corner cutouts instead
    // of ending in a sharp vertical edge at the card boundary.
    c.drawRoundRect(rect, radius, radius, paint)
    val reveal = kotlin.math.abs(dX)
    if (reveal > dp(72)) {
        val label = if (dX > 0) rightLabel else leftLabel
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fg; textSize = dpF(13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            textAlign = Paint.Align.CENTER
        }
        val centerX = if (dX > 0) rect.left + reveal / 2
                      else rect.right - reveal / 2
        val cy = rect.centerY()
        val iconSize = dp(26)
        val icon = ContextCompat.getDrawable(this,
            if (dX > 0) rightIcon else leftIcon)?.mutate()
        icon?.setTint(fg)
        icon?.setBounds((centerX - iconSize / 2).toInt(),
            (cy - iconSize - dp(2)).toInt(),
            (centerX + iconSize / 2).toInt(), (cy - dp(2)).toInt())
        icon?.draw(c)
        c.drawText(label, centerX, cy + dp(18), tp)
    }
    c.restore()
}

/** Stitch swipe slabs: Prioritize teal-dark/teal, Pause amber-dark/amber,
 *  Copy Path bright teal/dark, Delete red/white. */
val Context.swipePrioritizeBg: Int get() =
    if (isNight) Color.parseColor("#0A3D38") else Color.parseColor("#0B7A68")
val Context.swipePrioritizeFg: Int get() =
    if (isNight) Color.parseColor("#36E2C8") else Color.WHITE
val Context.swipePauseBg: Int get() =
    if (isNight) Color.parseColor("#3A2E1E") else Color.parseColor("#D97706")
val Context.swipePauseFg: Int get() =
    if (isNight) Color.parseColor("#FFB95F") else Color.WHITE
val Context.swipeCopyBg: Int get() =
    if (isNight) Color.parseColor("#36E2C8") else Color.parseColor("#0B7A68")
val Context.swipeCopyFg: Int get() =
    if (isNight) Color.parseColor("#00332C") else Color.WHITE
val Context.swipeDeleteBg: Int get() =
    if (isNight) Color.parseColor("#8B1A1A") else Color.parseColor("#D64545")
val Context.swipePositive: Int get() = swipePrioritizeBg
val Context.swipeDestructive: Int get() = swipeDeleteBg
val Context.swipeNeutral: Int get() = swipePauseBg

// ---------------------------------------------------------------- progress

/**
 * One transfer lane (Stitch): THICK 28dp pill bar, text INSIDE the bar —
 * "% @ speed" left, transferred + arrow right (total is by filename). Text is drawn twice (base
 * color, then clipped to the fill in the on-fill color) so it stays
 * readable on both the filled and unfilled parts. Download = teal,
 * upload = a slightly deeper teal tone, paused = amber, failed = red,
 * cancelled = grey.
 */
class LabeledBar(ctx: Context, private val upload: Boolean) : View(ctx) {
    private var fraction = 0f
    private var leftText = ""
    private var rightText = ""
    private var fillColor = ctx.role(com.google.android.material.R.attr.colorPrimary)
    private val trackColor = if (ctx.isNight) Color.parseColor("#050B13")
        else ctx.role(com.google.android.material.R.attr.colorSurfaceContainerHighest)
    private val baseTextColor = ctx.role(
        com.google.android.material.R.attr.colorOnSurfaceVariant)
    private var fillTextColor = ctx.role(
        com.google.android.material.R.attr.colorOnPrimary)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = ctx.dpF(12.5f)
        // ⟱/⟰ (U+27F1/U+27F0) are missing from Roboto/Noto Symbols
        // (tofu risk, verified 2026-12-18); bundled subset of Noto
        // Sans Math (OFL) carries just those two glyphs, system
        // fallback covers the rest of the bar text.
        typeface = try {
            Typeface.create(ctx.resources.getFont(R.font.arrows), Typeface.BOLD)
        } catch (e: Exception) {
            Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
    }

    init {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, ctx.dp(28)).apply {
            topMargin = ctx.dp(8)
        }
    }

    fun set(done: Long, total: Long, speedBps: Long, paused: Boolean,
            label: String, state: TState = TState.RUNNING) {
        fraction = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
        val pct = if (total > 0) "${(done * 100 / total).coerceIn(0, 100)}%"
                  else "--%"
        // Finished/paused/failed files have no speed (Muhammad,
        // 2026-12-18): percent only, no "@ --" placeholder.
        leftText = if (speedBps > 0 && !paused && state == TState.RUNNING)
            "$pct @ ${Fmt.speed(speedBps)}" else pct
        // Total already sits beside the filename; right side is the
        // transferred amount only + direction arrow (Muhammad,
        // 2026-12-18). Arrows are placeholders pending his glyph pick.
        rightText = Fmt.barRight(done, upload)
        fillColor = when {
            state == TState.FAILED -> if (context.isNight)
                Color.parseColor("#FF8A80") else Color.parseColor("#D64545")
            state == TState.CANCELLED -> context.role(
                com.google.android.material.R.attr.colorOutline)
            paused || state == TState.PAUSED -> if (context.isNight)
                Color.parseColor("#FFB95F") else Color.parseColor("#D97706")
            // Muhammad 2026-12-18: download fills yellow, upload green.
            upload -> if (context.isNight) Color.parseColor("#3DDC84")
                      else Color.parseColor("#1E9E4A")
            else -> if (context.isNight) Color.parseColor("#FFD54F")
                    else Color.parseColor("#F2B705")
        }
        fillTextColor = when {
            paused || state == TState.PAUSED -> Color.parseColor("#3A2703")
            state == TState.FAILED && context.isNight -> Color.parseColor("#4A0E0E")
            // Dark text on yellow/green fills for contrast.
            state == TState.RUNNING || state == TState.QUEUED ||
                state == TState.COMPLETED -> Color.parseColor("#14240A")
            else -> context.role(com.google.android.material.R.attr.colorOnPrimary)
        }
        contentDescription = "$label $leftText, $rightText"
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        super.onDraw(c)
        val r = height / 2f
        val rect = RectF(0f, 0f, width.toFloat(), height.toFloat())
        paint.color = trackColor
        c.drawRoundRect(rect, r, r, paint)
        val fillW = width * fraction
        if (fillW > 0f) {
            c.save()
            val clip = android.graphics.Path().apply {
                addRoundRect(rect, r, r, android.graphics.Path.Direction.CW)
            }
            c.clipPath(clip)
            paint.color = fillColor
            c.drawRect(0f, 0f, fillW, height.toFloat(), paint)
            c.restore()
        }
        val baseline = height / 2f - (textPaint.descent() + textPaint.ascent()) / 2
        val pad = context.dpF(14f)
        fun drawTexts(color: Int) {
            textPaint.color = color
            textPaint.textAlign = Paint.Align.LEFT
            c.drawText(leftText, pad, baseline, textPaint)
            textPaint.textAlign = Paint.Align.RIGHT
            c.drawText(rightText, width - pad, baseline, textPaint)
        }
        drawTexts(baseTextColor)
        if (fillW > 0f) {
            c.save()
            c.clipRect(0f, 0f, fillW, height.toFloat())
            drawTexts(fillTextColor)
            c.restore()
        }
    }
}

fun fmtDate(ts: Long): String =
    SimpleDateFormat("dd MMM yyyy, HH:mm", Locale.US).format(Date(ts))
