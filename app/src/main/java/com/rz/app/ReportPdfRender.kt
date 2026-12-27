package com.rz.app

import android.content.Context
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.res.ResourcesCompat
import java.io.OutputStream

// اندازه‌گیری متن با فونت وزیرمتن (برای شکستن خط و عرض ستون‌ها)
class AndroidMeasure(c: Context) : TextMeasure {
    val regular: Typeface = ResourcesCompat.getFont(c, R.font.vazirmatn_regular) ?: Typeface.DEFAULT
    val bold: Typeface = ResourcesCompat.getFont(c, R.font.vazirmatn_bold) ?: Typeface.DEFAULT_BOLD
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun width(text: String, size: Float, bold: Boolean): Float {
        p.typeface = if (bold) this.bold else regular
        p.textSize = size
        return p.measureText(text)
    }
}

// طرح‌بندی (ReportLayout) را روی PdfDocument اندروید ترسیم می‌کند. واحد: نقطه (۱/۷۲ اینچ)، صفحه‌ی A4.
fun buildPdfReport(c: Context, d: ReportData, out: OutputStream) {
    val m = AndroidMeasure(c)
    val pages = ReportLayout(d, m).build()
    val doc = PdfDocument()
    val text = Paint(Paint.ANTI_ALIAS_FLAG)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    fill.style = Paint.Style.FILL
    val stroke = Paint(Paint.ANTI_ALIAS_FLAG)
    stroke.style = Paint.Style.STROKE
    for ((i, ops) in pages.withIndex()) {
        val page = doc.startPage(PdfDocument.PageInfo.Builder(PdfStyle.W.toInt(), PdfStyle.H.toInt(), i + 1).create())
        val cv = page.canvas
        for (op in ops) {
            when (op) {
                is OText -> {
                    text.typeface = if (op.bold) m.bold else m.regular
                    text.textSize = op.size
                    text.color = op.color
                    text.textAlign = when (op.align) {
                        0 -> Paint.Align.RIGHT
                        1 -> Paint.Align.LEFT
                        else -> Paint.Align.CENTER
                    }
                    cv.drawText(op.text, op.x, op.y, text)
                }
                is ORect -> {
                    fill.color = op.fill
                    if (op.radius > 0f) cv.drawRoundRect(RectF(op.x, op.y, op.x + op.w, op.y + op.h), op.radius, op.radius, fill)
                    else cv.drawRect(op.x, op.y, op.x + op.w, op.y + op.h, fill)
                }
                is OLine -> {
                    stroke.color = op.color
                    stroke.strokeWidth = op.width
                    cv.drawLine(op.x1, op.y1, op.x2, op.y2, stroke)
                }
                is OArc -> {
                    fill.color = op.color
                    cv.drawArc(RectF(op.cx - op.r, op.cy - op.r, op.cx + op.r, op.cy + op.r), op.start, op.sweep, true, fill)
                }
                is OCircle -> {
                    fill.color = op.color
                    cv.drawCircle(op.cx, op.cy, op.r, fill)
                }
            }
        }
        doc.finishPage(page)
    }
    doc.writeTo(out)
    doc.close()
}
