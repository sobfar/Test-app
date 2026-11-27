package com.example.pantryfa

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

class PrefsKV(c: Context) : KV {
    private val sp = c.applicationContext.getSharedPreferences("pantry", Context.MODE_PRIVATE)
    override fun get(key: String): String? = sp.getString(key, null)
    override fun put(key: String, value: String) {
        sp.edit().putString(key, value).apply()
    }
}

// حساب کاربری و تنظیمات اتصال به سرور
object Session {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("session", Context.MODE_PRIVATE)

    fun loggedIn(c: Context): Boolean = (sp(c).getString("token", "") ?: "").isNotEmpty()
    fun configured(c: Context): Boolean = loggedIn(c) || sp(c).getBoolean("local", false)
    fun url(c: Context): String = sp(c).getString("url", "") ?: ""
    fun token(c: Context): String = sp(c).getString("token", "") ?: ""
    fun username(c: Context): String = sp(c).getString("username", "") ?: ""

    // در حالت محلی (بدون سرور) کاربر همه‌ی دسترسی‌ها را دارد
    fun role(c: Context): String = if (loggedIn(c)) (sp(c).getString("role", "viewer") ?: "viewer") else "admin"
    fun canEdit(c: Context): Boolean = role(c) == "admin" || role(c) == "editor"
    fun canDelete(c: Context): Boolean = role(c) == "admin"
    fun isServerAdmin(c: Context): Boolean = loggedIn(c) && role(c) == "admin"

    fun roleFa(role: String): String = when (role) {
        "admin" -> "مدیر"
        "editor" -> "ثبت‌کننده"
        else -> "ناظر"
    }

    fun login(c: Context, url: String, token: String, username: String, role: String) {
        sp(c).edit().putString("url", url).putString("token", token).putString("username", username)
            .putString("role", role).putLong("since", 0L).putLong("lastOk", 0L)
            .putBoolean("local", false).putBoolean("invalid", false).apply()
    }

    fun chooseLocal(c: Context) {
        sp(c).edit().putBoolean("local", true).apply()
    }

    // خروج: اطلاعات حساب پاک می‌شود. keepLocal=true یعنی برنامه در حالت محلی ادامه می‌دهد
    fun logout(c: Context, keepLocal: Boolean) {
        sp(c).edit().putString("token", "").putString("username", "").putString("role", "")
            .putLong("since", 0L).putLong("lastOk", 0L).putBoolean("invalid", false)
            .putBoolean("local", keepLocal).apply()
    }

    fun setRole(c: Context, role: String, username: String) {
        sp(c).edit().putString("role", role).putString("username", username).apply()
    }

    fun lastOk(c: Context): Long = sp(c).getLong("lastOk", 0L)
    fun setLastOk(c: Context, t: Long) {
        sp(c).edit().putLong("lastOk", t).apply()
    }

    fun invalid(c: Context): Boolean = sp(c).getBoolean("invalid", false)
    fun setInvalid(c: Context, v: Boolean) {
        sp(c).edit().putBoolean("invalid", v).apply()
    }

    fun config(c: Context): SyncConfig {
        val app = c.applicationContext
        return object : SyncConfig {
            override var baseUrl: String
                get() = Session.url(app)
                set(v) {
                    sp(app).edit().putString("url", v).apply()
                }
            override var token: String
                get() = Session.token(app)
                set(v) {
                    sp(app).edit().putString("token", v).apply()
                }
            override var since: Long
                get() = sp(app).getLong("since", 0L)
                set(v) {
                    sp(app).edit().putLong("since", v).apply()
                }
        }
    }
}

// اجرای همگام‌سازی: شبکه روی نخ پس‌زمینه، تغییر پایگاه محلی فقط روی نخ اصلی
object SyncEngine {
    private val running = AtomicBoolean(false)
    @Volatile
    private var again = false
    private val exec = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())

    @Volatile
    var lastFailed = false

    // روی نخ اصلی صدا زده می‌شود
    var onFinished: ((SyncResult) -> Unit)? = null

    fun mainRun(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
            return
        }
        val latch = CountDownLatch(1)
        main.post {
            try {
                block()
            } finally {
                latch.countDown()
            }
        }
        latch.await(30, TimeUnit.SECONDS)
    }

    // صدا زدن از نخ پس‌زمینه (مثلا WorkManager). اگر همگام‌سازی دیگری در جریان باشد، null برمی‌گرداند
    fun syncBlocking(c: Context): SyncResult? {
        val app = c.applicationContext
        if (!Session.loggedIn(app)) return null
        if (!running.compareAndSet(false, true)) {
            again = true
            return null
        }
        var res: SyncResult? = null
        try {
            val db = LocalDb(PrefsKV(app))
            res = Syncer(db, Session.config(app)) { mainRun(it) }.sync()
        } catch (e: Exception) {
            res = SyncResult(false, message = e.message ?: "error")
        } finally {
            running.set(false)
        }
        val r = res
        main.post { finish(app, r) }
        if (again) {
            again = false
            requestSoon(app, 500)
        }
        return r
    }

    private fun finish(app: Context, r: SyncResult) {
        if (r.ok) {
            lastFailed = false
            Session.setLastOk(app, System.currentTimeMillis())
            Session.setInvalid(app, false)
            if (r.role != null && r.username != null) Session.setRole(app, r.role, r.username)
            updateWidgets(app)
        } else {
            lastFailed = true
            if (r.auth) Session.setInvalid(app, true)
        }
        onFinished?.invoke(r)
    }

    fun syncAsync(c: Context) {
        val app = c.applicationContext
        if (!Session.loggedIn(app)) return
        exec.execute { syncBlocking(app) }
    }

    private var soonRunnable: Runnable? = null

    // بعد از هر تغییر محلی، با کمی تاخیر همگام‌سازی می‌شود
    fun requestSoon(c: Context, delayMs: Long = 1500) {
        val app = c.applicationContext
        if (!Session.loggedIn(app)) return
        soonRunnable?.let { main.removeCallbacks(it) }
        val r = Runnable { syncAsync(app) }
        soonRunnable = r
        main.postDelayed(r, delayMs)
    }
}

class SyncWorker(ctx: Context, params: WorkerParameters) : Worker(ctx, params) {
    override fun doWork(): Result {
        try {
            SyncEngine.syncBlocking(applicationContext)
        } catch (e: Exception) {
            // دفعه‌ی بعد دوباره امتحان می‌شود
        }
        return Result.success()
    }
}

// همگام‌سازی دوره‌ای (هر ۱۵ دقیقه، فقط وقتی اینترنت هست)
fun scheduleSync(c: Context, enable: Boolean) {
    val wm = WorkManager.getInstance(c)
    if (!enable) {
        wm.cancelUniqueWork("sync")
        return
    }
    val req = PeriodicWorkRequest.Builder(SyncWorker::class.java, 15, TimeUnit.MINUTES)
        .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
        .build()
    wm.enqueueUniquePeriodicWork("sync", ExistingPeriodicWorkPolicy.KEEP, req)
}
