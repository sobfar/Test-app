package com.rz.app

import android.Manifest
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.materialswitch.MaterialSwitch
import com.google.android.material.textfield.TextInputLayout
import java.time.LocalDate
import java.util.Locale

// ---------- ساختن بخش‌های صفحه‌ی تنظیمات ----------

// بخش تنظیمات: عنوان + ردیف‌های تمام‌عرض با خط جداکننده (فهرست تخت مثل تنظیمات استاندارد اندروید)
private class Section(val ctx: android.content.Context, parent: LinearLayout, title: String) {
    val inner: LinearLayout
    private var count = 0

    init {
        val p = ctx.pal()
        parent.addView(
            ctx.label(R.style.Text_LabelLarge, title, p.onSurfaceVariant),
            ctx.lp(WRAP, WRAP, t = 24, b = 8, l = 16, r = 16)
        )
        inner = LinearLayout(ctx)
        inner.orientation = LinearLayout.VERTICAL
        inner.setBackgroundColor(p.surfaceContainerLow)
        parent.addView(ctx.divider(), ctx.lp(MATCH, 1))
        parent.addView(inner, ctx.lp(MATCH, WRAP))
        parent.addView(ctx.divider(), ctx.lp(MATCH, 1))
    }

    fun add(v: View) {
        if (count > 0) inner.addView(ctx.divider(), ctx.lp(MATCH, 1, l = 16, r = 16))
        inner.addView(v)
        count++
    }
}

private fun rowBase(ctx: android.content.Context): LinearLayout {
    val r = LinearLayout(ctx)
    r.orientation = LinearLayout.HORIZONTAL
    r.gravity = Gravity.CENTER_VERTICAL
    r.layoutDirection = View.LAYOUT_DIRECTION_RTL
    r.setPadding(ctx.dp(16), ctx.dp(12), ctx.dp(16), ctx.dp(12))
    r.minimumHeight = ctx.dp(56)
    return r
}

private fun textsBox(ctx: android.content.Context, title: String, sub: String?): LinearLayout {
    val p = ctx.pal()
    val t = LinearLayout(ctx)
    t.orientation = LinearLayout.VERTICAL
    t.addView(ctx.label(R.style.Text_BodyLarge, title, p.onSurface))
    if (sub != null) t.addView(ctx.label(R.style.Text_BodySmall, sub, p.onSurfaceVariant), ctx.lp(WRAP, WRAP, t = 2))
    return t
}

private fun switchRow(
    ctx: android.content.Context, title: String, sub: String?, checked: Boolean,
    onChange: (Boolean) -> Unit
): Pair<View, MaterialSwitch> {
    val r = rowBase(ctx)
    val sw = MaterialSwitch(ctx)
    sw.isChecked = checked
    sw.setOnCheckedChangeListener { _, v -> onChange(v) }
    r.addView(textsBox(ctx, title, sub), ctx.lp(0, WRAP, 1f, r = 12))
    r.addView(sw)
    r.setOnClickListener { sw.isChecked = !sw.isChecked }
    return Pair(r, sw)
}

private fun actionRow(
    ctx: android.content.Context, title: String, sub: String?, iconRes: Int,
    danger: Boolean = false, guard: Boolean = false, onClick: () -> Unit
): View {
    val p = ctx.pal()
    val r = rowBase(ctx)
    val tint = if (danger) p.error else p.onSurfaceVariant
    val icon = android.widget.ImageView(ctx)
    icon.setImageResource(iconRes)
    icon.imageTintList = android.content.res.ColorStateList.valueOf(tint)
    r.addView(icon, ctx.lp(ctx.dp(24), ctx.dp(24), r = 16))
    val tb = LinearLayout(ctx)
    tb.orientation = LinearLayout.VERTICAL
    tb.addView(ctx.label(R.style.Text_BodyLarge, title, if (danger) p.error else p.onSurface))
    if (sub != null) tb.addView(ctx.label(R.style.Text_BodySmall, sub, p.onSurfaceVariant), ctx.lp(WRAP, WRAP, t = 2))
    r.addView(tb, ctx.lp(0, WRAP, 1f))
    r.isClickable = true
    r.isFocusable = true
    val attrs = intArrayOf(android.R.attr.selectableItemBackground)
    val ta = ctx.obtainStyledAttributes(attrs)
    r.foreground = ta.getDrawable(0)
    ta.recycle()
    r.setOnClickListener {
        // کارهای حساس اول تایید هویت می‌خواهند (رمز یا اثر انگشت)
        if (guard && ctx is AppCompatActivity) AppLock.require(ctx, title) { onClick() } else onClick()
    }
    return r
}

// ---------- تنظیمات ----------

class SettingsActivity : AppCompatActivity() {

    private val times = mutableListOf<String>()
    private var days = 3
    private var alarmDays = 2
    private var alarmMode = 1
    private lateinit var alarmSw: MaterialSwitch
    private lateinit var enabledSw: MaterialSwitch
    private lateinit var expiredSw: MaterialSwitch
    private lateinit var contSw: MaterialSwitch
    private lateinit var timesGroup: ChipGroup

    private val exportLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) {
                try {
                    contentResolver.openOutputStream(uri)?.use {
                        it.write(exportBackup(this).toByteArray(Charsets.UTF_8))
                    }
                    Toast.makeText(this, "پشتیبان ذخیره شد", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "ذخیره‌ی پشتیبان ناموفق بود", Toast.LENGTH_LONG).show()
                }
            }
        }

    private val importLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val text = contentResolver.openInputStream(uri)?.use {
                        String(it.readBytes(), Charsets.UTF_8)
                    } ?: ""
                    val n = importBackup(this, text)
                    val msg = if (n < 0) "فایل پشتیبان معتبر نیست"
                    else toFa("$n") + " کالای جدید بازیابی شد"
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "خواندن فایل ناموفق بود", Toast.LENGTH_LONG).show()
                }
            }
        }

    private fun fmt(h: Int, m: Int): String = String.format(Locale.US, "%02d:%02d", h, m)

    private fun pickTime(initial: String?, onPick: (String) -> Unit) {
        val p = (initial ?: "09:00").split(":")
        val h = p[0].toIntOrNull() ?: 9
        val m = p.getOrNull(1)?.toIntOrNull() ?: 0
        TimePickerDialog(this, { _, hh, mm -> onPick(fmt(hh, mm)) }, h, m, true).show()
    }

    private fun persist() {
        Prefs.save(this, enabledSw.isChecked, days, times, expiredSw.isChecked, contSw.isChecked)
        Prefs.setAlarm(this, alarmSw.isChecked, alarmDays, alarmMode)
        scheduleReminder(this, false)
    }

    private fun renderTimes() {
        times.sort()
        timesGroup.removeAllViews()
        for (i in times.indices) {
            val t = times[i]
            val c = Chip(this)
            c.text = toFa(t)
            c.isCloseIconVisible = true
            c.setOnClickListener {
                pickTime(t) { nt ->
                    if (nt != t && times.contains(nt)) {
                        Toast.makeText(this, "این ساعت قبلا اضافه شده", Toast.LENGTH_SHORT).show()
                    } else {
                        times[i] = nt
                        renderTimes()
                        persist()
                    }
                }
            }
            c.setOnCloseIconClickListener {
                if (times.size <= 1) {
                    Toast.makeText(this, "حداقل یک ساعت لازم است", Toast.LENGTH_SHORT).show()
                } else {
                    times.removeAt(i)
                    renderTimes()
                    persist()
                }
            }
            timesGroup.addView(c)
        }
        val add = actionChip("+ افزودن ساعت")
        add.setOnClickListener {
            pickTime(null) { nt ->
                if (times.contains(nt)) {
                    Toast.makeText(this, "این ساعت قبلا اضافه شده", Toast.LENGTH_SHORT).show()
                } else {
                    times.add(nt)
                    renderTimes()
                    persist()
                }
            }
        }
        timesGroup.addView(add)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "تنظیمات"
        val p = pal()

        times.addAll(Prefs.times(this))
        days = Prefs.days(this)
        alarmDays = Prefs.alarmDays(this)
        alarmMode = Prefs.alarmMode(this)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(0, 0, 0, dp(32))

        // ----- حساب -----
        val acct = Section(this, box, "حساب و همگام‌سازی")
        if (Session.loggedIn(this)) {
            val head = rowBase(this)
            val name = Session.username(this)
            head.addView(avatar(if (name.isNotEmpty()) name.substring(0, 1) else "?", 48), lp(dp(48), dp(48), r = 16))
            val tb = LinearLayout(this)
            tb.orientation = LinearLayout.VERTICAL
            tb.addView(label(R.style.Text_TitleMedium, name, p.onSurface))
            val host = try {
                java.net.URI(Session.url(this)).host ?: Session.url(this)
            } catch (e: Exception) {
                Session.url(this)
            }
            tb.addView(
                label(R.style.Text_BodySmall, Session.roleFa(Session.role(this)) + "  ·  " + host, p.onSurfaceVariant),
                lp(WRAP, WRAP, t = 2)
            )
            head.addView(tb, lp(0, WRAP, 1f))
            acct.add(head)
            acct.add(actionRow(this, "همگام‌سازی الان", null, R.drawable.ic_sync) {
                SyncEngine.syncAsync(this)
                Toast.makeText(this, "در حال همگام‌سازی...", Toast.LENGTH_SHORT).show()
            })
            if (Session.isServerAdmin(this)) {
                acct.add(actionRow(this, "مدیریت کاربران", "ساخت و محدود کردن دسترسی‌ها", R.drawable.ic_group, guard = true) {
                    startActivity(Intent(this, UsersActivity::class.java))
                })
            }
            acct.add(actionRow(this, "خروج از حساب", null, R.drawable.ic_logout, danger = true, guard = true) {
                MaterialAlertDialogBuilder(this)
                    .setTitle("خروج از حساب")
                    .setItems(
                        arrayOf("خروج و نگه داشتن داده‌ها روی این گوشی", "خروج و پاک کردن داده‌های این گوشی")
                    ) { _, i ->
                        scheduleSync(this, false)
                        if (i == 0) {
                            Session.logout(this, true)
                            finish()
                        } else {
                            Store.clearAll(this)
                            Session.logout(this, false)
                            val go = Intent(this, LoginActivity::class.java)
                            go.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                            startActivity(go)
                        }
                    }
                    .setNegativeButton("لغو", null)
                    .show()
            })
        } else {
            acct.add(actionRow(this, "حالت محلی", "داده‌ها فقط روی همین گوشی هستند. برای کار گروهی وارد سرور شو.", R.drawable.ic_person, guard = true) {
                startActivity(Intent(this, LoginActivity::class.java))
            })
        }

        // ----- ظاهر -----
        val look = Section(this, box, "ظاهر برنامه")
        val themeRow = rowBase(this)
        val themeGroup = ChipGroup(this)
        themeGroup.isSingleSelection = true
        themeGroup.isSelectionRequired = true
        themeGroup.chipSpacingHorizontal = dp(8)
        val themeChips = ArrayList<Chip>()
        for ((i, n) in listOf("مثل گوشی", "روشن", "تیره").withIndex()) {
            val c = filterChip(n)
            c.id = View.generateViewId()
            c.setOnClickListener {
                if (i != Prefs.theme(this)) {
                    Prefs.setTheme(this, i)
                    applyTheme(this)
                }
            }
            themeChips.add(c)
            themeGroup.addView(c)
        }
        themeGroup.check(themeChips[Prefs.theme(this).coerceIn(0, 2)].id)
        themeRow.addView(themeGroup)
        look.add(themeRow)

        // ----- اسکن -----
        val scan = Section(this, box, "بارکد")
        val cont = switchRow(this, "اسکن پشت‌سرهم", "بعد از ذخیره‌ی هر کالا، دوربین دوباره باز شود", Prefs.continuous(this)) { persist() }
        contSw = cont.second
        scan.add(cont.first)
        scan.add(actionRow(this, "بارکدها و اسم‌ها", "مشاهده و ویرایش بارکدهای ثبت‌شده", R.drawable.ic_barcode) {
            startActivity(Intent(this, BarcodesActivity::class.java))
        })

        // ----- اعلان و آلارم -----
        val notif = Section(this, box, "اعلان و آلارم")
        val en = switchRow(this, "اعلان و آلارم روزانه", "سر ساعت‌های پایین، کالاهای نزدیک انقضا بررسی می‌شوند", Prefs.enabled(this)) { persist() }
        enabledSw = en.second
        notif.add(en.first)

        fun stepperRow(title: String, sub: String, initial: Int, max: Int, onChange: (Int) -> Unit): View {
            val row = rowBase(this)
            row.addView(textsBox(this, title, sub), lp(0, WRAP, 1f))
            var v = initial
            val num = label(R.style.Text_TitleMedium, toFa("$v"), p.onSurface)
            num.gravity = Gravity.CENTER
            val minus = iconButton(R.drawable.ic_remove, p.secondaryContainer, p.onSecondaryContainer, 40, "کم")
            val plus = iconButton(R.drawable.ic_add, p.secondaryContainer, p.onSecondaryContainer, 40, "زیاد")
            minus.setOnClickListener {
                if (v > 0) {
                    v--
                    num.text = toFa("$v")
                    onChange(v)
                }
            }
            plus.setOnClickListener {
                if (v < max) {
                    v++
                    num.text = toFa("$v")
                    onChange(v)
                }
            }
            row.addView(minus)
            row.addView(num, lp(dp(48), WRAP))
            row.addView(plus)
            return row
        }

        notif.add(stepperRow("اعلان از چند روز مانده به انقضا", "پیش‌فرض ۳ روز", days, 365) {
            days = it
            persist()
        })

        val al = switchRow(
            this, "آلارم برای کالاهای خیلی نزدیک به انقضا",
            "هر روز سر ساعت‌های پایین، تا وقتی کالا مصرف یا حذف نشده", Prefs.alarmEnabled(this)
        ) { persist() }
        alarmSw = al.second
        notif.add(al.first)

        notif.add(stepperRow("آلارم از چند روز مانده", "پیش‌فرض ۲ روز؛ ۰ یعنی فقط روز آخر و منقضی‌ها", alarmDays, 30) {
            alarmDays = it
            persist()
        })

        val modeBox = LinearLayout(this)
        modeBox.orientation = LinearLayout.VERTICAL
        modeBox.setPadding(dp(16), dp(12), dp(16), dp(12))
        modeBox.addView(label(R.style.Text_BodyLarge, "نوع هشدار برای کالاهای فوری", p.onSurface))
        val modeGroup = ChipGroup(this)
        modeGroup.isSingleSelection = true
        modeGroup.isSelectionRequired = true
        modeGroup.chipSpacingHorizontal = dp(8)
        val modeChips = ArrayList<Chip>()
        for ((i, n) in listOf("فقط اعلان", "فقط آلارم", "آلارم و اعلان").withIndex()) {
            val c = filterChip(n)
            c.id = View.generateViewId()
            c.setOnClickListener {
                alarmMode = i
                persist()
            }
            modeChips.add(c)
            modeGroup.addView(c)
        }
        modeGroup.check(modeChips[alarmMode.coerceIn(0, 2)].id)
        modeBox.addView(modeGroup, lp(MATCH, WRAP, t = 8))
        notif.add(modeBox)

        val ex = switchRow(this, "کالاهای منقضی‌شده هم هشدار بگیرند", null, Prefs.expired(this)) { persist() }
        expiredSw = ex.second
        notif.add(ex.first)

        val timesBox = LinearLayout(this)
        timesBox.orientation = LinearLayout.VERTICAL
        timesBox.setPadding(dp(16), dp(12), dp(16), dp(12))
        timesBox.addView(label(R.style.Text_BodyLarge, "ساعت‌های هشدار در روز", p.onSurface))
        timesGroup = ChipGroup(this)
        timesGroup.chipSpacingHorizontal = dp(8)
        timesBox.addView(timesGroup, lp(MATCH, WRAP, t = 8))
        notif.add(timesBox)
        renderTimes()

        fun notifOk(): Boolean {
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
                Toast.makeText(this, "اجازه‌ی اعلان را بده و دوباره امتحان کن", Toast.LENGTH_LONG).show()
                return false
            }
            return true
        }
        notif.add(actionRow(this, "تست اعلان", "همین الان یک اعلان می‌فرستد", R.drawable.ic_bell) {
            if (notifOk()) Alerts.testNotify(this)
        })
        notif.add(actionRow(this, "تست آلارم", "با صدای آلارم؛ برای خاموش کردنش «خاموش» را بزن", R.drawable.ic_bell) {
            if (notifOk()) {
                if (Alerts.screenPermissionGranted(this)) Alerts.testAlarm(this)
                else askAlarmScreenPermission(this) { Alerts.testAlarm(this) }
            }
        })

        // ----- تضمین کارکرد آلارم -----
        val reliab = Section(this, box, "تضمین کارکرد آلارم")
        reliab.add(actionRow(
            this, "اجازه‌ی آلارم دقیق",
            if (Alerts.exactAllowed(this)) "فعال است ✓" else "غیرفعال؛ بزن تا تنظیمات باز شود",
            R.drawable.ic_check
        ) {
            if (Build.VERSION.SDK_INT >= 31 && !Alerts.exactAllowed(this)) {
                startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
            } else {
                Toast.makeText(this, "این اجازه فعال است", Toast.LENGTH_SHORT).show()
            }
        })
        reliab.add(actionRow(
            this, "فعالیت بدون محدودیت باتری",
            "بعضی گوشی‌ها (شیائومی، سامسونگ، ...) برنامه را می‌بندند و آلارم نمی‌رسد؛ اینجا Rz را «بدون محدودیت» کن",
            R.drawable.ic_refresh
        ) {
            startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
        })
        reliab.add(actionRow(
            this, "نمایش آلارم روی صفحه",
            if (Alerts.screenPermissionGranted(this)) "فعال است ✓"
            else "غیرفعال؛ بدون آن صفحه‌ی آلارم خودش باز نمی‌شود. بزن و «نمایش روی برنامه‌های دیگر» را روشن کن",
            R.drawable.ic_bell
        ) {
            if (Alerts.screenPermissionGranted(this)) {
                Toast.makeText(this, "این اجازه فعال است", Toast.LENGTH_SHORT).show()
            } else {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            }
        })
        if (Build.VERSION.SDK_INT >= 34) {
            reliab.add(actionRow(
                this, "نمایش تمام‌صفحه روی قفل گوشی",
                if (Alerts.fullScreenAllowed(this)) "فعال است ✓" else "غیرفعال؛ بزن و اجازه را بده",
                R.drawable.ic_lock
            ) {
                startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.parse("package:$packageName")))
            })
        }
        reliab.add(actionRow(
            this, "گوشی شیائومی، اوپو، ویوو یا سامسونگ؟",
            "تو تنظیمات برنامه، «نمایش پنجره‌های بازشو در پس‌زمینه» و «نمایش در صفحه‌ی قفل» را هم روشن کن و «شروع خودکار» را بده",
            R.drawable.ic_settings
        ) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })
        reliab.add(actionRow(this, "صدا و رفتار آلارم", "تنظیمات اعلان سیستم برای کانال «آلارم»", R.drawable.ic_settings) {
            val i = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            i.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
            i.putExtra(Settings.EXTRA_CHANNEL_ID, Alerts.CH_ALARM)
            startActivity(i)
        })

        // ----- امنیت -----
        val sec = Section(this, box, "امنیت")
        sec.add(actionRow(
            this, "رمز تنظیمات حساب",
            if (AppLock.hasPin(this)) "تغییر رمز" else "هنوز تعیین نشده؛ اولین بار که کار حساسی بزنی پرسیده می‌شود",
            R.drawable.ic_lock
        ) {
            if (AppLock.hasPin(this)) AppLock.changePin(this) { recreate() }
            else AppLock.require(this, "تعیین رمز") { recreate() }
        })
        if (AppLock.biometricAvailable(this)) {
            sec.add(actionRow(
                this, "ورود با اثر انگشت یا قفل زیستی",
                if (AppLock.bioEnabled(this)) "روشن؛ برای خاموش کردن بزن" else "خاموش؛ برای روشن کردن بزن",
                R.drawable.ic_check, guard = true
            ) {
                AppLock.setBio(this, !AppLock.bioEnabled(this))
                recreate()
            })
        } else {
            sec.add(actionRow(this, "اثر انگشت", "این گوشی اثر انگشت یا قفل زیستی فعال ندارد؛ فقط رمز برنامه کار می‌کند", R.drawable.ic_check) { })
        }

        // ----- داده‌ها -----
        val data = Section(this, box, "داده‌ها")
        data.add(actionRow(this, "ذخیره‌ی پشتیبان", "خروجی فایل. اطلاعات فقط روی همین گوشی است؛ فایل را جای امنی نگه دار.", R.drawable.ic_backup, guard = true) {
            exportLauncher.launch("rz-backup-" + LocalDate.now() + ".json")
        })
        data.add(actionRow(this, "بازیابی از فایل پشتیبان", null, R.drawable.ic_copy, guard = true) {
            if (Session.canEdit(this)) importLauncher.launch(arrayOf("*/*"))
            else Toast.makeText(this, "حساب «ناظر» اجازه‌ی بازیابی ندارد", Toast.LENGTH_SHORT).show()
        })

        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        setContentView(withBottomNav(3, scroll))
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }
}

// ---------- تقویم انقضا ----------

class CalendarActivity : AppCompatActivity() {

    private var jy = 0
    private var jm = 0
    private var selDay = 0
    private lateinit var monthTitle: TextView
    private lateinit var gridBox: LinearLayout
    private lateinit var agendaBox: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "تقویم انقضا"
        val p = pal()

        val t = LocalDate.now()
        val j = Jalali.g2j(t.year, t.monthValue, t.dayOfMonth)
        jy = j[0]
        jm = j[1]

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(16), dp(8), dp(16), dp(32))

        // سال قبل / ماه قبل / عنوان (با لمس: انتخاب سال و ماه) / ماه بعد / سال بعد
        val nav = LinearLayout(this)
        nav.orientation = LinearLayout.HORIZONTAL
        nav.gravity = Gravity.CENTER_VERTICAL
        fun navBtn(icon: Int, desc: String, tonal: Boolean): android.widget.ImageButton =
            iconButton(icon, if (tonal) p.secondaryContainer else p.surfaceContainerHigh, p.onSecondaryContainer, 40, desc)
        val yPrev = navBtn(R.drawable.ic_double_right, "سال قبل", false)
        val mPrev = navBtn(R.drawable.ic_chevron_right, "ماه قبل", true)
        val mNext = navBtn(R.drawable.ic_chevron_left, "ماه بعد", true)
        val yNext = navBtn(R.drawable.ic_double_left, "سال بعد", false)
        monthTitle = label(R.style.Text_TitleMedium, "", p.onSurface)
        monthTitle.gravity = Gravity.CENTER
        monthTitle.isClickable = true
        monthTitle.setPadding(dp(4), dp(8), dp(4), dp(8))
        yPrev.setOnClickListener {
            jy -= 1
            selDay = 0
            render()
        }
        yNext.setOnClickListener {
            jy += 1
            selDay = 0
            render()
        }
        mPrev.setOnClickListener {
            jm -= 1
            if (jm < 1) {
                jm = 12
                jy -= 1
            }
            selDay = 0
            render()
        }
        mNext.setOnClickListener {
            jm += 1
            if (jm > 12) {
                jm = 1
                jy += 1
            }
            selDay = 0
            render()
        }
        monthTitle.setOnClickListener { pickMonthYear() }
        nav.addView(yPrev, lp(dp(40), dp(40), r = 4))
        nav.addView(mPrev, lp(dp(40), dp(40)))
        nav.addView(monthTitle, lp(0, WRAP, 1f))
        nav.addView(mNext, lp(dp(40), dp(40)))
        nav.addView(yNext, lp(dp(40), dp(40), l = 4))
        box.addView(nav)

        val gridCard = card(p.surfaceContainerLow, 12)
        gridBox = LinearLayout(this)
        gridBox.orientation = LinearLayout.VERTICAL
        gridBox.setPadding(dp(8), dp(8), dp(8), dp(8))
        gridCard.addView(gridBox)
        box.addView(gridCard, lp(MATCH, WRAP, t = 12))

        agendaBox = LinearLayout(this)
        agendaBox.orientation = LinearLayout.VERTICAL
        box.addView(agendaBox, lp(MATCH, WRAP, t = 8))

        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        setContentView(withBottomNav(2, scroll))
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    // انتخاب مستقیم سال و ماه
    private fun pickMonthYear() {
        val p = pal()
        val yearP = android.widget.NumberPicker(this)
        yearP.minValue = jy - 80
        yearP.maxValue = jy + 80
        yearP.value = jy
        yearP.wrapSelectorWheel = false
        val monthP = android.widget.NumberPicker(this)
        monthP.minValue = 1
        monthP.maxValue = 12
        monthP.value = jm
        monthP.displayedValues = MONTHS.toTypedArray()
        fun col(caption: String, np: android.widget.NumberPicker): LinearLayout {
            val c = LinearLayout(this)
            c.orientation = LinearLayout.VERTICAL
            c.gravity = Gravity.CENTER_HORIZONTAL
            c.addView(label(R.style.Text_LabelLarge, caption, p.onSurfaceVariant))
            c.addView(np)
            return c
        }
        val box = LinearLayout(this)
        box.orientation = LinearLayout.HORIZONTAL
        box.layoutDirection = View.LAYOUT_DIRECTION_LTR
        box.gravity = Gravity.CENTER
        box.setPadding(dp(16), dp(16), dp(16), 0)
        box.addView(col("سال", yearP), lp(0, WRAP, 1f))
        box.addView(col("ماه", monthP), lp(0, WRAP, 1f))
        MaterialAlertDialogBuilder(this)
            .setTitle("رفتن به سال و ماه")
            .setView(box)
            .setPositiveButton("برو") { _, _ ->
                jy = yearP.value
                jm = monthP.value
                selDay = 0
                render()
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun render() {
        val p = pal()
        val all = Store.load(this)
        val byDay = HashMap<Int, MutableList<Item>>()
        for (item in all) {
            val d = LocalDate.parse(item.date)
            val j = Jalali.g2j(d.year, d.monthValue, d.dayOfMonth)
            if (j[0] == jy && j[1] == jm) byDay.getOrPut(j[2]) { mutableListOf() }.add(item)
        }
        monthTitle.text = MONTHS[jm - 1] + " " + toFa("$jy")

        val len = monthLen(jy, jm)
        val g = Jalali.j2g(jy, jm, 1)
        val first = (LocalDate.of(g[0], g[1], g[2]).dayOfWeek.value + 1) % 7
        val today = LocalDate.now()
        val tj = Jalali.g2j(today.year, today.monthValue, today.dayOfMonth)

        gridBox.removeAllViews()
        val names = listOf("ش", "ی", "د", "س", "چ", "پ", "ج")
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.layoutDirection = View.LAYOUT_DIRECTION_RTL
        for (n in names) {
            val tv = label(R.style.Text_LabelMedium, n, p.onSurfaceVariant)
            tv.gravity = Gravity.CENTER
            head.addView(tv, lp(0, dp(32), 1f))
        }
        gridBox.addView(head)

        var day = 1 - first
        while (day <= len) {
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL
            for (c in 0..6) {
                val cellLp = lp(0, dp(52), 1f, 2, 2, 2, 2)
                if (day in 1..len) {
                    val d = day
                    val list = byDay[d]
                    val cnt = list?.size ?: 0
                    val isToday = (jy == tj[0] && jm == tj[1] && d == tj[2])
                    val selected = (selDay == d)
                    // سلول روز: عدد + نقطه‌های وضعیت (قرمز منقضی، کهربایی نزدیک، سبز سالم)
                    val warn = Prefs.days(this)
                    val kinds = (list ?: emptyList<Item>()).map {
                        val dl = daysLeft(it)
                        if (dl < 0) 2 else if (dl <= warn) 1 else 0
                    }.distinct().sortedDescending()
                    val cell = LinearLayout(this)
                    cell.orientation = LinearLayout.VERTICAL
                    cell.gravity = Gravity.CENTER
                    val numColor = if (selected) p.onPrimary else p.onSurface
                    val num = label(if (selected || isToday) R.style.Text_LabelLarge else R.style.Text_BodyMedium, toFa("$d"), numColor)
                    num.gravity = Gravity.CENTER
                    cell.addView(num)
                    val dots = LinearLayout(this)
                    dots.orientation = LinearLayout.HORIZONTAL
                    dots.gravity = Gravity.CENTER
                    for (k in kinds.take(3)) {
                        val dot = View(this)
                        val col = if (selected) p.onPrimary else when (k) {
                            2 -> p.error
                            1 -> p.warning
                            else -> p.success
                        }
                        dot.background = roundBg(col, 3)
                        dots.addView(dot, lp(dp(6), dp(6), l = 1, r = 1))
                    }
                    cell.addView(dots, lp(WRAP, dp(6), t = 3))
                    val bg = GradientDrawable()
                    bg.cornerRadius = dp(12).toFloat()
                    if (selected) bg.setColor(p.primary) else bg.setColor(Color.TRANSPARENT)
                    if (isToday && !selected) bg.setStroke(dp(1), p.primary)
                    cell.background = bg
                    cell.setOnClickListener {
                        selDay = if (selDay == d) 0 else d
                        render()
                    }
                    row.addView(cell, cellLp)
                } else {
                    row.addView(View(this), cellLp)
                }
                day++
            }
            gridBox.addView(row)
        }

        // فهرست کالاها
        agendaBox.removeAllViews()
        val keys = if (selDay > 0) listOf(selDay).filter { byDay.containsKey(it) } else byDay.keys.sorted()
        if (keys.isEmpty()) {
            val msg = if (selDay > 0) "در این روز کالایی منقضی نمی‌شود" else "کالایی در این ماه منقضی نمی‌شود"
            val tv = label(R.style.Text_BodyMedium, msg, p.onSurfaceVariant)
            tv.gravity = Gravity.CENTER
            agendaBox.addView(tv, lp(MATCH, WRAP, t = 24))
            return
        }
        for (k in keys) {
            agendaBox.addView(
                label(R.style.Text_LabelLarge, toFa("$k") + " " + MONTHS[jm - 1] + " " + toFa("$jy"), p.onSurfaceVariant),
                lp(WRAP, WRAP, t = 16, b = 8, l = 4)
            )
            val card = card(p.surfaceContainerLow, 12)
            val inner = LinearLayout(this)
            inner.orientation = LinearLayout.VERTICAL
            for ((i, it) in byDay[k]!!.withIndex()) {
                if (i > 0) inner.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
                val r = rowBase(this)
                val dl = daysLeft(it)
                val colors = statusColors(dl, Prefs.days(this))
                val dot = View(this)
                dot.background = roundBg(colors.first, 6)
                r.addView(dot, lp(dp(12), dp(12), r = 12))
                val tb = LinearLayout(this)
                tb.orientation = LinearLayout.VERTICAL
                tb.addView(label(R.style.Text_BodyLarge, it.name + (if (it.qty > 1) "  ×" + toFa("${it.qty}") else ""), p.onSurface))
                tb.addView(label(R.style.Text_BodySmall, catLabel(it.cat) + "  ·  " + statusText(dl), p.onSurfaceVariant), lp(WRAP, WRAP, t = 2))
                r.addView(tb, lp(0, WRAP, 1f))
                inner.addView(r)
            }
            card.addView(inner)
            agendaBox.addView(card, lp(MATCH, WRAP))
        }
    }
}

// ---------- بارکدهای ثبت‌شده ----------

class BarcodesActivity : AppCompatActivity() {

    private lateinit var listBox: LinearLayout
    private lateinit var addFab: ExtendedFloatingActionButton
    private var onScanned: ((String) -> Unit)? = null

    private val scanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val code = r.data?.getStringExtra("code")
            val cb = onScanned
            onScanned = null
            if (r.resultCode == RESULT_OK && code != null && cb != null) cb(code)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "بارکدها و اسم‌ها"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val p = pal()

        val frame = FrameLayout(this)
        frame.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(8), dp(16), dp(100))
        box.addView(
            label(R.style.Text_BodyMedium, "اسم هر بارکد را اینجا ببین و ویرایش کن. دفعه‌ی بعد که اسکنش کنی، همین اسم پر می‌شود.", p.onSurfaceVariant),
            lp(MATCH, WRAP, b = 8)
        )
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        box.addView(listBox, lp(MATCH, WRAP))

        val scroll = ScrollView(this)
        scroll.addView(box)
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        addFab = ExtendedFloatingActionButton(this)
        addFab.text = "بارکد جدید"
        addFab.icon = ContextCompat.getDrawable(this, R.drawable.ic_add)
        addFab.setOnClickListener { showEdit(null) }
        addFab.visibility = if (Session.canEdit(this)) View.VISIBLE else View.GONE
        val fl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END)
        fl.setMargins(dp(16), dp(16), dp(16), dp(20))
        frame.addView(addFab, fl)
        setContentView(frame)
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun refresh() {
        val p = pal()
        Store.syncReg(this, Store.load(this))
        listBox.removeAllViews()
        val regs = Store.loadReg(this).sortedBy { it.name }
        if (regs.isEmpty()) {
            val tv = label(R.style.Text_BodyMedium, "هنوز بارکدی ثبت نشده", p.onSurfaceVariant)
            tv.gravity = Gravity.CENTER
            listBox.addView(tv, lp(MATCH, WRAP, t = 48))
            return
        }
        val canEdit = Session.canEdit(this)
        for (reg in regs) {
            val card = card(p.surfaceContainerLow, 12)
            card.isClickable = canEdit
            card.isFocusable = canEdit
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(16), dp(12), dp(12), dp(12))
            val tb = LinearLayout(this)
            tb.orientation = LinearLayout.VERTICAL
            tb.addView(label(R.style.Text_TitleMedium, reg.name, p.onSurface))
            val code = label(R.style.Text_BodySmall, reg.barcode, p.onSurfaceVariant)
            code.textDirection = View.TEXT_DIRECTION_LTR
            tb.addView(code, lp(WRAP, WRAP, t = 2))
            tb.addView(catTag(reg.cat), lp(WRAP, WRAP, t = 6))
            row.addView(tb, lp(0, WRAP, 1f))
            if (canEdit) {
                val edit = iconButton(R.drawable.ic_edit, p.secondaryContainer, p.onSecondaryContainer, 40, "ویرایش")
                row.addView(edit)
                edit.setOnClickListener { showEdit(reg) }
                card.setOnClickListener { showEdit(reg) }
            }
            card.addView(row)
            listBox.addView(card, lp(MATCH, WRAP, t = 4, b = 4))
        }
    }

    // خطا یا null
    private fun saveEdit(old: Reg?, bc: String, name: String, cat: String): String? {
        val regs = Store.loadReg(this)
        if (regs.any { it.barcode == bc && it.barcode != old?.barcode }) {
            return "این بارکد قبلا ثبت شده"
        }
        if (old == null) {
            regs.add(Reg(bc, name, cat))
        } else {
            val i = regs.indexOfFirst { it.barcode == old.barcode }
            if (i >= 0) regs[i] = Reg(bc, name, cat) else regs.add(Reg(bc, name, cat))
        }
        Store.saveReg(this, regs)
        if (old != null) {
            val its = Store.load(this)
            var changed = false
            for (k in its.indices) {
                if (its[k].barcode == old.barcode) {
                    its[k] = its[k].copy(barcode = bc, name = name)
                    changed = true
                }
            }
            if (changed) Store.save(this, its)
        }
        return null
    }

    private fun showEdit(old: Reg?) {
        if (!Session.canEdit(this)) return
        val p = pal()
        val dlg = BottomSheetDialog(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(20), dp(8), dp(20), dp(20))

        box.addView(
            label(R.style.Text_TitleLarge, if (old == null) "بارکد جدید" else "ویرایش بارکد", p.onSurface),
            lp(MATCH, dp(48))
        )
        val err = ErrorBanner(this)
        box.addView(err.view, lp(MATCH, WRAP, t = 4, b = 4))

        val bcF = textField("بارکد", ltr = true)
        bcF.et.setText(old?.barcode ?: "")
        bcF.til.endIconMode = TextInputLayout.END_ICON_CUSTOM
        bcF.til.setEndIconDrawable(R.drawable.ic_camera)
        bcF.til.endIconContentDescription = "اسکن بارکد"
        bcF.til.setEndIconOnClickListener {
            onScanned = { code -> bcF.et.setText(code) }
            scanLauncher.launch(Intent(this, ScanActivity::class.java))
        }
        if (old != null && !Session.canDelete(this)) {
            // ثبت‌کننده فقط اسم و دسته را عوض می‌کند، نه خود بارکد را
            bcF.et.isEnabled = false
            bcF.til.isEnabled = false
        }
        box.addView(bcF.til, lp(MATCH, WRAP, t = 8))

        val nameF = textField("اسم کالا")
        nameF.et.setText(old?.name ?: "")
        box.addView(nameF.til, lp(MATCH, WRAP, t = 12))

        val picker = CategoryPicker(this, old?.cat ?: DEFAULT_CAT)
        box.addView(picker.view, lp(MATCH, WRAP))

        val save = filledButton("ذخیره", R.drawable.ic_check)
        val cancel = outlinedButton("لغو")
        cancel.setOnClickListener { dlg.dismiss() }
        val btns = LinearLayout(this)
        btns.orientation = LinearLayout.HORIZONTAL
        btns.addView(save, lp(0, dp(52), 2f, r = 6))
        btns.addView(cancel, lp(0, dp(52), 1f, l = 6))
        box.addView(btns, lp(MATCH, WRAP, t = 24))

        save.setOnClickListener {
            val bc = normDigits(bcF.et.text.toString()).trim()
            val n = nameF.et.text.toString().trim()
            if (bc.isEmpty()) {
                err.show("بارکد را وارد کن")
                return@setOnClickListener
            }
            if (n.isEmpty()) {
                err.show("اسم کالا را وارد کن")
                return@setOnClickListener
            }
            val e = saveEdit(old, bc, n, picker.value)
            if (e != null) {
                err.show(e)
                return@setOnClickListener
            }
            refresh()
            dlg.dismiss()
        }

        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        dlg.setContentView(scroll)
        dlg.behavior.state = BottomSheetBehavior.STATE_EXPANDED
        dlg.behavior.skipCollapsed = true
        dlg.window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dlg.show()
    }
}
