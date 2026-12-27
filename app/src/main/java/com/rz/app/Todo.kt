package com.rz.app

import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.graphics.Paint
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.UUID

// یادآورها فقط روی همین گوشی ذخیره می‌شوند
object TodoStore {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("rz_todo", Context.MODE_PRIVATE)

    fun all(c: Context): MutableList<Todo> {
        val a = JSONArray(sp(c).getString("list", "[]") ?: "[]")
        val out = mutableListOf<Todo>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(
                Todo(
                    o.getString("id"), o.getString("t"), o.optString("n", ""), o.getLong("d"),
                    o.optInt("r", 0), o.optBoolean("a", false), o.optBoolean("x", false),
                    o.optInt("w", 0), o.optInt("m", 1), o.optBoolean("e", true)
                )
            )
        }
        return out
    }

    private fun saveAll(c: Context, list: List<Todo>) {
        val a = JSONArray()
        for (t in list) {
            a.put(
                JSONObject().put("id", t.id).put("t", t.title).put("n", t.note).put("d", t.due)
                    .put("r", t.repeat).put("a", t.alarm).put("x", t.done)
                    .put("w", t.weekday).put("m", t.monthDay).put("e", t.active)
            )
        }
        sp(c).edit().putString("list", a.toString()).apply()
    }

    fun get(c: Context, id: String): Todo? = all(c).firstOrNull { it.id == id }

    fun upsert(c: Context, t: Todo) {
        val l = all(c)
        val i = l.indexOfFirst { it.id == t.id }
        if (i >= 0) l[i] = t else l.add(t)
        saveAll(c, l)
        if (t.done || !t.active) Alerts.cancelTodo(c, t.id) else Alerts.scheduleTodo(c, t)
    }

    fun delete(c: Context, id: String) {
        Alerts.cancelTodo(c, id)
        saveAll(c, all(c).filter { it.id != id })
    }

    fun nextRun(t: Todo, now: Long): Long = todoNextRun(t, now)

    // انجام شد: یادآور یک‌باره بسته می‌شود، یادآور تکراری به نوبت بعد می‌رود
    fun complete(c: Context, t: Todo) {
        if (t.repeat == 0) upsert(c, t.copy(done = true))
        else upsert(c, t.copy(due = nextRun(t, System.currentTimeMillis())))
    }
}

// انتخاب تاریخ شمسی با سه چرخ عددی
fun AppCompatActivity.pickJalaliDate(initial: LocalDate, onPick: (LocalDate) -> Unit) {
    val p = pal()
    val j = Jalali.g2j(initial.year, initial.monthValue, initial.dayOfMonth)
    val yearP = NumberPicker(this)
    yearP.minValue = j[0] - 1
    yearP.maxValue = j[0] + 10
    yearP.value = j[0]
    yearP.wrapSelectorWheel = false
    val monthP = NumberPicker(this)
    monthP.minValue = 1
    monthP.maxValue = 12
    monthP.value = j[1]
    val dayP = NumberPicker(this)
    dayP.minValue = 1
    dayP.maxValue = if (j[1] > 6) 30 else 31
    dayP.value = j[2]
    monthP.setOnValueChangedListener { _, _, nv -> dayP.maxValue = if (nv > 6) 30 else 31 }
    fun col(caption: String, np: NumberPicker): LinearLayout {
        val c = LinearLayout(this)
        c.orientation = LinearLayout.VERTICAL
        c.gravity = Gravity.CENTER_HORIZONTAL
        c.addView(label(R.style.Text_LabelLarge, caption, p.onSurfaceVariant))
        c.addView(np)
        return c
    }
    val box = LinearLayout(this)
    box.orientation = LinearLayout.HORIZONTAL
    box.layoutDirection = View.LAYOUT_DIRECTION_LTR
    box.gravity = Gravity.CENTER
    box.setPadding(dp(16), dp(16), dp(16), 0)
    box.addView(col("سال", yearP), lp(0, WRAP, 1f))
    box.addView(col("ماه", monthP), lp(0, WRAP, 1f))
    box.addView(col("روز", dayP), lp(0, WRAP, 1f))
    MaterialAlertDialogBuilder(this)
        .setTitle("تاریخ (شمسی)")
        .setView(box)
        .setPositiveButton("تایید") { _, _ ->
            val d = Jalali.parse(String.format(Locale.US, "%04d/%02d/%02d", yearP.value, monthP.value, dayP.value))
            if (d != null) onPick(d)
        }
        .setNegativeButton("لغو", null)
        .show()
}

private fun dueLabel(due: Long): String {
    val z = LocalDateTime.ofInstant(Instant.ofEpochMilli(due), ZoneId.systemDefault())
    val today = LocalDate.now()
    val day = when (z.toLocalDate()) {
        today -> "امروز"
        today.plusDays(1) -> "فردا"
        else -> Jalali.format(z.toLocalDate())
    }
    return day + "  ·  " + toFa(String.format(Locale.US, "%02d:%02d", z.hour, z.minute))
}

private fun hhmm(due: Long): String {
    val z = LocalDateTime.ofInstant(Instant.ofEpochMilli(due), ZoneId.systemDefault())
    return toFa(String.format(Locale.US, "%02d:%02d", z.hour, z.minute))
}

// زمان‌بندی خوانا: «هر روز · ۱۸:۰۰»، «هر یکشنبه · ۰۹:۰۰»، «هر ماه (روز ۵) · ۱۰:۳۰»
private fun scheduleLabel(t: Todo): String = when (t.repeat) {
    1 -> "هر روز  ·  " + hhmm(t.due)
    2 -> "هر " + WEEKDAYS[t.weekday.coerceIn(0, 6)] + "  ·  " + hhmm(t.due)
    3 -> "هر ماه (روز " + toFa("${t.monthDay}") + ")  ·  " + hhmm(t.due)
    else -> dueLabel(t.due)
}

class TodoActivity : AppCompatActivity() {

    private lateinit var listBox: LinearLayout
    private lateinit var banner: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "یادآورها"
        val p = pal()

        val frame = FrameLayout(this)
        frame.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(8), dp(16), dp(110))

        banner = LinearLayout(this)
        banner.orientation = LinearLayout.VERTICAL
        box.addView(banner, lp(MATCH, WRAP))
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        box.addView(listBox, lp(MATCH, WRAP))

        val scroll = ScrollView(this)
        scroll.addView(box)
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        val fab = ExtendedFloatingActionButton(this)
        fab.text = "یادآور جدید"
        fab.icon = ContextCompat.getDrawable(this, R.drawable.ic_add)
        fab.setOnClickListener { showEdit(null) }
        val fl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END)
        fl.setMargins(dp(16), dp(16), dp(16), dp(20))
        frame.addView(fab, fl)
        setContentView(withBottomNav(frame))
    }

    override fun onResume() {
        super.onResume()
        Alerts.scheduleAll(this)
        refresh()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun refresh() {
        val p = pal()
        // هشدار: بدون اجازه‌ی آلارم دقیق، یادآورها ممکن است کمی دیر برسند
        banner.removeAllViews()
        if (!Alerts.exactAllowed(this) && Build.VERSION.SDK_INT >= 31) {
            val c = card(p.warnContainer, 16)
            val inner = LinearLayout(this)
            inner.orientation = LinearLayout.VERTICAL
            inner.setPadding(dp(16), dp(12), dp(16), dp(12))
            inner.addView(label(R.style.Text_BodyMedium, "برای اینکه یادآورها سر وقت برسند، اجازه‌ی «آلارم و یادآور دقیق» را بده.", p.onWarnContainer))
            val b = textButton("باز کردن تنظیمات", 0, p.onWarnContainer)
            b.setOnClickListener {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            }
            inner.addView(b, lp(WRAP, WRAP, t = 4))
            c.addView(inner)
            banner.addView(c, lp(MATCH, WRAP, b = 8))
        }

        listBox.removeAllViews()
        val now = System.currentTimeMillis()
        val all = TodoStore.all(this)
        if (all.isEmpty()) {
            val e = LinearLayout(this)
            e.orientation = LinearLayout.VERTICAL
            e.gravity = Gravity.CENTER
            e.addView(label(R.style.Text_TitleMedium, "هنوز یادآوری نساخته‌ای", p.onSurface))
            e.addView(
                label(R.style.Text_BodyMedium, "مثلا «ساعت ۱۸ مرغ را از فریزر دربیار» و زمانش را بگذار؛ سر وقت اعلان یا آلارم می‌دهد.", p.onSurfaceVariant),
                lp(WRAP, WRAP, t = 6)
            )
            listBox.addView(e, lp(MATCH, WRAP, t = 64))
            return
        }
        val active = all.filter { !it.done }.sortedBy { it.due }
        val overdue = active.filter { it.due < now && it.repeat == 0 }
        val upcoming = active.filter { it !in overdue }
        val done = all.filter { it.done }.sortedByDescending { it.due }.take(10)
        section("گذشته و انجام‌نشده", overdue)
        section("پیش رو", upcoming)
        section("انجام‌شده", done)
    }

    private fun section(title: String, list: List<Todo>) {
        if (list.isEmpty()) return
        val p = pal()
        listBox.addView(label(R.style.Text_LabelLarge, title, p.onSurfaceVariant), lp(WRAP, WRAP, t = 16, b = 8, l = 4))
        for (t in list) listBox.addView(todoCard(t), lp(MATCH, WRAP, t = 4, b = 4))
    }

    private fun todoCard(t: Todo): View {
        val p = pal()
        val now = System.currentTimeMillis()
        val overdue = !t.done && t.due < now && t.repeat == 0
        val card = card(p.surfaceContainerLow, 12)
        card.isClickable = true
        card.isFocusable = true
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.setPadding(dp(12), dp(12), dp(16), dp(12))
        row.minimumHeight = dp(72)

        val check = iconButton(
            R.drawable.ic_check,
            if (t.done) p.primary else p.surfaceContainerHigh,
            if (t.done) p.onPrimary else p.onSurfaceVariant, 44, "انجام شد"
        )
        check.setOnClickListener {
            if (t.done) TodoStore.upsert(this, t.copy(done = false)) else TodoStore.complete(this, t)
            refresh()
        }
        row.addView(check, lp(dp(44), dp(44), l = 12))

        val tb = LinearLayout(this)
        tb.orientation = LinearLayout.VERTICAL
        val title = label(R.style.Text_TitleMedium, t.title, p.onSurface)
        if (t.done) title.paintFlags = title.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        title.applyBidi(t.title)
        title.maxLines = 4
        title.ellipsize = android.text.TextUtils.TruncateAt.END
        tb.addView(title, lp(MATCH, WRAP))
        val meta = LinearLayout(this)
        meta.orientation = LinearLayout.HORIZONTAL
        meta.gravity = Gravity.CENTER_VERTICAL
        val whenText = if (t.repeat == 0) dueLabel(t.due) else scheduleLabel(t) + "  ·  بعدی: " + dueLabel(t.due)
        meta.addView(
            label(R.style.Text_BodySmall, whenText, if (overdue) p.error else p.onSurfaceVariant)
        )
        val tag = TextView(this)
        tag.setTextAppearance(R.style.Text_LabelSmall)
        tag.text = (if (t.alarm) "آلارم" else "اعلان") + (if (!t.active && !t.done) " · غیرفعال" else "")
        tag.setTextColor(p.onSecondaryContainer)
        tag.background = roundBg(p.secondaryContainer, 8)
        tag.setPadding(dp(8), dp(1), dp(8), dp(1))
        meta.addView(tag, lp(WRAP, WRAP, l = 8))
        if (overdue) {
            val late = TextView(this)
            late.setTextAppearance(R.style.Text_LabelSmall)
            late.text = "عقب‌افتاده"
            late.setTextColor(p.onErrorContainer)
            late.background = roundBg(p.errorContainer, 8)
            late.setPadding(dp(8), dp(1), dp(8), dp(1))
            meta.addView(late, lp(WRAP, WRAP, l = 6))
        }
        tb.addView(meta, lp(WRAP, WRAP, t = 4))
        if (t.note.isNotBlank()) {
            val noteTv = label(R.style.Text_BodySmall, t.note, p.onSurfaceVariant)
            noteTv.applyBidi(t.note)
            noteTv.maxLines = 3
            noteTv.ellipsize = android.text.TextUtils.TruncateAt.END
            tb.addView(noteTv, lp(MATCH, WRAP, t = 4))
        }
        row.addView(tb, lp(0, WRAP, 1f))
        if (!t.done) {
            val sw = MaterialSwitch(this)
            sw.isChecked = t.active
            sw.contentDescription = "فعال یا غیرفعال کردن یادآور"
            sw.setOnCheckedChangeListener { _, on ->
                val now = System.currentTimeMillis()
                val due = if (on && t.repeat != 0) TodoStore.nextRun(t, now) else t.due
                TodoStore.upsert(this, t.copy(active = on, due = due))
                refresh()
            }
            row.addView(sw)
            if (!t.active) card.alpha = 0.6f
        }
        card.addView(row)
        card.setOnClickListener { showEdit(t) }
        return card
    }

    private fun showEdit(t: Todo?) {
        val p = pal()
        val dlg = BottomSheetDialog(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(20), dp(8), dp(20), dp(20))

        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.addView(label(R.style.Text_TitleLarge, if (t == null) "یادآور جدید" else "ویرایش یادآور", p.onSurface), lp(0, WRAP, 1f))
        if (t != null) {
            val del = iconButton(R.drawable.ic_delete, android.graphics.Color.TRANSPARENT, p.error, 44, "حذف")
            del.setOnClickListener {
                MaterialAlertDialogBuilder(this)
                    .setTitle("این یادآور حذف شود؟")
                    .setMessage("«" + t.title + "»\n" + scheduleLabel(t))
                    .setPositiveButton("حذف") { _, _ ->
                        TodoStore.delete(this, t.id)
                        dlg.dismiss()
                        refresh()
                    }
                    .setNegativeButton("لغو", null)
                    .show()
            }
            header.addView(del)
        }
        box.addView(header, lp(MATCH, dp(48)))
        val err = ErrorBanner(this)
        box.addView(err.view, lp(MATCH, WRAP, t = 4, b = 4))

        val titleF = textField("چه کاری باید انجام شود؟")
        titleF.et.setText(t?.title ?: "")
        titleF.et.bidiInput()
        box.addView(titleF.til, lp(MATCH, WRAP, t = 8))
        val noteF = textField("توضیح (اختیاری)")
        noteF.et.setText(t?.note ?: "")
        noteF.et.bidiInput()
        box.addView(noteF.til, lp(MATCH, WRAP, t = 12))

        // زمان
        val startZ = if (t != null) LocalDateTime.ofInstant(Instant.ofEpochMilli(t.due), ZoneId.systemDefault())
        else LocalDateTime.now().plusHours(1).withMinute(0).withSecond(0).withNano(0)
        var date: LocalDate = startZ.toLocalDate()
        var time: LocalTime = startZ.toLocalTime()
        var repeat = t?.repeat ?: 0
        var weekday = t?.weekday ?: weekdayIndex(date)
        val todayJ = Jalali.g2j(date.year, date.monthValue, date.dayOfMonth)
        var monthDay = t?.monthDay ?: todayJ[2]

        // تکرار (اول انتخاب می‌شود چون بقیه‌ی فرم به آن بستگی دارد)
        box.addView(label(R.style.Text_LabelLarge, "تکرار", p.onSurfaceVariant), lp(WRAP, WRAP, t = 16, b = 4))
        val repGroup = ChipGroup(this)
        repGroup.isSingleSelection = true
        repGroup.isSelectionRequired = true
        repGroup.chipSpacingHorizontal = dp(8)
        val repChips = ArrayList<Chip>()
        val dateF = textField("تاریخ")
        val timeF = textField("ساعت")
        val weekBox = LinearLayout(this)
        val monthBox = LinearLayout(this)
        fun updateVis() {
            dateF.til.visibility = if (repeat == 0) View.VISIBLE else View.GONE
            weekBox.visibility = if (repeat == 2) View.VISIBLE else View.GONE
            monthBox.visibility = if (repeat == 3) View.VISIBLE else View.GONE
        }
        for ((i, n) in listOf("یک‌بار", "هر روز", "هر هفته", "هر ماه").withIndex()) {
            val c = filterChip(n)
            c.id = View.generateViewId()
            c.setOnClickListener {
                repeat = i
                updateVis()
            }
            repChips.add(c)
            repGroup.addView(c)
        }
        repGroup.check(repChips[repeat.coerceIn(0, 3)].id)
        box.addView(repGroup, lp(MATCH, WRAP))

        // تاریخ (فقط برای یک‌بار) و ساعت
        dateF.et.isFocusable = false
        dateF.et.isClickable = true
        dateF.et.setText(Jalali.format(date))
        dateF.til.endIconMode = TextInputLayout.END_ICON_CUSTOM
        dateF.til.setEndIconDrawable(R.drawable.ic_calendar)
        val pickDate = {
            pickJalaliDate(date) { d ->
                date = d
                dateF.et.setText(Jalali.format(d))
            }
        }
        dateF.et.setOnClickListener { pickDate() }
        dateF.til.setEndIconOnClickListener { pickDate() }

        timeF.et.isFocusable = false
        timeF.et.isClickable = true
        timeF.et.setText(toFa(String.format(Locale.US, "%02d:%02d", time.hour, time.minute)))
        val pickTime = {
            TimePickerDialog(this, { _, h, m ->
                time = LocalTime.of(h, m)
                timeF.et.setText(toFa(String.format(Locale.US, "%02d:%02d", h, m)))
            }, time.hour, time.minute, true).show()
        }
        timeF.et.setOnClickListener { pickTime() }

        val dtRow = LinearLayout(this)
        dtRow.orientation = LinearLayout.HORIZONTAL
        dtRow.addView(dateF.til, lp(0, WRAP, 1.3f, r = 6))
        dtRow.addView(timeF.til, lp(0, WRAP, 1f, l = 6))
        box.addView(dtRow, lp(MATCH, WRAP, t = 12))

        // روز هفته (فقط برای هفتگی)
        weekBox.orientation = LinearLayout.VERTICAL
        weekBox.addView(label(R.style.Text_LabelLarge, "روز هفته", p.onSurfaceVariant), lp(WRAP, WRAP, t = 12, b = 4))
        val wdGroup = ChipGroup(this)
        wdGroup.isSingleSelection = true
        wdGroup.isSelectionRequired = true
        wdGroup.chipSpacingHorizontal = dp(8)
        val wdChips = ArrayList<Chip>()
        for ((i, n) in WEEKDAYS.withIndex()) {
            val c = filterChip(n)
            c.id = View.generateViewId()
            c.setOnClickListener { weekday = i }
            wdChips.add(c)
            wdGroup.addView(c)
        }
        wdGroup.check(wdChips[weekday.coerceIn(0, 6)].id)
        weekBox.addView(wdGroup, lp(MATCH, WRAP))
        box.addView(weekBox, lp(MATCH, WRAP))

        // روز ماه شمسی (فقط برای ماهانه)
        monthBox.orientation = LinearLayout.VERTICAL
        val mRow = LinearLayout(this)
        mRow.orientation = LinearLayout.HORIZONTAL
        mRow.gravity = Gravity.CENTER_VERTICAL
        mRow.addView(label(R.style.Text_LabelLarge, "روز ماه (شمسی)", p.onSurfaceVariant), lp(0, WRAP, 1f))
        val mNum = label(R.style.Text_TitleLarge, toFa("$monthDay"), p.onSurface)
        mNum.gravity = Gravity.CENTER
        val mMinus = iconButton(R.drawable.ic_remove, p.secondaryContainer, p.onSecondaryContainer, 44, "کم")
        val mPlus = iconButton(R.drawable.ic_add, p.secondaryContainer, p.onSecondaryContainer, 44, "زیاد")
        mMinus.setOnClickListener {
            if (monthDay > 1) {
                monthDay--
                mNum.text = toFa("$monthDay")
            }
        }
        mPlus.setOnClickListener {
            if (monthDay < 31) {
                monthDay++
                mNum.text = toFa("$monthDay")
            }
        }
        mRow.addView(mMinus)
        mRow.addView(mNum, lp(dp(56), WRAP))
        mRow.addView(mPlus)
        monthBox.addView(mRow, lp(MATCH, WRAP, t = 12))
        monthBox.addView(
            label(R.style.Text_BodySmall, "اگر ماه کوتاه‌تر باشد (مثلا روز ۳۱ در ماه‌های ۳۰ روزه)، آخرین روز همان ماه حساب می‌شود.", p.onSurfaceVariant),
            lp(MATCH, WRAP, t = 4)
        )
        box.addView(monthBox, lp(MATCH, WRAP))
        updateVis()

        // نوع هشدار
        box.addView(label(R.style.Text_LabelLarge, "نوع هشدار", p.onSurfaceVariant), lp(WRAP, WRAP, t = 16, b = 4))
        var alarm = t?.alarm ?: false
        val alGroup = ChipGroup(this)
        alGroup.isSingleSelection = true
        alGroup.isSelectionRequired = true
        alGroup.chipSpacingHorizontal = dp(8)
        val alChips = ArrayList<Chip>()
        for ((i, n) in listOf("اعلان", "آلارم (صدای بلند)").withIndex()) {
            val c = filterChip(n)
            c.id = View.generateViewId()
            c.setOnClickListener { alarm = (i == 1) }
            alChips.add(c)
            alGroup.addView(c)
        }
        alGroup.check(alChips[if (alarm) 1 else 0].id)
        box.addView(alGroup, lp(MATCH, WRAP))

        val save = filledButton("ذخیره", R.drawable.ic_check)
        val cancel = outlinedButton("لغو")
        cancel.setOnClickListener { dlg.dismiss() }
        val btns = LinearLayout(this)
        btns.orientation = LinearLayout.HORIZONTAL
        btns.addView(save, lp(0, dp(52), 2f, r = 6))
        btns.addView(cancel, lp(0, dp(52), 1f, l = 6))
        box.addView(btns, lp(MATCH, WRAP, t = 24))

        save.setOnClickListener {
            val title = titleF.et.text.toString().trim()
            if (title.isEmpty()) {
                err.show("بنویس چه کاری باید انجام شود")
                return@setOnClickListener
            }
            val now = System.currentTimeMillis()
            val id = t?.id ?: UUID.randomUUID().toString()
            val note = noteF.et.text.toString().trim()
            val todo: Todo
            if (repeat == 0) {
                val due = date.atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                if (due <= now) {
                    err.show("زمان یادآور باید در آینده باشد")
                    return@setOnClickListener
                }
                todo = Todo(id, title, note, due, 0, alarm, false, active = t?.active ?: true)
            } else {
                // یادآور تکراری تاریخ ندارد؛ فقط ساعت (و روز هفته یا روز ماه) مهم است
                val timeOnly = LocalDate.now().atTime(time).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                val base = Todo(id, title, note, timeOnly, repeat, alarm, false, weekday, monthDay, t?.active ?: true)
                todo = base.copy(due = TodoStore.nextRun(base, now))
            }
            TodoStore.upsert(this, todo)
            dlg.dismiss()
            refresh()
            if (alarm) askAlarmScreenPermission(this, null)
        }

        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        dlg.setContentView(scroll)
        dlg.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dlg.behavior.skipCollapsed = true
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dlg.show()
    }
}
