package com.rz.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

// مدل و منطق زمان‌بندی یادآورها (کد خالص، بدون وابستگی به اندروید)

// repeat: 0 یک‌بار، 1 هر روز، 2 هر هفته، 3 هر ماه (شمسی)
// یادآور تکراری تاریخ ندارد: فقط ساعت، و برای هفتگی «روز هفته» (۰ = شنبه) و برای ماهانه «روز ماه»
data class Todo(
    val id: String,
    val title: String,
    val note: String,
    val due: Long,
    val repeat: Int,
    val alarm: Boolean,
    val done: Boolean,
    val weekday: Int = 0,
    val monthDay: Int = 1,
    val active: Boolean = true
)

val WEEKDAYS = listOf("شنبه", "یکشنبه", "دوشنبه", "سه‌شنبه", "چهارشنبه", "پنجشنبه", "جمعه")

fun weekdayIndex(d: LocalDate): Int = (d.dayOfWeek.value + 1) % 7

// نوبت بعدیِ یادآور تکراری (اولین زمانی که بعد از «اکنون» است). ساعت از due خوانده می‌شود.
fun todoNextRun(t: Todo, now: Long, zone: ZoneId = ZoneId.systemDefault()): Long {
    val time = Instant.ofEpochMilli(t.due).atZone(zone).toLocalTime().withSecond(0).withNano(0)
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    fun at(d: LocalDate): Long = d.atTime(time).atZone(zone).toInstant().toEpochMilli()
    if (t.repeat == 1) {
        var d = today
        if (at(d) <= now) d = d.plusDays(1)
        return at(d)
    }
    if (t.repeat == 2) {
        for (i in 0..7) {
            val cand = today.plusDays(i.toLong())
            if (weekdayIndex(cand) == t.weekday && at(cand) > now) return at(cand)
        }
        return at(today.plusDays(7))
    }
    if (t.repeat == 3) {
        val j = Jalali.g2j(today.year, today.monthValue, today.dayOfMonth)
        var y = j[0]
        var m = j[1]
        for (i in 0..13) {
            val day = minOf(t.monthDay, monthLen(y, m))   // ماه کوتاه‌تر: آخرین روز ماه
            val g = Jalali.j2g(y, m, day)
            val cand = LocalDate.of(g[0], g[1], g[2])
            if (at(cand) > now) return at(cand)
            m++
            if (m > 12) {
                m = 1
                y++
            }
        }
        return at(today.plusDays(30))
    }
    return t.due
}
