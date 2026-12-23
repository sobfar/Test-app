package com.rz.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONArray
import org.json.JSONObject
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.concurrent.TimeUnit

val MONTHS = listOf(
    "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
    "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
)


// دسترسی اندروید به پایگاه محلی (منطق اصلی در Model.kt است)
object Store {
    private fun db(c: Context) = LocalDb(PrefsKV(c))

    private fun changed(c: Context) {
        updateWidgets(c)
        SyncEngine.requestSoon(c)
    }

    fun load(c: Context): MutableList<Item> = db(c).load()
    fun loadAll(c: Context): MutableList<Item> = db(c).loadAll()

    fun save(c: Context, items: List<Item>) {
        val before = db(c).load()
        db(c).saveVisible(items)
        ActivityLog.add(c, diffEvents(before, items))
        changed(c)
    }

    fun consume(c: Context, id: String): Boolean {
        val before = db(c).load().firstOrNull { it.id == id }
        val ok = db(c).consume(id)
        if (ok) {
            if (before != null) {
                val after = db(c).load().firstOrNull { it.id == id }
                val to = after?.qty ?: 0
                ActivityLog.add(c, listOf(LogEvent("qty", before.name, "تعداد " + toFa("${before.qty}") + " ← " + toFa("$to") + (if (after == null) " (تمام شد)" else ""))))
            }
            changed(c)
        }
        return ok
    }

    fun loadReg(c: Context): MutableList<Reg> = db(c).loadReg()

    fun saveReg(c: Context, regs: List<Reg>) {
        db(c).saveRegs(regs)
        changed(c)
    }

    fun upsertReg(c: Context, barcode: String, name: String, cat: String) {
        if (barcode.isEmpty()) return
        db(c).upsertReg(barcode, name, cat)
        changed(c)
    }

    fun syncReg(c: Context, items: List<Item>) = db(c).syncRegLocal(items)

    fun markAllDirty(c: Context) = db(c).markAllDirty()

    fun clearAll(c: Context) {
        db(c).clearAll()
        updateWidgets(c)
    }
}

fun daysLeft(item: Item): Int =
    ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(item.date)).toInt()

object Prefs {
    private fun sp(c: Context) = c.getSharedPreferences("settings", Context.MODE_PRIVATE)
    fun enabled(c: Context) = sp(c).getBoolean("enabled", true)
    fun days(c: Context) = sp(c).getInt("days", 3)
    fun expired(c: Context) = sp(c).getBoolean("expired", true)
    fun continuous(c: Context) = sp(c).getBoolean("continuous", true)
    fun group(c: Context) = sp(c).getBoolean("group", false)
    fun setGroup(c: Context, v: Boolean) = sp(c).edit().putBoolean("group", v).apply()
    fun theme(c: Context) = sp(c).getInt("theme", 1)
    fun setTheme(c: Context, v: Int) = sp(c).edit().putInt("theme", v).apply()

    // آلارم برای کالاهای خیلی نزدیک به انقضا
    fun alarmEnabled(c: Context) = sp(c).getBoolean("alarm_on", true)
    fun alarmDays(c: Context) = sp(c).getInt("alarm_days", 2)
    fun alarmMode(c: Context) = sp(c).getInt("alarm_mode", 1)   // 0 اعلان، 1 آلارم، 2 هر دو
    fun setAlarm(c: Context, enabled: Boolean, days: Int, mode: Int) {
        sp(c).edit().putBoolean("alarm_on", enabled).putInt("alarm_days", days).putInt("alarm_mode", mode).apply()
    }

    // زیردسته‌هایی که کاربر خودش اضافه کرده (روی همین گوشی)
    fun customSubs(c: Context, main: String): List<String> {
        val o = JSONObject(sp(c).getString("custom_subs", "{}") ?: "{}")
        val a = o.optJSONArray(main) ?: return emptyList()
        val out = ArrayList<String>()
        for (i in 0 until a.length()) out.add(a.getString(i))
        return out
    }

    fun addCustomSub(c: Context, main: String, sub: String) {
        val o = JSONObject(sp(c).getString("custom_subs", "{}") ?: "{}")
        val a = o.optJSONArray(main) ?: JSONArray()
        for (i in 0 until a.length()) if (a.getString(i) == sub) return
        a.put(sub)
        o.put(main, a)
        sp(c).edit().putString("custom_subs", o.toString()).apply()
    }

    // ساعت‌های اعلان به صورت HH:MM
    fun times(c: Context): MutableList<String> {
        val s = sp(c).getString("times", "09:00") ?: "09:00"
        val l = s.split(",").filter { it.isNotBlank() }.toMutableList()
        if (l.isEmpty()) l.add("09:00")
        return l
    }

    fun save(
        c: Context, enabled: Boolean, days: Int, times: List<String>,
        expired: Boolean, continuous: Boolean
    ) {
        sp(c).edit()
            .putBoolean("enabled", enabled)
            .putInt("days", days)
            .putString("times", times.joinToString(","))
            .putBoolean("expired", expired)
            .putBoolean("continuous", continuous)
            .apply()
    }
}

fun statusText(d: Int): String = when {
    d < 0 -> "منقضی شده (" + toFa("${-d}") + " روز پیش)"
    d == 0 -> "امروز منقضی می‌شود"
    else -> toFa("$d") + " روز مانده"
}

// کالاهای نزدیک انقضا (و در صورت فعال بودن گزینه، منقضی‌شده‌ها) به ترتیب تاریخ
fun expiringItems(c: Context): List<Item> {
    val days = Prefs.days(c)
    val withExpired = Prefs.expired(c)
    return Store.load(c).filter {
        val d = daysLeft(it)
        d <= days && (withExpired || d >= 0)
    }.sortedBy { it.date }
}

fun expiringCount(c: Context): Int = expiringItems(c).size

// متن کوتاه (سه کالای اول) و متن کامل (تا ۸ کالا) اعلان
fun expirySummary(list: List<Item>): Pair<String, String> {
    val names = list.take(3).joinToString("، ") { it.name }
    val rest = list.size - 3
    val short = toFa("${list.size}") + " کالا نزدیک انقضاست: " + names +
        (if (rest > 0) " و " + toFa("$rest") + " مورد دیگر" else "")
    val big = list.take(8).joinToString("\n") { "• " + it.name + " — " + statusText(daysLeft(it)) } +
        (if (list.size > 8) "\n…" else "")
    return Pair(short, big)
}

// اعلان و آلارم‌ها از طریق AlarmManager زمان‌بندی می‌شوند (Alerts.kt)
fun scheduleReminder(c: Context, keep: Boolean) {
    // زمان‌بندی‌های قدیمی WorkManager (نسخه‌های قبلی) پاک می‌شوند
    try {
        WorkManager.getInstance(c).cancelAllWorkByTag("expiry-times")
        WorkManager.getInstance(c).cancelUniqueWork("expiry")
    } catch (e: Exception) {
        // مهم نیست
    }
    Alerts.scheduleAll(c)
}

// ---------- پشتیبان‌گیری ----------

fun exportBackup(c: Context): String {
    val o = JSONObject()
    o.put("app", "Rz")
    o.put("version", 2)
    val a = JSONArray()
    for (x in Store.load(c)) {
        a.put(
            JSONObject().put("id", x.id).put("b", x.barcode).put("n", x.name).put("d", x.date)
                .put("q", x.qty).put("c", x.cat)
        )
    }
    o.put("items", a)
    val r = JSONArray()
    for (x in Store.loadReg(c)) {
        r.put(JSONObject().put("b", x.barcode).put("n", x.name).put("c", x.cat))
    }
    o.put("reg", r)
    return o.toString(2)
}

// کالاهای تکراری (همان شناسه، یا بارکد + اسم + تاریخ یکسان) اضافه نمی‌شوند.
// خروجی: تعداد کالای جدید، یا -1 اگر فایل معتبر نبود
fun importBackup(c: Context, text: String): Int {
    return try {
        val o = JSONObject(text)
        val items = Store.load(c)
        var added = 0
        val a = o.optJSONArray("items") ?: JSONArray()
        for (i in 0 until a.length()) {
            val x = a.getJSONObject(i)
            val cat0 = x.optString("c", "سایر")
            val id = x.optString("id", "")
            val item = Item(
                x.getString("b"), x.getString("n"), x.getString("d"),
                x.optInt("q", 1), normalizeCat(cat0),
                id = if (id.isNotEmpty()) id else java.util.UUID.randomUUID().toString()
            )
            LocalDate.parse(item.date)
            val dup = items.any {
                it.id == item.id || (it.barcode == item.barcode && it.name == item.name && it.date == item.date)
            }
            if (!dup) {
                items.add(item)
                added++
            }
        }
        Store.save(c, items)
        val regs = Store.loadReg(c)
        val r = o.optJSONArray("reg") ?: JSONArray()
        for (i in 0 until r.length()) {
            val x = r.getJSONObject(i)
            val bc = x.getString("b")
            val cat0 = x.optString("c", "سایر")
            if (regs.none { it.barcode == bc }) {
                regs.add(Reg(bc, x.getString("n"), normalizeCat(cat0)))
            }
        }
        Store.saveReg(c, regs)
        added
    } catch (e: Exception) {
        -1
    }
}
