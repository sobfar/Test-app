package com.rz.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

// پیش‌پردازش تصویر برای خواندن تاریخ چاپ‌شده (کد خالص روی آرایه‌ی خاکستری؛ هم روی اندروید و هم روی JVM قابل اجراست).
// مراحل: خاکستری ← نرمال‌سازی روشنایی ← دودویی‌سازی تطبیقی ← اتصال نقطه‌های چاپ ماتریسی ← تشخیص جهت و ناحیه‌ی خط‌های متن.

class Gray(val w: Int, val h: Int, val d: ByteArray) {
    operator fun get(x: Int, y: Int): Int = d[y * w + x].toInt() and 0xFF
    fun set(x: Int, y: Int, v: Int) { d[y * w + x] = v.toByte() }
    fun copy(): Gray = Gray(w, h, d.copyOf())
}

object ImgProc {

    // ARGB (مثل Bitmap.getPixels) ← خاکستری
    fun fromArgb(px: IntArray, w: Int, h: Int): Gray {
        val out = ByteArray(w * h)
        for (i in px.indices) {
            val c = px[i]
            val r = (c shr 16) and 0xFF
            val g = (c shr 8) and 0xFF
            val b = c and 0xFF
            out[i] = ((r * 299 + g * 587 + b * 114) / 1000).toByte()
        }
        return Gray(w, h, out)
    }

    fun toArgb(g: Gray): IntArray = IntArray(g.w * g.h) { val v = g.d[it].toInt() and 0xFF; (0xFF shl 24) or (v shl 16) or (v shl 8) or v }

    // کوچک‌کردن با میانگین‌گیری (برای محدود کردن اندازه‌ی تصویر ورودی)
    fun downscale(g: Gray, maxSide: Int): Gray {
        val m = max(g.w, g.h)
        if (m <= maxSide) return g
        val f = maxSide.toDouble() / m
        val nw = max(1, (g.w * f).toInt())
        val nh = max(1, (g.h * f).toInt())
        val out = ByteArray(nw * nh)
        for (y in 0 until nh) {
            val y0 = (y / f).toInt()
            val y1 = min(g.h, max(y0 + 1, ((y + 1) / f).toInt()))
            for (x in 0 until nw) {
                val x0 = (x / f).toInt()
                val x1 = min(g.w, max(x0 + 1, ((x + 1) / f).toInt()))
                var s = 0
                var n = 0
                for (yy in y0 until y1) for (xx in x0 until x1) { s += g[xx, yy]; n++ }
                out[y * nw + x] = (s / max(1, n)).toByte()
            }
        }
        return Gray(nw, nh, out)
    }

    // دودویی‌سازی تطبیقی (Bradley) با تصویر انتگرالی: جوهر = 1
    // t: حساسیت (هرچه کمتر، نقطه‌های کم‌رنگ‌تر هم گرفته می‌شوند)، r: شعاع پنجره
    fun adaptive(g: Gray, r: Int, t: Double): BooleanArray {
        val w = g.w
        val h = g.h
        val integ = LongArray((w + 1) * (h + 1))
        for (y in 0 until h) {
            var row = 0L
            for (x in 0 until w) {
                row += g[x, y]
                integ[(y + 1) * (w + 1) + (x + 1)] = integ[y * (w + 1) + (x + 1)] + row
            }
        }
        val out = BooleanArray(w * h)
        for (y in 0 until h) {
            val y0 = max(0, y - r)
            val y1 = min(h - 1, y + r)
            for (x in 0 until w) {
                val x0 = max(0, x - r)
                val x1 = min(w - 1, x + r)
                val cnt = (x1 - x0 + 1) * (y1 - y0 + 1)
                val sum = integ[(y1 + 1) * (w + 1) + (x1 + 1)] - integ[y0 * (w + 1) + (x1 + 1)] -
                    integ[(y1 + 1) * (w + 1) + x0] + integ[y0 * (w + 1) + x0]
                out[y * w + x] = g[x, y] * cnt < sum * (1.0 - t)
            }
        }
        return out
    }

    // حذف لکه‌های ریز و خیلی بزرگ (چین‌خوردگی، لبه‌ی بسته‌بندی). برمی‌گرداند میانه‌ی مساحت نقطه‌ها.
    fun components(mask: BooleanArray, w: Int, h: Int): List<IntArray> {
        // هر مؤلفه: [minX, minY, maxX, maxY, area]
        val seen = BooleanArray(w * h)
        val res = ArrayList<IntArray>()
        val stack = IntArray(w * h)
        for (s in 0 until w * h) {
            if (!mask[s] || seen[s]) continue
            var sp = 0
            stack[sp++] = s
            seen[s] = true
            var minX = w
            var minY = h
            var maxX = 0
            var maxY = 0
            var area = 0
            while (sp > 0) {
                val p = stack[--sp]
                val x = p % w
                val y = p / w
                area++
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
                for (dy in -1..1) for (dx in -1..1) {
                    if (dx == 0 && dy == 0) continue
                    val nx = x + dx
                    val ny = y + dy
                    if (nx < 0 || ny < 0 || nx >= w || ny >= h) continue
                    val q = ny * w + nx
                    if (mask[q] && !seen[q]) {
                        seen[q] = true
                        stack[sp++] = q
                    }
                }
            }
            res.add(intArrayOf(minX, minY, maxX, maxY, area))
        }
        return res
    }

    // فقط مؤلفه‌هایی که اندازه‌شان شبیه «نقطه»ی چاپی است نگه داشته می‌شوند
    fun keepDots(mask: BooleanArray, w: Int, h: Int, maxDot: Int): Pair<BooleanArray, Int> {
        val comps = components(mask, w, h)
        val dots = comps.filter { it[4] >= 3 && (it[2] - it[0] + 1) <= maxDot && (it[3] - it[1] + 1) <= maxDot }
        val areas = dots.map { it[4] }.sorted()
        val med = if (areas.isEmpty()) 0 else areas[areas.size / 2]
        val out = BooleanArray(w * h)
        val keep = HashSet<Int>()
        // علامت‌گذاری دوباره با جعبه‌ی مؤلفه (کافی است چون نقطه‌ها کوچک‌اند)
        for (c in dots) {
            for (y in c[1]..c[3]) for (x in c[0]..c[2]) if (mask[y * w + x]) out[y * w + x] = true
        }
        keep.clear()
        return Pair(out, med)
    }

    // انبساط مربعی با شعاع r (با دو گذر افقی/عمودی)
    fun dilate(m: BooleanArray, w: Int, h: Int, rx: Int, ry: Int): BooleanArray {
        val tmp = BooleanArray(w * h)
        for (y in 0 until h) {
            var last = -1000000
            val row = y * w
            // عبور از چپ به راست: نزدیک‌ترین جوهر در شعاع
            val nearest = IntArray(w) { -1000000 }
            for (x in 0 until w) {
                if (m[row + x]) last = x
                nearest[x] = last
            }
            var next = 1000000
            for (x in w - 1 downTo 0) {
                if (m[row + x]) next = x
                tmp[row + x] = (x - nearest[x] <= rx) || (next - x <= rx)
            }
        }
        val out = BooleanArray(w * h)
        for (x in 0 until w) {
            val nearest = IntArray(h) { -1000000 }
            var last = -1000000
            for (y in 0 until h) {
                if (tmp[y * w + x]) last = y
                nearest[y] = last
            }
            var next = 1000000
            for (y in h - 1 downTo 0) {
                if (tmp[y * w + x]) next = y
                out[y * w + x] = (y - nearest[y] <= ry) || (next - y <= ry)
            }
        }
        return out
    }

    fun rotate90(g: Gray, times: Int): Gray {
        var cur = g
        repeat(((times % 4) + 4) % 4) {
            val out = ByteArray(cur.w * cur.h)
            val nw = cur.h
            val nh = cur.w
            for (y in 0 until cur.h) for (x in 0 until cur.w) {
                // ساعتگرد: (x,y) ← (h-1-y, x)
                out[x * nw + (cur.h - 1 - y)] = cur.d[y * cur.w + x]
            }
            cur = Gray(nw, nh, out)
        }
        return cur
    }

    fun rotateMask90(m: BooleanArray, w: Int, h: Int, times: Int): Triple<BooleanArray, Int, Int> {
        var cur = m
        var cw = w
        var ch = h
        repeat(((times % 4) + 4) % 4) {
            val out = BooleanArray(cw * ch)
            for (y in 0 until ch) for (x in 0 until cw) out[x * ch + (ch - 1 - y)] = cur[y * cw + x]
            cur = out
            val t = cw
            cw = ch
            ch = t
        }
        return Triple(cur, cw, ch)
    }

    // میانه‌ی فاصله‌ی هر نقطه تا نزدیک‌ترین نقطه‌ی دیگر (فاصله‌ی نقطه‌های چاپ ماتریسی)
    fun dotSpacing(mask: BooleanArray, w: Int, h: Int, maxDot: Int): Int {
        val comps = components(mask, w, h).filter { it[4] >= 3 && (it[2] - it[0] + 1) <= maxDot && (it[3] - it[1] + 1) <= maxDot }
        if (comps.size < 6) return 0
        val pts = comps.map { Pair((it[0] + it[2]) / 2.0, (it[1] + it[3]) / 2.0) }.sortedBy { it.first }.take(4000)
        val nn = ArrayList<Double>()
        for (i in pts.indices) {
            var best = Double.MAX_VALUE
            var j = i + 1
            while (j < pts.size && pts[j].first - pts[i].first < best) {
                val dx = pts[j].first - pts[i].first
                val dy = pts[j].second - pts[i].second
                best = min(best, sqrt(dx * dx + dy * dy))
                j++
            }
            j = i - 1
            while (j >= 0 && pts[i].first - pts[j].first < best) {
                val dx = pts[i].first - pts[j].first
                val dy = pts[i].second - pts[j].second
                best = min(best, sqrt(dx * dx + dy * dy))
                j--
            }
            if (best < Double.MAX_VALUE) nn.add(best)
        }
        if (nn.isEmpty()) return 0
        nn.sort()
        return nn[nn.size / 2].toInt()
    }

    // تاری جعبه‌ای جداشدنی روی ماسک ۰/۱؛ دو بار اجرا شبیه تاری گاوسی است
    fun blur(m: BooleanArray, w: Int, h: Int, r: Int, passes: Int = 2): FloatArray {
        var cur = FloatArray(w * h) { if (m[it]) 1f else 0f }
        repeat(passes) {
            val tmp = FloatArray(w * h)
            for (y in 0 until h) {
                var sum = 0f
                val row = y * w
                for (x in 0 until min(w, r)) sum += cur[row + x]
                for (x in 0 until w) {
                    if (x + r < w) sum += cur[row + x + r]
                    if (x - r - 1 >= 0) sum -= cur[row + x - r - 1]
                    val cnt = min(w - 1, x + r) - max(0, x - r) + 1
                    tmp[row + x] = sum / cnt
                }
            }
            val out = FloatArray(w * h)
            for (x in 0 until w) {
                var sum = 0f
                for (y in 0 until min(h, r)) sum += tmp[y * w + x]
                for (y in 0 until h) {
                    if (y + r < h) sum += tmp[(y + r) * w + x]
                    if (y - r - 1 >= 0) sum -= tmp[(y - r - 1) * w + x]
                    val cnt = min(h - 1, y + r) - max(0, y - r) + 1
                    out[y * w + x] = sum / cnt
                }
            }
            cur = out
        }
        return cur
    }

    fun threshold(f: FloatArray, level: Float): BooleanArray = BooleanArray(f.size) { f[it] >= level }

    // سیاه روی سفید برای موتور OCR
    fun maskToGray(m: BooleanArray, w: Int, h: Int, pad: Int = 12): Gray {
        val nw = w + 2 * pad
        val nh = h + 2 * pad
        val out = ByteArray(nw * nh) { 0xFF.toByte() }
        for (y in 0 until h) for (x in 0 until w) if (m[y * w + x]) out[(y + pad) * nw + (x + pad)] = 0
        return Gray(nw, nh, out)
    }

    // جهت متن: خطوط متن در تصویر دودویی‌شده‌ی اتصال‌یافته نمایه‌ی تصویری خیلی ناهموار می‌سازند.
    // برمی‌گرداند چند چرخش ۹۰ درجه‌ی ساعتگرد لازم است تا خط‌ها افقی شوند (۰ یا ۱؛ ۲ و ۳ با چرخش ۱۸۰ امتحان می‌شوند).
    fun textAxis(m: BooleanArray, w: Int, h: Int): Int {
        val rows = DoubleArray(h)
        val cols = DoubleArray(w)
        for (y in 0 until h) for (x in 0 until w) if (m[y * w + x]) {
            rows[y] += 1.0
            cols[x] += 1.0
        }
        fun variance(a: DoubleArray): Double {
            val mean = a.average()
            return a.sumOf { (it - mean) * (it - mean) } / a.size / max(1.0, mean * mean)
        }
        return if (variance(rows) >= variance(cols)) 0 else 1
    }

    data class Region(val x0: Int, val y0: Int, val x1: Int, val y1: Int, val ink: Int)

    // ناحیه‌های «خط متن»: نقطه‌ها را افقی به هم می‌چسبانیم تا هر خط یک مؤلفه شود
    fun lineRegions(dots: BooleanArray, w: Int, h: Int, dotMed: Int, maxRegions: Int = 4): List<Region> {
        val dotSize = max(2, sqrt(dotMed.toDouble()).toInt())
        val joined = dilate(dots, w, h, dotSize * 7, max(1, dotSize))
        val comps = components(joined, w, h)
        val minHeight = dotSize * 5
        val regs = ArrayList<Region>()
        for (c in comps) {
            val cw = c[2] - c[0] + 1
            val ch = c[3] - c[1] + 1
            if (ch < minHeight || cw < ch * 1.5) continue          // باید شبیه یک خط افقی باشد
            if (cw > w * 0.98 && ch > h * 0.5) continue
            var ink = 0
            for (y in c[1]..c[3]) for (x in c[0]..c[2]) if (dots[y * w + x]) ink++
            regs.add(Region(c[0], c[1], c[2], c[3], ink))
        }
        return regs.sortedByDescending { it.ink }.take(maxRegions)
    }

    fun cropMask(m: BooleanArray, w: Int, r: Region, pad: Int): Triple<BooleanArray, Int, Int> {
        val x0 = r.x0 - pad
        val y0 = r.y0 - pad
        val cw = r.x1 - r.x0 + 1 + 2 * pad
        val ch = r.y1 - r.y0 + 1 + 2 * pad
        val out = BooleanArray(cw * ch)
        val hh = m.size / w
        for (y in 0 until ch) for (x in 0 until cw) {
            val sx = x0 + x
            val sy = y0 + y
            if (sx in 0 until w && sy in 0 until hh) out[y * cw + x] = m[sy * w + sx]
        }
        return Triple(out, cw, ch)
    }

    // تمام تلاش‌ها برای یک تصویر: برای هر جهت محتمل، چند نسخه‌ی آماده‌ی OCR می‌سازد
    class Variant(val name: String, val image: Gray)

    fun variants(g0: Gray, maxSide: Int = 1600): List<Variant> {
        val g = downscale(g0, maxSide)
        val out = ArrayList<Variant>()
        // نقطه‌های چاپ حدود ۱ تا ۲٪ اندازه‌ی تصویر هستند
        val big = max(g.w, g.h)
        val r = max(10, big / 80)
        val maxDot = max(8, big / 90)
        for (t in listOf(0.10, 0.18)) {
            val ink = adaptive(g, r, t)
            val (dots, med) = keepDots(ink, g.w, g.h, maxDot)
            if (med == 0) continue
            val dotSize = max(2, sqrt(med.toDouble()).toInt())
            // ۱) جهت متن را از روی نقطه‌های به‌هم‌چسبیده تشخیص بده و تصویر را طوری بچرخان که خط‌ها افقی شوند
            val axis = textAxis(dilate(dots, g.w, g.h, dotSize * 2, dotSize * 2), g.w, g.h)
            val (rd, rw, rh) = rotateMask90(dots, g.w, g.h, axis)
            // ۲) خط‌های متن را پیدا کن (نقطه‌ها افقی به هم می‌چسبند)
            val regs = lineRegions(rd, rw, rh, med)
            val boxes = if (regs.isEmpty()) listOf(Region(0, 0, rw - 1, rh - 1, 0)) else regs
            for ((ri, reg) in boxes.withIndex()) {
                val (cropDots, cw, ch) = cropMask(rd, rw, reg, dotSize * 6)
                // فاصله‌ی نقطه‌ها را فقط داخل همین ناحیه‌ی متن می‌سنجیم (نه کل تصویر که پر از لکه است)
                val spacing = max(dotSize + 2, dotSpacing(cropDots, cw, ch, maxDot))
                // ۳) نقطه‌ها با تاری به هم وصل و به خط‌های ممتد تبدیل می‌شوند (مثل دیدن انسان)
                val density = blur(cropDots, cw, ch, max(2, (spacing * 0.5).toInt()), 2)
                // آستانه از روی تراکم خودِ نقطه‌ها: چارک اول تراکم در محل نقطه‌ها (تا خط‌های کم‌نقطه هم نیفتند)
                val atDots = ArrayList<Float>()
                for (i in cropDots.indices) if (cropDots[i]) atDots.add(density[i])
                if (atDots.size < 6) continue
                atDots.sort()
                val level = atDots[atDots.size / 4] * 0.75f
                val strokes = threshold(density, level)
                // ۴) جهت بالا/پایین از روی شکل متن مشخص نیست؛ هر دو حالت (۰ و ۱۸۰ درجه) ساخته می‌شود
                for (flip in listOf(0, 2)) {
                    val (fm, fw, fh) = rotateMask90(strokes, cw, ch, flip)
                    out.add(Variant("t${(t * 100).toInt()}-ax$axis-r$ri-flip${flip * 90}", maskToGray(fm, fw, fh)))
                }
            }
        }
        return out
    }
}
