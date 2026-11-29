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
        db(c).saveVisible(items)
        changed(c)
    }

    fun consume(c: Context, id: String): Boolean {
        val ok = db(c).consume(id)
        if (ok) changed(c)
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
    fun theme(c: Context) = sp(c).getInt("theme", 0)
    fun setTheme(c: Context, v: Int) = sp(c).edit().putInt("theme", v).apply()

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

fun sendNotification(c: Context, text: String, big: String? = null) {
    val nm = c.getSystemService(NotificationManager::class.java)
    nm.createNotificationChannel(
        NotificationChannel("expiry", "انقضا", NotificationManager.IMPORTANCE_DEFAULT)
    )
    val open = Intent(c, MainActivity::class.java)
        .putExtra("soon", true)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    val pi = PendingIntent.getActivity(
        c, 0, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    )
    val b = Notification.Builder(c, "expiry")
        .setSmallIcon(R.drawable.ic_notif)
        .setColor(0xFF036B5C.toInt())
        .setContentTitle("هشدار تاریخ انقضا")
        .setContentText(text)
        .setContentIntent(pi)
        .setAutoCancel(true)
    if (big != null) b.setStyle(Notification.BigTextStyle().bigText(big))
    nm.notify(1, b.build())
}

// برای هر ساعت تنظیم‌شده یک کار تکراری روزانه ثبت می‌شود.
// keep = true: اگر قبلا زمان‌بندی شده، دست نزن (موقع باز شدن اپ)
fun scheduleReminder(c: Context, keep: Boolean) {
    val wm = WorkManager.getInstance(c)
    wm.cancelUniqueWork("expiry")
    if (!keep || !Prefs.enabled(c)) wm.cancelAllWorkByTag("expiry-times")
    if (!Prefs.enabled(c)) return
    val now = LocalDateTime.now()
    for (t in Prefs.times(c)) {
        val parts = t.split(":")
        val h = parts.getOrNull(0)?.toIntOrNull() ?: continue
        val m = parts.getOrNull(1)?.toIntOrNull() ?: continue
        var next = now.toLocalDate().atTime(h, m)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val delay = Duration.between(now, next).toMillis()
        val req = PeriodicWorkRequest.Builder(ExpiryWorker::class.java, 1, TimeUnit.DAYS)
            .setInitialDelay(delay, TimeUnit.MILLISECONDS)
            .addTag("expiry-times")
            .build()
        val policy = if (keep) ExistingPeriodicWorkPolicy.KEEP
        else ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE
        wm.enqueueUniquePeriodicWork("expiry_" + t, policy, req)
    }
}

class ExpiryWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        val c = applicationContext
        try {
            SyncEngine.syncBlocking(c)
        } catch (e: Exception) {
            // اگر اینترنت نبود، با داده‌ی فعلی اعلان ساخته می‌شود
        }
        updateWidgets(c)
        if (Prefs.enabled(c)) {
            val list = expiringItems(c)
            if (list.isNotEmpty()) {
                val m = expirySummary(list)
                sendNotification(c, m.first, m.second)
            }
        }
        return Result.success()
    }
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
                x.optInt("q", 1), if (cat0 in CATS) cat0 else "سایر",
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
                regs.add(Reg(bc, x.getString("n"), if (cat0 in CATS) cat0 else "سایر"))
            }
        }
        Store.saveReg(c, regs)
        added
    } catch (e: Exception) {
        -1
    }
}
