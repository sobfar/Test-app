package com.rz.app

import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.button.MaterialButton
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.navigation.NavigationBarView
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
    val secondary: Int get() = c.clr(R.color.rz_secondary)
    val warning: Int get() = c.clr(R.color.rz_warn)
    val success: Int get() = c.clr(R.color.rz_ok)
    val info: Int get() = c.clr(R.color.rz_info)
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

fun Context.card(bg: Int, radiusDp: Int = 12, strokeColor: Int? = null, strokeDp: Int = 1): MaterialCardView {
    // کارت استاندارد (outlined در Material 3): رنگ سطح + حاشیه‌ی ظریف، بدون سایه
    val stroke = strokeColor ?: if (bg == pal().surfaceContainerLow) pal().outlineVariant else null
    val c = MaterialCardView(this)
    c.setCardBackgroundColor(bg)
    c.radius = dp(radiusDp).toFloat()
    c.cardElevation = 0f
    c.maxCardElevation = 0f
    c.useCompatPadding = false
    if (stroke != null) {
        c.setStrokeColor(stroke)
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

// ---------- دسته‌ها: برچسب و چیپ خنثی (بدون رنگ‌های متعدد) ----------

// برچسب کوچک خنثی (مسیر کامل مثل «یخچال › لبنیات»)
fun Context.catTag(path: String): TextView {
    val p = pal()
    val t = TextView(this)
    t.setTextAppearance(R.style.Text_LabelSmall)
    t.text = catLabel(path)
    t.setTextColor(p.onSurfaceVariant)
    t.background = roundBg(p.surfaceContainerHigh, 6)
    t.setPadding(dp(8), dp(2), dp(8), dp(2))
    return t
}

// چیپ دسته: همان چیپ استاندارد Material 3 (index فقط برای سازگاری با کدهای قبلی است)
fun Context.catChip(index: Int, label: String): Chip = filterChip(label)

// ---------- ناوبری پایین (تب‌های اصلی) ----------
// 0 انبار، 1 یادآورها، 2 تقویم، 3 تنظیمات
//
// ریشه‌ی باگ قبلی: هر تب یک Activity جدا بود و گزینه‌ی انتخاب‌شده در همان لحظه‌ی لمس (قبل از رفتن به صفحه‌ی بعد)
// روی نوار صفحه‌ی فعلی عوض می‌شد؛ با «برگشت»، صفحه‌ی قبلی با گزینه‌ی اشتباه نمایش داده می‌شد.
// راه‌حل: گزینه‌ی انتخاب‌شده فقط از روی خودِ صفحه‌ی نمایش‌داده‌شده (نوع Activity) مشخص می‌شود و هر بار که صفحه
// نمایان می‌شود دوباره همگام می‌شود. لمس گزینه‌ها خودش انتخاب را عوض نمی‌کند.
fun AppCompatActivity.currentTab(): Int = when (this) {
    is MainActivity -> 0
    is TodoActivity -> 1
    is CalendarActivity -> 2
    is SettingsActivity -> 3
    else -> -1
}

fun AppCompatActivity.withBottomNav(content: View): View {
    val root = LinearLayout(this)
    root.orientation = LinearLayout.VERTICAL
    root.layoutDirection = View.LAYOUT_DIRECTION_RTL
    root.addView(content, LinearLayout.LayoutParams(MATCH, 0, 1f))
    val nav = BottomNavigationView(this)
    nav.labelVisibilityMode = NavigationBarView.LABEL_VISIBILITY_LABELED
    nav.menu.add(0, 0, 0, "انبار").setIcon(R.drawable.ic_home)
    nav.menu.add(0, 1, 1, "یادآورها").setIcon(R.drawable.ic_checklist)
    nav.menu.add(0, 2, 2, "تقویم").setIcon(R.drawable.ic_calendar)
    nav.menu.add(0, 3, 3, "تنظیمات").setIcon(R.drawable.ic_settings)
    val sync = { nav.menu.findItem(currentTab())?.isChecked = true }
    sync()
    // false یعنی خودِ لمس، گزینه را انتخاب‌شده نشان ندهد؛ فقط صفحه‌ی مقصد انتخاب را تعیین می‌کند
    nav.setOnItemSelectedListener { item ->
        openTab(this, item.itemId)
        false
    }
    lifecycle.addObserver(object : androidx.lifecycle.DefaultLifecycleObserver {
        override fun onResume(owner: androidx.lifecycle.LifecycleOwner) {
            sync()
        }
    })
    root.addView(nav, LinearLayout.LayoutParams(MATCH, WRAP))
    return root
}

fun openTab(a: AppCompatActivity, tab: Int) {
    val current = a.currentTab()
    if (tab == current) return
    val target = when (tab) {
        0 -> MainActivity::class.java
        1 -> TodoActivity::class.java
        2 -> CalendarActivity::class.java
        else -> SettingsActivity::class.java
    }
    val i = Intent(a, target)
    if (tab == 0) i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
    else i.addFlags(Intent.FLAG_ACTIVITY_NO_ANIMATION)
    a.startActivity(i)
    if (current > 0) a.finish()   // برگشت از هر تب همیشه به انبار است
}

// فاصله‌ی نسبی (شروع/پایان) که با راست‌به‌چپ درست کار می‌کند
fun Context.lpRel(w: Int, h: Int, weight: Float = 0f, start: Int = 0, top: Int = 0, end: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams {
    val p = LinearLayout.LayoutParams(w, h, weight)
    p.topMargin = dp(top)
    p.bottomMargin = dp(bottom)
    p.marginStart = dp(start)
    p.marginEnd = dp(end)
    return p
}

// ---------- SettingsItem: ردیف استاندارد تنظیمات ----------
// آیکون ۲۴dp در ظرف ثابت، فاصله‌ی ۱۶dp تا متن، ارتفاع حداقل ۵۶dp (۷۲dp با توضیح)، متن‌ها هم‌تراز
const val SETTINGS_ICON_DP = 24
const val SETTINGS_GAP_DP = 16

fun Context.settingsItem(
    iconRes: Int,
    title: String,
    desc: String? = null,
    danger: Boolean = false,
    trailing: View? = null,
    below: View? = null,
    onClick: (() -> Unit)? = null
): LinearLayout {
    val p = pal()
    val row = LinearLayout(this)
    row.orientation = LinearLayout.HORIZONTAL
    row.layoutDirection = View.LAYOUT_DIRECTION_RTL
    row.gravity = if (below != null) Gravity.TOP else Gravity.CENTER_VERTICAL
    row.setPadding(dp(16), dp(12), dp(16), dp(12))
    row.minimumHeight = dp(if (desc != null || below != null) 72 else 56)

    // ظرف ثابت آیکون
    val iconBox = FrameLayout(this)
    val icon = ImageView(this)
    icon.setImageResource(iconRes)
    icon.imageTintList = ColorStateList.valueOf(if (danger) p.error else p.onSurfaceVariant)
    iconBox.addView(icon, FrameLayout.LayoutParams(dp(SETTINGS_ICON_DP), dp(SETTINGS_ICON_DP), Gravity.CENTER))
    row.addView(iconBox, lpRel(dp(SETTINGS_ICON_DP), dp(if (below != null) 28 else SETTINGS_ICON_DP), end = SETTINGS_GAP_DP))

    val col = LinearLayout(this)
    col.orientation = LinearLayout.VERTICAL
    col.addView(label(R.style.Text_BodyLarge, title, if (danger) p.error else p.onSurface))
    if (desc != null) col.addView(label(R.style.Text_BodySmall, desc, p.onSurfaceVariant), lpRel(WRAP, WRAP, top = 2))
    if (below != null) col.addView(below, lpRel(MATCH, WRAP, top = 8))
    row.addView(col, lpRel(0, WRAP, 1f))

    if (trailing != null) row.addView(trailing, lpRel(WRAP, WRAP, start = SETTINGS_GAP_DP))
    if (onClick != null) {
        row.isClickable = true
        row.isFocusable = true
        val ta = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
        row.foreground = ta.getDrawable(0)
        ta.recycle()
        row.setOnClickListener { onClick() }
    }
    return row
}

// ردیف لیست استاندارد: آیکون، عنوان و توضیح (برای شیت‌ها و فهرست‌ها)
fun Context.listRow(iconRes: Int, title: String, sub: String?, onClick: () -> Unit): LinearLayout {
    val p = pal()
    val r = LinearLayout(this)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER_VERTICAL
    r.layoutDirection = View.LAYOUT_DIRECTION_RTL
    r.setPadding(dp(16), dp(12), dp(16), dp(12))
    r.minimumHeight = dp(56)
    val icon = ImageView(this)
    icon.setImageResource(iconRes)
    icon.imageTintList = ColorStateList.valueOf(p.onSurfaceVariant)
    r.addView(icon, lpRel(dp(24), dp(24), end = 16))
    val tb = LinearLayout(this)
    tb.orientation = LinearLayout.VERTICAL
    tb.addView(label(R.style.Text_BodyLarge, title, p.onSurface))
    if (sub != null) tb.addView(label(R.style.Text_BodySmall, sub, p.onSurfaceVariant), lp(WRAP, WRAP, t = 2))
    r.addView(tb, lp(0, WRAP, 1f))
    r.isClickable = true
    r.isFocusable = true
    val ta = obtainStyledAttributes(intArrayOf(android.R.attr.selectableItemBackground))
    r.foreground = ta.getDrawable(0)
    ta.recycle()
    r.setOnClickListener { onClick() }
    return r
}

// ---------- جهت متن‌های واردشده توسط کاربر (عنوان، نام کالا، توضیح) ----------
// صفحه راست‌به‌چپ می‌ماند؛ ولی هر متن بر اساس خودش جهت و تراز می‌گیرد:
// فارسی راست‌چین و انگلیسی چپ‌چین، و متن مخلوط بر اساس اولین حرف.
fun TextView.applyBidi(text: String) {
    textDirection = if (isLtrText(text)) View.TEXT_DIRECTION_LTR else View.TEXT_DIRECTION_RTL
    textAlignment = View.TEXT_ALIGNMENT_TEXT_START
}

fun TextView.setBidiText(value: String) {
    text = value
    applyBidi(value)
}

// فیلد ورودی: جهت با هر تایپ دوباره تعیین می‌شود
fun android.widget.EditText.bidiInput() {
    applyBidi(text?.toString() ?: "")
    addTextChangedListener(object : android.text.TextWatcher {
        override fun beforeTextChanged(s: CharSequence?, st: Int, c: Int, a: Int) {}
        override fun onTextChanged(s: CharSequence?, st: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: android.text.Editable?) {
            applyBidi(s?.toString() ?: "")
        }
    })
}
