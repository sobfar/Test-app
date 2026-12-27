package com.rz.app

import java.time.LocalDate
import java.time.temporal.ChronoUnit

// منطق خالص آمار، سابقه و خروجی (بدون وابستگی به اندروید، قابل تست روی JVM)

// ---------- سابقه‌ی فعالیت ----------

class LogEvent(val type: String, val name: String, val detail: String)

class LogEntry(val time: Long, val user: String, val type: String, val name: String, val detail: String)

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
