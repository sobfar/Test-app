package com.rz.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.Menu
import android.view.MenuItem
import android.widget.PopupMenu
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.NumberPicker
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.card.MaterialCardView
import com.google.android.material.chip.Chip
import com.google.android.material.chip.ChipGroup
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.snackbar.Snackbar
import com.google.android.material.textfield.TextInputLayout
import java.text.SimpleDateFormat
import java.time.LocalDate
import java.util.Date
import java.util.Locale

class RowHolder(
    val card: MaterialCardView,
    val badge: LinearLayout,
    val badgeTop: TextView,
    val badgeBottom: TextView,
    val title: TextView,
    val subRow: LinearLayout,
    val dateTv: TextView,
    val use: ImageButton
) : RecyclerView.ViewHolder(card)

class HeaderHolder(val tv: TextView) : RecyclerView.ViewHolder(tv)

class MainActivity : AppCompatActivity() {

    private lateinit var root: FrameLayout
    private lateinit var recycler: RecyclerView
    private lateinit var adapter: RowAdapter
    private lateinit var searchEt: EditText
    private lateinit var emptyBox: LinearLayout
    private lateinit var emptyTitle: TextView
    private lateinit var emptyHint: TextView
    private lateinit var subTv: TextView
    private lateinit var heroText: TextView
    private lateinit var scanFab: ExtendedFloatingActionButton
    private lateinit var addFab: FloatingActionButton
    private lateinit var fabBox: LinearLayout
    private val statCards = ArrayList<MaterialCardView>()
    private val statNums = ArrayList<TextView>()
    private val mainChips = ArrayList<Chip>()
    private lateinit var subRow: LinearLayout
    private lateinit var subScroll: HorizontalScrollView
    private var items: MutableList<Item> = mutableListOf()

    // فیلتر وضعیت: 0 همه، 1 نزدیک انقضا، 2 منقضی، 3 هر دو (از اعلان و ویجت)
    private var statusFilter = 0
    private var mainSel = 0
    private var subSel: String? = null
    private var groupByCat = false

    // اگر فرم افزودن/ویرایش باز باشد و از داخلش اسکن بزنیم، نتیجه به اینجا می‌رسد
    private var onScanned: ((String) -> Unit)? = null
    private var onDate: ((LocalDate) -> Unit)? = null
    private var onLabel: ((String) -> Unit)? = null

    private val scanLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val code = r.data?.getStringExtra("code")
            val cb = onScanned
            onScanned = null
            if (r.resultCode == RESULT_OK && code != null) {
                if (cb != null) cb(code) else handleScan(code)
            }
        }

    private val dateLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val iso = r.data?.getStringExtra("date_iso")
            val cb = onDate
            onDate = null
            if (r.resultCode == RESULT_OK && iso != null && cb != null) cb(LocalDate.parse(iso))
        }

    private val labelLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
            val name = r.data?.getStringExtra("name")
            val cb = onLabel
            onLabel = null
            if (r.resultCode == RESULT_OK && name != null && cb != null) cb(name)
        }

    // ---------- لیست ----------

    private inner class RowAdapter : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
        var rows: List<Any> = emptyList()

        override fun getItemViewType(position: Int): Int = if (rows[position] is Item) 1 else 0

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val ctx = this@MainActivity
            val p = ctx.pal()
            if (viewType == 0) {
                val tv = ctx.label(R.style.Text_LabelLarge, "", p.onSurfaceVariant)
                tv.layoutDirection = View.LAYOUT_DIRECTION_RTL
                tv.setPadding(ctx.dp(4), ctx.dp(16), ctx.dp(4), ctx.dp(4))
                tv.layoutParams = RecyclerView.LayoutParams(MATCH, WRAP)
                return HeaderHolder(tv)
            }

            val card = ctx.card(p.surfaceContainerLow, 12)
            val cardLp = RecyclerView.LayoutParams(MATCH, WRAP)
            cardLp.setMargins(0, ctx.dp(4), 0, ctx.dp(4))
            card.layoutParams = cardLp
            card.isClickable = true
            card.isFocusable = true

            val row = LinearLayout(ctx)
            row.orientation = LinearLayout.HORIZONTAL
            row.gravity = Gravity.CENTER_VERTICAL
            row.layoutDirection = View.LAYOUT_DIRECTION_RTL
            row.setPadding(ctx.dp(12), ctx.dp(12), ctx.dp(12), ctx.dp(12))

            val badge = LinearLayout(ctx)
            badge.orientation = LinearLayout.VERTICAL
            badge.gravity = Gravity.CENTER
            val bTop = ctx.label(R.style.Text_TitleMedium, "", p.onSurface)
            bTop.gravity = Gravity.CENTER
            val bBottom = ctx.label(R.style.Text_LabelSmall, "", p.onSurface)
            bBottom.gravity = Gravity.CENTER
            badge.addView(bTop)
            badge.addView(bBottom)

            val texts = LinearLayout(ctx)
            texts.orientation = LinearLayout.VERTICAL
            val title = ctx.label(R.style.Text_TitleMedium, "", p.onSurface)
            val subRow = LinearLayout(ctx)
            subRow.orientation = LinearLayout.HORIZONTAL
            subRow.gravity = Gravity.CENTER_VERTICAL
            val dateTv = ctx.label(R.style.Text_BodySmall, "", p.onSurfaceVariant)
            texts.addView(title)
            texts.addView(subRow, ctx.lp(WRAP, WRAP, t = 4))

            val use = ctx.iconButton(R.drawable.ic_remove, p.secondaryContainer, p.onSecondaryContainer, 40, "مصرف")

            row.addView(badge, ctx.lp(ctx.dp(60), ctx.dp(60)))
            row.addView(texts, ctx.lp(0, WRAP, 1f, l = 12, r = 12))
            row.addView(use)
            card.addView(row)
            return RowHolder(card, badge, bTop, bBottom, title, subRow, dateTv, use)
        }

        override fun onBindViewHolder(h: RecyclerView.ViewHolder, position: Int) {
            val r = rows[position]
            if (h is HeaderHolder && r is String) {
                h.tv.text = r
                return
            }
            if (h is RowHolder && r is Item) bind(h, r)
        }

        private fun bind(h: RowHolder, item: Item) {
            val ctx = this@MainActivity
            val d = daysLeft(item)
            val colors = ctx.statusColors(d, Prefs.days(ctx))
            h.badge.background = ctx.roundBg(colors.first, 14)
            h.badgeTop.setTextColor(colors.second)
            h.badgeBottom.setTextColor(colors.second)
            when {
                d < 0 -> {
                    h.badgeTop.text = "منقضی"
                    h.badgeBottom.text = toFa("${-d}") + " روز پیش"
                }
                d == 0 -> {
                    h.badgeTop.text = "امروز"
                    h.badgeBottom.text = "آخرین روز"
                }
                else -> {
                    h.badgeTop.text = toFa("$d")
                    h.badgeBottom.text = "روز مانده"
                }
            }
            h.title.text = item.name + (if (item.qty > 1) "   ×" + toFa("${item.qty}") else "")
            h.subRow.removeAllViews()
            h.subRow.addView(ctx.catTag(item.cat))
            h.dateTv.text = Jalali.format(LocalDate.parse(item.date))
            h.subRow.addView(h.dateTv, ctx.lp(WRAP, WRAP, l = 8))
            val canEdit = Session.canEdit(ctx)
            h.use.visibility = if (canEdit) View.VISIBLE else View.GONE
            h.use.setOnClickListener { consume(item) }
            h.card.setOnClickListener { if (canEdit) showItemDialog(item.barcode, item, false) }
        }

        override fun getItemCount(): Int = rows.size
    }

    // ---------- ساخت صفحه ----------

    // کارت آماری Material 3 (outlined)؛ با لمس، لیست فیلتر می‌شود
    private fun statCardView(index: Int, caption: String, numColor: Int): MaterialCardView {
        val p = pal()
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(dp(12), dp(12), dp(12), dp(12))
        box.addView(label(R.style.Text_LabelMedium, caption, p.onSurfaceVariant))
        val num = label(R.style.Text_Stat, "۰", numColor)
        box.addView(num, lp(WRAP, WRAP, t = 2))
        statNums.add(num)
        val c = card(p.surfaceContainerLow, 12, p.outlineVariant)
        c.addView(box)
        c.isClickable = true
        c.isFocusable = true
        statCards.add(c)
        c.setOnClickListener {
            statusFilter = when (index) {
                0 -> 0
                1 -> if (statusFilter == 1) 0 else 1
                else -> if (statusFilter == 2) 0 else 2
            }
            refresh()
        }
        return c
    }

    private fun styleStat(c: MaterialCardView, on: Boolean) {
        val p = pal()
        c.setStrokeColor(if (on) p.primary else p.outlineVariant)
        c.strokeWidth = dp(if (on) 2 else 1)
    }

    private fun showMore(anchor: View) {
        val pm = PopupMenu(this, anchor)
        if (Session.loggedIn(this)) pm.menu.add(0, 3, 0, "همگام‌سازی الان")
        val g = pm.menu.add(0, 4, 1, "گروه‌بندی بر اساس دسته")
        g.isCheckable = true
        g.isChecked = groupByCat
        pm.menu.add(0, 2, 2, "تنظیمات")
        pm.setOnMenuItemClickListener { m ->
            when (m.itemId) {
                2 -> startActivity(Intent(this, SettingsActivity::class.java))
                3 -> {
                    Toast.makeText(this, "در حال همگام‌سازی...", Toast.LENGTH_SHORT).show()
                    SyncEngine.syncAsync(this)
                }
                4 -> {
                    groupByCat = !groupByCat
                    Prefs.setGroup(this, groupByCat)
                    refresh()
                }
            }
            true
        }
        pm.show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "Rz"
        if (!Session.configured(this)) {
            startActivity(Intent(this, LoginActivity::class.java))
            finish()
            return
        }
        val p = pal()
        groupByCat = Prefs.group(this)

        // نوار وضعیت هم‌رنگ پس‌زمینه
        window.statusBarColor = p.surface
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars =
            resources.getBoolean(R.bool.rz_light_bars)

        root = FrameLayout(this)
        root.layoutDirection = View.LAYOUT_DIRECTION_RTL

        val content = LinearLayout(this)
        content.orientation = LinearLayout.VERTICAL

        // ----- سربرگ: عنوان، وضعیت همگام‌سازی، دکمه‌های استاندارد 48dp -----
        val header = LinearLayout(this)
        header.orientation = LinearLayout.VERTICAL
        header.setPadding(dp(16), dp(8), dp(16), dp(4))

        val top = LinearLayout(this)
        top.orientation = LinearLayout.HORIZONTAL
        top.gravity = Gravity.CENTER_VERTICAL
        val titles = LinearLayout(this)
        titles.orientation = LinearLayout.VERTICAL
        titles.addView(label(R.style.Text_TitleLarge, "Rz", p.onSurface))
        subTv = label(R.style.Text_BodySmall, "", p.onSurfaceVariant)
        titles.addView(subTv)
        top.addView(titles, lp(0, WRAP, 1f))
        val todoBtn = iconButton(R.drawable.ic_checklist, Color.TRANSPARENT, p.onSurfaceVariant, 48, "یادآورها")
        todoBtn.setOnClickListener { startActivity(Intent(this, TodoActivity::class.java)) }
        val calBtn = iconButton(R.drawable.ic_calendar, Color.TRANSPARENT, p.onSurfaceVariant, 48, "تقویم")
        calBtn.setOnClickListener { startActivity(Intent(this, CalendarActivity::class.java)) }
        val moreBtn = iconButton(R.drawable.ic_more_vert, Color.TRANSPARENT, p.onSurfaceVariant, 48, "بیشتر")
        moreBtn.setOnClickListener { showMore(moreBtn) }
        top.addView(todoBtn, lp(dp(48), dp(48)))
        top.addView(calBtn, lp(dp(48), dp(48)))
        top.addView(moreBtn, lp(dp(48), dp(48)))
        header.addView(top, lp(MATCH, WRAP))

        // خلاصه‌ی یک‌خطی و کارت‌های آماری
        heroText = label(R.style.Text_BodyMedium, "", p.onSurfaceVariant)
        header.addView(heroText, lp(MATCH, WRAP, t = 2, b = 12, r = 0))
        val stats = LinearLayout(this)
        stats.orientation = LinearLayout.HORIZONTAL
        stats.addView(statCardView(0, "کل کالاها", p.onSurface), lp(0, WRAP, 1f, r = 4, l = 0))
        stats.addView(statCardView(1, "نزدیک انقضا", p.warning), lp(0, WRAP, 1f, l = 4, r = 4))
        stats.addView(statCardView(2, "منقضی", p.error), lp(0, WRAP, 1f, l = 4))
        header.addView(stats, lp(MATCH, WRAP))
        content.addView(header, lp(MATCH, WRAP))

        val body = LinearLayout(this)
        body.orientation = LinearLayout.VERTICAL
        body.setPadding(dp(16), dp(12), dp(16), 0)

        // ----- جستجو (با دکمه‌ی اسکن بارکد) -----
        val searchCard = card(p.surfaceContainerHigh, 28)
        val searchRow = LinearLayout(this)
        searchRow.orientation = LinearLayout.HORIZONTAL
        searchRow.gravity = Gravity.CENTER_VERTICAL
        searchRow.setPadding(dp(16), 0, dp(6), 0)
        val sIcon = ImageView(this)
        sIcon.setImageResource(R.drawable.ic_search)
        sIcon.imageTintList = android.content.res.ColorStateList.valueOf(p.onSurfaceVariant)
        searchEt = EditText(this)
        searchEt.background = null
        searchEt.hint = "جستجوی نام یا بارکد"
        searchEt.setHintTextColor(p.onSurfaceVariant)
        searchEt.setTextAppearance(R.style.Text_BodyLarge)
        searchEt.setTextColor(p.onSurface)
        searchEt.setSingleLine()
        searchEt.inputType = InputType.TYPE_CLASS_TEXT
        val scanSearch = iconButton(R.drawable.ic_camera, p.primaryContainer, p.onPrimaryContainer, 40, "اسکن بارکد برای جستجو")
        scanSearch.setOnClickListener {
            onScanned = { code ->
                searchEt.setText(code)
                searchEt.setSelection(searchEt.text.length)
            }
            scanLauncher.launch(Intent(this, ScanActivity::class.java))
        }
        searchRow.addView(sIcon, lp(dp(24), dp(24)))
        searchRow.addView(searchEt, lp(0, dp(52), 1f, l = 12, r = 4))
        searchRow.addView(scanSearch)
        searchCard.addView(searchRow, FrameLayout.LayoutParams(MATCH, dp(52)))
        body.addView(searchCard, lp(MATCH, dp(52)))

        // ----- دسته‌ها (دو سطحی: اصلی و زیردسته) -----
        val mainRow = LinearLayout(this)
        mainRow.orientation = LinearLayout.HORIZONTAL
        for (i in 0..CAT_MAINS.size) {
            val c = if (i == 0) filterChip("همه") else catChip(catColorIndex(CAT_MAINS[i - 1]), CAT_MAINS[i - 1])
            c.setOnClickListener {
                mainSel = i
                subSel = null
                updateChips()
                refresh()
            }
            mainChips.add(c)
            mainRow.addView(c, lp(WRAP, WRAP, l = 6))
        }
        val mainScroll = HorizontalScrollView(this)
        mainScroll.isHorizontalScrollBarEnabled = false
        mainScroll.addView(mainRow)
        body.addView(mainScroll, lp(MATCH, WRAP, t = 8))

        subRow = LinearLayout(this)
        subRow.orientation = LinearLayout.HORIZONTAL
        subScroll = HorizontalScrollView(this)
        subScroll.isHorizontalScrollBarEnabled = false
        subScroll.addView(subRow)
        subScroll.visibility = View.GONE
        body.addView(subScroll, lp(MATCH, WRAP, t = 4))
        updateChips()

        // ----- لیست -----
        adapter = RowAdapter()
        recycler = RecyclerView(this)
        recycler.layoutManager = LinearLayoutManager(this)
        recycler.adapter = adapter
        recycler.clipToPadding = false
        recycler.setPadding(0, dp(4), 0, dp(140))

        val swipeBg = Paint()
        swipeBg.color = p.error
        val swipe = object : ItemTouchHelper.SimpleCallback(0, ItemTouchHelper.LEFT or ItemTouchHelper.RIGHT) {
            override fun onMove(
                rv: RecyclerView, vh: RecyclerView.ViewHolder, target: RecyclerView.ViewHolder
            ): Boolean = false

            override fun getSwipeDirs(rv: RecyclerView, vh: RecyclerView.ViewHolder): Int =
                if (vh is RowHolder && Session.canDelete(this@MainActivity)) super.getSwipeDirs(rv, vh) else 0

            override fun onSwiped(vh: RecyclerView.ViewHolder, direction: Int) {
                val pos = vh.bindingAdapterPosition
                val r = adapter.rows.getOrNull(pos)
                if (r is Item) {
                    // قبل از حذف تایید می‌گیریم؛ اگر لغو شد، ردیف سر جایش برمی‌گردد
                    requestDelete(r) { adapter.notifyItemChanged(pos) }
                } else if (pos >= 0) {
                    adapter.notifyItemChanged(pos)
                }
            }

            override fun onChildDraw(
                c: Canvas, rv: RecyclerView, vh: RecyclerView.ViewHolder,
                dX: Float, dY: Float, actionState: Int, isCurrentlyActive: Boolean
            ) {
                val v = vh.itemView
                val topY = v.top.toFloat() + dp(4)
                val bottomY = v.bottom.toFloat() - dp(4)
                if (dX > 0) {
                    c.drawRoundRect(v.left.toFloat(), topY, v.left + dX, bottomY, dp(16).toFloat(), dp(16).toFloat(), swipeBg)
                } else if (dX < 0) {
                    c.drawRoundRect(v.right + dX, topY, v.right.toFloat(), bottomY, dp(16).toFloat(), dp(16).toFloat(), swipeBg)
                }
                super.onChildDraw(c, rv, vh, dX, dY, actionState, isCurrentlyActive)
            }
        }
        ItemTouchHelper(swipe).attachToRecyclerView(recycler)

        // حالت خالی
        emptyBox = LinearLayout(this)
        emptyBox.orientation = LinearLayout.VERTICAL
        emptyBox.gravity = Gravity.CENTER
        emptyBox.setPadding(dp(32), 0, dp(32), dp(80))
        val eIcon = ImageView(this)
        eIcon.setImageResource(R.drawable.ic_barcode)
        eIcon.imageTintList = android.content.res.ColorStateList.valueOf(p.onSurfaceVariant)
        emptyTitle = label(R.style.Text_TitleMedium, "", p.onSurface)
        emptyTitle.gravity = Gravity.CENTER
        emptyHint = label(R.style.Text_BodyMedium, "", p.onSurfaceVariant)
        emptyHint.gravity = Gravity.CENTER
        emptyBox.addView(eIcon, lp(dp(40), dp(40)))
        emptyBox.addView(emptyTitle, lp(WRAP, WRAP, t = 12))
        emptyBox.addView(emptyHint, lp(WRAP, WRAP, t = 4))

        val listFrame = FrameLayout(this)
        listFrame.addView(recycler, FrameLayout.LayoutParams(MATCH, MATCH))
        listFrame.addView(emptyBox, FrameLayout.LayoutParams(MATCH, MATCH, Gravity.CENTER))
        body.addView(listFrame, lp(MATCH, 0, 1f, t = 4))
        content.addView(body, lp(MATCH, 0, 1f))
        root.addView(content, FrameLayout.LayoutParams(MATCH, MATCH))

        // دکمه‌های شناور
        addFab = FloatingActionButton(this)
        addFab.setImageResource(R.drawable.ic_add)
        addFab.size = FloatingActionButton.SIZE_MINI
        addFab.backgroundTintList = android.content.res.ColorStateList.valueOf(p.secondaryContainer)
        addFab.imageTintList = android.content.res.ColorStateList.valueOf(p.onSecondaryContainer)
        addFab.contentDescription = "افزودن دستی"
        addFab.setOnClickListener { showItemDialog("", null, false) }

        scanFab = ExtendedFloatingActionButton(this)
        scanFab.text = "اسکن بارکد"
        scanFab.icon = ContextCompat.getDrawable(this, R.drawable.ic_camera)
        scanFab.backgroundTintList = android.content.res.ColorStateList.valueOf(p.primary)
        scanFab.setTextColor(p.onPrimary)
        scanFab.iconTint = android.content.res.ColorStateList.valueOf(p.onPrimary)
        scanFab.setOnClickListener { scanLauncher.launch(Intent(this, ScanActivity::class.java)) }

        fabBox = LinearLayout(this)
        fabBox.orientation = LinearLayout.VERTICAL
        fabBox.gravity = Gravity.END
        fabBox.addView(addFab, lp(WRAP, WRAP, b = 12, r = 8))
        fabBox.addView(scanFab, lp(WRAP, WRAP))
        val fabLp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.END)
        fabLp.setMargins(dp(16), dp(16), dp(16), dp(20))
        root.addView(fabBox, fabLp)
        setContentView(root)

        searchEt.doAfterTextChanged { refresh() }

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        scheduleReminder(this, true)
        scheduleSync(this, Session.loggedIn(this))
        handleIntent(intent)
    }

    private fun updateChips() {
        for ((i, c) in mainChips.withIndex()) c.isChecked = (i == mainSel)
        subRow.removeAllViews()
        if (mainSel == 0) {
            subScroll.visibility = View.GONE
            return
        }
        subScroll.visibility = View.VISIBLE
        val main = CAT_MAINS[mainSel - 1]
        val all = filterChip("همه‌ی " + main)
        all.isChecked = (subSel == null)
        all.setOnClickListener {
            subSel = null
            updateChips()
            refresh()
        }
        subRow.addView(all, lp(WRAP, WRAP, l = 6))
        for (sName in subsFor(this, main)) {
            val c = catChip(catColorIndex(makeCat(main, sName)), sName)
            c.isChecked = (subSel == sName)
            c.setOnClickListener {
                subSel = sName
                updateChips()
                refresh()
            }
            subRow.addView(c, lp(WRAP, WRAP, l = 6))
        }
    }

    // وقتی از اعلان یا ویجت باز شود، فقط کالاهای نزدیک انقضا و منقضی نشان داده می‌شود
    private fun handleIntent(i: Intent?) {
        if (i != null && i.getBooleanExtra("soon", false)) {
            statusFilter = 3
            i.removeExtra("soon")
            refresh()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!::root.isInitialized) return
        SyncEngine.onFinished = { r ->
            refresh()
            if (r.auth) showAuthDialog()
        }
        refresh()
        if (Session.invalid(this)) showAuthDialog()
        SyncEngine.syncAsync(this)
    }

    override fun onPause() {
        super.onPause()
        if (!::root.isInitialized) return
        SyncEngine.onFinished = null
    }

    private var authDialogShown = false

    // حساب غیرفعال شده یا کد باطل شده
    private fun showAuthDialog() {
        if (authDialogShown) return
        authDialogShown = true
        MaterialAlertDialogBuilder(this)
            .setTitle("نیاز به ورود دوباره")
            .setMessage("کد دسترسی این گوشی معتبر نیست یا حساب غیرفعال شده. می‌توانی دوباره وارد شوی، یا بدون سرور و با داده‌های همین گوشی ادامه بدهی.")
            .setCancelable(false)
            .setPositiveButton("ورود دوباره") { _, _ ->
                authDialogShown = false
                scheduleSync(this, false)
                Session.logout(this, false)
                startActivity(Intent(this, LoginActivity::class.java))
                finish()
            }
            .setNegativeButton("ادامه بدون سرور") { _, _ ->
                authDialogShown = false
                scheduleSync(this, false)
                Session.logout(this, true)
                refresh()
            }
            .show()
    }

    private fun updateSyncStatus() {
        if (!Session.loggedIn(this)) {
            subTv.text = "حالت محلی · داده‌ها فقط روی همین گوشی"
            return
        }
        val pending = Store.loadAll(this).count { it.dirty }
        val last = Session.lastOk(this)
        val t = if (last > 0) toFa(SimpleDateFormat("HH:mm", Locale.US).format(Date(last))) else "—"
        var line = Session.username(this) + " · " + Session.roleFa(Session.role(this)) + " · همگام در " + t
        if (pending > 0) line += " · " + toFa("$pending") + " تغییر در انتظار"
        if (SyncEngine.lastFailed) line += " · آفلاین"
        subTv.text = line
    }

    // ---------- داده ----------

    private fun refresh() {
        items = Store.load(this)
        items.sortBy { it.date }
        Store.syncReg(this, items)

        val warn = Prefs.days(this)
        var shown: List<Item> = items
        if (mainSel > 0) {
            val m = CAT_MAINS[mainSel - 1]
            val sb = subSel
            shown = shown.filter { catMain(it.cat) == m && (sb == null || catSub(it.cat) == sb) }
        }
        shown = when (statusFilter) {
            1 -> shown.filter { daysLeft(it) in 0..warn }
            2 -> shown.filter { daysLeft(it) < 0 }
            3 -> shown.filter { daysLeft(it) <= warn }
            else -> shown
        }
        val q = searchEt.text.toString().trim()
        if (q.isNotEmpty()) {
            val qd = normDigits(q)
            shown = shown.filter {
                it.name.contains(q, true) || it.barcode.contains(qd) || catLabel(it.cat).contains(q, true)
            }
        }

        val rows = ArrayList<Any>()
        if (groupByCat) {
            val grouped = shown.groupBy { it.cat }
            val order = grouped.keys.sortedWith(
                compareBy<String>({ CAT_MAINS.indexOf(catMain(it)).let { i -> if (i < 0) 99 else i } }, { catSub(it) ?: "" })
            )
            for (cat in order) {
                val g = grouped[cat] ?: continue
                rows.add(catLabel(cat) + "  ·  " + toFa("${g.size}"))
                rows.addAll(g)
            }
        } else {
            rows.addAll(shown)
        }
        // به‌روزرسانی با انیمیشن ظریفِ اضافه/حذف/جابه‌جایی (به‌جای بازسازی کل لیست)
        val oldRows = adapter.rows
        adapter.rows = rows
        DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize(): Int = oldRows.size
            override fun getNewListSize(): Int = rows.size
            override fun areItemsTheSame(o: Int, n: Int): Boolean {
                val a = oldRows[o]
                val b = rows[n]
                return if (a is Item && b is Item) a.id == b.id else a == b
            }

            override fun areContentsTheSame(o: Int, n: Int): Boolean = oldRows[o] == rows[n]
        }).dispatchUpdatesTo(adapter)

        // کارت‌های خلاصه
        var expired = 0
        var soon = 0
        for (item in items) {
            val d = daysLeft(item)
            if (d < 0) expired++ else if (d <= warn) soon++
        }
        statNums[0].text = toFa("${items.size}")
        statNums[1].text = toFa("$soon")
        statNums[2].text = toFa("$expired")
        for ((i, c) in statCards.withIndex()) {
            val on = (i == 0 && statusFilter == 0) || (i == 1 && (statusFilter == 1 || statusFilter == 3)) ||
                (i == 2 && (statusFilter == 2 || statusFilter == 3))
            styleStat(c, on)
        }
        heroText.text = when {
            items.isEmpty() -> "اولین کالا را اضافه کن"
            expired > 0 -> toFa("$expired") + " کالا منقضی شده"
            soon > 0 -> toFa("$soon") + " کالا نزدیک انقضاست"
            else -> "همه‌چیز مرتب است ✓"
        }

        if (items.isEmpty()) {
            emptyTitle.text = "هنوز کالایی ثبت نشده"
            emptyHint.text = "با دکمه‌ی «اسکن بارکد» اولین کالا را اضافه کن"
        } else {
            emptyTitle.text = if (statusFilter != 0) "موردی پیدا نشد ✓" else "کالایی پیدا نشد"
            emptyHint.text = if (statusFilter != 0) "کالایی با این وضعیت وجود ندارد" else "جستجو یا دسته را عوض کن"
        }
        emptyBox.visibility = if (rows.isEmpty()) View.VISIBLE else View.GONE
        fabBox.visibility = if (Session.canEdit(this)) View.VISIBLE else View.GONE
        updateSyncStatus()
    }

    // ---------- مصرف، حذف و بازگردانی ----------

    private fun showUndo(msg: String, snapshot: List<Item>) {
        val sb = Snackbar.make(root, msg, Snackbar.LENGTH_LONG)
        sb.setAction("بازگردانی") {
            Store.save(this, snapshot)
            refresh()
        }
        if (fabBox.visibility == View.VISIBLE) sb.setAnchorView(fabBox)
        sb.show()
    }

    private fun consume(item: Item) {
        if (!Session.canEdit(this)) return
        val snap = items.toList()
        if (Store.consume(this, item.id)) {
            refresh()
            val msg = if (item.qty > 1) "«" + item.name + "» مصرف شد؛ " + toFa("${item.qty - 1}") + " عدد مانده"
            else "«" + item.name + "» تمام شد و حذف شد"
            showUndo(msg, snap)
        }
    }

    private fun kv(key: String, value: String): LinearLayout {
        val p = pal()
        val r = LinearLayout(this)
        r.orientation = LinearLayout.HORIZONTAL
        r.addView(label(R.style.Text_BodyMedium, key, p.onSurfaceVariant), lp(WRAP, WRAP, r = 12))
        val v = label(R.style.Text_BodyMedium, value, p.onSurface)
        v.gravity = Gravity.START
        r.addView(v, lp(0, WRAP, 1f))
        return r
    }

    // پیش از حذف، اطلاعات کالا نشان داده می‌شود تا کاربر مطمئن باشد چه چیزی پاک می‌شود
    private fun requestDelete(item: Item, onCancel: (() -> Unit)? = null) {
        if (!Session.canDelete(this)) {
            onCancel?.invoke()
            return
        }
        val p = pal()
        val d = daysLeft(item)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(24), dp(8), dp(24), 0)

        val infoCard = card(p.surfaceContainerHigh, 16)
        val info = LinearLayout(this)
        info.orientation = LinearLayout.VERTICAL
        info.setPadding(dp(16), dp(14), dp(16), dp(14))
        val head = LinearLayout(this)
        head.orientation = LinearLayout.HORIZONTAL
        head.gravity = Gravity.CENTER_VERTICAL
        head.addView(label(R.style.Text_TitleMedium, item.name, p.onSurface), lp(0, WRAP, 1f))
        head.addView(catTag(item.cat))
        info.addView(head)
        info.addView(kv("تعداد", toFa("${item.qty}")), lp(MATCH, WRAP, t = 10))
        info.addView(
            kv("تاریخ انقضا", Jalali.format(LocalDate.parse(item.date)) + "  (" + statusText(d) + ")"),
            lp(MATCH, WRAP, t = 4)
        )
        if (item.barcode.isNotEmpty()) {
            val code = kv("بارکد", item.barcode)
            code.layoutDirection = View.LAYOUT_DIRECTION_RTL
            info.addView(code, lp(MATCH, WRAP, t = 4))
        }
        infoCard.addView(info)
        box.addView(infoCard, lp(MATCH, WRAP))

        val note = if (Session.loggedIn(this)) "این کالا از همه‌ی گوشی‌های همگام هم حذف می‌شود. تا چند ثانیه می‌توانی بازگردانی کنی."
        else "این کالا از همین گوشی حذف می‌شود. تا چند ثانیه می‌توانی بازگردانی کنی."
        box.addView(label(R.style.Text_BodySmall, note, p.onSurfaceVariant), lp(MATCH, WRAP, t = 12))

        var confirmed = false
        val dlg = MaterialAlertDialogBuilder(this)
            .setTitle("این کالا حذف شود؟")
            .setView(box)
            .setPositiveButton("حذف") { _, _ ->
                confirmed = true
                deleteItem(item)
            }
            .setNegativeButton("لغو", null)
            .setOnDismissListener { if (!confirmed) onCancel?.invoke() }
            .create()
        dlg.show()
        dlg.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setTextColor(p.error)
    }

    private fun deleteItem(item: Item) {
        if (!Session.canDelete(this)) return
        val idx = items.indexOfFirst { it.id == item.id }
        if (idx < 0) return
        val snap = items.toList()
        items.removeAt(idx)
        Store.save(this, items)
        refresh()
        showUndo("«" + item.name + "» حذف شد", snap)
    }

    // ---------- اسکن ----------

    private fun handleScan(code: String) {
        val matches = items.filter { it.barcode == code }
        if (matches.isEmpty()) {
            showItemDialog(code, null, true)
            return
        }
        val labels = matches.map {
            it.name + " (×" + toFa("${it.qty}") + ") — " + Jalali.format(LocalDate.parse(it.date))
        }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("این بارکد قبلا ثبت شده")
            .setItems(labels) { _, i -> showItemDialog(code, matches[i], true) }
            .setNeutralButton("ثبت جدید با تاریخ دیگر") { _, _ -> showItemDialog(code, null, true) }
            .setNegativeButton("لغو", null)
            .show()
    }

    // اسم و دسته‌ی یک بارکد را از کالاها یا فهرست بارکدها پیدا می‌کند
    private fun lookup(code: String): Pair<String, String>? {
        if (code.isEmpty()) return null
        val a = items.firstOrNull { it.barcode == code }
        if (a != null) return Pair(a.name, a.cat)
        val r = Store.loadReg(this).firstOrNull { it.barcode == code }
        if (r != null) return Pair(r.name, r.cat)
        return null
    }

    // ---------- انتخاب تاریخ ----------

    private fun pickDate(target: EditText) {
        val cur = Jalali.parse(target.text.toString()) ?: LocalDate.now().plusDays(30)
        val j = Jalali.g2j(cur.year, cur.monthValue, cur.dayOfMonth)

        val yearP = NumberPicker(this).apply {
            minValue = j[0] - 2
            maxValue = j[0] + 10
            value = j[0]
            wrapSelectorWheel = false
        }
        val monthP = NumberPicker(this).apply {
            minValue = 1
            maxValue = 12
            value = j[1]
        }
        val dayP = NumberPicker(this).apply {
            minValue = 1
            maxValue = if (j[1] > 6) 30 else 31
            value = j[2]
        }
        monthP.setOnValueChangedListener { _, _, nv -> dayP.maxValue = if (nv > 6) 30 else 31 }

        val p = pal()
        fun col(caption: String, np: NumberPicker): LinearLayout {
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
        box.addView(col("روز", dayP), lp(0, WRAP, 1f))

        MaterialAlertDialogBuilder(this)
            .setTitle("تاریخ انقضا (شمسی)")
            .setView(box)
            .setPositiveButton("تایید") { _, _ ->
                val txt = String.format(Locale.US, "%04d/%02d/%02d", yearP.value, monthP.value, dayP.value)
                if (Jalali.parse(txt) == null) {
                    Toast.makeText(this, "تاریخ نامعتبر است", Toast.LENGTH_SHORT).show()
                } else {
                    target.setText(toFa(txt))
                }
            }
            .setNegativeButton("لغو", null)
            .show()
    }

    // ---------- فرم افزودن / ویرایش کالا ----------
    // existing == null یعنی کالای جدید، وگرنه ویرایش.
    // fromScan: فرم بعد از اسکن بارکد باز شده (برای «اسکن پشت‌سرهم»)

    private fun showItemDialog(barcode: String, existing: Item?, fromScan: Boolean) {
        if (!Session.canEdit(this)) {
            Toast.makeText(this, "حساب «ناظر» فقط اجازه‌ی دیدن دارد", Toast.LENGTH_SHORT).show()
            return
        }
        val p = pal()
        val pre = if (existing != null) null else lookup(barcode)
        val dlg = BottomSheetDialog(this)

        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.layoutDirection = View.LAYOUT_DIRECTION_RTL
        box.setPadding(dp(20), dp(8), dp(20), dp(20))

        // سربرگ
        val header = LinearLayout(this)
        header.orientation = LinearLayout.HORIZONTAL
        header.gravity = Gravity.CENTER_VERTICAL
        header.addView(
            label(R.style.Text_TitleLarge, if (existing != null) "ویرایش کالا" else "کالای جدید", p.onSurface),
            lp(0, WRAP, 1f)
        )
        if (existing != null && Session.canDelete(this)) {
            val del = iconButton(R.drawable.ic_delete, Color.TRANSPARENT, p.error, 44, "حذف")
            del.setOnClickListener {
                dlg.dismiss()
                requestDelete(existing)
            }
            header.addView(del)
        }
        box.addView(header, lp(MATCH, dp(48)))

        // پیام خطا (چند ثانیه می‌ماند و خودش پاک می‌شود)
        val errCard = card(p.errorContainer, 12)
        errCard.visibility = View.GONE
        val errTv = label(R.style.Text_BodyMedium, "", p.onErrorContainer)
        errTv.setPadding(dp(12), dp(10), dp(12), dp(10))
        errCard.addView(errTv)
        box.addView(errCard, lp(MATCH, WRAP, t = 4, b = 4))
        val hideErr = Runnable { errCard.visibility = View.GONE }
        fun showErr(msg: String) {
            errTv.text = msg
            errCard.visibility = View.VISIBLE
            errCard.removeCallbacks(hideErr)
            errCard.postDelayed(hideErr, 3000)
        }

        // بارکد
        val bcF = textField("بارکد (اختیاری)", ltr = true)
        bcF.et.setText(barcode)
        bcF.til.endIconMode = TextInputLayout.END_ICON_CUSTOM
        bcF.til.setEndIconDrawable(R.drawable.ic_camera)
        bcF.til.endIconContentDescription = "اسکن بارکد"
        box.addView(bcF.til, lp(MATCH, WRAP, t = 8))

        // نام
        val nameF = textField("نام کالا")
        nameF.et.setText(existing?.name ?: pre?.first ?: "")
        nameF.til.endIconMode = TextInputLayout.END_ICON_CUSTOM
        nameF.til.setEndIconDrawable(R.drawable.ic_camera)
        nameF.til.endIconContentDescription = "خواندن اسم از روی لیبل کالا"
        nameF.til.setEndIconOnClickListener {
            onLabel = { text ->
                nameF.et.setText(text)
                nameF.et.setSelection(nameF.et.text?.length ?: 0)
            }
            labelLauncher.launch(Intent(this, LabelScanActivity::class.java))
        }
        box.addView(nameF.til, lp(MATCH, WRAP, t = 12))

        // دسته (شاخه‌ای)
        val picker = CategoryPicker(this, existing?.cat ?: pre?.second ?: DEFAULT_CAT)
        box.addView(picker.view, lp(MATCH, WRAP))

        // اسکن بارکد از داخل فرم
        bcF.til.setEndIconOnClickListener {
            onScanned = { code ->
                bcF.et.setText(code)
                val f = lookup(code)
                if (f != null) {
                    if (nameF.et.text.toString().trim().isEmpty()) nameF.et.setText(f.first)
                    picker.setValue(f.second)
                }
            }
            scanLauncher.launch(Intent(this, ScanActivity::class.java))
        }

        // تعداد
        val qtyEt = EditText(this)
        qtyEt.background = null
        qtyEt.setText(if (existing != null) "${existing.qty}" else "1")
        qtyEt.inputType = InputType.TYPE_CLASS_NUMBER
        qtyEt.gravity = Gravity.CENTER
        qtyEt.setTextAppearance(R.style.Text_TitleLarge)
        qtyEt.setTextColor(p.onSurface)
        fun bump(delta: Int) {
            val cur = normDigits(qtyEt.text.toString()).trim().toIntOrNull() ?: 1
            val n = cur + delta
            qtyEt.setText("${if (n < 1) 1 else n}")
        }
        val minus = iconButton(R.drawable.ic_remove, p.secondaryContainer, p.onSecondaryContainer, 44, "کم کردن")
        val plus = iconButton(R.drawable.ic_add, p.secondaryContainer, p.onSecondaryContainer, 44, "زیاد کردن")
        minus.setOnClickListener { bump(-1) }
        plus.setOnClickListener { bump(1) }
        val qtyRow = LinearLayout(this)
        qtyRow.orientation = LinearLayout.HORIZONTAL
        qtyRow.gravity = Gravity.CENTER_VERTICAL
        qtyRow.addView(label(R.style.Text_LabelLarge, "تعداد", p.onSurfaceVariant), lp(0, WRAP, 1f))
        qtyRow.addView(minus)
        qtyRow.addView(qtyEt, lp(dp(64), WRAP))
        qtyRow.addView(plus)
        box.addView(qtyRow, lp(MATCH, WRAP, t = 16))

        // تاریخ: تایپ، تقویم یا خواندن از روی بسته
        val dateF = textField("تاریخ انقضا")
        dateF.til.helperText = "شمسی، مثلا " + Jalali.format(LocalDate.now().plusDays(30))
        if (existing != null) dateF.et.setText(Jalali.format(LocalDate.parse(existing.date)))
        val pickBtn = iconButton(R.drawable.ic_calendar, p.secondaryContainer, p.onSecondaryContainer, 48, "تقویم")
        pickBtn.setOnClickListener { pickDate(dateF.et) }
        val camBtn = iconButton(R.drawable.ic_camera, p.secondaryContainer, p.onSecondaryContainer, 48, "خواندن تاریخ با دوربین")
        camBtn.setOnClickListener {
            onDate = { d ->
                dateF.et.setText(Jalali.format(d))
                Toast.makeText(this, "تاریخ از روی بسته پر شد؛ یک بار بررسی‌اش کن", Toast.LENGTH_LONG).show()
            }
            dateLauncher.launch(Intent(this, DateScanActivity::class.java))
        }
        val dateRow = LinearLayout(this)
        dateRow.orientation = LinearLayout.HORIZONTAL
        dateRow.gravity = Gravity.TOP
        dateRow.addView(dateF.til, lp(0, WRAP, 1f))
        dateRow.addView(pickBtn, lp(dp(48), dp(48), t = 4, l = 8))
        dateRow.addView(camBtn, lp(dp(48), dp(48), t = 4, l = 8))
        box.addView(dateRow, lp(MATCH, WRAP, t = 16))

        // میان‌بر: به تاریخ داخل فیلد اضافه می‌شود (اگر خالی بود، از امروز)
        val chipRow = LinearLayout(this)
        chipRow.orientation = LinearLayout.HORIZONTAL
        fun quick(caption: String, f: (LocalDate) -> LocalDate) {
            val c = actionChip(caption)
            c.setOnClickListener {
                val base = Jalali.parse(dateF.et.text.toString()) ?: LocalDate.now()
                dateF.et.setText(Jalali.format(f(base)))
            }
            chipRow.addView(c, lp(WRAP, WRAP, l = 6))
        }
        quick("امروز") { LocalDate.now() }
        quick("+۱ هفته") { it.plusDays(7) }
        quick("+۱ ماه") { addJalaliMonths(it, 1) }
        quick("+۳ ماه") { addJalaliMonths(it, 3) }
        quick("+۶ ماه") { addJalaliMonths(it, 6) }
        quick("+۱ سال") { addJalaliMonths(it, 12) }
        quick("+۲ سال") { addJalaliMonths(it, 24) }
        val quickScroll = HorizontalScrollView(this)
        quickScroll.isHorizontalScrollBarEnabled = false
        quickScroll.addView(chipRow)
        box.addView(
            label(R.style.Text_BodySmall, "میان‌بر به تاریخ بالا اضافه می‌شود. مثلا تاریخ تولید را بخوان و «+۱ سال» بزن.", p.onSurfaceVariant),
            lp(WRAP, WRAP, t = 4, b = 4)
        )
        box.addView(quickScroll, lp(MATCH, WRAP))

        // دکمه‌ها
        val saveBtn = filledButton("ذخیره", R.drawable.ic_check)
        val cancelBtn = outlinedButton("لغو")
        cancelBtn.setOnClickListener { dlg.dismiss() }
        val btnRow = LinearLayout(this)
        btnRow.orientation = LinearLayout.HORIZONTAL
        btnRow.addView(saveBtn, lp(0, dp(52), 2f, r = 6))
        btnRow.addView(cancelBtn, lp(0, dp(52), 1f, l = 6))
        box.addView(btnRow, lp(MATCH, WRAP, t = 24))

        saveBtn.setOnClickListener {
            val n = nameF.et.text.toString().trim()
            if (n.isEmpty()) {
                showErr("نام کالا را وارد کن")
                return@setOnClickListener
            }
            val d = Jalali.parse(dateF.et.text.toString())
            if (d == null) {
                showErr("تاریخ نامعتبر است؛ مثلا " + Jalali.format(LocalDate.now().plusDays(30)))
                return@setOnClickListener
            }
            val q = normDigits(qtyEt.text.toString()).trim().toIntOrNull() ?: 1
            val bc = normDigits(bcF.et.text.toString()).trim()
            val cat = picker.value
            val iso = d.toString()
            val item = Item(
                bc, n, iso, if (q < 1) 1 else q, cat,
                id = existing?.id ?: java.util.UUID.randomUUID().toString()
            )
            var merged = false
            if (existing != null) {
                val idx = items.indexOfFirst { it.id == existing.id }
                if (idx >= 0) items[idx] = item else items.add(item)
            } else {
                // اگر همین کالا با همین تاریخ قبلا ثبت شده، فقط تعدادش زیاد می‌شود
                val idx = items.indexOfFirst {
                    it.date == iso && (
                        (bc.isNotEmpty() && it.barcode == bc) ||
                            (bc.isEmpty() && it.barcode.isEmpty() && it.name == n)
                        )
                }
                if (idx >= 0) {
                    val old = items[idx]
                    items[idx] = old.copy(qty = old.qty + item.qty)
                    merged = true
                } else {
                    items.add(item)
                }
            }
            Store.save(this, items)
            Store.upsertReg(this, bc, n, cat)
            refresh()
            dlg.dismiss()
            if (merged) {
                Toast.makeText(this, "به تعداد کالای قبلی (با همین تاریخ) اضافه شد", Toast.LENGTH_SHORT).show()
            }
            if (fromScan && Prefs.continuous(this)) {
                Toast.makeText(this, "ذخیره شد. بارکد بعدی را اسکن کن", Toast.LENGTH_SHORT).show()
                scanLauncher.launch(Intent(this, ScanActivity::class.java))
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
}
