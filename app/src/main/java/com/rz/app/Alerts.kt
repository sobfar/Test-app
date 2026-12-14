package com.rz.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDateTime
import java.time.ZoneId

// موتور اعلان و آلارم: زمان‌بندی دقیق با AlarmManager (حتی در حالت خواب گوشی)
object Alerts {
    const val CH_NOTIFY = "rz_notify"
    const val CH_ALARM = "rz_alarm"
    const val ACT_EXPIRY = "com.rz.app.EXPIRY_CHECK"
    const val ACT_TODO = "com.rz.app.TODO_DUE"
    const val ACT_STOP = "com.rz.app.ALARM_STOP"
    const val ACT_SNOOZE = "com.rz.app.ALARM_SNOOZE"
    const val NID_EXPIRY = 1001
    const val NID_ALARM = 1002
    const val NID_URGENT = 1003
    const val NID_TEST = 1009
    private const val SNOOZE_MS = 10 * 60 * 1000L
    private const val FLAGS = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("rz_alerts", Context.MODE_PRIVATE)

    fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        val n = NotificationChannel(CH_NOTIFY, "اعلان‌های انقضا و یادآورها", NotificationManager.IMPORTANCE_HIGH)
        n.description = "اعلان کالاهای نزدیک انقضا و یادآورهای کارها"
        nm.createNotificationChannel(n)

        val a = NotificationChannel(CH_ALARM, "آلارم", NotificationManager.IMPORTANCE_HIGH)
        a.description = "آلارم با صدای بلند برای کالاهای خیلی نزدیک به انقضا و یادآورهای مهم"
        val sound = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
        a.setSound(
            sound,
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ALARM)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        )
        a.enableVibration(true)
        a.vibrationPattern = longArrayOf(0, 800, 400, 800, 400, 800)
        a.lockscreenVisibility = Notification.VISIBILITY_PUBLIC
        nm.createNotificationChannel(a)
        nm.deleteNotificationChannel("expiry")   // کانال نسخه‌های قبلی
    }

    // ---------- زمان‌بندی ----------

    private fun rIntent(c: Context, action: String): Intent = Intent(c, AlertReceiver::class.java).setAction(action)

    private fun pi(c: Context, code: Int, intent: Intent): PendingIntent =
        PendingIntent.getBroadcast(c, code, intent, FLAGS)

    private fun setExact(c: Context, at: Long, op: PendingIntent) {
        val am = c.getSystemService(AlarmManager::class.java)
        val can = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
        if (can) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, op)
    }

    fun exactAllowed(c: Context): Boolean {
        val am = c.getSystemService(AlarmManager::class.java)
        return Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    }

    private fun nextAt(h: Int, m: Int): Long {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(h, m)
        if (!next.isAfter(now)) next = next.plusDays(1)
        return next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }

    private fun timeCode(t: String): Int {
        val p = t.split(":")
        return 1000 + (p[0].toIntOrNull() ?: 0) * 60 + (p.getOrNull(1)?.toIntOrNull() ?: 0)
    }

    fun scheduleAll(c: Context) {
        ensureChannels(c)
        scheduleExpiry(c)
        for (t in TodoStore.all(c)) {
            if (!t.done) scheduleTodo(c, t)
        }
    }

    // برای هر ساعت تنظیم‌شده، یک آلارم دقیق ثبت می‌شود؛ بعد از اجرا، فردا دوباره ثبت می‌شود
    fun scheduleExpiry(c: Context) {
        val am = c.getSystemService(AlarmManager::class.java)
        val old = (sp(c).getString("sched", "") ?: "").split(",").filter { it.isNotBlank() }
        for (t in old) am.cancel(pi(c, timeCode(t), rIntent(c, ACT_EXPIRY)))
        if (!Prefs.enabled(c)) {
            sp(c).edit().putString("sched", "").apply()
            return
        }
        val times = Prefs.times(c)
        for (t in times) {
            val p = t.split(":")
            val h = p.getOrNull(0)?.toIntOrNull() ?: continue
            val m = p.getOrNull(1)?.toIntOrNull() ?: continue
            setExact(c, nextAt(h, m), pi(c, timeCode(t), rIntent(c, ACT_EXPIRY).putExtra("time", t)))
        }
        sp(c).edit().putString("sched", times.joinToString(",")).apply()
    }

    private fun todoCode(id: String): Int = 5000 + (id.hashCode() and 0x7fffffff) % 900000

    fun scheduleTodo(c: Context, t: Todo) {
        if (t.done || t.due <= System.currentTimeMillis()) return
        setExact(c, t.due, pi(c, todoCode(t.id), rIntent(c, ACT_TODO).putExtra("id", t.id)))
    }

    fun cancelTodo(c: Context, id: String) {
        c.getSystemService(AlarmManager::class.java).cancel(pi(c, todoCode(id), rIntent(c, ACT_TODO)))
    }

    // ---------- بررسی انقضا ----------
    // کالاهای تا «اعلان از N روز» اعلان می‌گیرند؛ کالاهای تا «آلارم از M روز» (و منقضی‌ها) هر روز
    // سر ساعت‌های تعیین‌شده آلارم/اعلان شدید می‌گیرند.
    fun runExpiryCheck(c: Context) {
        ensureChannels(c)
        val items = Store.load(c)
        val withExpired = Prefs.expired(c)
        val alarmOn = Prefs.alarmEnabled(c)
        val notifyDays = Prefs.days(c)
        val alarmDays = Prefs.alarmDays(c)
        val urgent = ArrayList<Item>()
        val soon = ArrayList<Item>()
        for (it in items) {
            val d = daysLeft(it)
            if (d < 0 && !withExpired) continue
            if (alarmOn && d <= alarmDays) urgent.add(it)
            else if (d <= maxOf(notifyDays, alarmDays)) soon.add(it)
        }
        urgent.sortBy { it.date }
        soon.sortBy { it.date }

        if (soon.isNotEmpty()) {
            val s = expirySummary(soon)
            postNotify(c, NID_EXPIRY, "کالاهای نزدیک انقضا", s.first, s.second)
        }
        if (urgent.isNotEmpty()) {
            val s = expirySummary(urgent)
            val title = "⏰ فوری: کالا در آستانه‌ی انقضا"
            when (Prefs.alarmMode(c)) {
                0 -> postNotify(c, NID_URGENT, title, s.first, s.second)
                1 -> postAlarm(c, NID_ALARM, title, s.first, s.second, "expiry", "")
                else -> {
                    postNotify(c, NID_URGENT, title, s.first, s.second)
                    postAlarm(c, NID_ALARM, title, s.first, s.second, "expiry", "")
                }
            }
        }
    }

    fun fireTodo(c: Context, id: String, snooze: Boolean) {
        val t = TodoStore.get(c, id) ?: return
        if (t.done) return
        ensureChannels(c)
        val nid = 2000 + (id.hashCode() and 0xFFFF)
        val text = if (t.note.isBlank()) "زمان این یادآور رسیده است" else t.note
        if (t.alarm) postAlarm(c, nid, "⏰ " + t.title, text, text, "todo", id)
        else postNotify(c, nid, "یادآور: " + t.title, text, text)
        if (!snooze && t.repeat != 0) {
            TodoStore.upsert(c, t.copy(due = TodoStore.nextRun(t, System.currentTimeMillis())))
        }
    }

    // ---------- ساخت اعلان و آلارم ----------

    private fun openApp(c: Context): PendingIntent {
        val i = Intent(c, MainActivity::class.java)
            .putExtra("soon", true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(c, 0, i, FLAGS)
    }

    fun postNotify(c: Context, nid: Int, title: String, text: String, big: String?) {
        ensureChannels(c)
        val b = Notification.Builder(c, CH_NOTIFY)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFF00917A.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(openApp(c))
            .setAutoCancel(true)
        if (big != null) b.setStyle(Notification.BigTextStyle().bigText(big))
        c.getSystemService(NotificationManager::class.java).notify(nid, b.build())
    }

    // آلارم: اعلان با صدای آلارم که تا خاموش شدن تکرار می‌شود + صفحه‌ی تمام‌صفحه روی قفل گوشی
    fun postAlarm(c: Context, nid: Int, title: String, text: String, big: String?, kind: String, ref: String) {
        ensureChannels(c)
        val alarmIntent = Intent(c, AlarmActivity::class.java)
            .putExtra("title", title).putExtra("text", big ?: text)
            .putExtra("nid", nid).putExtra("kind", kind).putExtra("ref", ref)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val full = PendingIntent.getActivity(c, nid, alarmIntent, FLAGS)
        val stop = pi(c, nid + 10, rIntent(c, ACT_STOP).putExtra("nid", nid))
        val snooze = pi(
            c, nid + 20,
            rIntent(c, ACT_SNOOZE).putExtra("nid", nid).putExtra("kind", kind).putExtra("ref", ref)
        )
        val b = Notification.Builder(c, CH_ALARM)
            .setSmallIcon(R.drawable.ic_notif)
            .setColor(0xFFBA1A1A.toInt())
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(big ?: text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(full)
            .setFullScreenIntent(full, true)
            .setTimeoutAfter(10 * 60 * 1000L)
            .addAction(Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_close), "خاموش", stop).build())
            .addAction(Notification.Action.Builder(Icon.createWithResource(c, R.drawable.ic_refresh), "۱۰ دقیقه بعد", snooze).build())
        val n = b.build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        c.getSystemService(NotificationManager::class.java).notify(nid, n)

        // اندروید اجازه نمی‌دهد برنامه‌ی پس‌زمینه خودش صفحه باز کند؛ مگر اینکه کاربر
        // اجازه‌ی «نمایش روی برنامه‌های دیگر» را داده باشد. در آن صورت آلارم روی صفحه می‌آید.
        if (screenPermissionGranted(c)) {
            try {
                c.startActivity(alarmIntent)
            } catch (e: Exception) {
                // اعلان تمام‌صفحه هنوز کار می‌کند
            }
        }
    }

    fun screenPermissionGranted(c: Context): Boolean = Settings.canDrawOverlays(c)

    // اجازه‌ی نمایش تمام‌صفحه روی قفل (اندروید ۱۴ به بالا)
    fun fullScreenAllowed(c: Context): Boolean {
        if (Build.VERSION.SDK_INT < 34) return true
        return c.getSystemService(NotificationManager::class.java).canUseFullScreenIntent()
    }

    fun stop(c: Context, nid: Int) {
        c.getSystemService(NotificationManager::class.java).cancel(nid)
    }

    fun snooze(c: Context, nid: Int, kind: String, ref: String) {
        stop(c, nid)
        val at = System.currentTimeMillis() + SNOOZE_MS
        if (kind == "todo") {
            setExact(c, at, pi(c, 800000 + (nid and 0xFFFF), rIntent(c, ACT_TODO).putExtra("id", ref).putExtra("snooze", true)))
        } else if (kind == "expiry") {
            setExact(c, at, pi(c, 790000, rIntent(c, ACT_EXPIRY).putExtra("snooze", true)))
        }
    }

    fun testNotify(c: Context) {
        postNotify(c, NID_TEST, "اعلان آزمایشی", "اعلان‌ها درست کار می‌کنند ✓", null)
    }

    fun testAlarm(c: Context) {
        postAlarm(c, NID_TEST + 1, "⏰ آلارم آزمایشی", "اگر این صدا را می‌شنوی، آلارم درست کار می‌کند", null, "test", "")
    }
}

// اگر اجازه‌ی نمایش روی صفحه داده نشده، توضیح می‌دهد و تنظیمات را باز می‌کند
fun askAlarmScreenPermission(a: AppCompatActivity, onSkip: (() -> Unit)?) {
    if (Alerts.screenPermissionGranted(a)) {
        onSkip?.invoke()
        return
    }
    MaterialAlertDialogBuilder(a)
        .setTitle("آلارم روی صفحه بیاید؟")
        .setMessage(
            "اندروید بدون اجازه‌ی «نمایش روی برنامه‌های دیگر» فقط یک اعلان نشان می‌دهد و صفحه‌ی آلارم خودش باز نمی‌شود. " +
                "اجازه را بده تا آلارم همان لحظه روی صفحه بیاید."
        )
        .setPositiveButton("باز کردن تنظیمات") { _, _ ->
            a.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + a.packageName)))
        }
        .setNegativeButton("بعدا") { _, _ -> onSkip?.invoke() }
        .show()
}

class AlertReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            Alerts.ACT_EXPIRY -> {
                Alerts.runExpiryCheck(app)
                if (!intent.getBooleanExtra("snooze", false)) Alerts.scheduleExpiry(app)
            }
            Alerts.ACT_TODO -> Alerts.fireTodo(app, intent.getStringExtra("id") ?: "", intent.getBooleanExtra("snooze", false))
            Alerts.ACT_STOP -> Alerts.stop(app, intent.getIntExtra("nid", 0))
            Alerts.ACT_SNOOZE -> Alerts.snooze(
                app, intent.getIntExtra("nid", 0),
                intent.getStringExtra("kind") ?: "", intent.getStringExtra("ref") ?: ""
            )
        }
    }
}

// بعد از روشن شدن مجدد گوشی یا به‌روزرسانی برنامه، آلارم‌ها دوباره ثبت می‌شوند
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Alerts.scheduleAll(context.applicationContext)
    }
}

// صفحه‌ی تمام‌صفحه‌ی آلارم (روی قفل گوشی هم نمایش داده می‌شود)
class AlarmActivity : AppCompatActivity() {

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        recreate()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(
                WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
            )
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        window.statusBarColor = clr(R.color.rz_hero_start)

        val title = intent.getStringExtra("title") ?: "آلارم"
        val text = intent.getStringExtra("text") ?: ""
        val nid = intent.getIntExtra("nid", 0)
        val kind = intent.getStringExtra("kind") ?: ""
        val ref = intent.getStringExtra("ref") ?: ""

        val bg = GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(clr(R.color.rz_hero_start), clr(R.color.rz_hero_end))
        )
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.background = bg
        root.gravity = Gravity.CENTER_HORIZONTAL
        root.setPadding(dp(24), dp(48), dp(24), dp(32))

        val circle = android.widget.FrameLayout(this)
        circle.background = roundBg(withAlpha(Color.WHITE, 0x33), 56)
        val bell = ImageView(this)
        bell.setImageResource(R.drawable.ic_bell)
        bell.imageTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        circle.addView(bell, android.widget.FrameLayout.LayoutParams(dp(56), dp(56), Gravity.CENTER))
        root.addView(circle, lp(dp(112), dp(112)))

        val t = label(R.style.Text_HeadlineSmall, title, Color.WHITE)
        t.gravity = Gravity.CENTER
        root.addView(t, lp(MATCH, WRAP, t = 24))

        val tv = label(R.style.Text_BodyLarge, text, withAlpha(Color.WHITE, 0xEE))
        tv.gravity = Gravity.CENTER
        val sv = ScrollView(this)
        sv.addView(tv)
        root.addView(sv, lp(MATCH, 0, 1f, t = 16, b = 16))

        val stop = filledButton("خاموش کردن")
        stop.backgroundTintList = android.content.res.ColorStateList.valueOf(Color.WHITE)
        stop.setTextColor(clr(R.color.rz_hero_start))
        stop.setOnClickListener {
            Alerts.stop(this, nid)
            finish()
        }
        root.addView(stop, lp(MATCH, dp(60)))

        val snooze = filledButton("۱۰ دقیقه بعد")
        snooze.backgroundTintList = android.content.res.ColorStateList.valueOf(withAlpha(Color.WHITE, 0x33))
        snooze.setTextColor(Color.WHITE)
        snooze.setOnClickListener {
            Alerts.snooze(this, nid, kind, ref)
            finish()
        }
        root.addView(snooze, lp(MATCH, dp(52), t = 12))

        val open = textButton("باز کردن برنامه", 0, Color.WHITE)
        open.setOnClickListener {
            Alerts.stop(this, nid)
            val dest = if (kind == "todo") TodoActivity::class.java else MainActivity::class.java
            val i = Intent(this, dest)
            if (kind != "todo") i.putExtra("soon", true)
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            startActivity(i)
            finish()
        }
        root.addView(open, lp(MATCH, dp(48), t = 4))
        setContentView(root)
    }
}
