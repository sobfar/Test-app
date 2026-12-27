package com.rz.app

// تشخیص جهت متن (کد خالص): اولین نویسه‌ی «قوی» جهت را تعیین می‌کند؛ مثل الگوریتم دوجهته‌ی یونیکد.
// «Test 1» ← چپ‌به‌راست، «تست Test» ← راست‌به‌چپ، «Test تست» ← چپ‌به‌راست.
// اگر نویسه‌ی قوی نبود (فقط عدد و علامت)، چون برنامه فارسی است راست‌به‌چپ حساب می‌شود.
fun isLtrText(s: String): Boolean {
    var i = 0
    while (i < s.length) {
        val cp = s.codePointAt(i)
        val d = Character.getDirectionality(cp)
        if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) return true
        if (d == Character.DIRECTIONALITY_RIGHT_TO_LEFT || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC) return false
        i += Character.charCount(cp)
    }
    return false
}
