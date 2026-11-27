package com.example.pantryfa

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

// کد خالص (بدون وابستگی به اندروید): مدل داده و پایگاه محلی با پشتیبانی از همگام‌سازی

val CATS = listOf(
    "یخچال", "فریزر", "لبنیات", "پروتئینی", "نوشیدنی", "حبوبات",
    "کنسرویجات", "شوینده‌ها", "اسنک‌ها", "دارو", "بهداشتی و آرایشی", "سایر"
)

// date = تاریخ میلادی ISO.
// dirty: تغییر ارسال‌نشده دارد. full: باید کل ردیف ارسال شود.
// pending: مجموع تغییر تعداد (مثلا مصرف −۱) که باید به‌صورت اتمیک به سرور برود.
data class Item(
    val barcode: String,
    val name: String,
    val date: String,
    val qty: Int = 1,
    val cat: String = "سایر",
    val id: String = UUID.randomUUID().toString(),
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
    val dirty: Boolean = false,
    val pending: Int = 0,
    val full: Boolean = false
)

data class Reg(
    val barcode: String,
    val name: String,
    val cat: String = "سایر",
    val updatedAt: Long = 0L,
    val deleted: Boolean = false,
    val dirty: Boolean = false
)

// ردیف‌هایی که از سرور می‌رسند
data class RItem(
    val id: String, val barcode: String, val name: String, val date: String,
    val qty: Int, val cat: String, val updatedAt: Long, val deleted: Boolean
)

data class RReg(
    val barcode: String, val name: String, val cat: String, val updatedAt: Long, val deleted: Boolean
)

interface KV {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

private fun sameContent(a: Item, b: Item): Boolean =
    a.barcode == b.barcode && a.name == b.name && a.date == b.date && a.cat == b.cat

private fun otherFieldsDiffer(a: Item, b: Item): Boolean = !sameContent(a, b)

class LocalDb(private val kv: KV) {

    // ---------- ذخیره‌سازی ----------

    private fun itemToJson(i: Item): JSONObject =
        JSONObject().put("id", i.id).put("b", i.barcode).put("n", i.name).put("d", i.date)
            .put("q", i.qty).put("c", i.cat).put("u", i.updatedAt).put("x", i.deleted)
            .put("y", i.dirty).put("p", i.pending).put("f", i.full)

    private fun jsonToItem(o: JSONObject): Item {
        val cat0 = o.optString("c", "سایر")
        return Item(
            barcode = o.getString("b"),
            name = o.getString("n"),
            date = o.getString("d"),
            qty = o.optInt("q", 1),
            cat = if (cat0 in CATS) cat0 else "سایر",
            id = o.optString("id", ""),
            updatedAt = o.optLong("u", 0L),
            deleted = o.optBoolean("x", false),
            dirty = o.optBoolean("y", false),
            pending = o.optInt("p", 0),
            full = o.optBoolean("f", false)
        )
    }

    private fun persistItems(list: Collection<Item>) {
        val a = JSONArray()
        for (i in list) a.put(itemToJson(i))
        kv.put("items", a.toString())
    }

    // همه‌ی ردیف‌ها، شامل حذف‌شده‌های منتظر ارسال
    fun loadAll(): MutableList<Item> {
        val s = kv.get("items") ?: "[]"
        val a = JSONArray(s)
        val out = mutableListOf<Item>()
        var migrated = false
        for (k in 0 until a.length()) {
            var it = jsonToItem(a.getJSONObject(k))
            if (it.id.isEmpty()) {      // داده‌ی نسخه‌های قدیمی شناسه نداشت
                it = it.copy(id = UUID.randomUUID().toString())
                migrated = true
            }
            out.add(it)
        }
        if (migrated) persistItems(out)
        return out
    }

    // فقط کالاهای زنده (برای نمایش)
    fun load(): MutableList<Item> = loadAll().filter { !it.deleted }.toMutableList()

    // ---------- ذخیره‌ی تغییرات رابط کاربری ----------
    // فهرستِ کالاهای زنده را می‌گیرد و با ردیف‌های ذخیره‌شده مقایسه می‌کند:
    // کالای جدید، ویرایش یا حذف به‌صورت «تغییر ارسال‌نشده» علامت می‌خورد.
    fun saveVisible(visible: List<Item>) {
        val all = loadAll()
        val byId = LinkedHashMap<String, Item>()
        for (r in all) byId[r.id] = r
        val seen = HashSet<String>()
        val out = LinkedHashMap<String, Item>()

        for (v in visible) {
            if (!seen.add(v.id)) continue
            val old = byId[v.id]
            if (old == null) {
                out[v.id] = v.copy(updatedAt = 0L, deleted = false, dirty = true, full = true, pending = 0)
                continue
            }
            if (old.deleted) {
                if (!old.full && old.pending != 0) {
                    // کالایی که با «مصرف» تمام شده بود و حالا برگشته (بازگردانی)
                    val diff = otherFieldsDiffer(old, v)
                    val np = old.pending + (v.qty - old.qty)
                    val full = diff
                    val dirty = full || np != 0
                    out[v.id] = v.copy(
                        updatedAt = old.updatedAt, deleted = false, dirty = dirty,
                        full = full, pending = if (full) 0 else np
                    )
                } else {
                    out[v.id] = v.copy(updatedAt = old.updatedAt, deleted = false, dirty = true, full = true, pending = 0)
                }
                continue
            }
            val diff = otherFieldsDiffer(old, v)
            val qd = v.qty - old.qty
            if (!diff && qd == 0) {
                out[v.id] = old
                continue
            }
            val full = old.full || diff
            val np = old.pending + qd
            out[v.id] = v.copy(
                updatedAt = old.updatedAt, deleted = false,
                dirty = full || np != 0, full = full, pending = if (full) 0 else np
            )
        }

        // ردیف‌هایی که دیگر در فهرست نیستند = حذف
        for (old in all) {
            if (old.id in seen) continue
            if (old.deleted) {
                out[old.id] = old
            } else if (old.updatedAt == 0L && old.dirty) {
                // هرگز به سرور نرسیده بود؛ فقط پاک می‌شود
            } else {
                out[old.id] = old.copy(deleted = true, dirty = true, full = true, pending = 0)
            }
        }
        persistItems(out.values)
    }

    // «مصرف −۱». اگر تعداد به صفر برسد کالا از فهرست حذف می‌شود ولی با «تغییر تعداد» به سرور می‌رود
    // (ثبت‌کننده‌ها اجازه‌ی حذف ندارند ولی مصرف کردن مجاز است).
    fun consume(id: String): Boolean {
        val all = loadAll()
        val idx = all.indexOfFirst { it.id == id && !it.deleted }
        if (idx < 0) return false
        val r = all[idx]
        if (r.qty > 1) {
            all[idx] = r.copy(qty = r.qty - 1, pending = r.pending - 1, dirty = true)
        } else if (r.updatedAt == 0L && r.dirty) {
            all.removeAt(idx)       // هنوز به سرور نرسیده بود
        } else {
            all[idx] = r.copy(qty = 0, deleted = true, pending = r.pending - 1, dirty = true)
        }
        persistItems(all)
        return true
    }

    // ---------- همگام‌سازی ----------

    fun dirtyItems(): List<Item> = loadAll().filter { it.dirty }

    fun markAllDirty() {
        val all = loadAll().filter { !it.deleted }
            .map { it.copy(dirty = true, full = true, pending = 0) }
        persistItems(all)
        val regs = loadRegAll().filter { !it.deleted }.map { it.copy(dirty = true) }
        persistRegs(regs)
    }

    fun clearAll() {
        persistItems(emptyList())
        persistRegs(emptyList())
    }

    fun applyRemoteItems(remote: List<RItem>, force: Set<String>) {
        val all = loadAll()
        val byId = LinkedHashMap<String, Item>()
        for (r in all) byId[r.id] = r
        for (r in remote) {
            val local = byId[r.id]
            if (local != null && local.dirty && r.id !in force) continue
            if (r.deleted) {
                byId.remove(r.id)
                continue
            }
            byId[r.id] = Item(
                r.barcode, r.name, r.date, r.qty, r.cat, id = r.id,
                updatedAt = r.updatedAt, deleted = false, dirty = false, pending = 0, full = false
            )
        }
        persistItems(byId.values)
    }

    // نتیجه‌ی ارسال کل ردیف‌ها. rejected: شناسه -> دلیل
    fun markPushed(sent: List<Item>, rejected: Map<String, String>) {
        val all = loadAll()
        val byId = LinkedHashMap<String, Item>()
        for (r in all) byId[r.id] = r
        for (s in sent) {
            val cur = byId[s.id] ?: continue
            val reason = rejected[s.id]
            if (reason != null) {
                when (reason) {
                    "delete-not-allowed" ->
                        byId[s.id] = cur.copy(deleted = false, dirty = false, full = false, pending = 0)
                    "deleted-on-server" -> byId.remove(s.id)
                    else -> byId[s.id] = cur.copy(dirty = false, full = false, pending = 0)
                }
                continue
            }
            if (cur.full && cur.deleted == s.deleted && sameContent(cur, s) && cur.qty == s.qty) {
                if (cur.deleted) byId.remove(s.id)
                else byId[s.id] = cur.copy(dirty = false, full = false, pending = 0)
            }
            // اگر در همین فاصله دوباره تغییر کرده، همان‌طور dirty می‌ماند
        }
        persistItems(byId.values)
    }

    // نتیجه‌ی ارسال تغییر تعداد
    fun markAdjusted(id: String, delta: Int) {
        val all = loadAll()
        val idx = all.indexOfFirst { it.id == id }
        if (idx < 0) return
        val cur = all[idx]
        val np = cur.pending - delta
        if (np == 0 && !cur.full) {
            if (cur.deleted) all.removeAt(idx) else all[idx] = cur.copy(pending = 0, dirty = false)
        } else {
            all[idx] = cur.copy(pending = np)
        }
        persistItems(all)
    }

    // تغییر محلی رد شد: به حالت سرور برمی‌گردیم
    fun discardLocal(id: String) {
        val all = loadAll()
        val idx = all.indexOfFirst { it.id == id }
        if (idx < 0) return
        val cur = all[idx]
        if (cur.deleted) all.removeAt(idx) else all[idx] = cur.copy(dirty = false, full = false, pending = 0)
        persistItems(all)
    }

    // ---------- بارکدها ----------

    private fun persistRegs(list: Collection<Reg>) {
        val a = JSONArray()
        for (r in list) {
            a.put(
                JSONObject().put("b", r.barcode).put("n", r.name).put("c", r.cat)
                    .put("u", r.updatedAt).put("x", r.deleted).put("y", r.dirty)
            )
        }
        kv.put("reg", a.toString())
    }

    fun loadRegAll(): MutableList<Reg> {
        val a = JSONArray(kv.get("reg") ?: "[]")
        val out = mutableListOf<Reg>()
        for (k in 0 until a.length()) {
            val o = a.getJSONObject(k)
            val cat0 = o.optString("c", "سایر")
            out.add(
                Reg(
                    o.getString("b"), o.getString("n"), if (cat0 in CATS) cat0 else "سایر",
                    o.optLong("u", 0L), o.optBoolean("x", false), o.optBoolean("y", false)
                )
            )
        }
        return out
    }

    fun loadReg(): MutableList<Reg> = loadRegAll().filter { !it.deleted }.toMutableList()

    fun saveRegs(visible: List<Reg>) {
        val all = loadRegAll()
        val byB = LinkedHashMap<String, Reg>()
        for (r in all) byB[r.barcode] = r
        val seen = HashSet<String>()
        val out = LinkedHashMap<String, Reg>()
        for (v in visible) {
            if (!seen.add(v.barcode)) continue
            val old = byB[v.barcode]
            if (old != null && !old.deleted && old.name == v.name && old.cat == v.cat) {
                out[v.barcode] = old
            } else {
                out[v.barcode] = v.copy(updatedAt = old?.updatedAt ?: 0L, deleted = false, dirty = true)
            }
        }
        for (old in all) {
            if (old.barcode in seen) continue
            if (old.deleted) out[old.barcode] = old
            else if (old.updatedAt == 0L && old.dirty) { /* هرگز ارسال نشده بود */ }
            else out[old.barcode] = old.copy(deleted = true, dirty = true)
        }
        persistRegs(out.values)
    }

    fun upsertReg(barcode: String, name: String, cat: String) {
        if (barcode.isEmpty()) return
        val l = loadReg()
        val i = l.indexOfFirst { it.barcode == barcode }
        if (i >= 0) l[i] = Reg(barcode, name, cat) else l.add(Reg(barcode, name, cat))
        saveRegs(l)
    }

    // بارکد کالاهای موجود را به‌عنوان حافظه‌ی محلی اضافه می‌کند (ارسال نمی‌شود)
    fun syncRegLocal(items: List<Item>) {
        val regs = loadRegAll()
        var changed = false
        for (item in items) {
            if (item.barcode.isNotEmpty() && regs.none { r -> r.barcode == item.barcode }) {
                regs.add(Reg(item.barcode, item.name, item.cat))
                changed = true
            }
        }
        if (changed) persistRegs(regs)
    }

    fun dirtyRegs(): List<Reg> = loadRegAll().filter { it.dirty }

    fun applyRemoteRegs(remote: List<RReg>, force: Set<String>) {
        val all = loadRegAll()
        val byB = LinkedHashMap<String, Reg>()
        for (r in all) byB[r.barcode] = r
        for (r in remote) {
            val local = byB[r.barcode]
            if (local != null && local.dirty && r.barcode !in force) continue
            if (r.deleted) {
                byB.remove(r.barcode)
                continue
            }
            byB[r.barcode] = Reg(r.barcode, r.name, r.cat, r.updatedAt, false, false)
        }
        persistRegs(byB.values)
    }

    fun markRegsPushed(sent: List<Reg>, rejected: Set<String>) {
        val all = loadRegAll()
        val byB = LinkedHashMap<String, Reg>()
        for (r in all) byB[r.barcode] = r
        for (s in sent) {
            val cur = byB[s.barcode] ?: continue
            if (s.barcode in rejected) {
                if (cur.deleted) byB[s.barcode] = cur.copy(deleted = false, dirty = false)
                else byB[s.barcode] = cur.copy(dirty = false)
                continue
            }
            if (cur.deleted == s.deleted && cur.name == s.name && cur.cat == s.cat) {
                if (cur.deleted) byB.remove(s.barcode) else byB[s.barcode] = cur.copy(dirty = false)
            }
        }
        persistRegs(byB.values)
    }
}
