package com.rz.app

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.textfield.TextInputEditText
import com.google.android.material.textfield.TextInputLayout

// سیستم طراحی Rz بر پایه‌ی Material Design 3
// (رنگ‌ها از res/values و values-night، فونت وزیرمتن، شکل‌ها و فاصله‌ها بر مبنای شبکه‌ی ۴ دی‌پی)

const val MATCH = ViewGroup.LayoutParams.MATCH_PARENT
const val WRAP = ViewGroup.LayoutParams.WRAP_CONTENT

fun Context.dp(v: Int): Int = (v * resources.displayMetrics.density + 0.5f).toInt()
fun Context.clr(id: Int): Int = ContextCompat.getColor(this, id)
fun withAlpha(c: Int, a: Int): Int = (c and 0x00FFFFFF) or (a shl 24)

class Pal(private val c: Context) {
    val primary: Int get() = c.clr(R.color.rz_primary)
    val onPrimary: Int get() = c.clr(R.color.rz_on_primary)
    val primaryContainer: Int get() = c.clr(R.color.rz_primary_container)
    val onPrimaryContainer: Int get() = c.clr(R.color.rz_on_primary_container)
    val secondaryContainer: Int get() = c.clr(R.color.rz_secondary_container)
    val onSecondaryContainer: Int get() = c.clr(R.color.rz_on_secondary_container)
    val surface: Int get() = c.clr(R.color.rz_surface)
    val onSurface: Int get() = c.clr(R.color.rz_on_surface)
    val onSurfaceVariant: Int get() = c.clr(R.color.rz_on_surface_variant)
    val outline: Int get() = c.clr(R.color.rz_outline)
    val outlineVariant: Int get() = c.clr(R.color.rz_outline_variant)
    val surfaceContainerLow: Int get() = c.clr(R.color.rz_surface_container_low)
    val surfaceContainer: Int get() = c.clr(R.color.rz_surface_container)
    val surfaceContainerHigh: Int get() = c.clr(R.color.rz_surface_container_high)
    val surfaceContainerHighest: Int get() = c.clr(R.color.rz_surface_container_highest)
    val error: Int get() = c.clr(R.color.rz_error)
    val onError: Int get() = c.clr(R.color.rz_on_error)
    val errorContainer: Int get() = c.clr(R.color.rz_error_container)
    val onErrorContainer: Int get() = c.clr(R.color.rz_on_error_container)
    val warnContainer: Int get() = c.clr(R.color.rz_warn_container)
    val onWarnContainer: Int get() = c.clr(R.color.rz_on_warn_container)
    val okContainer: Int get() = c.clr(R.color.rz_ok_container)
    val onOkContainer: Int get() = c.clr(R.color.rz_on_ok_container)
}

fun Context.pal() = Pal(this)

// همه‌ی صفحه‌ها راست‌به‌چپ هستند (نوار بالا هم)
fun AppCompatActivity.rtl() {
    window.decorView.layoutDirection = View.LAYOUT_DIRECTION_RTL
}

fun Context.lp(
    w: Int, h: Int, weight: Float = 0f,
    l: Int = 0, t: Int = 0, r: Int = 0, b: Int = 0
): LinearLayout.LayoutParams {
    val p = LinearLayout.LayoutParams(w, h, weight)
    p.setMargins(dp(l), dp(t), dp(r), dp(b))
    return p
}

fun Context.label(style: Int, text: String, color: Int): TextView {
    val t = TextView(this)
    t.setTextAppearance(style)
    t.text = text
    t.setTextColor(color)
    return t
}

// ---------- دکمه‌ها ----------

fun Context.filledButton(label: String, iconRes: Int = 0): MaterialButton {
    val b = MaterialButton(this)
    b.text = label
    b.isAllCaps = false
    if (iconRes != 0) {
        b.icon = ContextCompat.getDrawable(this, iconRes)
        b.iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
        b.iconPadding = dp(8)
    }
    return b
}

fun Context.tonalButton(label: String, iconRes: Int = 0): MaterialButton {
    val p = pal()
    val b = filledButton(label, iconRes)
    b.backgroundTintList = ColorStateList.valueOf(p.secondaryContainer)
    b.setTextColor(p.onSecondaryContainer)
    b.iconTint = ColorStateList.valueOf(p.onSecondaryContainer)
    return b
}

fun Context.outlinedButton(label: String, iconRes: Int = 0): MaterialButton {
    val p = pal()
    val b = filledButton(label, iconRes)
    b.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
    b.setTextColor(p.primary)
    b.iconTint = ColorStateList.valueOf(p.primary)
    b.strokeWidth = dp(1)
    b.strokeColor = ColorStateList.valueOf(p.outline)
    return b
}

fun Context.textButton(label: String, iconRes: Int = 0, color: Int = pal().primary): MaterialButton {
    val b = filledButton(label, iconRes)
    b.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
    b.setTextColor(color)
    b.iconTint = ColorStateList.valueOf(color)
    return b
}

fun Context.iconButton(iconRes: Int, bg: Int, tint: Int, sizeDp: Int = 40, desc: String = ""): ImageButton {
    val b = ImageButton(this)
    b.setImageDrawable(ContextCompat.getDrawable(this, iconRes))
    b.imageTintList = ColorStateList.valueOf(tint)
    val shape = GradientDrawable()
    shape.shape = GradientDrawable.OVAL
    shape.setColor(bg)
    b.background = RippleDrawable(ColorStateList.valueOf(withAlpha(tint, 0x2E)), shape, null)
    b.scaleType = ImageView.ScaleType.CENTER
    b.contentDescription = desc
    b.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    return b
}

// ---------- کارت، چیپ، فیلد متنی ----------

fun Context.card(bg: Int, radiusDp: Int = 16, strokeColor: Int? = null, strokeDp: Int = 1): MaterialCardView {
    val c = MaterialCardView(this)
    c.setCardBackgroundColor(bg)
    c.radius = dp(radiusDp).toFloat()
    c.cardElevation = 0f
    c.maxCardElevation = 0f
    c.useCompatPadding = false
    if (strokeColor != null) {
        c.setStrokeColor(strokeColor)
        c.strokeWidth = dp(strokeDp)
    } else {
        c.strokeWidth = 0
    }
    return c
}

fun Context.roundBg(color: Int, radiusDp: Int): GradientDrawable {
    val g = GradientDrawable()
    g.cornerRadius = dp(radiusDp).toFloat()
    g.setColor(color)
    return g
}

private fun checkedStates(checked: Int, normal: Int): ColorStateList =
    ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()), intArrayOf(checked, normal))

// چیپ انتخابی (فیلتر)
fun Context.filterChip(label: String): Chip {
    val p = pal()
    val c = Chip(this)
    c.text = label
    c.isCheckable = true
    c.isCheckedIconVisible = false
    c.chipBackgroundColor = checkedStates(p.secondaryContainer, Color.TRANSPARENT)
    c.setTextColor(checkedStates(p.onSecondaryContainer, p.onSurfaceVariant))
    c.chipStrokeColor = checkedStates(Color.TRANSPARENT, p.outline)
    c.chipStrokeWidth = dp(1).toFloat()
    return c
}

// چیپ عملیاتی (میان‌بر)
fun Context.actionChip(label: String): Chip {
    val p = pal()
    val c = Chip(this)
    c.text = label
    c.isCheckable = false
    c.chipBackgroundColor = ColorStateList.valueOf(Color.TRANSPARENT)
    c.setTextColor(p.onSurfaceVariant)
    c.chipStrokeColor = ColorStateList.valueOf(p.outline)
    c.chipStrokeWidth = dp(1).toFloat()
    return c
}

class Field(val til: TextInputLayout, val et: TextInputEditText)

fun Context.textField(
    hint: String,
    inputType: Int = InputType.TYPE_CLASS_TEXT,
    ltr: Boolean = false
): Field {
    val til = TextInputLayout(this)
    til.hint = hint
    til.boxBackgroundMode = TextInputLayout.BOX_BACKGROUND_OUTLINE
    val et = TextInputEditText(til.context)
    et.inputType = inputType
    if (ltr) {
        et.textDirection = View.TEXT_DIRECTION_LTR
        et.textAlignment = View.TEXT_ALIGNMENT_VIEW_START
    }
    til.addView(et, LinearLayout.LayoutParams(MATCH, WRAP))
    return Field(til, et)
}

// دایره با حرف اول اسم
fun Context.avatar(letter: String, sizeDp: Int = 44): TextView {
    val p = pal()
    val t = TextView(this)
    t.setTextAppearance(R.style.Text_TitleMedium)
    t.text = letter
    t.setTextColor(p.onPrimaryContainer)
    t.gravity = Gravity.CENTER
    val g = GradientDrawable()
    g.shape = GradientDrawable.OVAL
    g.setColor(p.primaryContainer)
    t.background = g
    t.layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
    return t
}

fun Context.divider(): View {
    val v = View(this)
    v.setBackgroundColor(pal().outlineVariant)
    v.layoutParams = LinearLayout.LayoutParams(MATCH, dp(1))
    return v
}

// رنگ وضعیت بر اساس روزهای مانده: (پس‌زمینه، متن)
fun Context.statusColors(daysLeft: Int, warnDays: Int): Pair<Int, Int> {
    val p = pal()
    return when {
        daysLeft <= 0 -> Pair(p.errorContainer, p.onErrorContainer)
        daysLeft <= warnDays -> Pair(p.warnContainer, p.onWarnContainer)
        else -> Pair(p.okContainer, p.onOkContainer)
    }
}

// پیام خطای قرمز بالای فرم؛ چند ثانیه می‌ماند و خودش پاک می‌شود
class ErrorBanner(ctx: Context) {
    val view: MaterialCardView = ctx.card(ctx.pal().errorContainer, 12)
    private val tv: TextView = ctx.label(R.style.Text_BodyMedium, "", ctx.pal().onErrorContainer)
    private val hide = Runnable { view.visibility = View.GONE }

    init {
        tv.setPadding(ctx.dp(12), ctx.dp(10), ctx.dp(12), ctx.dp(10))
        view.addView(tv)
        view.visibility = View.GONE
    }

    fun show(msg: String) {
        tv.text = msg
        view.visibility = View.VISIBLE
        view.removeCallbacks(hide)
        view.postDelayed(hide, 3000)
    }
}

// ---------- رنگ دسته‌ها و گرادیانت ----------

val CAT_BG = intArrayOf(R.color.rz_cat0_bg, R.color.rz_cat1_bg, R.color.rz_cat2_bg, R.color.rz_cat3_bg, R.color.rz_cat4_bg, R.color.rz_cat5_bg, R.color.rz_cat6_bg, R.color.rz_cat7_bg, R.color.rz_cat8_bg, R.color.rz_cat9_bg, R.color.rz_cat10_bg, R.color.rz_cat11_bg)
val CAT_FG = intArrayOf(R.color.rz_cat0_fg, R.color.rz_cat1_fg, R.color.rz_cat2_fg, R.color.rz_cat3_fg, R.color.rz_cat4_fg, R.color.rz_cat5_fg, R.color.rz_cat6_fg, R.color.rz_cat7_fg, R.color.rz_cat8_fg, R.color.rz_cat9_fg, R.color.rz_cat10_fg, R.color.rz_cat11_fg)
val CAT_ACCENT = intArrayOf(R.color.rz_cat0_accent, R.color.rz_cat1_accent, R.color.rz_cat2_accent, R.color.rz_cat3_accent, R.color.rz_cat4_accent, R.color.rz_cat5_accent, R.color.rz_cat6_accent, R.color.rz_cat7_accent, R.color.rz_cat8_accent, R.color.rz_cat9_accent, R.color.rz_cat10_accent, R.color.rz_cat11_accent)

fun catIndexOf(name: String): Int {
    val i = CATS.indexOf(name)
    return if (i < 0) CATS.size - 1 else i
}

// برچسب کوچک رنگی دسته
fun Context.catTag(name: String): TextView {
    val i = catIndexOf(name)
    val t = TextView(this)
    t.setTextAppearance(R.style.Text_LabelSmall)
    t.text = name
    t.setTextColor(clr(CAT_FG[i]))
    t.background = roundBg(clr(CAT_BG[i]), 8)
    t.setPadding(dp(8), dp(1), dp(8), dp(1))
    return t
}

// چیپ دسته با رنگ مخصوص خودش
fun Context.catChip(index: Int, label: String): Chip {
    val p = pal()
    val c = Chip(this)
    val acc = clr(CAT_ACCENT[index])
    c.text = label
    c.isCheckable = true
    c.isCheckedIconVisible = false
    c.chipBackgroundColor = checkedStates(clr(CAT_BG[index]), Color.TRANSPARENT)
    c.setTextColor(checkedStates(clr(CAT_FG[index]), p.onSurfaceVariant))
    c.chipStrokeColor = checkedStates(acc, p.outlineVariant)
    c.chipStrokeWidth = dp(1).toFloat()
    val dot = GradientDrawable()
    dot.shape = GradientDrawable.OVAL
    dot.setColor(acc)
    dot.setSize(dp(10), dp(10))
    c.chipIcon = dot
    c.isChipIconVisible = true
    c.chipIconTint = ColorStateList.valueOf(acc)
    c.chipIconSize = dp(10).toFloat()
    return c
}

// پس‌زمینه‌ی گرادیانتی سربرگ صفحه‌ی اصلی (گوشه‌های پایین گرد)
fun Context.heroBackground(): GradientDrawable {
    val g = GradientDrawable(
        GradientDrawable.Orientation.TL_BR,
        intArrayOf(clr(R.color.rz_hero_start), clr(R.color.rz_hero_end))
    )
    val r = dp(28).toFloat()
    g.cornerRadii = floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r)
    return g
}
