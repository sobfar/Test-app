package com.rz.app

import java.io.ByteArrayOutputStream
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

// منطق خالص آمار، سابقه و خروجی (بدون وابستگی به اندروید، قابل تست روی JVM)

// ---------- سابقه‌ی فعالیت ----------

class LogEvent(val type: String, val name: String, val detail: String)

// تفاوت دو فهرست کالا را به رویدادهای قابل‌خواندن تبدیل می‌کند. فقط داده‌های کالا وارد سابقه می‌شود.
fun diffEvents(before: List<Item>, after: List<Item>): List<LogEvent> {
    val out = ArrayList<LogEvent>()
    val old = before.associateBy { it.id }
    val now = after.associateBy { it.id }
    for (a in after) {
        val b = old[a.id]
        if (b == null) {
            out.add(LogEvent("create", a.name, "تعداد " + toFa("${a.qty}") + " · " + catLabel(a.cat)))
            continue
        }
        val changes = ArrayList<String>()
        if (a.name != b.name) changes.add("نام")
        if (a.date != b.date) changes.add("تاریخ انقضا")
        if (normalizeCat(a.cat) != normalizeCat(b.cat)) changes.add("دسته")
        if (a.barcode != b.barcode) changes.add("بارکد")
        if (changes.isNotEmpty()) out.add(LogEvent("edit", a.name, "تغییر: " + changes.joinToString("، ")))
        if (a.qty != b.qty) out.add(LogEvent("qty", a.name, "تعداد " + toFa("${b.qty}") + " ← " + toFa("${a.qty}")))
    }
    for (b in before) {
        if (now[b.id] == null) out.add(LogEvent("delete", b.name, "تعداد " + toFa("${b.qty}") + " · " + catLabel(b.cat)))
    }
    return out
}

fun logTypeFa(type: String): String = when (type) {
    "create" -> "افزودن کالا"
    "edit" -> "ویرایش کالا"
    "qty" -> "تغییر تعداد"
    "delete" -> "حذف کالا"
    else -> type
}

// ---------- آمار ----------

class Stats(
    val products: Int,        // تعداد ردیف‌های کالا
    val units: Int,           // مجموع تعداد
    val ok: Int,
    val soon: Int,
    val expired: Int,
    val byMain: List<Pair<String, Int>>,   // دسته‌ی اصلی ← مجموع تعداد
    val bySub: List<Pair<String, Int>>     // مسیر کامل دسته ← مجموع تعداد (بیشترین‌ها اول)
)

fun itemDays(item: Item, today: LocalDate): Int = ChronoUnit.DAYS.between(today, LocalDate.parse(item.date)).toInt()

fun computeStats(items: List<Item>, today: LocalDate, warnDays: Int): Stats {
    var ok = 0
    var soon = 0
    var expired = 0
    val main = LinkedHashMap<String, Int>()
    for (m in CAT_MAINS) main[m] = 0
    val sub = HashMap<String, Int>()
    for (it in items) {
        val d = itemDays(it, today)
        if (d < 0) expired++ else if (d <= warnDays) soon++ else ok++
        val cat = normalizeCat(it.cat)
        main[catMain(cat)] = (main[catMain(cat)] ?: 0) + it.qty
        sub[cat] = (sub[cat] ?: 0) + it.qty
    }
    return Stats(
        items.size, items.sumOf { it.qty }, ok, soon, expired,
        main.entries.map { Pair(it.key, it.value) },
        sub.entries.sortedByDescending { it.value }.map { Pair(it.key, it.value) }
    )
}

// ---------- ردیف‌های گزارش ----------

class ReportRow(val name: String, val qty: Int, val cat: String, val date: String, val status: String)

val REPORT_HEADERS = listOf("نام کالا", "تعداد", "دسته", "تاریخ انقضا", "وضعیت انقضا")

fun reportStatus(d: Int, warn: Int): String = when {
    d < 0 -> "منقضی شده (" + toFa("${-d}") + " روز پیش)"
    d == 0 -> "امروز آخرین روز است"
    d <= warn -> "نزدیک انقضا (" + toFa("$d") + " روز مانده)"
    else -> "سالم (" + toFa("$d") + " روز مانده)"
}

// مرتب‌شده بر اساس نزدیک‌ترین تاریخ انقضا
fun reportRows(items: List<Item>, today: LocalDate, warn: Int): List<ReportRow> =
    items.sortedBy { it.date }.map {
        ReportRow(
            it.name, it.qty, catLabel(normalizeCat(it.cat)),
            Jalali.format(LocalDate.parse(it.date)), reportStatus(itemDays(it, today), warn)
        )
    }

// ---------- خروجی Excel (xlsx) بدون هیچ کتابخانه‌ی اضافه ----------

private fun xmlEsc(s: String): String =
    s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

private fun colLetter(i: Int): String = ('A' + i).toString()

// هر سلول: String یا Int. برگه راست‌به‌چپ است و ردیف عنوان پررنگ.
fun buildXlsx(sheetName: String, headers: List<String>, rows: List<List<Any>>): ByteArray {
    val sb = StringBuilder()
    sb.append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>")
    sb.append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
    sb.append("<sheetViews><sheetView rightToLeft=\"1\" workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews>")
    sb.append("<cols>")
    val widths = listOf(32, 10, 26, 16, 28)
    for (i in headers.indices) {
        val w = widths.getOrElse(i) { 18 }
        sb.append("<col min=\"${i + 1}\" max=\"${i + 1}\" width=\"$w\" customWidth=\"1\"/>")
    }
    sb.append("</cols><sheetData>")
    sb.append("<row r=\"1\">")
    for ((i, h) in headers.withIndex()) {
        sb.append("<c r=\"${colLetter(i)}1\" t=\"inlineStr\" s=\"1\"><is><t>${xmlEsc(h)}</t></is></c>")
    }
    sb.append("</row>")
    for ((ri, row) in rows.withIndex()) {
        val r = ri + 2
        sb.append("<row r=\"$r\">")
        for ((ci, v) in row.withIndex()) {
            val ref = colLetter(ci) + r
            if (v is Int) sb.append("<c r=\"$ref\" s=\"2\"><v>$v</v></c>")
            else sb.append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${xmlEsc(v.toString())}</t></is></c>")
        }
        sb.append("</row>")
    }
    sb.append("</sheetData></worksheet>")

    val styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
        "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Tahoma\"/></font>" +
        "<font><b/><sz val=\"11\"/><name val=\"Tahoma\"/></font></fonts>" +
        "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FFE3EEF8\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
        "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"3\">" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\" applyAlignment=\"1\"><alignment horizontal=\"center\" vertical=\"center\"/></xf>" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment horizontal=\"center\"/></xf>" +
        "</cellXfs><cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles></styleSheet>"

    val contentTypes = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
        "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
        "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
        "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
        "<Override PartName=\"/xl/worksheets/sheet1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" +
        "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
        "</Types>"
    val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
        "</Relationships>"
    val workbook = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\">" +
        "<sheets><sheet name=\"${xmlEsc(sheetName.take(31))}\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>"
    val wbRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>" +
        "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet1.xml\"/>" +
        "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
        "</Relationships>"

    val bos = ByteArrayOutputStream()
    ZipOutputStream(bos).use { z ->
        fun put(name: String, text: String) {
            z.putNextEntry(ZipEntry(name))
            z.write(text.toByteArray(Charsets.UTF_8))
            z.closeEntry()
        }
        put("[Content_Types].xml", contentTypes)
        put("_rels/.rels", rels)
        put("xl/workbook.xml", workbook)
        put("xl/_rels/workbook.xml.rels", wbRels)
        put("xl/styles.xml", styles)
        put("xl/worksheets/sheet1.xml", sb.toString())
    }
    return bos.toByteArray()
}

fun reportXlsx(items: List<Item>, today: LocalDate, warn: Int): ByteArray {
    val rows = reportRows(items, today, warn).map { listOf<Any>(it.name, it.qty, it.cat, it.date, it.status) }
    return buildXlsx("موجودی انبار", REPORT_HEADERS, rows)
}
