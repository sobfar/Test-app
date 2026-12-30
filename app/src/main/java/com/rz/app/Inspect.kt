package com.rz.app

import java.time.LocalDate

// منطق خالص «بازرسی روزانه»: انتخاب کالا، ارزیابی نتیجه، فیلتر تاریخچه و آمار (قابل تست روی JVM)

const val INSPECT_MIN = 3
const val INSPECT_MAX = 10
const val INSPECT_DEFAULT = 5

enum class BarcodeResult(val fa: String) {
    PENDING("هنوز انجام نشده"), MATCH("بارکد مطابقت دارد"), MISMATCH("بارکد مطابقت ندارد"),
    NOT_FOUND("کالا در انبار پیدا نشد"), UNREADABLE("بارکد خوانا نیست"), NA("بارکدی ثبت نشده")
}

enum class DateRes(val fa: String) {
    PENDING("هنوز انجام نشده"), MATCH("تاریخ مطابقت دارد"), MISMATCH("تاریخ مغایرت دارد"),
    UNREADABLE("تاریخ خوانا نیست"), MULTIPLE("چند تاریخ ممکن"), MANUAL("نیازمند بررسی دستی")
}

enum class InvChoice(val fa: String) {
    PENDING("هنوز انجام نشده"), PRESENT("کالا همچنان موجود است"), SOLD("کالا فروخته شده است"),
    REMOVED("کالا از انبار خارج شده است"), NOT_ON_SHELF("کالا در قفسه پیدا نشد"), QTY_DIFF("تعداد موجودی مغایرت دارد")
}

enum class Overall(val fa: String) {
    FULL_OK("تأیید کامل"), BARCODE_DIFF("مغایرت بارکد"), DATE_DIFF("مغایرت تاریخ"),
    INVENTORY_DIFF("مغایرت موجودی"), RECHECK("نیازمند بررسی مجدد"), SKIPPED("ردشده")
}

fun dateResOf(s: DateStatus): DateRes = when (s) {
    DateStatus.MATCH -> DateRes.MATCH
    DateStatus.MISMATCH -> DateRes.MISMATCH
    DateStatus.UNREADABLE -> DateRes.UNREADABLE
    DateStatus.MULTIPLE -> DateRes.MULTIPLE
    DateStatus.MANUAL -> DateRes.MANUAL
}

// نتیجه‌ی نهایی. بازرسی ناتمام یا تاییدنشده هرگز «موفق» حساب نمی‌شود.
fun evaluateOverall(
    b: BarcodeResult, dr: DateRes, finalDate: String?, registeredDate: String, inv: InvChoice
): Overall {
    if (b == BarcodeResult.PENDING || dr == DateRes.PENDING || inv == InvChoice.PENDING) return Overall.RECHECK
    if (b == BarcodeResult.MISMATCH || b == BarcodeResult.NOT_FOUND) return Overall.BARCODE_DIFF
    if (b == BarcodeResult.UNREADABLE) return Overall.RECHECK
    // تاریخ: فقط وقتی «تاریخ نهایی» را کاربر صریحا مشخص کرده باشد حساب می‌شود
    if (finalDate == null) {
        return if (dr == DateRes.MISMATCH) Overall.DATE_DIFF else Overall.RECHECK
    }
    if (finalDate != registeredDate) return Overall.DATE_DIFF
    if (inv != InvChoice.PRESENT) return Overall.INVENTORY_DIFF
    return Overall.FULL_OK
}

// مقایسه‌ی بارکد اسکن‌شده با بارکد مورد انتظار. otherBarcodes: بارکد همه‌ی کالاهای دیگر انبار.
// «پیدا نشد» یعنی این بارکد در هیچ‌یک از کالاهای انبار ثبت نیست؛ «مغایرت» یعنی مال کالای دیگری است. هیچ‌وقت بی‌صدا قبول نمی‌شود.
fun barcodeResultOf(expected: String, scanned: String, otherBarcodes: Set<String>): BarcodeResult = when {
    scanned.isBlank() -> BarcodeResult.UNREADABLE
    expected.isEmpty() -> BarcodeResult.NA
    scanned == expected -> BarcodeResult.MATCH
    scanned in otherBarcodes -> BarcodeResult.MISMATCH
    else -> BarcodeResult.NOT_FOUND
}

// ---------- انتخاب کالاها ----------

// هش خوب‌پخش (FNV-1a + آمیختن نهایی) تا ترتیب هر روز واقعا با روز دیگر فرق کند؛ هنوز کاملا قطعی است
private fun h(dateIso: String, id: String): Long {
    var x = -3750763034362895579L
    for (c in dateIso + "|" + id) {
        x = x xor c.code.toLong()
        x *= 1099511628211L
    }
    x = x xor (x ushr 33)
    x *= -49064778989728563L
    x = x xor (x ushr 33)
    return x
}

fun eligibleItems(items: List<Item>): List<Item> =
    items.filter { !it.deleted && it.qty > 0 && try { LocalDate.parse(it.date); true } catch (e: Exception) { false } }

// last: شناسه‌ی کالا ← آخرین روز بازرسی (epochDay). کالای هرگز بازرسی‌نشده بیشترین اولویت را دارد.
// نتیجه فقط به (کالاها، تاریخچه، تاریخ) بستگی دارد؛ پس برای ورودی یکسان همیشه همان فهرست است.
private fun ranked(items: List<Item>, last: Map<String, Long>, dateIso: String, exclude: Set<String>): List<Item> {
    val today = LocalDate.parse(dateIso).toEpochDay()
    val el = eligibleItems(items).filter { it.id !in exclude }
    // هر بارکد (غیرخالی) فقط یک‌بار: از بین دسته‌های همان بارکد، کمتر بازرسی‌شده
    val groups = el.groupBy { if (it.barcode.isNotEmpty()) "b:" + it.barcode else "i:" + it.id }
    val reps = groups.values.map { g -> g.minWith(compareBy<Item>({ last[it.id] ?: Long.MIN_VALUE }, { h(dateIso, it.id) })) }
    return reps.sortedWith(
        compareBy<Item>(
            { if ((last[it.id] ?: Long.MIN_VALUE) == today - 1) 1 else 0 },   // دیروز بازرسی‌شده‌ها آخر (اگر جایگزین هست)
            { last[it.id] ?: Long.MIN_VALUE },                                // قدیمی‌تر یا هرگز ← اول
            { h(dateIso, it.id) }                                             // تصادفی ولی ثابت
        )
    )
}

fun generateSelection(items: List<Item>, last: Map<String, Long>, dateIso: String, count: Int): List<String> {
    val n = count.coerceIn(INSPECT_MIN, INSPECT_MAX)
    return ranked(items, last, dateIso, emptySet()).take(n).map { it.id }
}

// جایگزین دستی توسط مدیر: بهترین کالای باقی‌مانده که در فهرست امروز نیست
fun pickReplacement(items: List<Item>, last: Map<String, Long>, dateIso: String, sessionIds: List<String>): String? {
    val inSession = items.filter { it.id in sessionIds }.mapNotNull { if (it.barcode.isNotEmpty()) it.barcode else null }.toSet()
    return ranked(items, last, dateIso, sessionIds.toSet()).firstOrNull { it.barcode.isEmpty() || it.barcode !in inSession }?.id
}

// ---------- سوابق ----------

class InspRecord(
    val id: String, val time: Long, val dateIso: String, val itemId: String, val name: String, val barcode: String,
    val registeredDate: String, val ocrDate: String, val finalDate: String,
    val barcodeResult: String, val dateResult: String, val inventoryResult: String, val overall: String,
    val user: String, val note: String, val image: String, val skipReason: String, val scanned: String,
    val qtyBefore: Int, val qtyAfter: Int, val ocrConfidence: Double
) {
    val skipped: Boolean get() = overall == Overall.SKIPPED.name
    val success: Boolean get() = overall == Overall.FULL_OK.name
}

class InspSession(val dateIso: String, val itemIds: List<String>, val createdBy: String, val createdAt: Long)

// آخرین روز بازرسی هر کالا (ردشده‌ها حساب نمی‌شوند؛ کالا واقعا بازرسی نشده)
fun lastInspected(records: List<InspRecord>): Map<String, Long> {
    val m = HashMap<String, Long>()
    for (r in records) {
        if (r.skipped) continue
        val d = try { LocalDate.parse(r.dateIso).toEpochDay() } catch (e: Exception) { continue }
        if (d > (m[r.itemId] ?: Long.MIN_VALUE)) m[r.itemId] = d
    }
    return m
}

// آخرین رکورد هر کالا در یک روز
fun latestPerItem(records: List<InspRecord>, dateIso: String): Map<String, InspRecord> {
    val m = HashMap<String, InspRecord>()
    for (r in records.filter { it.dateIso == dateIso }.sortedBy { it.time }) m[r.itemId] = r
    return m
}

class DayProgress(val selected: Int, val completed: Int, val remaining: Int, val ok: Int, val discrepancies: Int, val skipped: Int) {
    val percent: Int get() = if (selected == 0) 0 else Math.round(100f * completed / selected)
}

fun dayProgress(s: InspSession, records: List<InspRecord>): DayProgress {
    val latest = latestPerItem(records, s.dateIso)
    val mine = s.itemIds.mapNotNull { latest[it] }
    val skipped = mine.count { it.skipped }
    val done = mine.count { !it.skipped }
    val ok = mine.count { it.success }
    val disc = mine.count { !it.skipped && !it.success }
    // «تکمیل‌شده» = بازرسی انجام و ثبت شده؛ ردشده‌ها جدا شمرده می‌شوند و موفق نیستند
    return DayProgress(s.itemIds.size, done, s.itemIds.size - mine.size, ok, disc, skipped)
}

// فیلترهای تاریخچه. kind: all | success | failed | date | barcode | inventory | skipped
fun filterRecords(list: List<InspRecord>, from: LocalDate?, to: LocalDate?, product: String, user: String, kind: String): List<InspRecord> =
    list.filter { r ->
        val d = try { LocalDate.parse(r.dateIso) } catch (e: Exception) { null }
        (from == null || (d != null && !d.isBefore(from))) &&
            (to == null || (d != null && !d.isAfter(to))) &&
            (product.isBlank() || r.name.contains(product.trim(), true) || r.barcode.contains(product.trim())) &&
            (user.isBlank() || r.user == user) &&
            when (kind) {
                "success" -> r.success
                "failed" -> !r.success && !r.skipped
                "date" -> r.overall == Overall.DATE_DIFF.name
                "barcode" -> r.overall == Overall.BARCODE_DIFF.name
                "inventory" -> r.overall == Overall.INVENTORY_DIFF.name
                "skipped" -> r.skipped
                else -> true
            }
    }.sortedByDescending { it.time }

// ---------- بازخورد OCR ----------

class OcrSample(
    val id: String, val time: Long, val user: String, val rawLines: List<String>, val ocrIso: String, val finalIso: String,
    val format: String, val confidence: Double, val image: String
) {
    val corrected: Boolean get() = ocrIso.isNotEmpty() && ocrIso != finalIso
}

class OcrEval(val total: Int, val withOcr: Int, val ocrCorrect: Int, val corrections: Int, val parserReproduces: Int, val parserTestable: Int) {
    // دقت = از نمونه‌هایی که OCR تاریخی پیشنهاد داده، چندتا با تایید کاربر یکی بود
    val accuracyPercent: Int? get() = if (withOcr == 0) null else Math.round(100f * ocrCorrect / withOcr)
}

// ارزیابی روی نمونه‌های تاییدشده: هم دقت زنده‌ی OCR و هم اینکه تحلیل‌گر فعلی از روی متن ذخیره‌شده همان تاریخ نهایی را می‌سازد یا نه
fun evaluateOcr(samples: List<OcrSample>, today: LocalDate): OcrEval {
    val withOcr = samples.filter { it.ocrIso.isNotEmpty() }
    val ok = withOcr.count { it.ocrIso == it.finalIso }
    var testable = 0
    var repro = 0
    for (s in samples) {
        if (s.rawLines.isEmpty()) continue
        testable++
        val a = InspectDate.analyze(listOf(s.rawLines), s.finalIso, today)
        if (a.best?.iso == s.finalIso) repro++
    }
    return OcrEval(samples.size, withOcr.size, ok, samples.count { it.corrected }, repro, testable)
}
