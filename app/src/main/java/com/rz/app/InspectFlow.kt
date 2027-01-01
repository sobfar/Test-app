package com.rz.app

import android.content.Intent
import android.graphics.BitmapFactory
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.card.MaterialCardView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.io.File
import java.time.LocalDate

// صفحه‌ی بازرسی یک کالا: ۱) بارکد  ۲) تاریخ انقضا  ۳) وضعیت موجودی  ← نتیجه
// هر تغییر در پیش‌نویس ذخیره می‌شود؛ پس با بسته شدن برنامه، بازرسی نیمه‌کاره از همان‌جا ادامه می‌یابد.
class InspectionActivity : AppCompatActivity() {

    private lateinit var dateIso: String
    private lateinit var itemId: String
    private lateinit var d: Draft
    private lateinit var box: LinearLayout
    private var snap: Item? = null      // وضعیت کالا هنگام شروع بازرسی (مبنای مقایسه و سابقه)
    private var cur: Item? = null       // وضعیت فعلی (بعد از اصلاح ممکن است عوض یا حذف شود)
    private var analysis: DateAnalysis? = null

    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val code = r.data?.getStringExtra("code")
        if (r.resultCode == RESULT_OK && code != null) onScanned(code)
    }
    private val dateLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        if (r.resultCode == RESULT_OK) onPhoto(r.data?.getStringExtra("variants") ?: "", r.data?.getStringExtra("image") ?: "")
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "بازرسی کالا"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        dateIso = intent.getStringExtra("date") ?: InspectStore.todayIso()
        itemId = intent.getStringExtra("item") ?: ""
        cur = Store.load(this).firstOrNull { it.id == itemId }
        snap = cur
        d = InspectStore.loadDraft(this, dateIso, itemId) ?: Draft(dateIso, itemId)
        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(16), dp(8), dp(16), dp(32))
        val sv = ScrollView(this)
        sv.layoutDirection = View.LAYOUT_DIRECTION_RTL
        sv.addView(box)
        setContentView(sv)
        reanalyze()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()   // پیش‌نویس حفظ می‌شود
        return true
    }

    private fun persist() = InspectStore.saveDraft(this, d)

    private fun bRes() = try { BarcodeResult.valueOf(d.barcode) } catch (e: Exception) { BarcodeResult.PENDING }
    private fun dRes() = try { DateRes.valueOf(d.date) } catch (e: Exception) { DateRes.PENDING }
    private fun iRes() = try { InvChoice.valueOf(d.inv) } catch (e: Exception) { InvChoice.PENDING }

    private fun reanalyze() {
        val s = snap ?: return
        if (d.variants.isEmpty()) { analysis = null; return }
        val others = Store.load(this).filter { it.barcode.isNotEmpty() && it.barcode == s.barcode && it.id != s.id }.map { it.date }
        analysis = InspectDate.analyze(DateReader.decode(d.variants), s.date, LocalDate.now(), others)
    }

    // ---------- اجزای رابط ----------

    private fun kv(k: String, v: String, ltr: Boolean = false): LinearLayout {
        val p = pal()
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.addView(label(R.style.Text_BodyMedium, k, p.onSurfaceVariant), lp(0, WRAP, 1f))
        val tv = label(R.style.Text_BodyLarge, v, p.onSurface)
        if (ltr) tv.textDirection = View.TEXT_DIRECTION_LTR
        r.addView(tv)
        return r
    }

    private fun stepCard(num: Int, title: String, state: String, stateColor: Int, done: Boolean, content: LinearLayout.() -> Unit): MaterialCardView {
        val p = pal()
        val c = card(p.surfaceContainerLow, 12)
        val col = LinearLayout(this)
        col.orientation = LinearLayout.VERTICAL
        col.setPadding(dp(16), dp(14), dp(16), dp(16))
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        val circle = TextView(this)
        circle.setTextAppearance(R.style.Text_LabelLarge)
        circle.gravity = Gravity.CENTER
        circle.text = if (done) "✓" else toFa("$num")
        circle.setTextColor(if (done) p.onPrimary else p.onSurface)
        circle.background = roundBg(if (done) p.primary else p.surfaceContainerHigh, 14)
        head.addView(circle, lpRel(dp(28), dp(28), end = 12))
        head.addView(label(R.style.Text_TitleMedium, title, p.onSurface), lp(0, WRAP, 1f))
        head.addView(label(R.style.Text_LabelMedium, state, stateColor))
        col.addView(head)
        col.content()
        c.addView(col)
        return c
    }

    private fun stateColor(good: Boolean?): Int {
        val p = pal()
        return when (good) { true -> p.success; false -> p.error; null -> p.onSurfaceVariant }
    }

    private fun render() {
        val p = pal()
        box.removeAllViews()
        val s = snap
        if (s == null) {
            box.addView(label(R.style.Text_TitleMedium, "این کالا دیگر در انبار نیست", p.onSurface), lp(MATCH, WRAP, t = 24))
            box.addView(label(R.style.Text_BodyMedium, "ممکن است در این فاصله حذف شده باشد. بازرسی آن را با ذکر دلیل رد کن.", p.onSurfaceVariant), lp(MATCH, WRAP, t = 6, b = 16))
            val b = filledButton("ثبت رد شدن بازرسی")
            b.setOnClickListener { askSkip(missing = true) }
            box.addView(b, lp(MATCH, dp(52)))
            return
        }
        // ----- سربرگ کالا -----
        val sess = InspectStore.session(this, dateIso)
        val pos = sess?.itemIds?.indexOf(itemId) ?: -1
        val hc = card(p.surfaceContainerLow, 12)
        val hb = LinearLayout(this)
        hb.orientation = LinearLayout.VERTICAL
        hb.setPadding(dp(16), dp(14), dp(16), dp(14))
        if (pos >= 0) hb.addView(label(R.style.Text_LabelMedium, "کالای " + toFa("${pos + 1}") + " از " + toFa("${sess!!.itemIds.size}"), p.onSurfaceVariant))
        val nameTv = label(R.style.Text_HeadlineSmall, s.name, p.onSurface)
        nameTv.applyBidi(s.name)
        hb.addView(nameTv, lp(MATCH, WRAP, t = 2, b = 10))
        hb.addView(kv("بارکد ثبت‌شده", if (s.barcode.isEmpty()) "ثبت نشده" else s.barcode, true))
        hb.addView(kv("تعداد ثبت‌شده", toFa("${s.qty}")), lp(MATCH, WRAP, t = 6))
        hb.addView(kv("تاریخ انقضای ثبت‌شده", Jalali.format(LocalDate.parse(s.date))), lp(MATCH, WRAP, t = 6))
        hc.addView(hb)
        box.addView(hc, lp(MATCH, WRAP, t = 4, b = 12))

        stepA(s)
        stepB(s)
        stepC(s)
        result(s)
    }

    // ---------- گام ۱: بارکد ----------
    private fun stepA(s: Item) {
        val p = pal()
        val r = bRes()
        val good = when (r) { BarcodeResult.MATCH, BarcodeResult.NA -> true; BarcodeResult.PENDING -> null; else -> false }
        val card = stepCard(1, "تأیید بارکد", r.fa, stateColor(good), r == BarcodeResult.MATCH || r == BarcodeResult.NA) {
            addView(kv("بارکد مورد انتظار", if (s.barcode.isEmpty()) "ثبت نشده" else s.barcode, true), lp(MATCH, WRAP, t = 12))
            addView(kv("بارکد اسکن‌شده", if (d.scanned.isEmpty()) "—" else d.scanned, true), lp(MATCH, WRAP, t = 6))
            val other = Store.load(this@InspectionActivity).firstOrNull { it.barcode.isNotEmpty() && it.barcode == d.scanned && it.id != s.id }
            val msg = when (r) {
                BarcodeResult.MISMATCH -> "این بارکد مربوط به کالای دیگری است" + (if (other != null) ": «" + other.name + "»" else "") + ". شاید کالای اشتباه برداشته شده."
                BarcodeResult.NOT_FOUND -> "این بارکد در هیچ کالای انبار ثبت نشده است."
                BarcodeResult.UNREADABLE -> "بارکد روی بسته خوانا نبود (به انتخاب تو ثبت شد)."
                BarcodeResult.NA -> "برای این کالا بارکدی ثبت نشده؛ این مرحله بدون مقایسه عبور می‌کند."
                else -> null
            }
            if (msg != null) addView(label(R.style.Text_BodySmall, msg, stateColor(good)), lp(MATCH, WRAP, t = 8))
            val scan = filledButton(if (r == BarcodeResult.PENDING) "اسکن بارکد" else "اسکن دوباره", R.drawable.ic_camera)
            scan.setOnClickListener { scanLauncher.launch(Intent(this@InspectionActivity, ScanActivity::class.java)) }
            addView(scan, lp(MATCH, dp(64), t = 12))
            val row = LinearLayout(this@InspectionActivity)
            row.orientation = LinearLayout.HORIZONTAL
            if (s.barcode.isNotEmpty() && r != BarcodeResult.UNREADABLE) {
                val un = textButton("بارکد خوانا نیست", 0, pal().onSurfaceVariant)
                un.setOnClickListener {
                    MaterialAlertDialogBuilder(this@InspectionActivity).setTitle("بارکد خوانا نیست؟")
                        .setMessage("این مرحله «ناموفق» ثبت می‌شود و بازرسی نیاز به بررسی مجدد خواهد داشت.")
                        .setPositiveButton("ثبت کن") { _, _ -> d.barcode = BarcodeResult.UNREADABLE.name; persist(); render() }
                        .setNegativeButton("لغو", null).show()
                }
                row.addView(un)
            }
            if (s.barcode.isEmpty() && d.scanned.isNotEmpty() && Store.load(this@InspectionActivity).none { it.barcode == d.scanned }) {
                val reg = textButton("ثبت این بارکد برای کالا", 0, pal().primary)
                reg.setOnClickListener { applyChanges(listOf(Change("بارکد کالا: " + d.scanned) { it.copy(barcode = d.scanned) })) }
                row.addView(reg)
            }
            if (row.childCount > 0) addView(row, lp(MATCH, WRAP, t = 4))
        }
        box.addView(card, lp(MATCH, WRAP, b = 12))
    }

    private fun onScanned(code: String) {
        val s = snap ?: return
        d.scanned = code
        d.barcode = barcodeResultOf(s.barcode, code, Store.load(this).filter { it.id != s.id }.map { it.barcode }.toSet()).name
        persist()
        render()
    }

    // ---------- گام ۲: تاریخ انقضا ----------
    private fun stepB(s: Item) {
        val p = pal()
        val enabled = bRes() != BarcodeResult.PENDING
        val r = dRes()
        val confirmed = d.finalDate.isNotEmpty()
        val good = if (confirmed) (d.finalDate == s.date) else when (r) { DateRes.MATCH -> true; DateRes.PENDING -> null; else -> false }
        val stateTxt = if (confirmed) (if (d.finalDate == s.date) "تأیید شد" else "مغایرت تاییدشده") else r.fa
        val card = stepCard(2, "تأیید تاریخ انقضا", stateTxt, stateColor(good), confirmed && d.finalDate == s.date) {
            if (!enabled) {
                addView(label(R.style.Text_BodySmall, "اول بارکد را بررسی کن.", pal().onSurfaceVariant), lp(MATCH, WRAP, t = 10))
                return@stepCard
            }
            val an = analysis
            if (d.variants.isNotEmpty() && an != null) {
                // تصویر و خوانده‌ی OCR
                val img = if (d.image.isNotEmpty() && File(d.image).exists()) BitmapFactory.decodeFile(d.image, BitmapFactory.Options().also { it.inSampleSize = 4 }) else null
                if (img != null) {
                    val iv = ImageView(this@InspectionActivity)
                    iv.setImageBitmap(img)
                    iv.scaleType = ImageView.ScaleType.CENTER_CROP
                    iv.background = roundBg(pal().surfaceContainerHigh, 8)
                    iv.clipToOutline = true
                    addView(iv, lp(MATCH, dp(150), t = 12))
                }
                addView(kv("تاریخ ثبت‌شده در Rz", Jalali.format(LocalDate.parse(s.date))), lp(MATCH, WRAP, t = 12))
                val best = an.best
                val ocrTxt = when {
                    best != null && best.iso != null -> Jalali.format(LocalDate.parse(best.iso!!)) + (if (best.kind == DateLabel.EXP) "" else " (نوع نامشخص)")
                    an.candidates.any { it.incomplete } -> an.candidates.first { it.incomplete }.raw + " (ناقص)"
                    else -> "خوانده نشد"
                }
                addView(kv("تاریخ خوانده‌شده (OCR)", ocrTxt), lp(MATCH, WRAP, t = 6))
                val raw = an.candidates.firstOrNull()?.raw
                if (raw != null) addView(kv("متن چاپی خوانده‌شده", raw, true), lp(MATCH, WRAP, t = 6))
                addView(kv("اطمینان خواندن", toFa("${Math.round(an.confidence * 100)}") + "٪"), lp(MATCH, WRAP, t = 6))
                addView(label(R.style.Text_BodySmall, an.message, stateColor(good)), lp(MATCH, WRAP, t = 8))
                if (an.suggestion != null) addView(label(R.style.Text_BodySmall, an.suggestion, pal().onSurfaceVariant), lp(MATCH, WRAP, t = 4))
                // کاندیداهای کامل برای انتخاب
                val comps = an.candidates.filter { !it.incomplete && it.kind != DateLabel.MFG }
                if (comps.size > 1) {
                    addView(label(R.style.Text_LabelLarge, "تاریخ‌های ممکن (برای انتخاب بزن)", pal().onSurfaceVariant), lp(WRAP, WRAP, t = 12, b = 4))
                    for (cnd in comps.take(4)) {
                        val ch = outlinedButton(Jalali.format(LocalDate.parse(cnd.iso!!)))
                        ch.setOnClickListener { confirmFinal(cnd.iso, "تاریخ انتخاب‌شده از بین تاریخ‌های خوانده‌شده") }
                        addView(ch, lp(MATCH, dp(44), t = 4))
                    }
                }
            } else if (confirmed) {
                addView(kv("تاریخ ثبت‌شده در Rz", Jalali.format(LocalDate.parse(s.date))), lp(MATCH, WRAP, t = 12))
            } else {
                addView(label(R.style.Text_BodySmall, "تاریخ چاپ‌شده روی بسته را از نزدیک عکس بگیر. می‌توانی عکسی از گالری هم انتخاب کنی.", pal().onSurfaceVariant), lp(MATCH, WRAP, t = 10))
            }
            if (confirmed) {
                addView(kv("تاریخ نهایی تاییدشده", Jalali.format(LocalDate.parse(d.finalDate))), lp(MATCH, WRAP, t = 10))
            }
            val shoot = filledButton(if (d.variants.isEmpty()) "عکس‌برداری از تاریخ" else "عکس دوباره", R.drawable.ic_camera)
            shoot.setOnClickListener { dateLauncher.launch(Intent(this@InspectionActivity, InspectDateActivity::class.java)) }
            addView(shoot, lp(MATCH, dp(64), t = 12))
            // تایید صریح کاربر (هیچ تاریخی خودکار جایگزین نمی‌شود)
            val an2 = analysis
            val bestIso: String? = an2?.best?.iso
            if (an2 != null && bestIso != null && bestIso != s.date && an2.status != DateStatus.UNREADABLE && an2.confidence >= 0.55) {
                val use = tonalButton("تاریخ خوانده‌شده درست است")
                use.setOnClickListener { confirmFinal(bestIso, "تاریخ خوانده‌شده با OCR") }
                addView(use, lp(MATCH, dp(48), t = 8))
            }
            val same = outlinedButton("تاریخ روی بسته همان تاریخ ثبت‌شده است")
            same.setOnClickListener { confirmFinal(s.date, "تاریخ ثبت‌شده با بسته یکی است") }
            addView(same, lp(MATCH, dp(48), t = 8))
            val manual = textButton("وارد کردن دستی تاریخ", 0, pal().primary)
            manual.setOnClickListener {
                pickJalaliDate(LocalDate.parse(if (d.finalDate.isNotEmpty()) d.finalDate else s.date)) { picked -> confirmFinal(picked.toString(), "تاریخ واردشده‌ی دستی") }
            }
            addView(manual, lp(MATCH, dp(44), t = 4))
        }
        box.addView(card, lp(MATCH, WRAP, b = 12))
    }

    // پس از دریافت عکس: تحلیل و ذخیره (تاریخ ثبت‌شده هیچ‌گاه خودکار عوض نمی‌شود)
    private fun onPhoto(variants: String, image: String) {
        if (d.image.isNotEmpty() && d.image != image) File(d.image).delete()
        d.variants = variants
        d.image = image
        d.finalDate = ""
        reanalyze()
        val an = analysis
        d.date = (if (an != null) dateResOf(an.status) else DateRes.UNREADABLE).name
        d.ocrIso = an?.best?.iso ?: ""
        d.ocrConf = an?.confidence ?: 0.0
        d.ocrRaw = an?.candidates?.firstOrNull()?.raw ?: ""
        persist()
        render()
    }

    private fun confirmFinal(iso: String?, how: String) {
        val s = snap ?: return
        if (iso == null) return
        val differs = iso != s.date
        MaterialAlertDialogBuilder(this)
            .setTitle("تأیید تاریخ")
            .setMessage(
                (if (differs) "تاریخ نهایی «" + Jalali.format(LocalDate.parse(iso)) + "» ثبت می‌شود و با تاریخ ثبت‌شده («" + Jalali.format(LocalDate.parse(s.date)) + "») مغایرت دارد.\n"
                else "تاریخ نهایی با تاریخ ثبت‌شده برابر است.\n") + "(" + how + ")\nتاریخ خود کالا فقط با «اصلاح اطلاعات کالا» تغییر می‌کند."
            )
            .setPositiveButton("تأیید") { _, _ ->
                d.finalDate = iso
                if (dRes() == DateRes.PENDING) d.date = DateRes.MANUAL.name
                persist()
                render()
            }
            .setNegativeButton("لغو", null).show()
    }

    // ---------- گام ۳: وضعیت موجودی ----------
    private fun stepC(s: Item) {
        val p = pal()
        val enabled = dRes() != DateRes.PENDING || d.finalDate.isNotEmpty()
        val r = iRes()
        val good = when (r) { InvChoice.PRESENT -> true; InvChoice.PENDING -> null; else -> false }
        val card = stepCard(3, "وضعیت واقعی موجودی", r.fa, stateColor(good), r == InvChoice.PRESENT) {
            if (!enabled) {
                addView(label(R.style.Text_BodySmall, "اول تاریخ را بررسی کن.", pal().onSurfaceVariant), lp(MATCH, WRAP, t = 10))
                return@stepCard
            }
            for (opt in listOf(InvChoice.PRESENT, InvChoice.SOLD, InvChoice.REMOVED, InvChoice.NOT_ON_SHELF, InvChoice.QTY_DIFF)) {
                val sel = (r == opt)
                val b = if (sel) filledButton(opt.fa, R.drawable.ic_check) else outlinedButton(opt.fa)
                b.setOnClickListener {
                    d.inv = opt.name
                    if (opt == InvChoice.QTY_DIFF && d.qtyNew < 0) d.qtyNew = s.qty
                    persist()
                    render()
                }
                addView(b, lp(MATCH, dp(48), t = 8))
            }
            if (r == InvChoice.SOLD) {
                addView(label(R.style.Text_BodySmall, "سیستم فروش به برنامه وصل نیست؛ «فروخته شده» فقط به‌عنوان تأیید دستی تو ثبت می‌شود و خودکار فرض نشده است.", pal().onSurfaceVariant), lp(MATCH, WRAP, t = 8))
            }
            if (r == InvChoice.QTY_DIFF) {
                val row = LinearLayout(this@InspectionActivity)
                row.orientation = LinearLayout.HORIZONTAL
                row.gravity = Gravity.CENTER_VERTICAL
                row.addView(label(R.style.Text_BodyMedium, "تعداد واقعی روی قفسه", pal().onSurface), lp(0, WRAP, 1f))
                val num = label(R.style.Text_TitleMedium, toFa("${d.qtyNew}"), pal().onSurface)
                num.gravity = Gravity.CENTER
                val minus = iconButton(R.drawable.ic_remove, pal().secondaryContainer, pal().onSecondaryContainer, 40, "کم")
                val plus = iconButton(R.drawable.ic_add, pal().secondaryContainer, pal().onSecondaryContainer, 40, "زیاد")
                minus.setOnClickListener { if (d.qtyNew > 0) { d.qtyNew--; persist(); num.text = toFa("${d.qtyNew}") } }
                plus.setOnClickListener { d.qtyNew++; persist(); num.text = toFa("${d.qtyNew}") }
                row.addView(minus)
                row.addView(num, lp(dp(48), WRAP))
                row.addView(plus)
                addView(row, lp(MATCH, WRAP, t = 12))
                addView(label(R.style.Text_BodySmall, "تعداد ثبت‌شده در انبار: " + toFa("${s.qty}") + ". اصلاح تعداد فقط با تأیید صریح در پایان انجام می‌شود.", pal().onSurfaceVariant), lp(MATCH, WRAP, t = 6))
            }
        }
        box.addView(card, lp(MATCH, WRAP, b = 12))
    }

    // ---------- نتیجه ----------
    private fun overall(s: Item): Overall =
        evaluateOverall(bRes(), dRes(), d.finalDate.ifEmpty { null }, s.date, iRes())

    private fun result(s: Item) {
        val p = pal()
        val ov = overall(s)
        val complete = bRes() != BarcodeResult.PENDING && (dRes() != DateRes.PENDING || d.finalDate.isNotEmpty()) && iRes() != InvChoice.PENDING
        val rc = card(p.surfaceContainerLow, 12)
        val rb = LinearLayout(this)
        rb.orientation = LinearLayout.VERTICAL
        rb.setPadding(dp(16), dp(14), dp(16), dp(16))
        rb.addView(label(R.style.Text_LabelLarge, "نتیجه‌ی بازرسی", p.onSurfaceVariant))
        val col = if (!complete) p.onSurfaceVariant else if (ov == Overall.FULL_OK) p.success else if (ov == Overall.RECHECK) p.warning else p.error
        rb.addView(label(R.style.Text_HeadlineSmall, if (complete) ov.fa else "ناتمام", col), lp(MATCH, WRAP, t = 4))
        if (!complete) rb.addView(label(R.style.Text_BodySmall, "هر سه مرحله باید انجام شود؛ بازرسی ناتمام هرگز «موفق» ثبت نمی‌شود.", p.onSurfaceVariant), lp(MATCH, WRAP, t = 4))
        if (d.note.isNotEmpty()) rb.addView(label(R.style.Text_BodySmall, "یادداشت: " + d.note, p.onSurface), lp(MATCH, WRAP, t = 8))

        val confirm = filledButton("تأیید و ثبت نتیجه", R.drawable.ic_check)
        confirm.isEnabled = complete
        confirm.setOnClickListener { save(s, ov) }
        rb.addView(confirm, lp(MATCH, dp(56), t = 14))
        val fix = outlinedButton("اصلاح اطلاعات کالا")
        fix.setOnClickListener { askFix(s) }
        rb.addView(fix, lp(MATCH, dp(48), t = 8))
        val note = textButton(if (d.note.isEmpty()) "افزودن یادداشت" else "ویرایش یادداشت", 0, p.primary)
        note.setOnClickListener { askNote() }
        rb.addView(note, lp(MATCH, dp(44), t = 4))
        val skip = textButton("رد کردن این بازرسی (با ذکر دلیل)", 0, p.error)
        skip.setOnClickListener { askSkip(false) }
        rb.addView(skip, lp(MATCH, dp(44)))
        rc.addView(rb)
        box.addView(rc, lp(MATCH, WRAP))
    }

    private fun askNote() {
        val f = textField("یادداشت")
        f.et.setText(d.note)
        f.et.bidiInput()
        val w = LinearLayout(this)
        w.setPadding(dp(24), dp(8), dp(24), 0)
        w.addView(f.til, lp(MATCH, WRAP))
        MaterialAlertDialogBuilder(this).setTitle("یادداشت بازرسی").setView(w)
            .setPositiveButton("ذخیره") { _, _ -> d.note = f.et.text.toString().trim(); persist(); render() }
            .setNegativeButton("لغو", null).show()
    }

    private fun askSkip(missing: Boolean) {
        val f = textField("دلیل رد کردن (الزامی)")
        f.et.bidiInput()
        val w = LinearLayout(this)
        w.setPadding(dp(24), dp(8), dp(24), 0)
        w.addView(f.til, lp(MATCH, WRAP))
        val dlg = MaterialAlertDialogBuilder(this).setTitle("رد کردن بازرسی").setView(w)
            .setPositiveButton("ثبت", null).setNegativeButton("لغو", null).create()
        dlg.show()
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val reason = f.et.text.toString().trim()
            if (reason.isEmpty()) {
                f.til.error = "دلیل را بنویس"
            } else {
                dlg.dismiss()
                saveSkip(reason, missing)
            }
        }
    }

    // ---------- اصلاح اطلاعات کالا (فقط با انتخاب و تأیید صریح) ----------
    private class Change(val label: String, val apply: (Item) -> Item)

    private fun askFix(s: Item) {
        val list = ArrayList<Change>()
        if (d.finalDate.isNotEmpty() && d.finalDate != (cur?.date ?: s.date)) {
            list.add(Change("تاریخ انقضا: " + Jalali.format(LocalDate.parse(cur?.date ?: s.date)) + " ← " + Jalali.format(LocalDate.parse(d.finalDate))) { it.copy(date = d.finalDate) })
        }
        if (iRes() == InvChoice.QTY_DIFF && d.qtyNew >= 0 && d.qtyNew != (cur?.qty ?: s.qty)) {
            list.add(Change("تعداد: " + toFa("${cur?.qty ?: s.qty}") + " ← " + toFa("${d.qtyNew}")) { it.copy(qty = d.qtyNew) })
        }
        if ((cur?.barcode ?: s.barcode).isEmpty() && d.scanned.isNotEmpty()) {
            list.add(Change("ثبت بارکد: " + d.scanned) { it.copy(barcode = d.scanned) })
        }
        if (iRes() in listOf(InvChoice.SOLD, InvChoice.REMOVED, InvChoice.NOT_ON_SHELF)) {
            list.add(Change("حذف این ردیف از انبار (تعداد صفر)") { it.copy(qty = 0) })
        }
        if (list.isEmpty()) {
            Toast.makeText(this, "تغییری برای اصلاح پیشنهاد نمی‌شود", Toast.LENGTH_SHORT).show()
            return
        }
        val checked = BooleanArray(list.size)
        MaterialAlertDialogBuilder(this)
            .setTitle("کدام اصلاحات روی کالا اعمال شود؟")
            .setMultiChoiceItems(list.map { it.label }.toTypedArray(), checked) { _, i, v -> checked[i] = v }
            .setPositiveButton("اعمال") { _, _ -> applyChanges(list.filterIndexed { i, _ -> checked[i] }) }
            .setNegativeButton("لغو", null).show()
    }

    private fun applyChanges(changes: List<Change>) {
        if (changes.isEmpty()) return
        val all = Store.load(this).toMutableList()
        val i = all.indexOfFirst { it.id == itemId }
        if (i < 0) return
        var it0 = all[i]
        for (c in changes) it0 = c.apply(it0)
        if (it0.qty <= 0) all.removeAt(i) else all[i] = it0
        Store.save(this, all)    // همین مسیر معمول ذخیره: همگام‌سازی و سابقه‌ی فعالیت هم کار می‌کنند
        cur = Store.load(this).firstOrNull { it.id == itemId }
        Toast.makeText(this, "اطلاعات کالا اصلاح شد", Toast.LENGTH_SHORT).show()
        render()
    }

    // ---------- ثبت ----------
    private fun save(s: Item, ov: Overall) {
        val ref = InspectStore.finalizeImage(this, d.image)
        val sampleLines = DateReader.decode(d.variants).flatten().map { it.trim() }.filter { it.isNotEmpty() }.distinct().take(40)
        val rec = InspRecord(
            InspectStore.newId(), System.currentTimeMillis(), dateIso, itemId, s.name, s.barcode, s.date, d.ocrIso,
            d.finalDate, bRes().name, dRes().name, iRes().name, ov.name, InspectStore.user(this), d.note, ref, "", d.scanned,
            s.qty, cur?.qty ?: 0, d.ocrConf
        )
        InspectStore.addRecord(this, rec)
        if (d.variants.isNotEmpty() && d.finalDate.isNotEmpty()) {
            val fmt = analysis?.best?.let { (if (it.jalali == true) "jalali" else if (it.jalali == false) "gregorian" else "unknown") + "-" + it.kind.name.lowercase() } ?: "manual"
            InspectStore.addSample(this, OcrSample(InspectStore.newId(), rec.time, rec.user, sampleLines, d.ocrIso, d.finalDate, fmt, d.ocrConf, ref))
        }
        InspectStore.clearDraft(this)
        Toast.makeText(this, "نتیجه‌ی بازرسی ثبت شد: " + ov.fa, Toast.LENGTH_LONG).show()
        finish()
    }

    private fun saveSkip(reason: String, missing: Boolean) {
        val s = snap
        val ref = InspectStore.finalizeImage(this, d.image)
        val rec = InspRecord(
            InspectStore.newId(), System.currentTimeMillis(), dateIso, itemId, s?.name ?: "(حذف‌شده)", s?.barcode ?: "", s?.date ?: "",
            d.ocrIso, d.finalDate, bRes().name, dRes().name, iRes().name, Overall.SKIPPED.name, InspectStore.user(this), d.note, ref,
            reason, d.scanned, s?.qty ?: 0, cur?.qty ?: 0, d.ocrConf
        )
        InspectStore.addRecord(this, rec)
        InspectStore.clearDraft(this)
        Toast.makeText(this, "بازرسی رد شد و دلیلش ثبت شد", Toast.LENGTH_LONG).show()
        finish()
    }
}
