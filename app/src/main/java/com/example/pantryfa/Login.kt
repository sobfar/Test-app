package com.example.pantryfa

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import org.json.JSONObject

// ---------- صفحه‌ی ورود ----------
class LoginActivity : AppCompatActivity() {

    private lateinit var urlEt: EditText
    private lateinit var codeEt: EditText
    private lateinit var msgTv: TextView
    private lateinit var loginBtn: Button

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "ورود به Rz"

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(24), dp(32), dp(24), dp(24))

        val logo = TextView(this)
        logo.text = "Rz"
        logo.textSize = 40f
        logo.setTypeface(null, Typeface.BOLD)
        logo.setTextColor(Color.parseColor("#1565C0"))
        logo.gravity = Gravity.CENTER
        box.addView(logo)

        val intro = TextView(this)
        intro.text = "برای کار گروهی روی چند گوشی، آدرس سرور و کد دسترسی را وارد کن. کد را مدیر برایت می‌سازد."
        intro.setPadding(0, dp(8), 0, dp(16))
        box.addView(intro)

        urlEt = EditText(this)
        urlEt.hint = "آدرس سرور (مثلا rz-api.نام.workers.dev)"
        urlEt.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
        urlEt.layoutDirection = View.LAYOUT_DIRECTION_LTR
        urlEt.setText(Session.url(this))
        box.addView(urlEt)

        codeEt = EditText(this)
        codeEt.hint = "کد دسترسی"
        codeEt.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        codeEt.layoutDirection = View.LAYOUT_DIRECTION_LTR
        box.addView(codeEt)

        msgTv = TextView(this)
        msgTv.setTextColor(Color.RED)
        msgTv.setPadding(0, dp(8), 0, dp(8))
        box.addView(msgTv)

        loginBtn = Button(this)
        loginBtn.text = "ورود"
        loginBtn.setOnClickListener { doLogin() }
        box.addView(loginBtn)

        val localBtn = Button(this)
        localBtn.text = "ادامه بدون سرور (فقط روی همین گوشی)"
        localBtn.setOnClickListener {
            Session.chooseLocal(this)
            goMain()
        }
        box.addView(localBtn)

        val scroll = ScrollView(this)
        scroll.addView(box)
        setContentView(scroll)
    }

    private fun doLogin() {
        val url = Http.normalizeUrl(urlEt.text.toString())
        val token = codeEt.text.toString().trim()
        if (url.isEmpty() || token.isEmpty()) {
            msgTv.text = "آدرس سرور و کد دسترسی را وارد کن"
            return
        }
        msgTv.text = ""
        loginBtn.isEnabled = false
        loginBtn.text = "در حال اتصال..."
        Thread {
            val r = Http.request(url, token, "GET", "/api/me")
            runOnUiThread {
                loginBtn.isEnabled = true
                loginBtn.text = "ورود"
                when {
                    r.code == 200 && r.body != null -> {
                        val u = r.body.getJSONObject("user")
                        onLoggedIn(url, token, u.getString("username"), u.getString("role"))
                    }
                    r.code == 401 -> msgTv.text = "کد دسترسی نامعتبر است"
                    r.code == 403 -> msgTv.text = "این حساب غیرفعال شده است"
                    r.code == -1 -> msgTv.text =
                        "اتصال برقرار نشد. آدرس را بررسی کن و مطمئن شو اینترنت داری. (" + r.error.take(60) + ")"
                    else -> msgTv.text = "خطای سرور (" + toFa("${r.code}") + ")"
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
        val b = AlertDialog.Builder(this)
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
    private lateinit var adapter: ArrayAdapter<String>
    private lateinit var statusTv: TextView
    private val roles = listOf("editor", "viewer", "admin")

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
            else -> "خطا (" + toFa("${r.code}") + ") " + e
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = "مدیریت کاربران"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL
        root.setPadding(24, 24, 24, 24)

        val addBtn = Button(this)
        addBtn.text = "➕  کاربر جدید"
        addBtn.setOnClickListener { showCreate() }
        root.addView(addBtn)

        statusTv = TextView(this)
        statusTv.setPadding(0, 8, 0, 8)
        root.addView(statusTv)

        adapter = ArrayAdapter(this, android.R.layout.simple_list_item_1, mutableListOf<String>())
        val list = ListView(this)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, pos, _ -> showActions(users[pos]) }
        val frame = FrameLayout(this)
        frame.addView(
            list,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        )
        root.addView(frame, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        setContentView(root)
        load()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun load() {
        statusTv.text = "در حال دریافت..."
        call("GET", "/api/users", null) { r ->
            if (r.code == 200 && r.body != null) {
                users.clear()
                val a = r.body.getJSONArray("users")
                for (i in 0 until a.length()) {
                    val o = a.getJSONObject(i)
                    users.add(
                        UserRow(
                            o.getString("id"), o.getString("username"), o.getString("role"),
                            o.optInt("disabled", 0) != 0
                        )
                    )
                }
                adapter.clear()
                for (u in users) {
                    adapter.add(
                        u.username + "  —  " + Session.roleFa(u.role) + (if (u.disabled) "  (غیرفعال)" else "")
                    )
                }
                adapter.notifyDataSetChanged()
                statusTv.text = toFa("${users.size}") + " کاربر. برای تغییر، روی هر کاربر بزن."
            } else {
                statusTv.text = errText(r)
            }
        }
    }

    private fun showCreate() {
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(48, 24, 48, 0)
        val name = EditText(this)
        name.hint = "نام کاربری"
        val sp = Spinner(this)
        sp.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item,
            listOf("ثبت‌کننده (افزودن و ویرایش کالا)", "ناظر (فقط دیدن)", "مدیر (همه‌چیز)")
        )
        box.addView(name)
        box.addView(sp)
        AlertDialog.Builder(this)
            .setTitle("کاربر جدید")
            .setView(box)
            .setPositiveButton("ساخت") { _, _ ->
                val body = JSONObject().put("username", name.text.toString().trim())
                    .put("role", roles[sp.selectedItemPosition])
                call("POST", "/api/users", body) { r ->
                    if (r.code == 201 && r.body != null) {
                        showCode(r.body.getJSONObject("user").getString("username"), r.body.getString("token"))
                        load()
                    } else {
                        Toast.makeText(this, errText(r), Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    // کد دسترسی فقط یک بار نشان داده می‌شود
    private fun showCode(username: String, token: String) {
        val msg = "آدرس سرور: " + Session.url(this) + "\nکد دسترسی: " + token
        AlertDialog.Builder(this)
            .setTitle("کد دسترسی «" + username + "»")
            .setMessage(msg + "\n\nاین کد دوباره نشان داده نمی‌شود. همین الان برای کاربر بفرست.")
            .setPositiveButton("ارسال") { _, _ ->
                val send = Intent(Intent.ACTION_SEND)
                send.type = "text/plain"
                send.putExtra(
                    Intent.EXTRA_TEXT,
                    "دعوت به Rz\nآدرس سرور: " + Session.url(this) + "\nکد دسترسی: " + token +
                        "\nدر اپ Rz همین دو مورد را در صفحه‌ی ورود وارد کن."
                )
                startActivity(Intent.createChooser(send, "ارسال دعوت"))
            }
            .setNeutralButton("کپی کد") { _, _ ->
                val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Rz", token))
                Toast.makeText(this, "کپی شد", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("بستن", null)
            .show()
    }

    private fun showActions(u: UserRow) {
        val labels = arrayOf(
            "تغییر نقش",
            if (u.disabled) "فعال کردن" else "غیرفعال کردن",
            "ساخت کد جدید (کد قبلی باطل می‌شود)",
            "حذف کاربر"
        )
        AlertDialog.Builder(this)
            .setTitle(u.username)
            .setItems(labels) { _, i ->
                when (i) {
                    0 -> changeRole(u)
                    1 -> patch(u, JSONObject().put("disabled", !u.disabled), null)
                    2 -> patch(u, JSONObject().put("regenerate_token", true)) { r ->
                        r.body?.optString("token")?.let { if (it.isNotEmpty()) showCode(u.username, it) }
                    }
                    3 -> AlertDialog.Builder(this)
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
        AlertDialog.Builder(this)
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
