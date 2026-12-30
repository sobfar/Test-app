package com.rz.app

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Bundle
import android.util.Size
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.Toast
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.core.content.ContextCompat
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.slider.Slider
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.time.LocalDate
import android.graphics.Bitmap
import android.graphics.Matrix
import android.widget.ProgressBar
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import com.google.android.gms.tasks.Tasks
import com.google.android.material.card.MaterialCardView
import com.googlecode.tesseract.android.TessBaseAPI
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.concurrent.Executors

// کادر راهنما: اطراف تیره، کادر گوشه‌گرد و خط وسط
class ViewfinderView(
    context: Context,
    private val ratio: Float,
    private val topPos: Float
) : View(context) {
    private val d = context.resources.displayMetrics.density
    private val dim = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#99000000") }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 3f * d
    }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#55A5E8")
        strokeWidth = 2f * d
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val fw = w * 0.88f
        val fh = fw * ratio
        val cx = w / 2f
        val cy = h * topPos
        val frame = RectF(cx - fw / 2f, cy - fh / 2f, cx + fw / 2f, cy + fh / 2f)
        val r = 20f * d

        val scrim = Path()
        scrim.fillType = Path.FillType.EVEN_ODD
        scrim.addRect(0f, 0f, w, h, Path.Direction.CW)
        scrim.addRoundRect(frame, r, r, Path.Direction.CW)
        canvas.drawPath(scrim, dim)
        canvas.drawRoundRect(frame, r, r, stroke)
        canvas.drawLine(frame.left + 16f * d, cy, frame.right - 16f * d, cy, line)
    }
}

fun Context.hintPill(text: String): TextView {
    val t = TextView(this)
    t.setTextAppearance(R.style.Text_BodyMedium)
    t.text = text
    t.setTextColor(Color.WHITE)
    t.gravity = Gravity.CENTER
    t.background = roundBg(Color.parseColor("#B3000000"), 20)
    t.setPadding(dp(16), dp(8), dp(16), dp(8))
    return t
}

// دکمه‌ی گرد کنترل روی تصویر دوربین
fun Context.camButton(iconRes: Int, desc: String): ImageButton =
    iconButton(iconRes, Color.parseColor("#80000000"), Color.WHITE, 56, desc)

fun styleTorch(b: ImageButton, on: Boolean) {
    val ctx = b.context
    val bg = if (on) Color.parseColor("#D99527") else Color.parseColor("#80000000")
    val tint = if (on) Color.parseColor("#2B1700") else Color.WHITE
    b.background = android.graphics.drawable.RippleDrawable(
        android.content.res.ColorStateList.valueOf(withAlpha(tint, 0x2E)),
        ctx.roundBg(bg, 28), null
    )
    b.imageTintList = android.content.res.ColorStateList.valueOf(tint)
}

// فوکوس روی نقطه‌ی مشخصی از تصویر (با قفل خودکار بعد از ۳ ثانیه)
fun focusAt(camera: Camera?, previewView: PreviewView, x: Float, y: Float) {
    val cam = camera ?: return
    if (previewView.width <= 0) return
    val pt = previewView.meteringPointFactory.createPoint(x, y)
    val action = FocusMeteringAction.Builder(pt, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
        .setAutoCancelDuration(3, TimeUnit.SECONDS)
        .build()
    cam.cameraControl.startFocusAndMetering(action)
}

class ScanActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var flashBtn: ImageButton
    private lateinit var refreshBtn: ImageButton
    private val executor = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var camera: Camera? = null
    private var torchOn = false
    private var done = false

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startCamera() else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "اسکن بارکد"

        val frame = FrameLayout(this)
        previewView = PreviewView(this)
        frame.addView(previewView, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(ViewfinderView(this, 0.5f, 0.36f), FrameLayout.LayoutParams(MATCH, MATCH))

        // لمس تصویر = فوکوس روی همان نقطه
        previewView.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) focusAt(camera, previewView, e.x, e.y)
            true
        }

        val hint = hintPill("بارکد را وسط کادر بگیر؛ گوشی ثابت و ۱۵ تا ۲۰ سانت دورتر")
        val hintLp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        hintLp.topMargin = dp(24)
        frame.addView(hint, hintLp)

        // دکمه‌ها: فوکوس/راه‌اندازی دوباره‌ی دوربین و فلش
        refreshBtn = camButton(R.drawable.ic_refresh, "فوکوس دوباره و روشن کردن دوباره‌ی دوربین")
        flashBtn = camButton(R.drawable.ic_flash, "فلش")
        flashBtn.visibility = View.GONE
        val controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER
        controls.addView(refreshBtn, lp(dp(56), dp(56), r = 12))
        controls.addView(flashBtn, lp(dp(56), dp(56), l = 12))
        val cl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        cl.bottomMargin = dp(48)
        frame.addView(controls, cl)

        refreshBtn.setOnClickListener {
            Toast.makeText(this, "دوربین دوباره راه‌اندازی شد", Toast.LENGTH_SHORT).show()
            bind()
        }
        flashBtn.setOnClickListener {
            torchOn = !torchOn
            camera?.cameraControl?.enableTorch(torchOn)
            styleTorch(flashBtn, torchOn)
        }
        styleTorch(flashBtn, false)
        setContentView(frame)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            provider = future.get()
            val pv = Preview.Builder().build()
            pv.setSurfaceProvider(previewView.surfaceProvider)
            preview = pv

            val options = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
                    Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39,
                    Barcode.FORMAT_QR_CODE
                )
                .build()
            val scanner = BarcodeScanning.getClient(options)

            val an = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            an.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null || done) {
                    proxy.close()
                } else {
                    val img = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(img)
                        .addOnSuccessListener { codes ->
                            val v = codes.firstOrNull()?.rawValue
                            if (v != null && !done) {
                                done = true
                                ScanFeedback.success(this@ScanActivity)
                                setResult(RESULT_OK, Intent().putExtra("code", v))
                                finish()
                            }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
            }
            analysis = an
            bind()
        }, ContextCompat.getMainExecutor(this))
    }

    // اتصال (یا اتصال دوباره‌ی) دوربین؛ بعدش فوکوس از اول انجام می‌شود
    private fun bind() {
        val prov = provider ?: return
        val pv = preview ?: return
        val an = analysis ?: return
        prov.unbindAll()
        val cam = prov.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, an)
        camera = cam
        val hasFlash = cam.cameraInfo.hasFlashUnit()
        flashBtn.visibility = if (hasFlash) View.VISIBLE else View.GONE
        if (hasFlash && torchOn) cam.cameraControl.enableTorch(true)
        previewView.postDelayed({
            focusAt(camera, previewView, previewView.width / 2f, previewView.height * 0.36f)
        }, 400)
    }
}

// ---------- خواندن تاریخ از روی بسته با دوربین (OCR) ----------
//
// برای دقت بیشتر:
//  - تصویر با رزولوشن بالا تحلیل می‌شود
//  - یک تاریخ فقط وقتی پیشنهاد می‌شود که در چند فریم پشت‌سرهم یکسان خوانده شده باشد
//  - نوع تاریخ (انقضا / تولید) از کلمه‌های EXP, BB, MFG و ... تشخیص داده می‌شود
//  - اگر تاریخ چند معنی داشت (مثلا ۰۵/۰۳/۲۷)، برداشت‌های ممکن به کاربر نشان داده می‌شود
//  - لمس تصویر = فوکوس، دکمه‌ی فوکوس مجدد، نوار زوم و فلش برای نوشته‌های ریز
class DateScanActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var flashBtn: ImageButton
    private lateinit var statusTv: TextView
    private lateinit var candBox: LinearLayout
    private val executor = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var analysis: ImageAnalysis? = null
    private var camera: Camera? = null
    private var torchOn = false
    private val recent = ArrayDeque<List<DateCandidate>>()
    private var shownKeys = ""
    private var finished = false
    private val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startCamera() else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "خواندن تاریخ"
        val p = pal()

        val frame = FrameLayout(this)
        previewView = PreviewView(this)
        frame.addView(previewView, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(ViewfinderView(this, 0.28f, 0.24f), FrameLayout.LayoutParams(MATCH, MATCH))

        previewView.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) focusAt(camera, previewView, e.x, e.y)
            true
        }

        val hint = hintPill("تاریخ چاپ‌شده را داخل کادر بگیر؛ واضح و بدون سایه. برای فوکوس روی تصویر بزن")
        val hintLp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        hintLp.topMargin = dp(24)
        hintLp.leftMargin = dp(16)
        hintLp.rightMargin = dp(16)
        frame.addView(hint, hintLp)

        // پنل پایین
        val panel = card(p.surface, 28)
        val inner = LinearLayout(this)
        inner.orientation = LinearLayout.VERTICAL
        inner.layoutDirection = View.LAYOUT_DIRECTION_RTL
        inner.setPadding(dp(16), dp(16), dp(16), dp(12))

        statusTv = label(R.style.Text_BodyMedium, "در حال خواندن...", p.onSurface)
        inner.addView(statusTv)

        candBox = LinearLayout(this)
        candBox.orientation = LinearLayout.VERTICAL
        inner.addView(candBox, lp(MATCH, WRAP, t = 4))

        val zoomRow = LinearLayout(this)
        zoomRow.orientation = LinearLayout.HORIZONTAL
        zoomRow.gravity = Gravity.CENTER_VERTICAL
        zoomRow.addView(label(R.style.Text_LabelLarge, "زوم", p.onSurfaceVariant))
        val zoom = Slider(this)
        zoom.valueFrom = 0f
        zoom.valueTo = 1f
        zoom.value = 0f
        zoom.addOnChangeListener { _, v, _ -> camera?.cameraControl?.setLinearZoom(v) }
        zoomRow.addView(zoom, lp(0, WRAP, 1f, l = 8, r = 8))

        val refreshBtn = iconButton(R.drawable.ic_refresh, p.secondaryContainer, p.onSecondaryContainer, 44, "فوکوس دوباره و روشن کردن دوباره‌ی دوربین")
        refreshBtn.setOnClickListener {
            Toast.makeText(this, "دوربین دوباره راه‌اندازی شد", Toast.LENGTH_SHORT).show()
            recent.clear()
            bind()
        }
        flashBtn = iconButton(R.drawable.ic_flash, p.secondaryContainer, p.onSecondaryContainer, 44, "فلش")
        flashBtn.visibility = View.GONE
        flashBtn.setOnClickListener {
            torchOn = !torchOn
            camera?.cameraControl?.enableTorch(torchOn)
            val bg = if (torchOn) p.primary else p.secondaryContainer
            val fg = if (torchOn) p.onPrimary else p.onSecondaryContainer
            flashBtn.background = android.graphics.drawable.RippleDrawable(
                android.content.res.ColorStateList.valueOf(withAlpha(fg, 0x2E)), roundBg(bg, 22), null
            )
            flashBtn.imageTintList = android.content.res.ColorStateList.valueOf(fg)
        }
        zoomRow.addView(refreshBtn, lp(dp(44), dp(44), l = 4))
        zoomRow.addView(flashBtn, lp(dp(44), dp(44), l = 4))
        inner.addView(zoomRow, lp(MATCH, WRAP, t = 8))
        panel.addView(inner)

        val panelLp = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM)
        panelLp.setMargins(dp(12), 0, dp(12), dp(12))
        frame.addView(panel, panelLp)
        setContentView(frame)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            provider = future.get()
            val pv = Preview.Builder().build()
            pv.setSurfaceProvider(previewView.surfaceProvider)
            preview = pv

            val selector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()
            val an = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            an.setAnalyzer(executor) { proxy ->
                val media = proxy.image
                if (media == null || finished) {
                    proxy.close()
                } else {
                    val img = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    recognizer.process(img)
                        .addOnSuccessListener { vt ->
                            val lines = ArrayList<String>()
                            for (b in vt.textBlocks) {
                                for (l in b.lines) lines.add(l.text)
                            }
                            onFrame(lines)
                        }
                        .addOnCompleteListener { proxy.close() }
                }
            }
            analysis = an
            bind()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bind() {
        val prov = provider ?: return
        val pv = preview ?: return
        val an = analysis ?: return
        prov.unbindAll()
        val cam = prov.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, an)
        camera = cam
        val hasFlash = cam.cameraInfo.hasFlashUnit()
        flashBtn.visibility = if (hasFlash) View.VISIBLE else View.GONE
        if (hasFlash && torchOn) cam.cameraControl.enableTorch(true)
        previewView.postDelayed({
            focusAt(camera, previewView, previewView.width / 2f, previewView.height * 0.24f)
        }, 400)
    }

    private fun onFrame(lines: List<String>) {
        if (finished) return
        val cands = DateOcr.parse(lines, LocalDate.now())
        recent.addLast(cands)
        if (recent.size > 10) recent.removeFirst()

        // هر تاریخ باید حداقل در ۳ فریم از ۱۰ فریم آخر دیده شده باشد
        val counts = HashMap<String, Int>()
        val latest = LinkedHashMap<String, DateCandidate>()
        for (f in recent) {
            val seen = HashSet<String>()
            for (c in f) {
                if (seen.add(c.key)) {
                    counts[c.key] = (counts[c.key] ?: 0) + 1
                    latest[c.key] = c
                }
            }
        }
        val stable = DateOcr.rank(latest.values.filter { (counts[it.key] ?: 0) >= 3 })

        val raw = lines.filter { l -> l.any { ch -> ch.isDigit() } }.take(2).joinToString("  |  ")
        statusTv.text = when {
            stable.isNotEmpty() -> "تاریخ پیدا شد. اگر درست است، انتخابش کن:"
            cands.isEmpty() -> "تاریخی دیده نمی‌شود. نزدیک‌تر کن، زوم کن یا نور را بیشتر کن"
            else -> "در حال بررسی... " + raw
        }

        val keys = stable.joinToString(",") { it.key + it.kind }
        if (keys != shownKeys) {
            shownKeys = keys
            renderCandidates(stable)
        }
    }

    private fun kindLabel(c: DateCandidate): String {
        val base = when (c.kind) {
            DateKind.EXPIRY -> "انقضا"
            DateKind.PRODUCTION -> "تولید"
            DateKind.UNKNOWN -> "تاریخ"
        }
        return if (c.guess) "$base (حدسی)" else base
    }

    private fun renderCandidates(stable: List<DateCandidate>) {
        candBox.removeAllViews()
        for (c in stable.take(3)) {
            val warn = if (c.alternatives.isNotEmpty()) "  ⚠ چند برداشت" else ""
            val text = kindLabel(c) + ":  " + Jalali.format(c.date) + "   (" + c.date + ")" + warn
            val b = when (c.kind) {
                DateKind.EXPIRY -> filledButton(text)
                DateKind.UNKNOWN -> tonalButton(text)
                DateKind.PRODUCTION -> outlinedButton(text)
            }
            b.setOnClickListener { choose(c) }
            candBox.addView(b, lp(MATCH, dp(52), t = 6))
        }
    }

    private fun choose(c: DateCandidate) {
        if (c.alternatives.isEmpty()) {
            finishWith(c.date)
            return
        }
        val all = listOf(c.date) + c.alternatives
        val labels = all.map { Jalali.format(it) + "   (" + it + ")" }.toTypedArray()
        MaterialAlertDialogBuilder(this)
            .setTitle("متن «" + c.raw + "» چند برداشت دارد. کدام درست است؟")
            .setItems(labels) { _, i -> finishWith(all[i]) }
            .setNegativeButton("لغو", null)
            .show()
    }

    private fun finishWith(d: LocalDate) {
        finished = true
        setResult(RESULT_OK, Intent().putExtra("date_iso", d.toString()))
        finish()
    }
}

// ---------- خواندن اسم کالا از روی لیبل ----------
//
// یک عکس با کیفیت بالا گرفته می‌شود و متن آن با دو موتور خوانده می‌شود:
//  - ML Kit برای حروف لاتین (اسم برند و انگلیسی)
//  - Tesseract با مدل فارسی برای متن فارسی
// خطوط پیدا‌شده به‌صورت چیپ نشان داده می‌شوند و بهترین حدس خودکار تو فیلد اسم می‌نشیند.
// با لمس هر چیپ، آن خط به اسم اضافه می‌شود؛ قبل از تایید می‌توانی متن را ویرایش کنی.
class LabelScanActivity : AppCompatActivity() {

    private class OcrLine(val text: String, val height: Int)

    private lateinit var previewView: PreviewView
    private lateinit var controls: LinearLayout
    private lateinit var flashBtn: ImageButton
    private lateinit var panel: MaterialCardView
    private lateinit var panelBox: LinearLayout
    private val executor = Executors.newSingleThreadExecutor()
    private val latin = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var capture: ImageCapture? = null
    private var camera: Camera? = null
    private var torchOn = false

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
            if (ok) startCamera() else finish()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "خواندن اسم از روی لیبل"
        val p = pal()

        val frame = FrameLayout(this)
        previewView = PreviewView(this)
        frame.addView(previewView, FrameLayout.LayoutParams(MATCH, MATCH))
        frame.addView(ViewfinderView(this, 0.62f, 0.34f), FrameLayout.LayoutParams(MATCH, MATCH))
        previewView.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) focusAt(camera, previewView, e.x, e.y)
            true
        }

        val hint = hintPill("اسم کالا را روی لیبل داخل کادر بگیر و عکس بگیر")
        val hl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        hl.topMargin = dp(24)
        frame.addView(hint, hl)

        // کنترل‌ها: فوکوس مجدد، دکمه‌ی عکس، فلش
        val refreshBtn = camButton(R.drawable.ic_refresh, "فوکوس دوباره و روشن کردن دوباره‌ی دوربین")
        flashBtn = camButton(R.drawable.ic_flash, "فلش")
        flashBtn.visibility = View.GONE
        val shutter = FrameLayout(this)
        val ring = android.graphics.drawable.GradientDrawable()
        ring.shape = android.graphics.drawable.GradientDrawable.OVAL
        ring.setColor(Color.TRANSPARENT)
        ring.setStroke(dp(4), Color.WHITE)
        shutter.background = ring
        val core = View(this)
        core.background = roundBg(Color.WHITE, 30)
        shutter.addView(core, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER))
        shutter.isClickable = true
        shutter.contentDescription = "عکس گرفتن"

        controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER_VERTICAL
        controls.addView(refreshBtn, lp(dp(56), dp(56), r = 20))
        controls.addView(shutter, lp(dp(80), dp(80)))
        controls.addView(flashBtn, lp(dp(56), dp(56), l = 20))
        val cl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        cl.bottomMargin = dp(40)
        frame.addView(controls, cl)

        refreshBtn.setOnClickListener {
            Toast.makeText(this, "دوربین دوباره راه‌اندازی شد", Toast.LENGTH_SHORT).show()
            bind()
        }
        flashBtn.setOnClickListener {
            torchOn = !torchOn
            camera?.cameraControl?.enableTorch(torchOn)
            styleTorch(flashBtn, torchOn)
        }
        styleTorch(flashBtn, false)
        shutter.setOnClickListener { takePhoto() }

        // پنل نتیجه
        panel = card(p.surface, 28)
        panelBox = LinearLayout(this)
        panelBox.orientation = LinearLayout.VERTICAL
        panelBox.layoutDirection = View.LAYOUT_DIRECTION_RTL
        panelBox.setPadding(dp(16), dp(16), dp(16), dp(16))
        panel.addView(panelBox)
        panel.visibility = View.GONE
        val pl = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM)
        pl.setMargins(dp(12), 0, dp(12), dp(12))
        frame.addView(panel, pl)
        setContentView(frame)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            provider = future.get()
            val pv = Preview.Builder().build()
            pv.setSurfaceProvider(previewView.surfaceProvider)
            preview = pv
            capture = ImageCapture.Builder()
                .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
                .build()
            bind()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bind() {
        val prov = provider ?: return
        val pv = preview ?: return
        val cap = capture ?: return
        prov.unbindAll()
        val cam = prov.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, cap)
        camera = cam
        val hasFlash = cam.cameraInfo.hasFlashUnit()
        flashBtn.visibility = if (hasFlash) View.VISIBLE else View.GONE
        if (hasFlash && torchOn) cam.cameraControl.enableTorch(true)
        previewView.postDelayed({
            focusAt(camera, previewView, previewView.width / 2f, previewView.height * 0.34f)
        }, 400)
    }

    // ----- عکس گرفتن و خواندن -----

    private fun showBusy(msg: String) {
        val p = pal()
        controls.visibility = View.GONE
        panelBox.removeAllViews()
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.gravity = Gravity.CENTER_VERTICAL
        row.addView(ProgressBar(this), lp(dp(28), dp(28), r = 12))
        row.addView(label(R.style.Text_BodyMedium, msg, p.onSurface))
        panelBox.addView(row)
        panel.visibility = View.VISIBLE
    }

    private fun backToCamera() {
        panel.visibility = View.GONE
        controls.visibility = View.VISIBLE
    }

    private fun takePhoto() {
        val cap = capture ?: return
        showBusy("در حال گرفتن عکس...")
        cap.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bmp: Bitmap? = try {
                    prepare(image)
                } catch (e: Exception) {
                    null
                } finally {
                    image.close()
                }
                if (bmp == null) {
                    runOnUiThread { fail("عکس گرفته نشد. دوباره امتحان کن.") }
                } else {
                    process(bmp)
                }
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread { fail("عکس گرفته نشد. دوباره امتحان کن.") }
            }
        })
    }

    private fun prepare(image: ImageProxy): Bitmap {
        val raw = image.toBitmap()
        var b = raw
        val rot = image.imageInfo.rotationDegrees
        if (rot != 0) {
            val m = Matrix()
            m.postRotate(rot.toFloat())
            b = Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
        }
        val scale = 1800f / maxOf(b.width, b.height)
        if (scale < 1f) {
            b = Bitmap.createScaledBitmap(b, (b.width * scale).toInt(), (b.height * scale).toInt(), true)
        }
        return b
    }

    private fun isUseful(t: String): Boolean {
        val letters = t.count { it.isLetter() }
        return letters >= 3 && letters * 2 >= t.length
    }

    private fun hasPersian(t: String): Boolean = t.any { it in '\u0600'..'\u06FF' }

    private fun persianText(bmp: Bitmap): String {
        val dir = File(filesDir, "tessdata")
        dir.mkdirs()
        val f = File(dir, "fas.traineddata")
        if (!f.exists() || f.length() < 1000L) {
            assets.open("tessdata/fas.traineddata").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
        }
        val tess = TessBaseAPI()
        try {
            if (!tess.init(filesDir.absolutePath, "fas")) return ""
            tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
            tess.setImage(bmp)
            return tess.getUTF8Text() ?: ""
        } finally {
            tess.recycle()
        }
    }

    private fun process(bmp: Bitmap) {
        runOnUiThread { showBusy("در حال خواندن متن لیبل... (چند ثانیه)") }
        val found = ArrayList<OcrLine>()
        try {
            val vt = Tasks.await(latin.process(InputImage.fromBitmap(bmp, 0)))
            for (b in vt.textBlocks) {
                for (l in b.lines) {
                    val t = l.text.trim()
                    if (isUseful(t)) found.add(OcrLine(t, l.boundingBox?.height() ?: 0))
                }
            }
        } catch (e: Exception) {
            // اگر لاتین نخواند، فارسی ادامه پیدا می‌کند
        }
        val persian = ArrayList<OcrLine>()
        try {
            for (ln in persianText(bmp).split("\n")) {
                val t = ln.trim()
                if (hasPersian(t) && t.length >= 2) persian.add(OcrLine(t, 0))
            }
        } catch (e: Throwable) {
            // مدل فارسی در دسترس نبود
        }
        val latinSorted = found.sortedByDescending { it.height }
        val all = ArrayList<OcrLine>()
        for (l in latinSorted + persian) {
            if (all.none { it.text == l.text }) all.add(l)
        }
        // بهترین حدس: بزرگ‌ترین متن لاتین، وگرنه اولین خط فارسی
        val guess = latinSorted.firstOrNull()?.text
            ?: persian.firstOrNull { it.text.length >= 3 }?.text
            ?: ""
        runOnUiThread { showResults(all.take(14), guess) }
    }

    private fun fail(msg: String) {
        val p = pal()
        controls.visibility = View.GONE
        panelBox.removeAllViews()
        panelBox.addView(label(R.style.Text_BodyMedium, msg, p.onSurface))
        val again = filledButton("عکس دوباره", R.drawable.ic_camera)
        again.setOnClickListener { backToCamera() }
        panelBox.addView(again, lp(MATCH, dp(52), t = 12))
        panel.visibility = View.VISIBLE
    }

    private fun showResults(lines: List<OcrLine>, guess: String) {
        val p = pal()
        controls.visibility = View.GONE
        panelBox.removeAllViews()
        if (lines.isEmpty()) {
            fail("متنی پیدا نشد. نزدیک‌تر، واضح‌تر و با نور بیشتر عکس بگیر.")
            return
        }
        panelBox.addView(label(R.style.Text_TitleMedium, "اسم کالا", p.onSurface))
        val field = textField("اسم کالا")
        field.et.setText(guess)
        panelBox.addView(field.til, lp(MATCH, WRAP, t = 8))

        panelBox.addView(
            label(R.style.Text_BodySmall, "اگر اسم کامل نیست، خط‌های دیگر را با لمس اضافه کن:", p.onSurfaceVariant),
            lp(MATCH, WRAP, t = 10, b = 4)
        )
        val chips = LinearLayout(this)
        chips.orientation = LinearLayout.HORIZONTAL
        for (l in lines) {
            val c = actionChip(l.text)
            c.setOnClickListener {
                val cur = field.et.text.toString().trim()
                field.et.setText(if (cur.isEmpty()) l.text else "$cur ${l.text}")
                field.et.setSelection(field.et.text?.length ?: 0)
            }
            chips.addView(c, lp(WRAP, WRAP, l = 6))
        }
        val scroll = HorizontalScrollView(this)
        scroll.isHorizontalScrollBarEnabled = false
        scroll.addView(chips)
        panelBox.addView(scroll, lp(MATCH, WRAP))

        val use = filledButton("استفاده", R.drawable.ic_check)
        val again = outlinedButton("عکس دوباره")
        use.setOnClickListener {
            val text = field.et.text.toString().trim()
            if (text.isEmpty()) {
                Toast.makeText(this, "اسم خالی است", Toast.LENGTH_SHORT).show()
            } else {
                setResult(RESULT_OK, Intent().putExtra("name", text))
                finish()
            }
        }
        again.setOnClickListener { backToCamera() }
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.addView(use, lp(0, dp(52), 2f, r = 6))
        row.addView(again, lp(0, dp(52), 1f, l = 6))
        panelBox.addView(row, lp(MATCH, WRAP, t = 16))
        panel.visibility = View.VISIBLE
    }
}

// بازخورد موفقیت اسکن: لرزش کوتاه و بوق (بدون هیچ وابستگی اضافه)
object ScanFeedback {
    fun success(c: android.content.Context) {
        try {
            val v = c.getSystemService(android.os.Vibrator::class.java)
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                v.vibrate(android.os.VibrationEffect.createOneShot(60, android.os.VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(60)
            }
        } catch (e: Exception) {
            // دستگاه لرزش ندارد
        }
        try {
            val tg = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 70)
            tg.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 120)
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ tg.release() }, 400)
        } catch (e: Exception) {
            // مهم نیست
        }
    }
}

// ---------- خواندن تاریخ برای بازرسی ----------
// مسیر ۱: خواندن مستقیم تصویر با ML Kit (چاپ معمولی). مسیر ۲ (اگر تاریخ کامل پیدا نشد): پیش‌پردازش چاپ نقطه‌ای
// (جداسازی نقطه‌ها، تشخیص جهت و خط‌های متن، وصل کردن نقطه‌ها) و خواندن چند نسخه با ML Kit و Tesseract.
// خروجی: متن خط‌های هر نسخه؛ تحلیل و مقایسه با تاریخ ثبت‌شده در InspectDate.analyze انجام می‌شود.
object DateReader {

    private fun toBitmap(g: Gray): Bitmap {
        val b = Bitmap.createBitmap(g.w, g.h, Bitmap.Config.ARGB_8888)
        b.setPixels(ImgProc.toArgb(g), 0, g.w, 0, 0, g.w, g.h)
        return b
    }

    private fun toGray(b: Bitmap): Gray {
        val px = IntArray(b.width * b.height)
        b.getPixels(px, 0, b.width, 0, 0, b.width, b.height)
        return ImgProc.fromArgb(px, b.width, b.height)
    }

    private fun rotated(b: Bitmap, deg: Float): Bitmap {
        val m = Matrix()
        m.postRotate(deg)
        return Bitmap.createBitmap(b, 0, 0, b.width, b.height, m, true)
    }

    fun read(c: Context, bmp: Bitmap, today: java.time.LocalDate, progress: (String) -> Unit): List<List<String>> {
        val rec = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val out = ArrayList<List<String>>()
        fun ml(b: Bitmap): List<String> = try {
            Tasks.await(rec.process(InputImage.fromBitmap(b, 0))).textBlocks.flatMap { it.lines }.map { it.text }
        } catch (e: Exception) {
            emptyList()
        }
        fun hasFull(lines: List<String>) = InspectDate.fromLines(lines, today).any { !it.incomplete }
        try {
            progress("خواندن تصویر...")
            val base = ml(bmp)
            out.add(base)
            if (hasFull(base)) return out
            // چاپ معمولی ولی عکس چرخیده
            for (deg in listOf(90f, 270f)) {
                val l = ml(rotated(bmp, deg))
                out.add(l)
                if (hasFull(l)) return out
            }
            progress("پیش‌پردازش چاپ نقطه‌ای...")
            val variants = ImgProc.variants(toGray(bmp))
            for ((i, v) in variants.withIndex()) {
                progress("بررسی نسخه‌ی " + toFa("${i + 1}") + " از " + toFa("${variants.size}"))
                val vb = toBitmap(v.image)
                out.add(ml(vb))
            }
            // ارقام فارسی چاپ‌شده: Tesseract با مدل فارسی روی تصویر اصلی و چند نسخه‌ی اول
            progress("خواندن ارقام فارسی...")
            val dir = File(c.filesDir, "tessdata")
            dir.mkdirs()
            val f = File(dir, "fas.traineddata")
            if (!f.exists() || f.length() < 1000L) {
                c.assets.open("tessdata/fas.traineddata").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
            }
            val tess = TessBaseAPI()
            try {
                if (tess.init(c.filesDir.absolutePath, "fas")) {
                    tess.setPageSegMode(TessBaseAPI.PageSegMode.PSM_AUTO)
                    val imgs = ArrayList<Bitmap>()
                    imgs.add(bmp)
                    for (v in variants.take(6)) imgs.add(toBitmap(v.image))
                    for (b in imgs) {
                        tess.setImage(b)
                        val t = tess.getUTF8Text() ?: ""
                        out.add(t.split("\n").filter { it.isNotBlank() })
                    }
                }
            } finally {
                tess.recycle()
            }
        } finally {
            rec.close()
        }
        return out
    }

    fun encode(v: List<List<String>>): String {
        val a = org.json.JSONArray()
        for (l in v) a.put(org.json.JSONArray(l))
        return a.toString()
    }

    fun decode(s: String): List<List<String>> {
        if (s.isEmpty()) return emptyList()
        return try {
            val a = org.json.JSONArray(s)
            (0 until a.length()).map { i -> val l = a.getJSONArray(i); (0 until l.length()).map { l.getString(it) } }
        } catch (e: Exception) {
            emptyList()
        }
    }
}

// عکس‌برداری از تاریخ چاپ‌شده (یا انتخاب از گالری) و تحلیل در پس‌زمینه
class InspectDateActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var controls: LinearLayout
    private lateinit var flashBtn: ImageButton
    private lateinit var panel: com.google.android.material.card.MaterialCardView
    private lateinit var panelText: TextView
    private val executor = Executors.newSingleThreadExecutor()
    private var provider: ProcessCameraProvider? = null
    private var preview: Preview? = null
    private var capture: ImageCapture? = null
    private var camera: Camera? = null
    private var torchOn = false

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) startCamera() else finish() }

    private val galleryLauncher =
        registerForActivityResult(ActivityResultContracts.GetContent()) { uri ->
            if (uri != null) {
                showBusy("در حال بارگذاری تصویر...")
                executor.execute {
                    val bmp = try { loadUri(uri) } catch (e: Exception) { null }
                    if (bmp == null) runOnUiThread { fail("تصویر باز نشد.") } else analyze(bmp)
                }
            }
        }

    private fun loadUri(uri: android.net.Uri): Bitmap? {
        val opts = android.graphics.BitmapFactory.Options()
        opts.inJustDecodeBounds = true
        contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, opts) }
        var sample = 1
        while (maxOf(opts.outWidth, opts.outHeight) / sample > 2600) sample *= 2
        val o2 = android.graphics.BitmapFactory.Options()
        o2.inSampleSize = sample
        return contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it, null, o2) }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        rtl()
        title = "عکس تاریخ روی بسته"
        val p = pal()
        val frame = FrameLayout(this)
        previewView = PreviewView(this)
        frame.addView(previewView, FrameLayout.LayoutParams(MATCH, MATCH))
        previewView.setOnTouchListener { _, e ->
            if (e.action == MotionEvent.ACTION_UP) focusAt(camera, previewView, e.x, e.y)
            true
        }
        val hint = hintPill("تاریخ چاپ‌شده را از نزدیک و صاف بگیر؛ برای فوکوس روی تصویر بزن")
        val hl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        hl.topMargin = dp(24)
        frame.addView(hint, hl)

        val refreshBtn = camButton(R.drawable.ic_refresh, "فوکوس دوباره و روشن کردن دوباره‌ی دوربین")
        flashBtn = camButton(R.drawable.ic_flash, "فلش")
        flashBtn.visibility = View.GONE
        val shutter = FrameLayout(this)
        val ring = android.graphics.drawable.GradientDrawable()
        ring.shape = android.graphics.drawable.GradientDrawable.OVAL
        ring.setColor(Color.TRANSPARENT)
        ring.setStroke(dp(4), Color.WHITE)
        shutter.background = ring
        val core = View(this)
        core.background = roundBg(Color.WHITE, 30)
        shutter.addView(core, FrameLayout.LayoutParams(dp(60), dp(60), Gravity.CENTER))
        shutter.isClickable = true
        shutter.contentDescription = "عکس گرفتن"
        val galleryBtn = camButton(R.drawable.ic_backup, "انتخاب عکس از گالری")

        controls = LinearLayout(this)
        controls.orientation = LinearLayout.HORIZONTAL
        controls.gravity = Gravity.CENTER_VERTICAL
        controls.addView(galleryBtn, lp(dp(56), dp(56), r = 16))
        controls.addView(refreshBtn, lp(dp(56), dp(56), r = 16))
        controls.addView(shutter, lp(dp(80), dp(80)))
        controls.addView(flashBtn, lp(dp(56), dp(56), l = 16))
        val cl = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        cl.bottomMargin = dp(40)
        frame.addView(controls, cl)

        galleryBtn.setOnClickListener { galleryLauncher.launch("image/*") }
        refreshBtn.setOnClickListener {
            Toast.makeText(this, "دوربین دوباره راه‌اندازی شد", Toast.LENGTH_SHORT).show()
            bind()
        }
        flashBtn.setOnClickListener {
            torchOn = !torchOn
            camera?.cameraControl?.enableTorch(torchOn)
            styleTorch(flashBtn, torchOn)
        }
        styleTorch(flashBtn, false)
        shutter.setOnClickListener { takePhoto() }

        panel = card(p.surface, 28)
        val pb = LinearLayout(this)
        pb.orientation = LinearLayout.HORIZONTAL
        pb.gravity = Gravity.CENTER_VERTICAL
        pb.setPadding(dp(16), dp(16), dp(16), dp(16))
        pb.addView(android.widget.ProgressBar(this), lp(dp(28), dp(28), r = 12))
        panelText = label(R.style.Text_BodyMedium, "", p.onSurface)
        pb.addView(panelText)
        panel.addView(pb)
        panel.visibility = View.GONE
        val pl = FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM)
        pl.setMargins(dp(12), 0, dp(12), dp(12))
        frame.addView(panel, pl)
        setContentView(frame)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) startCamera()
        else permLauncher.launch(Manifest.permission.CAMERA)
    }

    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            provider = future.get()
            val pv = Preview.Builder().build()
            pv.setSurfaceProvider(previewView.surfaceProvider)
            preview = pv
            capture = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY).build()
            bind()
        }, ContextCompat.getMainExecutor(this))
    }

    private fun bind() {
        val prov = provider ?: return
        val pv = preview ?: return
        val cap = capture ?: return
        prov.unbindAll()
        val cam = prov.bindToLifecycle(this, CameraSelector.DEFAULT_BACK_CAMERA, pv, cap)
        camera = cam
        val hasFlash = cam.cameraInfo.hasFlashUnit()
        flashBtn.visibility = if (hasFlash) View.VISIBLE else View.GONE
        if (hasFlash && torchOn) cam.cameraControl.enableTorch(true)
        previewView.postDelayed({ focusAt(camera, previewView, previewView.width / 2f, previewView.height * 0.5f) }, 400)
    }

    private fun showBusy(msg: String) {
        controls.visibility = View.GONE
        panelText.text = msg
        panel.visibility = View.VISIBLE
    }

    private fun fail(msg: String) {
        panel.visibility = View.GONE
        controls.visibility = View.VISIBLE
        Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
    }

    private fun takePhoto() {
        val cap = capture ?: return
        showBusy("در حال گرفتن عکس...")
        cap.takePicture(executor, object : ImageCapture.OnImageCapturedCallback() {
            override fun onCaptureSuccess(image: ImageProxy) {
                val bmp: Bitmap? = try {
                    val raw = image.toBitmap()
                    val rot = image.imageInfo.rotationDegrees
                    if (rot != 0) {
                        val m = Matrix()
                        m.postRotate(rot.toFloat())
                        Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
                    } else raw
                } catch (e: Exception) {
                    null
                } finally {
                    image.close()
                }
                if (bmp == null) runOnUiThread { fail("عکس گرفته نشد. دوباره امتحان کن.") } else analyze(bmp)
            }

            override fun onError(exception: ImageCaptureException) {
                runOnUiThread { fail("عکس گرفته نشد. دوباره امتحان کن.") }
            }
        })
    }

    // اجرا روی ترد پس‌زمینه
    private fun analyze(bmp: Bitmap) {
        executor.execute {
            try {
                val img = InspectStore.tempImage(this, bmp)
                val v = DateReader.read(this, bmp, java.time.LocalDate.now()) { msg -> runOnUiThread { panelText.text = msg } }
                runOnUiThread {
                    setResult(RESULT_OK, Intent().putExtra("variants", DateReader.encode(v)).putExtra("image", img))
                    finish()
                }
            } catch (e: Exception) {
                runOnUiThread { fail("تحلیل تصویر انجام نشد. دوباره امتحان کن.") }
            }
        }
    }
}
