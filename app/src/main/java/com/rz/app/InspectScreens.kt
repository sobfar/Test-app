package com.rz.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.progressindicator.LinearProgressIndicator
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

private fun timeText(ms: Long): String {
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), ZoneId.systemDefault())
    return Jalali.format(dt.toLocalDate()) + "  " + toFa(String.format(Locale.US, "%02d:%02d", dt.hour, dt.minute))
}

private fun scrollPage(a: AppCompatActivity): Pair<ScrollView, LinearLayout> {
    val box = LinearLayout(a)
    box.orientation = LinearLayout.VERTICAL
    box.layoutDirection = View.LAYOUT_DIRECTION_RTL
    box.setPadding(a.dp(16), a.dp(8), a.dp(16), a.dp(32))
    val sv = ScrollView(a)
    sv.layoutDirection = View.LAYOUT_DIRECTION_RTL
    sv.addView(box)
    return Pair(sv, box)
}

// ---------- داشبورد بازرسی روزانه ----------
class InspectionHomeActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout
    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/x-ndjson")) { uri ->
            if (uri != null) try {
                contentResolver.openOutputStream(uri)?.use { o ->
                    val f = InspectStore.datasetFile(this)
                    if (f.exists()) f.inputStream().use { it.copyTo(o) }
                }
                Toast.makeText(this, "دیتاست ذخیره شد", Toast.LENGTH_SHORT).show()
            } catch (e: Exception) {
                Toast.makeText(this, "ذخیره‌ی فایل انجام نشد", Toast.LENGTH_SHORT).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "بازرسی روزانه"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val (sv, b) = scrollPage(this)
        box = b
        setContentView(sv)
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
        val today = InspectStore.todayIso()
        val items = Store.load(this)
        val session = InspectStore.ensureSession(this, items, today)
        val records = InspectStore.records(this)
        val isAdmin = Session.role(this) == "admin"

        box.addView(label(R.style.Text_BodyMedium, "تاریخ امروز: " + Jalali.format(LocalDate.parse(today)), p.onSurfaceVariant), lp(WRAP, WRAP, t = 4, b = 8))

        if (session == null) {
            val t = label(R.style.Text_TitleMedium, "کالایی برای بازرسی نیست", p.onSurface)
            t.gravity = Gravity.CENTER
            box.addView(t, lp(MATCH, WRAP, t = 48))
            val h = label(R.style.Text_BodyMedium, "بازرسی روی کالاهای موجود انبار انجام می‌شود. اول چند کالا ثبت کن.", p.onSurfaceVariant)
            h.gravity = Gravity.CENTER
            box.addView(h, lp(MATCH, WRAP, t = 6))
        } else {
            val prog = dayProgress(session, records)
            val latest = latestPerItem(records, today)
            // ----- پیشرفت -----
            val pc = card(p.surfaceContainerLow, 12)
            val pb = LinearLayout(this)
            pb.orientation = LinearLayout.VERTICAL
            pb.setPadding(dp(16), dp(14), dp(16), dp(16))
            val top = LinearLayout(this)
            top.orientation = LinearLayout.HORIZONTAL
            top.gravity = Gravity.CENTER_VERTICAL
            top.addView(label(R.style.Text_TitleMedium, "پیشرفت بازرسی امروز", p.onSurface), lp(0, WRAP, 1f))
            top.addView(label(R.style.Text_TitleLarge, toFa("${prog.percent}") + "٪", p.onSurface))
            pb.addView(top)
            val bar = LinearProgressIndicator(this)
            bar.max = 100
            bar.progress = prog.percent
            pb.addView(bar, lp(MATCH, WRAP, t = 10, b = 12))
            fun stat(k: String, v: Int, c: Int): LinearLayout {
                val col = LinearLayout(this)
                col.orientation = LinearLayout.VERTICAL
                col.gravity = Gravity.CENTER
                col.addView(label(R.style.Text_TitleLarge, toFa("$v"), c))
                col.addView(label(R.style.Text_LabelSmall, k, p.onSurfaceVariant))
                return col
            }
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            for ((k, v, c) in listOf(
                Triple("انتخاب‌شده", prog.selected, p.onSurface), Triple("انجام‌شده", prog.completed, p.onSurface),
                Triple("باقی‌مانده", prog.remaining, p.warning), Triple("موفق", prog.ok, p.success),
                Triple("مغایرت", prog.discrepancies, p.error), Triple("ردشده", prog.skipped, p.onSurfaceVariant)
            )) row.addView(stat(k, v, c), lp(0, WRAP, 1f))
            pb.addView(row)
            pc.addView(pb)
            box.addView(pc, lp(MATCH, WRAP))

            // ----- شروع / ادامه -----
            val next = session.itemIds.firstOrNull { latest[it] == null }
            val go = filledButton(
                if (next == null) "همه‌ی بازرسی‌های امروز ثبت شد" else if (prog.completed + prog.skipped == 0) "شروع بازرسی" else "ادامه‌ی بازرسی",
                R.drawable.ic_check
            )
            go.isEnabled = next != null
            go.setOnClickListener { next?.let { open(it) } }
            box.addView(go, lp(MATCH, dp(60), t = 12))

            // ----- فهرست کالاهای امروز -----
            box.addView(label(R.style.Text_TitleSmall, "کالاهای امروز", p.onSurface), lp(WRAP, WRAP, t = 20, b = 8))
            val lc = card(p.surfaceContainerLow, 12)
            val ll = LinearLayout(this)
            ll.orientation = LinearLayout.VERTICAL
            for ((i, id) in session.itemIds.withIndex()) {
                if (i > 0) ll.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
                val it0 = items.firstOrNull { it.id == id }
                val rec = latest[id]
                val draft = InspectStore.loadDraft(this, today, id)
                val (st, col) = when {
                    rec == null && draft != null -> Pair("نیمه‌کاره", p.warning)
                    rec == null -> Pair("انجام نشده", p.onSurfaceVariant)
                    rec.skipped -> Pair("ردشده", p.onSurfaceVariant)
                    rec.success -> Pair("تأیید کامل", p.success)
                    else -> Pair(try { Overall.valueOf(rec.overall).fa } catch (e: Exception) { rec.overall }, p.error)
                }
                val r = LinearLayout(this)
                r.orientation = LinearLayout.HORIZONTAL
                r.gravity = Gravity.CENTER_VERTICAL
                r.setPadding(dp(16), dp(12), dp(8), dp(12))
                val tb = LinearLayout(this)
                tb.orientation = LinearLayout.VERTICAL
                val nm = label(R.style.Text_BodyLarge, it0?.name ?: rec?.name ?: "(حذف‌شده)", p.onSurface)
                nm.applyBidi(nm.text.toString())
                tb.addView(nm, lp(MATCH, WRAP))
                tb.addView(label(R.style.Text_BodySmall, st, col), lp(WRAP, WRAP, t = 2))
                r.addView(tb, lp(0, WRAP, 1f))
                if (isAdmin && rec == null && it0 != null) {
                    val sw = iconButton(R.drawable.ic_refresh, android.graphics.Color.TRANSPARENT, p.onSurfaceVariant, 40, "جایگزین کردن کالا")
                    sw.setOnClickListener {
                        MaterialAlertDialogBuilder(this).setTitle("جایگزین کردن «" + it0.name + "»؟")
                            .setMessage("یک کالای دیگر از انبار (با اولویت بازرسی‌نشده‌ها) جای آن در فهرست امروز می‌آید.")
                            .setPositiveButton("جایگزین کن") { _, _ ->
                                if (!InspectStore.replace(this, items, today, id)) Toast.makeText(this, "کالای دیگری برای جایگزینی نیست", Toast.LENGTH_SHORT).show()
                                render()
                            }.setNegativeButton("لغو", null).show()
                    }
                    r.addView(sw)
                }
                r.isClickable = true
                r.setOnClickListener { open(id) }
                ll.addView(r)
            }
            lc.addView(ll)
            box.addView(lc, lp(MATCH, WRAP))
        }

        // ----- تنظیمات مدیر -----
        box.addView(label(R.style.Text_TitleSmall, "تنظیمات بازرسی", p.onSurface), lp(WRAP, WRAP, t = 24, b = 8))
        val sc = card(p.surfaceContainerLow, 12)
        val sl = LinearLayout(this)
        sl.orientation = LinearLayout.VERTICAL
        // تعداد روزانه
        var n = InspectStore.count(this)
        val ctl = LinearLayout(this)
        ctl.orientation = LinearLayout.HORIZONTAL
        ctl.gravity = Gravity.CENTER_VERTICAL
        val num = label(R.style.Text_TitleMedium, toFa("$n"), p.onSurface)
        num.gravity = Gravity.CENTER
        val minus = iconButton(R.drawable.ic_remove, p.secondaryContainer, p.onSecondaryContainer, 40, "کم")
        val plus = iconButton(R.drawable.ic_add, p.secondaryContainer, p.onSecondaryContainer, 40, "زیاد")
        minus.isEnabled = isAdmin
        plus.isEnabled = isAdmin
        minus.setOnClickListener { if (n > INSPECT_MIN) { n--; InspectStore.setCount(this, n); num.text = toFa("$n") } }
        plus.setOnClickListener { if (n < INSPECT_MAX) { n++; InspectStore.setCount(this, n); num.text = toFa("$n") } }
        ctl.addView(minus)
        ctl.addView(num, lp(dp(40), WRAP))
        ctl.addView(plus)
        sl.addView(settingsItem(R.drawable.ic_checklist, "تعداد کالا در هر روز", if (isAdmin) "بین ۳ تا ۱۰ (پیش‌فرض ۵)؛ از فهرست فردا اعمال می‌شود" else "فقط مدیر می‌تواند تغییر دهد", trailing = ctl))
        sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
        val sw = MaterialSwitch(this)
        sw.isChecked = InspectStore.retainImages(this)
        sw.isEnabled = isAdmin
        sw.setOnCheckedChangeListener { _, v -> InspectStore.setRetainImages(this, v) }
        sl.addView(settingsItem(R.drawable.ic_lock, "نگه‌داری تصویر تاریخ", "پیش‌فرض خاموش. تصویرها فقط در حافظه‌ی خصوصی همین برنامه می‌مانند و جای دیگری فرستاده نمی‌شوند.", trailing = sw))
        if (isAdmin) {
            sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            sl.addView(settingsItem(R.drawable.ic_delete, "حذف تصویرهای ذخیره‌شده", "فقط تصویرها پاک می‌شوند؛ سابقه‌ی بازرسی می‌ماند", danger = true) {
                MaterialAlertDialogBuilder(this).setTitle("همه‌ی تصویرهای بازرسی حذف شوند؟")
                    .setPositiveButton("حذف") { _, _ ->
                        Toast.makeText(this, toFa("${InspectStore.deleteAllImages(this)}") + " تصویر حذف شد", Toast.LENGTH_SHORT).show()
                    }.setNegativeButton("لغو", null).show()
            })
            sl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            sl.addView(settingsItem(R.drawable.ic_download, "خروجی دیتاست بازخورد OCR", "تاریخ‌های تاییدشده‌ی کاربر برای ارزیابی بعدی (بدون تصویر)") {
                exportLauncher.launch("rz-ocr-feedback-" + LocalDate.now() + ".jsonl")
            })
        }
        sc.addView(sl)
        box.addView(sc, lp(MATCH, WRAP))

        // ----- لینک‌ها -----
        val lk = card(p.surfaceContainerLow, 12)
        val lkl = LinearLayout(this)
        lkl.orientation = LinearLayout.VERTICAL
        lkl.addView(listRow(R.drawable.ic_history, "تاریخچه‌ی بازرسی", "همه‌ی بازرسی‌های ثبت‌شده با فیلتر") { startActivity(Intent(this, InspectionHistoryActivity::class.java)) })
        lkl.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
        lkl.addView(listRow(R.drawable.ic_chart, "آمار بازرسی", "نتایج، مغایرت‌ها، دقت OCR و پیشرفت روزانه") { startActivity(Intent(this, InspectionStatsActivity::class.java)) })
        lk.addView(lkl)
        box.addView(lk, lp(MATCH, WRAP, t = 16))
    }

    private fun open(itemId: String) {
        startActivity(Intent(this, InspectionActivity::class.java).putExtra("item", itemId).putExtra("date", InspectStore.todayIso()))
    }
}

// ---------- تاریخچه‌ی بازرسی + جزئیات ----------
class InspectionHistoryActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout
    private var kind = "all"
    private var range = 0           // 0 همه، 1 امروز، 2 هفت روز، 3 سی روز
    private var user = ""
    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "تاریخچه‌ی بازرسی"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val (sv, b) = scrollPage(this)
        box = b
        setContentView(sv)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun chips(labels: List<String>, sel: Int, on: (Int) -> Unit): android.widget.HorizontalScrollView {
        val sc = android.widget.HorizontalScrollView(this)
        sc.isHorizontalScrollBarEnabled = false
        val g = ChipGroup(this)
        g.isSingleLine = true
        g.isSingleSelection = true
        val row = LinearLayout(this)
        for ((i, t) in labels.withIndex()) {
            val c: Chip = filterChip(t)
            c.isChecked = (i == sel)
            c.setOnClickListener { on(i) }
            row.addView(c, lp(WRAP, WRAP, l = 6))
        }
        sc.addView(row)
        return sc
    }

    private fun render() {
        val p = pal()
        box.removeAllViews()
        val all = InspectStore.records(this)
        val kinds = listOf("all", "success", "failed", "date", "barcode", "inventory", "skipped")
        val kindNames = listOf("همه", "موفق", "ناموفق", "مغایرت تاریخ", "مغایرت بارکد", "مغایرت موجودی", "ردشده")
        box.addView(chips(kindNames, kinds.indexOf(kind)) { kind = kinds[it]; render() }, lp(MATCH, WRAP, t = 4))
        box.addView(chips(listOf("همه‌ی تاریخ‌ها", "امروز", "۷ روز اخیر", "۳۰ روز اخیر"), range) { range = it; render() }, lp(MATCH, WRAP, t = 4))
        val users = all.map { it.user }.filter { it.isNotEmpty() }.distinct()
        if (users.size > 1) {
            box.addView(chips(listOf("همه‌ی کاربران") + users, if (user.isEmpty()) 0 else users.indexOf(user) + 1) { user = if (it == 0) "" else users[it - 1]; render() }, lp(MATCH, WRAP, t = 4))
        }
        val q = textField("جستجوی کالا یا بارکد")
        q.et.setText(query)
        q.et.setOnEditorActionListener { v, _, _ -> query = v.text.toString(); render(); true }
        box.addView(q.til, lp(MATCH, WRAP, t = 8))

        val today = LocalDate.now()
        val from = when (range) { 1 -> today; 2 -> today.minusDays(6); 3 -> today.minusDays(29); else -> null }
        val list = filterRecords(all, from, null, query, user, kind)
        if (list.isEmpty()) {
            val t = label(R.style.Text_BodyMedium, if (all.isEmpty()) "هنوز بازرسی‌ای ثبت نشده است." else "نتیجه‌ای با این فیلترها پیدا نشد.", p.onSurfaceVariant)
            t.gravity = Gravity.CENTER
            box.addView(t, lp(MATCH, WRAP, t = 40))
            return
        }
        box.addView(label(R.style.Text_BodySmall, toFa("${list.size}") + " مورد", p.onSurfaceVariant), lp(WRAP, WRAP, t = 8, b = 4))
        val c = card(p.surfaceContainerLow, 12)
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        for ((i, r) in list.withIndex()) {
            if (i > 0) l.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            val row = LinearLayout(this)
            row.orientation = LinearLayout.VERTICAL
            row.setPadding(dp(16), dp(12), dp(16), dp(12))
            val nm = label(R.style.Text_BodyLarge, r.name, p.onSurface)
            nm.applyBidi(r.name)
            row.addView(nm, lp(MATCH, WRAP))
            val ov = try { Overall.valueOf(r.overall) } catch (e: Exception) { Overall.RECHECK }
            val col = if (r.success) p.success else if (r.skipped) p.onSurfaceVariant else if (ov == Overall.RECHECK) p.warning else p.error
            row.addView(label(R.style.Text_BodySmall, ov.fa + "  ·  " + timeText(r.time) + "  ·  " + r.user, col), lp(WRAP, WRAP, t = 2))
            row.isClickable = true
            row.setOnClickListener { startActivity(Intent(this, InspectionDetailActivity::class.java).putExtra("id", r.id)) }
            l.addView(row)
        }
        c.addView(l)
        box.addView(c, lp(MATCH, WRAP))
    }
}

class InspectionDetailActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "جزئیات بازرسی"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val (sv, box) = scrollPage(this)
        setContentView(sv)
        val p = pal()
        val r = InspectStore.records(this).firstOrNull { it.id == intent.getStringExtra("id") }
        if (r == null) {
            box.addView(label(R.style.Text_BodyMedium, "این بازرسی پیدا نشد.", p.onSurfaceVariant), lp(MATCH, WRAP, t = 40))
            return
        }
        val ov = try { Overall.valueOf(r.overall) } catch (e: Exception) { Overall.RECHECK }
        val nm = label(R.style.Text_HeadlineSmall, r.name, p.onSurface)
        nm.applyBidi(r.name)
        box.addView(nm, lp(MATCH, WRAP, t = 4))
        box.addView(label(R.style.Text_TitleMedium, ov.fa, if (r.success) p.success else if (r.skipped) p.onSurfaceVariant else p.error), lp(WRAP, WRAP, t = 4, b = 12))
        fun d(s: String) = if (s.isEmpty()) "—" else try { Jalali.format(LocalDate.parse(s)) } catch (e: Exception) { s }
        fun enumFa(s: String): String = try { BarcodeResult.valueOf(s).fa } catch (e: Exception) { try { DateRes.valueOf(s).fa } catch (e2: Exception) { try { InvChoice.valueOf(s).fa } catch (e3: Exception) { s } } }
        val rows = listOf(
            "زمان بازرسی" to timeText(r.time), "کاربر" to r.user, "بارکد ثبت‌شده" to (if (r.barcode.isEmpty()) "ثبت نشده" else r.barcode),
            "بارکد اسکن‌شده" to (if (r.scanned.isEmpty()) "—" else r.scanned), "نتیجه‌ی بارکد" to enumFa(r.barcodeResult),
            "تاریخ انقضای ثبت‌شده" to d(r.registeredDate), "تاریخ خوانده‌شده (OCR)" to d(r.ocrDate),
            "اطمینان OCR" to (if (r.ocrConfidence > 0) toFa("${Math.round(r.ocrConfidence * 100)}") + "٪" else "—"),
            "تاریخ نهایی تاییدشده" to d(r.finalDate), "نتیجه‌ی تاریخ" to enumFa(r.dateResult),
            "وضعیت موجودی" to enumFa(r.inventoryResult), "تعداد قبل" to toFa("${r.qtyBefore}"), "تعداد بعد از بازرسی" to toFa("${r.qtyAfter}"),
            "یادداشت" to (if (r.note.isEmpty()) "—" else r.note), "دلیل رد شدن" to (if (r.skipReason.isEmpty()) "—" else r.skipReason)
        )
        val c = card(p.surfaceContainerLow, 12)
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        for ((i, kv) in rows.withIndex()) {
            if (i > 0) l.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(dp(16), dp(12), dp(16), dp(12))
            row.addView(label(R.style.Text_BodyMedium, kv.first, p.onSurfaceVariant), lpRel(0, WRAP, 0.45f, end = 12))
            val v = label(R.style.Text_BodyMedium, kv.second, p.onSurface)
            v.applyBidi(kv.second)
            row.addView(v, lpRel(0, WRAP, 0.55f))
            l.addView(row)
        }
        c.addView(l)
        box.addView(c, lp(MATCH, WRAP))
        val img = InspectStore.imageFile(this, r.image)
        if (img != null) {
            val iv = ImageView(this)
            iv.setImageBitmap(BitmapFactory.decodeFile(img.absolutePath, BitmapFactory.Options().also { it.inSampleSize = 2 }))
            iv.scaleType = ImageView.ScaleType.FIT_CENTER
            box.addView(label(R.style.Text_TitleSmall, "تصویر تاریخ", p.onSurface), lp(WRAP, WRAP, t = 16, b = 8))
            box.addView(iv, lp(MATCH, dp(240)))
        } else {
            box.addView(label(R.style.Text_BodySmall, "تصویری نگه‌داری نشده است.", p.onSurfaceVariant), lp(WRAP, WRAP, t = 16))
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}

// ---------- آمار بازرسی ----------
class InspectionStatsActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "آمار بازرسی"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val (sv, box) = scrollPage(this)
        setContentView(sv)
        build(box)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun bar(box: LinearLayout, name: String, value: Int, max: Int, text: String, color: Int) {
        val p = pal()
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.minimumHeight = dp(30)
        r.addView(label(R.style.Text_BodySmall, name, p.onSurface), lpRel(0, WRAP, 0.3f, end = 8))
        val track = LinearLayout(this)
        track.orientation = LinearLayout.HORIZONTAL
        track.background = roundBg(p.surfaceContainerHigh, 4)
        val f = if (max <= 0 || value <= 0) 0f else maxOf(value.toFloat() / max, 0.03f)
        val fill = View(this)
        fill.background = roundBg(color, 4)
        track.addView(fill, LinearLayout.LayoutParams(0, MATCH, f))
        track.addView(View(this), LinearLayout.LayoutParams(0, MATCH, 1f - f))
        r.addView(track, lpRel(0, dp(8), 0.5f))
        val v = label(R.style.Text_LabelMedium, text, p.onSurfaceVariant)
        v.gravity = Gravity.END
        r.addView(v, lpRel(0, WRAP, 0.2f, start = 8))
        box.addView(r)
    }

    private fun build(box: LinearLayout) {
        val p = pal()
        val recs = InspectStore.records(this)
        val sessions = InspectStore.allSessions(this)
        val samples = InspectStore.samples(this)
        if (recs.isEmpty() && sessions.isEmpty()) {
            val t = label(R.style.Text_BodyMedium, "هنوز بازرسی‌ای انجام نشده؛ آمار از اولین بازرسی ساخته می‌شود.", p.onSurfaceVariant)
            t.gravity = Gravity.CENTER
            box.addView(t, lp(MATCH, WRAP, t = 48))
            return
        }
        val real = recs.filter { !it.skipped }
        val ok = real.count { it.success }
        val dateD = recs.count { it.overall == Overall.DATE_DIFF.name }
        val barD = recs.count { it.overall == Overall.BARCODE_DIFF.name }
        val invD = recs.count { it.overall == Overall.INVENTORY_DIFF.name }
        val recheck = recs.count { it.overall == Overall.RECHECK.name }
        val skipped = recs.count { it.skipped }
        fun title(t: String) = box.addView(label(R.style.Text_TitleSmall, t, p.onSurface), lp(WRAP, WRAP, t = 20, b = 8))

        title("نتایج")
        val c = card(p.surfaceContainerLow, 12)
        val l = LinearLayout(this)
        l.orientation = LinearLayout.VERTICAL
        val rows = listOf(
            Triple("کل بازرسی‌های ثبت‌شده", recs.size, p.onSurface), Triple("موفق (تأیید کامل)", ok, p.success),
            Triple("ناموفق", real.size - ok, p.error), Triple("مغایرت تاریخ", dateD, p.error), Triple("مغایرت بارکد", barD, p.error),
            Triple("مغایرت موجودی", invD, p.error), Triple("نیازمند بررسی مجدد", recheck, p.warning), Triple("ردشده", skipped, p.onSurfaceVariant)
        )
        for ((i, r) in rows.withIndex()) {
            if (i > 0) l.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.setPadding(dp(16), dp(12), dp(16), dp(12))
            row.addView(label(R.style.Text_BodyMedium, r.first, p.onSurfaceVariant), lp(0, WRAP, 1f))
            row.addView(label(R.style.Text_TitleMedium, toFa("${r.second}"), r.third))
            l.addView(row)
        }
        c.addView(l)
        box.addView(c, lp(MATCH, WRAP))

        title("دقت خواندن تاریخ (OCR)")
        val ev = evaluateOcr(samples, LocalDate.now())
        val acc = ev.accuracyPercent
        box.addView(
            label(
                R.style.Text_BodyMedium,
                if (acc == null) "هنوز نمونه‌ی تاییدشده‌ای نیست؛ دقت بعد از تأیید تاریخ‌ها با عکس محاسبه می‌شود."
                else "دقت: " + toFa("$acc") + "٪ — از " + toFa("${ev.withOcr}") + " نمونه‌ی تاییدشده که OCR تاریخی پیشنهاد داده بود، " + toFa("${ev.ocrCorrect}") + " مورد با تأیید کاربر یکی بود.",
                p.onSurface
            ), lp(MATCH, WRAP)
        )
        box.addView(label(R.style.Text_BodySmall, "کل نمونه‌های ذخیره‌شده: " + toFa("${ev.total}") + "  ·  اصلاح‌شده توسط کاربر: " + toFa("${ev.corrections}") +
            "  ·  این‌ها فقط دیتاست ارزیابی‌اند و مدلی با آن‌ها آموزش داده نشده است.", p.onSurfaceVariant), lp(MATCH, WRAP, t = 6))

        title("پیشرفت روزانه (۱۴ روز آخر)")
        val last = sessions.sortedByDescending { it.dateIso }.take(14).reversed()
        if (last.isEmpty()) box.addView(label(R.style.Text_BodySmall, "—", p.onSurfaceVariant))
        for (s in last) {
            val pr = dayProgress(s, recs)
            bar(box, Jalali.format(LocalDate.parse(s.dateIso)), pr.completed, pr.selected, toFa("${pr.completed}") + "/" + toFa("${pr.selected}"), p.primary)
        }

        title("پیشرفت ماهانه")
        val byMonth = sessions.groupBy { val j = Jalali.g2j(LocalDate.parse(it.dateIso).year, LocalDate.parse(it.dateIso).monthValue, LocalDate.parse(it.dateIso).dayOfMonth); j[0] * 100 + j[1] }
        for (k in byMonth.keys.sortedDescending().take(6)) {
            val ss = byMonth[k]!!
            val sel = ss.sumOf { it.itemIds.size }
            val done = ss.sumOf { dayProgress(it, recs).completed }
            bar(box, toFa("${k / 100}") + "/" + toFa(String.format(Locale.US, "%02d", k % 100)), done, sel, toFa(if (sel == 0) "0" else "${Math.round(100f * done / sel)}") + "٪", p.secondary)
        }
    }
}
