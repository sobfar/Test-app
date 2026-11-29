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
        color = Color.parseColor("#84D5C4")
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

private fun Context.hintPill(text: String): TextView {
    val t = TextView(this)
    t.setTextAppearance(R.style.Text_BodyMedium)
    t.text = text
    t.setTextColor(Color.WHITE)
    t.gravity = Gravity.CENTER
    t.background = roundBg(Color.parseColor("#B3000000"), 20)
    t.setPadding(dp(16), dp(8), dp(16), dp(8))
    return t
}

class ScanActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var flashBtn: ImageButton
    private val executor = Executors.newSingleThreadExecutor()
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

        val hint = hintPill("بارکد را وسط کادر بگیر؛ گوشی ثابت و ۱۵ تا ۲۰ سانت دورتر")
        val hintLp = FrameLayout.LayoutParams(WRAP, WRAP, Gravity.TOP or Gravity.CENTER_HORIZONTAL)
        hintLp.topMargin = dp(24)
        frame.addView(hint, hintLp)

        flashBtn = iconButton(R.drawable.ic_flash, Color.parseColor("#80000000"), Color.WHITE, 60, "فلش")
        flashBtn.visibility = View.GONE
        val fl = FrameLayout.LayoutParams(dp(60), dp(60), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
        fl.bottomMargin = dp(48)
        frame.addView(flashBtn, fl)
        setContentView(frame)

        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA)
            == PackageManager.PERMISSION_GRANTED
        ) {
            startCamera()
        } else {
            permLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    private fun setTorchStyle(on: Boolean) {
        val bg = if (on) Color.parseColor("#FDBA54") else Color.parseColor("#80000000")
        val tint = if (on) Color.parseColor("#2B1700") else Color.WHITE
        flashBtn.background = android.graphics.drawable.RippleDrawable(
            android.content.res.ColorStateList.valueOf(withAlpha(tint, 0x2E)),
            roundBg(bg, 30), null
        )
        flashBtn.imageTintList = android.content.res.ColorStateList.valueOf(tint)
    }

    @androidx.annotation.OptIn(androidx.camera.core.ExperimentalGetImage::class)
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            val provider = future.get()
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(previewView.surfaceProvider)

            val options = BarcodeScannerOptions.Builder()
                .setBarcodeFormats(
                    Barcode.FORMAT_EAN_13, Barcode.FORMAT_EAN_8,
                    Barcode.FORMAT_UPC_A, Barcode.FORMAT_UPC_E,
                    Barcode.FORMAT_CODE_128, Barcode.FORMAT_CODE_39,
                    Barcode.FORMAT_QR_CODE
                )
                .build()
            val scanner = BarcodeScanning.getClient(options)

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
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
                                setResult(RESULT_OK, Intent().putExtra("code", v))
                                finish()
                            }
                        }
                        .addOnCompleteListener { proxy.close() }
                }
            }
            provider.unbindAll()
            val camera = provider.bindToLifecycle(
                this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
            )
            if (camera.cameraInfo.hasFlashUnit()) {
                flashBtn.visibility = View.VISIBLE
                var on = false
                setTorchStyle(false)
                flashBtn.setOnClickListener {
                    on = !on
                    camera.cameraControl.enableTorch(on)
                    setTorchStyle(on)
                }
            }
        }, ContextCompat.getMainExecutor(this))
    }
}

// ---------- خواندن تاریخ از روی بسته با دوربین (OCR) ----------
//
// برای دقت بیشتر:
//  - تصویر با رزولوشن بالا تحلیل می‌شود
//  - یک تاریخ فقط وقتی پیشنهاد می‌شود که در چند فریم پشت‌سرهم یکسان خوانده شده باشد
//  - نوع تاریخ (انقضا / تولید) از کلمه‌های EXP, BB, MFG و ... تشخیص داده می‌شود
//  - اگر تاریخ چند معنی داشت (مثلا ۰۵/۰۳/۲۷)، برداشت‌های ممکن به کاربر نشان داده می‌شود
//  - لمس تصویر = فوکوس، نوار زوم و فلش برای نوشته‌های ریز
class DateScanActivity : AppCompatActivity() {

    private lateinit var previewView: PreviewView
    private lateinit var flashBtn: ImageButton
    private lateinit var statusTv: TextView
    private lateinit var candBox: LinearLayout
    private val executor = Executors.newSingleThreadExecutor()
    private var camera: Camera? = null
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
            if (e.action == MotionEvent.ACTION_UP) {
                val cam = camera
                if (cam != null) {
                    val pt = previewView.meteringPointFactory.createPoint(e.x, e.y)
                    cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(pt).build())
                }
            }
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
        flashBtn = iconButton(R.drawable.ic_flash, p.secondaryContainer, p.onSecondaryContainer, 44, "فلش")
        flashBtn.visibility = View.GONE
        zoomRow.addView(flashBtn)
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
            val provider = future.get()
            val preview = Preview.Builder().build()
            preview.setSurfaceProvider(previewView.surfaceProvider)

            val selector = ResolutionSelector.Builder()
                .setResolutionStrategy(
                    ResolutionStrategy(Size(1920, 1080), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER)
                )
                .build()
            val analysis = ImageAnalysis.Builder()
                .setResolutionSelector(selector)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(executor) { proxy ->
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
            provider.unbindAll()
            val cam = provider.bindToLifecycle(
                this, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis
            )
            camera = cam
            if (cam.cameraInfo.hasFlashUnit()) {
                flashBtn.visibility = View.VISIBLE
                val p = pal()
                var on = false
                flashBtn.setOnClickListener {
                    on = !on
                    cam.cameraControl.enableTorch(on)
                    val bg = if (on) p.primary else p.secondaryContainer
                    val fg = if (on) p.onPrimary else p.onSecondaryContainer
                    flashBtn.background = android.graphics.drawable.RippleDrawable(
                        android.content.res.ColorStateList.valueOf(withAlpha(fg, 0x2E)), roundBg(bg, 22), null
                    )
                    flashBtn.imageTintList = android.content.res.ColorStateList.valueOf(fg)
                }
            }
        }, ContextCompat.getMainExecutor(this))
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
