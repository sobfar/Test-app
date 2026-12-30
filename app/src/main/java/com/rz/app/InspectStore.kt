package com.rz.app

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.util.UUID

// ذخیره‌ی بازرسی روزانه روی همین گوشی. هیچ جدول یا فیلدی از اطلاعات کالا تغییر نمی‌کند.
// سوابق و نمونه‌های OCR «فقط افزودنی» هستند (فایل JSONL)؛ هیچ رکوردی بازنویسی یا حذف نمی‌شود.

// پیش‌نویس بازرسی نیمه‌کاره (برای وقتی که برنامه وسط کار بسته یا قطع شود)
class Draft(
    var dateIso: String, var itemId: String,
    var barcode: String = "PENDING", var scanned: String = "",
    var date: String = "PENDING", var ocrIso: String = "", var ocrConf: Double = 0.0, var finalDate: String = "",
    var ocrRaw: String = "", var variants: String = "", var image: String = "",
    var inv: String = "PENDING", var qtyNew: Int = -1, var note: String = ""
)

object InspectStore {

    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("rz_inspect", Context.MODE_PRIVATE)
    private fun recFile(c: Context) = File(c.applicationContext.filesDir, "inspections.jsonl")
    private fun ocrFile(c: Context) = File(c.applicationContext.filesDir, "ocr_feedback.jsonl")
    private fun imgDir(c: Context) = File(c.applicationContext.filesDir, "inspection_images").also { it.mkdirs() }

    // ---------- تنظیمات ----------
    fun count(c: Context): Int = sp(c).getInt("count", INSPECT_DEFAULT).coerceIn(INSPECT_MIN, INSPECT_MAX)
    fun setCount(c: Context, n: Int) { sp(c).edit().putInt("count", n.coerceIn(INSPECT_MIN, INSPECT_MAX)).apply() }
    fun retainImages(c: Context): Boolean = sp(c).getBoolean("retain", false)
    fun setRetainImages(c: Context, on: Boolean) { sp(c).edit().putBoolean("retain", on).apply() }

    fun user(c: Context): String = if (Session.loggedIn(c)) Session.username(c) else "این گوشی"

    // ---------- سوابق ----------
    private fun toJson(r: InspRecord): JSONObject = JSONObject()
        .put("id", r.id).put("t", r.time).put("d", r.dateIso).put("i", r.itemId).put("n", r.name).put("b", r.barcode)
        .put("rd", r.registeredDate).put("od", r.ocrDate).put("fd", r.finalDate)
        .put("br", r.barcodeResult).put("dr", r.dateResult).put("ir", r.inventoryResult).put("ov", r.overall)
        .put("u", r.user).put("nt", r.note).put("im", r.image).put("sk", r.skipReason).put("sc", r.scanned)
        .put("qb", r.qtyBefore).put("qa", r.qtyAfter).put("oc", r.ocrConfidence)

    private fun fromJson(o: JSONObject) = InspRecord(
        o.getString("id"), o.getLong("t"), o.getString("d"), o.getString("i"), o.optString("n"), o.optString("b"),
        o.optString("rd"), o.optString("od"), o.optString("fd"), o.optString("br"), o.optString("dr"), o.optString("ir"),
        o.getString("ov"), o.optString("u"), o.optString("nt"), o.optString("im"), o.optString("sk"), o.optString("sc"),
        o.optInt("qb"), o.optInt("qa"), o.optDouble("oc", 0.0)
    )

    @Synchronized
    fun addRecord(c: Context, r: InspRecord) {
        recFile(c).appendText(toJson(r).toString() + "\n", Charsets.UTF_8)
    }

    @Synchronized
    fun records(c: Context): List<InspRecord> {
        val f = recFile(c)
        if (!f.exists()) return emptyList()
        val out = ArrayList<InspRecord>()
        for (line in f.readLines(Charsets.UTF_8)) {
            if (line.isBlank()) continue
            try { out.add(fromJson(JSONObject(line))) } catch (e: Exception) { /* سطر خراب نادیده گرفته می‌شود */ }
        }
        return out
    }

    fun newId(): String = UUID.randomUUID().toString()

    // ---------- جلسه‌ی روزانه (یک جلسه برای هر روز) ----------
    private fun sessions(c: Context): MutableList<InspSession> {
        val a = JSONArray(sp(c).getString("sessions", "[]") ?: "[]")
        val out = ArrayList<InspSession>()
        for (i in 0 until a.length()) {
            val o = a.getJSONObject(i)
            val ids = o.getJSONArray("ids")
            out.add(InspSession(o.getString("d"), (0 until ids.length()).map { ids.getString(it) }, o.optString("by"), o.optLong("at")))
        }
        return out
    }

    private fun saveSessions(c: Context, list: List<InspSession>) {
        val a = JSONArray()
        for (s in list) a.put(JSONObject().put("d", s.dateIso).put("ids", JSONArray(s.itemIds)).put("by", s.createdBy).put("at", s.createdAt))
        sp(c).edit().putString("sessions", a.toString()).commit()   // commit: قبل از ادامه روی دیسک نوشته شود
    }

    fun allSessions(c: Context): List<InspSession> = sessions(c)

    fun session(c: Context, dateIso: String): InspSession? = sessions(c).firstOrNull { it.dateIso == dateIso }

    // فهرست امروز فقط یک‌بار ساخته می‌شود و بعد از آن ثابت می‌ماند (بازکردن دوباره‌ی برنامه فهرست را عوض نمی‌کند)
    @Synchronized
    fun ensureSession(c: Context, items: List<Item>, dateIso: String): InspSession? {
        session(c, dateIso)?.let { return it }
        if (eligibleItems(items).isEmpty()) return null
        val ids = generateSelection(items, lastInspected(records(c)), dateIso, count(c))
        if (ids.isEmpty()) return null
        val s = InspSession(dateIso, ids, user(c), System.currentTimeMillis())
        val all = sessions(c)
        all.add(s)
        saveSessions(c, all)
        return s
    }

    // جایگزینی دستی توسط مدیر؛ سابقه‌ی جایگزینی هم نگه داشته می‌شود
    @Synchronized
    fun replace(c: Context, items: List<Item>, dateIso: String, oldId: String): Boolean {
        val all = sessions(c)
        val idx = all.indexOfFirst { it.dateIso == dateIso }
        if (idx < 0) return false
        val s = all[idx]
        val rep = pickReplacement(items, lastInspected(records(c)), dateIso, s.itemIds) ?: return false
        all[idx] = InspSession(s.dateIso, s.itemIds.map { if (it == oldId) rep else it }, s.createdBy, s.createdAt)
        saveSessions(c, all)
        val log = JSONArray(sp(c).getString("replace_log", "[]") ?: "[]")
        log.put(JSONObject().put("d", dateIso).put("old", oldId).put("new", rep).put("by", user(c)).put("t", System.currentTimeMillis()))
        sp(c).edit().putString("replace_log", log.toString()).commit()
        return true
    }

    // ---------- پیش‌نویس ----------
    fun saveDraft(c: Context, d: Draft) {
        val o = JSONObject().put("d", d.dateIso).put("i", d.itemId).put("b", d.barcode).put("s", d.scanned).put("dt", d.date)
            .put("oi", d.ocrIso).put("oc", d.ocrConf).put("fd", d.finalDate).put("or", d.ocrRaw).put("v", d.variants)
            .put("im", d.image).put("inv", d.inv).put("q", d.qtyNew).put("n", d.note)
        sp(c).edit().putString("draft", o.toString()).commit()
    }

    fun loadDraft(c: Context, dateIso: String, itemId: String): Draft? {
        val s = sp(c).getString("draft", null) ?: return null
        return try {
            val o = JSONObject(s)
            if (o.getString("d") != dateIso || o.getString("i") != itemId) null
            else Draft(
                dateIso, itemId, o.optString("b", "PENDING"), o.optString("s"), o.optString("dt", "PENDING"), o.optString("oi"),
                o.optDouble("oc", 0.0), o.optString("fd"), o.optString("or"), o.optString("v"), o.optString("im"),
                o.optString("inv", "PENDING"), o.optInt("q", -1), o.optString("n")
            )
        } catch (e: Exception) { null }
    }

    fun clearDraft(c: Context) { sp(c).edit().remove("draft").commit() }

    // ---------- تصاویر (فقط اگر کاربر نگه‌داری را روشن کرده باشد؛ فقط در حافظه‌ی خصوصی برنامه) ----------
    fun tempImage(c: Context, bmp: Bitmap): String {
        val f = File(c.applicationContext.cacheDir, "insp_tmp_" + System.currentTimeMillis() + ".jpg")
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return f.absolutePath
    }

    // تصویر موقت را یا به حافظه‌ی دائمی منتقل می‌کند (اگر نگه‌داری روشن است) یا پاک می‌کند. مرجع تصویر را برمی‌گرداند.
    fun finalizeImage(c: Context, tmpPath: String): String {
        if (tmpPath.isEmpty()) return ""
        val src = File(tmpPath)
        if (!src.exists()) return ""
        if (!retainImages(c)) {
            src.delete()
            return ""
        }
        val dst = File(imgDir(c), UUID.randomUUID().toString() + ".jpg")
        src.copyTo(dst, overwrite = true)
        src.delete()
        return dst.name
    }

    fun imageFile(c: Context, ref: String): File? = if (ref.isEmpty()) null else File(imgDir(c), ref).takeIf { it.exists() }

    fun deleteAllImages(c: Context): Int {
        val fs = imgDir(c).listFiles() ?: return 0
        var n = 0
        for (f in fs) if (f.delete()) n++
        return n
    }

    // ---------- دیتاست بازخورد OCR (فقط افزودنی) ----------
    @Synchronized
    fun addSample(c: Context, s: OcrSample) {
        val o = JSONObject().put("id", s.id).put("t", s.time).put("u", s.user).put("lines", JSONArray(s.rawLines))
            .put("ocr", s.ocrIso).put("final", s.finalIso).put("fmt", s.format).put("conf", s.confidence).put("img", s.image)
        ocrFile(c).appendText(o.toString() + "\n", Charsets.UTF_8)
    }

    @Synchronized
    fun samples(c: Context): List<OcrSample> {
        val f = ocrFile(c)
        if (!f.exists()) return emptyList()
        val out = ArrayList<OcrSample>()
        for (line in f.readLines(Charsets.UTF_8)) {
            if (line.isBlank()) continue
            try {
                val o = JSONObject(line)
                val ls = o.optJSONArray("lines") ?: JSONArray()
                out.add(OcrSample(o.getString("id"), o.getLong("t"), o.optString("u"), (0 until ls.length()).map { ls.getString(it) },
                    o.optString("ocr"), o.getString("final"), o.optString("fmt"), o.optDouble("conf", 0.0), o.optString("img")))
            } catch (e: Exception) { /* نادیده */ }
        }
        return out
    }

    // فایل دیتاست برای خروجی گرفتن (اشتراک‌گذاری یا ارزیابی بیرونی)
    fun datasetFile(c: Context): File = ocrFile(c)
    fun todayIso(): String = LocalDate.now().toString()
}
