package com.rz.app

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.text.TextPaint
import android.text.TextUtils
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.res.ResourcesCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import org.json.JSONArray
import org.json.JSONObject
import java.io.OutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

// ---------- سابقه‌ی فعالیت (روی همین گوشی) ----------
// فقط نام کالا، نوع کار، جزئیات، کاربر و زمان ذخیره می‌شود. هیچ کد دسترسی یا اطلاعات ورود در سابقه نیست.

object ActivityLog {
    private const val MAX = 500

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("rz_history", Context.MODE_PRIVATE)

    private fun readAll(c: Context): MutableList<LogEntry> {
        val a = JSONArray(sp(c).getString("log", "[]") ?: "[]")
        val out = ArrayList<LogEntry>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            out.add(LogEntry(o.getLong("t"), o.optString("u"), o.getString("k"), o.optString("n"), o.optString("d")))
        }
        return out
    }

    fun add(c: Context, events: List<LogEvent>) {
        if (events.isEmpty()) return
        val user = if (Session.loggedIn(c)) Session.username(c) else "این گوشی"
        val now = System.currentTimeMillis()
        val list = readAll(c)
        for (e in events) list.add(LogEntry(now, user, e.type, e.name, e.detail))
        val keep = if (list.size > MAX) list.subList(list.size - MAX, list.size) else list
        val a = JSONArray()
        for (e in keep) a.put(JSONObject().put("t", e.time).put("u", e.user).put("k", e.type).put("n", e.name).put("d", e.detail))
        sp(c).edit().putString("log", a.toString()).apply()
    }

    // جدیدترین‌ها اول
    fun all(c: Context): List<LogEntry> = readAll(c).reversed()

    fun clear(c: Context) {
        sp(c).edit().remove("log").apply()
    }
}

// ---------- آمار و گزارش‌ها ----------

class ReportsActivity : AppCompatActivity() {

    private val xlsxLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")) { uri ->
            if (uri != null) save(uri, "Excel") { out ->
                out.write(buildReportWorkbook(currentReportData()))
            }
        }

    private val pdfLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
            if (uri != null) save(uri, "PDF") { out -> buildPdfReport(this, currentReportData(), out) }
        }

    private fun currentReportData(): ReportData {
        val who = if (Session.loggedIn(this)) Session.username(this) else "این گوشی"
        return buildReportData(Store.load(this), ActivityLog.all(this), LocalDate.now(), Prefs.days(this), who)
    }

    private fun save(uri: android.net.Uri, kind: String, write: (OutputStream) -> Unit) {
        try {
            contentResolver.openOutputStream(uri)?.use { write(it) }
            Toast.makeText(this, "فایل " + kind + " ذخیره شد", Toast.LENGTH_LONG).show()
        } catch (e: Exception) {
            Toast.makeText(this, "ذخیره‌ی فایل انجام نشد", Toast.LENGTH_LONG).show()
        }
    }

    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "آمار و گزارش‌ها"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(16), dp(8), dp(16), dp(24))
        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun sectionTitle(text: String) {
        box.addView(label(R.style.Text_TitleSmall, text, pal().onSurface), lp(WRAP, WRAP, t = 20, b = 8))
    }

    // یک ردیف نمودار میله‌ای: نام، میله‌ی نسبی و مقدار
    private fun barRow(name: String, value: Int, max: Int, color: Int): LinearLayout {
        val p = pal()
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val n = label(R.style.Text_BodyMedium, name, p.onSurface)
        n.maxLines = 1
        n.ellipsize = TextUtils.TruncateAt.END
        r.addView(n, lpRel(0, WRAP, 0.42f, end = 8))
        val track = LinearLayout(this)
        track.orientation = LinearLayout.HORIZONTAL
        track.layoutDirection = View.LAYOUT_DIRECTION_RTL
        track.background = roundBg(p.surfaceContainerHigh, 4)
        val frac = if (max <= 0) 0f else (value.toFloat() / max).coerceIn(0f, 1f)
        val fill = View(this)
        fill.background = roundBg(color, 4)
        track.addView(fill, LinearLayout.LayoutParams(0, MATCH, if (value > 0) maxOf(frac, 0.03f) else 0f))
        track.addView(View(this), LinearLayout.LayoutParams(0, MATCH, 1f - (if (value > 0) maxOf(frac, 0.03f) else 0f)))
        r.addView(track, lpRel(0, dp(8), 0.46f))
        val v = label(R.style.Text_LabelLarge, toFa("$value"), p.onSurface)
        v.gravity = Gravity.END
        r.addView(v, lpRel(0, WRAP, 0.12f, start = 8))
        r.minimumHeight = dp(32)
        return r
    }

    private fun render() {
        val p = pal()
        box.removeAllViews()
        val rd = currentReportData()
        val items = rd.rows
        val st = rd

        if (items.isEmpty()) {
            val e = label(R.style.Text_BodyMedium, "هنوز کالایی ثبت نشده؛ بعد از ثبت اولین کالا آمار اینجا نمایش داده می‌شود.", p.onSurfaceVariant)
            e.gravity = Gravity.CENTER
            box.addView(e, lp(MATCH, WRAP, t = 32, b = 8))
        } else {
            // خلاصه
            sectionTitle("موجودی انبار")
            val sum = card(p.surfaceContainerLow, 12)
            val sl = LinearLayout(this)
            sl.orientation = LinearLayout.VERTICAL
            fun line(k: String, v: String, col: Int): LinearLayout {
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                r.setPadding(dp(16), dp(12), dp(16), dp(12))
                r.addView(label(R.style.Text_BodyMedium, k, p.onSurfaceVariant), lp(0, WRAP, 1f))
                r.addView(label(R.style.Text_TitleMedium, v, col))
                return r
            }
            sl.addView(line("تعداد کالاها", toFa("${st.total}"), p.onSurface))
            sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            sl.addView(line("مجموع تعداد (عدد)", toFa("${st.units}"), p.onSurface))
            sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            sl.addView(line("سالم", toFa("${st.ok}"), p.success))
            sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            sl.addView(line("نزدیک انقضا", toFa("${st.near}"), p.warning))
            sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            sl.addView(line("منقضی", toFa("${st.expired}"), p.error))
            sum.addView(sl)
            box.addView(sum, lp(MATCH, WRAP))

            // نوار وضعیت
            sectionTitle("وضعیت انقضا")
            val bar = LinearLayout(this)
            bar.orientation = LinearLayout.HORIZONTAL
            bar.layoutDirection = View.LAYOUT_DIRECTION_RTL
            bar.background = roundBg(p.surfaceContainerHigh, 6)
            fun seg(n: Int, col: Int) {
                if (n <= 0) return
                val v = View(this)
                v.background = roundBg(col, 6)
                bar.addView(v, LinearLayout.LayoutParams(0, MATCH, n.toFloat()))
            }
            seg(st.ok, p.success)
            seg(st.near, p.warning)
            seg(st.expired, p.error)
            box.addView(bar, lp(MATCH, dp(14)))
            val legend = label(
                R.style.Text_BodySmall,
                "سالم " + toFa("${st.ok}") + "  ·  نزدیک انقضا " + toFa("${st.near}") + "  ·  منقضی " + toFa("${st.expired}"),
                p.onSurfaceVariant
            )
            box.addView(legend, lp(WRAP, WRAP, t = 8))

            // توزیع دسته‌ها (بر اساس مجموع تعداد)
            sectionTitle("توزیع دسته‌بندی")
            val maxMain = st.mains.maxOfOrNull { it.units } ?: 0
            for (m in st.mains) box.addView(barRow(m.name, m.units, maxMain, p.primary))
            val subs = st.subs.filter { it.sub != NO_SUB }.sortedByDescending { it.units }.take(5)
                .map { Pair(it.main + CAT_SEP + it.sub, it.units) }
            if (subs.isNotEmpty()) {
                box.addView(label(R.style.Text_LabelLarge, "پرتعدادترین زیردسته‌ها", p.onSurfaceVariant), lp(WRAP, WRAP, t = 16, b = 4))
                val maxSub = subs.maxOf { it.second }
                for (s in subs) box.addView(barRow(catLabel(s.first), s.second, maxSub, p.secondary))
            }
        }

        // خروجی
        sectionTitle("خروجی گزارش")
        box.addView(
            label(R.style.Text_BodySmall, "نام، تعداد، دسته، تاریخ انقضای شمسی و وضعیت هر کالا؛ مرتب‌شده بر اساس نزدیک‌ترین انقضا.", p.onSurfaceVariant),
            lp(MATCH, WRAP, b = 12)
        )
        val ex = filledButton("خروجی Excel", R.drawable.ic_download)
        ex.setOnClickListener { xlsxLauncher.launch("rz-report-" + LocalDate.now() + ".xlsx") }
        box.addView(ex, lp(MATCH, dp(52)))
        val pd = outlinedButton("خروجی PDF", R.drawable.ic_download)
        pd.setOnClickListener { pdfLauncher.launch("rz-report-" + LocalDate.now() + ".pdf") }
        box.addView(pd, lp(MATCH, dp(52), t = 8))

        sectionTitle("سابقه")
        val hist = card(p.surfaceContainerLow, 12)
        hist.addView(listRow(R.drawable.ic_history, "سابقه‌ی فعالیت", "افزودن، ویرایش، تغییر تعداد و حذف کالاها") {
            startActivity(android.content.Intent(this, HistoryActivity::class.java))
        })
        box.addView(hist, lp(MATCH, WRAP))
    }
}

// ---------- سابقه‌ی فعالیت ----------

class HistoryActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "سابقه‌ی فعالیت"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(16), dp(8), dp(16), dp(24))
        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun render() {
        val p = pal()
        box.removeAllViews()
        val all = ActivityLog.all(this)
        if (all.isEmpty()) {
            val t = label(R.style.Text_TitleMedium, "هنوز فعالیتی ثبت نشده", p.onSurface)
            t.gravity = Gravity.CENTER
            box.addView(t, lp(MATCH, WRAP, t = 56))
            val h = label(R.style.Text_BodyMedium, "از این به بعد، هر افزودن، ویرایش، تغییر تعداد و حذف کالا اینجا ثبت می‌شود.", p.onSurfaceVariant)
            h.gravity = Gravity.CENTER
            box.addView(h, lp(MATCH, WRAP, t = 6))
            return
        }
        box.addView(
            label(R.style.Text_BodySmall, "فعالیت‌هایی که روی همین گوشی انجام شده است (آخرین " + toFa("${all.size}") + " مورد).", p.onSurfaceVariant),
            lp(MATCH, WRAP, b = 4)
        )
        val zone = ZoneId.systemDefault()
        var lastDay: LocalDate? = null
        var group: LinearLayout? = null
        for (e in all) {
            val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(e.time), zone)
            val day = dt.toLocalDate()
            if (day != lastDay) {
                lastDay = day
                val today = LocalDate.now()
                val name = when (day) {
                    today -> "امروز"
                    today.minusDays(1) -> "دیروز"
                    else -> Jalali.format(day)
                }
                box.addView(label(R.style.Text_LabelLarge, name, p.onSurfaceVariant), lp(WRAP, WRAP, t = 16, b = 8))
                val c = card(p.surfaceContainerLow, 12)
                group = LinearLayout(this)
                group.orientation = LinearLayout.VERTICAL
                c.addView(group)
                box.addView(c, lp(MATCH, WRAP))
            }
            val g = group!!
            if (g.childCount > 0) g.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            g.addView(entryRow(e, dt))
        }
        val clear = textButton("پاک کردن سابقه", R.drawable.ic_delete, p.error)
        clear.setOnClickListener {
            MaterialAlertDialogBuilder(this)
                .setTitle("سابقه پاک شود؟")
                .setMessage("فقط فهرست سابقه‌ی همین گوشی پاک می‌شود؛ به کالاها دست نمی‌زند.")
                .setPositiveButton("پاک کن") { _, _ ->
                    ActivityLog.clear(this)
                    render()
                }
                .setNegativeButton("لغو", null)
                .show()
        }
        box.addView(clear, lp(MATCH, dp(48), t = 16))
    }

    private fun entryRow(e: LogEntry, dt: LocalDateTime): View {
        val p = pal()
        val icon = when (e.type) {
            "create" -> R.drawable.ic_add
            "delete" -> R.drawable.ic_delete
            else -> R.drawable.ic_edit
        }
        val tint = if (e.type == "delete") p.error else p.onSurfaceVariant
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.layoutDirection = View.LAYOUT_DIRECTION_RTL
        r.setPadding(dp(16), dp(12), dp(16), dp(12))
        val ic = ImageView(this)
        ic.setImageResource(icon)
        ic.imageTintList = android.content.res.ColorStateList.valueOf(tint)
        r.addView(ic, lpRel(dp(SETTINGS_ICON_DP), dp(SETTINGS_ICON_DP), end = SETTINGS_GAP_DP))
        val tb = LinearLayout(this)
        tb.orientation = LinearLayout.VERTICAL
        val nameTv = label(R.style.Text_BodyLarge, e.name, p.onSurface)
        nameTv.applyBidi(e.name)
        tb.addView(nameTv, lp(MATCH, WRAP))
        tb.addView(label(R.style.Text_BodySmall, logTypeFa(e.type) + (if (e.detail.isNotEmpty()) "  ·  " + e.detail else ""), p.onSurfaceVariant), lp(WRAP, WRAP, t = 2))
        val time = toFa(String.format(Locale.US, "%02d:%02d", dt.hour, dt.minute))
        tb.addView(label(R.style.Text_LabelSmall, time + "  ·  " + e.user, p.onSurfaceVariant), lp(WRAP, WRAP, t = 2))
        r.addView(tb, lpRel(0, WRAP, 1f))
        return r
    }
}
