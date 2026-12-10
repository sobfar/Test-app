package com.rz.app

// دسته‌بندی شاخه‌ای: سه دسته‌ی اصلی و زیردسته‌ها. مقدار ذخیره‌شده برای هر کالا یک «مسیر» است:
// «یخچال» یا «یخچال/لبنیات». (کد خالص، بدون وابستگی به اندروید)

class CatMain(val name: String, val subs: List<String>)

val CAT_TREE = listOf(
    CatMain("یخچال", listOf("لبنیات", "نوشیدنی‌های سرد", "سس‌ها", "گوشت و پروتئین", "میوه و سبزی", "غذای آماده")),
    CatMain("فریزر", listOf("گوشت و مرغ", "ماهی و میگو", "سبزیجات منجمد", "بستنی و دسر", "غذای آماده")),
    CatMain(
        "سایر",
        listOf("حبوبات و غلات", "کنسرو", "نوشیدنی", "اسنک و تنقلات", "شوینده‌ها", "بهداشتی و آرایشی", "دارو", "روغن و ادویه")
    )
)

val CAT_MAINS: List<String> = CAT_TREE.map { it.name }
const val CAT_SEP = "/"
const val DEFAULT_CAT = "سایر"

// دسته‌های تخت نسخه‌های قبلی به مسیر جدید تبدیل می‌شوند
private val LEGACY_CATS = mapOf(
    "یخچال" to "یخچال",
    "فریزر" to "فریزر",
    "لبنیات" to "یخچال/لبنیات",
    "پروتئینی" to "یخچال/گوشت و پروتئین",
    "نوشیدنی" to "سایر/نوشیدنی",
    "حبوبات" to "سایر/حبوبات و غلات",
    "کنسرویجات" to "سایر/کنسرو",
    "شوینده‌ها" to "سایر/شوینده‌ها",
    "اسنک‌ها" to "سایر/اسنک و تنقلات",
    "دارو" to "سایر/دارو",
    "بهداشتی و آرایشی" to "سایر/بهداشتی و آرایشی",
    "سایر" to "سایر"
)

fun catMain(path: String): String = path.substringBefore(CAT_SEP)

fun catSub(path: String): String? =
    if (path.contains(CAT_SEP)) path.substringAfter(CAT_SEP).ifBlank { null } else null

// متن قابل نمایش: «یخچال › لبنیات»
fun catLabel(path: String): String {
    val s = catSub(path)
    return if (s == null) catMain(path) else catMain(path) + " › " + s
}

fun makeCat(main: String, sub: String?): String {
    val s = sub?.trim()?.replace(CAT_SEP, "-") ?: ""
    return if (s.isEmpty()) main else main + CAT_SEP + s
}

// هر مقداری (قدیمی، نامعتبر یا خالی) را به یک مسیر معتبر تبدیل می‌کند
fun normalizeCat(raw: String?): String {
    val s = (raw ?: "").trim()
    if (s.isEmpty()) return DEFAULT_CAT
    LEGACY_CATS[s]?.let { return it }
    val main = catMain(s)
    if (main !in CAT_MAINS) return DEFAULT_CAT
    val sub = catSub(s)
    return if (sub != null && sub.length <= 40) makeCat(main, sub) else main
}

// شاخص رنگ دسته (۰ تا ۱۱) برای برچسب‌ها و چیپ‌ها
fun catColorIndex(path: String): Int {
    val sub = catSub(path)
    if (sub == null) {
        return when (catMain(path)) {
            "یخچال" -> 0
            "فریزر" -> 1
            else -> 11
        }
    }
    val known = mapOf(
        "لبنیات" to 2, "سس‌ها" to 4, "نوشیدنی‌های سرد" to 9, "گوشت و پروتئین" to 3,
        "میوه و سبزی" to 6, "غذای آماده" to 5, "گوشت و مرغ" to 3, "ماهی و میگو" to 8,
        "سبزیجات منجمد" to 6, "بستنی و دسر" to 10, "حبوبات و غلات" to 5, "کنسرو" to 4,
        "نوشیدنی" to 9, "اسنک و تنقلات" to 8, "شوینده‌ها" to 7, "بهداشتی و آرایشی" to 10,
        "دارو" to 2, "روغن و ادویه" to 5
    )
    return known[sub] ?: (2 + (sub.hashCode() and 0x7fffffff) % 9)
}
