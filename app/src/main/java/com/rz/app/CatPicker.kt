package com.rz.app

import android.content.Context
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder

// زیردسته‌های یک دسته‌ی اصلی: فهرست پیش‌فرض + چیزهایی که کاربر اضافه کرده + زیردسته‌های کالاهای موجود
fun subsFor(c: Context, main: String): List<String> {
    val base = CAT_TREE.firstOrNull { it.name == main }?.subs ?: emptyList()
    val custom = Prefs.customSubs(c, main)
    val seen = Store.load(c).filter { catMain(it.cat) == main }.mapNotNull { catSub(it.cat) }
    return (base + custom + seen).distinct()
}

// انتخاب دسته‌ی شاخه‌ای: اول دسته‌ی اصلی (یخچال، فریزر، سایر)، بعد زیردسته
class CategoryPicker(private val act: AppCompatActivity, initial: String) {
    val view: LinearLayout = LinearLayout(act)
    private var main: String
    private var sub: String?
    private val mainGroup = ChipGroup(act)
    private val subGroup = ChipGroup(act)

    val value: String get() = makeCat(main, sub)

    init {
        val start = normalizeCat(initial)
        main = catMain(start)
        sub = catSub(start)
        val p = act.pal()
        view.orientation = LinearLayout.VERTICAL

        view.addView(act.label(R.style.Text_LabelLarge, "دسته‌بندی", p.onSurfaceVariant), act.lp(WRAP, WRAP, t = 16, b = 4))
        mainGroup.isSingleSelection = true
        mainGroup.isSelectionRequired = true
        mainGroup.chipSpacingHorizontal = act.dp(8)
        view.addView(mainGroup, act.lp(MATCH, WRAP))

        view.addView(act.label(R.style.Text_LabelLarge, "زیردسته", p.onSurfaceVariant), act.lp(WRAP, WRAP, t = 12, b = 4))
        subGroup.isSingleSelection = true
        subGroup.isSelectionRequired = false
        subGroup.chipSpacingHorizontal = act.dp(8)
        subGroup.chipSpacingVertical = 0
        view.addView(subGroup, act.lp(MATCH, WRAP))

        renderMain()
        renderSubs()
    }

    // مقدار را از بیرون عوض می‌کند (مثلا بعد از اسکن بارکد)
    fun setValue(path: String) {
        val n = normalizeCat(path)
        main = catMain(n)
        sub = catSub(n)
        renderMain()
        renderSubs()
    }

    private fun renderMain() {
        mainGroup.removeAllViews()
        var checkId = 0
        for (m in CAT_MAINS) {
            val c: Chip = act.catChip(catColorIndex(m), m)
            c.id = View.generateViewId()
            c.setOnClickListener {
                if (main != m) {
                    main = m
                    sub = null
                    renderSubs()
                }
            }
            mainGroup.addView(c)
            if (m == main) checkId = c.id
        }
        if (checkId != 0) mainGroup.check(checkId)
    }

    private fun renderSubs() {
        subGroup.removeAllViews()
        var checkId = 0

        val none = act.catChip(catColorIndex(main), "بدون زیردسته")
        none.id = View.generateViewId()
        none.setOnClickListener { sub = null }
        subGroup.addView(none)
        if (sub == null) checkId = none.id

        for (s in subsFor(act, main)) {
            val c = act.catChip(catColorIndex(makeCat(main, s)), s)
            c.id = View.generateViewId()
            c.setOnClickListener { sub = s }
            subGroup.addView(c)
            if (s == sub) checkId = c.id
        }
        if (sub != null && checkId == 0) {
            // زیردسته‌ای که در فهرست نیست (مثلا از گوشی دیگری آمده)
            val c = act.catChip(catColorIndex(makeCat(main, sub)), sub ?: "")
            c.id = View.generateViewId()
            subGroup.addView(c)
            checkId = c.id
        }
        if (checkId != 0) subGroup.check(checkId)

        val add = act.actionChip("+ زیردسته‌ی جدید")
        add.setOnClickListener { askNewSub() }
        subGroup.addView(add)
    }

    private fun askNewSub() {
        val f = act.textField("نام زیردسته (در «" + main + "»)")
        val box = LinearLayout(act)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(act.dp(24), act.dp(8), act.dp(24), 0)
        box.addView(f.til)
        MaterialAlertDialogBuilder(act)
            .setTitle("زیردسته‌ی جدید")
            .setView(box)
            .setPositiveButton("افزودن") { _, _ ->
                val name = f.et.text.toString().trim().replace(CAT_SEP, "-")
                if (name.isNotEmpty() && name.length <= 40) {
                    Prefs.addCustomSub(act, main, name)
                    sub = name
                    renderSubs()
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }
}
