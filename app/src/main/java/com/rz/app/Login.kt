package com.rz.app

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.PersistableBundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.progressindicator.LinearProgressIndicator
import com.google.android.material.textfield.TextInputLayout
import org.json.JSONObject

// ---------- صفحه‌ی ورود ----------
class LoginActivity : AppCompatActivity() {

    private lateinit var urlF: Field
    private lateinit var codeF: Field
    private lateinit var err: ErrorBanner
    private lateinit var loginBtn: MaterialButton
    private lateinit var progress: LinearProgressIndicator
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "ورود"
        // جلوگیری از اسکرین‌شات و نمایش در لیست برنامه‌های اخیر (کد دسترسی روی این صفحه تایپ می‌شود)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        val p = pal()
        window.statusBarColor = clr(R.color.rz_login_bg)
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            resources.getBoolean(R.bool.rz_light_bars)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.gravity = Gravity.CENTER_HORIZONTAL
        box.setPadding(dp(24), dp(56), dp(24), dp(24))

        // ----- هویت برنامه -----
        val logo = FrameLayout(this)
        logo.background = roundBg(p.primary, 18)
        val logoIcon = ImageView(this)
        logoIcon.setImageResource(R.drawable.ic_barcode)
        logoIcon.imageTintList = android.content.res.ColorStateList.valueOf(p.onPrimary)
        logo.addView(logoIcon, FrameLayout.LayoutParams(dp(40), dp(40), Gravity.CENTER))
        box.addView(logo, lp(dp(72), dp(72)))
        val name = label(R.style.Text_HeadlineMedium, "Rz", p.onSurface)
        name.gravity = Gravity.CENTER
        box.addView(name, lp(WRAP, WRAP, t = 16))
        val tag = label(R.style.Text_BodyMedium, "مدیریت ساده‌ی انبار و تاریخ انقضای کالاها", p.onSurfaceVariant)
        tag.gravity = Gravity.CENTER
        box.addView(tag, lp(WRAP, WRAP, t = 4, b = 32))

        // ----- ورود به سرور -----
        val form = LinearLayout(this)
        form.orientation = LinearLayout.VERTICAL
        form.addView(label(R.style.Text_TitleMedium, "ورود به سرور", p.onSurface))
        form.addView(
            label(R.style.Text_BodySmall, "برای کار گروهی روی چند گوشی. آدرس سرور و کد دسترسی را مدیر به تو می‌دهد.", p.onSurfaceVariant),
            lp(WRAP, WRAP, t = 4, b = 16)
        )

        urlF = textField("آدرس سرور", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, ltr = true)
        urlF.til.helperText = "فقط آدرس امن (https)"
        urlF.et.setText(Session.url(this))
        urlF.et.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        urlF.et.doAfterTextChanged { urlF.til.error = null }
        form.addView(urlF.til, lp(MATCH, WRAP))

        codeF = textField("کد دسترسی", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, ltr = true)
        codeF.til.endIconMode = TextInputLayout.END_ICON_PASSWORD_TOGGLE
        codeF.et.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        codeF.et.doAfterTextChanged { codeF.til.error = null }
        form.addView(codeF.til, lp(MATCH, WRAP, t = 12))

        err = ErrorBanner(this)
        form.addView(err.view, lp(MATCH, WRAP, t = 12))

        loginBtn = filledButton("ورود به سرور")
        loginBtn.setOnClickListener { doLogin() }
        form.addView(loginBtn, lp(MATCH, dp(52), t = 16))
        progress = LinearProgressIndicator(this)
        progress.isIndeterminate = true
        progress.visibility = View.INVISIBLE
        form.addView(progress, lp(MATCH, WRAP, t = 4))
        form.addView(
            label(R.style.Text_BodySmall, "کد دسترسی مثل رمز عبور است. آن را به کسی نده و جایی ننویس.", p.onSurfaceVariant),
            lp(WRAP, WRAP, t = 8)
        )
        box.addView(form, lp(MATCH, WRAP))

        // ----- ادامه بدون سرور (گزینه‌ی دوم، واضح و در دسترس) -----
        val orRow = LinearLayout(this)
        orRow.orientation = LinearLayout.HORIZONTAL
        orRow.gravity = Gravity.CENTER_VERTICAL
        orRow.addView(divider(), lp(0, 1, 1f))
        orRow.addView(label(R.style.Text_LabelMedium, "یا", p.onSurfaceVariant), lp(WRAP, WRAP, l = 12, r = 12))
        orRow.addView(divider(), lp(0, 1, 1f))
        box.addView(orRow, lp(MATCH, WRAP, t = 24, b = 24))

        val localBtn = outlinedButton("ادامه بدون سرور (حالت آفلاین)")
        localBtn.setOnClickListener {
            Session.chooseLocal(this)
            goMain()
        }
        box.addView(localBtn, lp(MATCH, dp(52)))
        val note = label(R.style.Text_BodySmall, "در حالت آفلاین، داده‌ها فقط روی همین گوشی ذخیره می‌شوند و با گوشی‌های دیگر همگام نمی‌شوند. بعدا می‌توانی از تنظیمات وارد سرور شوی.", p.onSurfaceVariant)
        note.gravity = Gravity.CENTER
        box.addView(note, lp(MATCH, WRAP, t = 8))

        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.setBackgroundColor(clr(R.color.rz_login_bg))
        scroll.isFillViewport = true
        scroll.addView(box)
        setContentView(scroll)
    }

    private fun setBusy(on: Boolean) {
        busy = on
        loginBtn.isEnabled = !on
        loginBtn.text = if (on) "در حال اتصال..." else "ورود به سرور"
        progress.visibility = if (on) View.VISIBLE else View.INVISIBLE
        urlF.et.isEnabled = !on
        codeF.et.isEnabled = !on
    }

    private fun doLogin() {
        if (busy) return   // جلوگیری از ارسال دوباره
        val raw = urlF.et.text.toString().trim()
        val token = codeF.et.text.toString().trim()
        var bad = false
        if (raw.isEmpty()) {
            urlF.til.error = "آدرس سرور را وارد کن"
            bad = true
        } else if (raw.lowercase().startsWith("http://")) {
            urlF.til.error = "فقط آدرس امن (https) پذیرفته می‌شود"
            bad = true
        }
        if (token.isEmpty()) {
            codeF.til.error = "کد دسترسی را وارد کن"
            bad = true
        }
        if (bad) return
        val url = Http.normalizeUrl(raw)
        setBusy(true)
        Thread {
            val r = Http.request(url, token, "GET", "/api/me")
            runOnUiThread {
                setBusy(false)
                val body = r.body
                when {
                    r.code == 200 && body != null -> {
                        val u = body.getJSONObject("user")
                        onLoggedIn(url, token, u.getString("username"), u.getString("role"))
                    }
                    r.code == 401 -> codeF.til.error = "کد دسترسی نامعتبر است"
                    r.code == 403 -> err.show("این حساب غیرفعال شده است")
                    r.code == -1 -> err.show("اتصال برقرار نشد. اینترنت و آدرس سرور را بررسی کن.")
                    else -> err.show("پاسخ نامعتبر از سرور (" + toFa("${r.code}") + ")")
                }
            }
        }.start()
    }

    private fun onLoggedIn(url: String, token: String, username: String, role: String) {
        val canWrite = role == "admin" || role == "editor"
        val localCount = Store.load(this).size
        if (localCount == 0) {
            Session.login(this, url, token, username, role)
            Store.clearAll(this)
            goMain()
            return
        }
        // روی این گوشی از قبل کالا هست
        val b = MaterialAlertDialogBuilder(this)
            .setTitle("داده‌های همین گوشی")
            .setMessage(
                toFa("$localCount") + " کالا روی همین گوشی هست. " +
                    if (canWrite) "به سرور اضافه شوند، یا پاک شوند و فقط داده‌ی سرور نمایش داده شود؟"
                    else "حساب «ناظر» نمی‌تواند چیزی به سرور اضافه کند؛ داده‌های این گوشی پاک می‌شوند و داده‌ی سرور نمایش داده می‌شود."
            )
            .setNegativeButton("لغو", null)
            .setNeutralButton("پاک کن و از سرور بگیر") { _, _ ->
                Session.login(this, url, token, username, role)
                Store.clearAll(this)
                goMain()
            }
        if (canWrite) {
            b.setPositiveButton("اضافه به سرور") { _, _ ->
                Session.login(this, url, token, username, role)
                Store.markAllDirty(this)
                goMain()
            }
        }
        b.show()
    }

    private fun goMain() {
        scheduleSync(this, Session.loggedIn(this))
        val i = Intent(this, MainActivity::class.java)
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        startActivity(i)
        finish()
    }
}

// ---------- مدیریت کاربران (فقط مدیر) ----------
class UsersActivity : AppCompatActivity() {

    private class UserRow(val id: String, val username: String, val role: String, val disabled: Boolean)

    private val users = mutableListOf<UserRow>()
    private lateinit var listBox: LinearLayout
    private lateinit var statusTv: TextView
    private lateinit var addFab: ExtendedFloatingActionButton
    private val roles = listOf("editor", "viewer", "admin")
    private val roleHelp = listOf(
        "می‌تواند کالا و بارکد اضافه و ویرایش کند و مصرف ثبت کند، ولی حذف نمی‌تواند.",
        "فقط می‌تواند ببیند و اعلان بگیرد.",
        "همه‌ی دسترسی‌ها، از جمله ساخت و حذف کاربر."
    )

    private fun call(method: String, path: String, body: JSONObject?, cb: (Resp) -> Unit) {
        val base = Session.url(this)
        val token = Session.token(this)
        Thread {
            val r = Http.request(base, token, method, path, body)
            runOnUiThread { cb(r) }
        }.start()
    }

    private fun errText(r: Resp): String {
        if (r.code == -1) return "اتصال برقرار نشد"
        val e = r.body?.optString("error") ?: ""
        return when (e) {
            "username already exists" -> "این نام کاربری قبلا ساخته شده"
            "cannot remove the last active admin" -> "حداقل یک مدیر فعال باید بماند"
            "invalid username" -> "نام کاربری نامعتبر است (۲ تا ۳۲ حرف)"
            "admin only" -> "فقط مدیر اجازه‌ی این کار را دارد"
            else -> "خطا (" + toFa("${r.code}") + ")"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "مدیریت کاربران"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        val p = pal()

        val frame = FrameLayout(this)
        frame.layoutDirection = View.LAYOUT_DIRECTION_RTL
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(16), dp(8), dp(16), dp(100))
        statusTv = label(R.style.Text_BodyMedium, "", p.onSurfaceVariant)
        box.addView(statusTv, lp(MATCH, WRAP, b = 8))
        listBox = LinearLayout(this)
        listBox.orientation = LinearLayout.VERTICAL
        box.addView(listBox, lp(MATCH, WRAP))

        val scroll = ScrollView(this)
        scroll.addView(box)
        frame.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))

        addFab = ExtendedFloatingActionButton(this)
        addFab.text = "کاربر جدید"
        addFab.icon = ContextCompat.getDrawable(this, R.drawable.ic_add)
        addFab.setOnClickListener { showCreate() }
        val fl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END)
        fl.setMargins(dp(16), dp(16), dp(16), dp(20))
        frame.addView(addFab, fl)
        setContentView(frame)
        load()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun roleBadge(role: String, disabled: Boolean): TextView {
        val p = pal()
        val t = TextView(this)
        t.setTextAppearance(R.style.Text_LabelMedium)
        t.text = Session.roleFa(role) + (if (disabled) " · غیرفعال" else "")
        val (bg, fg) = when {
            disabled -> Pair(p.errorContainer, p.onErrorContainer)
            role == "admin" -> Pair(p.primaryContainer, p.onPrimaryContainer)
            role == "editor" -> Pair(p.secondaryContainer, p.onSecondaryContainer)
            else -> Pair(p.surfaceContainerHigh, p.onSurfaceVariant)
        }
        t.setTextColor(fg)
        t.background = roundBg(bg, 8)
        t.setPadding(dp(8), dp(2), dp(8), dp(2))
        return t
    }

    private fun load() {
        statusTv.text = "در حال دریافت..."
        call("GET", "/api/users", null) { r ->
            val body = r.body
            if (r.code == 200 && body != null) {
                users.clear()
                val a = body.getJSONArray("users")
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    users.add(
                        UserRow(
                            o.getString("id"), o.getString("username"), o.getString("role"),
                            o.optInt("disabled", 0) != 0
                        )
                    )
                }
                render()
                statusTv.text = toFa("${users.size}") + " کاربر؛ برای تغییر، روی هر کاربر بزن."
            } else {
                statusTv.text = errText(r)
            }
        }
    }

    private fun render() {
        val p = pal()
        listBox.removeAllViews()
        for (u in users) {
            val card = card(p.surfaceContainerLow, 12)
            card.isClickable = true
            card.isFocusable = true
            val row = LinearLayout(this)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.setPadding(dp(16), dp(12), dp(16), dp(12))
            row.addView(avatar(u.username.take(1), 44), lp(dp(44), dp(44), r = 12))
            val tb = LinearLayout(this)
            tb.orientation = LinearLayout.VERTICAL
            tb.addView(label(R.style.Text_TitleMedium, u.username, p.onSurface))
            tb.addView(roleBadge(u.role, u.disabled), lp(WRAP, WRAP, t = 4))
            val perm = when (u.role) {
                "admin" -> "دسترسی کامل و مدیریت کاربران"
                "editor" -> "افزودن و ویرایش کالا، بدون حذف"
                else -> "فقط مشاهده و دریافت اعلان"
            }
            tb.addView(label(R.style.Text_BodySmall, perm, p.onSurfaceVariant), lp(WRAP, WRAP, t = 4))
            row.addView(tb, lp(0, WRAP, 1f))
            card.addView(row)
            card.setOnClickListener { showActions(u) }
            listBox.addView(card, lp(MATCH, WRAP, t = 4, b = 4))
        }
    }

    private fun showCreate() {
        val p = pal()
        val dlg = BottomSheetDialog(this)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(20), dp(8), dp(20), dp(20))
        box.addView(label(R.style.Text_TitleLarge, "کاربر جدید", p.onSurface), lp(MATCH, dp(48)))
        val err = ErrorBanner(this)
        box.addView(err.view, lp(MATCH, WRAP, t = 4, b = 4))

        val nameF = textField("نام کاربری")
        box.addView(nameF.til, lp(MATCH, WRAP, t = 8))

        box.addView(label(R.style.Text_LabelLarge, "نقش", p.onSurfaceVariant), lp(WRAP, WRAP, t = 16, b = 4))
        val group = ChipGroup(this)
        group.isSingleSelection = true
        group.isSelectionRequired = true
        group.chipSpacingHorizontal = dp(8)
        val help = label(R.style.Text_BodySmall, roleHelp[0], p.onSurfaceVariant)
        var sel = 0
        val chips = ArrayList<Chip>()
        for ((i, n) in listOf("ثبت‌کننده", "ناظر", "مدیر").withIndex()) {
            val c = filterChip(n)
            c.id = View.generateViewId()
            c.setOnClickListener {
                sel = i
                help.text = roleHelp[i]
            }
            chips.add(c)
            group.addView(c)
        }
        group.check(chips[0].id)
        box.addView(group, lp(MATCH, WRAP))
        box.addView(help, lp(MATCH, WRAP, t = 8))

        val save = filledButton("ساخت کاربر", R.drawable.ic_check)
        val cancel = outlinedButton("لغو")
        cancel.setOnClickListener { dlg.dismiss() }
        val btns = LinearLayout(this)
        btns.orientation = LinearLayout.HORIZONTAL
        btns.addView(save, lp(0, dp(52), 2f, r = 6))
        btns.addView(cancel, lp(0, dp(52), 1f, l = 6))
        box.addView(btns, lp(MATCH, WRAP, t = 24))

        save.setOnClickListener {
            val body = JSONObject().put("username", nameF.et.text.toString().trim()).put("role", roles[sel])
            save.isEnabled = false
            call("POST", "/api/users", body) { r ->
                save.isEnabled = true
                val b = r.body
                if (r.code == 201 && b != null) {
                    dlg.dismiss()
                    showCode(b.getJSONObject("user").getString("username"), b.getString("token"))
                    load()
                } else {
                    err.show(errText(r))
                }
            }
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

    private fun share(text: String, chooser: String) {
        val send = Intent(Intent.ACTION_SEND)
        send.type = "text/plain"
        send.putExtra(Intent.EXTRA_TEXT, text)
        startActivity(Intent.createChooser(send, chooser))
    }

    // کد دسترسی فقط یک بار نشان داده می‌شود. آدرس و کد جدا از هم فرستاده می‌شوند.
    private fun showCode(username: String, token: String) {
        val p = pal()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(24), dp(8), dp(24), dp(0))

        box.addView(
            label(R.style.Text_BodyMedium, "این کد فقط همین یک بار نشان داده می‌شود. مثل رمز عبور با آن رفتار کن.", p.onSurface),
            lp(MATCH, WRAP, b = 12)
        )
        val codeCard = card(p.surfaceContainerHigh, 12)
        val codeTv = label(R.style.Text_TitleMedium, token, p.onSurface)
        codeTv.textDirection = View.TEXT_DIRECTION_LTR
        codeTv.gravity = Gravity.CENTER
        codeTv.setTextIsSelectable(true)
        codeTv.setPadding(dp(12), dp(14), dp(12), dp(14))
        codeCard.addView(codeTv)
        box.addView(codeCard, lp(MATCH, WRAP))

        box.addView(
            label(
                R.style.Text_BodySmall,
                "• آدرس سرور و کد را جدا از هم و در پیام خصوصی بفرست.\n" +
                    "• بعد از اینکه فرد وارد شد، پیام‌ها را از چت پاک کن.\n" +
                    "• اگر کد لو رفت، از لیست کاربران «ساخت کد جدید» بزن.",
                p.onSurfaceVariant
            ),
            lp(MATCH, WRAP, t = 12, b = 12)
        )

        val copy = tonalButton("کپی کد", R.drawable.ic_copy)
        copy.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val clip = ClipData.newPlainText("Rz", token)
            val extras = PersistableBundle()
            extras.putBoolean("android.content.extra.IS_SENSITIVE", true)   // پیش‌نمایش کلیپ‌بورد پنهان شود
            clip.description.extras = extras
            cm.setPrimaryClip(clip)
            Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
        }
        val sendCode = tonalButton("ارسال کد", R.drawable.ic_share)
        sendCode.setOnClickListener { share(token, "ارسال کد دسترسی") }
        val sendUrl = outlinedButton("ارسال آدرس سرور (جداگانه)", R.drawable.ic_share)
        sendUrl.setOnClickListener { share(Session.url(this), "ارسال آدرس سرور") }
        box.addView(copy, lp(MATCH, dp(48)))
        box.addView(sendCode, lp(MATCH, dp(48), t = 8))
        box.addView(sendUrl, lp(MATCH, dp(48), t = 8))

        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("کد دسترسی «" + username + "»")
            .setView(box)
            .setPositiveButton("بستن", null)
            .create()
        dlg.window?.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        dlg.show()
    }

    private fun showActions(u: UserRow) {
        val labels = arrayOf(
            "تغییر نقش",
            if (u.disabled) "فعال کردن" else "غیرفعال کردن",
            "ساخت کد جدید (کد قبلی باطل می‌شود)",
            "حذف کاربر"
        )
        MaterialAlertDialogBuilder(this)
            .setTitle(u.username)
            .setItems(labels) { _, i ->
                when (i) {
                    0 -> changeRole(u)
                    1 -> patch(u, JSONObject().put("disabled", !u.disabled), null)
                    2 -> patch(u, JSONObject().put("regenerate_token", true)) { r ->
                        r.body?.optString("token")?.let { if (it.isNotEmpty()) showCode(u.username, it) }
                    }
                    3 -> MaterialAlertDialogBuilder(this)
                        .setTitle("حذف «" + u.username + "»؟")
                        .setPositiveButton("حذف") { _, _ ->
                            call("DELETE", "/api/users/" + u.id, null) { r ->
                                if (r.code == 200) load()
                                else Toast.makeText(this, errText(r), Toast.LENGTH_LONG).show()
                            }
                        }
                        .setNegativeButton("لغو", null)
                        .show()
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun changeRole(u: UserRow) {
        val labels = arrayOf("ثبت‌کننده", "ناظر", "مدیر")
        MaterialAlertDialogBuilder(this)
            .setTitle("نقش «" + u.username + "»")
            .setSingleChoiceItems(labels, roles.indexOf(u.role)) { d, which ->
                d.dismiss()
                patch(u, JSONObject().put("role", roles[which]), null)
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun patch(u: UserRow, body: JSONObject, after: ((Resp) -> Unit)?) {
        call("POST", "/api/users/" + u.id + "/patch", body) { r ->
            if (r.code == 200) {
                after?.invoke(r)
                load()
            } else {
                Toast.makeText(this, errText(r), Toast.LENGTH_LONG).show()
            }
        }
    }
}
