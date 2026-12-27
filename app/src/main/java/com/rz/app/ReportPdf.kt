package com.rz.app

import kotlin.math.roundToInt

// طرح‌بندی گزارش PDF (کد خالص). خروجی: برای هر صفحه فهرستی از دستورهای ترسیم.
// ترسیم واقعی روی اندروید (ReportPdfRender.kt) و برای آزمایش روی JVM انجام می‌شود، پس صفحه‌بندی قابل بررسی است.

sealed class Op
class OText(val x: Float, val y: Float, val text: String, val size: Float, val bold: Boolean, val color: Int, val align: Int) : Op()   // align: 0 راست، 1 چپ، 2 وسط
class ORect(val x: Float, val y: Float, val w: Float, val h: Float, val fill: Int, val radius: Float = 0f) : Op()
class OLine(val x1: Float, val y1: Float, val x2: Float, val y2: Float, val color: Int, val width: Float) : Op()
class OArc(val cx: Float, val cy: Float, val r: Float, val start: Float, val sweep: Float, val color: Int) : Op()
class OCircle(val cx: Float, val cy: Float, val r: Float, val color: Int) : Op()

interface TextMeasure {
    fun width(text: String, size: Float, bold: Boolean): Float
}

object PdfStyle {
    const val W = 595f
    const val H = 842f
    const val M = 30f
    val TEXT = 0xFF202936.toInt()
    val MUTED = 0xFF697586.toInt()
    val BRAND = 0xFF1769AA.toInt()
    val BORDER = 0xFFE3E7EC.toInt()
    val HEADBG = 0xFFE3EEF8.toInt()
    val STRIPE = 0xFFF6F7F9.toInt()
    val TILE = 0xFFF0F2F5.toInt()
    val WHITE = 0xFFFFFFFF.toInt()
    val OK = 0xFF21865B.toInt()
    val WARN = 0xFFB7791F.toInt()
    val WARN_FILL = 0xFFD99527.toInt()
    val BAD = 0xFFD94B50.toInt()
}

class Col(val title: String, val w: Float, val align: Int)
class Cell(val text: String, val color: Int = PdfStyle.TEXT, val bold: Boolean = false)

fun statusColor(s: Int): Int = when (s) {
    ST_EXPIRED -> PdfStyle.BAD
    ST_NEAR -> PdfStyle.WARN
    else -> PdfStyle.OK
}

class ReportLayout(private val d: ReportData, private val m: TextMeasure) {
    val pages = ArrayList<ArrayList<Op>>()
    private var ops = ArrayList<Op>()
    private var y = 0f
    private val W = PdfStyle.W
    private val H = PdfStyle.H
    private val M = PdfStyle.M
    private val CW = W - 2 * M
    private val top = 76f
    private val bottom = H - 48f

    // ---------- ابزارهای ترسیم ----------
    private fun text(x: Float, yy: Float, t: String, size: Float = 9.5f, bold: Boolean = false, color: Int = PdfStyle.TEXT, align: Int = 0) {
        ops.add(OText(x, yy, t, size, bold, color, align))
    }

    private fun rect(x: Float, yy: Float, w: Float, h: Float, fill: Int, r: Float = 0f) {
        ops.add(ORect(x, yy, w, h, fill, r))
    }

    private fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: Int = PdfStyle.BORDER, w: Float = 0.6f) {
        ops.add(OLine(x1, y1, x2, y2, color, w))
    }

    private fun newPage(header: Boolean = true) {
        ops = ArrayList()
        pages.add(ops)
        if (header) {
            text(W - M, 46f, "گزارش موجودی انبار", 10.5f, true, PdfStyle.BRAND)
            text(M, 46f, "تاریخ گزارش: " + Jalali.format(d.today), 9f, false, PdfStyle.MUTED, 1)
            line(M, 56f, W - M, 56f)
        }
        y = top
    }

    private fun pct(n: Int): String = toFa("${(d.pct(n) * 100).roundToInt()}") + "٪"

    private fun wrap(t: String, w: Float, size: Float, bold: Boolean, maxLines: Int): List<String> {
        if (t.isEmpty()) return listOf("")
        if (m.width(t, size, bold) <= w) return listOf(t)
        val words = t.split(' ').filter { it.isNotEmpty() }
        val lines = ArrayList<String>()
        var cur = ""
        for (word in words) {
            val cand = if (cur.isEmpty()) word else cur + " " + word
            if (m.width(cand, size, bold) <= w) {
                cur = cand
            } else {
                if (cur.isNotEmpty()) {
                    lines.add(cur)
                    cur = ""
                }
                var rest = word
                while (m.width(rest, size, bold) > w && rest.length > 1) {
                    var k = rest.length - 1
                    while (k > 1 && m.width(rest.substring(0, k), size, bold) > w) k--
                    lines.add(rest.substring(0, k))
                    rest = rest.substring(k)
                }
                cur = rest
            }
        }
        if (cur.isNotEmpty()) lines.add(cur)
        if (lines.size > maxLines) {
            val keep = ArrayList(lines.subList(0, maxLines))
            var last = keep[maxLines - 1]
            while (last.length > 1 && m.width(last + "…", size, bold) > w) last = last.dropLast(1)
            keep[maxLines - 1] = last + "…"
            return keep
        }
        return lines
    }

    private fun sectionTitle(t: String, size: Float = 13f) {
        if (y + 40f > bottom) newPage()
        text(W - M, y + size, t, size, true, PdfStyle.TEXT)
        y += size + 8f
    }

    // جدول با سرستون تکرارشونده در هر صفحه
    private fun table(cols: List<Col>, rows: List<List<Cell>>, size: Float = 9f, maxLines: Int = 2) {
        fun drawHeader() {
            rect(M, y, CW, 22f, PdfStyle.HEADBG)
            var x = W - M
            for (c in cols) {
                cellText(x, c.w, y + 15f, c.title, 9f, true, PdfStyle.TEXT, c.align)
                x -= c.w
            }
            y += 22f
        }
        if (y + 22f + 26f > bottom) newPage()
        drawHeader()
        val lh = size + 3.5f
        for ((i, row) in rows.withIndex()) {
            val wrapped = row.mapIndexed { ci, cell -> wrap(cell.text, cols[ci].w - 12f, size, cell.bold, maxLines) }
            val lines = wrapped.maxOf { it.size }.coerceAtLeast(1)
            val rh = 10f + lines * lh
            if (y + rh > bottom) {
                newPage()
                drawHeader()
            }
            if (i % 2 == 1) rect(M, y, CW, rh, PdfStyle.STRIPE)
            var x = W - M
            for ((ci, cell) in row.withIndex()) {
                var ly = y + 5f + size
                for (ln in wrapped[ci]) {
                    cellText(x, cols[ci].w, ly, ln, size, cell.bold, cell.color, cols[ci].align)
                    ly += lh
                }
                x -= cols[ci].w
            }
            line(M, y + rh, W - M, y + rh)
            y += rh
        }
        y += 12f
    }

    private fun cellText(xr: Float, w: Float, base: Float, t: String, size: Float, bold: Boolean, color: Int, align: Int) {
        when (align) {
            0 -> text(xr - 6f, base, t, size, bold, color, 0)
            1 -> text(xr - w + 6f, base, t, size, bold, color, 1)
            else -> text(xr - w / 2f, base, t, size, bold, color, 2)
        }
    }

    // ---------- صفحه‌ی ۱: خلاصه‌ی مدیریتی ----------
    private fun summaryPage() {
        newPage(false)
        // نشان و عنوان
        rect(W - M - 46f, 36f, 46f, 46f, PdfStyle.BRAND, 10f)
        text(W - M - 23f, 68f, "Rz", 21f, true, PdfStyle.WHITE, 2)
        text(W - M - 58f, 58f, "گزارش موجودی انبار", 21f, true, PdfStyle.TEXT)
        text(W - M - 58f, 76f, "مدیریت انبار و تاریخ انقضا", 10f, false, PdfStyle.MUTED)
        line(M, 96f, W - M, 96f)
        text(W - M, 116f, "تاریخ تهیه‌ی گزارش: " + Jalali.format(d.today), 10f, false, PdfStyle.TEXT)
        text(W - M, 133f, "تهیه‌شده توسط: " + d.user, 10f, false, PdfStyle.MUTED)
        text(M, 116f, "آستانه‌ی نزدیک به انقضا: " + toFa("${d.warn}") + " روز", 10f, false, PdfStyle.MUTED, 1)
        y = 152f

        // چهار کاشی شاخص
        val gap = 10f
        val tw = (CW - 3 * gap) / 4f
        val tiles = listOf(
            Triple("کل کالاها", d.total, PdfStyle.TEXT),
            Triple("کالاهای سالم", d.ok, PdfStyle.OK),
            Triple("نزدیک به انقضا", d.near, PdfStyle.WARN),
            Triple("منقضی‌شده", d.expired, PdfStyle.BAD)
        )
        for ((i, t) in tiles.withIndex()) {
            val x = W - M - (i + 1) * tw - i * gap
            rect(x, y, tw, 74f, PdfStyle.TILE, 8f)
            text(x + tw - 12f, y + 22f, t.first, 9.5f, false, PdfStyle.MUTED)
            text(x + tw - 12f, y + 55f, toFa("${t.second}"), 26f, true, t.third)
        }
        y += 74f + 12f
        text(W - M, y + 10f, "مجموع تعداد اقلام (جمع ستون تعداد): " + toFa("${d.units}") + " عدد", 10f, false, PdfStyle.TEXT)
        y += 30f

        // خلاصه‌ی وضعیت
        text(W - M, y + 13f, "خلاصه‌ی وضعیت انبار", 13f, true, PdfStyle.TEXT)
        y += 24f
        for (ln in wrap(summarySentence(d), CW, 10.5f, false, 4)) {
            text(W - M, y + 11f, ln, 10.5f, false, PdfStyle.TEXT)
            y += 17f
        }
        y += 6f
        if (d.total > 0) {
            // نوار وضعیت
            var x = W - M
            val segs = listOf(Pair(d.ok, PdfStyle.OK), Pair(d.near, PdfStyle.WARN_FILL), Pair(d.expired, PdfStyle.BAD))
            rect(M, y, CW, 14f, PdfStyle.TILE, 4f)
            for ((n, c) in segs) {
                if (n <= 0) continue
                val sw = CW * n / d.total
                rect(x - sw, y, sw, 14f, c)
                x -= sw
            }
            y += 14f + 14f
            text(W - M, y + 9f, "سالم " + toFa("${d.ok}") + " (" + pct(d.ok) + ")   ·   نزدیک به انقضا " + toFa("${d.near}") + " (" + pct(d.near) +
                ")   ·   منقضی " + toFa("${d.expired}") + " (" + pct(d.expired) + ")", 9.5f, false, PdfStyle.MUTED)
            y += 30f

            // کالاهای نیازمند توجه
            val attention = d.rows.filter { it.status != ST_OK }.take(8)
            if (attention.isNotEmpty()) {
                sectionTitle("کالاهای نیازمند توجه", 12f)
                table(
                    listOf(Col("نام کالا", 230f, 0), Col("تاریخ انقضا", 90f, 2), Col("روز مانده", 80f, 2), Col("وضعیت", 135f, 2)),
                    attention.map {
                        listOf(
                            Cell(it.name), Cell(it.date),
                            Cell(daysText(it.days), statusColor(it.status), true), Cell(statusName(it.status), statusColor(it.status), true)
                        )
                    }
                )
            }
        }
    }

    private fun daysText(days: Int): String = if (days < 0) toFa("${-days}") + " روز پیش" else if (days == 0) "امروز" else toFa("$days") + " روز"

    // ---------- صفحه‌ی ۲: تحلیل آماری ----------
    private fun statsPage() {
        newPage()
        sectionTitle("تحلیل آماری", 16f)
        y += 4f
        sectionTitle("وضعیت انقضا", 12f)
        val cx = W - M - 90f
        val cy = y + 78f
        val slices = listOf(Pair(d.ok, PdfStyle.OK), Pair(d.near, PdfStyle.WARN_FILL), Pair(d.expired, PdfStyle.BAD))
        var a = -90f
        for ((n, c) in slices) {
            if (n <= 0) continue
            val sw = 360f * n / d.total
            ops.add(OArc(cx, cy, 64f, a, sw, c))
            a += sw
        }
        ops.add(OCircle(cx, cy, 38f, PdfStyle.WHITE))
        text(cx, cy + 4f, toFa("${d.total}"), 18f, true, PdfStyle.TEXT, 2)
        text(cx, cy + 18f, "کالا", 9f, false, PdfStyle.MUTED, 2)
        val legend = listOf(
            Triple("سالم", d.ok, PdfStyle.OK), Triple("نزدیک به انقضا", d.near, PdfStyle.WARN_FILL), Triple("منقضی‌شده", d.expired, PdfStyle.BAD)
        )
        var ly = cy - 36f
        for (l in legend) {
            rect(W - M - 200f, ly - 8f, 10f, 10f, l.third, 2f)
            text(W - M - 214f, ly + 1f, l.first + ": " + toFa("${l.second}") + " کالا (" + pct(l.second) + ")", 10.5f, false, PdfStyle.TEXT)
            ly += 26f
        }
        y = cy + 78f

        sectionTitle("آمار خلاصه", 12f)
        val stat = ArrayList<List<Cell>>()
        stat.add(listOf(Cell("میانگین تعداد برای هر کالا"), Cell(toFa(String.format(java.util.Locale.US, "%.1f", d.avgQty)))))
        stat.add(listOf(Cell("کمترین روز مانده (منفی: منقضی)"), Cell(toFa("${d.minDays ?: 0}"))))
        stat.add(listOf(Cell("بیشترین روز مانده"), Cell(toFa("${d.maxDays ?: 0}"))))
        stat.add(listOf(Cell("تعداد دسته‌های اصلی دارای کالا"), Cell(toFa("${d.mains.count { it.products > 0 }}") + " از " + toFa("${CAT_MAINS.size}"))))
        stat.add(listOf(Cell("تعداد زیردسته‌های دارای کالا"), Cell(toFa("${d.subs.count { it.sub != NO_SUB }}"))))
        table(listOf(Col("شاخص", 330f, 0), Col("مقدار", 205f, 2)), stat)

        sectionTitle("توزیع کالاها بر اساس دسته", 12f)
        val maxP = d.mains.maxOf { it.products }.coerceAtLeast(1)
        for (mn in d.mains) {
            barRow(mn.name, mn.products, maxP, toFa("${mn.products}") + " کالا · " + toFa("${mn.units}") + " عدد", PdfStyle.BRAND)
        }
        val subs = d.subs.filter { it.sub != NO_SUB }.sortedByDescending { it.units }.take(8)
        if (subs.isNotEmpty()) {
            y += 6f
            sectionTitle("پرتعدادترین زیردسته‌ها (بر اساس مجموع تعداد)", 11f)
            val maxU = subs.maxOf { it.units }.coerceAtLeast(1)
            for (s in subs) barRow(s.main + " › " + s.sub, s.units, maxU, toFa("${s.units}") + " عدد", 0xFF3687C8.toInt())
        }
    }

    private fun barRow(label: String, value: Int, max: Int, valueText: String, color: Int) {
        if (y + 22f > bottom) newPage()
        val lw = 150f
        val bx = W - M - lw - 8f
        val bw = 240f
        text(W - M, y + 11f, wrap(label, lw, 10f, false, 1)[0], 10f, false, PdfStyle.TEXT)
        rect(bx - bw, y + 2f, bw, 11f, PdfStyle.TILE, 3f)
        if (value > 0) {
            val fw = (bw * value / max).coerceAtLeast(4f)
            rect(bx - fw, y + 2f, fw, 11f, color, 3f)
        }
        // مقدار سمت چپ نوار و راست‌چین (پایان متن کنار نوار) تا روی نوار نیفتد
        text(bx - bw - 8f, y + 11f, valueText, 9.5f, false, PdfStyle.MUTED, 0)
        y += 22f
    }

    // ---------- جدول کامل موجودی ----------
    private fun inventoryTable() {
        newPage()
        sectionTitle("فهرست کامل موجودی", 16f)
        y += 2f
        table(
            listOf(Col("نام کالا", 176f, 0), Col("بارکد", 82f, 2), Col("دسته", 112f, 0), Col("تعداد", 34f, 2), Col("تاریخ انقضا", 62f, 2), Col("وضعیت", 69f, 2)),
            d.rows.map {
                listOf(
                    Cell(it.name), Cell(it.barcode.ifEmpty { "—" }), Cell(it.catPath.replace(CAT_SEP, " › ")),
                    Cell(toFa("${it.qty}")), Cell(it.date), Cell(statusName(it.status), statusColor(it.status), true)
                )
            }
        )
    }

    // ---------- تحلیل انقضا ----------
    private fun expirationSection() {
        val exp = d.rows.filter { it.status == ST_EXPIRED }.sortedBy { it.days }
        val near = d.rows.filter { it.status == ST_NEAR }.sortedBy { it.days }
        if (exp.isEmpty() && near.isEmpty()) return
        newPage()
        sectionTitle("تحلیل انقضا", 16f)
        y += 2f
        if (exp.isNotEmpty()) {
            sectionTitle("کالاهای منقضی‌شده (" + toFa("${exp.size}") + ")", 12f)
            table(
                listOf(Col("نام کالا", 235f, 0), Col("تاریخ انقضا", 100f, 2), Col("مدت گذشته", 110f, 2), Col("تعداد", 90f, 2)),
                exp.map { listOf(Cell(it.name), Cell(it.date), Cell(daysText(it.days), PdfStyle.BAD, true), Cell(toFa("${it.qty}"))) }
            )
        }
        if (near.isNotEmpty()) {
            sectionTitle("کالاهای نزدیک به انقضا (" + toFa("${near.size}") + ")", 12f)
            table(
                listOf(Col("نام کالا", 235f, 0), Col("تاریخ انقضا", 100f, 2), Col("روز مانده", 110f, 2), Col("تعداد", 90f, 2)),
                near.map { listOf(Cell(it.name), Cell(it.date), Cell(daysText(it.days), PdfStyle.WARN, true), Cell(toFa("${it.qty}"))) }
            )
        }
    }

    // ---------- سابقه‌ی فعالیت (فقط اگر داده باشد) ----------
    private fun historySection() {
        if (d.hist.isEmpty()) return
        newPage()
        sectionTitle("سابقه‌ی فعالیت", 16f)
        val shown = d.hist.take(60)
        text(W - M, y + 9f, "فعالیت‌های ثبت‌شده روی این گوشی" + (if (d.hist.size > shown.size) " — " + toFa("${shown.size}") + " مورد آخر از " + toFa("${d.hist.size}") else ""), 9.5f, false, PdfStyle.MUTED)
        y += 20f
        table(
            listOf(Col("زمان", 92f, 0), Col("کاربر", 62f, 2), Col("عملیات", 74f, 2), Col("کالا", 150f, 0), Col("جزئیات", 157f, 0)),
            shown.map { listOf(Cell(it.date + "  " + it.time), Cell(it.user), Cell(it.action), Cell(it.product), Cell(it.detail)) }
        )
    }

    fun build(): List<List<Op>> {
        summaryPage()
        if (d.total > 0) {
            statsPage()
            inventoryTable()
            expirationSection()
        }
        historySection()
        // پانویس و شماره‌ی صفحه (بعد از مشخص شدن تعداد کل صفحه‌ها)
        val n = pages.size
        for ((i, p) in pages.withIndex()) {
            ops = p
            line(M, H - 38f, W - M, H - 38f)
            text(W - M, H - 22f, "Rz  ·  مدیریت انبار و تاریخ انقضا", 8.5f, false, PdfStyle.MUTED)
            text(M, H - 22f, "صفحه " + toFa("${i + 1}") + " از " + toFa("$n"), 8.5f, false, PdfStyle.MUTED, 1)
        }
        return pages
    }
}
