package com.rz.app

import java.time.LocalDate
import java.time.temporal.ChronoUnit

// تحلیل تاریخ‌های خوانده‌شده از بسته‌بندی برای بازرسی (کد خالص، قابل تست روی JVM).
// اصل ایمنی: هیچ تاریخی بدون تأیید کاربر در اطلاعات کالا نوشته نمی‌شود؛ اینجا فقط «کاندیدا» و «وضعیت مقایسه» ساخته می‌شود.

enum class DateLabel { EXP, MFG, UNKNOWN }

enum class DateStatus { MATCH, MISMATCH, UNREADABLE, MULTIPLE, MANUAL }

class DateCand(
    val iso: String?,            // تاریخ میلادی؛ null یعنی ناقص
    val raw: String,             // متن چاپی اصلی (برای بررسی کاربر)
    val kind: DateLabel,
    val jalali: Boolean?,        // null یعنی تقویم معلوم نیست
    val day: Int?,
    val month: Int?,
    val year: Int?,              // سال کامل در همان تقویم
    val ambiguous: Boolean = false,
    val monthOnly: Boolean = false
) {
    val incomplete: Boolean get() = iso == null
    val key: String get() = (iso ?: ("p" + day + "/" + month + "/" + jalali)) + "|" + kind
}

class DateAnalysis(
    val candidates: List<DateCand>,
    val best: DateCand?,
    val status: DateStatus,
    val confidence: Double,
    val message: String,
    val suggestion: String?
)

object InspectDate {

    private val EXP_WORDS = listOf("EXPIRY", "EXPIRE", "EXP", "BEST BEFORE", "USE BY", "BB", "انقضا", "انقضاء", "مصرف")
    private val MFG_WORDS = listOf("MFG", "MFD", "PROD", "PRODUCTION", "تولید")

    // نویسه‌های شبیه عدد که OCR اشتباه می‌خواند؛ فقط داخل توکن‌های تاریخ‌مانند اصلاح می‌شوند
    private val CONFUSE = mapOf('O' to '0', 'o' to '0', 'D' to '0', 'Q' to '0', 'I' to '1', 'l' to '1', '|' to '1', '!' to '1',
        'Z' to '2', 'S' to '5', 's' to '5', 'B' to '8', 'g' to '9')

    private fun fixToken(t: String): String = t.map { CONFUSE[it] ?: it }.joinToString("")

    // خط را برای تحلیل آماده می‌کند: ارقام فارسی/عربی ← لاتین، فاصله‌های اضافه
    fun clean(line: String): String = normDigits(line).replace('\u200c', ' ').replace(Regex("\\s+"), " ").trim()

    private fun labelBefore(s: String, start: Int): DateLabel? {
        val head = s.substring(maxOf(0, start - 18), start).uppercase()
        // نزدیک‌ترین برچسب قبل از تاریخ برنده است
        var bestPos = -1
        var kind: DateLabel? = null
        for (w in EXP_WORDS) {
            val p = head.lastIndexOf(w.uppercase())
            if (p > bestPos) { bestPos = p; kind = DateLabel.EXP }
        }
        for (w in MFG_WORDS) {
            val p = head.lastIndexOf(w.uppercase())
            if (p > bestPos) { bestPos = p; kind = DateLabel.MFG }
        }
        // برچسب‌های تک‌حرفی چاپ ماتریسی: «E:» یا «E.» و «P:» یا «P.»
        val m = Regex("(^|[^A-Z])([EP])\\s?[:.]\\s*$").find(head)
        if (m != null && m.range.first >= bestPos) {
            kind = if (m.groupValues[2] == "E") DateLabel.EXP else DateLabel.MFG
        }
        return kind
    }

    private fun validJalali(y: Int, m: Int, d: Int) = y in 1300..1499 && m in 1..12 && d in 1..monthLen(y, m)

    private fun validGreg(y: Int, m: Int, d: Int): Boolean = try { LocalDate.of(y, m, d); true } catch (e: Exception) { false }

    private fun isoJ(y: Int, m: Int, d: Int): String { val g = Jalali.j2g(y, m, d); return LocalDate.of(g[0], g[1], g[2]).toString() }

    private fun plausible(iso: String, today: LocalDate): Boolean {
        val d = LocalDate.parse(iso)
        return d.isAfter(today.minusYears(4)) && d.isBefore(today.plusYears(10))
    }

    // یک خط ← فهرست کاندیداها. prevKind: برچسبی که در خط قبل آمده (چاپ دوخطی)
    fun fromLine(raw: String, today: LocalDate, prevKind: DateLabel? = null): List<DateCand> {
        val line = clean(raw)
        if (line.isEmpty()) return emptyList()
        val out = ArrayList<DateCand>()
        val sep = "[/.\\-:]"
        val tok = "([0-9OoDQIl|!ZSsBg]{1,4}|[0-9OoDQIl|!ZSsBg]{0,3}\\?)"
        val re = Regex("(?<![0-9A-Za-z])$tok\\s?$sep\\s?$tok\\s?$sep\\s?$tok(?![0-9])")
        for (m in re.findAll(line)) {
            val a = fixToken(m.groupValues[1])
            val b = fixToken(m.groupValues[2])
            val c = fixToken(m.groupValues[3])
            val kind = labelBefore(line, m.range.first) ?: prevKind ?: DateLabel.UNKNOWN
            val rawText = m.value.trim()
            fun num(s: String) = s.toIntOrNull()
            // سال ناقص یا نامعلوم (مثل «05/10/1» یا «05/10/1?»)
            if (c.contains('?') || c.length < 2 || (c.length == 3)) {
                val d = num(a)
                val mo = num(b)
                if (a.length <= 2 && b.length <= 2 && d != null && mo != null && mo in 1..12 && d in 1..31) {
                    // پیشوند سال «۱» یعنی تقویم شمسی (۱۳xx یا ۱۴xx)؛ «۲۰» یعنی میلادی
                    val hint: Boolean? = when {
                        c.startsWith("1") -> true
                        c.startsWith("2") -> false
                        else -> null
                    }
                    out.add(DateCand(null, rawText, kind, hint, d, mo, null))
                }
                continue
            }
            val na = num(a)
            val nb = num(b)
            val nc = num(c)
            if (na == null || nb == null || nc == null) continue
            when {
                a.length == 4 -> {          // سال اول: YYYY/MM/DD
                    addYmd(out, na, nb, nc, rawText, kind, today)
                }
                c.length == 4 -> {          // سال آخر: DD/MM/YYYY
                    addYmd(out, nc, nb, na, rawText, kind, today)
                }
                a.length <= 2 && c.length == 2 && b.length <= 2 -> {
                    // دو رقمی: هم «سال اول» و هم «سال آخر» ممکن است؛ تقویم را از روی منطقی‌بودن حدس می‌زنیم
                    val seen = HashSet<String>()
                    val opts = ArrayList<DateCand>()
                    for ((yy, mm, dd) in listOf(Triple(nc, nb, na), Triple(na, nb, nc))) {
                        if (yy > 99) continue
                        for (jal in listOf(true, false)) {
                            val fy = if (jal) 1400 + yy else 2000 + yy
                            val iso = if (jal) (if (validJalali(fy, mm, dd)) isoJ(fy, mm, dd) else null)
                            else (if (validGreg(fy, mm, dd)) LocalDate.of(fy, mm, dd).toString() else null)
                            if (iso != null && plausible(iso, today) && seen.add(iso)) {
                                opts.add(DateCand(iso, rawText, kind, jal, dd, mm, fy, ambiguous = true))
                            }
                        }
                    }
                    if (opts.size == 1) out.add(DateCand(opts[0].iso, rawText, kind, opts[0].jalali, opts[0].day, opts[0].month, opts[0].year))
                    else out.addAll(opts)
                }
            }
        }
        // ماه/سال (مثل 10/2027 یا 10/1405): پایان همان ماه حساب می‌شود
        if (out.isEmpty()) {
            val my = Regex("(?<![0-9])([0-9OoIl]{1,2})\\s?[/.\\-]\\s?([0-9OoIl]{4})(?![0-9])").find(line)
            if (my != null) {
                val mo = fixToken(my.groupValues[1]).toIntOrNull()
                val yy = fixToken(my.groupValues[2]).toIntOrNull()
                if (mo != null && yy != null && mo in 1..12) {
                    val kind = labelBefore(line, my.range.first) ?: prevKind ?: DateLabel.UNKNOWN
                    if (yy in 1300..1499) {
                        val last = monthLen(yy, mo)
                        if (validJalali(yy, mo, last)) out.add(DateCand(isoJ(yy, mo, last), my.value, kind, true, last, mo, yy, monthOnly = true))
                    } else if (yy in 1900..2199) {
                        val last = LocalDate.of(yy, mo, 1).lengthOfMonth()
                        out.add(DateCand(LocalDate.of(yy, mo, last).toString(), my.value, kind, false, last, mo, yy, monthOnly = true))
                    }
                }
            }
        }
        // فشرده: 14051005 یا 20261224
        if (out.isEmpty()) {
            val cm = Regex("(?<![0-9])(1[34][0-9]{2}|20[0-9]{2})([01][0-9])([0-3][0-9])(?![0-9])").find(line)
            if (cm != null) {
                val y = cm.groupValues[1].toInt()
                addYmd(out, y, cm.groupValues[2].toInt(), cm.groupValues[3].toInt(), cm.value, labelBefore(line, cm.range.first) ?: prevKind ?: DateLabel.UNKNOWN, today)
            }
        }
        return out
    }

    private fun addYmd(out: ArrayList<DateCand>, y: Int, mo: Int, d: Int, raw: String, kind: DateLabel, today: LocalDate) {
        if (y in 1300..1499 && validJalali(y, mo, d)) out.add(DateCand(isoJ(y, mo, d), raw, kind, true, d, mo, y))
        else if (y in 1900..2199 && validGreg(y, mo, d)) out.add(DateCand(LocalDate.of(y, mo, d).toString(), raw, kind, false, d, mo, y))
    }

    // چند خط ← کاندیداها (برچسب خط قبل برای خط بعد منتقل می‌شود؛ مثل «EXP:» و تاریخ در خط بعد)
    fun fromLines(lines: List<String>, today: LocalDate): List<DateCand> {
        val out = ArrayList<DateCand>()
        var carry: DateLabel? = null
        for (l in lines) {
            val c = clean(l)
            val found = fromLine(c, today, carry)
            out.addAll(found)
            val up = c.uppercase()
            carry = if (found.isEmpty() && c.length <= 10) {
                when {
                    EXP_WORDS.any { up.contains(it.uppercase()) } || Regex("^[E]\\s?[:.]?$").containsMatchIn(up) -> DateLabel.EXP
                    MFG_WORDS.any { up.contains(it.uppercase()) } || Regex("^[P]\\s?[:.]?$").containsMatchIn(up) -> DateLabel.MFG
                    else -> null
                }
            } else null
        }
        return out
    }

    private fun jalaliOf(iso: String): IntArray { val d = LocalDate.parse(iso); return Jalali.g2j(d.year, d.monthValue, d.dayOfMonth) }

    // تحلیل کامل: چند نسخه از متن‌های OCR (هر نسخه یک پیش‌پردازش) ← وضعیت مقایسه با تاریخ ثبت‌شده
    fun analyze(variantLines: List<List<String>>, registeredIso: String, today: LocalDate, otherBatchIsos: List<String> = emptyList()): DateAnalysis {
        val nonBlank = variantLines.filter { v -> v.any { it.isNotBlank() } }
        val perVariant = nonBlank.map { fromLines(it, today) }
        val votes = HashMap<String, Int>()
        val first = HashMap<String, DateCand>()
        for (cs in perVariant) for (c in cs.distinctBy { it.key }) {
            votes[c.key] = (votes[c.key] ?: 0) + 1
            first.putIfAbsent(c.key, c)
        }
        val total = maxOf(1, perVariant.size)
        val all = first.values.sortedByDescending { votes[it.key] ?: 0 }
        if (all.isEmpty()) {
            return DateAnalysis(emptyList(), null, DateStatus.UNREADABLE, 0.0,
                "تاریخ خوانده نشد. عکس را از نزدیک‌تر، با نور بهتر و صاف‌تر بگیر یا تاریخ را دستی وارد کن.", null)
        }
        fun conf(c: DateCand): Double {
            val v = (votes[c.key] ?: 0).toDouble() / total
            var s = 0.15 + 0.45 * minOf(1.0, v * 1.5)
            s += when (c.kind) { DateLabel.EXP -> 0.25; DateLabel.UNKNOWN -> 0.08; DateLabel.MFG -> 0.0 }
            if (c.iso != null && plausible(c.iso, today)) s += 0.10
            if (c.ambiguous) s -= 0.15
            if (c.incomplete) s = minOf(s, 0.40)
            return s.coerceIn(0.0, 0.99)
        }
        val complete = all.filter { !it.incomplete }
        val partial = all.filter { it.incomplete }
        val exp = complete.filter { it.kind == DateLabel.EXP }
        val pool = if (exp.isNotEmpty()) exp else complete.filter { it.kind == DateLabel.UNKNOWN }
        val regJ = jalaliOf(registeredIso)

        if (pool.isEmpty()) {
            // فقط تاریخ تولید یا فقط ناقص
            val pe = partial.firstOrNull { it.kind != DateLabel.MFG } ?: partial.firstOrNull()
            if (pe != null) {
                val dm = if (pe.jalali == true) (regJ[2] == pe.day && regJ[1] == pe.month)
                else LocalDate.parse(registeredIso).let { it.dayOfMonth == pe.day && it.monthValue == pe.month }
                val msg = "تاریخ ناقص خوانده شد («" + pe.raw + "»؛ سال دیده نمی‌شود)." +
                    if (dm) " روز و ماه با تاریخ ثبت‌شده یکی است؛ سال را خودت از روی بسته تأیید کن." else " روز و ماه با تاریخ ثبت‌شده نمی‌خواند."
                return DateAnalysis(all, null, DateStatus.MANUAL, conf(pe), msg, null)
            }
            val m = complete.firstOrNull()
            return DateAnalysis(all, null, DateStatus.MANUAL, if (m != null) conf(m) else 0.0,
                "فقط تاریخ تولید پیدا شد؛ تاریخ انقضا خوانده نشد. تاریخ انقضا را دستی وارد کن یا دوباره عکس بگیر.", null)
        }
        val ranked = pool.sortedByDescending { conf(it) }
        val best = ranked[0]
        val bc = conf(best)
        val others = ranked.drop(1).filter { it.iso != best.iso }
        val sameVotes = others.any { (votes[it.key] ?: 0) >= (votes[best.key] ?: 0) }
        if (others.isNotEmpty() && (sameVotes || best.ambiguous)) {
            return DateAnalysis(all, best, DateStatus.MULTIPLE, bc,
                "چند تاریخ ممکن پیدا شد: " + ranked.take(3).joinToString(" ، ") { Jalali.format(LocalDate.parse(it.iso!!)) } + ". تاریخ درست را انتخاب کن.", null)
        }
        if (bc < 0.55) {
            return DateAnalysis(all, best, DateStatus.MANUAL, bc, "اطمینان خواندن پایین است؛ تاریخ را با خود بسته مقایسه و تأیید کن یا دوباره عکس بگیر.", null)
        }
        if (best.iso == registeredIso) {
            return DateAnalysis(all, best, DateStatus.MATCH, bc, "تاریخ خوانده‌شده با تاریخ ثبت‌شده برابر است.", null)
        }
        val diff = ChronoUnit.DAYS.between(LocalDate.parse(registeredIso), LocalDate.parse(best.iso!!))
        val batch = otherBatchIsos.contains(best.iso)
        val sug = if (batch) "این تاریخ با دسته‌ی دیگری از همین کالا برابر است؛ شاید بسته‌ی دیگری را برداشته‌ای."
        else "پیشنهاد: تاریخ ثبت‌شده به " + Jalali.format(LocalDate.parse(best.iso)) + " اصلاح شود (پس از تأیید تو)."
        return DateAnalysis(all, best, DateStatus.MISMATCH, bc, "تاریخ خوانده‌شده با تاریخ ثبت‌شده فرق دارد (" + Math.abs(diff) + " روز).", sug)
    }
}
