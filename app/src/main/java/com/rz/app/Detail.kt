package com.rz.app

import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import java.time.LocalDate

// جزئیات کالا: وضعیت انقضا، اطلاعات اصلی و عملیات (مصرف، ویرایش، حذف)
class ProductDetailActivity : AppCompatActivity() {

    private lateinit var box: LinearLayout
    private var itemId = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "جزئیات کالا"
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        itemId = intent.getStringExtra("id") ?: ""

        box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(16), dp(8), dp(16), dp(24))
        val scroll = ScrollView(this)
        scroll.layoutDirection = View.LAYOUT_DIRECTION_RTL
        scroll.addView(box)
        setContentView(scroll)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun row(key: String, value: String): LinearLayout {
        val p = pal()
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.gravity = Gravity.CENTER_VERTICAL
        r.setPadding(dp(16), dp(14), dp(16), dp(14))
        r.addView(label(R.style.Text_BodyMedium, key, p.onSurfaceVariant), lp(WRAP, WRAP, r = 16))
        val v = label(R.style.Text_BodyLarge, value, p.onSurface)
        v.gravity = Gravity.START
        r.addView(v, lp(0, WRAP, 1f))
        return r
    }

    private fun render() {
        val p = pal()
        box.removeAllViews()
        val item = Store.load(this).firstOrNull { it.id == itemId }
        if (item == null) {
            val e = label(R.style.Text_BodyLarge, "این کالا پیدا نشد (ممکن است حذف شده باشد)", p.onSurfaceVariant)
            e.gravity = Gravity.CENTER
            box.addView(e, lp(MATCH, WRAP, t = 64))
            return
        }
        val d = daysLeft(item)
        val warn = Prefs.days(this)
        val colors = statusColors(d, warn)

        // نام و وضعیت انقضا
        val nameTv = label(R.style.Text_HeadlineSmall, item.name, p.onSurface)
        nameTv.applyBidi(item.name)
        box.addView(nameTv, lp(MATCH, WRAP, t = 4))
        box.addView(catTag(item.cat), lp(WRAP, WRAP, t = 8))

        val statusCard = card(colors.first, 12, null, 0)
        val st = LinearLayout(this)
        st.orientation = LinearLayout.VERTICAL
        st.setPadding(dp(16), dp(14), dp(16), dp(14))
        val headline = when {
            d < 0 -> "منقضی شده"
            d == 0 -> "امروز آخرین روز مصرف است"
            d <= warn -> "نزدیک انقضا"
            else -> "تاریخ انقضا مشکلی ندارد"
        }
        st.addView(label(R.style.Text_TitleMedium, headline, colors.second))
        st.addView(label(R.style.Text_BodyMedium, statusText(d), colors.second), lp(WRAP, WRAP, t = 2))
        statusCard.addView(st)
        box.addView(statusCard, lp(MATCH, WRAP, t = 16))

        // اطلاعات
        val info = card(p.surfaceContainerLow, 12)
        val il = LinearLayout(this)
        il.orientation = LinearLayout.VERTICAL
        il.addView(row("تاریخ انقضا", Jalali.format(LocalDate.parse(item.date))))
        il.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
        il.addView(row("تعداد", toFa("${item.qty}")))
        il.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
        il.addView(row("دسته", catLabel(item.cat)))
        if (item.barcode.isNotEmpty()) {
            il.addView(divider(), lp(MATCH, 1, l = 16, r = 16))
            val b = row("بارکد", item.barcode)
            il.addView(b)
        }
        info.addView(il)
        box.addView(info, lp(MATCH, WRAP, t = 16))

        // عملیات
        if (Session.canEdit(this)) {
            val use = filledButton("مصرف شد (کم کردن یک عدد)", R.drawable.ic_remove)
            use.setOnClickListener {
                if (Store.consume(this, item.id)) {
                    Toast.makeText(this, if (item.qty > 1) "یک عدد مصرف شد" else "کالا تمام شد و حذف شد", Toast.LENGTH_SHORT).show()
                    if (item.qty <= 1) finish() else render()
                }
            }
            box.addView(use, lp(MATCH, dp(52), t = 24))
            val edit = outlinedButton("ویرایش کالا", R.drawable.ic_edit)
            edit.setOnClickListener {
                val i = Intent(this, MainActivity::class.java)
                i.putExtra("edit_id", item.id)
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                startActivity(i)
                finish()
            }
            box.addView(edit, lp(MATCH, dp(52), t = 8))
        }
        if (Session.canDelete(this)) {
            val del = textButton("حذف کالا", R.drawable.ic_delete, p.error)
            del.setOnClickListener { confirmDelete(item) }
            box.addView(del, lp(MATCH, dp(48), t = 8))
        }
    }

    private fun confirmDelete(item: Item) {
        val p = pal()
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("این کالا حذف شود؟")
            .setMessage(
                "«" + item.name + "»\n" + catLabel(item.cat) + " · تعداد " + toFa("${item.qty}") + "\nانقضا: " +
                    Jalali.format(LocalDate.parse(item.date)) +
                    (if (Session.loggedIn(this)) "\n\nاین کالا از همه‌ی گوشی‌های همگام هم حذف می‌شود." else "")
            )
            .setPositiveButton("حذف") { _, _ ->
                val all = Store.load(this)
                all.removeAll { it.id == item.id }
                Store.save(this, all)
                Toast.makeText(this, "کالا حذف شد", Toast.LENGTH_SHORT).show()
                finish()
            }
            .setNegativeButton("لغو", null)
            .create()
        dlg.show()
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setTextColor(p.error)
    }
}
