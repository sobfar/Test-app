package com.rz.app

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

// کد خالص (بدون وابستگی به اندروید): ارتباط با سرور و الگوریتم همگام‌سازی

class Resp(val code: Int, val body: JSONObject?, val error: String = "")

object Http {
    fun normalizeUrl(s: String): String {
        var u = s.trim().trimEnd('/')
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) u = "https://$u"
        return u
    }

    fun request(base: String, token: String?, method: String, path: String, body: JSONObject? = null): Resp {
        var conn: HttpURLConnection? = null
        try {
            conn = URL(base + path).openConnection() as HttpURLConnection
            conn.connectTimeout = 10000
            conn.readTimeout = 20000
            conn.requestMethod = method
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) conn.setRequestProperty("Authorization", "Bearer $token")
            if (body != null) {
                conn.doOutput = true
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.use { String(it.readBytes(), Charsets.UTF_8) } ?: ""
            val json = try {
                JSONObject(text)
            } catch (e: Exception) {
                null
            }
            return Resp(code, json)
        } catch (e: Exception) {
            return Resp(-1, null, e.message ?: e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }
}

interface SyncConfig {
    var baseUrl: String
    var token: String
    var since: Long
}

class SyncResult(
    val ok: Boolean,
    val auth: Boolean = false,        // حساب نامعتبر یا غیرفعال شده
    val message: String = "",
    val role: String? = null,
    val username: String? = null,
    val pushed: Int = 0,
    val pulled: Int = 0
)

// mainRun: بلوک را روی نخ اصلی اجرا می‌کند و تا پایانش صبر می‌کند
// (همه‌ی تغییرات پایگاه محلی فقط روی نخ اصلی انجام می‌شوند تا با رابط کاربری تداخل نکنند)
class Syncer(
    private val db: LocalDb,
    private val cfg: SyncConfig,
    private val mainRun: (() -> Unit) -> Unit
) {
    private fun itemJson(i: Item): JSONObject =
        JSONObject().put("id", i.id).put("barcode", i.barcode).put("name", i.name)
            .put("date", i.date).put("qty", i.qty).put("cat", i.cat).put("deleted", i.deleted)

    private fun regJson(r: Reg): JSONObject =
        JSONObject().put("barcode", r.barcode).put("name", r.name).put("cat", r.cat).put("deleted", r.deleted)

    private fun isAuthCode(code: Int) = code == 401

    fun sync(): SyncResult {
        val me = Http.request(cfg.baseUrl, cfg.token, "GET", "/api/me")
        if (me.code == 401 || me.code == 403) {
            return SyncResult(false, auth = true, message = me.body?.optString("error") ?: "")
        }
        val meBody = me.body
        if (me.code != 200 || meBody == null) {
            return SyncResult(false, message = if (me.code == -1) me.error else "HTTP ${me.code}")
        }
        val user = meBody.getJSONObject("user")
        val role = user.getString("role")
        val username = user.getString("username")
        val canWrite = role == "admin" || role == "editor"

        var pushed = 0
        var fullPull = false
        val forceItems = HashSet<String>()
        val forceRegs = HashSet<String>()

        if (canWrite) {
            // ---- ارسال کل ردیف‌ها (جدید، ویرایش، حذف) ----
            val dirty = db.dirtyItems()
            val upserts = dirty.filter { it.full }
            val adjusts = dirty.filter { !it.full && it.pending != 0 }
            val noop = dirty.filter { !it.full && it.pending == 0 }
            if (noop.isNotEmpty()) mainRun { for (n in noop) db.markAdjusted(n.id, 0) }
            val regs = db.dirtyRegs()

            var i = 0
            var j = 0
            while (i < upserts.size || j < regs.size) {
                val bi = upserts.subList(i, minOf(i + 100, upserts.size))
                val br = regs.subList(j, minOf(j + 100, regs.size))
                val items = JSONArray()
                for (x in bi) items.put(itemJson(x))
                val rg = JSONArray()
                for (x in br) rg.put(regJson(x))
                val r = Http.request(
                    cfg.baseUrl, cfg.token, "POST", "/api/sync",
                    JSONObject().put("items", items).put("registry", rg)
                )
                if (isAuthCode(r.code)) return SyncResult(false, auth = true)
                val body = r.body
                if (r.code != 200 || body == null) {
                    return SyncResult(false, message = if (r.code == -1) r.error else "HTTP ${r.code}", pushed = pushed)
                }
                val rejected = HashMap<String, String>()
                val ra = body.optJSONArray("rejected") ?: JSONArray()
                for (k in 0 until ra.length()) {
                    val o = ra.getJSONObject(k)
                    rejected[o.optString("id")] = o.optString("reason")
                }
                val rejItems = HashMap<String, String>()
                for (x in bi) rejected[x.id]?.let { rejItems[x.id] = it }
                val rejRegs = HashSet<String>()
                for (x in br) if (rejected.containsKey(x.barcode)) rejRegs.add(x.barcode)
                for ((id, reason) in rejItems) {
                    if (reason == "delete-not-allowed" || reason == "deleted-on-server") {
                        forceItems.add(id)
                        fullPull = true
                    }
                }
                if (rejRegs.isNotEmpty()) {
                    forceRegs.addAll(rejRegs)
                    fullPull = true
                }
                mainRun {
                    db.markPushed(bi, rejItems)
                    db.markRegsPushed(br, rejRegs)
                }
                pushed += bi.size + br.size - rejected.size
                i += bi.size
                j += br.size
            }

            // ---- ارسال تغییر تعداد (مصرف −۱ و ...) به‌صورت اتمیک ----
            for (a in adjusts) {
                val r = Http.request(
                    cfg.baseUrl, cfg.token, "POST", "/api/items/${a.id}/adjust",
                    JSONObject().put("delta", a.pending)
                )
                if (isAuthCode(r.code)) return SyncResult(false, auth = true)
                when (r.code) {
                    200, 404 -> {
                        mainRun { db.markAdjusted(a.id, a.pending) }
                        pushed++
                    }
                    403 -> {
                        mainRun { db.discardLocal(a.id) }
                        forceItems.add(a.id)
                        fullPull = true
                    }
                    else -> return SyncResult(
                        false, message = if (r.code == -1) r.error else "HTTP ${r.code}", pushed = pushed
                    )
                }
            }
        }

        // ---- دریافت تغییرات سرور ----
        var since = if (fullPull) 0L else maxOf(0L, cfg.since - 2000L)
        var pulled = 0
        var guard = 0
        while (true) {
            val r = Http.request(cfg.baseUrl, cfg.token, "GET", "/api/sync?since=$since")
            if (isAuthCode(r.code)) return SyncResult(false, auth = true)
            val body = r.body
            if (r.code != 200 || body == null) {
                return SyncResult(false, message = if (r.code == -1) r.error else "HTTP ${r.code}", pushed = pushed)
            }
            val ri = ArrayList<RItem>()
            val ia = body.optJSONArray("items") ?: JSONArray()
            for (k in 0 until ia.length()) {
                val o = ia.getJSONObject(k)
                ri.add(
                    RItem(
                        o.getString("id"), o.optString("barcode", ""), o.getString("name"), o.getString("date"),
                        o.optInt("qty", 1), normalizeCat(o.optString("cat", "سایر")), o.optLong("updated_at", 0L),
                        o.optInt("deleted", 0) != 0
                    )
                )
            }
            val rr = ArrayList<RReg>()
            val ga = body.optJSONArray("registry") ?: JSONArray()
            for (k in 0 until ga.length()) {
                val o = ga.getJSONObject(k)
                rr.add(
                    RReg(
                        o.getString("barcode"), o.getString("name"), normalizeCat(o.optString("cat", "سایر")),
                        o.optLong("updated_at", 0L), o.optInt("deleted", 0) != 0
                    )
                )
            }
            mainRun {
                db.applyRemoteItems(ri, forceItems)
                db.applyRemoteRegs(rr, forceRegs)
            }
            pulled += ri.size + rr.size
            if (!body.optBoolean("more", false)) {
                cfg.since = body.optLong("server_time", System.currentTimeMillis())
                break
            }
            since = body.optLong("next_since", since)
            guard++
            if (guard > 50) break
        }
        return SyncResult(true, role = role, username = username, pushed = pushed, pulled = pulled)
    }
}
