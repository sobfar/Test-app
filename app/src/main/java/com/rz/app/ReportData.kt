package com.rz.app

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.Locale

// لایه‌ی مرکزی محاسبه‌ی گزارش (کد خالص). Excel، PDF و صفحه‌ی آمار همه از همین‌جا می‌خوانند.
// منبع حقیقت: فهرست کالاهای فعلی (حذف‌شده‌ها وارد نمی‌شوند) و آستانه‌ی «نزدیک انقضا» از تنظیمات اعلان.
//  - منقضی: روز مانده < ۰
//  - نزدیک انقضا: ۰ ≤ روز مانده ≤ آستانه
//  - سالم: روز مانده > آستانه
// هر ردیف کالا یک «دسته‌ی خرید» است (همان بارکد با تاریخ انقضای متفاوت جدا شمرده می‌شود، طبق مدل داده).

const val ST_OK = 0
const val ST_NEAR = 1
const val ST_EXPIRED = 2

fun statusName(s: Int): String = when (s) {
    ST_EXPIRED -> "منقضی"
    ST_NEAR -> "نزدیک انقضا"
    else -> "سالم"
}

fun statusOf(days: Int, warn: Int): Int = if (days < 0) ST_EXPIRED else if (days <= warn) ST_NEAR else ST_OK

class InvRow(
    val name: String, val barcode: String, val main: String, val sub: String,
    val qty: Int, val date: String, val days: Int, val status: Int
) {
    val catPath: String get() = if (sub == NO_SUB) main else main + CAT_SEP + sub
}

const val NO_SUB = "—"

class HistRow(val date: String, val time: String, val user: String, val action: String, val product: String, val detail: String)

class SubStat(val main: String, val sub: String, val products: Int, val units: Int, val ok: Int, val near: Int, val expired: Int)

class MainStat(val name: String, val products: Int, val units: Int)

class ReportData(
    val today: LocalDate,
    val warn: Int,
    val user: String,
    val rows: List<InvRow>,
    val hist: List<HistRow>
) {
    val total: Int = rows.size
    val units: Int = rows.sumOf { it.qty }
    val ok: Int = rows.count { it.status == ST_OK }
    val near: Int = rows.count { it.status == ST_NEAR }
    val expired: Int = rows.count { it.status == ST_EXPIRED }
    val avgQty: Double = if (total == 0) 0.0 else units.toDouble() / total
    val minDays: Int? = rows.minOfOrNull { it.days }
    val maxDays: Int? = rows.maxOfOrNull { it.days }

    val mains: List<MainStat> = CAT_MAINS.map { m ->
        val r = rows.filter { it.main == m }
        MainStat(m, r.size, r.sumOf { it.qty })
    }

    val subs: List<SubStat> = rows.groupBy { Pair(it.main, it.sub) }.map { (k, v) ->
        SubStat(
            k.first, k.second, v.size, v.sumOf { it.qty },
            v.count { it.status == ST_OK }, v.count { it.status == ST_NEAR }, v.count { it.status == ST_EXPIRED }
        )
    }.sortedWith(
        compareBy<SubStat>({ CAT_MAINS.indexOf(it.main).let { i -> if (i < 0) 99 else i } }, { -it.units }, { it.sub })
    )

    fun pct(n: Int): Double = if (total == 0) 0.0 else n.toDouble() / total
}

private fun jalaliTime(ms: Long, zone: ZoneId): Pair<String, String> {
    val dt = LocalDateTime.ofInstant(Instant.ofEpochMilli(ms), zone)
    return Pair(Jalali.format(dt.toLocalDate()), toFa(String.format(Locale.US, "%02d:%02d", dt.hour, dt.minute)))
}

fun buildReportData(
    items: List<Item>, history: List<LogEntry>, today: LocalDate, warn: Int, user: String,
    zone: ZoneId = ZoneId.systemDefault()
): ReportData {
    val rows = items.filter { !it.deleted }.map {
        val cat = normalizeCat(it.cat)
        val d = itemDays(it, today)
        InvRow(
            it.name, it.barcode, catMain(cat), catSub(cat) ?: NO_SUB, it.qty,
            Jalali.format(LocalDate.parse(it.date)), d, statusOf(d, warn)
        )
    }.sortedWith(compareBy<InvRow>({ it.days }, { it.name }))
    val hist = history.sortedByDescending { it.time }.map {
        val t = jalaliTime(it.time, zone)
        HistRow(t.first, t.second, it.user, logTypeFa(it.type), it.name, it.detail)
    }
    return ReportData(today, warn, user, rows, hist)
}

// جمله‌ی خلاصه‌ی وضعیت انبار برای صفحه‌ی اول گزارش
fun summarySentence(d: ReportData): String = when {
    d.total == 0 -> "هنوز کالایی در انبار ثبت نشده است."
    d.expired == 0 && d.near == 0 -> "همه‌ی کالاها سالم‌اند و کالایی نزدیک انقضا یا منقضی نیست."
    d.expired == 0 -> toFa("${d.near}") + " کالا در بازه‌ی نزدیک به انقضا (تا " + toFa("${d.warn}") + " روز) است و کالای منقضی‌شده‌ای وجود ندارد."
    d.near == 0 -> toFa("${d.expired}") + " کالا منقضی شده و باید بررسی یا خارج شود."
    else -> toFa("${d.expired}") + " کالا منقضی شده و " + toFa("${d.near}") + " کالا در بازه‌ی نزدیک به انقضا است."
}
